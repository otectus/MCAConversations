package dev.otectus.mcaconversations.expression;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.check.CheckTier;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.ServerEpoch;
import dev.otectus.mcaconversations.compat.Townstead;
import dev.otectus.mcaconversations.conversation.AgeGroup;
import dev.otectus.mcaconversations.conversation.ContentOperation;
import dev.otectus.mcaconversations.conversation.ConversationDanger;
import dev.otectus.mcaconversations.conversation.ConversationOutcomes;
import dev.otectus.mcaconversations.conversation.ConversationPresence;
import dev.otectus.mcaconversations.conversation.ConversationSession;
import dev.otectus.mcaconversations.conversation.DeliveryIntent;
import dev.otectus.mcaconversations.conversation.DeliveryReceipt;
import dev.otectus.mcaconversations.conversation.LineContext;
import dev.otectus.mcaconversations.conversation.ReactionSemantic;
import dev.otectus.mcaconversations.conversation.RelationshipBand;
import dev.otectus.mcaconversations.conversation.Relationships;
import dev.otectus.mcaconversations.conversation.SocialFacts;
import dev.otectus.mcaconversations.conversation.StanceFamily;
import dev.otectus.mcaconversations.personality.Personalities;
import dev.otectus.mcaconversations.scene.BusyState;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Decides, once per occurrence, whether a villager expresses anything, what, to whom, and through
 * which backend (handoff §3.1, §3.3, §8.1). Server thread only.
 *
 * <h2>What reaches it</h2>
 *
 * <ul>
 *   <li>A settled reply, from {@code ConversationOutcomes}, and the delivery receipt of that reply's
 *       first villager line, from {@code DeliveryReceipts} — joined by submission id in either order.
 *       Only the join plays; a dropped line, a failed reply or a stale session never does.</li>
 *   <li>A delivered greeting or farewell, named by the line's own {@link DeliveryIntent}.</li>
 *   <li>A state transition with no line behind it (a gift that relieved a need).</li>
 *   <li>An invitation toward an attending player whose attention signal is eligible, and a command
 *       preview. Neither touches a relationship, a quest, a need or a schedule.</li>
 *   <li>A player's own Emotecraft emote, observed server-side and mapped by UUID, when
 *       {@code [expressions] playerEmoteResponses} is on ({@link PlayerEmoteResponses}); one familiar
 *       villager may answer it, as an ambient gesture.</li>
 * </ul>
 *
 * <h2>The one ownership decision</h2>
 *
 * <p>Each event is offered to exactly one backend. An explicit {@code conversations_townstead_react}
 * keeps its meaning: a public event is delegated to Townstead, whose decline is final. Everything this
 * mod derives plays natively under the default policy, and no longer also takes the old direct
 * Townstead path. A private event is never handed to a broadcasting backend.
 *
 * <h2>Gates no rule can weaken</h2>
 *
 * <p>The villager must be alive, loaded, beside the player, not a baby, not panicking, fighting,
 * asleep, with another player, inside a danger lockout or held by a Townstead reaction lock.
 * Cooldowns and budgets are spent only for an expression actually started. At most one expression
 * plays per villager; a more important one replaces a lesser one, and one waiting behind an equal one
 * is kept for at most ten ticks and then dropped, so a fight can never be followed by a queue of old
 * emotions.
 */
public final class ExpressionDirector {

    /** How far a public gesture is shown, at most: the overhearing radius, capped. */
    static final double MAX_PUBLIC_RADIUS = 32.0D;
    /** How far the participant may be and still be sent a gesture at all. */
    static final double MAX_PARTICIPANT_DISTANCE = 48.0D;
    /** A queued expression that cannot start within this many ticks is discarded. */
    static final long QUEUE_TTL_TICKS = 10L;
    static final int MAX_TRACKED = 4096;

    /** What {@code ConversationOutcomes} hands over when a reply settles. */
    public record SettledReply(long submission, Entity villager, ServerPlayer player,
                               ConversationSession.Frontend frontend, boolean succeeded,
                               Optional<String> derivedSemantic,
                               Optional<ConversationOutcomes.ExpressionRequest> expression,
                               Optional<ConversationOutcomes.ReactionRequest> legacy, String topic,
                               StanceFamily stance, CheckTier tier, int measuredHearts) {
    }

    /** A decision ready to start: the selection, its target and the backend that will play it. */
    private record Plan(Entity actor, ServerPlayer participant, ExpressionTrigger trigger, ExpressionProfile profile,
                        Optional<ExpressionRule> rule, boolean publicEvent, boolean spendLimits) {
    }

