package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.McaConversationsConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Runtime facade and bounded epoch-stamped cache for Heartstead ({@code pueblovivo}).
 */
public final class Heartstead {

    private static final int MAX_CACHED = 512;
    private static final int NEEDS_TTL = 20;
    private static final int SCHEDULE_TTL = 10;
    private static final int IDENTITY_TTL = 600;
    private static final int SOCIAL_TTL = 40;
    private static final int BUSINESS_TTL = 100;
    private static final int PET_ZOO_TTL = 100;
    private static final int SETTLEMENT_TTL = 200;
    private static final int QUEST_TTL = 20;
    private static final int RPG_TTL = 100;
    private static final int SETTINGS_POLL_TICKS = 200;

    record EntityKey(long epoch, String dimension, UUID uuid) {
    }

    record ViewerKey(long epoch, String dimension, UUID villager, UUID viewer) {
    }

    private record Cached<T>(long gameTime, int ttl, long generation, T value) {
        boolean fresh(long now) {
            return generation == GENERATION.get() && now >= gameTime && now - gameTime < ttl;
        }
    }

    public record CacheStats(
            long hits,
            long misses,
            int entityEntries,
            int viewerEntries,
            long generation,
            long deduplicatedChats,
            long deduplicatedGifts,
            long ingestedMemories,
            long ingestedGossip,
            long appliedActions,
            long cooldownBlocks) {
    }

    private static final Map<EntityKey, Cached<HeartsteadNeedsView>> NEEDS = new ConcurrentHashMap<>();
    private static final Map<EntityKey, Cached<HeartsteadScheduleView>> SCHEDULES = new ConcurrentHashMap<>();
    private static final Map<EntityKey, Cached<HeartsteadIdentityView>> IDENTITIES = new ConcurrentHashMap<>();
    private static final Map<EntityKey, Cached<HeartsteadSocialView>> SOCIALS = new ConcurrentHashMap<>();
    private static final Map<EntityKey, Cached<HeartsteadBusinessView>> BUSINESSES = new ConcurrentHashMap<>();
    private static final Map<EntityKey, Cached<HeartsteadPetZooView>> PET_ZOOS = new ConcurrentHashMap<>();
    private static final Map<EntityKey, Cached<HeartsteadRpgView>> RPGS = new ConcurrentHashMap<>();
    private static final Map<ViewerKey, Cached<HeartsteadSettlementView>> SETTLEMENTS = new ConcurrentHashMap<>();
    private static final Map<ViewerKey, Cached<HeartsteadQuestView>> QUESTS = new ConcurrentHashMap<>();

    private static final Map<String, Long> PAIR_ACTION_COOLDOWNS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> MOODLET_COOLDOWNS = new ConcurrentHashMap<>();

    private static final AtomicLong HITS = new AtomicLong();
    private static final AtomicLong MISSES = new AtomicLong();
    private static final AtomicLong GENERATION = new AtomicLong();
    private static final AtomicLong DEDUP_CHATS = new AtomicLong();
    private static final AtomicLong DEDUP_GIFTS = new AtomicLong();
    private static final AtomicLong INGESTED_MEMORIES = new AtomicLong();
    private static final AtomicLong INGESTED_GOSSIP = new AtomicLong();
    private static final AtomicLong APPLIED_ACTIONS = new AtomicLong();
    private static final AtomicLong COOLDOWN_BLOCKS = new AtomicLong();

    private static volatile HeartsteadSettingsView settings = HeartsteadSettingsView.DEFAULT;
    private static volatile long settingsReadTick = Long.MIN_VALUE;

    private Heartstead() {
    }

    public static HeartsteadBridge bridge() {
        return HeartsteadBridge.Holder.get();
    }

    public static boolean active() {
        return McaConversationsConfig.heartsteadEnabled() && bridge().isAvailable();
    }

    public static boolean has(HeartsteadCapability capability) {
        return active() && bridge().has(capability);
    }

    public static HeartsteadSettingsView settings() {
        return settings;
    }

    public static void refreshSettings(@Nullable MinecraftServer server) {
        if (server == null || !active()) {
            settings = HeartsteadSettingsView.DEFAULT;
            return;
        }
        HeartsteadSettingsView next = bridge().settings(server);
        HeartsteadSettingsView prev = settings;
        settings = next;
        settingsReadTick = server.getTickCount();
        if (!next.equals(prev)) {
            bumpGeneration();
        }
    }

