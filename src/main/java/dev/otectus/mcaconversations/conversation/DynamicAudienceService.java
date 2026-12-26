package dev.otectus.mcaconversations.conversation;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.attention.AttentionService;
import dev.otectus.mcaconversations.compat.KingdomAudienceBridge;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.TownsteadStoryPolicy;
import dev.otectus.mcaconversations.expression.ExpressionDirector;
import dev.otectus.mcaconversations.history.History;
import dev.otectus.mcaconversations.network.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-authoritative coordinator for MCA: Kingdoms dynamic governance audiences inside an active
 * MCA: Conversations session (protocol 11, 0.6.0 §9.1–§9.3).
 *
 * <p>Shares {@link HandleAuthority}, {@link ConversationPresence}, {@link ConversationDistancePolicy},
 * {@link EngagementPolicy}, {@link TownsteadStoryPolicy}, and {@link ContentGeneration}. Never falls
 * through to MCA's answer executor or static {@code realm_action}. Records social contact memory ONLY
 * after a verified {@code APPLIED} outcome — never on previews, hovers, backouts, duplicates, refusals,
 * or read-only checks.
 */
public final class DynamicAudienceService {

    private record ActiveSession(UUID sessionId, UUID villagerId, long lastRevision, long contentGeneration,
                                 KingdomAudienceBridge.PageView latestPage) {
    }

    private static final long RATE_WINDOW_TICKS = 20L;
    private static final int RATE_BURST_MAX = 10;
    private static final Map<UUID, ActiveSession> ACTIVE = new ConcurrentHashMap<>();
    private static final Map<UUID, long[]> REQUEST_RATE = new ConcurrentHashMap<>();

    private DynamicAudienceService() {
    }

    /** Called when Conversations accepts and opens a villager discussion. Sends initial tabs if Kingdoms is active. */
    public static void onConversationOpened(ServerPlayer player, ConversationRef ref, ConversationSession.Frontend frontend) {
        if (player == null || ref == null || !ref.identified() || ref.villagerId() == null) {
            return;
        }
        if (!KingdomAudienceBridge.isAvailable() || player.getServer() == null) {
            return;
        }
        if (!KingdomAudienceBridge.capabilities(player.getServer()).allowsRead()) {
            return;
        }
        Entity speaker = resolveSpeaker(player, ref, frontend);
        if (speaker == null) {
            return;
        }
        KingdomAudienceBridge.PageView page = KingdomAudienceBridge.open(player, speaker, ref.sessionId());
        if (!page.ok() || page.categories().isEmpty()) {
            ACTIVE.remove(player.getUUID());
            return;
        }
        ACTIVE.put(player.getUUID(), new ActiveSession(
                ref.sessionId(), speaker.getUUID(), page.pageRevision(), ContentGeneration.current(), page));
        AttentionService.markKingdomsOfferConsumed(player, speaker);
        ConversationsNetwork.sendDynamicAudiencePage(player, DynamicAudiencePageS2C.fromBridge(ref, page));
    }

    /** Called when Conversations ends a discussion or a player logs out. */
    public static void onConversationClosed(ServerPlayer player, ConversationRef ref, String reason) {
        if (player == null) return;
        ActiveSession existing = ACTIVE.get(player.getUUID());
        if (existing != null && (ref == null || !ref.identified() || existing.sessionId().equals(ref.sessionId()))) {
            ACTIVE.remove(player.getUUID());
            KingdomAudienceBridge.close(player, existing.sessionId());
            if (!player.hasDisconnected()) {
                ConversationsNetwork.sendDynamicAudienceClear(player,
                        new DynamicAudienceClearS2C(ref != null ? ref : new ConversationRef(existing.sessionId(), existing.villagerId()),
                                existing.lastRevision(), reason == null ? "closed" : reason));
            }
        }
    }

    /** Clears active governance session and rate-limit state when a player disconnects. */
    public static void onPlayerLogout(ServerPlayer player) {
        if (player == null) return;
        REQUEST_RATE.remove(player.getUUID());
        ActiveSession existing = ACTIVE.remove(player.getUUID());
        if (existing != null) {
            KingdomAudienceBridge.close(player, existing.sessionId());
        }
    }

    public static void clearServerState() {
        ACTIVE.clear();
        REQUEST_RATE.clear();
    }