    private record Active(ExpressionEvent event, int rank) {
    }

    private record Queued(Plan plan, long at) {
    }

    private static final DeliveryJoin<SettledReply, DeliveryReceipt> JOIN = new DeliveryJoin<>();
    private static final ExpressionCooldowns COOLDOWNS = new ExpressionCooldowns();
    private static final Map<UUID, Active> ACTIVE = lru(MAX_TRACKED);
    private static final Map<UUID, Queued> QUEUED = lru(1024);
    private static final Map<UUID, Long> ACTOR_SEQ = lru(MAX_TRACKED);
    static final ExpressionStats STATS = new ExpressionStats();
    private static long nextEventId = 1L;

    private ExpressionDirector() {
    }

    // --- inputs -----------------------------------------------------------------------------------

    /** A reply settled. Joins its delivered line, if that already arrived. */
    public static void onSettled(SettledReply reply) {
        if (reply == null || reply.villager() == null || reply.player() == null) {
            return;
        }
        long now = reply.villager().level().getGameTime();
        JOIN.expire(now);
        JOIN.settled(reply.submission(), reply, reply.player().getUUID(), reply.villager().getUUID(), now)
                .ifPresent(joined -> dispatchReply(joined.settled(), joined.delivered()));
    }

    /** A villager line was delivered. Greetings and farewells play now; a reply's line joins its settle. */
    public static void onDelivered(DeliveryReceipt receipt) {
        if (receipt == null || receipt.speaker() == null || receipt.recipient() == null) {
            return;
        }
        DeliveryIntent.Kind kind = receipt.context().intent().kind();
        if (kind == DeliveryIntent.Kind.GREETING || kind == DeliveryIntent.Kind.FAREWELL) {
            procedural(receipt, kind == DeliveryIntent.Kind.GREETING ? ExpressionTrigger.GREETING_DELIVERED
                    : ExpressionTrigger.FAREWELL_DELIVERED, kind == DeliveryIntent.Kind.GREETING
                    ? ReactionSemantic.GREETING : ReactionSemantic.FAREWELL);
            return;
        }
        if (receipt.submission() == LineContext.NO_SUBMISSION) {
            return;
        }
        JOIN.expire(receipt.tick());
        JOIN.delivered(receipt.submission(), receipt, receipt.recipient().getUUID(), receipt.speaker().getUUID(),
                receipt.tick()).ifPresent(joined -> dispatchReply(joined.settled(), joined.delivered()));
    }

    /**
     * A meaningful change with no line behind it — today, only a gift that Townstead confirmed
     * relieved a need. Public: the gift itself was given in plain view.
     */
    public static void stateTransition(Entity villager, ServerPlayer player, ReactionSemantic semantic) {
        if (villager == null || player == null || semantic == null || !outcomesAllowed()
                || dev.otectus.mcaconversations.compat.policy.EffectGuard.withheld(player, villager)) {
            return;
        }
        if (backend() == ExpressionPolicy.Backend.TOWNSTEAD_LEGACY) {
            legacy(villager, player, new ConversationOutcomes.ReactionRequest(
                    ResourceLocation.tryParse(semantic.reactionId()), semantic.key()), true,
                    ReactionSemantic.tags(null, null, null, ConversationSession.Frontend.GUI, 0, semantic.key()));
            return;
        }
        if (backend() == ExpressionPolicy.Backend.NONE || !ambientAllowed()) {
            return;
        }
        ExpressionContext context = context(ExpressionTrigger.STATE_TRANSITION, Optional.of(semantic.key()),
                Optional.empty(), villager, player);
        decideNative(villager, player, context, seed(villager.level().getGameTime(), villager.getUUID()), true, true);
    }

    /**
     * An explicit legacy reaction requested outside any reply: handed to Townstead now, once, exactly as
     * before 1.8.3, so a pack that fires {@code conversations_townstead_react} from a non-reply result
     * keeps its behaviour. There is no line behind it, so nothing is presented natively and no audience
     * is inherited; Townstead's own gates decide, and {@code backend = NONE} turns it off.
     */
    public static void legacyImmediate(Entity villager, ServerPlayer player, ConversationOutcomes.ReactionRequest request) {
        if (villager == null || player == null || request == null || backend() == ExpressionPolicy.Backend.NONE
                || dev.otectus.mcaconversations.compat.policy.EffectGuard.withheld(player, villager)) {
            return;
        }
        Set<String> tags = Set.of(ReactionSemantic.NAMESPACE + ":semantic/" + ReactionSemantic.sanitize(request.semantic()));
        ExpressionBackend.Outcome outcome = TownsteadLegacyBackend.fire(villager, player, request.reaction(), tags);
        STATS.count("legacy_immediate_" + outcome.name().toLowerCase(java.util.Locale.ROOT));
    }

