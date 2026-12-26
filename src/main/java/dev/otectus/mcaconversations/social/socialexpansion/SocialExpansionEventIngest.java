package dev.otectus.mcaconversations.social.socialexpansion;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.SocialExpansion;
import dev.otectus.mcaconversations.compat.SocialExpansionSnapshot;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
import dev.otectus.mcaconversations.social.journal.SocialJournalService;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemoryService;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Bounded periodic sweep & on-demand reconciler for MCA Social Expansion ({@code mcasocial}).
 * Never force-loads chunks or scans offline players; purges derived pair data immediately on
 * Delete Contact / {@code /mcasocial forget} and blocks continuity while deceased until explicitly re-added.
 */
public final class SocialExpansionEventIngest {

    private static final int MAX_PLAYERS_PER_TICK_SWEEP = 8;
    private static int playerCursor = 0;

    private SocialExpansionEventIngest() {
    }

    public static void reset() {
        playerCursor = 0;
    }

    public static void clearPlayer(@Nullable UUID playerUuid) {
        // Cursor self-normalizes against online list size.
    }

    public static void sweep(@Nullable MinecraftServer server, long gameTime) {
        if (server == null || !SocialExpansion.active()) {
            return;
        }
        List<ServerPlayer> online = server.getPlayerList().getPlayers();
        if (online.isEmpty()) {
            return;
        }
        int limit = Math.min(MAX_PLAYERS_PER_TICK_SWEEP, online.size());
        for (int i = 0; i < limit; i++) {
            playerCursor = Math.floorMod(playerCursor, online.size());
            ServerPlayer player = online.get(playerCursor);
            playerCursor = (playerCursor + 1) % online.size();
            syncPlayer(server, player);
        }
    }

    public static void syncPlayer(MinecraftServer server, ServerPlayer player) {
        if (server == null || player == null || !SocialExpansion.active()) {
            return;
        }
        SocialExpansionBridgeSavedData data = SocialExpansionBridgeSavedData.get(server);
        SocialLifeSavedData lifeData = SocialLifeSavedData.get(server);
        SocialMemorySavedData memData = SocialMemorySavedData.get(server);
        Set<UUID> liveContacts = SocialExpansion.bridge().currentContactUuids(player);
        long today = WorldClock.gameDay(server);
        long nowTick = WorldClock.gameTime(server);

        // 1. Detect Delete Contact / /mcasocial forget -> purge derived state without auto-readding
        for (Map.Entry<UUID, SocialExpansionBridgeSavedData.PairState> entry
                : new ArrayList<>(data.pairsForPlayer(player.getUUID()).entrySet())) {
            UUID villagerUuid = entry.getKey();
            SocialExpansionBridgeSavedData.PairState ps = entry.getValue();
            boolean missingOrDeceased = !liveContacts.contains(villagerUuid)
                    || SocialExpansion.bridge().isDeceased(server, villagerUuid);
            if (ps.knownContact && !liveContacts.contains(villagerUuid)) {
                if (data.purgePair(player.getUUID(), villagerUuid, lifeData, memData)) {
                    SocialExpansion.recordPurgedContact();
                    debug("contact purged", player, villagerUuid);
                    SocialExpansion.invalidatePair(player.getUUID(), villagerUuid);
                }
            } else if (missingOrDeceased && !ps.deceasedObserved && SocialExpansion.bridge().isDeceased(server, villagerUuid)) {
                ps.deceasedObserved = true;
                ps.reconciledCheckinPending = false;
                data.markModified();
                SocialExpansion.invalidatePair(player.getUUID(), villagerUuid);
            }
        }

        // 2. Sync live contacts (bounded to registered contact entries, zero chunk loads)
        for (UUID villagerUuid : liveContacts) {
            if (SocialExpansion.bridge().isDeceased(server, villagerUuid)) {
                continue;
            }
            SocialExpansionSnapshot snap = SocialExpansion.bridge()
                    .captureSnapshotById(player, villagerUuid, dev.otectus.mcaconversations.compat.ServerEpoch.current());
            if (!snap.hasContact()) {
                continue;
            }
            IngestOutcome out = ingestContactSnapshotPure(data, player.getUUID(), villagerUuid, snap);
            if (out.newCompletedExchange()) {
                SocialExpansion.recordIngestedExchange();
                debug("exchange ingested", player, villagerUuid);
            }
            if (out.newReconciliation()) {
                debug("reconciliation ingested", player, villagerUuid);
                SocialMemoryService.recordVerified(
                        player.serverLevel(),
                        villagerUuid,
                        Optional.of(player.getUUID()),
                        Optional.empty(),
                        MemoryCategory.APOLOGY,
                        0.60F,
                        0.50F,
                        "socialexp:reconciliation:" + snap.lastReconciliationMomentTime(),
                        SocialExpansionBridgeSavedData.MEMORY_SOURCE,
                        "socialexp_reconciled",
                        true,
                        Optional.empty());
                SocialEventBus.emit(
                        SocialEventType.RELATIONSHIP_RECONCILED,
                        SocialExpansionBridgeSavedData.MEMORY_SOURCE,
                        Optional.of(villagerUuid),
                        Optional.of(player.getUUID()),
                        Set.of(villagerUuid, player.getUUID()),
                        Optional.empty(),
                        today,
                        nowTick,
                        SocialEventVisibility.PARTICIPANTS_ONLY,
                        Map.of("provider", "mcasocial"));
            }
        }
    }

