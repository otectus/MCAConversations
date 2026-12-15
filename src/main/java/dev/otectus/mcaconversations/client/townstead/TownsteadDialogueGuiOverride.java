package dev.otectus.mcaconversations.client.townstead;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.client.dialogue.cinematic.McaClientScreenBridge;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.util.UUID;

/**
 * Overrides Townstead's RPG interaction GUI ({@code RpgDialogueScreen}) by default so MCA:
 * Conversations stays in control without modifying Townstead's own configuration file.
 *
 * <p>On Townstead 0.8.0+, {@code TownsteadConfigDialogueOverrideMixin} forces
 * {@code TownsteadConfig.isRpgDialogueEnabled()} to return {@code false} while enabled, keeping
 * both MCA's Talk button and Townstead's Talk keybind on MCA's {@code InteractScreen} (and
 * preserving Townstead Costume NPCs, which bypass {@code isRpgDialogueEnabled}). On older Townstead
 * builds such as 0.7.6 where {@code isRpgDialogueEnabled()} does not exist, this listener also
 * intercepts {@link ScreenEvent.Opening} to cancel or swap {@code RpgDialogueScreen} cleanly back to
 * {@code InteractScreen}.
 */
@Mod.EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT)
public final class TownsteadDialogueGuiOverride {

    static final String RPG_DIALOGUE_SCREEN =
            "com.aetherianartificer.townstead.client.gui.dialogue.RpgDialogueScreen";

    private TownsteadDialogueGuiOverride() {
    }

    public static boolean isOverrideActive() {
        return McaConversationsConfig.overrideTownsteadDialogueGui();
    }

    public static boolean shouldSuppressScreen(@Nullable Object screen) {
        if (!isOverrideActive() || screen == null || !RPG_DIALOGUE_SCREEN.equals(screen.getClass().getName())) {
            return false;
        }
        boolean isCostume = readBooleanField(screen, "costume", false);
        return shouldSuppress(true, true, isCostume);
    }

    static boolean shouldSuppress(boolean overrideEnabled, boolean isRpgDialogueScreen, boolean isCostume) {
        return overrideEnabled && isRpgDialogueScreen && !isCostume;
    }

    @SubscribeEvent
    public static void onScreenOpening(ScreenEvent.Opening event) {
        Screen opening = event.getNewScreen();
        if (!shouldSuppressScreen(opening)) {
            return;
        }
        Object villager = readField(opening, "villager");
        Object villagerIdObj = readField(opening, "villagerUUID");
        Screen current = event.getCurrentScreen();
        if (McaClientScreenBridge.isMcaInteractScreen(current)) {
            event.setCanceled(true);
            setBooleanField(current, "townstead$transitioning", false);
            if (villagerIdObj instanceof UUID villagerId) {
                McaClientScreenBridge.sendMcaDialogueInit(current, villagerId);
            }
            return;
        }
        if (villager != null) {
            Screen interact = McaClientScreenBridge.createInteractScreen(villager);
            if (interact != null) {
                event.setNewScreen(interact);
            }
        }
    }

    @Nullable
    private static Object readField(Object target, String name) {
        try {
            Field f = findField(target.getClass(), name);
            return f == null ? null : f.get(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean readBooleanField(Object target, String name, boolean fallback) {
        try {
            Field f = findField(target.getClass(), name);
            return f == null ? fallback : f.getBoolean(target);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static void setBooleanField(Object target, String name, boolean value) {
        try {
            Field f = findField(target.getClass(), name);
            if (f != null) {
                f.setBoolean(target, value);
            }
        } catch (Throwable ignored) {
        }
    }

    @Nullable
    private static Field findField(Class<?> cls, String name) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
            }
        }
        return null;
    }
}