    /**
     * A rare invitation toward an attending viewer whose signal for this villager is eligible (handoff
     * §5.6). Participant-only, budgeted with ambient gestures, at most once per 600 ticks per pair.
     *
     * @return true when the gesture started
     */
    public static boolean invite(Entity villager, ServerPlayer viewer, String profile) {
        if (villager == null || viewer == null || profile == null || backend() != ExpressionPolicy.Backend.NATIVE
                || !ambientAllowed() || !McaConversationsConfig.expressionsEnabled()
                || dev.otectus.mcaconversations.compat.policy.EffectGuard.withheld(viewer, villager)) {
            return false;
        }
        ExpressionContext context = new ExpressionContext(ExpressionTrigger.ATTENTION_INVITATION, Optional.empty(),
                Optional.of(profile), true, band(villager, viewer), false, expressive(), personality(villager));
        return decideNative(villager, viewer, context, seed(villager.level().getGameTime(), villager.getUUID()), false, true);
    }

    /**
     * One villager answering a player's own emote (handoff §9.4), from {@link PlayerEmoteResponses} after
     * its player-side gates. The villager-side gates are here: free of every conversation, every gesture
     * gate, a band that knows the player, and a line of sight, tested last because it is the one ray.
     * Public, like the emote it answers; an ambient gesture, so it spends the ambient cooldown and budget
     * only when it plays.
     *
     * @return true when the gesture started
     */
    static boolean respondToEmote(Entity villager, ServerPlayer player, UUID emote) {
        if (ConversationPresence.ofVillager(villager.getUUID()).isPresent()) {
            STATS.count("emote_villager_in_conversation");
            return false;
        }
        String refusal = actorRefusal(villager, player);
        if (refusal != null) {
            STATS.count("emote_refused_" + refusal);
            return false;
        }
        String band = band(villager, player);
        if (!PlayerEmoteResponses.familiar(band)) {
            STATS.count("emote_not_familiar");
            return false;
        }
        if (!(villager instanceof LivingEntity living) || !living.hasLineOfSight(player)) {
            STATS.count("emote_no_line_of_sight");
            return false;
        }
        ExpressionContext context = new ExpressionContext(ExpressionTrigger.PLAYER_EMOTE_OBSERVED, Optional.empty(),
                Optional.empty(), true, band, romanticEligible(villager, player), expressive(), personality(villager),
                Optional.of(emote));
        return decideNative(villager, player, context,
                seed(villager.level().getGameTime() ^ emote.getLeastSignificantBits(), villager.getUUID()), true, true);
    }

    /**
     * {@code /conversations expressions preview}: one profile, shown to the sender only, through every
     * gate except the cooldowns and budgets, which a preview neither checks nor spends.
     *
     * @return a short description of what happened
     */
    public static String preview(Entity villager, ServerPlayer sender, String profile) {
        if (villager == null || sender == null) {
            return "no villager";
        }
        if (ContentOperation.bundle().expressions().profile(profile).isEmpty()) {
            return "unknown profile " + profile;
        }
        String refusal = actorRefusal(villager, sender);
        if (refusal != null) {
            return "refused: " + refusal;
        }
        ExpressionContext context = new ExpressionContext(ExpressionTrigger.STATE_TRANSITION, Optional.empty(),
                Optional.of(profile), true, band(villager, sender), false, expressive(), personality(villager));
        boolean started = decideNative(villager, sender, context, seed(villager.level().getGameTime(), villager.getUUID()),
                false, false);
        return started ? "started" : "not started (see /conversations expressions inspect)";
    }

    // --- decisions --------------------------------------------------------------------------------