    public static void pollSettings(@Nullable MinecraftServer server) {
        if (server == null || !active()) {
            return;
        }
        long tick = server.getTickCount();
        if (settingsReadTick == Long.MIN_VALUE || tick - settingsReadTick >= SETTINGS_POLL_TICKS) {
            refreshSettings(server);
        }
    }

    public static void serverStarted(MinecraftServer server) {
        clearCaches();
        refreshSettings(server);
        HeartsteadChatCoordination.reset();
    }

    public static void serverStopped() {
        settings = HeartsteadSettingsView.DEFAULT;
        settingsReadTick = Long.MIN_VALUE;
        HeartsteadChatCoordination.reset();
        clearCaches();
    }

    public static void bumpGeneration() {
        GENERATION.incrementAndGet();
    }

    public static void clearCaches() {
        NEEDS.clear();
        SCHEDULES.clear();
        IDENTITIES.clear();
        SOCIALS.clear();
        BUSINESSES.clear();
        PET_ZOOS.clear();
        RPGS.clear();
        SETTLEMENTS.clear();
        QUESTS.clear();
        PAIR_ACTION_COOLDOWNS.clear();
        MOODLET_COOLDOWNS.clear();
    }

    public static void invalidateEntity(UUID uuid) {
        if (uuid == null) {
            return;
        }
        NEEDS.keySet().removeIf(k -> uuid.equals(k.uuid()));
        SCHEDULES.keySet().removeIf(k -> uuid.equals(k.uuid()));
        IDENTITIES.keySet().removeIf(k -> uuid.equals(k.uuid()));
        SOCIALS.keySet().removeIf(k -> uuid.equals(k.uuid()));
        BUSINESSES.keySet().removeIf(k -> uuid.equals(k.uuid()));
        PET_ZOOS.keySet().removeIf(k -> uuid.equals(k.uuid()));
        RPGS.keySet().removeIf(k -> uuid.equals(k.uuid()));
        SETTLEMENTS.keySet().removeIf(k -> uuid.equals(k.villager()));
        QUESTS.keySet().removeIf(k -> uuid.equals(k.villager()));
    }

    public static HeartsteadProviderPolicy.NeedsAuthority needsAuthority() {
        return HeartsteadProviderPolicy.resolveNeedsAuthority(
                McaConversationsConfig.heartsteadTownsteadPolicy(),
                Townstead.active(),
                active(),
                settings.townsteadDetected());
    }

    public static HeartsteadProviderPolicy.ScheduleAuthority scheduleAuthority() {
        return HeartsteadProviderPolicy.resolveScheduleAuthority(
                McaConversationsConfig.heartsteadTownsteadPolicy(),
                Townstead.active(),
                active());
    }

    public static HeartsteadNeedsView needs(Entity villager) {
        if (!active() || !McaConversationsConfig.heartsteadNeedsSync() || !McaCompat.isMcaVillager(villager)) {
            return HeartsteadNeedsView.EMPTY;
        }
        return cachedEntity(NEEDS, villager, NEEDS_TTL, () -> bridge().needs(villager), HeartsteadNeedsView.EMPTY);
    }

    public static HeartsteadScheduleView schedule(Entity villager) {
        if (!active() || !McaCompat.isMcaVillager(villager)) {
            return HeartsteadScheduleView.EMPTY;
        }
        return cachedEntity(SCHEDULES, villager, SCHEDULE_TTL,
                () -> bridge().schedule(villager), HeartsteadScheduleView.EMPTY);
    }

    public static HeartsteadIdentityView identity(Entity villager) {
        if (!active() || !McaCompat.isMcaVillager(villager)) {
            return HeartsteadIdentityView.EMPTY;
        }
        return cachedEntity(IDENTITIES, villager, IDENTITY_TTL,
                () -> bridge().identity(villager), HeartsteadIdentityView.EMPTY);
    }

    public static HeartsteadSocialView social(Entity villager) {
        if (!active() || !McaCompat.isMcaVillager(villager)) {
            return HeartsteadSocialView.EMPTY;
        }
        return cachedEntity(SOCIALS, villager, SOCIAL_TTL,
                () -> bridge().social(villager), HeartsteadSocialView.EMPTY);
    }