    private static boolean allowRequest(ServerPlayer player) {
        if (player == null || player.getServer() == null) {
            return false;
        }
        long nowTick = dev.otectus.mcaconversations.util.WorldClock.gameTime(player.getServer());
        long[] state = REQUEST_RATE.computeIfAbsent(player.getUUID(), k -> new long[]{nowTick, 0L});
        synchronized (state) {
            if (nowTick < state[0] || (nowTick - state[0]) >= RATE_WINDOW_TICKS) {
                state[0] = nowTick;
                state[1] = 1L;
                return true;
            }
            if (state[1] >= RATE_BURST_MAX) {
                return false;
            }
            state[1]++;
            return true;
        }
    }

    /** Server-side lookup of the player's latest active dynamic page (used by chat mode router). */
    public static Optional<KingdomAudienceBridge.PageView> currentPageFor(UUID playerId, UUID villagerId) {
        ActiveSession s = ACTIVE.get(playerId);
        if (s == null || (villagerId != null && !villagerId.equals(s.villagerId()))) {
            return Optional.empty();
        }
        return Optional.ofNullable(s.latestPage());
    }

    /** Opens or refreshes a dynamic audience page for an already-addressed chat turn. */
    public static Optional<KingdomAudienceBridge.PageView> openForChat(ServerPlayer player, Entity speaker, UUID sessionId) {
        if (player == null || speaker == null || sessionId == null || player.getServer() == null) {
            return Optional.empty();
        }
        if (!KingdomAudienceBridge.isAvailable() || !KingdomAudienceBridge.capabilities(player.getServer()).allowsRead()) {
            return Optional.empty();
        }
        if (!TownsteadStoryPolicy.genericAllowed(speaker, player)) {
            return Optional.empty();
        }
        KingdomAudienceBridge.PageView page = KingdomAudienceBridge.open(player, speaker, sessionId);
        if (!page.ok() || page.categories().isEmpty()) {
            return Optional.empty();
        }
        ACTIVE.put(player.getUUID(), new ActiveSession(
                sessionId, speaker.getUUID(), page.pageRevision(), ContentGeneration.current(), page));
        return Optional.of(page);
    }

    /** Executes one validated choice inside an addressed chat turn (never bare yes / ambient). */
    public static Optional<KingdomAudienceBridge.PageView> selectForChat(ServerPlayer player, Entity speaker,
                                                                         UUID sessionId, long pageRevision,
                                                                         UUID choiceHandle, String optionalInput) {
        if (player == null || speaker == null || sessionId == null || choiceHandle == null) {
            return Optional.empty();
        }
        if (HandleAuthority.judgeFor(player.getUUID(), sessionId, speaker.getUUID()).stale()) {
            return Optional.empty();
        }
        if (!TownsteadStoryPolicy.genericAllowed(speaker, player)) {
            return Optional.empty();
        }
        KingdomAudienceBridge.PageView next = KingdomAudienceBridge.choose(
                player, speaker, sessionId, pageRevision, choiceHandle, optionalInput);
        if (next.ok()) {
            ACTIVE.put(player.getUUID(), new ActiveSession(
                    sessionId, speaker.getUUID(), next.pageRevision(), ContentGeneration.current(), next));
            recordMemoryIfCommitted(player, speaker, next);
        }
        return Optional.of(next);
    }

