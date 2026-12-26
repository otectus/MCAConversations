package dev.otectus.mcaconversations.social.activity;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.api.v1.model.ActivityMicroChoice;
import dev.otectus.mcaconversations.api.v1.model.ActivitySessionView;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.api.v1.spi.SocialGameAdapter;
import dev.otectus.mcaconversations.compat.Heartstead;
import dev.otectus.mcaconversations.compat.policy.AudienceNames;
import dev.otectus.mcaconversations.compat.policy.CorrespondencePolicy;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import dev.otectus.mcaconversations.network.SocialActivityHudS2CPacket;
import dev.otectus.mcaconversations.scene.BusyState;
import dev.otectus.mcaconversations.social.CanonicalActorIds;
import dev.otectus.mcaconversations.social.heartstead.HeartsteadActivityAdapters;
import dev.otectus.mcaconversations.social.invitation.InvitationKind;
import dev.otectus.mcaconversations.social.invitation.InvitationRecord;
import dev.otectus.mcaconversations.social.invitation.InvitationState;
import dev.otectus.mcaconversations.social.journal.SocialJournalService;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.relationship.RelationshipRecord;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The player's way into {@link SocialActivityOrchestrator}: begins an accepted invitation or a game,
 * offers its choices, and reports how it ended.
 *
 * <p>The choices go out as clickable chat lines running {@code /conversations activity ...}, so an
 * activity plays the same whichever dialogue menu the player uses. Server thread only.
 */
public final class SharedActivityService {

    public static final String CHESS = "chess";
    public static final String DICE = "dice";
    private static final String KEY = "mcaconversations.activity.";
    private static final String COMMAND = "/conversations activity ";

    /** Why an activity did or did not start. */
    public enum Outcome {
        STARTED, DISABLED, NOT_ACCEPTED, TOO_EARLY, ALREADY_ACTIVE, NOT_HERE, BUSY, CAPACITY, PLAYED_TODAY, UNAVAILABLE;

