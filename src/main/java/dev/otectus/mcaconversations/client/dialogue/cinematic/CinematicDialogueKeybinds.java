package dev.otectus.mcaconversations.client.dialogue.cinematic;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

/**
 * Rebindable key mappings for the CINEMATIC dialogue interface and live keycap label formatting.
 */
public final class CinematicDialogueKeybinds {

    private static final String CATEGORY = "key.categories.mcaconversations";

    public static final KeyMapping SELECT = new KeyMapping(
            "key.mcaconversations.cinematic_select",
            KeyConflictContext.GUI,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_E,
            CATEGORY);

    public static final KeyMapping BACK_OR_CATEGORY = new KeyMapping(
            "key.mcaconversations.cinematic_back",
            KeyConflictContext.GUI,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_Q,
            CATEGORY);

    public static final KeyMapping NAV_UP = new KeyMapping(
            "key.mcaconversations.cinematic_nav_up",
            KeyConflictContext.GUI,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_UP,
            CATEGORY);

    public static final KeyMapping NAV_DOWN = new KeyMapping(
            "key.mcaconversations.cinematic_nav_down",
            KeyConflictContext.GUI,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_DOWN,
            CATEGORY);

    public static final KeyMapping CAT_PREV = new KeyMapping(
            "key.mcaconversations.cinematic_cat_prev",
            KeyConflictContext.GUI,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_LEFT,
            CATEGORY);

    public static final KeyMapping CAT_NEXT = new KeyMapping(
            "key.mcaconversations.cinematic_cat_next",
            KeyConflictContext.GUI,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_RIGHT,
            CATEGORY);

    private CinematicDialogueKeybinds() {
    }

    public static void registerMappings(RegisterKeyMappingsEvent event) {
        event.register(SELECT);
        event.register(BACK_OR_CATEGORY);
        event.register(NAV_UP);
        event.register(NAV_DOWN);
        event.register(CAT_PREV);
        event.register(CAT_NEXT);
    }

    public static boolean matchesSelect(int keyCode, int scanCode) {
        return matches(SELECT, keyCode, scanCode, GLFW.GLFW_KEY_E);
    }

    public static boolean matchesBack(int keyCode, int scanCode) {
        return matches(BACK_OR_CATEGORY, keyCode, scanCode, GLFW.GLFW_KEY_Q);
    }

    public static boolean matchesNavUp(int keyCode, int scanCode) {
        return matches(NAV_UP, keyCode, scanCode, GLFW.GLFW_KEY_UP);
    }

    public static boolean matchesNavDown(int keyCode, int scanCode) {
        return matches(NAV_DOWN, keyCode, scanCode, GLFW.GLFW_KEY_DOWN);
    }

    public static boolean matchesCatPrev(int keyCode, int scanCode) {
        return matches(CAT_PREV, keyCode, scanCode, GLFW.GLFW_KEY_LEFT);
    }

    public static boolean matchesCatNext(int keyCode, int scanCode) {
        return matches(CAT_NEXT, keyCode, scanCode, GLFW.GLFW_KEY_RIGHT);
    }

    public static String selectLabel() {
        return keyCapLabel(SELECT, "E");
    }

    public static String backLabel() {
        return keyCapLabel(BACK_OR_CATEGORY, "Q");
    }

    public static String navUpLabel() {
        return keyCapLabel(NAV_UP, "↑");
    }

    public static String navDownLabel() {
        return keyCapLabel(NAV_DOWN, "↓");
    }

    private static boolean matches(KeyMapping mapping, int keyCode, int scanCode, int fallbackKeyCode) {
        try {
            if (mapping != null) {
                if (mapping.isUnbound()) {
                    return false;
                }
                return mapping.matches(keyCode, scanCode);
            }
        } catch (Throwable ignored) {
        }
        return keyCode == fallbackKeyCode;
    }

    /** Formats a Minecraft KeyMapping into a crisp compact keycap label for the bottom control bar. */
    public static String keyCapLabel(KeyMapping mapping, String fallback) {
        try {
            if (mapping == null || mapping.isUnbound()) {
                return fallback;
            }
            InputConstants.Key key = mapping.getKey();
            if (key.getType() == InputConstants.Type.KEYSYM) {
                switch (key.getValue()) {
                    case GLFW.GLFW_KEY_UP -> { return "↑"; }
                    case GLFW.GLFW_KEY_DOWN -> { return "↓"; }
                    case GLFW.GLFW_KEY_LEFT -> { return "←"; }
                    case GLFW.GLFW_KEY_RIGHT -> { return "→"; }
                    case GLFW.GLFW_KEY_ESCAPE -> { return "Esc"; }
                    case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> { return "Enter"; }
                    case GLFW.GLFW_KEY_SPACE -> { return "Space"; }
                    case GLFW.GLFW_KEY_TAB -> { return "Tab"; }
                    case GLFW.GLFW_KEY_BACKSPACE -> { return "Bksp"; }
                    case GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_KEY_RIGHT_SHIFT -> { return "Shift"; }
                    case GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_KEY_RIGHT_CONTROL -> { return "Ctrl"; }
                    case GLFW.GLFW_KEY_LEFT_ALT, GLFW.GLFW_KEY_RIGHT_ALT -> { return "Alt"; }
                    default -> {
                    }
                }
            }
            String raw = mapping.getTranslatedKeyMessage().getString();
            if (raw == null || raw.isBlank()) {
                return fallback;
            }
            String trimmed = raw.trim();
            if (trimmed.length() == 1) {
                return trimmed.toUpperCase(java.util.Locale.ROOT);
            }
            if (trimmed.length() <= 6) {
                return trimmed;
            }
            return trimmed.substring(0, 5);
        } catch (Throwable ignored) {
            return fallback;
        }
    }
}