    private static void dispatchReply(SettledReply reply, DeliveryReceipt line) {
        try {
            if (!reply.succeeded()) {
                STATS.count("miss_failed_reply");
                return;
            }
            ExpressionPolicy.Backend policy = backend();
            if (policy == ExpressionPolicy.Backend.NONE || !McaConversationsConfig.expressionsEnabled()) {
                return;
            }
            boolean publicEvent = line.context().audience().bystandersMayHear();
            Set<String> tags = ReactionSemantic.tags(reply.topic(), reply.stance(), reply.tier(), reply.frontend(),
                    reply.measuredHearts(), reply.legacy().map(ConversationOutcomes.ReactionRequest::semantic)
                            .orElse(reply.derivedSemantic().orElse(null)));
            if (reply.legacy().isPresent()) {
                // Explicit integration meaning: one ownership decision, made here.
                if (!outcomesAllowed()) {
                    return;
                }
                ConversationOutcomes.ReactionRequest request = reply.legacy().get();
                if (publicEvent) {
                    ExpressionBackend.Outcome outcome = TownsteadLegacyBackend.fire(reply.villager(), reply.player(),
                            request.reaction(), tags);
                    STATS.count("legacy_" + outcome.name().toLowerCase(java.util.Locale.ROOT));
                    if (outcome != ExpressionBackend.Outcome.UNAVAILABLE || policy != ExpressionPolicy.Backend.NATIVE) {
                        // Townstead decided (played or declined): that is final for this event.
                        return;
                    }
                } else {
                    STATS.count("legacy_private_kept_native");
                }
                if (policy != ExpressionPolicy.Backend.NATIVE) {
                    return;
                }
                // Townstead absent or the event private: the request's semantic is still explicit
                // content metadata, presented natively to the audience it is allowed.
                Optional<String> semantic = ReactionSemantic.byKey(request.semantic()).map(ReactionSemantic::key);
                if (semantic.isEmpty()) {
                    STATS.count("miss_legacy_reaction_without_semantic");
                    return;
                }
                nativeReply(reply, line, semantic, Optional.empty(), publicEvent);
                return;
            }
            if (!outcomesAllowed()) {
                return;
            }
            if (policy == ExpressionPolicy.Backend.TOWNSTEAD_LEGACY) {
                if (reply.derivedSemantic().isPresent() && publicEvent) {
                    ReactionSemantic semantic = ReactionSemantic.byKey(reply.derivedSemantic().get()).orElse(null);
                    if (semantic == ReactionSemantic.HURT) {
                        // Townstead's bundled hurt reaction plays Emotecraft's crying clip, which is for
                        // explicit grief and never a generic failure (handoff §2.2); only an explicit
                        // directive may still ask for it.
                        STATS.count("legacy_hurt_not_delegated");
                        return;
                    }
                    if (semantic != null) {
                        legacy(reply.villager(), reply.player(), new ConversationOutcomes.ReactionRequest(
                                ResourceLocation.tryParse(semantic.reactionId()), semantic.key()), true, tags);
                    }
                }
                return;
            }
            // Resolution order (handoff §4.1): beat metadata, then an explicit directive, then the
            // settled semantic. Nothing reads the sentence.
            Optional<String> profile = Optional.empty();
            Optional<String> semantic = Optional.empty();
            Optional<String> beat = line.context().expression();
            if (beat.isPresent()) {
                if (ExpressionJson.isId(beat.get())) {
                    profile = beat;
                } else {
                    semantic = beat;
                }
            } else if (reply.expression().isPresent()) {
                profile = reply.expression().get().profile();
                semantic = reply.expression().get().semantic();
            } else {
                semantic = reply.derivedSemantic();
            }
            if (profile.isEmpty() && semantic.isEmpty()) {
                STATS.count("miss_no_semantic");
                return;
            }
            nativeReply(reply, line, semantic, profile, publicEvent);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("expression dispatch failed; the conversation is unaffected", t);
        }
    }

    private static void nativeReply(SettledReply reply, DeliveryReceipt line, Optional<String> semantic,
                                    Optional<String> profile, boolean publicEvent) {
        ExpressionContext context = new ExpressionContext(ExpressionTrigger.DIALOGUE_DELIVERED, semantic, profile, true,
                band(reply.villager(), reply.player()), romanticEligible(reply.villager(), reply.player()), expressive(),
                personality(reply.villager()));
        decideNative(reply.villager(), reply.player(), context, seed(reply.submission(), reply.villager().getUUID()),
                publicEvent, true);
    }