    /** {@code [social_expansion] debugLogging}: ids only, never a message's text. */
    private static void debug(String what, ServerPlayer player, UUID villagerUuid) {
        if (McaConversationsConfig.socialExpansionDebugLogging()) {
            McaConversations.LOGGER.info("Social Expansion {}: player={} villager={}", what, player.getUUID(), villagerUuid);
        }
    }

    public record IngestOutcome(boolean newCompletedExchange, boolean newReconciliation) {
    }

    /** Pure pair ingest logic tested directly in unit suites (including deleted/re-added contacts and delayed replies). */
    public static IngestOutcome ingestContactSnapshotPure(
            SocialExpansionBridgeSavedData data,
            UUID playerUuid,
            UUID villagerUuid,
            SocialExpansionSnapshot snap) {
        if (!snap.hasContact() || snap.deceased()) {
            return new IngestOutcome(false, false);
        }
        SocialExpansionBridgeSavedData.PairState ps = data.getOrCreatePair(playerUuid, villagerUuid);
        boolean changed = !ps.knownContact || ps.deceasedObserved;
        ps.knownContact = true;
        ps.deceasedObserved = false;

        if (!ps.seeded) {
            ps.seeded = true;
            ps.lastCompletedMessageId = snap.lastCompletedMessageId().orElse(null);
            ps.lastCompletedChannel = snap.lastCompletedChannel();
            // Do not replay pre-existing completed messages on 2.0.2/existing saves,
            // mark existing ones as already seen cleanly if present.
            if (ps.lastCompletedMessageId != null) {
                ps.continuedMessageId = ps.lastCompletedMessageId;
            }
            ps.lastConflictTime = snap.lastConflictTime();
            ps.lastReconciledMomentTime = snap.lastReconciliationMomentTime();
            ps.reconciledCheckinPending = false;
            data.markModified();
            return new IngestOutcome(false, false);
        }

        boolean newExchange = false;
        if (snap.hasCompletedExchange() && snap.lastCompletedMessageId().isPresent()) {
            UUID msgId = snap.lastCompletedMessageId().get();
            if (!msgId.equals(ps.lastCompletedMessageId)) {
                ps.lastCompletedMessageId = msgId;
                ps.lastCompletedChannel = snap.lastCompletedChannel();
                newExchange = true;
                changed = true;
            }
        }

        boolean newReconcile = false;
        if (snap.hasReconciliationMoment() && snap.tension() == 0
                && snap.lastReconciliationMomentTime() > ps.lastReconciledMomentTime) {
            ps.lastReconciledMomentTime = snap.lastReconciliationMomentTime();
            ps.reconciledCheckinPending = true;
            newReconcile = true;
            changed = true;
        }
        if (ps.lastConflictTime != snap.lastConflictTime()) {
            ps.lastConflictTime = snap.lastConflictTime();
            changed = true;
        }
        if (changed) {
            data.markModified();
        }
        return new IngestOutcome(newExchange, newReconcile);
    }