    public static void handleAction(ServerPlayer player, DynamicAudienceActionC2S msg) {
        if (player == null || player.hasDisconnected() || !player.isAlive() || player.isSpectator()) {
            return;
        }
        ConversationRef ref = msg.ref();
        if (msg.action() == DynamicAudienceActionC2S.Action.CLOSE) {
            onConversationClosed(player, ref, "client_close");
            return;
        }
        if (!allowRequest(player)) {
            return;
        }
        if (HandleAuthority.judgeFor(player.getUUID(), ref.sessionId(), ref.villagerId()).stale()) {
            ConversationsNetwork.sendDynamicAudienceClear(player, new DynamicAudienceClearS2C(ref, 0L, "obsolete_handle"));
            return;
        }
        ConversationHandle live = ConversationPresence.ofPlayer(player.getUUID()).orElse(null);
        ConversationRef effectiveRef = live != null ? ConversationRef.of(live) : ref;
        if (msg.action() == DynamicAudienceActionC2S.Action.CHECK) {
            if (!KingdomAudienceBridge.isAvailable() || live == null) return;
            ActiveSession cur = ACTIVE.get(player.getUUID());
            if (cur == null || cur.latestPage() == null || !cur.sessionId().equals(live.sessionId())) {
                return;
            }
            try {
                UUID opId = UUID.fromString(msg.arg().trim());
                UUID expectedOp = cur.latestPage().checkOperationId();
                if (expectedOp != null && !expectedOp.equals(opId)) {
                    return;
                }
                Map<String, Object> result = KingdomAudienceBridge.check(player, opId);
                String summary = String.valueOf(result.getOrDefault("summary", ""));
                if (!summary.isBlank()) {
                    var p = cur.latestPage();
                    KingdomAudienceBridge.PageView updated = new KingdomAudienceBridge.PageView(
                            true, p.pageRevision(), p.activeCategoryId(), p.activeSubjectKey(),
                            p.speakerLine(), summary, p.canBack(), p.backChoiceHandle(),
                            p.acceptsInput(), p.inputHint(), p.categories(), "INFO", opId,
                            p.handoffTarget(), p.handoffTaskId(), p.handoffPrefill(), "");
                    ACTIVE.put(player.getUUID(), new ActiveSession(
                            cur.sessionId(), cur.villagerId(), updated.pageRevision(), cur.contentGeneration(), updated));
                    ConversationsNetwork.sendDynamicAudiencePage(player, DynamicAudiencePageS2C.fromBridge(effectiveRef, updated));
                }
            } catch (IllegalArgumentException ignored) {
            }
            return;
        }
        // OPEN or CATEGORY refresh
        ConversationSession.Frontend frontend = live != null ? live.frontend() : ConversationSession.Frontend.GUI;
        Entity speaker = resolveSpeaker(player, effectiveRef, frontend);
        if (speaker == null || !effectiveRef.identified()) {
            ConversationsNetwork.sendDynamicAudienceClear(player, new DynamicAudienceClearS2C(effectiveRef, 0L, "speaker_unavailable"));
            return;
        }
        if (!KingdomAudienceBridge.isAvailable() || !KingdomAudienceBridge.capabilities(player.getServer()).allowsRead()) {
            ConversationsNetwork.sendDynamicAudienceClear(player, new DynamicAudienceClearS2C(effectiveRef, 0L, "unavailable"));
            return;
        }
        KingdomAudienceBridge.PageView page = null;
        if (msg.action() == DynamicAudienceActionC2S.Action.CATEGORY && !msg.arg().isBlank()) {
            ActiveSession cur = ACTIVE.get(player.getUUID());
            if (cur != null && cur.sessionId().equals(effectiveRef.sessionId()) && cur.latestPage() != null) {
                UUID switchHandle = findSwitchHandle(cur.latestPage(), msg.arg());
                if (switchHandle != null) {
                    page = KingdomAudienceBridge.choose(player, speaker, effectiveRef.sessionId(),
                            cur.lastRevision(), switchHandle, "");
                }
            }
        }
        if (page == null || !page.ok()) {
            page = KingdomAudienceBridge.open(player, speaker, effectiveRef.sessionId());
            if (page.ok() && msg.action() == DynamicAudienceActionC2S.Action.CATEGORY && !msg.arg().isBlank()
                    && !msg.arg().equals(page.activeCategoryId())) {
                UUID switchHandle = findSwitchHandle(page, msg.arg());
                if (switchHandle != null) {
                    KingdomAudienceBridge.PageView switched = KingdomAudienceBridge.choose(
                            player, speaker, effectiveRef.sessionId(), page.pageRevision(), switchHandle, "");
                    if (switched.ok()) page = switched;
                }
            }
        }
        if (!page.ok()) {
            ConversationsNetwork.sendDynamicAudienceClear(player, new DynamicAudienceClearS2C(effectiveRef, 0L, page.errorCode()));
            return;
        }
        ACTIVE.put(player.getUUID(), new ActiveSession(
                effectiveRef.sessionId(), speaker.getUUID(), page.pageRevision(), ContentGeneration.current(), page));
        ConversationsNetwork.sendDynamicAudiencePage(player, DynamicAudiencePageS2C.fromBridge(effectiveRef, page));
    }

    private static UUID findSwitchHandle(KingdomAudienceBridge.PageView page, String categoryId) {
        if (page == null || categoryId == null || categoryId.isBlank()) return null;
        for (var cat : page.categories()) {
            if (categoryId.equals(cat.id())) return cat.switchHandle();
        }
        return null;
    }

