package dev.otectus.mcaconversations.client.dialogue;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.McaConversationsConfig.DialogueMenuStyle;
import dev.otectus.mcaconversations.McaConversationsConfig.MotionMode;
import dev.otectus.mcaconversations.client.kingdoms.CompactKingdomsLayout;
import dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Restrained, Stoneborn-compatible in-place Conversation Settings pill and modal popover for MCA's
 * native {@code InteractScreen} while {@code MCA_ORIGINAL} is active (or while no custom dialogue
 * card is currently rendered).
 *
 * <p>Preserves native MCA rendering and input when closed; when open, holds exclusive modal input
 * ownership so style recovery cannot click underlying MCA buttons or replay answers.
 */
public final class NativeSettingsOverlay {

    private static final float TRIGGER_Z = 48.0F;
    private static final float MODAL_Z = 210.0F;

    private static final int SCRIM_COLOR = 0xA80C0A09;
    private static final int PANEL_BG = 0xF71C1814;
    private static final int PANEL_HEADER_BG = 0xFF26201A;
    private static final int PANEL_OUTER_BORDER = 0xFF9A845A;
    private static final int PANEL_INNER_BORDER = 0xFF3A3127;
    private static final int ROW_IDLE_BG = 0xD9241E18;
    private static final int ROW_FOCUS_BG = 0xF0352C22;
    private static final int ROW_BORDER_IDLE = 0xFF4D4133;
    private static final int ROW_BORDER_FOCUS = 0xFFC5A86E;
    private static final int TEXT_PRIMARY = 0xFFE8E2D4;
    private static final int TEXT_MUTED = 0xFFB8B09F;
    private static final int TEXT_STATUS = 0xFFDCC286;

    private final PresentationSettings settings = new PresentationSettings(ConfigPresentationStore.INSTANCE);
    private final ConfirmationArming arming = new ConfirmationArming();

    private boolean open;
    private int focusedRow;
    private int rowScroll;
    @Nullable private Component statusNote;
    @Nullable private CompactKingdomsLayout.Rect triggerRect;
    @Nullable private CompactKingdomsLayout.Rect closeRect;
    private final List<PlacedAction> placedActions = new ArrayList<>();
    private int maxScroll;

    private record ActionItem(Component label, @Nullable Component value, Runnable onActivate,
                              java.util.function.IntConsumer onCycle) {
    }

    private record PlacedAction(CompactKingdomsLayout.Rect rect, int index, ActionItem item) {
    }

    public boolean isOpen() {
        return open;
    }

    public void open() {
        if (!open) {
            open = true;
            focusedRow = 0;
            rowScroll = 0;
            statusNote = null;
            captureOpeningHeldInputs();
        }
    }

    public void close() {
        open = false;
        statusNote = null;
        placedActions.clear();
        closeRect = null;
    }

    public boolean toggle() {
        if (open) {
            close();
        } else {
            open();
        }
        DialogueUiSounds.focus();
        return true;
    }

    public void reset() {
        close();
        triggerRect = null;
        arming.reset();
    }

    public void captureOpeningHeldInputs() {
        try {
            long window = Minecraft.getInstance().getWindow().getWindow();
            arming.captureOpeningHeld(control -> isControlDown(window, control),
                    ConfirmationArming.POINTER,
                    ConfirmationArming.POINTER_RIGHT,
                    GLFW.GLFW_KEY_ENTER,
                    GLFW.GLFW_KEY_KP_ENTER,
                    GLFW.GLFW_KEY_SPACE,
                    GLFW.GLFW_KEY_P);
        } catch (Throwable ignored) {
        }
    }

    public void syncConfirmationInput() {
        try {
            long window = Minecraft.getInstance().getWindow().getWindow();
            arming.sync(control -> isControlDown(window, control));
        } catch (Throwable ignored) {
        }
    }

    public void confirmRelease(int control) {
        arming.release(control);
    }

