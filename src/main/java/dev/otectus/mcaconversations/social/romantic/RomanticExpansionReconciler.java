package dev.otectus.mcaconversations.social.romantic;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.RomanticExpansion;
import dev.otectus.mcaconversations.compat.RomanticExpansionSnapshot;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
import dev.otectus.mcaconversations.social.invitation.InvitationManager;
import dev.otectus.mcaconversations.social.journal.SocialJournalService;
import dev.otectus.mcaconversations.social.memory.SocialMemoryService;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Authoritative state reconciler and confidant disclosure engine for Romantic Expansion.
 *
 * <p>Never mutates state inside raw cancelable event callbacks: runs on {@code server.execute(...)},
 * re-reads MCA {@code PlayerSaveData} and Romantic Expansion runtime truth, deduplicates callbacks
 * across providers, and enforces strict per-confidant privacy.
 */
public final class RomanticExpansionReconciler {

    private static final ResourceLocation SOURCE =
            ResourceLocation.tryBuild("mcaconversations", "romantic_expansion");

    private RomanticExpansionReconciler() {
    }

    /**
     * Reconciles live player partnership state on join/reconnect/refresh. Existing pre-2.0.3 or
     * already-partnered saves are seeded silently with zero retroactive celebrations.
     */
    public static void reconcilePlayer(@Nullable MinecraftServer server, @Nullable ServerPlayer player) {
        if (server == null || player == null) {
            return;
        }
        RomanticExpansionBridgeSavedData data = RomanticExpansionBridgeSavedData.get(server);
        McaCompat.PlayerPartnerView pv = McaCompat.playerPartner(player);
        long today = WorldClock.gameDay(server);
        long nowTick = WorldClock.gameTime(server);
        ReconcileOutcome outcome = reconcilePure(
                data,
                player.getUUID(),
                pv.partnerUuid().orElse(null),
                pv.relationshipState(),
                pv.marriedToPlayer(),
                pv.engagedWithPlayer(),
                today,
                false);
        if (McaConversationsConfig.romanticExpansionDebugLogging()) {
            McaConversations.LOGGER.info("Romantic Expansion reconcile: player={} state={} married={} separated={} occurrence={}",
                    player.getUUID(), pv.relationshipState(), outcome.marriedTransition(), outcome.separated(),
                    outcome.occurrence());
        }
        if (outcome.separated()) {
            InvitationManager.cancelRomanticInvitationsForPlayer(server, player.getUUID(), "separation");
            emitPrivateMilestone(player.getUUID(), outcome.previousPartnerUuid(),
                    "separation:" + outcome.occurrence(), today, nowTick);
        } else if (outcome.marriedTransition()) {
            emitPrivateMilestone(player.getUUID(), pv.partnerUuid().orElse(null),
                    "marriage:" + outcome.occurrence(), today, nowTick);
        }
    }

    public record ReconcileOutcome(boolean marriedTransition, boolean separated, int occurrence,
                                   @Nullable UUID previousPartnerUuid) {
    }

