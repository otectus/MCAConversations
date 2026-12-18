package dev.otectus.mcaconversations.client.socialexpansion;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.SocialExpansionCompat;
import dev.otectus.mcaconversations.gift.PrivateItemGuard;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Side-safe client reflection bridge for MCA Social Expansion ({@code mcasocial}).
 * Zero static bytecode links to Social Expansion classes.
 */
public final class SocialExpansionClientBridge {

    private static final String SCREEN_PREFIX = "com.joelj.mcasocial.client.";
    private static final String C_REQ_OPEN_PKT = "com.joelj.mcasocial.network.RequestOpenContactPacket";
    private static final String C_MOD_MESSAGES = "com.joelj.mcasocial.network.ModMessages";
    private static final String C_SOCIAL_DEVICES = "com.joelj.mcasocial.social.SocialDevices";

    private static volatile boolean pktProbed = false;
    @Nullable private static volatile Constructor<?> reqOpenCtor;
    @Nullable private static volatile Method sendToServer;
    @Nullable private static volatile Method deviceTypeMethod;

    private SocialExpansionClientBridge() {
    }

    public static boolean isLoaded() {
        return ModList.get().isLoaded(SocialExpansionCompat.MOD_ID);
    }

    public static boolean isSocialExpansionScreen(@Nullable Object screen) {
        return screen != null && screen.getClass().getName().startsWith(SCREEN_PREFIX);
    }

    public static boolean shouldYieldCameraToScreen() {
        if (!isLoaded() || !McaConversationsConfig.socialExpansionEnabled()
                || !McaConversationsConfig.socialExpansionYieldCameraToScreens()) {
            return false;
        }
        return isSocialExpansionScreen(Minecraft.getInstance().screen);
    }

    /** Returns matching device interface id held by local player ({@code -1} if none held). */
    public static int heldDeviceInterfaceId() {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || !isLoaded()) {
            return -1;
        }
        ensurePacketHandles();
        int main = stackDeviceType(player.getMainHandItem());
        if (main >= 0) {
            return main;
        }
        return stackDeviceType(player.getOffhandItem());
    }

    private static int stackDeviceType(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !PrivateItemGuard.isSocialDeviceItem(stack)) {
            return -1;
        }
        Method m = deviceTypeMethod;
        if (m == null) {
            return -1;
        }
        try {
            Object res = m.invoke(null, stack);
            return res instanceof Number n ? n.intValue() : -1;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    /**
     * Routes a contextual UI click to Social Expansion's native contact packet only when the local
     * player actually holds a required social device; server-side handler validates contact/deceased/item.
     */
    public static boolean requestOpenNativeContact(@Nullable UUID villagerUuid) {
        int devType = heldDeviceInterfaceId();
        if (villagerUuid == null || devType < 0 || !isLoaded()) {
            return false;
        }
        ensurePacketHandles();
        Constructor<?> ctor = reqOpenCtor;
        Method send = sendToServer;
        if (ctor == null || send == null) {
            return false;
        }
        try {
            Object pkt = ctor.newInstance(villagerUuid, devType);
            send.invoke(null, pkt);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void ensurePacketHandles() {
        if (pktProbed) {
            return;
        }
        pktProbed = true;
        try {
            ClassLoader cl = SocialExpansionClientBridge.class.getClassLoader();
            reqOpenCtor = Class.forName(C_REQ_OPEN_PKT, false, cl).getConstructor(UUID.class, int.class);
            sendToServer = Class.forName(C_MOD_MESSAGES, false, cl).getMethod("sendToServer", CustomPacketPayload.class);
            deviceTypeMethod = Class.forName(C_SOCIAL_DEVICES, false, cl).getMethod("type", ItemStack.class);
        } catch (Throwable t) {
            reqOpenCtor = null;
            sendToServer = null;
            deviceTypeMethod = null;
        }
    }
}