    public static void handleSelect(ServerPlayer player, DynamicAudienceSelectC2S msg) {
        if (player == null || player.hasDisconnected() || !player.isAlive() || player.isSpectator()) {
            return;
        }
        if (!allowRequest(player)) {
            return;
        }
        ConversationRef ref = msg.ref();
        if (HandleAuthority.judgeFor(player.getUUID(), ref.sessionId(), ref.villagerId()).stale()) {
            ConversationsNetwork.sendDynamicAudienceClear(player, new DynamicAudienceClearS2C(ref, msg.pageRevision(), "obsolete_handle"));
            return;
        }
        ConversationHandle live = ConversationPresence.ofPlayer(player.getUUID()).orElse(null);
        ConversationRef effectiveRef = live != null ? ConversationRef.of(live) : ref;
        if (!effectiveRef.identified()) {
            ConversationsNetwork.sendDynamicAudienceClear(player, new DynamicAudienceClearS2C(ref, msg.pageRevision(), "no_session"));
            return;
        }
        ActiveSession current = ACTIVE.get(player.getUUID());
        if (current != null && current.contentGeneration() != ContentGeneration.current()) {
            ACTIVE.remove(player.getUUID());
            KingdomAudienceBridge.close(player, current.sessionId());
            ConversationsNetwork.sendDynamicAudienceClear(player, new DynamicAudienceClearS2C(effectiveRef, msg.pageRevision(), "content_reloaded"));
            return;
        }
        ConversationSession.Frontend frontend = live != null ? live.frontend() : ConversationSession.Frontend.GUI;
        Entity speaker = resolveSpeaker(player, effectiveRef, frontend);
        if (speaker == null) {
            ConversationsNetwork.sendDynamicAudienceClear(player, new DynamicAudienceClearS2C(effectiveRef, msg.pageRevision(), "speaker_unavailable"));
            return;
        }
        if (!KingdomAudienceBridge.isAvailable()) {
            ConversationsNetwork.sendDynamicAudienceClear(player, new DynamicAudienceClearS2C(effectiveRef, msg.pageRevision(), "unavailable"));
            return;
        }
        KingdomAudienceBridge.PageView reply = KingdomAudienceBridge.choose(
                player, speaker, effectiveRef.sessionId(), msg.pageRevision(), msg.choiceHandle(), msg.optionalInput());
        if (!reply.ok()) {
            // Re-open fresh page in the player's active category if revision/state drifted.
            if ("stale_revision".equals(reply.errorCode()) || "stale_page".equals(reply.errorCode())
                    || "unknown_choice".equals(reply.errorCode()) || "stale_choice".equals(reply.errorCode())
                    || "session_expired".equals(reply.errorCode())) {
                String prevCat = current != null && current.latestPage() != null
                        ? current.latestPage().activeCategoryId() : "";
                KingdomAudienceBridge.PageView fresh = KingdomAudienceBridge.open(player, speaker, effectiveRef.sessionId());
                if (fresh.ok() && !prevCat.isBlank() && !prevCat.equals(fresh.activeCategoryId())) {
                    UUID switchHandle = findSwitchHandle(fresh, prevCat);
                    if (switchHandle != null) {
                        KingdomAudienceBridge.PageView switched = KingdomAudienceBridge.choose(
                                player, speaker, effectiveRef.sessionId(), fresh.pageRevision(), switchHandle, "");
                        if (switched.ok()) {
                            fresh = switched;
                        }
                    }
                }
                if (fresh.ok()) {
                    KingdomAudienceBridge.PageView withNotice = new KingdomAudienceBridge.PageView(
                            true, fresh.pageRevision(), fresh.activeCategoryId(), fresh.activeSubjectKey(),
                            fresh.speakerLine(),
                            reply.speakerLine().isBlank() ? "Options refreshed after state change." : reply.speakerLine(),
                            fresh.canBack(), fresh.backChoiceHandle(), fresh.acceptsInput(), fresh.inputHint(),
                            fresh.categories(), "REFUSED", null, "", "", fresh.handoffPrefill(), reply.errorCode());
                    ACTIVE.put(player.getUUID(), new ActiveSession(
                            effectiveRef.sessionId(), speaker.getUUID(), withNotice.pageRevision(), ContentGeneration.current(), withNotice));
                    ConversationsNetwork.sendDynamicAudiencePage(player, DynamicAudiencePageS2C.fromBridge(effectiveRef, withNotice));
                    return;
                }
            }
            ConversationsNetwork.sendDynamicAudienceClear(player, new DynamicAudienceClearS2C(effectiveRef, msg.pageRevision(), reply.errorCode()));
            return;
        }
        ACTIVE.put(player.getUUID(), new ActiveSession(
                effectiveRef.sessionId(), speaker.getUUID(), reply.pageRevision(), ContentGeneration.current(), reply));
        recordMemoryIfCommitted(player, speaker, reply);
        AttentionService.markKingdomsOfferConsumed(player, speaker);
        ConversationsNetwork.sendDynamicAudiencePage(player, DynamicAudiencePageS2C.fromBridge(effectiveRef, reply));
    }