    /** Pure reconciliation helper directly unit-testable without live players. */
    public static ReconcileOutcome reconcilePure(
            RomanticExpansionBridgeSavedData data,
            UUID playerUuid,
            @Nullable UUID currentPartnerUuid,
            String rawState,
            boolean marriedToPlayer,
            boolean engagedWithPlayer,
            long today,
            boolean fromExplicitMarriageCallback) {
        RomanticExpansionBridgeSavedData.PlayerState ps = data.getOrCreatePlayer(playerUuid);
        String state = rawState == null || rawState.isBlank() ? "single" : rawState;

        if (!ps.seeded) {
            ps.seeded = true;
            ps.partnerUuid = currentPartnerUuid;
            ps.relationshipState = state;
            if (marriedToPlayer) {
                ps.marriageOccurrence = Math.max(1, ps.marriageOccurrence);
            }
            if (engagedWithPlayer || "engaged".equals(state)) {
                ps.engagementOccurrence = Math.max(1, ps.engagementOccurrence);
            }
            data.markModified();
            return new ReconcileOutcome(false, false, ps.marriageOccurrence, null);
        }

        boolean wasMarriedToPlayer = "married_to_player".equals(ps.relationshipState);
        UUID prevPartner = ps.partnerUuid;

        // Separation or partner change detected cleanly (death/disconnect never passes here because MCA state stays intact)
        if (wasMarriedToPlayer && (!marriedToPlayer
                || (currentPartnerUuid != null && prevPartner != null && !currentPartnerUuid.equals(prevPartner)))) {
            ps.separationOccurrence++;
            ps.separatedDay = today;
            ps.engagedViaExpansion = false;
            ps.partnerUuid = currentPartnerUuid;
            ps.relationshipState = state;
            ps.confidants.values().forEach(c -> c.confidedEngagementOccurrence = 0);
            if (marriedToPlayer) {
                ps.marriageOccurrence++;
            }
            data.markModified();
            return new ReconcileOutcome(marriedToPlayer, true, ps.separationOccurrence, prevPartner);
        }

        // Genuine engagement-broken detection if formerly engaged with a player and now single without marriage
        boolean wasEngaged = "engaged".equals(ps.relationshipState) || ps.engagedViaExpansion;
        if (wasEngaged && !marriedToPlayer && !engagedWithPlayer && "single".equals(state)
                && !fromExplicitMarriageCallback) {
            ps.engagedViaExpansion = false;
            ps.partnerUuid = null;
            ps.relationshipState = "single";
            data.markModified();
            return new ReconcileOutcome(false, false, ps.engagementOccurrence, prevPartner);
        }

        // Genuine wedding transition (including a second marriage after a prior separation, even to same partner!)
        if (marriedToPlayer && !wasMarriedToPlayer) {
            String txKey = "marry:" + playerUuid + ":" + currentPartnerUuid + ":" + (ps.marriageOccurrence + 1);
            if (ps.markTransaction(txKey)) {
                ps.marriageOccurrence++;
                ps.engagedViaExpansion = false;
                ps.partnerUuid = currentPartnerUuid;
                ps.relationshipState = "married_to_player";
                data.markModified();
                return new ReconcileOutcome(true, false, ps.marriageOccurrence, prevPartner);
            }
            RomanticExpansion.recordSuppressedDuplicate();
            return new ReconcileOutcome(false, false, ps.marriageOccurrence, prevPartner);
        }

        if (engagedWithPlayer && !wasEngaged) {
            ps.engagementOccurrence++;
            ps.partnerUuid = currentPartnerUuid;
            ps.relationshipState = "engaged";
            data.markModified();
        } else {
            ps.partnerUuid = currentPartnerUuid;
            ps.relationshipState = state;
            data.markModified();
        }
        return new ReconcileOutcome(false, false, ps.marriageOccurrence, prevPartner);
    }

    /**
     * Deferred handler for {@code ProposalRespondedEvent(accepted=true)}.
     * Handles both NeoForge (which updates MCA {@code ENGAGED}) and Forge 1.0.6 (which adds
     * {@code PROPOSAL_ACCEPT} affection without mutating MCA {@code PlayerSaveData}), while
     * rejecting any canceled or non-partnered state.
     */
    public static void onProposalAcceptedDeferred(MinecraftServer server, UUID responderUuid, UUID proposerUuid) {
        if (server == null || responderUuid == null || proposerUuid == null) {
            return;
        }
        ServerPlayer responder = server.getPlayerList().getPlayer(responderUuid);
        ServerPlayer proposer = server.getPlayerList().getPlayer(proposerUuid);
        McaCompat.PlayerPartnerView rView = responder != null ? McaCompat.playerPartner(responder)
                : McaCompat.playerPartner(server.overworld(), responderUuid);
        McaCompat.PlayerPartnerView pView = proposer != null ? McaCompat.playerPartner(proposer)
                : McaCompat.playerPartner(server.overworld(), proposerUuid);

        // If either is already married to someone else, reject.
        if (rView.marriedToPlayer() || rView.marriedToVillager() || pView.marriedToPlayer() || pView.marriedToVillager()) {
            return;
        }
        boolean mcaConfirmed = (rView.engagedWithPlayer() && rView.partnerUuid().map(proposerUuid::equals).orElse(false))
                || (pView.engagedWithPlayer() && pView.partnerUuid().map(responderUuid::equals).orElse(false));
        boolean forgeExpansionConfirmed = responder != null && proposer != null
                && rView.partnerUuid().map(proposerUuid::equals).orElse(true)
                && pView.partnerUuid().map(responderUuid::equals).orElse(true);
        if (!mcaConfirmed && !forgeExpansionConfirmed) {
            return;
        }

        RomanticExpansionBridgeSavedData data = RomanticExpansionBridgeSavedData.get(server);
        recordEngagementPairPure(data, responderUuid, proposerUuid);
        recordEngagementPairPure(data, proposerUuid, responderUuid);
    }

