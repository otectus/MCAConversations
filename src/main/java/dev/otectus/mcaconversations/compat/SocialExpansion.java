package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.social.socialexpansion.SocialExpansionEventIngest;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Runtime facade, epoch-stamped pair cache, and lifecycle coordinator for MCA Social Expansion
 * ({@code mcasocial}).
 */
public final class SocialExpansion {

    private static final int MAX_CACHED_PAIRS = 512;
    private static final long SNAPSHOT_TTL_TICKS = 40L;

    private record PairKey(UUID playerUuid, UUID villagerUuid) {
    }

    private record CachedSnapshot(long gameTime, long generation, SocialExpansionSnapshot snapshot) {
        boolean fresh(long now, long currentGen) {
            return generation == currentGen && now >= gameTime && now - gameTime < SNAPSHOT_TTL_TICKS;
        }
    }

    private static final Map<PairKey, CachedSnapshot> CACHE = new ConcurrentHashMap<>();
    private static final AtomicLong GENERATION = new AtomicLong();
    private static final AtomicLong PURGED_CONTACTS = new AtomicLong();
    private static final AtomicLong INGESTED_EXCHANGES = new AtomicLong();
    private static final AtomicLong DELEGATED_CONFLICT_STEPS = new AtomicLong();

    private SocialExpansion() {
    }

    public static SocialExpansionBridge bridge() {
        return SocialExpansionBridge.Holder.get();
    }

    public static boolean active() {
        return McaConversationsConfig.socialExpansionEnabled() && bridge().isAvailable();
    }

    public static void serverStarted(@Nullable MinecraftServer server) {
        invalidateAll();
    }

    public static void serverStopped() {
        invalidateAll();
        SocialExpansionEventIngest.reset();
    }

    public static void playerLoggedIn(@Nullable ServerPlayer player) {
        if (player == null || player.getServer() == null || !active()) {
            return;
        }
        invalidatePlayer(player.getUUID());
        SocialExpansionEventIngest.syncPlayer(player.getServer(), player);
    }

    public static void playerLoggedOut(@Nullable UUID playerUuid) {
        if (playerUuid != null) {
            invalidatePlayer(playerUuid);
            SocialExpansionEventIngest.clearPlayer(playerUuid);
        }
    }

    public static void onReload() {
        invalidateAll();
    }

    public static void invalidateAll() {
        CACHE.clear();
        GENERATION.incrementAndGet();
    }

    public static void invalidatePlayer(@Nullable UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        CACHE.keySet().removeIf(k -> playerUuid.equals(k.playerUuid()));
    }

    public static void invalidatePair(@Nullable UUID playerUuid, @Nullable UUID villagerUuid) {
        if (playerUuid != null && villagerUuid != null) {
            CACHE.remove(new PairKey(playerUuid, villagerUuid));
        }
    }

    public static SocialExpansionSnapshot snapshot(@Nullable ServerPlayer player, @Nullable Entity villager) {
        if (player == null || villager == null || !active()) {
            return SocialExpansionSnapshot.EMPTY;
        }
        MinecraftServer server = player.getServer();
        long now = server != null ? server.overworld().getGameTime() : 0L;
        long gen = GENERATION.get();
        PairKey key = new PairKey(player.getUUID(), villager.getUUID());
        CachedSnapshot cached = CACHE.get(key);
        if (cached != null && cached.fresh(now, gen)) {
            return cached.snapshot();
        }
        SocialExpansionSnapshot fresh = bridge().captureSnapshot(player, villager, ServerEpoch.current());
        if (CACHE.size() >= MAX_CACHED_PAIRS) {
            CACHE.clear();
        }
        CACHE.put(key, new CachedSnapshot(now, gen, fresh));
        return fresh;
    }

    public static void recordPurgedContact() {
        PURGED_CONTACTS.incrementAndGet();
    }

    public static void recordIngestedExchange() {
        INGESTED_EXCHANGES.incrementAndGet();
    }

    public static void recordDelegatedConflictStep() {
        DELEGATED_CONFLICT_STEPS.incrementAndGet();
    }

    public static long purgedContacts() {
        return PURGED_CONTACTS.get();
    }

    public static long ingestedExchanges() {
        return INGESTED_EXCHANGES.get();
    }

    public static long delegatedConflictSteps() {
        return DELEGATED_CONFLICT_STEPS.get();
    }
}
