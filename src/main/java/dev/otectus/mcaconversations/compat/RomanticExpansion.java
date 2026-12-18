package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.social.romantic.RomanticExpansionReconciler;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Runtime facade, epoch-stamped player cache, and server lifecycle coordinator for MCA: Romantic
 * Expansion ({@code mcaromanticexpansion}).
 */
public final class RomanticExpansion {

    private static final int MAX_CACHED_PLAYERS = 256;
    private static final long SNAPSHOT_TTL_TICKS = 40L;

    private record CachedSnapshot(long gameTime, long generation, RomanticExpansionSnapshot snapshot) {
        boolean fresh(long now, long currentGen) {
            return generation == currentGen && now >= gameTime && now - gameTime < SNAPSHOT_TTL_TICKS;
        }
    }

    private static final Map<UUID, CachedSnapshot> CACHE = new ConcurrentHashMap<>();
    private static final AtomicLong GENERATION = new AtomicLong();
    private static final AtomicLong OBSERVED_EVENTS = new AtomicLong();
    private static final AtomicLong SUPPRESSED_DUPLICATES = new AtomicLong();

    private static volatile MinecraftServer activeServer;

    private RomanticExpansion() {
    }

    public static RomanticExpansionBridge bridge() {
        return RomanticExpansionBridge.Holder.get();
    }

    public static boolean active() {
        return McaConversationsConfig.romanticExpansionEnabled() && bridge().isAvailable();
    }

    public static void serverStarted(@Nullable MinecraftServer server) {
        activeServer = server;
        invalidateAll();
        bridge().serverStarted(server);
    }

    public static void serverStopped() {
        bridge().serverStopped();
        activeServer = null;
        invalidateAll();
    }

    public static void playerLoggedIn(@Nullable ServerPlayer player) {
        if (player == null || player.getServer() == null || !active()) {
            return;
        }
        invalidatePlayer(player.getUUID());
        RomanticExpansionReconciler.reconcilePlayer(player.getServer(), player);
    }

