package dev.otectus.mcaconversations.client.dialogue;

import com.mojang.blaze3d.platform.InputConstants;
import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicDialogueKeybinds;
import dev.otectus.mcaconversations.client.townstead.TownsteadClientV1;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Style-independent, rebindable {@code Conversation Settings} control ({@code F9} by default).
 *
 * <p>Opens {@link ConversationsClientSettingsScreen} outside dialogue and toggles the active
 * conversation settings UI from inside any MCA or Townstead dialogue frontend while respecting
 * edit boxes, chat, text entry, unbound mappings, and key repeat.
 */
@Mod.EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT)
public final class ConversationSettingsKeybind {

    public static final KeyMapping OPEN_SETTINGS = new KeyMapping(
            "key.mcaconversations.open_settings",
            KeyConflictContext.UNIVERSAL,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_F9,
            "key.categories.mcaconversations");

    private static volatile Class<?> cachedLogScreenClass;
    private static volatile Field cachedLogField;
    private static volatile Method cachedLogOpenMethod;

    private ConversationSettingsKeybind() {
    }

    public static void registerMappings(RegisterKeyMappingsEvent event) {
        event.register(OPEN_SETTINGS);
    }

    /** Compact localized label for the current binding, or localized "Not Bound" when unbound. */
    public static String keyLabel() {
        try {
            if (OPEN_SETTINGS.isUnbound()) {
                return Component.translatable("key.keyboard.unknown").getString();
            }
            return CinematicDialogueKeybinds.keyCapLabel(OPEN_SETTINGS, "F9");
        } catch (Throwable ignored) {
            return "F9";
        }
    }

    /**
     * Evaluates whether {@link #OPEN_SETTINGS} may fire from {@code screen}: blocks unbound
     * mappings, {@link ChatScreen}, focused {@link EditBox} fields, open Townstead dialogue logs,
     * active inline text entry on an {@link InteractScreenChoiceHost}, and unrelated third-party screens.
     */
    public static boolean canTriggerFromScreen(boolean unbound, Screen screen, boolean townsteadLogOpen) {
        if (unbound || screen == null || screen instanceof ChatScreen) {
            return false;
        }
        if (screen.getFocused() instanceof EditBox || townsteadLogOpen) {
            return false;
        }
        if (screen instanceof InteractScreenChoiceHost host) {
            return !host.mcaconversations$isTextEntryActive();
        }
        return TownsteadClientV1.isRpgDialogueScreen(screen)
                || screen instanceof NativeNpcDialogueScreen;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.screen != null || OPEN_SETTINGS.isUnbound()) {
            return;
        }
        while (OPEN_SETTINGS.consumeClick()) {
            mc.setScreen(new ConversationsClientSettingsScreen(null));
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onScreenKeyPressed(ScreenEvent.KeyPressed.Pre event) {
        if (OPEN_SETTINGS.isUnbound() || !OPEN_SETTINGS.matches(event.getKeyCode(), event.getScanCode())) {
            return;
        }
        Screen screen = event.getScreen();
        if (screen == null) {
            return;
        }
        if (screen instanceof ConversationsClientSettingsScreen) {
            screen.onClose();
            event.setCanceled(true);
            return;
        }
        boolean isHost = screen instanceof InteractScreenChoiceHost;
        boolean isRpg = !isHost && TownsteadClientV1.isRpgDialogueScreen(screen);
        boolean logOpen = isRpg && isTownsteadDialogueLogOpen(screen);
        if (!canTriggerFromScreen(OPEN_SETTINGS.isUnbound(), screen, logOpen)) {
            return;
        }

        if (isHost) {
            if (((InteractScreenChoiceHost) screen).mcaconversations$toggleSettingsUi()) {
                event.setCanceled(true);
            }
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            ConversationsClientSettingsScreen.openClosingActiveDialogue(mc, screen);
            event.setCanceled(true);
        }
    }

    private static boolean isTownsteadDialogueLogOpen(Screen screen) {
        try {
            Class<?> cls = screen.getClass();
            Field f = cachedLogField;
            Method m = cachedLogOpenMethod;
            if (cachedLogScreenClass != cls) {
                f = cls.getDeclaredField("log");
                f.setAccessible(true);
                m = f.getType().getMethod("isOpen");
                m.setAccessible(true);
                cachedLogField = f;
                cachedLogOpenMethod = m;
                cachedLogScreenClass = cls;
            }
            if (f == null || m == null) {
                return false;
            }
            Object log = f.get(screen);
            return log != null && Boolean.TRUE.equals(m.invoke(log));
        } catch (Throwable ignored) {
            return false;
        }
    }
}