    public static boolean evaluateCondition(String key, @Nullable Entity villager, @Nullable ServerPlayer player) {
        if (key == null || villager == null || player == null || player.getServer() == null
                || !SocialExpansion.active()) {
            return false;
        }
        SocialExpansionSnapshot snap = SocialExpansion.snapshot(player, villager);
        if ("available".equals(key)) {
            return true;
        }
        if (!snap.hasContact() || snap.deceased()) {
            return false; // Deleted/forgotten or deceased contacts never match continuity/conflict topics
        }
        SocialExpansionBridgeSavedData.PairState ps = SocialExpansionBridgeSavedData.get(player.getServer())
                .peekPair(player.getUUID(), villager.getUUID()).orElse(null);

        boolean uncontinuedExchange = snap.hasCompletedExchange()
                && snap.lastCompletedMessageId().isPresent()
                && (ps == null || !snap.lastCompletedMessageId().get().equals(ps.continuedMessageId));
        String ch = snap.lastCompletedChannel().isBlank() ? snap.channelName() : snap.lastCompletedChannel();

        return switch (key) {
            case "is_contact" -> true;
            case "has_completed_exchange" -> McaConversationsConfig.socialExpansionDialogueContinuity()
                    && uncontinuedExchange;
            case "exchange_channel_phone" -> McaConversationsConfig.socialExpansionDialogueContinuity()
                    && uncontinuedExchange && "phone".equals(ch);
            case "exchange_channel_letter" -> McaConversationsConfig.socialExpansionDialogueContinuity()
                    && uncontinuedExchange && "letter".equals(ch);
            case "exchange_channel_crystal" -> McaConversationsConfig.socialExpansionDialogueContinuity()
                    && uncontinuedExchange && "crystal".equals(ch);
            case "exchange_channel_mirror" -> McaConversationsConfig.socialExpansionDialogueContinuity()
                    && uncontinuedExchange && "magic_mirror".equals(ch);
            case "exchange_channel_grimoire" -> McaConversationsConfig.socialExpansionDialogueContinuity()
                    && uncontinuedExchange && "grimoire".equals(ch);
            case "has_tension" -> McaConversationsConfig.socialExpansionConflictIntegration()
                    && snap.tension() > 0;
            case "can_apologize" -> McaConversationsConfig.socialExpansionConflictIntegration()
                    && snap.canApologizeNow();
            case "can_reconcile" -> McaConversationsConfig.socialExpansionConflictIntegration()
                    && snap.canReconcileNow();
            case "apology_accepted" -> McaConversationsConfig.socialExpansionConflictIntegration()
                    && snap.tension() > 0 && snap.apologyAccepted();
            case "reconciled_checkin_ready" -> McaConversationsConfig.socialExpansionConflictIntegration()
                    && ps != null && ps.reconciledCheckinPending && snap.tension() == 0;
            case "has_discovered_favorite" -> McaConversationsConfig.socialExpansionDialogueContinuity()
                    && !snap.discoveredFavoriteCategory().isBlank();
            case "is_favorite_contact" -> snap.favoriteContact();
            case "has_reunion_moment" -> McaConversationsConfig.socialExpansionDialogueContinuity()
                    && snap.hasReunionMoment();
            case "not_locked_out" -> !snap.lockedOut();
            default -> false;
        };
    }

    public static boolean executeDialogueAction(String action, @Nullable Entity villager, @Nullable ServerPlayer player) {
        if (action == null || villager == null || player == null || player.getServer() == null
                || !SocialExpansion.active()) {
            return false;
        }
        SocialExpansionSnapshot snap = SocialExpansion.snapshot(player, villager);
        if (!snap.hasContact() || snap.deceased()) {
            return false;
        }
        MinecraftServer server = player.getServer();
        ServerLevel level = player.serverLevel();
        SocialExpansionBridgeSavedData data = SocialExpansionBridgeSavedData.get(server);
        SocialExpansionBridgeSavedData.PairState ps = data.getOrCreatePair(player.getUUID(), villager.getUUID());
        ps.seeded = true;
        ps.knownContact = true;
        String prof = McaCompat.getProfessionId(villager).orElse("villager");
        String vName = McaCompat.getVillagerName(villager).orElse("Villager");
        Optional<String> settlement = McaCompat.getHomeVillageName(villager);

        switch (action) {
            case "mark_exchange_continued" -> {
                if (snap.lastCompletedMessageId().isEmpty()) {
                    return false;
                }
                ps.continuedMessageId = snap.lastCompletedMessageId().get();
                data.markModified();
                SocialJournalService.recordDisclosure(level, villager.getUUID(), player, vName, prof, settlement,
                        Optional.empty(), Optional.empty(), Optional.empty(),
                        Optional.of(SocialExpansionBridgeSavedData.JOURNAL_MEM_PREFIX + "exchange_continued"),
                        Optional.empty());
                return true;
            }
            case "attempt_apology" -> {
                if (!McaConversationsConfig.socialExpansionConflictIntegration() || !snap.canApologizeNow()) {
                    return false;
                }
                return SocialExpansion.bridge().executeNativeConflictStep(player, villager, "disculparse");
            }
            case "attempt_reconcile" -> {
                if (!McaConversationsConfig.socialExpansionConflictIntegration() || !snap.canReconcileNow()) {
                    return false;
                }
                boolean ok = SocialExpansion.bridge().executeNativeConflictStep(player, villager, "reconciliar");
                if (ok) {
                    syncPlayer(server, player);
                }
                return ok;
            }
            case "mark_reconciled_checkin_done" -> {
                ps.reconciledCheckinPending = false;
                ps.reconciledCheckinDoneTime = System.currentTimeMillis();
                data.markModified();
                SocialJournalService.recordDisclosure(level, villager.getUUID(), player, vName, prof, settlement,
                        Optional.empty(), Optional.empty(), Optional.empty(),
                        Optional.of(SocialExpansionBridgeSavedData.JOURNAL_MEM_PREFIX + "reconciled"),
                        Optional.of(SocialExpansionBridgeSavedData.JOURNAL_MILESTONE_PREFIX + "reconciled"));
                return true;
            }
            case "open_contact_device" -> {
                if (!McaConversationsConfig.socialExpansionContextualContactRoute()) {
                    return false;
                }
                return SocialExpansion.bridge().openNativeContactScreen(player, villager, snap.selectedInterfaceId());
            }
            default -> {
                return false;
            }
        }
    }
}