    public static void recordEngagementPairPure(RomanticExpansionBridgeSavedData data, UUID playerUuid, UUID partnerUuid) {
        RomanticExpansionBridgeSavedData.PlayerState ps = data.getOrCreatePlayer(playerUuid);
        ps.seeded = true;
        String txKey = "engage:" + playerUuid + ":" + partnerUuid + ":" + (ps.engagementOccurrence + 1);
        if (!ps.engagedViaExpansion && ps.markTransaction(txKey)) {
            ps.engagementOccurrence++;
        }
        ps.engagedViaExpansion = true;
        ps.partnerUuid = partnerUuid;
        if (!"married_to_player".equals(ps.relationshipState)) {
            ps.relationshipState = "engaged";
        }
        data.markModified();
    }

    /**
     * Deferred handler for {@code MarriageChangedEvent}. Upstream fires {@code MARRIED} BEFORE
     * checking wedding rings; only commit when MCA {@code PlayerSaveData} actually shows
     * {@code marriedToPlayer} for both!
     */
    public static void onMarriageChangedDeferred(MinecraftServer server, UUID playerAUuid, UUID playerBUuid, String changeType) {
        if (server == null || playerAUuid == null || playerBUuid == null || changeType == null) {
            return;
        }
        long today = WorldClock.gameDay(server);
        long nowTick = WorldClock.gameTime(server);
        RomanticExpansionBridgeSavedData data = RomanticExpansionBridgeSavedData.get(server);

        if ("MARRIED".equalsIgnoreCase(changeType)) {
            verifyAndRecordMarriageForOne(server, data, playerAUuid, playerBUuid, today, nowTick);
            verifyAndRecordMarriageForOne(server, data, playerBUuid, playerAUuid, today, nowTick);
        } else if ("DIVORCED".equalsIgnoreCase(changeType)) {
            verifyAndRecordDivorceForOne(server, data, playerAUuid, playerBUuid, today, nowTick);
            verifyAndRecordDivorceForOne(server, data, playerBUuid, playerAUuid, today, nowTick);
        }
    }

    private static void verifyAndRecordMarriageForOne(
            MinecraftServer server,
            RomanticExpansionBridgeSavedData data,
            UUID playerUuid,
            UUID expectedPartnerUuid,
            long today,
            long nowTick) {
        McaCompat.PlayerPartnerView pv = McaCompat.playerPartner(server.overworld(), playerUuid);
        // If missing ring cancelled marriage after event fired, MCA is NOT married to expectedPartnerUuid!
        if (!pv.marriedToPlayer() || !pv.partnerUuid().map(expectedPartnerUuid::equals).orElse(false)) {
            McaConversations.LOGGER.debug("MarriageChangedEvent(MARRIED) not committed for {} — authoritative MCA state is {} (ring check likely failed)",
                    playerUuid, pv.relationshipState());
            return;
        }
        ReconcileOutcome out = reconcilePure(
                data, playerUuid, expectedPartnerUuid, pv.relationshipState(), true, false, today, true);
        if (out.marriedTransition()) {
            emitPrivateMilestone(playerUuid, expectedPartnerUuid, "marriage:" + out.occurrence(), today, nowTick);
        }
    }

