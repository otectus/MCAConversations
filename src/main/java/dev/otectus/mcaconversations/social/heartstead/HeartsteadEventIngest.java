package dev.otectus.mcaconversations.social.heartstead;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.compat.Heartstead;
import dev.otectus.mcaconversations.compat.HeartsteadChatCoordination;
import dev.otectus.mcaconversations.compat.HeartsteadQuestView;
import dev.otectus.mcaconversations.compat.HeartsteadSnapshot;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.social.ambition.AmbitionManager;
import dev.otectus.mcaconversations.social.ambition.AmbitionRecord;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
import dev.otectus.mcaconversations.social.memory.SocialMemoryService;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Bounded, incremental, zero-chunk-loading world maintenance pass ingesting verified Heartstead
 * memories, NPC social ties, mood shifts, settlement rank milestones, RPG promotions, and quest
 * outcomes into Conversations' social subsystems.
 */
public final class HeartsteadEventIngest {

    private static final ResourceLocation SOURCE =
            ResourceLocation.tryBuild(McaConversations.MOD_ID, "heartstead");

    private static int sweepCursor = 0;

    private HeartsteadEventIngest() {
    }

    /** Called from {@code ConversationsEvents.onServerTick} on a staggered maintenance cadence. */
    public static void sweep(MinecraftServer server, long gameTime) {
        if (server == null || !Heartstead.active()) {
            return;
        }
        Heartstead.pollSettings(server);
        if (!McaConversationsConfig.heartsteadMemoryIngest()
                && !McaConversationsConfig.heartsteadNeedsSync()
                && !McaConversationsConfig.heartsteadRelationshipSync()) {
            return;
        }

        int batchSize = Math.max(1, McaConversationsConfig.heartsteadSweepBatchSize());
        List<Entity> candidates = collectNearbyLoadedVillagers(server, gameTime);
        if (candidates.isEmpty()) {
            return;
        }

        int start = Math.floorMod(sweepCursor, candidates.size());
        int count = Math.min(batchSize, candidates.size());
        HeartsteadBridgeSavedData watermarks = HeartsteadBridgeSavedData.get(server);
        long today = WorldClock.gameDay(server);

        for (int i = 0; i < count; i++) {
            Entity villager = candidates.get((start + i) % candidates.size());
            if (villager != null && villager.isAlive() && !villager.isRemoved()
                    && villager.level() instanceof ServerLevel level) {
                ingestEntity(server, level, villager, watermarks, today, gameTime);
            }
        }
        sweepCursor = (start + count) % Math.max(1, candidates.size());
    }

    public static void resetCursor() {
        sweepCursor = 0;
    }

    /** Single-entity ingestion seam, also callable cleanly by deterministic unit/regression tests. */
    public static int ingestSnapshot(
            MinecraftServer server,
            ServerLevel level,
            Entity villager,
            HeartsteadSnapshot s,
            HeartsteadBridgeSavedData watermarks,
            long today,
            long nowTick) {
        if (server == null || level == null || villager == null || s == null || !s.known()) {
            return 0;
        }
        int actions = 0;
        UUID vid = villager.getUUID();

        if (McaConversationsConfig.heartsteadNeedsSync() && s.needs().known()) {
            if (HeartsteadEmotionSync.syncFromHeartstead(server, villager, s.needs(), watermarks, nowTick)) {
                actions++;
            }
        }

        if (McaConversationsConfig.heartsteadRelationshipSync() && s.social().known()) {
            actions += HeartsteadRelationshipBridge.syncNpcTies(server, vid, s.social(), watermarks);
        }

        if (McaConversationsConfig.heartsteadMemoryIngest()) {
            actions += ingestMemories(level, villager, s, watermarks, today, nowTick);
            actions += ingestMilestones(server, level, villager, s, watermarks, today, nowTick);
        }

        return actions;
    }

    private static void ingestEntity(
            MinecraftServer server,
            ServerLevel level,
            Entity villager,
            HeartsteadBridgeSavedData watermarks,
            long today,
            long nowTick) {
        ServerPlayer nearest = nearestPlayer(level, villager);
        HeartsteadSnapshot snapshot = Heartstead.snapshot(villager, nearest);
        int actions = ingestSnapshot(server, level, villager, snapshot, watermarks, today, nowTick);
        if (actions > 0 && McaConversationsConfig.heartsteadDebugLogging()) {
            McaConversations.LOGGER.info("Heartstead ingest: villager={} actions={} needs={} social={} rpg={} quest={}",
                    villager.getUUID(), actions, snapshot.needs().known(), snapshot.social().known(),
                    snapshot.rpg().known(), snapshot.quest().known());
        }
    }