    public static HeartsteadBusinessView business(Entity villager) {
        if (!active() || !McaConversationsConfig.heartsteadBusinessesEnabled() || !McaCompat.isMcaVillager(villager)) {
            return HeartsteadBusinessView.EMPTY;
        }
        return cachedEntity(BUSINESSES, villager, BUSINESS_TTL,
                () -> bridge().business(villager), HeartsteadBusinessView.EMPTY);
    }

    public static HeartsteadPetZooView petZoo(Entity villager) {
        if (!active() || !McaConversationsConfig.heartsteadPetsZooEnabled() || !McaCompat.isMcaVillager(villager)) {
            return HeartsteadPetZooView.EMPTY;
        }
        return cachedEntity(PET_ZOOS, villager, PET_ZOO_TTL,
                () -> bridge().petZoo(villager), HeartsteadPetZooView.EMPTY);
    }

    public static HeartsteadSettlementView settlement(Entity villager, @Nullable ServerPlayer viewer) {
        if (!active() || !McaConversationsConfig.heartsteadSettlementsEnabled() || !McaCompat.isMcaVillager(villager)) {
            return HeartsteadSettlementView.EMPTY;
        }
        return cachedViewer(SETTLEMENTS, villager, viewer, SETTLEMENT_TTL,
                () -> bridge().settlement(villager, viewer), HeartsteadSettlementView.EMPTY);
    }

    public static HeartsteadQuestView quest(Entity villager, @Nullable ServerPlayer viewer) {
        if (!active() || !McaConversationsConfig.heartsteadQuestsEnabled() || !McaCompat.isMcaVillager(villager)) {
            return HeartsteadQuestView.EMPTY;
        }
        return cachedViewer(QUESTS, villager, viewer, QUEST_TTL,
                () -> bridge().quest(villager, viewer), HeartsteadQuestView.EMPTY);
    }

    public static HeartsteadRpgView rpg(Entity villager) {
        if (!active() || !McaConversationsConfig.heartsteadRpgEnabled() || !McaCompat.isMcaVillager(villager)) {
            return HeartsteadRpgView.EMPTY;
        }
        return cachedEntity(RPGS, villager, RPG_TTL, () -> bridge().rpg(villager), HeartsteadRpgView.EMPTY);
    }

    public static HeartsteadSnapshot snapshot(Entity villager, @Nullable ServerPlayer viewer) {
        if (!active() || villager == null || !McaCompat.isMcaVillager(villager)) {
            return HeartsteadSnapshot.EMPTY;
        }
        return new HeartsteadSnapshot(
                villager.getUUID(),
                villager.getName().getString(),
                needs(villager),
                schedule(villager),
                identity(villager),
                social(villager),
                business(villager),
                petZoo(villager),
                settlement(villager, viewer),
                quest(villager, viewer),
                rpg(villager),
                true);
    }

    public static boolean tryApplyBoundedMoodlet(
            Entity villager,
            String id,
            int rawValue,
            float hours,
            String icon,
            String text) {
        if (!active() || !McaConversationsConfig.heartsteadMoodWriteback() || villager == null) {
            return false;
        }
        long now = villager.level().getGameTime();
        int cooldown = McaConversationsConfig.heartsteadMoodletCooldownTicks();
        Long until = MOODLET_COOLDOWNS.get(villager.getUUID());
        if (until != null && now < until) {
            COOLDOWN_BLOCKS.incrementAndGet();
            return false;
        }
        int clampedValue = Math.max(-2, Math.min(2, rawValue));
        float clampedHours = Math.max(0.5F, Math.min(6.0F, hours));
        if (bridge().applyMoodlet(villager, id, clampedValue, clampedHours, icon, text)) {
            if (MOODLET_COOLDOWNS.size() >= MAX_CACHED) {
                MOODLET_COOLDOWNS.clear();
            }
            MOODLET_COOLDOWNS.put(villager.getUUID(), now + cooldown);
            invalidateEntity(villager.getUUID());
            APPLIED_ACTIONS.incrementAndGet();
            return true;
        }
        return false;
    }