    private static void verifyAndRecordDivorceForOne(
            MinecraftServer server,
            RomanticExpansionBridgeSavedData data,
            UUID playerUuid,
            UUID formerPartnerUuid,
            long today,
            long nowTick) {
        McaCompat.PlayerPartnerView pv = McaCompat.playerPartner(server.overworld(), playerUuid);
        if (pv.marriedToPlayer() && pv.partnerUuid().map(formerPartnerUuid::equals).orElse(false)) {
            return; // Divorce cancelled or not committed in MCA
        }
        ReconcileOutcome out = reconcilePure(
                data, playerUuid, pv.partnerUuid().orElse(null), pv.relationshipState(),
                pv.marriedToPlayer(), pv.engagedWithPlayer(), today, true);
        if (!out.separated()) {
            RomanticExpansionBridgeSavedData.PlayerState ps = data.getOrCreatePlayer(playerUuid);
            if (formerPartnerUuid.equals(ps.partnerUuid) || ps.engagedViaExpansion) {
                ps.separationOccurrence++;
                ps.separatedDay = today;
                ps.engagedViaExpansion = false;
                ps.partnerUuid = pv.partnerUuid().orElse(null);
                ps.relationshipState = pv.relationshipState();
                ps.confidants.values().forEach(c -> c.confidedEngagementOccurrence = 0);
                data.markModified();
                InvitationManager.cancelRomanticInvitationsForPlayer(server, playerUuid, "separation");
                emitPrivateMilestone(playerUuid, formerPartnerUuid,
                        "separation:" + ps.separationOccurrence, today, nowTick);
            }
        } else {
            InvitationManager.cancelRomanticInvitationsForPlayer(server, playerUuid, "separation");
            emitPrivateMilestone(playerUuid, formerPartnerUuid,
                    "separation:" + out.occurrence(), today, nowTick);
        }
    }

    public static void onBouquetExchangeDeferred(MinecraftServer server, UUID ownerUuid, UUID targetUuid) {
        if (server == null || ownerUuid == null || targetUuid == null) {
            return;
        }
        RomanticExpansionBridgeSavedData data = RomanticExpansionBridgeSavedData.get(server);
        long today = WorldClock.gameDay(server);
        for (UUID pid : new UUID[]{ownerUuid, targetUuid}) {
            RomanticExpansionBridgeSavedData.PlayerState ps = data.getOrCreatePlayer(pid);
            ps.seeded = true;
            ps.lastBouquetDay = today;
            ps.lastGestureKind = "bouquet";
        }
        data.markModified();
    }

    public static void onRomanticEventDeferred(MinecraftServer server, UUID playerUuid, UUID partnerUuid, String eventId) {
        if (server == null || playerUuid == null || partnerUuid == null || eventId == null) {
            return;
        }
        long today = WorldClock.gameDay(server);
        RomanticExpansionBridgeSavedData data = RomanticExpansionBridgeSavedData.get(server);
        for (UUID pid : new UUID[]{playerUuid, partnerUuid}) {
            RomanticExpansionBridgeSavedData.PlayerState ps = data.getOrCreatePlayer(pid);
            ps.seeded = true;
            ps.lastRomanticEventId = eventId;
            ps.lastRomanticEventDay = today;
            ps.lastGestureKind = eventId;
        }
        data.markModified();
    }

