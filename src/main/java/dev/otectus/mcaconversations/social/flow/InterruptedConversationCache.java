package dev.otectus.mcaconversations.social.flow;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Bounded per-world cache holding interrupted conversations briefly so a player returning after a
 * minor interruption resumes their discussion instead of restarting with a cold greeting.
 */
public final class InterruptedConversationCache {

    public static final long RESUME_TTL_TICKS = 12_000L; // Half an in-game day
    private static final int MAX_ENTRIES = 1024;

    private record PairKey(UUID playerId, UUID villagerId) {
    }

    private static final Map<PairKey, ConversationTurnContext> CACHE = Collections.synchronizedMap(
            new LinkedHashMap<>(64, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<PairKey, ConversationTurnContext> eldest) {
                    return size() > MAX_ENTRIES;
                }
            });

    private InterruptedConversationCache() {
    }

    public static void storeInterrupted(ConversationTurnContext ctx, long nowTick) {
        if (ctx == null || ctx.playerId() == null || ctx.villagerId() == null || ctx.turnCount() == 0) {
            return;
        }
        ctx.markInterrupted(nowTick);
        CACHE.put(new PairKey(ctx.playerId(), ctx.villagerId()), ctx);
    }

    public static Optional<ConversationTurnContext> popResumable(UUID playerId, UUID villagerId, long nowTick) {
        if (playerId == null || villagerId == null) {
            return Optional.empty();
        }
        ConversationTurnContext ctx = CACHE.remove(new PairKey(playerId, villagerId));
        if (ctx == null || isExpired(ctx, nowTick)) {
            return Optional.empty();
        }
        ctx.resume(nowTick);
        return Optional.of(ctx);
    }

    public static Optional<ConversationTurnContext> peekResumable(UUID playerId, UUID villagerId, long nowTick) {
        if (playerId == null || villagerId == null) {
            return Optional.empty();
        }
        PairKey key = new PairKey(playerId, villagerId);
        ConversationTurnContext ctx = CACHE.get(key);
        if (ctx == null) {
            return Optional.empty();
        }
        if (isExpired(ctx, nowTick)) {
            CACHE.remove(key, ctx);
            return Optional.empty();
        }
        return Optional.of(ctx);
    }

    private static boolean isExpired(ConversationTurnContext ctx, long nowTick) {
        long elapsed = nowTick - ctx.lastTurnTick();
        return elapsed < 0L || elapsed > RESUME_TTL_TICKS;
    }

    public static void clearPlayer(UUID playerId) {
        if (playerId == null) {
            return;
        }
        synchronized (CACHE) {
            CACHE.keySet().removeIf(k -> playerId.equals(k.playerId()));
        }
    }

    public static void reset() {
        CACHE.clear();
    }
}