    private static boolean isControlDown(long window, int control) {
        if (control == ConfirmationArming.POINTER) {
            return GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) != GLFW.GLFW_RELEASE;
        }
        if (control == ConfirmationArming.POINTER_RIGHT) {
            return GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_RIGHT) != GLFW.GLFW_RELEASE;
        }
        return control >= 0 && GLFW.glfwGetKey(window, control) != GLFW.GLFW_RELEASE;
    }

    /**
     * Pure collision-avoiding trigger geometry in the bottom-right safe corner (stepping up or left
     * around existing visible widgets and companion triggers).
     */
    public static CompactKingdomsLayout.Rect computeTriggerRect(
            int screenW, int screenH, int labelWidth, List<CompactKingdomsLayout.Rect> occupied) {
        int safeW = Math.max(36, screenW - 8);
        int w = Math.min(safeW, Math.max(54, labelWidth + 14));
        int h = Math.min(18, Math.max(12, screenH - 8));
        int x = Math.max(4, screenW - w - 8);
        int y = Math.max(4, screenH - h - 8);

        CompactKingdomsLayout.Rect candidate = new CompactKingdomsLayout.Rect(x, y, w, h);
        if (occupied == null || occupied.isEmpty()) {
            return candidate;
        }
        for (int guard = 0; guard < 14; guard++) {
            CompactKingdomsLayout.Rect hit = firstCollision(candidate, occupied);
            if (hit == null) {
                return candidate;
            }
            int upY = hit.y() - h - 4;
            if (upY >= 6) {
                candidate = new CompactKingdomsLayout.Rect(candidate.x(), upY, w, h);
                continue;
            }
            int leftX = hit.x() - w - 4;
            if (leftX >= 4) {
                candidate = new CompactKingdomsLayout.Rect(leftX, y, w, h);
                continue;
            }
            candidate = new CompactKingdomsLayout.Rect(x, 8, w, h);
            if (firstCollision(candidate, occupied) == null) {
                return candidate;
            }
            break;
        }
        return candidate;
    }

    @Nullable
    private static CompactKingdomsLayout.Rect firstCollision(
            CompactKingdomsLayout.Rect candidate, List<CompactKingdomsLayout.Rect> occupied) {
        for (CompactKingdomsLayout.Rect r : occupied) {
            if (r != null && candidate.intersects(r)) {
                return r;
            }
        }
        return null;
    }

    public static List<CompactKingdomsLayout.Rect> collectOccupiedWidgets(
            @Nullable Screen hostScreen, @Nullable CompactKingdomsLayout.Rect extraOccupied) {
        List<CompactKingdomsLayout.Rect> out = new ArrayList<>();
        if (extraOccupied != null) {
            out.add(extraOccupied);
        }
        if (hostScreen != null) {
            for (GuiEventListener child : hostScreen.children()) {
                if (child instanceof AbstractWidget widget && widget.visible && widget.getWidth() > 0 && widget.getHeight() > 0) {
                    out.add(new CompactKingdomsLayout.Rect(
                            widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight()));
                }
            }
        }
        return out;
    }

    public void renderClosedTrigger(
            GuiGraphics g,
            Screen hostScreen,
            int screenW,
            int screenH,
            int mouseX,
            int mouseY,
            @Nullable CompactKingdomsLayout.Rect kingdomsTriggerRect) {
        if (open || !McaConversationsConfig.showNativeSettingsButton()) {
            triggerRect = null;
            return;
        }
        Font font = Minecraft.getInstance().font;
        Component label = Component.translatable("gui.mcaconversations.settings.native_trigger");
        List<CompactKingdomsLayout.Rect> occupied = collectOccupiedWidgets(hostScreen, kingdomsTriggerRect);
        CompactKingdomsLayout.Rect rect = computeTriggerRect(screenW, screenH, font.width(label), occupied);
        triggerRect = rect;

        boolean hover = rect.contains(mouseX, mouseY);
        g.flush();
        g.pose().pushPose();
        try {
            g.pose().translate(0.0F, 0.0F, TRIGGER_Z);
            g.fill(rect.x(), rect.y(), rect.right(), rect.bottom(), hover ? ROW_FOCUS_BG : ROW_IDLE_BG);
            g.renderOutline(rect.x(), rect.y(), rect.width(), rect.height(), hover ? ROW_BORDER_FOCUS : ROW_BORDER_IDLE);
            String text = fitText(font, label.getString(), Math.max(12, rect.width() - 10));
            int tx = rect.x() + Math.max(4, (rect.width() - font.width(text)) / 2);
            int ty = rect.y() + Math.max(2, (rect.height() - font.lineHeight) / 2);
            g.drawString(font, text, tx, ty, hover ? TEXT_PRIMARY : TEXT_MUTED, false);
            if (hover) {
                g.renderTooltip(font, Component.translatable(
                        "gui.mcaconversations.settings.native_trigger.tooltip",
                        ConversationSettingsKeybind.keyLabel()), mouseX, mouseY);
            }
            g.flush();
        } finally {
            g.pose().popPose();
        }
    }

    public boolean clickClosedTrigger(double mouseX, double mouseY, int button) {
        if (open || button != GLFW.GLFW_MOUSE_BUTTON_LEFT || triggerRect == null) {
            return false;
        }
        if (triggerRect.contains(mouseX, mouseY)) {
            open();
            DialogueUiSounds.focus();
            return true;
        }
        return false;
    }

    public void renderExclusiveModal(
            GuiGraphics g, Screen hostScreen, int screenW, int screenH, int mouseX, int mouseY) {
        if (!open) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        List<ActionItem> items = buildActions(hostScreen);
        if (focusedRow >= items.size()) {
            focusedRow = Math.max(0, items.size() - 1);
        }

        int panelW = Math.min(312, Math.max(188, screenW - 24));
        int headerH = 20;
        Component statusComp = buildStatusSummary();
        List<FormattedCharSequence> statusLines = font.split(statusComp, panelW - 16);
        int statusH = statusLines.size() * (font.lineHeight + 2) + 6;
        int rowH = 20;
        int rowGap = 3;
        int docH = items.size() * rowH + Math.max(0, items.size() - 1) * rowGap;
        int maxViewportH = Math.max(44, screenH - 36 - headerH - statusH - 12);
        int viewportH = Math.min(docH, maxViewportH);
        int panelH = headerH + statusH + viewportH + 12;
        int left = (screenW - panelW) / 2;
        int top = Math.max(8, (screenH - panelH) / 2);

        maxScroll = Math.max(0, docH - viewportH);
        rowScroll = Math.max(0, Math.min(rowScroll, maxScroll));

        placedActions.clear();
        g.flush();
        g.pose().pushPose();
        try {
            g.pose().translate(0.0F, 0.0F, MODAL_Z);
            g.fill(0, 0, screenW, screenH, SCRIM_COLOR);
            g.fill(left, top, left + panelW, top + panelH, PANEL_BG);
            g.renderOutline(left, top, panelW, panelH, PANEL_OUTER_BORDER);
            g.renderOutline(left + 1, top + 1, panelW - 2, panelH - 2, PANEL_INNER_BORDER);

            g.fill(left + 2, top + 2, left + panelW - 2, top + headerH, PANEL_HEADER_BG);
            Component title = Component.translatable("gui.mcaconversations.settings.title");
            g.drawString(font, fitText(font, title.getString(), panelW - 36),
                    left + 8, top + (headerH - font.lineHeight) / 2 + 1, TEXT_PRIMARY, false);

            closeRect = new CompactKingdomsLayout.Rect(left + panelW - 20, top + 3, 16, 15);
            boolean closeHover = closeRect.contains(mouseX, mouseY);
            g.fill(closeRect.x(), closeRect.y(), closeRect.right(), closeRect.bottom(),
                    closeHover ? ROW_FOCUS_BG : ROW_IDLE_BG);
            g.renderOutline(closeRect.x(), closeRect.y(), closeRect.width(), closeRect.height(),
                    closeHover ? ROW_BORDER_FOCUS : ROW_BORDER_IDLE);
            g.drawCenteredString(font, "x", closeRect.x() + closeRect.width() / 2,
                    closeRect.y() + (closeRect.height() - font.lineHeight) / 2, TEXT_PRIMARY);

            int sy = top + headerH + 4;
            for (FormattedCharSequence line : statusLines) {
                g.drawString(font, line, left + 8, sy, TEXT_STATUS, false);
                sy += font.lineHeight + 2;
            }

            int vpX = left + 8;
            int vpY = top + headerH + statusH + 2;
            int vpW = panelW - 16 - (maxScroll > 0 ? 7 : 0);
            g.enableScissor(vpX, vpY, vpX + vpW, vpY + viewportH);
            try {
                int y = vpY - rowScroll;
                for (int i = 0; i < items.size(); i++) {
                    ActionItem item = items.get(i);
                    CompactKingdomsLayout.Rect rowRect = new CompactKingdomsLayout.Rect(vpX, y, vpW, rowH);
                    int visTop = Math.max(vpY, y);
                    int visBot = Math.min(vpY + viewportH, y + rowH);
                    if (visBot > visTop) {
                        CompactKingdomsLayout.Rect hit = new CompactKingdomsLayout.Rect(
                                vpX, visTop, vpW, visBot - visTop);
                        placedActions.add(new PlacedAction(hit, i, item));
                    }
                    boolean hovered = visBot > visTop && mouseX >= vpX && mouseX < vpX + vpW
                            && mouseY >= visTop && mouseY < visBot;
                    boolean focused = i == focusedRow || hovered;
                    g.fill(rowRect.x(), rowRect.y(), rowRect.right(), rowRect.bottom(),
                            focused ? ROW_FOCUS_BG : ROW_IDLE_BG);
                    g.renderOutline(rowRect.x(), rowRect.y(), rowRect.width(), rowRect.height(),
                            focused ? ROW_BORDER_FOCUS : ROW_BORDER_IDLE);

                    int textY = y + (rowH - font.lineHeight) / 2 + 1;
                    String valStr = item.value() == null ? "" : item.value().getString();
                    int valW = valStr.isEmpty() ? 0 : Math.min(vpW / 2, font.width(valStr));
                    String shownVal = valStr.isEmpty() ? "" : fitText(font, valStr, valW);
                    int actualValW = shownVal.isEmpty() ? 0 : font.width(shownVal);
                    int maxLabelW = Math.max(24, vpW - 14 - (actualValW > 0 ? actualValW + 8 : 0));
                    String shownLabel = fitText(font, item.label().getString(), maxLabelW);
                    g.drawString(font, shownLabel, rowRect.x() + 6, textY, TEXT_PRIMARY, false);
                    if (!shownVal.isEmpty()) {
                        g.drawString(font, shownVal, rowRect.right() - 6 - actualValW, textY, TEXT_STATUS, false);
                    }
                    y += rowH + rowGap;
                }
            } finally {
                g.disableScissor();
            }

            if (maxScroll > 0) {
                int sbX = left + panelW - 12;
                g.fill(sbX, vpY, sbX + 4, vpY + viewportH, 0x800B0908);
                int thumbH = Math.max(12, viewportH * viewportH / Math.max(1, docH));
                int travel = Math.max(1, viewportH - thumbH);
                int thumbY = vpY + Math.round(travel * (rowScroll / (float) maxScroll));
                g.fill(sbX, thumbY, sbX + 4, thumbY + thumbH, ROW_BORDER_FOCUS);
            }
            g.flush();
        } finally {
            g.pose().popPose();
        }
    }

    public boolean mouseClicked(Screen hostScreen, double mouseX, double mouseY, int button) {
        if (!open) {
            return false;
        }
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return true;
        }
        if (closeRect != null && closeRect.contains(mouseX, mouseY)) {
            close();
            DialogueUiSounds.focus();
            return true;
        }
        for (PlacedAction pa : placedActions) {
            if (pa.rect().contains(mouseX, mouseY)) {
                focusedRow = pa.index();
                if (arming.press(ConfirmationArming.POINTER)) {
                    pa.item().onActivate().run();
                }
                return true;
            }
        }
        return true;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!open) {
            return false;
        }
        if (maxScroll > 0 && delta != 0.0D) {
            rowScroll = Math.max(0, Math.min(maxScroll, rowScroll + (delta < 0 ? 18 : -18)));
        }
        return true;
    }

    public boolean keyPressed(Screen hostScreen, int keyCode, int scanCode, int modifiers) {
        if (!open) {
            return false;
        }
        List<ActionItem> items = buildActions(hostScreen);
        switch (keyCode) {
            case GLFW.GLFW_KEY_ESCAPE, GLFW.GLFW_KEY_BACKSPACE, GLFW.GLFW_KEY_P -> {
                if (keyCode != GLFW.GLFW_KEY_P || arming.press(GLFW.GLFW_KEY_P)) {
                    close();
                    DialogueUiSounds.focus();
                }
                return true;
            }
            case GLFW.GLFW_KEY_UP -> {
                if (!items.isEmpty()) {
                    focusedRow = Math.floorMod(focusedRow - 1, items.size());
                    ensureRowVisible(items.size());
                    DialogueUiSounds.focus();
                }
                return true;
            }
            case GLFW.GLFW_KEY_DOWN -> {
                if (!items.isEmpty()) {
                    focusedRow = Math.floorMod(focusedRow + 1, items.size());
                    ensureRowVisible(items.size());
                    DialogueUiSounds.focus();
                }
                return true;
            }
            case GLFW.GLFW_KEY_LEFT -> {
                if (focusedRow >= 0 && focusedRow < items.size()) {
                    items.get(focusedRow).onCycle().accept(-1);
                }
                return true;
            }
            case GLFW.GLFW_KEY_RIGHT -> {
                if (focusedRow >= 0 && focusedRow < items.size()) {
                    items.get(focusedRow).onCycle().accept(1);
                }
                return true;
            }
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_SPACE -> {
                if (arming.press(keyCode) && focusedRow >= 0 && focusedRow < items.size()) {
                    items.get(focusedRow).onActivate().run();
                }
                return true;
            }
            default -> {
                return true;
            }
        }
    }

    private void ensureRowVisible(int count) {
        if (maxScroll <= 0 || count <= 0) {
            return;
        }
        int y = focusedRow * 23;
        if (y < rowScroll) {
            rowScroll = y;
        } else if (y + 20 > rowScroll + 80) {
            rowScroll = Math.min(maxScroll, y - 40);
        }
    }

    private Component buildStatusSummary() {
        if (statusNote != null) {
            return statusNote;
        }
        DialogueMenuResolver.Resolution res = settings.dialogueMenuResolution();
        if (res.isFallback()) {
            return DialogueMenuResolver.fallbackNote(res);
        }
        if (settings.hasLegacyOverride()) {
            return Component.translatable("gui.mcaconversations.settings.style.legacy_active",
                    PresentationSettings.styleName(settings.configuredStyle()),
                    PresentationSettings.styleName(settings.effectiveStyle()));
        }
        return Component.translatable("gui.mcaconversations.settings.style.active",
                PresentationSettings.styleName(settings.effectiveStyle()));
    }

    private List<ActionItem> buildActions(Screen hostScreen) {
        List<ActionItem> list = new ArrayList<>(6);
        DialogueMenuStyle effective = settings.effectiveStyle();

        list.add(new ActionItem(
                Component.translatable("gui.mcaconversations.settings.style"),
                settings.styleValue(),
                () -> cycleStyle(1),
                this::cycleStyle));

        if (effective != McaConversationsConfig.DEFAULT_DIALOGUE_MENU_STYLE || settings.hasLegacyOverride()) {
            list.add(new ActionItem(
                    Component.translatable("gui.mcaconversations.settings.restore_style"),
                    PresentationSettings.styleName(McaConversationsConfig.DEFAULT_DIALOGUE_MENU_STYLE),
                    () -> {
                        PresentationSettings.UpdateResult res = settings.restoreDefaultStyle();
                        DialogueUiSounds.page();
                        statusNote = res.statusMessage();
                        if (res.saved() && res.effectiveStyle() != DialogueMenuStyle.MCA_ORIGINAL) {
                            close();
                        }
                    },
                    dir -> {
                        PresentationSettings.UpdateResult res = settings.restoreDefaultStyle();
                        DialogueUiSounds.page();
                        statusNote = res.statusMessage();
                    }));
        }

        DialogueMenuResolver.Resolution menuRes = settings.dialogueMenuResolution();
        if (menuRes.townsteadLoaded() || menuRes.configured() == DialogueMenuResolver.Choice.TOWNSTEAD_RPG) {
            list.add(new ActionItem(
                    Component.translatable("gui.mcaconversations.settings.dialogue_menu"),
                    DialogueMenuResolver.choiceLabel(menuRes.configured()),
                    this::toggleMenuHost,
                    dir -> toggleMenuHost()));
        }

        list.add(new ActionItem(
                Component.translatable("gui.mcaconversations.settings.motion"),
                PresentationSettings.motionName(ConfigPresentationStore.INSTANCE.motion()),
                () -> cycleMotion(1),
                this::cycleMotion));

        list.add(new ActionItem(
                Component.translatable("gui.mcaconversations.settings.spoken_lines"),
                Component.translatable(ConfigPresentationStore.INSTANCE.spokenLines()
                        ? "gui.mcaconversations.settings.on"
                        : "gui.mcaconversations.settings.off"),
                this::toggleSpokenBubbles,
                dir -> toggleSpokenBubbles()));

        list.add(new ActionItem(
                Component.translatable("gui.mcaconversations.settings.open_full"),
                null,
                () -> {
                    close();
                    DialogueUiSounds.focus();
                    ConversationsClientSettingsScreen.openClosingActiveDialogue(Minecraft.getInstance(), hostScreen);
                },
                dir -> {
                }));
        return list;
    }

    private void cycleStyle(int direction) {
        DialogueMenuStyle[] values = DialogueMenuStyle.values();
        DialogueMenuStyle base = settings.effectiveStyle();
        int idx = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i] == base) {
                idx = i;
                break;
            }
        }
        DialogueMenuStyle next = values[Math.floorMod(idx + (direction < 0 ? -1 : 1), values.length)];
        PresentationSettings.UpdateResult res = settings.selectStyle(next);
        DialogueUiSounds.focus();
        statusNote = res.statusMessage();
        if (res.saved() && res.effectiveStyle() == DialogueMenuStyle.CINEMATIC) {
            // Cinematic immediately owns the full InteractScreen surface, including its own settings drawer.
            close();
        }
    }

    private void toggleMenuHost() {
        DialogueMenuResolver.Choice current = settings.dialogueMenuResolution().configured();
        DialogueMenuResolver.Choice wanted = current == DialogueMenuResolver.Choice.TOWNSTEAD_RPG
                ? DialogueMenuResolver.Choice.CONVERSATIONS
                : DialogueMenuResolver.Choice.TOWNSTEAD_RPG;
        PresentationSettings.UpdateResult res = settings.selectMenuHost(wanted, true);
        DialogueUiSounds.focus();
        statusNote = res.statusMessage();
    }

    private void cycleMotion(int direction) {
        MotionMode[] values = MotionMode.values();
        MotionMode cur = ConfigPresentationStore.INSTANCE.motion();
        int idx = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i] == cur) {
                idx = i;
                break;
            }
        }
        ConfigPresentationStore.INSTANCE.motion(values[Math.floorMod(idx + (direction < 0 ? -1 : 1), values.length)]);
        ConfigPresentationStore.INSTANCE.trySave();
        DialogueUiSounds.focus();
    }

    private void toggleSpokenBubbles() {
        ConfigPresentationStore.INSTANCE.spokenLines(!ConfigPresentationStore.INSTANCE.spokenLines());
        ConfigPresentationStore.INSTANCE.trySave();
        DialogueUiSounds.focus();
    }

    private static String fitText(Font font, String raw, int maxWidth) {
        if (raw == null || raw.isEmpty() || maxWidth <= 6) {
            return "";
        }
        if (font.width(raw) <= maxWidth) {
            return raw;
        }
        return font.plainSubstrByWidth(raw, Math.max(4, maxWidth - font.width(".."))) + "..";
    }
}