    public static void onSharedUmbrellaEstablishedDeferred(MinecraftServer server, UUID playerAUuid, UUID playerBUuid) {
        if (server == null || playerAUuid == null || playerBUuid == null) {
            return;
        }
        ServerPlayer a = server.getPlayerList().getPlayer(playerAUuid);
        ServerPlayer b = server.getPlayerList().getPlayer(playerBUuid);
        // Require confirmed active umbrella sharing on at least one online participant
        boolean confirmedActive = (a != null && RomanticExpansion.bridge().isInSharedUmbrella(a))
                || (b != null && RomanticExpansion.bridge().isInSharedUmbrella(b));
        if (!confirmedActive) {
            return;
        }
        long today = WorldClock.gameDay(server);
        RomanticExpansionBridgeSavedData data = RomanticExpansionBridgeSavedData.get(server);
        recordUmbrellaEpisodePure(data, playerAUuid, playerBUuid, today);
        recordUmbrellaEpisodePure(data, playerBUuid, playerAUuid, today);
    }

    /** Coalesces sustained shared-umbrella activity into at most one episode per pair/day. */
    public static boolean recordUmbrellaEpisodePure(
            RomanticExpansionBridgeSavedData data, UUID playerUuid, UUID partnerUuid, long today) {
        RomanticExpansionBridgeSavedData.PlayerState ps = data.getOrCreatePlayer(playerUuid);
        ps.seeded = true;
        if (ps.lastUmbrellaDay == today && partnerUuid.equals(ps.lastUmbrellaPartnerUuid)) {
            return false; // coalesce sustained umbrella session on same day with same partner
        }
        ps.umbrellaEpisodeCount++;
        ps.lastUmbrellaDay = today;
        ps.lastUmbrellaPartnerUuid = partnerUuid;
        ps.lastGestureKind = "shared_umbrella";
        data.markModified();
        return true;
    }

    // --- Queries & server-verified player disclosures (strictly scoped to (player, villager)) -----

    public static boolean isEngagedToPlayerConfirmed(ServerPlayer player) {
        if (player == null || player.getServer() == null) {
            return false;
        }
        RomanticExpansionSnapshot snap = RomanticExpansion.snapshot(player);
        if (snap.engagedToPlayer()) {
            return true;
        }
        return RomanticExpansionBridgeSavedData.get(player.getServer())
                .peekPlayer(player.getUUID())
                .map(ps -> ps.engagedViaExpansion && ps.partnerUuid != null && !"married_to_player".equals(ps.relationshipState))
                .orElse(false);
    }

    public static boolean isMarriedToPlayerConfirmed(ServerPlayer player) {
        return player != null && RomanticExpansion.snapshot(player).marriedToPlayer();
    }

    public static boolean isRecentlySeparated(ServerPlayer player) {
        if (player == null || player.getServer() == null) {
            return false;
        }
        long today = WorldClock.gameDay(player.getServer());
        RomanticExpansionBridgeSavedData data = RomanticExpansionBridgeSavedData.get(player.getServer());
        Optional<RomanticExpansionBridgeSavedData.PlayerState> opt = data.peekPlayer(player.getUUID());
        if (opt.isEmpty()) {
            return false;
        }
        RomanticExpansionBridgeSavedData.PlayerState ps = opt.get();
        return ps.separationOccurrence > 0
                && !isMarriedToPlayerConfirmed(player)
                && ps.separatedDay >= 0L
                && (today - ps.separatedDay) <= 14L;
    }

    public static boolean hasConfirmedPartnerForDisplay(ServerPlayer player, @Nullable Entity villager) {
        if (player == null || villager == null || player.getServer() == null) {
            return false;
        }
        if (McaCompat.playerPartner(player).marriedToPlayer()) {
            return true;
        }
        RomanticExpansionBridgeSavedData.PlayerState ps =
                RomanticExpansionBridgeSavedData.get(player.getServer()).peekPlayer(player.getUUID()).orElse(null);
        if (ps == null) {
            return false;
        }
        RomanticExpansionBridgeSavedData.ConfidantState cs = ps.confidant(villager.getUUID(), false);
        return cs != null && ((ps.engagementOccurrence > 0 && cs.confidedEngagementOccurrence == ps.engagementOccurrence)
                || (ps.marriageOccurrence > 0 && cs.confidedWeddingOccurrence == ps.marriageOccurrence));
    }

