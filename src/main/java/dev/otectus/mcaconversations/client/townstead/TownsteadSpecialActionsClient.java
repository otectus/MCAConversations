package dev.otectus.mcaconversations.client.townstead;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.client.dialogue.cinematic.McaClientScreenBridge;
import dev.otectus.mcaconversations.compat.policy.InteractionPolicy;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import dev.otectus.mcaconversations.network.InteractionRouteQueryC2S;
import dev.otectus.mcaconversations.network.TownsteadSpecialActionsS2C;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The client's view of the server's interaction route for the villager on screen (protocol 9).
 *
 * <p>Until a grant arrives, the client behaves as though Conversations were not there for that
 * villager: MCA's and Townstead's own screens, keys and menus are untouched. A grant is accepted only
 * as the reply to the one outstanding query this client sent for the screen now open, matching its
 * dimension, villager UUID and runtime id, from the server epoch once established, with a revision
 * newer than any seen; it expires after the server's TTL and is refreshed while the screen stays open.
 * An unsolicited reply ({@code request == 0}) can only withdraw. A grant never changes a native screen
 * that is already open: it affects the next eligible action.
 */
@Mod.EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT)
public final class TownsteadSpecialActionsClient {

    /** Re-ask this many ticks before a grant expires, so a reading player is never left without one. */
    private static final int REFRESH_MARGIN = 10;
    /** An outstanding query older than this is abandoned and may be re-sent. */
    private static final int QUERY_TIMEOUT = 20;

    private record Outstanding(ResourceLocation dimension, UUID subject, int runtimeId, long request, long sentAt) {
    }

    /** What the server granted for one villager incarnation. */
    public record Grant(ResourceLocation dimension, UUID subject, int runtimeId, long epoch, long revision,
                        InteractionPolicy.Route route, int flags, long expiresAt) {

        public boolean generic() {
            return route == InteractionPolicy.Route.GENERIC;
        }

        public boolean has(int flag) {
            return generic() && (flags & flag) == flag;
        }
    }

    /** Request ids never repeat within a JVM, so they never repeat within a connection either. */
    private static final AtomicLong NEXT_REQUEST = new AtomicLong();

    @Nullable private static Outstanding outstanding;
    @Nullable private static Grant grant;
    @Nullable private static Long epoch;
    private static long highWater;
    private static long clientTick;

    private TownsteadSpecialActionsClient() {
    }

    // --- queries ----------------------------------------------------------------------------------

    /** Asks for the route of the villager an MCA screen just opened for. No-op without Townstead. */
    public static void query(@Nullable Entity villager) {
        if (villager == null || !townsteadInstalled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.getConnection() == null) {
            return;
        }
        ResourceLocation dimension = mc.level.dimension().location();
        if (grant != null && !grant.subject().equals(villager.getUUID())) {
            grant = null;
        }
        long request = NEXT_REQUEST.incrementAndGet();
        outstanding = new Outstanding(dimension, villager.getUUID(), villager.getId(), request, clientTick);
        try {
            ConversationsNetwork.sendRouteQuery(
                    new InteractionRouteQueryC2S(dimension, villager.getUUID(), villager.getId(), request));
        } catch (Throwable t) {
            outstanding = null;
        }
    }

    /** One route reply from the server. */
    public static void accept(@Nullable TownsteadSpecialActionsS2C packet) {
        if (packet == null || packet.malformed()) {
            return;
        }
        if (packet.request() == 0L) {
            // Unsolicited: may invalidate, never grant.
            if (!packet.generic() && grant != null && grant.subject().equals(packet.subject())) {
                grant = null;
            }
            return;
        }
        Outstanding pending = outstanding;
        if (pending == null || pending.request() != packet.request() || !pending.subject().equals(packet.subject())
                || pending.runtimeId() != packet.runtimeId() || !pending.dimension().equals(packet.dimension())) {
            return;
        }
        if (epoch != null && epoch != packet.epoch()) {
            return;
        }
        if (packet.revision() <= highWater) {
            return;
        }
        epoch = packet.epoch();
        highWater = packet.revision();
        outstanding = null;
        grant = new Grant(packet.dimension(), packet.subject(), packet.runtimeId(), packet.epoch(), packet.revision(),
                packet.route(), packet.flags(), clientTick + packet.ttl());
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
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.dimension().location().equals(current.dimension())) {
            return null;
        }
        Entity entity = mc.level.getEntity(current.runtimeId());
        if (entity == null || !villagerId.equals(entity.getUUID())) {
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

    // --- lifecycle --------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        clientTick++;
        if (!townsteadInstalled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Entity onScreen = villagerOnScreen(mc.screen);
        if (onScreen == null) {
            // No active screen: nothing to keep.
            grant = null;
            outstanding = null;
            return;
        }
        Grant current = grant;
        boolean expiring = current == null || !current.subject().equals(onScreen.getUUID())
                || current.runtimeId() != onScreen.getId() || clientTick >= current.expiresAt() - REFRESH_MARGIN;
        Outstanding pending = outstanding;
        boolean waiting = pending != null && clientTick - pending.sentAt() < QUERY_TIMEOUT;
        if (expiring && !waiting) {
            query(onScreen);
        }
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

    /** Disconnect, respawn or dimension change: every grant and pending query is gone. */
    public static void clear() {
        grant = null;
        outstanding = null;
        epoch = null;
        highWater = 0L;
    }

    private static boolean townsteadInstalled() {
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
}
