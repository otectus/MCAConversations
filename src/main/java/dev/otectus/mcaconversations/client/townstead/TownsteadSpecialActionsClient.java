package dev.otectus.mcaconversations.client.townstead;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages;
import dev.otectus.mcaconversations.client.dialogue.cinematic.McaClientScreenBridge;
import dev.otectus.mcaconversations.client.dialogue.dev.DialogueTraceLog;
import dev.otectus.mcaconversations.compat.policy.InteractionPolicy;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import dev.otectus.mcaconversations.network.InteractionRouteQueryC2S;
import dev.otectus.mcaconversations.network.TownsteadSpecialActionsS2C;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The client's scoped view of the server's interaction route for the villager on screen (C02).
 *
 * <p>Key invariants:
 * <ul>
 *   <li>A fresh open ALWAYS invalidates any prior grant and in-flight requests, even for the same
 *       villager UUID reopened on the same tick.</li>
 *   <li>Renewals for the same open host retain the live grant until it expires or a newer reply
 *       arrives, and keep a small bounded ring of in-flight requests so slow links do not discard
 *       legitimate delayed replies forever.</li>
 *   <li>An unsolicited withdrawal ({@code request == 0}) can never grant, validates epoch,
 *       dimension, entity incarnation/session, and monotonic revision, advances the revision floor
 *       even while a prior query is still in flight, and immediately invalidates matching grants
 *       and superseded in-flight queries (e.g. revocation rev 12 permanently blocks delayed reply
 *       rev 11).</li>
 *   <li>All state is bound to the active connection and cleared on disconnect, world change, or
 *       dimension transfer.</li>
 * </ul>
 */
@EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT)
public final class TownsteadSpecialActionsClient {

    /** Re-ask this many ticks before a grant expires, so a reading player is never left without one. */
    static final int REFRESH_MARGIN = 10;
    /** An outstanding query older than this triggers a bounded retry while keeping recent requests matchable. */
    static final int QUERY_TIMEOUT = 20;
    /** Bounded in-flight query ring per open host so delayed slow-link replies can still resolve. */
    static final int MAX_PENDING_PER_OPEN = 4;

    record Outstanding(
            @Nullable Object connection,
            long openToken,
            ResourceLocation dimension,
            UUID subject,
            int runtimeId,
            long request,
            long sentAt) {
    }

    /** What the server granted for one villager incarnation on one open host. */
    public record Grant(
            @Nullable Object connection,
            long openToken,
            ResourceLocation dimension,
            UUID subject,
            int runtimeId,
            long epoch,
            long revision,
            long generation,
            @Nullable UUID session,
            InteractionPolicy.Route route,
            int flags,
            long expiresAt) {

        public boolean generic() {
            return route == InteractionPolicy.Route.GENERIC;
        }

        public boolean has(int flag) {
            return generic() && (flags & flag) == flag;
        }

        public long remainingTicks(long nowTick) {
            return Math.max(0L, expiresAt - nowTick);
        }
    }

    /** Request ids never repeat within a JVM, so they never repeat within a connection either. */
    private static final AtomicLong NEXT_REQUEST = new AtomicLong();

    private static final Deque<Outstanding> PENDING = new ArrayDeque<>(MAX_PENDING_PER_OPEN);
    @Nullable private static Grant grant;
    @Nullable private static Object activeConnection;
    @Nullable private static ResourceLocation activeDimension;
    @Nullable private static Long epoch;
    @Nullable private static Long lastGeneration;
    private static long highWater;
    private static long activeOpenToken;
    private static long clientTick;
    @Nullable private static Boolean townsteadLoadedOverrideForTest;
    private static boolean bypassLiveEntityLookupForTest;

    private TownsteadSpecialActionsClient() {
    }

    // --- queries ----------------------------------------------------------------------------------