    private static void procedural(DeliveryReceipt receipt, ExpressionTrigger trigger, ReactionSemantic semantic) {
        try {
            if (!outcomesAllowed() || !ambientAllowed()) {
                return;
            }
            if ((trigger == ExpressionTrigger.GREETING_DELIVERED
                    || trigger == ExpressionTrigger.FAREWELL_DELIVERED)
                    && !dev.otectus.mcaconversations.compat.mobcompat.MobCompatTendencies
                            .ofEntity(receipt.speaker()).allowWarmWave()) {
                STATS.count("suppressed_mobcompat_no_wave");
                return;
            }
            boolean publicEvent = receipt.context().audience().bystandersMayHear();
            ExpressionPolicy.Backend policy = backend();
            if (policy == ExpressionPolicy.Backend.TOWNSTEAD_LEGACY) {
                if (publicEvent) {
                    legacy(receipt.speaker(), receipt.recipient(), new ConversationOutcomes.ReactionRequest(
                            ResourceLocation.tryParse(semantic.reactionId()), semantic.key()), true,
                            ReactionSemantic.tags(null, null, null, receipt.frontend(), 0, semantic.key()));
                }
                return;
            }
            if (policy != ExpressionPolicy.Backend.NATIVE || !McaConversationsConfig.expressionsEnabled()) {
                return;
            }
            ExpressionContext context = context(trigger, Optional.of(semantic.key()), Optional.empty(),
                    receipt.speaker(), receipt.recipient());
            long seed = seed(receipt.identity() == null ? receipt.tick() : receipt.identity().getLeastSignificantBits()
                    ^ receipt.seq(), receipt.speaker().getUUID());
            decideNative(receipt.speaker(), receipt.recipient(), context, seed, publicEvent, true);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("procedural expression failed; the conversation is unaffected", t);
        }
    }

    private static void legacy(Entity villager, ServerPlayer player, ConversationOutcomes.ReactionRequest request,
                               boolean publicEvent, Set<String> tags) {
        if (!publicEvent) {
            STATS.count("legacy_private_suppressed");
            return;
        }
        ExpressionBackend.Outcome outcome = TownsteadLegacyBackend.fire(villager, player, request.reaction(), tags);
        STATS.count("legacy_" + outcome.name().toLowerCase(java.util.Locale.ROOT));
    }

    /** Gates, selection, limits, arbitration and start. True when an expression started. */
    private static boolean decideNative(Entity actor, ServerPlayer participant, ExpressionContext context, long seed,
                                        boolean publicEvent, boolean spendLimits) {
        try (ContentOperation ignored = ContentOperation.open()) {
            String refusal = actorRefusal(actor, participant);
            if (refusal != null) {
                STATS.count("suppressed_" + refusal);
                return false;
            }
            ExpressionCatalog catalog = ContentOperation.bundle().expressions();
            UUID actorId = actor.getUUID();
            ExpressionSelector.Result result = ExpressionSelector.select(catalog, context, seed,
                    COOLDOWNS.recentProfiles(actorId), occupiedHands(actor), moving(actor));
            if (result.selection().isEmpty()) {
                STATS.count("miss_" + result.miss().name().toLowerCase(java.util.Locale.ROOT));
                return false;
            }
            ExpressionSelector.Selection selection = result.selection().get();
            boolean narrowed = selection.rule().map(ExpressionRule::participantOnly).orElse(false);
            Plan plan = new Plan(actor, participant, context.trigger(), selection.profile(), selection.rule(),
                    publicEvent && !narrowed, spendLimits);
            return start(plan, actor.level().getGameTime());
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("expression decision failed; nothing plays", t);
            return false;
        }
    }

