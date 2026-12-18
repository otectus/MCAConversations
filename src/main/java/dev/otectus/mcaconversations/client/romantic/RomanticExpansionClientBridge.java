package dev.otectus.mcaconversations.client.romantic;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.RomanticExpansionCompat;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Side-safe client-only reflection bridge for MCA: Romantic Expansion
 * ({@code mcaromanticexpansion}). Zero static bytecode links to Romantic Expansion classes.
 */
public final class RomanticExpansionClientBridge {

    private static final String SCREEN_PREFIX = "com.xiaoshi2022.mcaromanticexpansion.client.gui.";
    private static final String C_CARRY_CLIENT = "com.xiaoshi2022.mcaromanticexpansion.client.CarryClientState";

    private static volatile boolean carryProbed = false;
    @Nullable private static volatile Method carryIsCarryingOrCarried;

    private RomanticExpansionClientBridge() {
    }

    public static boolean isLoaded() {
        return ModList.get().isLoaded(RomanticExpansionCompat.MOD_ID);
    }

    public static boolean isRomanticExpansionScreen(@Nullable Object screen) {
        return screen != null && screen.getClass().getName().startsWith(SCREEN_PREFIX);
    }

    public static boolean isCarryStateActive(@Nullable UUID playerUuid) {
        if (playerUuid == null || !isLoaded()) {
            return false;
        }
        if (!carryProbed) {
            carryProbed = true;
            try {
                Class<?> c = Class.forName(C_CARRY_CLIENT, false, RomanticExpansionClientBridge.class.getClassLoader());
                for (String name : new String[]{"isCarried", "isCarrier", "isCarryActive", "isInCarry"}) {
                    try {
                        carryIsCarryingOrCarried = c.getMethod(name, UUID.class);
                        break;
                    } catch (NoSuchMethodException ignored) {
                        try {
                            carryIsCarryingOrCarried = c.getMethod(name);
                            break;
                        } catch (NoSuchMethodException ignored2) {
                        }
                    }
                }
            } catch (Throwable ignored) {
                carryIsCarryingOrCarried = null;
            }
        }
        Method m = carryIsCarryingOrCarried;
        if (m == null) {
            return false;
        }
        try {
            Object res = m.getParameterCount() == 1 ? m.invoke(null, playerUuid) : m.invoke(null);
            return Boolean.TRUE.equals(res);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** True when Conversations must yield camera/HUD/focus to Romantic Expansion screens or poses. */
    public static boolean shouldYieldCameraOrFocus() {
        if (!isLoaded() || !McaConversationsConfig.romanticExpansionEnabled()
                || !McaConversationsConfig.romanticExpansionYieldHudAndCamera()) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (isRomanticExpansionScreen(mc.screen)) {
            return true;
        }
        return mc.player != null && isCarryStateActive(mc.player.getUUID());
    }
}