    /**
     * Fresh open for an interaction screen: unconditionally invalidates any prior grant and
     * superseded pending requests (including same-UUID reopens on the same tick) before sending a
     * new scoped route query.
     */
    public static long queryForNewOpen(@Nullable Object hostScreen, long openToken, @Nullable Entity villager) {
        if (villager == null || !townsteadInstalled()) {
            return 0L;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.getConnection() == null) {
            return 0L;
        }
        return queryInternal(mc.getConnection(), mc.level.dimension().location(),
                openToken, villager.getUUID(), villager.getId(), true, true);
    }

    /** Backwards-compatible entry point treating direct query calls as fresh opens. */
    public static void query(@Nullable Entity villager) {
        long token = TalkOwnershipCoordinator.currentOpenToken();
        if (token == 0L) {
            token = NEXT_REQUEST.incrementAndGet();
        }
        queryForNewOpen(null, token, villager);
    }

    /** Renewal for the SAME open host: keeps the live grant while refreshing before expiry. */
    public static long queryRenewal(long openToken, @Nullable Entity villager) {
        if (villager == null || !townsteadInstalled()) {
            return 0L;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.getConnection() == null) {
            return 0L;
        }
        return queryInternal(mc.getConnection(), mc.level.dimension().location(),
                openToken, villager.getUUID(), villager.getId(), false, true);
    }

    static long queryInternal(
            @Nullable Object connection,
            ResourceLocation dimension,
            long openToken,
            UUID subject,
            int runtimeId,
            boolean freshOpen,
            boolean sendPacket) {
        synchronizeConnectionState(connection, dimension);
        if (freshOpen || activeOpenToken != openToken) {
            grant = null;
            PENDING.clear();
            activeOpenToken = openToken;
        }
        long request = NEXT_REQUEST.incrementAndGet();
        Outstanding entry = new Outstanding(connection, openToken, dimension, subject, runtimeId, request, clientTick);
        while (PENDING.size() >= MAX_PENDING_PER_OPEN) {
            PENDING.removeFirst();
        }
        PENDING.addLast(entry);
        DialogueTraceLog.record(clientTick, freshOpen ? "route.query_open" : "route.query_renew",
                "token=" + openToken + " req=" + request + " villager=" + DialogueTraceLog.shortUuid(subject)
                        + " rid=" + runtimeId);
        if (sendPacket) {
            try {
                ConversationsNetwork.sendRouteQuery(
                        new InteractionRouteQueryC2S(dimension, subject, runtimeId, request));
            } catch (Throwable t) {
                PENDING.removeLastOccurrence(entry);
                return 0L;
            }
        }
        return request;
    }

    /** One route reply or unsolicited revocation from the server. */
    public static void accept(@Nullable TownsteadSpecialActionsS2C packet) {
        if (packet == null || packet.malformed()) {
            return;
        }
        Minecraft mc = bypassLiveEntityLookupForTest ? null : Minecraft.getInstance();
        Object conn = mc != null ? mc.getConnection() : activeConnection;
        ResourceLocation dim = (mc != null && mc.level != null) ? mc.level.dimension().location() : activeDimension;
        acceptInternal(packet, conn, dim, liveSessionId());
    }