    private static boolean start(Plan plan, long now) {
        UUID actorId = plan.actor().getUUID();
        ExpressionTrigger.Group group = plan.rule().map(ExpressionRule::cooldownGroup).orElse(plan.trigger().defaultGroup());
        ExpressionCooldowns.Limits limits = McaConversationsConfig.expressionLimits();
        if (plan.spendLimits()) {
            String limited = COOLDOWNS.refusal(actorId, plan.participant().getUUID(), group, now, limits);
            if (limited != null) {
                STATS.count("limited_" + group.key());
                return false;
            }
        }
        int rank = plan.trigger().rank();
        Active current = ACTIVE.get(actorId);
        if (current != null && current.event().endTick() > now) {
            if (current.rank() >= rank) {
                if (current.event().endTick() - now <= QUEUE_TTL_TICKS) {
                    // One still-relevant event may wait briefly; a newer one replaces it in the slot.
                    QUEUED.put(actorId, new Queued(plan, now));
                    STATS.count("queued");
                } else {
                    STATS.count("busy_with_expression");
                }
                return false;
            }
            stop(current.event(), ExpressionBackend.StopReason.REPLACED);
        }
        ExpressionEvent event = event(plan, now);
        List<ServerPlayer> recipients = recipients(plan);
        ExpressionBackend.Outcome outcome = NativeExpressionBackend.INSTANCE.start(event, plan.actor(), recipients);
        STATS.count("native_" + outcome.name().toLowerCase(java.util.Locale.ROOT));
        if (outcome != ExpressionBackend.Outcome.STARTED) {
            return false;
        }
        ExpressionBackend.Outcome hsOutcome = HeartsteadExpressionBackend.INSTANCE.mirrorFromDirector(event, plan.actor());
        if (hsOutcome != ExpressionBackend.Outcome.UNAVAILABLE) {
            STATS.count("heartstead_" + hsOutcome.name().toLowerCase(java.util.Locale.ROOT));
        }
        ACTIVE.put(actorId, new Active(withRecipients(event, recipients), rank));
        QUEUED.remove(actorId);
        if (plan.spendLimits()) {
            COOLDOWNS.record(actorId, plan.participant().getUUID(), group,
                    plan.rule().map(ExpressionRule::cooldownTicks).orElse(-1), plan.profile().id(), now, limits);
        }
        if (McaConversationsConfig.expressionDebug()) {
            McaConversations.LOGGER.info("[expression] {} plays {} ({}, {} recipient(s))", actorId,
                    plan.profile().id(), plan.trigger().key(), recipients.size());
        }
        return true;
    }

    private static ExpressionEvent event(Plan plan, long now) {
        UUID actorId = plan.actor().getUUID();
        long seq = ACTOR_SEQ.merge(actorId, 1L, Long::sum);
        List<String> fallbacks = new ArrayList<>();
        List<ExpressionProfile> chain = ContentOperation.bundle().expressions().chain(plan.profile().id());
        for (int i = 1; i < chain.size() && fallbacks.size() < 4; i++) {
            fallbacks.add(chain.get(i).id());
        }
        int mask = plan.profile().boneMask();
        if (moving(plan.actor())) {
            mask &= ~(ExpressionBone.RIGHT_LEG.bit() | ExpressionBone.LEFT_LEG.bit());
        }
        return new ExpressionEvent(nextEventId++, ServerEpoch.current(), actorId, plan.actor().getId(), seq,
                plan.profile().id(), fallbacks, mask, now, plan.profile().maxDurationTicks(), plan.trigger(),
                plan.participant().getUUID(), List.of(), plan.publicEvent());
    }

    private static ExpressionEvent withRecipients(ExpressionEvent event, List<ServerPlayer> recipients) {
        List<UUID> ids = new ArrayList<>(recipients.size());
        recipients.forEach(player -> ids.add(player.getUUID()));
        return new ExpressionEvent(event.eventId(), event.epoch(), event.actor(), event.entityId(), event.actorSeq(),
                event.profile(), event.fallbacks(), event.boneMask(), event.startTick(), event.duration(),
                event.trigger(), event.participant(), ids, event.publicEvent());
    }

    /** The participant, and for a public event every other player close enough to have overheard. */
    private static List<ServerPlayer> recipients(Plan plan) {
        List<ServerPlayer> out = new ArrayList<>();
        out.add(plan.participant());
        if (plan.publicEvent() && plan.actor().level() instanceof ServerLevel level) {
            double radius = Math.min(MAX_PUBLIC_RADIUS, McaConversationsConfig.chatModeAddressedRadius());
            double r2 = radius * radius;
            for (ServerPlayer other : level.players()) {
                if (other != plan.participant() && !other.isSpectator() && other.distanceToSqr(plan.actor()) <= r2) {
                    out.add(other);
                }
            }
        }
        return out;
    }

    // --- gates and facts -------------------------------------------------------------------------