    public static boolean tryRunSocialAction(ServerPlayer player, Entity villager, String actionId) {
        if (!active() || player == null || villager == null || actionId == null || actionId.isBlank()) {
            return false;
        }
        long now = villager.level().getGameTime();
        String pairKey = player.getUUID() + "|" + villager.getUUID() + "|" + actionId;
        Long until = PAIR_ACTION_COOLDOWNS.get(pairKey);
        if (until != null && now < until) {
            COOLDOWN_BLOCKS.incrementAndGet();
            return false;
        }
        if (bridge().runSocialAction(player, villager, actionId)) {
            if (PAIR_ACTION_COOLDOWNS.size() >= MAX_CACHED) {
                PAIR_ACTION_COOLDOWNS.clear();
            }
            PAIR_ACTION_COOLDOWNS.put(pairKey, now + McaConversationsConfig.heartsteadActionCooldownTicks());
            invalidateEntity(villager.getUUID());
            APPLIED_ACTIONS.incrementAndGet();
            return true;
        }
        return false;
    }

    public static boolean tryQuestAction(ServerPlayer player, Entity villager, String kind, String questId) {
        if (!active() || !McaConversationsConfig.heartsteadQuestsEnabled() || player == null || villager == null) {
            return false;
        }
        boolean ok = bridge().questCommand(player, villager, kind, questId);
        if (ok) {
            invalidateEntity(villager.getUUID());
            APPLIED_ACTIONS.incrementAndGet();
        }
        return ok;
    }

    public static boolean tryWalkTo(Entity villager, BlockPos targetPos, int maxTicks) {
        if (!active() || villager == null || targetPos == null) {
            return false;
        }
        return bridge().walkVillagerTo(villager, targetPos, maxTicks);
    }

    public static void recordDeduplicatedChat() {
        DEDUP_CHATS.incrementAndGet();
    }

    public static void recordDeduplicatedGift() {
        DEDUP_GIFTS.incrementAndGet();
    }

    public static void recordIngestedMemory() {
        INGESTED_MEMORIES.incrementAndGet();
    }

    public static void recordIngestedGossip() {
        INGESTED_GOSSIP.incrementAndGet();
    }

    public static CacheStats cacheStats() {
        return new CacheStats(
                HITS.get(),
                MISSES.get(),
                NEEDS.size() + SCHEDULES.size() + IDENTITIES.size() + SOCIALS.size()
                        + BUSINESSES.size() + PET_ZOOS.size() + RPGS.size(),
                SETTLEMENTS.size() + QUESTS.size(),
                GENERATION.get(),
                DEDUP_CHATS.get(),
                DEDUP_GIFTS.get(),
                INGESTED_MEMORIES.get(),
                INGESTED_GOSSIP.get(),
                APPLIED_ACTIONS.get(),
                COOLDOWN_BLOCKS.get());
    }

    private static <T> T cachedEntity(Map<EntityKey, Cached<T>> map, Entity entity, int ttl,
                                      Supplier<T> loader, T empty) {
        if (entity == null || !(entity.level() instanceof ServerLevel level)) {
            return empty;
        }
        long now = level.getGameTime();
        EntityKey key = new EntityKey(ServerEpoch.current(), level.dimension().location().toString(), entity.getUUID());
        Cached<T> entry = map.get(key);
        if (entry != null && entry.fresh(now)) {
            HITS.incrementAndGet();
            return entry.value();
        }
        MISSES.incrementAndGet();
        T loaded = loader.get();
        if (map.size() >= MAX_CACHED) {
            map.clear();
        }
        map.put(key, new Cached<>(now, ttl, GENERATION.get(), loaded));
        return loaded;
    }

    private static <T> T cachedViewer(Map<ViewerKey, Cached<T>> map, Entity entity, @Nullable ServerPlayer viewer,
                                      int ttl, Supplier<T> loader, T empty) {
        if (entity == null || !(entity.level() instanceof ServerLevel level)) {
            return empty;
        }
        long now = level.getGameTime();
        UUID viewerId = viewer == null ? new UUID(0L, 0L) : viewer.getUUID();
        ViewerKey key = new ViewerKey(ServerEpoch.current(), level.dimension().location().toString(),
                entity.getUUID(), viewerId);
        Cached<T> entry = map.get(key);
        if (entry != null && entry.fresh(now)) {
            HITS.incrementAndGet();
            return entry.value();
        }
        MISSES.incrementAndGet();
        T loaded = loader.get();
        if (map.size() >= MAX_CACHED) {
            map.clear();
        }
        map.put(key, new Cached<>(now, ttl, GENERATION.get(), loaded));
        return loaded;
    }
}