    static boolean acceptInternal(
            @Nullable TownsteadSpecialActionsS2C packet,
            @Nullable Object connection,
            @Nullable ResourceLocation currentDimension,
            @Nullable UUID liveSession) {
        if (packet == null || packet.malformed()) {
            return false;
        }
        synchronizeConnectionState(connection, currentDimension);
        if (currentDimension != null && !currentDimension.equals(packet.dimension())) {
            return false;
        }
        if (epoch != null && epoch != packet.epoch()) {
            return false;
        }

        if (packet.request() == 0L) {
            return acceptUnsolicitedRevocation(packet, liveSession);
        }

        // Match against the bounded in-flight ring for the currently active open host.
        Outstanding matched = null;
        for (Outstanding candidate : PENDING) {
            if (candidate.request() == packet.request()
                    && candidate.openToken() == activeOpenToken
                    && Objects.equals(candidate.connection(), connection)
                    && candidate.subject().equals(packet.subject())
                    && candidate.runtimeId() == packet.runtimeId()
                    && candidate.dimension().equals(packet.dimension())) {
                matched = candidate;
                break;
            }
        }
        if (matched == null) {
            return false;
        }
        if (packet.revision() <= highWater) {
            return false;
        }
        if (packet.session() != null && liveSession != null && !packet.session().equals(liveSession)) {
            return false;
        }

        epoch = packet.epoch();
        highWater = packet.revision();
        boolean generationChanged = lastGeneration != null && lastGeneration != packet.generation();
        lastGeneration = packet.generation();

        // Prune the matched request and any older requests for this open.
        while (!PENDING.isEmpty()) {
            Outstanding head = PENDING.peekFirst();
            if (head.request() <= matched.request()) {
                PENDING.removeFirst();
            } else {
                break;
            }
        }

        grant = new Grant(
                connection,
                matched.openToken(),
                packet.dimension(),
                packet.subject(),
                packet.runtimeId(),
                packet.epoch(),
                packet.revision(),
                packet.generation(),
                packet.session(),
                packet.route(),
                packet.flags(),
                clientTick + packet.ttl());

        DialogueTraceLog.record(clientTick, "route.accept",
                "token=" + matched.openToken() + " req=" + packet.request()
                        + " rev=" + packet.revision() + " gen=" + packet.generation()
                        + (generationChanged ? " (genChanged)" : "")
                        + " route=" + packet.route() + " ttl=" + packet.ttl());
        TalkOwnershipCoordinator.onRouteReply(matched.openToken(), packet.route(), packet.revision());
        return true;
    }

    private static boolean acceptUnsolicitedRevocation(
            TownsteadSpecialActionsS2C packet,
            @Nullable UUID liveSession) {
        // Unsolicited packets may NEVER grant.
        if (packet.generic()) {
            return false;
        }
        // Reject stale withdrawals at or below the revision floor.
        if (packet.revision() <= highWater) {
            return false;
        }
        // Validate session if both client and revocation name one.
        if (packet.session() != null && liveSession != null && !packet.session().equals(liveSession)) {
            return false;
        }

        boolean matchesGrant = grant != null
                && grant.subject().equals(packet.subject())
                && grant.runtimeId() == packet.runtimeId()
                && grant.dimension().equals(packet.dimension())
                && (packet.session() == null || grant.session() == null || packet.session().equals(grant.session()));
        boolean matchesPending = false;
        for (Outstanding o : PENDING) {
            if (o.subject().equals(packet.subject())
                    && o.runtimeId() == packet.runtimeId()
                    && o.dimension().equals(packet.dimension())) {
                matchesPending = true;
                break;
            }
        }
        boolean matchesHost = TalkOwnershipCoordinator.activeHost() != null
                && packet.subject().equals(TalkOwnershipCoordinator.activeHost().villagerUuid())
                && (TalkOwnershipCoordinator.activeHost().runtimeId() < 0
                || TalkOwnershipCoordinator.activeHost().runtimeId() == packet.runtimeId());

        if (!matchesGrant && !matchesPending && !matchesHost) {
            return false;
        }

        // Advance revision floor even when the original query is still in flight so a delayed
        // generic reply with an older revision (e.g. rev 11 after revocation rev 12) is rejected.
        epoch = packet.epoch();
        highWater = packet.revision();
        lastGeneration = packet.generation();

        if (matchesGrant) {
            grant = null;
        }
        PENDING.removeIf(o -> o.subject().equals(packet.subject())
                && o.runtimeId() == packet.runtimeId()
                && o.dimension().equals(packet.dimension()));

        DialogueTraceLog.record(clientTick, "route.revoke_applied",
                "rev=" + packet.revision() + " gen=" + packet.generation()
                        + " villager=" + DialogueTraceLog.shortUuid(packet.subject())
                        + " rid=" + packet.runtimeId());
        TalkOwnershipCoordinator.onRouteRevoked(packet.subject(), packet.runtimeId(), packet.revision());
        return true;
    }

    // --- reads ------------------------------------------------------------------------------------