    /** A short reason the villager cannot gesture now, or null. Pure reads; nothing is spent. */
    static String actorRefusal(Entity actor, ServerPlayer participant) {
        if (!(actor instanceof LivingEntity living) || !living.isAlive() || actor.isRemoved()
                || !(actor.level() instanceof ServerLevel)) {
            return "actor_gone";
        }
        if (participant == null || participant.level() != actor.level()
                || participant.distanceToSqr(actor) > MAX_PARTICIPANT_DISTANCE * MAX_PARTICIPANT_DISTANCE) {
            return "participant_away";
        }
        if (McaCompat.ageGroup(actor) == AgeGroup.BABY) {
            return "baby";
        }
        BusyState busy = BusyState.of(actor, participant.getUUID());
        if (busy.isHard()) {
            return "busy_" + busy.key();
        }
        MinecraftServer server = actor.getServer();
        long overworldTime = server == null ? 0L : server.overworld().getGameTime();
        if (ConversationDanger.lockedOut(actor.getUUID(), overworldTime)) {
            return "danger_lockout";
        }
        try {
            if (Townstead.active() && Townstead.bridge().isReactionLocked(actor, actor.level().getGameTime())) {
                return "townstead_reaction_lock";
            }
        } catch (Throwable ignored) {
            // An unreadable lock is not a lock; the client still yields to any pose Townstead applies.
        }
        return null;
    }

    private static ExpressionContext context(ExpressionTrigger trigger, Optional<String> semantic,
                                             Optional<String> profile, Entity villager, ServerPlayer player) {
        return new ExpressionContext(trigger, semantic, profile, true, band(villager, player),
                romanticEligible(villager, player), expressive(), personality(villager));
    }

    static String band(Entity villager, ServerPlayer player) {
        try {
            RelationshipBand band = Relationships.bandOf(villager, player);
            return band == null ? RelationshipBand.STRANGER.key() : band.key();
        } catch (Throwable t) {
            return RelationshipBand.STRANGER.key();
        }
    }

    /**
     * Adult, the player's spouse or partner by MCA's own relationship, and no rupture between them.
     * Anything unreadable is false: an unknown age or relationship never gets a romantic gesture.
     */
    public static boolean romanticEligible(Entity villager, ServerPlayer player) {
        try {
            if (McaCompat.ageGroup(villager) != AgeGroup.ADULT) {
                return false;
            }
            SocialFacts facts = Relationships.facts(villager, player);
            return facts.roles().spouse() && !facts.rupture();
        } catch (Throwable t) {
            return false;
        }
    }

    private static String personality(Entity villager) {
        try {
            return McaCompat.getPersonality(villager).map(Personalities::canonical).orElse("");
        } catch (Throwable t) {
            return "";
        }
    }

    /** The hands holding something, honouring a left-handed villager. */
    static Set<ExpressionProfile.Hand> occupiedHands(Entity actor) {
        Set<ExpressionProfile.Hand> out = EnumSet.noneOf(ExpressionProfile.Hand.class);
        if (actor instanceof LivingEntity living) {
            boolean leftHanded = actor instanceof Mob mob && mob.getMainArm() == HumanoidArm.LEFT;
            if (!living.getMainHandItem().isEmpty()) {
                out.add(leftHanded ? ExpressionProfile.Hand.LEFT : ExpressionProfile.Hand.RIGHT);
            }
            if (!living.getOffhandItem().isEmpty()) {
                out.add(leftHanded ? ExpressionProfile.Hand.RIGHT : ExpressionProfile.Hand.LEFT);
            }
            if (living.isUsingItem()) {
                out.add(ExpressionProfile.Hand.RIGHT);
                out.add(ExpressionProfile.Hand.LEFT);
            }
        }
        return out;
    }

    /** Walking: horizontal movement this tick, or a path in progress. Legs are never taken from a walker. */
    static boolean moving(Entity actor) {
        if (actor.getDeltaMovement().horizontalDistanceSqr() > 0.0025D) {
            return true;
        }
        return actor instanceof Mob mob && mob.getNavigation().isInProgress();
    }

    private static boolean outcomesAllowed() {
        return McaConversationsConfig.outcomeExpressionsOn();
    }

    private static boolean ambientAllowed() {
        return McaConversationsConfig.ambientExpressionsEnabled();
    }

    private static boolean expressive() {
        return McaConversationsConfig.expressionIntensity() == ExpressionPolicy.Intensity.EXPRESSIVE;
    }

    private static ExpressionPolicy.Backend backend() {
        return McaConversationsConfig.expressionBackend();
    }

    static long seed(long occurrence, UUID actor) {
        return occurrence * 0x9E3779B97F4A7C15L ^ actor.getMostSignificantBits() ^ Long.rotateLeft(
                actor.getLeastSignificantBits(), 17);
    }

    // --- lifecycle --------------------------------------------------------------------------------