    private static int ingestMemories(
            ServerLevel level,
            Entity villager,
            HeartsteadSnapshot s,
            HeartsteadBridgeSavedData watermarks,
            long today,
            long nowTick) {
        if (!s.social().known() || s.social().memories().isEmpty()) {
            return 0;
        }
        UUID vid = villager.getUUID();
        int ingested = 0;
        // Bounded: inspect at most the 3 most recent Heartstead memories per villager per sweep.
        int limit = Math.min(3, s.social().memories().size());
        for (int i = 0; i < limit; i++) {
            String memText = s.social().memories().get(i);
            if (memText == null || memText.isBlank()) {
                continue;
            }
            String lower = memText.toLowerCase(Locale.ROOT);
            // Avoid double-recording gift memories already captured by MCA + HeartsteadGiftMixin
            if (lower.contains("regalo") || lower.contains("gift")) {
                ServerPlayer nearest = nearestPlayer(level, villager);
                if (nearest != null && HeartsteadChatCoordination.wasRecentlyHandledByHeartsteadGift(villager, nearest)) {
                    continue;
                }
            }
            int hash = (vid.toString() + "|" + memText).hashCode();
            if (!watermarks.markMemoryIfNew(vid, hash)) {
                continue;
            }
            MemoryCategory category = classifyMemory(lower);
            boolean priv = category == MemoryCategory.BETRAYAL || category == MemoryCategory.DISAGREEMENT;
            float sig = priv ? 0.55F : 0.45F;
            String prov = "heartstead:mem:" + Integer.toHexString(hash);
            SocialMemoryService.recordVerified(
                    level,
                    vid,
                    Optional.empty(),
                    Optional.of(villager.blockPosition()),
                    category,
                    sig,
                    0.40F,
                    prov,
                    SOURCE,
                    "heartstead_memory",
                    priv,
                    Optional.empty());
            Heartstead.recordIngestedMemory();
            if (!priv && i == 0) {
                Heartstead.recordIngestedGossip();
            }
            SocialEventBus.emit(
                    SocialEventType.PERSONAL_MILESTONE_ACHIEVED,
                    SOURCE,
                    Optional.of(vid),
                    Optional.empty(),
                    Set.of(vid),
                    s.settlement().villageId() >= 0 ? Optional.of(s.settlement().villageId()) : Optional.empty(),
                    today,
                    nowTick,
                    priv ? SocialEventVisibility.PARTICIPANTS_ONLY : SocialEventVisibility.LOCAL_SETTLEMENT,
                    Map.of("kind", "heartstead_memory", "category", category.name().toLowerCase(Locale.ROOT)));
            ingested++;
        }
        return ingested;
    }

    private static int ingestMilestones(
            MinecraftServer server,
            ServerLevel level,
            Entity villager,
            HeartsteadSnapshot s,
            HeartsteadBridgeSavedData watermarks,
            long today,
            long nowTick) {
        UUID vid = villager.getUUID();
        int count = 0;

        if (McaConversationsConfig.heartsteadSettlementsEnabled() && s.settlement().known()) {
            String rank = s.settlement().nationTierId();
            if (watermarks.updateRankIfChanged(vid, rank)) {
                SocialMemoryService.recordVerified(
                        level, vid, Optional.empty(), Optional.of(villager.blockPosition()),
                        MemoryCategory.CELEBRATION, 0.70F, 0.45F,
                        "heartstead:rank:" + rank, SOURCE, "village_rank_" + rank,
                        false, Optional.empty());
                AmbitionManager.advanceOnCondition(
                        server, vid, "heartstead_village_rank_" + rank,
                        AmbitionRecord.Stage.PURSUING, null,
                        "celebrate_rank:" + rank, "heartstead_settlement");
                Heartstead.recordIngestedMemory();
                count++;
            }
        }

        if (McaConversationsConfig.heartsteadRpgEnabled() && s.rpg().known() && s.rpg().isCombatant()) {
            int prev = watermarks.checkAndSetRpgLevel(vid, s.rpg().level());
            if (prev > 0) {
                SocialMemoryService.recordVerified(
                        level, vid, Optional.empty(), Optional.of(villager.blockPosition()),
                        MemoryCategory.PERSONAL_ACHIEVEMENT, 0.65F, 0.40F,
                        "heartstead:rpg_lvl:" + s.rpg().level(), SOURCE,
                        "heartstead_rpg_level", false, Optional.empty());
                Heartstead.recordIngestedMemory();
                count++;
            }
        }

        if (McaConversationsConfig.heartsteadQuestsEnabled() && s.quest().known()) {
            HeartsteadQuestView q = s.quest();
            if ("ready".equals(q.state()) && !q.questId().isEmpty()
                    && watermarks.recordQuestStateChange(vid, q.questId(), "ready")) {
                SocialMemoryService.recordVerified(
                        level, vid, Optional.empty(), Optional.of(villager.blockPosition()),
                        MemoryCategory.QUEST_OUTCOME, 0.60F, 0.50F,
                        "heartstead:quest_ready:" + q.questId(), SOURCE,
                        "heartstead_favor", false, Optional.empty());
                Heartstead.recordIngestedMemory();
                count++;
            }
        }

        return count;
    }