    /** The live grant for this villager, or null: pending, unknown, expired and foreign all read null. */
    @Nullable
    public static Grant grantFor(@Nullable UUID villagerId) {
        Grant current = grant;
        if (current == null || villagerId == null || !current.subject().equals(villagerId)
                || clientTick >= current.expiresAt()) {
            return null;
        }
        if (bypassLiveEntityLookupForTest) {
            if (activeDimension != null && !activeDimension.equals(current.dimension())) {
                return null;
            }
            if (!Objects.equals(activeConnection, current.connection())) {
                return null;
            }
            return current;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || !Objects.equals(mc.getConnection(), current.connection())
                || !mc.level.dimension().location().equals(current.dimension())) {
            return null;
        }
        Entity entity = mc.level.getEntity(current.runtimeId());
        if (entity == null || !entity.isAlive() || entity.isRemoved() || !villagerId.equals(entity.getUUID())) {
            return null;
        }
        return current;
    }

    /** True only with a live generic grant for this villager. Without Townstead, always true. */
    public static boolean genericGranted(@Nullable UUID villagerId) {
        if (!townsteadInstalled()) {
            return true;
        }
        Grant current = grantFor(villagerId);
        return current != null && current.has(TownsteadSpecialActionsS2C.FLAG_GENERIC_PROFILE);
    }

    /** May Conversations number and capture digits on this villager's native page? */
    public static boolean numericOverlayGranted(@Nullable UUID villagerId) {
        if (!townsteadInstalled()) {
            return true;
        }
        Grant current = grantFor(villagerId);
        return current != null && current.has(TownsteadSpecialActionsS2C.FLAG_NUMERIC_OVERLAY);
    }

    /** May Conversations offer a link to this ordinary villager's Career Tree? */
    public static boolean careerLinkGranted(@Nullable UUID villagerId) {
        Grant current = grantFor(villagerId);
        return current != null && current.has(TownsteadSpecialActionsS2C.FLAG_CAREER_LINK);
    }

    /** The runtime id the server confirmed for this villager, or -1. */
    public static int confirmedEntityId(@Nullable UUID villagerId) {
        Grant current = grantFor(villagerId);
        return current == null ? -1 : current.runtimeId();
    }

    /** Whether a route query is currently in flight for {@code villagerId}. */
    public static boolean isQueryPending(@Nullable UUID villagerId) {
        if (villagerId == null) {
            return false;
        }
        for (Outstanding o : PENDING) {
            if (villagerId.equals(o.subject())) {
                return true;
            }
        }
        return false;
    }

    public static long currentClientTick() {
        return clientTick;
    }

    public static long highWaterRevision() {
        return highWater;
    }

    public static String diagnoseLine() {
        Grant g = grant;
        return "routeGrant=" + (g == null ? "none" : g.route() + "(rev=" + g.revision()
                + ",gen=" + g.generation() + ",rem=" + g.remainingTicks(clientTick) + "t)")
                + " pendingQueries=" + PENDING.size()
                + " highWater=" + highWater;
    }

    // --- lifecycle --------------------------------------------------------------------------------