    /**
     * Social memory & expression invariant (§9.3): credit contact ONLY when the owning Kingdoms service
     * returned a verified {@code APPLIED} outcome; record realm job/petition promises in {@link History}
     * on verified {@code APPLIED}/{@code PENDING} commitment references; and play non-intrusive body
     * language reactions on explicit decisions.
     */
    private static void recordMemoryIfCommitted(ServerPlayer player, Entity speaker, KingdomAudienceBridge.PageView reply) {
        if (reply == null) return;
        String outcome = reply.outcomeKind();
        if ("APPLIED".equalsIgnoreCase(outcome)) {
            try {
                Relationships.creditContact(speaker, player);
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("could not credit contact after committed audience outcome", t);
            }
            try {
                ExpressionDirector.stateTransition(speaker, player, ReactionSemantic.ACKNOWLEDGE);
            } catch (Throwable ignored) {
            }
        } else if ("PENDING".equalsIgnoreCase(outcome)) {
            try {
                ExpressionDirector.stateTransition(speaker, player, ReactionSemantic.ACKNOWLEDGE);
            } catch (Throwable ignored) {
            }
        } else if ("REFUSED".equalsIgnoreCase(outcome)) {
            try {
                ExpressionDirector.stateTransition(speaker, player, ReactionSemantic.BOUNDARY);
            } catch (Throwable ignored) {
            }
        }

        if ("APPLIED".equalsIgnoreCase(outcome) || "PENDING".equalsIgnoreCase(outcome)) {
            String commitRef = reply.handoffPrefill().getOrDefault("_commitRef", "").trim();
            int colon = commitRef.indexOf(':');
            if (colon > 0) {
                String kind = commitRef.substring(0, colon);
                String rawUuid = commitRef.substring(colon + 1);
                if (("petition".equals(kind) || "job".equals(kind)) && player.getServer() != null) {
                    try {
                        UUID refId = UUID.fromString(rawUuid);
                        long today = dev.otectus.mcaconversations.util.WorldClock.gameDay(player.getServer());
                        History.promiseRealm(speaker, player, kind, refId, today, "job".equals(kind) ? 3L : 2L);
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
    }

    private static Entity resolveSpeaker(ServerPlayer player, ConversationRef ref, ConversationSession.Frontend frontend) {
        if (player == null || ref == null || ref.villagerId() == null) {
            return null;
        }
        Entity villager = player.serverLevel().getEntity(ref.villagerId());
        if (villager == null || !villager.isAlive() || villager.isRemoved()
                || !McaCompat.isMcaVillager(villager)
                || !dev.otectus.mcaconversations.compat.Townstead.canTalk(villager)) {
            return null;
        }
        if (!TownsteadStoryPolicy.genericAllowed(villager, player)) {
            return null;
        }
        ConversationDistancePolicy policy = ConversationDistancePolicy.configured();
        if (frontend == ConversationSession.Frontend.GUI) {
            if (!ChoiceOutcome.of(EngagementPolicy.evaluate(player, villager, policy.continueDistanceSqr())).ok()) {
                return null;
            }
            if (McaCompat.isInteractingWith(villager).filter(player.getUUID()::equals).isEmpty()) {
                return null;
            }
        } else {
            double r = dev.otectus.mcaconversations.McaConversationsConfig.chatModeAddressedRadius();
            if (player.distanceToSqr(villager) > r * r) {
                return null;
            }
        }
        return villager;
    }
}