    /**
     * Every tick: expire joins, retire finished expressions, answer the players' emotes Emotecraft
     * reported, start a queued one whose turn came.
     */
    public static void tick(MinecraftServer server, long now) {
        JOIN.expire(now);
        PlayerEmoteResponses.drain(server, now);
        ACTIVE.values().removeIf(active -> active.event().endTick() <= now);
        if (QUEUED.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, Queued> entry : new ArrayList<>(QUEUED.entrySet())) {
            Queued queued = entry.getValue();
            if (now - queued.at() > QUEUE_TTL_TICKS) {
                QUEUED.remove(entry.getKey());
                STATS.count("queue_discarded");
                continue;
            }
            if (!ACTIVE.containsKey(entry.getKey())) {
                QUEUED.remove(entry.getKey());
                if (actorRefusal(queued.plan().actor(), queued.plan().participant()) == null) {
                    start(queued.plan(), queued.plan().actor().level().getGameTime());
                }
            }
        }
    }

    /**
     * The villager is in danger, dying or leaving: its expression stops now, with no easing, and
     * nothing pending for it may play later (handoff §4.4).
     */
    public static void interrupt(UUID actor, ExpressionBackend.StopReason reason) {
        if (actor == null) {
            return;
        }
        QUEUED.remove(actor);
        JOIN.dropActor(actor);
        Active active = ACTIVE.remove(actor);
        if (active != null) {
            stop(active.event(), reason);
        }
    }

    /** The player's conversation ended or was taken over: nothing of theirs may join later. */
    public static void conversationEnded(UUID player) {
        if (player != null) {
            JOIN.dropPlayer(player);
            QUEUED.values().removeIf(queued -> player.equals(queued.plan().participant().getUUID()));
        }
    }

    public static void playerLeft(UUID player) {
        conversationEnded(player);
        COOLDOWNS.forgetPlayer(player);
        PlayerEmoteResponses.forget(player);
    }

    /** A content reload: playing events finish on their own; nothing pending survives the swap. */
    public static void contentReloaded() {
        JOIN.clear();
        QUEUED.clear();
    }

    public static void reset() {
        JOIN.clear();
        COOLDOWNS.clear();
        ACTIVE.clear();
        QUEUED.clear();
        ACTOR_SEQ.clear();
        STATS.reset();
        PlayerEmoteResponses.reset();
        nextEventId = 1L;
    }

    private static void stop(ExpressionEvent event, ExpressionBackend.StopReason reason) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        List<ServerPlayer> recipients = new ArrayList<>(event.recipients().size());
        for (UUID id : event.recipients()) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                recipients.add(player);
            }
        }
        NativeExpressionBackend.INSTANCE.stop(event, recipients, reason);
        STATS.count("stopped_" + reason.name().toLowerCase(java.util.Locale.ROOT));
    }

    // --- diagnostics ------------------------------------------------------------------------------

    public static Map<String, Long> stats() {
        return STATS.snapshot();
    }

    public static int pendingJoins() {
        return JOIN.pending();
    }

    public static int activeCount() {
        return ACTIVE.size();
    }

    /** What {@code /conversations expressions inspect} prints for one villager. */
    public static List<String> inspect(Entity actor, ServerPlayer viewer) {
        List<String> lines = new ArrayList<>();
        UUID id = actor.getUUID();
        long now = actor.level().getGameTime();
        Active active = ACTIVE.get(id);
        if (active != null && active.event().endTick() > now) {
            ExpressionEvent event = active.event();
            lines.add("playing " + event.profile() + " (" + event.trigger().key() + "), " + (now - event.startTick())
                    + "/" + event.duration() + " ticks, bones " + ExpressionBone.fromMask(event.boneMask())
                    + ", " + (event.publicEvent() ? "public" : "participant only"));
        } else {
            lines.add("no expression playing");
        }
        for (ExpressionTrigger.Group group : ExpressionTrigger.Group.values()) {
            lines.add("cooldown " + group.key() + ": " + COOLDOWNS.remaining(id, group, now) + " ticks");
        }
        lines.add("recent profiles: " + COOLDOWNS.recentProfiles(id));
        String refusal = actorRefusal(actor, viewer);
        lines.add("would gesture toward you now: " + (refusal == null ? "yes" : "no (" + refusal + ")"));
        lines.add("band toward you: " + band(actor, viewer) + ", romantic context: " + romanticEligible(actor, viewer));
        return lines;
    }

    private static <K, V> Map<K, V> lru(int max) {
        return new LinkedHashMap<>(64, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > max;
            }
        };
    }
}