    /** Drops grants/queries belonging to a closed host screen. */
    public static void clearForHost(long openToken) {
        if (openToken == 0L || activeOpenToken == openToken) {
            grant = null;
            PENDING.clear();
            activeOpenToken = 0L;
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        clientTick++;
        if (!townsteadInstalled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.getConnection() == null) {
            clear();
            return;
        }
        synchronizeConnectionState(mc.getConnection(), mc.level.dimension().location());
        Entity onScreen = villagerOnScreen(mc.screen);
        if (onScreen == null) {
            // Keep grants only while an interaction or Townstead RPG screen (or tracked child) is open.
            if (!ClientChoiceMessages.isChildDialogueScreen(mc.screen)) {
                grant = null;
                PENDING.clear();
                activeOpenToken = 0L;
            }
            return;
        }
        long hostToken = TalkOwnershipCoordinator.currentOpenToken();
        if (hostToken == 0L) {
            hostToken = activeOpenToken != 0L ? activeOpenToken : NEXT_REQUEST.incrementAndGet();
        }
        Grant current = grant;
        boolean sameSubject = current != null
                && current.subject().equals(onScreen.getUUID())
                && current.runtimeId() == onScreen.getId()
                && current.dimension().equals(mc.level.dimension().location())
                && Objects.equals(current.connection(), mc.getConnection());
        boolean expiring = !sameSubject || clientTick >= current.expiresAt() - REFRESH_MARGIN;
        Outstanding latestPending = PENDING.peekLast();
        boolean waiting = latestPending != null
                && latestPending.openToken() == hostToken
                && latestPending.subject().equals(onScreen.getUUID())
                && latestPending.runtimeId() == onScreen.getId()
                && (clientTick - latestPending.sentAt()) < QUERY_TIMEOUT;
        if (expiring && !waiting) {
            if (sameSubject) {
                queryRenewal(hostToken, onScreen);
            } else {
                queryForNewOpen(mc.screen, hostToken, onScreen);
            }
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
        TalkOwnershipCoordinator.clearAll();
    }

    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone event) {
        clear();
        TalkOwnershipCoordinator.clearAll();
    }

    /** The villager of an open MCA interaction screen or Townstead dialogue screen, or null. */
    @Nullable
    private static Entity villagerOnScreen(@Nullable Screen screen) {
        if (screen == null) {
            return null;
        }
        boolean mca = McaClientScreenBridge.isMcaInteractScreen(screen);
        boolean rpg = TownsteadDialogueGuiOverride.RPG_DIALOGUE_SCREEN.equals(screen.getClass().getName());
        if (!mca && !rpg) {
            return null;
        }
        Object villager = readField(screen, "villager");
        return villager instanceof Entity entity ? entity : null;
    }

    private static void synchronizeConnectionState(@Nullable Object connection, @Nullable ResourceLocation dimension) {
        if (!Objects.equals(activeConnection, connection)) {
            grant = null;
            PENDING.clear();
            epoch = null;
            lastGeneration = null;
            highWater = 0L;
            activeOpenToken = 0L;
            activeConnection = connection;
            activeDimension = dimension;
            return;
        }
        if (activeDimension != null && dimension != null && !activeDimension.equals(dimension)) {
            grant = null;
            PENDING.clear();
            activeOpenToken = 0L;
            activeDimension = dimension;
        } else if (activeDimension == null && dimension != null) {
            activeDimension = dimension;
        }
    }

    @Nullable
    private static UUID liveSessionId() {
        if (bypassLiveEntityLookupForTest) {
            return null;
        }
        try {
            return ClientChoiceMessages.currentRef().sessionId();
        } catch (Throwable t) {
            return null;
        }
    }

    /** Disconnect, respawn or dimension change: every grant and pending query is gone. */
    public static void clear() {
        grant = null;
        PENDING.clear();
        epoch = null;
        lastGeneration = null;
        highWater = 0L;
        activeOpenToken = 0L;
        activeConnection = null;
        activeDimension = null;
    }

    private static boolean townsteadInstalled() {
        Boolean override = townsteadLoadedOverrideForTest;
        if (override != null) {
            return override;
        }
        try {
            return ModList.get() != null && ModList.get().isLoaded("townstead");
        } catch (Throwable t) {
            return false;
        }
    }

    @Nullable
    private static Object readField(Object target, String name) {
        for (Class<?> c = target.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(target);
            } catch (NoSuchFieldException ignored) {
                // keep looking up the hierarchy
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    // --- Test seams -------------------------------------------------------------------------------

    static void configureForTest(@Nullable Boolean townsteadLoaded, boolean bypassEntityLookup, long tick) {
        clear();
        townsteadLoadedOverrideForTest = townsteadLoaded;
        bypassLiveEntityLookupForTest = bypassEntityLookup;
        clientTick = tick;
    }

    static void advanceTickForTest(long delta) {
        clientTick += Math.max(0L, delta);
    }

    static int pendingCountForTest() {
        return PENDING.size();
    }

    static void resetForTest() {
        clear();
        townsteadLoadedOverrideForTest = null;
        bypassLiveEntityLookupForTest = false;
        clientTick = 0L;
    }
}