    public static boolean evaluateCondition(String key, @Nullable Entity villager, @Nullable ServerPlayer player) {
        if (player == null || key == null || !RomanticExpansion.active()) {
            return false;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        RomanticExpansionBridgeSavedData data = RomanticExpansionBridgeSavedData.get(server);
        RomanticExpansionBridgeSavedData.PlayerState ps = data.peekPlayer(player.getUUID()).orElse(null);
        RomanticExpansionBridgeSavedData.ConfidantState cs =
                (ps != null && villager != null) ? ps.confidant(villager.getUUID(), false) : null;

        boolean engaged = isEngagedToPlayerConfirmed(player);
        boolean married = isMarriedToPlayerConfirmed(player);
        boolean separated = isRecentlySeparated(player);
        int engOcc = ps != null ? ps.engagementOccurrence : 0;
        int marOcc = ps != null ? ps.marriageOccurrence : 0;
        int umbEp = ps != null ? ps.umbrellaEpisodeCount : 0;
        long today = WorldClock.gameDay(server);

        return switch (key) {
            case "available" -> true;
            case "engaged_to_player" -> engaged;
            case "married_to_player" -> married;
            case "recently_separated" -> separated;
            case "had_bouquet" -> ps != null && ps.lastBouquetDay >= 0L && (today - ps.lastBouquetDay) <= 7L;
            case "had_shared_umbrella" -> umbEp > 0;
            case "had_romantic_event" -> ps != null && !ps.lastRomanticEventId.isBlank()
                    && (today - ps.lastRomanticEventDay) <= 7L;
            case "pregnant" -> RomanticExpansion.snapshot(player).pregnant();
            case "confidant_knows_engagement" -> engaged && cs != null && engOcc > 0
                    && cs.confidedEngagementOccurrence == engOcc;
            case "confidant_prefers_listen" -> cs != null
                    && cs.listeningPreference == RomanticExpansionBridgeSavedData.ListeningPreference.LISTEN;
            case "confidant_prefers_advice" -> cs != null
                    && cs.listeningPreference == RomanticExpansionBridgeSavedData.ListeningPreference.ADVICE;
            case "confidant_can_follow_up_wedding" -> married && cs != null && marOcc > 0
                    && engOcc > 0 && cs.confidedEngagementOccurrence == engOcc
                    && cs.followedUpWeddingOccurrence < marOcc;
            case "confidant_knows_umbrella" -> cs != null && umbEp > 0
                    && cs.confidedUmbrellaEpisode == umbEp;
            case "confidant_umbrella_fond" -> cs != null && umbEp > 0
                    && cs.confidedUmbrellaEpisode == umbEp
                    && cs.umbrellaMood == RomanticExpansionBridgeSavedData.UmbrellaMood.FOND;
            case "confidant_umbrella_mishap" -> cs != null && umbEp > 0
                    && cs.confidedUmbrellaEpisode == umbEp
                    && cs.umbrellaMood == RomanticExpansionBridgeSavedData.UmbrellaMood.MISHAP;
            case "confidant_can_recall_rainy_umbrella" -> cs != null && umbEp > 0
                    && cs.confidedUmbrellaEpisode == umbEp
                    && cs.followedUpRainyUmbrellaEpisode < umbEp
                    && !separated && (engaged || married || umbEp > 0);
            case "uninformed_villager" -> cs == null
                    || (cs.confidedEngagementOccurrence == 0 && cs.confidedWeddingOccurrence == 0
                    && cs.confidedUmbrellaEpisode == 0);
            default -> false;
        };
    }

    /**
     * Executes a validated disclosure action from dialogue. Always re-verifies authoritative server
     * state so stale or replayed choices cannot fabricate engagement, marriage, or umbrella stories.
     */
    public static boolean recordDialogueDisclosure(String action, @Nullable Entity villager, @Nullable ServerPlayer player) {
        if (action == null || villager == null || player == null || player.getServer() == null
                || !RomanticExpansion.active() || !McaCompat.isMcaVillager(villager)) {
            return false;
        }
        MinecraftServer server = player.getServer();
        ServerLevel level = player.serverLevel();
        RomanticExpansionBridgeSavedData data = RomanticExpansionBridgeSavedData.get(server);
        RomanticExpansionBridgeSavedData.PlayerState ps = data.getOrCreatePlayer(player.getUUID());
        RomanticExpansionBridgeSavedData.ConfidantState cs = ps.confidant(villager.getUUID(), true);
        String prof = McaCompat.getProfessionId(villager).orElse("villager");
        Optional<String> settlement = McaCompat.getHomeVillageName(villager);
        String vName = McaCompat.getVillagerName(villager).orElse("Villager");

        switch (action) {
            case "confide_engagement" -> {
                if (!isEngagedToPlayerConfirmed(player)) {
                    return false;
                }
                ps.engagementOccurrence = Math.max(1, ps.engagementOccurrence);
                cs.confidedEngagementOccurrence = ps.engagementOccurrence;
                data.markModified();
                recordConfidantMemory(level, villager, player, "romantic_engagement:" + ps.engagementOccurrence,
                        MemoryCategory.PERSONAL_ACHIEVEMENT, "engagement_confided");
                SocialJournalService.recordDisclosure(level, villager.getUUID(), player, vName, prof, settlement,
                        Optional.empty(), Optional.empty(), Optional.empty(),
                        Optional.of("mcaconversations.journal.romantic.engagement_shared"), Optional.empty());
                return true;
            }
            case "prefer_listen" -> {
                if (!isEngagedToPlayerConfirmed(player)) {
                    return false;
                }
                ps.engagementOccurrence = Math.max(1, ps.engagementOccurrence);
                cs.confidedEngagementOccurrence = ps.engagementOccurrence;
                cs.listeningPreference = RomanticExpansionBridgeSavedData.ListeningPreference.LISTEN;
                data.markModified();
                return true;
            }
            case "prefer_advice" -> {
                if (!isEngagedToPlayerConfirmed(player)) {
                    return false;
                }
                ps.engagementOccurrence = Math.max(1, ps.engagementOccurrence);
                cs.confidedEngagementOccurrence = ps.engagementOccurrence;
                cs.listeningPreference = RomanticExpansionBridgeSavedData.ListeningPreference.ADVICE;
                data.markModified();
                return true;
            }
            case "share_wedding_news" -> {
                if (!isMarriedToPlayerConfirmed(player)) {
                    return false;
                }
                ps.marriageOccurrence = Math.max(1, ps.marriageOccurrence);
                cs.confidedWeddingOccurrence = ps.marriageOccurrence;
                cs.followedUpWeddingOccurrence = ps.marriageOccurrence;
                data.markModified();
                recordConfidantMemory(level, villager, player, "romantic_wedding:" + ps.marriageOccurrence,
                        MemoryCategory.CELEBRATION, "wedding_shared");
                SocialJournalService.recordDisclosure(level, villager.getUUID(), player, vName, prof, settlement,
                        Optional.empty(), Optional.empty(), Optional.empty(),
                        Optional.of("mcaconversations.journal.romantic.wedding_shared"),
                        Optional.of("mcaconversations.milestone.romantic_wedding_confidant"));
                return true;
            }
            case "mark_wedding_followup" -> {
                if (!isMarriedToPlayerConfirmed(player)) {
                    return false;
                }
                ps.marriageOccurrence = Math.max(1, ps.marriageOccurrence);
                cs.followedUpWeddingOccurrence = ps.marriageOccurrence;
                cs.confidedWeddingOccurrence = ps.marriageOccurrence;
                data.markModified();
                return true;
            }
            case "share_umbrella_fond", "share_umbrella_mishap" -> {
                if (ps.umbrellaEpisodeCount <= 0) {
                    return false;
                }
                cs.confidedUmbrellaEpisode = ps.umbrellaEpisodeCount;
                cs.umbrellaMood = "share_umbrella_fond".equals(action)
                        ? RomanticExpansionBridgeSavedData.UmbrellaMood.FOND
                        : RomanticExpansionBridgeSavedData.UmbrellaMood.MISHAP;
                data.markModified();
                recordConfidantMemory(level, villager, player, "romantic_umbrella:" + ps.umbrellaEpisodeCount,
                        MemoryCategory.SHARED_ACTIVITY,
                        cs.umbrellaMood == RomanticExpansionBridgeSavedData.UmbrellaMood.FOND
                                ? "umbrella_fond" : "umbrella_mishap");
                SocialJournalService.recordDisclosure(level, villager.getUUID(), player, vName, prof, settlement,
                        Optional.empty(), Optional.empty(), Optional.empty(),
                        Optional.of("mcaconversations.journal.romantic.umbrella_shared"), Optional.empty());
                return true;
            }
            case "mark_umbrella_rain_recall" -> {
                if (ps.umbrellaEpisodeCount <= 0 || cs.confidedUmbrellaEpisode != ps.umbrellaEpisodeCount) {
                    return false;
                }
                cs.followedUpRainyUmbrellaEpisode = ps.umbrellaEpisodeCount;
                data.markModified();
                return true;
            }
            case "confide_bouquet" -> {
                if (ps.lastBouquetDay < 0L) {
                    return false;
                }
                recordConfidantMemory(level, villager, player, "romantic_bouquet:" + ps.lastBouquetDay,
                        MemoryCategory.MEANINGFUL_CONVERSATION, "bouquet_shared");
                return true;
            }
            case "confide_separation" -> {
                if (ps.separationOccurrence <= 0 || isMarriedToPlayerConfirmed(player)) {
                    return false;
                }
                cs.confidedSeparationOccurrence = ps.separationOccurrence;
                data.markModified();
                recordConfidantMemory(level, villager, player, "romantic_separation:" + ps.separationOccurrence,
                        MemoryCategory.MEANINGFUL_CONVERSATION, "separation_confided");
                SocialJournalService.recordDisclosure(level, villager.getUUID(), player, vName, prof, settlement,
                        Optional.empty(), Optional.empty(), Optional.empty(),
                        Optional.of("mcaconversations.journal.romantic.separation_shared"), Optional.empty());
                return true;
            }
            case "share_family_news" -> {
                if (!RomanticExpansion.snapshot(player).pregnant() && !isMarriedToPlayerConfirmed(player)) {
                    return false;
                }
                recordConfidantMemory(level, villager, player,
                        "romantic_family:" + WorldClock.gameDay(server),
                        MemoryCategory.FAMILY_MILESTONE, "family_news_shared");
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    private static void recordConfidantMemory(
            ServerLevel level,
            Entity villager,
            ServerPlayer player,
            String provenance,
            MemoryCategory category,
            String topicTag) {
        SocialMemoryService.recordVerified(
                level,
                villager.getUUID(),
                Optional.of(player.getUUID()),
                Optional.of(villager.blockPosition()),
                category,
                0.70F,
                0.55F,
                provenance,
                SOURCE,
                topicTag,
                true, // strictly private to participants — NEVER public village gossip
                Optional.empty());
    }

    private static void emitPrivateMilestone(
            UUID playerUuid,
            @Nullable UUID partnerUuid,
            String milestoneKey,
            long today,
            long nowTick) {
        Set<UUID> participants = partnerUuid == null ? Set.of(playerUuid) : Set.of(playerUuid, partnerUuid);
        SocialEventBus.emit(
                SocialEventType.PERSONAL_MILESTONE_ACHIEVED,
                SOURCE,
                Optional.empty(),
                Optional.of(playerUuid),
                participants,
                Optional.empty(),
                today,
                nowTick,
                SocialEventVisibility.PARTICIPANTS_ONLY,
                Map.of("milestone", milestoneKey));
    }
}