    static MemoryCategory classifyMemory(String lower) {
        if (lower.contains("pelea") || lower.contains("fight") || lower.contains("discusion")
                || lower.contains("argue") || lower.contains("insult")) {
            return MemoryCategory.DISAGREEMENT;
        }
        if (lower.contains("boda") || lower.contains("wedding") || lower.contains("marri")
                || lower.contains("fest") || lower.contains("celebr")) {
            return MemoryCategory.CELEBRATION;
        }
        if (lower.contains("comida") || lower.contains("restaur") || lower.contains("cafe")
                || lower.contains("meal") || lower.contains("cena") || lower.contains("paseo")) {
            return MemoryCategory.SHARED_ACTIVITY;
        }
        if (lower.contains("ayud") || lower.contains("help") || lower.contains("mision")
                || lower.contains("favor") || lower.contains("quest")) {
            return MemoryCategory.ASSISTANCE;
        }
        if (lower.contains("peligro") || lower.contains("attack") || lower.contains("atac")
                || lower.contains("monstr") || lower.contains("herd") || lower.contains("hurt")) {
            return MemoryCategory.DANGER;
        }
        return MemoryCategory.MEANINGFUL_CONVERSATION;
    }

    private static ServerPlayer nearestPlayer(ServerLevel level, Entity villager) {
        ServerPlayer best = null;
        double bestDist = 48.0D * 48.0D;
        for (ServerPlayer player : level.players()) {
            double d = player.distanceToSqr(villager);
            if (d < bestDist) {
                bestDist = d;
                best = player;
            }
        }
        return best;
    }

    private static List<Entity> collectNearbyLoadedVillagers(MinecraftServer server, long gameTime) {
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        if (players.isEmpty()) {
            return List.of();
        }
        // Stagger player AABB scans across 4 sweep buckets when multiple players are online so
        // large servers do not run full 64-block scans for every player on the same tick.
        int buckets = players.size() > 4 ? 4 : 1;
        int phase = buckets == 1 ? 0 : Math.floorMod(gameTime / 40L, buckets);
        Set<Entity> seen = new LinkedHashSet<>();
        for (ServerPlayer player : players) {
            if (buckets > 1 && Math.floorMod(player.getUUID().hashCode(), buckets) != phase) {
                continue;
            }
            ServerLevel level = player.serverLevel();
            var nearby = level.getEntitiesOfClass(
                    net.minecraft.world.entity.LivingEntity.class,
                    player.getBoundingBox().inflate(64.0D),
                    e -> McaCompat.isMcaVillager(e) && !e.isRemoved());
            seen.addAll(nearby);
        }
        return new ArrayList<>(seen);
    }

    /**
     * Joins an ongoing nearby Heartstead NPC encounter cleanly into a bounded group session when a
     * player greets a villager who is actively conversing with a nearby companion.
     */
    public static void maybeJoinEncounterOnInteract(ServerPlayer player, Entity hostVillager) {
        if (player == null || hostVillager == null || !Heartstead.active()
                || !McaConversationsConfig.heartsteadNpcGroupCoordination()
                || !(hostVillager.level() instanceof ServerLevel level)) {
            return;
        }
        try {
            var sched = Heartstead.schedule(hostVillager);
            if (!sched.known() || !sched.inActivity() || !sched.activityInterruptible()) {
                return;
            }
            String act = sched.activeActivityKey().toLowerCase(Locale.ROOT);
            if (!act.contains("social") && !act.contains("chat") && !act.contains("hangout")
                    && !act.contains("talk") && !act.contains("tavern") && sched.partnerName().isBlank()) {
                return;
            }
            Entity partner = level.getEntitiesOfClass(
                    net.minecraft.world.entity.LivingEntity.class,
                    hostVillager.getBoundingBox().inflate(4.0D),
                    e -> e != hostVillager && e.isAlive() && !e.isRemoved() && McaCompat.isMcaVillager(e))
                    .stream().findFirst().orElse(null);
            if (partner != null) {
                HeartsteadGroupBridge.joinOngoingEncounter(player, hostVillager, partner);
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Heartstead encounter join skipped", t);
        }
    }
}