    public static void playerLoggedOut(@Nullable UUID playerUuid) {
        if (playerUuid != null) {
            CACHE.remove(playerUuid);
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
        if (playerUuid != null) {
            CACHE.remove(playerUuid);
        }
    }

    public static RomanticExpansionSnapshot snapshot(@Nullable ServerPlayer player) {
        if (player == null || !active()) {
            return RomanticExpansionSnapshot.EMPTY;
        }
        MinecraftServer server = player.getServer();
        long now = server != null ? server.overworld().getGameTime() : 0L;
        long gen = GENERATION.get();
        CachedSnapshot cached = CACHE.get(player.getUUID());
        if (cached != null && cached.fresh(now, gen)) {
            return cached.snapshot();
        }
        RomanticExpansionSnapshot fresh = bridge().captureSnapshot(player, ServerEpoch.current());
        if (CACHE.size() >= MAX_CACHED_PLAYERS) {
            CACHE.clear();
        }
        CACHE.put(player.getUUID(), new CachedSnapshot(now, gen, fresh));
        return fresh;
    }

    public static boolean isPlayerInPairedActivity(@Nullable ServerPlayer player) {
        if (player == null || !active()) {
            return false;
        }
        RomanticExpansionBridge b = bridge();
        return b.isInSharedUmbrella(player) || b.isCarryingOrCarried(player);
    }

    public static long observedEvents() {
        return OBSERVED_EVENTS.get();
    }

    public static long suppressedDuplicates() {
        return SUPPRESSED_DUPLICATES.get();
    }

    public static void recordSuppressedDuplicate() {
        SUPPRESSED_DUPLICATES.incrementAndGet();
    }

    // --- Event callbacks dispatched from compat/romantic observer onto server thread --------------

    public static void onProposalResponded(@Nullable ServerPlayer responder, @Nullable UUID proposerUuid, boolean accepted) {
        OBSERVED_EVENTS.incrementAndGet();
        if (responder == null || proposerUuid == null || !active()) {
            return;
        }
        invalidatePlayer(responder.getUUID());
        invalidatePlayer(proposerUuid);
        MinecraftServer server = responder.getServer() != null ? responder.getServer() : activeServer;
        if (server == null) {
            return;
        }
        UUID responderUuid = responder.getUUID();
        server.execute(() -> {
            invalidatePlayer(responderUuid);
            invalidatePlayer(proposerUuid);
            if (accepted) {
                RomanticExpansionReconciler.onProposalAcceptedDeferred(server, responderUuid, proposerUuid);
            }
        });
    }

    public static void onMarriageChanged(@Nullable ServerPlayer playerA, @Nullable UUID playerBUuid, String changeType) {
        OBSERVED_EVENTS.incrementAndGet();
        if (playerA == null || playerBUuid == null || changeType == null || !active()) {
            return;
        }
        invalidatePlayer(playerA.getUUID());
        invalidatePlayer(playerBUuid);
        MinecraftServer server = playerA.getServer() != null ? playerA.getServer() : activeServer;
        if (server == null) {
            return;
        }
        UUID playerAUuid = playerA.getUUID();
        server.execute(() -> {
            invalidatePlayer(playerAUuid);
            invalidatePlayer(playerBUuid);
            RomanticExpansionReconciler.onMarriageChangedDeferred(server, playerAUuid, playerBUuid, changeType);
        });
    }

    public static void onAffectionChanged(@Nullable ServerPlayer owner, @Nullable UUID targetUuid,
                                          int oldValue, int newValue, String reason) {
        OBSERVED_EVENTS.incrementAndGet();
        if (owner == null || targetUuid == null || !active()) {
            return;
        }
        invalidatePlayer(owner.getUUID());
        invalidatePlayer(targetUuid);
        int delta = newValue - oldValue;
        // Only record discrete interaction gestures (bouquet = +8) as a soft bouquet reflection cue;
        // never infer engagement or marriage from affection deltas.
        if (!"INTERACTION".equalsIgnoreCase(reason) || delta != 8) {
            return;
        }
        MinecraftServer server = owner.getServer() != null ? owner.getServer() : activeServer;
        if (server == null) {
            return;
        }
        UUID ownerUuid = owner.getUUID();
        server.execute(() -> RomanticExpansionReconciler.onBouquetExchangeDeferred(server, ownerUuid, targetUuid));
    }

    public static void onRomanticEventTriggered(@Nullable ServerPlayer player, @Nullable UUID partnerUuid, String eventId) {
        OBSERVED_EVENTS.incrementAndGet();
        if (player == null || partnerUuid == null || eventId == null || eventId.isBlank() || !active()) {
            return;
        }
        invalidatePlayer(player.getUUID());
        invalidatePlayer(partnerUuid);
        MinecraftServer server = player.getServer() != null ? player.getServer() : activeServer;
        if (server == null) {
            return;
        }
        UUID playerUuid = player.getUUID();
        server.execute(() -> RomanticExpansionReconciler.onRomanticEventDeferred(server, playerUuid, partnerUuid, eventId));
    }

    public static void onSharedUmbrellaEstablished(@Nullable ServerPlayer playerA, @Nullable UUID playerBUuid) {
        OBSERVED_EVENTS.incrementAndGet();
        if (playerA == null || playerBUuid == null || !active()) {
            return;
        }
        invalidatePlayer(playerA.getUUID());
        invalidatePlayer(playerBUuid);
        MinecraftServer server = playerA.getServer() != null ? playerA.getServer() : activeServer;
        if (server == null) {
            return;
        }
        UUID playerAUuid = playerA.getUUID();
        server.execute(() -> {
            invalidatePlayer(playerAUuid);
            invalidatePlayer(playerBUuid);
            RomanticExpansionReconciler.onSharedUmbrellaEstablishedDeferred(server, playerAUuid, playerBUuid);
        });
    }
}