        /** The line that tells the player, empty for {@link #STARTED}. */
        public Optional<String> refusalKey() {
            return this == STARTED ? Optional.empty()
                    : Optional.of(KEY + "refused." + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    private SharedActivityService() {
    }

    // --- starting ---------------------------------------------------------------------------------

    /** Begins the accepted invitation {@code invitationId} with its villager, who must be nearby. */
    public static Outcome begin(ServerPlayer player, UUID invitationId) {
        if (player == null || player.getServer() == null || invitationId == null) {
            return Outcome.UNAVAILABLE;
        }
        return report(player, tryBegin(player, invitationId));
    }

    /** Begins the first accepted invitation whose villager is nearby. */
    public static Outcome beginNearest(ServerPlayer player) {
        if (player == null || player.getServer() == null) {
            return Outcome.UNAVAILABLE;
        }
        Outcome last = Outcome.NOT_ACCEPTED;
        for (InvitationRecord invitation : SocialLifeSavedData.get(player.getServer()).allInvitations()) {
            if (invitation.state() == InvitationState.ACCEPTED
                    && invitation.participantIds().contains(player.getUUID())) {
                last = tryBegin(player, invitation.invitationId());
                if (last != Outcome.NOT_HERE && last != Outcome.TOO_EARLY) {
                    break;
                }
            }
        }
        return report(player, last);
    }

    private static Outcome tryBegin(ServerPlayer player, UUID invitationId) {
        if (!McaConversationsConfig.enableSharedActivities()) {
            return Outcome.DISABLED;
        }
        MinecraftServer server = player.getServer();
        InvitationRecord invitation = SocialLifeSavedData.get(server).invitation(invitationId).orElse(null);
        Outcome ready = readiness(invitation, player.getUUID(), WorldClock.gameDay(server), WorldClock.gameTime(server));
        if (ready != Outcome.STARTED) {
            return ready;
        }
        SocialActivityOrchestrator.registerBuiltInAdapters();
        ResourceLocation activity = activityFor(invitation.kind(), invitation.topicOrActivityId(),
                id -> SocialExtensionRegistry.instance().activityAdapter(id).isPresent());
        Optional<ResourceLocation> outing = Heartstead.active()
                ? HeartsteadActivityAdapters.outingFor(invitation.kind()) : Optional.empty();
        return start(player, invitation.issuerVillagerId(),
                outing.filter(id -> !id.equals(activity)).map(id -> List.of(id, activity)).orElse(List.of(activity)),
                Optional.of(invitationId));
    }

    /** Whether {@code invitation} may begin for this player now: {@link Outcome#STARTED} means yes. */
    public static Outcome readiness(InvitationRecord invitation, UUID playerId, long today, long nowTick) {
        if (invitation == null || playerId == null || !invitation.participantIds().contains(playerId)
                || invitation.state() != InvitationState.ACCEPTED
                || today > invitation.expiryDay()
                || invitation.windowEndTick().filter(end -> nowTick > end).isPresent()) {
            return Outcome.NOT_ACCEPTED;
        }
        return invitation.windowStartTick().filter(start -> nowTick < start).isPresent()
                ? Outcome.TOO_EARLY : Outcome.STARTED;
    }

    /**
     * The activity an invitation leads to: the one it names when an adapter provides it, otherwise
     * the built-in one that fits its kind.
     */
    public static ResourceLocation activityFor(InvitationKind kind, ResourceLocation named,
                                               Predicate<ResourceLocation> provided) {
        if (named != null && provided.test(named)) {
            return named;
        }
        String path = switch (kind) {
            case DINNER -> "share_meal";
            case FAMILY_VISIT, PRIVATE_TALK -> "sit_together";
            case WEDDING -> "informal_celebration";
            case APPRENTICESHIP_DISCUSSION, MERCHANT_MEETING, WORKSHOP_TOUR, CRAFT_COMMISSION -> "exchange_stories";
            case TAVERN_EVENING -> "tavern_drinks";
            case FISHING_TRIP -> "fishing";
            case SUNSET_WATCH -> "watch_sun";
            case CAMPFIRE_GATHERING -> "campfire_chat";
            case WALK -> "short_walk";
            case CEREMONY -> "visit_gathering_place";
        };
        return ResourceLocation.tryBuild("mcaconversations", path);
    }

    /** Starts a game with {@code villagerId}. Each game counts once per villager and day. */
    public static Outcome play(ServerPlayer player, UUID villagerId, String game) {
        if (player == null || player.getServer() == null || villagerId == null
                || !(CHESS.equals(game) || DICE.equals(game))) {
            return Outcome.UNAVAILABLE;
        }
        if (!McaConversationsConfig.enableSharedActivities()) {
            return report(player, Outcome.DISABLED);
        }
        if (playedOn(RelationshipSavedData.get(player.getServer()).peek(villagerId, player.getUUID()).orElse(null),
                game, WorldClock.gameDay(player.getServer()))) {
            return report(player, Outcome.PLAYED_TODAY);
        }
        return report(player, start(player, villagerId,
                List.of(ResourceLocation.tryBuild("mcaconversations", game)), Optional.empty()));
    }

    /** Starts a game with the closest villager in reach. */
    public static Outcome playNearest(ServerPlayer player, String game) {
        if (player == null || player.serverLevel() == null) {
            return Outcome.UNAVAILABLE;
        }
        return player.serverLevel().getEntities(player, player.getBoundingBox().inflate(8.0D),
                        e -> e.isAlive() && CanonicalActorIds.isSocialActor(e)).stream()
                .min(Comparator.comparingDouble(player::distanceToSqr))
                .map(host -> play(player, CanonicalActorIds.of(host), game))
                .orElseGet(() -> report(player, Outcome.NOT_HERE));
    }

    /** True when a finished {@code game} is already on record for {@code today}. */
    public static boolean playedOn(RelationshipRecord relationship, String game, long today) {
        return relationship != null && relationship.playHabits().stream()
                .anyMatch(habit -> habit.gameId().equalsIgnoreCase(game) && habit.updatedDay() >= today);
    }

    /** Starts the first of {@code activities} that is willing to start. */
    private static Outcome start(ServerPlayer player, UUID hostId, List<ResourceLocation> activities,
                                 Optional<UUID> invitationId) {
        ServerLevel level = player.serverLevel();
        if (SocialActivityOrchestrator.activeSessionForPlayer(player.getUUID()).isPresent()) {
            return Outcome.ALREADY_ACTIVE;
        }
        Entity host = SocialActivityOrchestrator.findHost(level, hostId, player);
        if (host == null || !player.isAlive() || player.isSpectator()
                || player.distanceToSqr(host) > SocialActivityOrchestrator.ACTIVITY_MAX_DISTANCE_SQ) {
            return Outcome.NOT_HERE;
        }
        if (!CanonicalActorIds.isSocialActor(host)
                || !CorrespondencePolicy.contact(level.getServer(), hostId, player.getUUID()).allowed()) {
            return Outcome.UNAVAILABLE;
        }
        if (BusyState.of(host, player).isHard() || SocialActivityOrchestrator.isInActiveSession(hostId)) {
            return Outcome.BUSY;
        }
        if (SocialActivityOrchestrator.atCapacity()) return Outcome.CAPACITY;
        for (ResourceLocation activity : activities) {
            // An outing or a walk leaves the spot it began at; everything else stays near it.
            Optional<BlockPos> location = activity.getPath().endsWith("walk") || activity.getPath().startsWith("heartstead_stroll")
                    ? Optional.empty() : Optional.of(host.blockPosition());
            Optional<ActivitySessionView> session = SocialActivityOrchestrator.startSession(
                    level, activity, hostId, Set.of(player.getUUID()), location, invitationId);
            if (session.isPresent()) {
                SocialJournalService.markPlayerDirty(player.getUUID());
                prompt(player, session.get());
                return Outcome.STARTED;
            }
        }
        return Outcome.UNAVAILABLE;
    }

    private static Outcome report(ServerPlayer player, Outcome outcome) {
        outcome.refusalKey().ifPresent(key ->
                player.sendSystemMessage(Component.translatable(key).withStyle(ChatFormatting.GRAY)));
        if (outcome == Outcome.ALREADY_ACTIVE) {
            SocialActivityOrchestrator.activeSessionForPlayer(player.getUUID())
                    .ifPresent(session -> prompt(player, session));
        }
        return outcome;
    }

    // --- playing ----------------------------------------------------------------------------------

    /** Chat and both GUI actions carry the exact session and the step that was displayed. */
    public static boolean choose(ServerPlayer player, UUID sessionId, int step, String choiceId) {
        ActivitySessionView session = own(player, sessionId, step).orElse(null);
        if (session == null) {
            return false;
        }
        ServerLevel level = player.serverLevel();
        boolean game = SocialExtensionRegistry.instance().gameAdapter(session.activityId()).isPresent();
        boolean accepted = game
                ? SocialActivityOrchestrator.submitGameMove(level, session.sessionId(), player, choiceId)
                        .map(SocialGameAdapter.GameMoveResult::accepted).orElse(false)
                : SocialActivityOrchestrator.selectMicroChoice(level, session.sessionId(), player, choiceId).isPresent();
        if (accepted) {
            SocialJournalService.markPlayerDirty(player.getUUID());
            SocialActivityOrchestrator.getSession(session.sessionId()).ifPresent(next -> {
                for (UUID id : next.participantIds()) {
                    ServerPlayer participant = level.getServer().getPlayerList().getPlayer(id);
                    if (participant != null) prompt(participant, next);
                }
            });
        }
        return accepted;
    }

    /** Stops the activity without reward or penalty; an accepted invitation stays accepted. */
    public static boolean cancel(ServerPlayer player, UUID sessionId, int step) {
        return own(player, sessionId, step)
                .map(session -> SocialActivityOrchestrator.cancelSession(
                        player.getServer(), session.sessionId(), player.getUUID()))
                .orElse(false);
    }

    private static Optional<ActivitySessionView> own(ServerPlayer player, UUID sessionId, int step) {
        if (player == null || player.getServer() == null || player.hasDisconnected() || player.isSpectator()
                || !player.isAlive() || sessionId == null) return Optional.empty();
        return SocialActivityOrchestrator.getSession(sessionId)
                .filter(s -> matches(s, player.getUUID(), sessionId, step))
                .filter(s -> SocialActivityOrchestrator.isCurrent(player, sessionId));
    }

    static boolean matches(ActivitySessionView session, UUID player, UUID id, int step) {
        return "active".equals(session.state()) && session.sessionId().equals(id)
                && player != null && session.participantIds().contains(player)
                && step == session.progressSteps() && step < session.targetSteps();
    }

    public static boolean handleAction(ServerPlayer player, Optional<UUID> target, String argument, boolean stop) {
        if (target.isEmpty() || argument == null) return false;
        int split = argument.indexOf(':');
        if (stop ? split >= 0 : split <= 0) return false;
        final int step;
        try {
            step = Integer.parseInt(stop ? argument : argument.substring(0, split));
        } catch (NumberFormatException invalidStep) {
            return false;
        }
        return stop ? cancel(player, target.get(), step)
                : choose(player, target.get(), step, argument.substring(split + 1));
    }

    // --- telling the player -----------------------------------------------------------------------

    /** Offers to begin an invitation the player just accepted. */
    public static void offerBegin(ServerPlayer player, UUID invitationId) {
        if (player == null || player.getServer() == null || !McaConversationsConfig.enableSharedActivities()) {
            return;
        }
        SocialLifeSavedData.get(player.getServer()).invitation(invitationId).ifPresent(invitation ->
                player.sendSystemMessage(Component.translatable(KEY + "ready",
                                Component.translatable("mcaconversations.invitation." + invitation.kind().key()))
                        .append(" ").append(button(KEY + "button.begin", "begin " + invitationId, ChatFormatting.GREEN))));
    }

    /** Shows the running activity and what the player can do next. */
    public static void prompt(ServerPlayer player, ActivitySessionView session) {
        sendHud(player, session);
        Entity host = SocialActivityOrchestrator.findHost(player.serverLevel(), session.hostVillagerId(), player);
        MutableComponent out = Component.translatable(KEY + "prompt", title(session.activityId()),
                nameFor(player, host), session.progressSteps() + 1, session.targetSteps())
                .withStyle(ChatFormatting.GOLD);
        String turn = session.sessionId() + " " + session.progressSteps();
        for (ActivityMicroChoice choice : SocialActivityOrchestrator.availableMicroChoices(session.activityId())) {
            out.append("\n").append(button(choice.labelKey(), "choose " + turn + " " + choice.choiceId(), ChatFormatting.WHITE));
        }
        out.append("\n").append(button(KEY + "button.stop", "cancel " + turn, ChatFormatting.GRAY));
        player.sendSystemMessage(out);
    }

    /** Called by the orchestrator whenever a session ends, whatever ended it. */
    static void onEnded(MinecraftServer server, ActivitySessionView session, boolean completed) {
        if (server == null) {
            return;
        }
        for (UUID participant : session.participantIds()) {
            ServerPlayer player = server.getPlayerList().getPlayer(participant);
            if (player == null || player.hasDisconnected()) {
                continue;
            }
            sendHud(player, session);
            player.sendSystemMessage(Component.translatable(KEY + (completed ? "finished" : "stopped"),
                    title(session.activityId())).withStyle(ChatFormatting.GRAY));
            SocialJournalService.markPlayerDirty(participant);
        }
    }

    static void narrate(ServerPlayer player, Component line) {
        player.sendSystemMessage(line.copy().withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }

    private static void sendHud(ServerPlayer player, ActivitySessionView session) {
        ConversationsNetwork.sendActivityHud(player, new SocialActivityHudS2CPacket(
                session.sessionId(),
                session.activityId().toString(),
                SocialActivityHudS2CPacket.encodeStateKey(session.state(), session.hostVillagerId()),
                session.progressSteps(),
                session.targetSteps()));
    }

    private static Component title(ResourceLocation activityId) {
        SocialExtensionRegistry registry = SocialExtensionRegistry.instance();
        return registry.activityAdapter(activityId).map(adapter -> adapter.spec().title())
                .or(() -> registry.gameAdapter(activityId).map(adapter -> adapter.spec().title()))
                .orElseGet(() -> Component.translatable(KEY + activityId.getPath()));
    }

    private static Component nameFor(ServerPlayer player, Entity host) {
        return host == null ? AudienceNames.neutral()
                : AudienceNames.forViewer(player, host.getName().getString())
                        .<Component>map(Component::literal).orElseGet(AudienceNames::neutral);
    }

    private static MutableComponent button(String labelKey, String command, ChatFormatting color) {
        return Component.literal("[").append(Component.translatable(labelKey)).append("]")
                .withStyle(style -> style.withColor(color)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, COMMAND + command))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                Component.translatable(KEY + "button.hover"))));
    }
}
