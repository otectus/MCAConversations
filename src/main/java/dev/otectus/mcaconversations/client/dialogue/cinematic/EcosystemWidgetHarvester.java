package dev.otectus.mcaconversations.client.dialogue.cinematic;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Discovers, classifies, and preserves third-party and sibling-mod widgets added onto MCA's
 * {@code InteractScreen} (e.g. MCA: Quests, MCA: Reputation, MCA: Crime, MCA: Kingdoms,
 * MCA: Activities, MCA: Mob Compatibility relabeled Trade buttons) so they remain seamlessly
 * accessible inside the CINEMATIC GUI even after MCA switches into dialogue mode.
 */
public final class EcosystemWidgetHarvester {

    public static final String CAT_QUESTS = "quests";
    public static final String CAT_RELATIONSHIPS = "relationships";
    public static final String CAT_CRIME = "crime";
    public static final String CAT_KINGDOMS = "kingdoms";
    public static final String CAT_ACTIVITIES = "activities";
    public static final String CAT_ACTIONS = "actions";

    public record HarvestedWidget(
            String key,
            String categoryId,
            Component label,
            CinematicTextures.Icon icon,
            boolean enabled,
            AbstractWidget widget) {
    }

    private final Map<String, HarvestedWidget> snapshot = new LinkedHashMap<>();
    private Component relabeledTradeLabel;
    private Runnable relabeledTradeAction;

    public void reset() {
        snapshot.clear();
        relabeledTradeLabel = null;
        relabeledTradeAction = null;
    }

    /**
     * Scans {@code screen.children()} for sibling/third-party widgets and relabeled MCA buttons.
     *
     * <p>Non-MCA widgets added while on the {@code main} layout are retained in {@link #snapshot}
     * so entering dialogue mode (which calls {@code clearWidgets()}) does not lose Quests, Standing,
     * Crime, or Activity buttons.
     */
    public void harvest(Screen screen) {
        if (screen == null) {
            return;
        }
        for (GuiEventListener listener : screen.children()) {
            if (!(listener instanceof AbstractWidget widget)) {
                continue;
            }
            String mcaId = McaClientScreenBridge.mcaWidgetIdentifier(widget);
            if (mcaId != null) {
                if ("gui.button.trade".equals(mcaId) && widget.getMessage() != null
                        && !widget.getMessage().getString().isBlank()) {
                    relabeledTradeLabel = widget.getMessage();
                    if (widget instanceof Button btn) {
                        relabeledTradeAction = btn::onPress;
                    }
                }
                continue;
            }
            if (!widget.visible) {
                continue;
            }
            Component msg = widget.getMessage();
            String key = extractKey(msg);
            if ("gui.button.conversations".equals(key)) {
                // Our own legacy button is superseded by the CINEMATIC GUI's native Conversations tab.
                continue;
            }
            String category = classifyCategory(key);
            CinematicTextures.Icon icon = classifyIcon(key, category);
            snapshot.put(key, new HarvestedWidget(key, category, msg, icon, widget.active, widget));
        }
    }

    public List<HarvestedWidget> widgetsForCategory(String categoryId) {
        List<HarvestedWidget> out = new ArrayList<>();
        for (HarvestedWidget hw : snapshot.values()) {
            if (categoryId.equals(hw.categoryId())) {
                out.add(hw);
            }
        }
        return out;
    }

    public boolean hasWidgetsInCategory(String categoryId) {
        for (HarvestedWidget hw : snapshot.values()) {
            if (categoryId.equals(hw.categoryId())) {
                return true;
            }
        }
        return false;
    }

    public Component relabeledTradeLabel() {
        return relabeledTradeLabel;
    }

    public boolean invokeRelabeledTrade() {
        if (relabeledTradeAction != null) {
            relabeledTradeAction.run();
            return true;
        }
        return false;
    }

    public static boolean invokeWidget(AbstractWidget widget) {
        if (widget == null || !widget.active) {
            return false;
        }
        if (widget instanceof Button button) {
            button.onPress();
            return true;
        }
        widget.onClick(widget.getX() + widget.getWidth() / 2.0D,
                widget.getY() + widget.getHeight() / 2.0D);
        return true;
    }

    public static String extractKey(Component message) {
        if (message == null) {
            return "";
        }
        if (message.getContents() instanceof TranslatableContents tc) {
            return tc.getKey();
        }
        return message.getString();
    }

    public static String classifyCategory(String keyOrText) {
        String s = keyOrText == null ? "" : keyOrText.toLowerCase(Locale.ROOT);
        if (s.contains("quest")) {
            return CAT_QUESTS;
        }
        if (s.contains("standing") || s.contains("reputation")) {
            return CAT_RELATIONSHIPS;
        }
        if (s.contains("crime") || s.contains("bounty") || s.contains("witness") || s.contains("law")) {
            return CAT_CRIME;
        }
        if (s.contains("kingdom") || s.contains("realm") || s.contains("court") || s.contains("fealty")) {
            return CAT_KINGDOMS;
        }
        if (s.contains("activit")) {
            return CAT_ACTIVITIES;
        }
        return CAT_ACTIONS;
    }

    public static CinematicTextures.Icon classifyIcon(String keyOrText, String category) {
        return switch (category) {
            case CAT_QUESTS -> CinematicTextures.Icon.QUESTS;
            case CAT_RELATIONSHIPS -> CinematicTextures.Icon.STANDING;
            case CAT_CRIME -> CinematicTextures.Icon.CRIME;
            case CAT_KINGDOMS -> CinematicTextures.Icon.STANDING;
            case CAT_ACTIVITIES -> CinematicTextures.Icon.ACTIVITIES;
            default -> CinematicTextures.resolveForButtonId(keyOrText);
        };
    }
}
