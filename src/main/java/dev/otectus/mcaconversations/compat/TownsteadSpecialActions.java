package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.policy.InteractionPolicy;
import dev.otectus.mcaconversations.conversation.ConversationHandle;
import dev.otectus.mcaconversations.conversation.ConversationPresence;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import dev.otectus.mcaconversations.network.TownsteadSpecialActionsS2C;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Answers a client's {@code InteractionRouteQueryC2S} with the interaction route for one villager
 * incarnation, and revokes a client's grant when an interaction moves to its native owner.
 *
 * <p>The route is {@link InteractionPolicy}'s decision; this class only scopes it to a screen and
 * puts it on the wire. A reply grants nothing beyond "Conversations may serve the next eligible action
 * on this screen" for at most {@link #TTL_TICKS} ticks; it never changes an already-open native UI.
 * Nothing private reaches the wire: no Persona flag, story id, story label or reason.
 */
public final class TownsteadSpecialActions {

    /** How long a granted route stays usable on the client before it must be asked again. */
    public static final int TTL_TICKS = 40;
    /** Queries per player per {@link #RATE_WINDOW_TICKS}. */
    static final int RATE_LIMIT = 4;
    static final int RATE_WINDOW_TICKS = 20;
    /** How far from the villager a query is still believed. Generous: a search radius, not a rule. */
    private static final double MAX_QUERY_DISTANCE_SQR = 16.0D * 16.0D;

    private static final Map<UUID, long[]> RATE = new ConcurrentHashMap<>();
    private static final Map<UUID, AtomicLong> REVISIONS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_REQUEST = new ConcurrentHashMap<>();

    private TownsteadSpecialActions() {
    }

    /** Server thread: validates one query and replies, or stays silent. */
    public static void onQuery(ServerPlayer player, ResourceLocation dimension, UUID subject, int runtimeId,
                               long request) {
        if (player == null || player.hasDisconnected() || !player.isAlive() || subject == null) {
            return;
        }
        if (!Townstead.isLoaded() || !allow(player)) {
            return;
        }
        // Requests within one connection never repeat and only grow; an older or replayed id is ignored.
        Long last = LAST_REQUEST.get(player.getUUID());
        if (last != null && request <= last) {
            return;
        }
        ServerLevel level = player.serverLevel();
        if (!level.dimension().location().equals(dimension)) {
            return;
        }
        Entity target = level.getEntity(subject);
        if (target == null || target.getId() != runtimeId || !target.isAlive() || target.isRemoved()
                || player.distanceToSqr(target) > MAX_QUERY_DISTANCE_SQR) {
            return;
        }
        if (!McaCompat.isMcaVillager(target)
                && !dev.otectus.mcaconversations.compat.mobcompat.MobCompatPersons.isTalkablePerson(target)) {
            return;
        }
        LAST_REQUEST.put(player.getUUID(), request);
        ConversationsNetwork.sendTownsteadSpecialActions(player, route(player, target, request));
    }

    /**
     * Unsolicited ({@code request == 0}): tells the client its grant for this villager no longer
     * holds. Sent only when the route is not generic, so it can only ever withdraw.
     */
    public static void revokeIfOwned(ServerPlayer player, @Nullable Entity villager) {
        if (player == null || villager == null || !Townstead.isLoaded()) {
            return;
        }
        TownsteadSpecialActionsS2C reply = route(player, villager, 0L);
        if (!reply.generic()) {
            ConversationsNetwork.sendTownsteadSpecialActions(player, reply);
        }
    }

    /** The scoped route reply for this pair. Never throws. */
    static TownsteadSpecialActionsS2C route(ServerPlayer player, Entity villager, long request) {
        InteractionPolicy.Decision decision = InteractionPolicy.evaluate(player, villager,
                InteractionPolicy.Surface.INSPECT);
        int flags = 0;
        if (decision.generic()) {
            flags |= TownsteadSpecialActionsS2C.FLAG_GENERIC_PROFILE;
            flags |= TownsteadSpecialActionsS2C.FLAG_NUMERIC_OVERLAY;
            if (Townstead.system(TownsteadSystems.CAREERS)
                    && Townstead.bridge().careerTreeLink(villager) == TownsteadProbe.YES) {
                flags |= TownsteadSpecialActionsS2C.FLAG_CAREER_LINK;
            }
        }
        UUID session = ConversationPresence.ofPlayer(player.getUUID())
                .filter(handle -> villager.getUUID().equals(handle.villagerId()))
                .map(ConversationHandle::sessionId).orElse(null);
        long revision = REVISIONS.computeIfAbsent(player.getUUID(), id -> new AtomicLong()).incrementAndGet();
        return new TownsteadSpecialActionsS2C(ServerEpoch.current(), villager.level().dimension().location(),
                villager.getUUID(), villager.getId(), request, revision, decision.generation(),
                TTL_TICKS, decision.route(), flags, session);
    }

    private static boolean allow(ServerPlayer player) {
        long now = player.serverLevel().getGameTime();
        long[] window = RATE.computeIfAbsent(player.getUUID(), id -> new long[]{now, 0L});
        synchronized (window) {
            if (now - window[0] >= RATE_WINDOW_TICKS || now < window[0]) {
                window[0] = now;
                window[1] = 0L;
            }
            return ++window[1] <= RATE_LIMIT;
        }
    }

    /** A player left: their counters and request high-water mark go with them. */
    public static void forget(UUID player) {
        if (player != null) {
            RATE.remove(player);
            REVISIONS.remove(player);
            LAST_REQUEST.remove(player);
        }
    }

    /** Clears all process-static rate/revision state on server stop. */
    public static void reset() {
        RATE.clear();
        REVISIONS.clear();
        LAST_REQUEST.clear();
    }

    /** True when the integration is on at all; used to skip the query plumbing entirely when not. */
    public static boolean relevant() {
        return Townstead.isLoaded() && McaConversationsConfig.COMMON != null;
    }
}
