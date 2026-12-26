package dev.otectus.mcaconversations.client.kingdoms;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.client.dialogue.ConfirmationArming;
import dev.otectus.mcaconversations.client.dialogue.DialogueChoiceInput;
import dev.otectus.mcaconversations.client.dialogue.DialogueUiSounds;
import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicLabelResolver;
import dev.otectus.mcaconversations.network.DynamicAudiencePageS2C;
import net.minecraft.ChatFormatting;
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
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Compact "Kingdom Affairs" trigger button and exclusive modal governance overlay for
 * {@code RESPONSIVE}, {@code MINIMAL}, and {@code MCA_ORIGINAL} dialogue styles (0.6.0 §9.3).
 *
 * <p>When open, this overlay holds exclusive rendering and input ownership on MCA's
 * {@code InteractScreen} (enforced by {@code InteractScreenChoiceMixin} and
 * {@code InteractScreenChoiceEvents}): underlying MCA widgets, hover tooltips, dialogue cards,
 * scroll handlers, and keyboard shortcuts are fully suppressed until the player closes Kingdom
 * Affairs via Escape, the close button, or session end.
 */
public final class CompactKingdomsOverlay {

    private static final float MODAL_Z = 200.0F;
    private static final float TRIGGER_Z = 50.0F;

    private static final int SCRIM_COLOR = 0xA80B0908;
    private static final int PANEL_BG = 0xFA1A1511;
    private static final int PANEL_HEADER_BG = 0xFF251E17;
    private static final int PANEL_OUTER_BORDER = 0xFFD2AD5B;
    private static final int PANEL_INNER_BORDER = 0xFF3E3224;
    private static final int PANEL_DIVIDER = 0xFF56442C;
    private static final int SPEAKER_BG = 0xFF13100D;
    private static final int SPEAKER_BORDER = 0xFF473A28;
    private static final int INPUT_BG = 0xFF0F0C0A;
    private static final int INPUT_BORDER = 0xFFD2AD5B;
    private static final int SCROLL_TRACK = 0x800B0908;
    private static final int SCROLL_THUMB = 0xFFC7A459;
    private static final int SCROLL_THUMB_HOVER = 0xFFE8C874;

    private boolean open;
    private int selectedCategoryIdx;
    private int tabScroll;
    private int speakerScroll;
    private int rowScroll;
    private long lastSyncedRevision = -1L;
    private String lastSyncedCategory = "";
    private String lastSyncedSpeakerKey = "";
    private int focusedOptionIdx;
    private int tickCount;
    private int lastMouseX = Integer.MIN_VALUE;
    private int lastMouseY = Integer.MIN_VALUE;

    private final ConfirmationArming arming = new ConfirmationArming();
    @Nullable private CompactKingdomsLayout.Rect triggerRect;
    @Nullable private CompactKingdomsLayout.Layout lastLayout;
    private final List<RowHit> rowHits = new ArrayList<>();
    private final List<TabHit> tabHits = new ArrayList<>();

    private boolean draggingOptionsScrollbar;
    private boolean draggingSpeakerScrollbar;
    private int dragAnchorOffset;

    private record RowHit(
            CompactKingdomsLayout.Rect rect,
            int absoluteIdx,
            DynamicAudiencePageS2C.OptionPayload option,
            String resolvedLabel,
            boolean truncated) {
    }

    private record TabHit(
            CompactKingdomsLayout.Rect rect,
            int index,
            String title,
            boolean truncated) {
    }

    private record StyledLine(FormattedCharSequence sequence, int color) {
    }

    public boolean isAvailableFor(@Nullable UUID villagerId) {
        return McaConversationsConfig.showKingdomsCategories()
                && villagerId != null
                && ClientDynamicAudienceState.hasActivePageFor(villagerId);
    }

    public boolean isOpen() {
        return open;
    }

    @Nullable
    public CompactKingdomsLayout.Rect closedTriggerRect() {
        return open ? null : triggerRect;
    }

    public void open() {
        if (!open) {
            open = true;
            draggingOptionsScrollbar = false;
            draggingSpeakerScrollbar = false;
            lastMouseX = Integer.MIN_VALUE;
            lastMouseY = Integer.MIN_VALUE;
        }
    }

    /** Closes the modal overlay cleanly while preserving underlying MCA interaction screen state. */
    public void close() {
        open = false;
        draggingOptionsScrollbar = false;
        draggingSpeakerScrollbar = false;
        ClientDynamicAudienceState.clearInput();
    }

    public void reset() {
        open = false;
        selectedCategoryIdx = 0;
        tabScroll = 0;
        speakerScroll = 0;
        rowScroll = 0;
        lastSyncedRevision = -1L;
        lastSyncedCategory = "";
        lastSyncedSpeakerKey = "";
        focusedOptionIdx = 0;
        tickCount = 0;
        lastMouseX = Integer.MIN_VALUE;
        lastMouseY = Integer.MIN_VALUE;
        triggerRect = null;
        lastLayout = null;
        rowHits.clear();
        tabHits.clear();
        draggingOptionsScrollbar = false;
        draggingSpeakerScrollbar = false;
        arming.reset();
    }

    public void tick() {
        tickCount++;
        syncConfirmationInput();
    }

    public void syncConfirmationInput() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) {
            return;
        }
        long window = mc.getWindow().getWindow();
        if (window == 0L) {
            return;
        }
        arming.sync(control -> {
            if (control == ConfirmationArming.POINTER) {
                return GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
            }
            if (control == ConfirmationArming.POINTER_RIGHT) {
                return GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
            }
            return control >= 0 && GLFW.glfwGetKey(window, control) == GLFW.GLFW_PRESS;
        });
    }

    /**
     * Renders only the compact closed "Kingdom Affairs" button on MCA's {@code InteractScreen},
     * positioned cleanly around any existing visible widgets.
     */
    public void renderClosedTrigger(
            GuiGraphics g,
            @Nullable Screen hostScreen,
            int screenW,
            int screenH,
            int mouseX,
            int mouseY,
            @Nullable UUID villagerId) {
        if (open || !isAvailableFor(villagerId)) {
            triggerRect = null;
            return;
        }
        Optional<DynamicAudiencePageS2C> pageOpt = ClientDynamicAudienceState.pageFor(villagerId);
        if (pageOpt.isEmpty() || pageOpt.get().categories().isEmpty()) {
            triggerRect = null;
            return;
        }
        Font font = Minecraft.getInstance().font;
        Component trigger = Component.translatable("gui.mcaconversations.kingdoms.compact_trigger");
        boolean hasBadge = McaConversationsConfig.showKingdomsBadges() && hasAnyCategoryBadge(pageOpt.get());
        int extraBadgeSpace = hasBadge ? 8 : 0;

        List<CompactKingdomsLayout.Rect> occupied = collectOccupiedWidgets(hostScreen);
        CompactKingdomsLayout.TriggerPlacement placement = CompactKingdomsLayout.computeTrigger(
                screenW, screenH, font.width(trigger) + extraBadgeSpace, occupied);
        CompactKingdomsLayout.Rect rect = placement.rect();
        triggerRect = rect;

        boolean hover = rect.contains(mouseX, mouseY);
        g.flush();
        g.pose().pushPose();
        try {
            g.pose().translate(0.0F, 0.0F, TRIGGER_Z);
            g.fill(rect.x(), rect.y(), rect.right(), rect.bottom(), hover ? 0xEE3D3021 : 0xDE241C14);
            g.renderOutline(rect.x(), rect.y(), rect.width(), rect.height(), hover ? 0xFFE6C260 : 0xFF9E824E);
            String label = fitWithEllipsis(font, trigger.getString(), rect.width() - 10 - extraBadgeSpace);
            int textX = rect.x() + Math.max(4, (rect.width() - extraBadgeSpace - font.width(label)) / 2);
            int textY = rect.y() + Math.max(2, (rect.height() - font.lineHeight) / 2);
            g.drawString(font, label, textX, textY, hover ? 0xFFFFF5DC : 0xFFF5E9D0, false);
            if (hasBadge) {
                int dotX = rect.right() - 7;
                int dotY = rect.y() + rect.height() / 2 - 2;
                g.fill(dotX, dotY, dotX + 4, dotY + 4, 0xFFF2C94C);
            }
            g.flush();
        } finally {
            g.pose().popPose();
        }
    }

    /**
     * Renders Kingdom Affairs as an exclusive modal overlay while underlying {@code InteractScreen}
     * widgets, dialogue cards, and tooltips are suppressed.
     */
    public void renderExclusiveModal(
            GuiGraphics g, int screenW, int screenH, int mouseX, int mouseY, @Nullable UUID villagerId) {
        if (!open || !isAvailableFor(villagerId)) {
            close();
            return;
        }
        Optional<DynamicAudiencePageS2C> pageOpt = ClientDynamicAudienceState.pageFor(villagerId);
        if (pageOpt.isEmpty() || pageOpt.get().categories().isEmpty()) {
            close();
            return;
        }
        DynamicAudiencePageS2C page = pageOpt.get();
        Font font = Minecraft.getInstance().font;
        List<DynamicAudiencePageS2C.CategoryPayload> cats = page.categories();

        // Sync category selection and reset scrolls only when the server revision or category changes.
        if (page.pageRevision() != lastSyncedRevision) {
            lastSyncedRevision = page.pageRevision();
            rowScroll = 0;
            focusedOptionIdx = 0;
            if (!page.activeCategoryId().equals(lastSyncedCategory)) {
                speakerScroll = 0;
                lastSyncedCategory = page.activeCategoryId();
            }
            for (int i = 0; i < cats.size(); i++) {
                if (cats.get(i).id().equals(page.activeCategoryId())) {
                    selectedCategoryIdx = i;
                    break;
                }
            }
        }
        if (selectedCategoryIdx < 0 || selectedCategoryIdx >= cats.size()) {
            selectedCategoryIdx = 0;
        }
        DynamicAudiencePageS2C.CategoryPayload activeCat = cats.get(selectedCategoryIdx);
        List<DynamicAudiencePageS2C.OptionPayload> opts = activeCat.options();

        String speakerKey = page.speakerLine() + "\n" + page.statusLine();
        if (!speakerKey.equals(lastSyncedSpeakerKey)) {
            lastSyncedSpeakerKey = speakerKey;
            speakerScroll = 0;
        }

        // Pre-measure tab titles and wrapped speaker/status lines for deterministic layout planning.
        boolean showBadges = McaConversationsConfig.showKingdomsBadges();
        List<String> tabTitles = new ArrayList<>(cats.size());
        List<Integer> tabWidths = new ArrayList<>(cats.size());
        for (DynamicAudiencePageS2C.CategoryPayload cat : cats) {
            String key = KingdomsCinematicExtension.titleKeyForCategory(cat.id(), cat.titleKey());
            String title = CinematicLabelResolver.resolveKeyOrHumanize(key).getString();
            tabTitles.add(title);
            int badgeExtra = (showBadges && !cat.badgeText().isBlank()) ? 7 : 0;
            tabWidths.add(font.width(title) + badgeExtra);
        }

        int wrapWidth = CompactKingdomsLayout.speakerWrapWidth(screenW);
        List<StyledLine> speakerLines = buildSpeakerLines(font, page, wrapWidth);

        Component backLabel = Component.translatable("gui.mcaconversations.utility.back");
        Component checkLabel = Component.translatable("gui.mcaconversations.kingdoms.check_status");

        if (focusedOptionIdx >= opts.size()) {
            focusedOptionIdx = Math.max(0, opts.size() - 1);
        }

        CompactKingdomsLayout.Layout layout = CompactKingdomsLayout.compute(
                screenW,
                screenH,
                font.lineHeight,
                tabWidths,
                selectedCategoryIdx,
                tabScroll,
                speakerLines.size(),
                speakerScroll,
                page.acceptsInput(),
                page.canBack() && page.backChoiceHandle() != null,
                font.width(backLabel),
                opts.size(),
                rowScroll,
                page.checkOperationId() != null,
                font.width(checkLabel));

        // Keep keyboard focus scrolled into view when it drifted outside the viewport.
        tabScroll = layout.tabScroll();
        speakerScroll = layout.speakerScroll();
        rowScroll = layout.rowScroll();
        if (!draggingOptionsScrollbar && !opts.isEmpty()) {
            if (focusedOptionIdx < rowScroll) {
                rowScroll = focusedOptionIdx;
                layout = recomputeRowScroll(screenW, screenH, font, tabWidths, speakerLines.size(),
                        page, backLabel, checkLabel, opts.size());
            } else if (focusedOptionIdx >= rowScroll + layout.visibleRowCapacity()) {
                rowScroll = Math.min(layout.maxRowScroll(), focusedOptionIdx - layout.visibleRowCapacity() + 1);
                layout = recomputeRowScroll(screenW, screenH, font, tabWidths, speakerLines.size(),
                        page, backLabel, checkLabel, opts.size());
            }
        }
        lastLayout = layout;

        // Re-wrap if the exact computed speaker text width differs from the conservative estimate.
        if (layout.speakerTextWidth() > wrapWidth + 4 || layout.speakerTextWidth() < wrapWidth) {
            speakerLines = buildSpeakerLines(font, page, layout.speakerTextWidth());
        }

        boolean pointerMoved = mouseX != lastMouseX || mouseY != lastMouseY;
        lastMouseX = mouseX;
        lastMouseY = mouseY;

        List<Component> pendingTooltip = null;
        Component trigger = Component.translatable("gui.mcaconversations.kingdoms.compact_trigger");

        g.flush();
        g.pose().pushPose();
        try {
            g.pose().translate(0.0F, 0.0F, MODAL_Z);

            // 1. Full-screen modal dimming scrim + panel chrome
            g.fill(0, 0, screenW, screenH, SCRIM_COLOR);
            CompactKingdomsLayout.Rect panel = layout.panel();
            g.fill(panel.x(), panel.y(), panel.right(), panel.bottom(), PANEL_BG);
            g.renderOutline(panel.x() + 1, panel.y() + 1, panel.width() - 2, panel.height() - 2, PANEL_INNER_BORDER);
            g.renderOutline(panel.x(), panel.y(), panel.width(), panel.height(), PANEL_OUTER_BORDER);

            // 2. Header band + title + close button
            CompactKingdomsLayout.Rect header = layout.headerBar();
            g.fill(header.x(), header.y(), header.right(), header.bottom(), PANEL_HEADER_BG);
            g.fill(header.x(), header.bottom(), header.right(), header.bottom() + 1, PANEL_DIVIDER);
            String scope = page.handoffPrefill().getOrDefault("_scope", "").trim();
            String rawTitle = scope.isEmpty() ? trigger.getString() : trigger.getString() + " \u2014 " + scope;
            String fittedTitle = fitWithEllipsis(font, rawTitle, layout.titleMaxWidth());
            g.drawString(font, fittedTitle, panel.x() + 8, panel.y() + 6, 0xFFF3D991, false);

            CompactKingdomsLayout.Rect closeBtn = layout.closeButton();
            boolean closeHover = closeBtn.contains(mouseX, mouseY);
            g.fill(closeBtn.x(), closeBtn.y(), closeBtn.right(), closeBtn.bottom(),
                    closeHover ? 0xFF7D2E2E : 0xCC552222);
            g.renderOutline(closeBtn.x(), closeBtn.y(), closeBtn.width(), closeBtn.height(),
                    closeHover ? 0xFFE38282 : 0xFF8C4444);
            g.drawCenteredString(font, "X", closeBtn.x() + closeBtn.width() / 2, closeBtn.y() + 3, 0xFFFFFFFF);

            // 3. Scrollable category tab strip
            tabHits.clear();
            if (layout.tabPrevButton() != null) {
                CompactKingdomsLayout.Rect prev = layout.tabPrevButton();
                boolean hover = prev.contains(mouseX, mouseY);
                g.fill(prev.x(), prev.y(), prev.right(), prev.bottom(), hover ? 0xEE544432 : 0xCC352B20);
                g.renderOutline(prev.x(), prev.y(), prev.width(), prev.height(), hover ? 0xFFE8C874 : 0xFF75603F);
                g.drawCenteredString(font, "<", prev.x() + prev.width() / 2, prev.y() + 4, 0xFFF0D58C);
            }
            for (CompactKingdomsLayout.TabPlacement tp : layout.tabs()) {
                int idx = tp.index();
                CompactKingdomsLayout.Rect r = tp.rect();
                DynamicAudiencePageS2C.CategoryPayload cat = cats.get(idx);
                String title = tabTitles.get(idx);
                boolean active = idx == selectedCategoryIdx;
                boolean hover = r.contains(mouseX, mouseY);
                boolean catHasBadge = showBadges && !cat.badgeText().isBlank();

                int bg = active ? 0xFF5C4626 : (hover ? 0xFF3E3224 : 0xFF282018);
                int border = active ? 0xFFF0D58C : (hover ? 0xFFB89652 : 0xFF6B5839);
                int textColor = active ? 0xFFFFF6DE : (hover ? 0xFFEBE0C8 : 0xFFC9BEA8);
                g.fill(r.x(), r.y(), r.right(), r.bottom(), bg);
                g.renderOutline(r.x(), r.y(), r.width(), r.height(), border);
                int badgeReserve = catHasBadge ? 7 : 0;
                String drawnTab = fitWithEllipsis(font, title, r.width() - 8 - badgeReserve);
                g.drawString(font, drawnTab, r.x() + 4, r.y() + 4, textColor, false);
                if (catHasBadge) {
                    int dx = r.right() - 6;
                    int dy = r.y() + r.height() / 2 - 2;
                    g.fill(dx, dy, dx + 3, dy + 3, 0xFFF2C94C);
                }
                tabHits.add(new TabHit(r, idx, title, tp.truncated()));
                if (hover && tp.truncated()) {
                    pendingTooltip = List.of(Component.literal(title));
                }
            }
            if (layout.tabNextButton() != null) {
                CompactKingdomsLayout.Rect next = layout.tabNextButton();
                boolean hover = next.contains(mouseX, mouseY);
                g.fill(next.x(), next.y(), next.right(), next.bottom(), hover ? 0xEE544432 : 0xCC352B20);
                g.renderOutline(next.x(), next.y(), next.width(), next.height(), hover ? 0xFFE8C874 : 0xFF75603F);
                g.drawCenteredString(font, ">", next.x() + next.width() / 2, next.y() + 4, 0xFFF0D58C);
            }

            // 4. Recessed, scissored, scrollable speaker & status box
            CompactKingdomsLayout.Rect speakerBox = layout.speakerBox();
            if (speakerBox.height() > 0 && layout.speakerVisibleLines() > 0) {
                g.fill(speakerBox.x(), speakerBox.y(), speakerBox.right(), speakerBox.bottom(), SPEAKER_BG);
                g.renderOutline(speakerBox.x(), speakerBox.y(), speakerBox.width(), speakerBox.height(), SPEAKER_BORDER);
                g.flush();
                g.enableScissor(speakerBox.x() + 1, speakerBox.y() + 1,
                        speakerBox.right() - 1, speakerBox.bottom() - 1);
                try {
                    int startLine = Math.min(layout.speakerScroll(), Math.max(0, speakerLines.size() - 1));
                    int endLine = Math.min(speakerLines.size(), startLine + layout.speakerVisibleLines());
                    int lineY = speakerBox.y() + CompactKingdomsLayout.SPEAKER_PAD_Y;
                    for (int i = startLine; i < endLine; i++) {
                        StyledLine sl = speakerLines.get(i);
                        g.drawString(font, sl.sequence(), speakerBox.x() + CompactKingdomsLayout.SPEAKER_PAD_X,
                                lineY, sl.color(), false);
                        lineY += layout.speakerLineStep();
                    }
                    g.flush();
                } finally {
                    g.disableScissor();
                }
                if (layout.speakerScrollbar() != null && layout.speakerThumb() != null) {
                    CompactKingdomsLayout.Rect track = layout.speakerScrollbar();
                    CompactKingdomsLayout.Rect thumb = layout.speakerThumb();
                    boolean thumbHover = draggingSpeakerScrollbar || thumb.contains(mouseX, mouseY);
                    g.fill(track.x(), track.y(), track.right(), track.bottom(), SCROLL_TRACK);
                    g.fill(thumb.x(), thumb.y(), thumb.right(), thumb.bottom(),
                            thumbHover ? SCROLL_THUMB_HOVER : SCROLL_THUMB);
                }
            }

            // 5. Optional inline text input box
            if (layout.inputBox() != null) {
                CompactKingdomsLayout.Rect inBox = layout.inputBox();
                g.fill(inBox.x(), inBox.y(), inBox.right(), inBox.bottom(), INPUT_BG);
                g.renderOutline(inBox.x(), inBox.y(), inBox.width(), inBox.height(), INPUT_BORDER);
                String hint = page.inputHint().isBlank()
                        ? Component.translatableWithFallback("gui.mcaconversations.kingdoms.input_short", "Input").getString()
                        : CinematicLabelResolver.resolveAudienceText(page.inputHint());
                String buf = ClientDynamicAudienceState.inputBuffer();
                String prefix = hint + ": ";
                int prefixW = font.width(prefix);
                int textY = inBox.y() + Math.max(2, (inBox.height() - font.lineHeight) / 2);
                int maxPrefixW = Math.min(prefixW, inBox.width() / 2);
                String shownPrefix = fitWithEllipsis(font, prefix, maxPrefixW);
                g.drawString(font, shownPrefix, inBox.x() + 5, textY, 0xFFC7B27A, false);
                int valX = inBox.x() + 5 + font.width(shownPrefix);
                int availForBuf = Math.max(16, inBox.right() - 5 - valX);
                boolean showCaret = (tickCount / 10) % 2 == 0;
                if (buf.isEmpty()) {
                    String placeholder = showCaret ? "_" : "...";
                    g.drawString(font, placeholder, valX, textY, 0xFF8C8270, false);
                } else {
                    String shownBuf = tailFit(font, buf, Math.max(12, availForBuf - 6));
                    g.drawString(font, shownBuf + (showCaret ? "_" : ""), valX, textY, 0xFFFFF4D6, false);
                }
            }

            // 6. Optional Back bar
            if (layout.backButton() != null) {
                CompactKingdomsLayout.Rect backBtn = layout.backButton();
                boolean hover = backBtn.contains(mouseX, mouseY);
                g.fill(backBtn.x(), backBtn.y(), backBtn.right(), backBtn.bottom(),
                        hover ? 0xFF51402B : 0xFF33291E);
                g.renderOutline(backBtn.x(), backBtn.y(), backBtn.width(), backBtn.height(),
                        hover ? 0xFFE6C260 : 0xFF7B6543);
                String backText = "\u2190 " + backLabel.getString();
                g.drawCenteredString(font, fitWithEllipsis(font, backText, backBtn.width() - 8),
                        backBtn.x() + backBtn.width() / 2, backBtn.y() + 4,
                        hover ? 0xFFFFF5DC : 0xFFEEE2C8);
            }

            // 7. Scissored scrollable options viewport
            rowHits.clear();
            CompactKingdomsLayout.Rect optsVp = layout.optionsViewport();
            String hoveredDisabledReason = "";
            if (opts.isEmpty()) {
                Component emptyNote = Component.translatableWithFallback(
                        "gui.mcaconversations.kingdoms.empty_category", "No matters available here right now.");
                int ey = optsVp.y() + Math.max(4, (optsVp.height() - font.lineHeight) / 2);
                g.drawCenteredString(font, fitWithEllipsis(font, emptyNote.getString(), optsVp.width() - 8),
                        optsVp.x() + optsVp.width() / 2, ey, 0xFFA69C8B);
            } else {
                g.flush();
                g.enableScissor(optsVp.x(), optsVp.y(), optsVp.right(), optsVp.bottom());
                try {
                    int endIdx = Math.min(opts.size(), layout.rowScroll() + layout.visibleRowCapacity());
                    int rowY = optsVp.y();
                    for (int i = layout.rowScroll(); i < endIdx; i++) {
                        DynamicAudiencePageS2C.OptionPayload opt = opts.get(i);
                        CompactKingdomsLayout.Rect rowRect = new CompactKingdomsLayout.Rect(
                                optsVp.x(), rowY, layout.rowWidth(), layout.rowHeight());
                        boolean hovered = rowRect.contains(mouseX, mouseY);
                        if (hovered && pointerMoved) {
                            focusedOptionIdx = i;
                        }
                        boolean activeRow = hovered || i == focusedOptionIdx;

                        int bg = !opt.enabled()
                                ? (activeRow ? 0xFF2C2724 : 0xFF211D1B)
                                : (opt.requiresConfirmation()
                                        ? (activeRow ? 0xFF73501E : 0xFF4F3815)
                                        : (activeRow ? 0xFF4B3C29 : 0xFF2A221A));
                        int border = !opt.enabled()
                                ? (activeRow ? 0xFF736A60 : 0xFF4A433C)
                                : (opt.requiresConfirmation()
                                        ? (activeRow ? 0xFFF7D16A : 0xFFD9B14C)
                                        : (activeRow ? 0xFFE6C260 : 0xFF6F5C3F));
                        g.fill(rowRect.x(), rowRect.y(), rowRect.right(), rowRect.bottom(), bg);
                        g.renderOutline(rowRect.x(), rowRect.y(), rowRect.width(), rowRect.height(), border);

                        String badge = "";
                        if (showBadges) {
                            if (!opt.badgeText().isBlank()) {
                                badge = CinematicLabelResolver.resolveAudienceText(opt.badgeText());
                            } else if (opt.requiresConfirmation()) {
                                badge = Component.translatable("gui.mcaconversations.kingdoms.badge.confirm").getString();
                            }
                        }
                        int badgeSpace = 0;
                        if (!badge.isEmpty() && rowRect.width() >= 140) {
                            int bw = Math.min(68, font.width(badge) + 8);
                            int bh = Math.max(11, rowRect.height() - 4);
                            int bx = rowRect.right() - bw - 3;
                            int by = rowRect.y() + (rowRect.height() - bh) / 2;
                            g.fill(bx, by, bx + bw, by + bh, opt.requiresConfirmation() ? 0xFF8C621D : 0xFF3E3427);
                            g.renderOutline(bx, by, bw, bh, opt.requiresConfirmation() ? 0xFFF2CC66 : 0xFF9C8456);
                            String fittedBadge = fitWithEllipsis(font, badge, bw - 4);
                            g.drawCenteredString(font, fittedBadge, bx + bw / 2,
                                    by + Math.max(1, (bh - font.lineHeight) / 2),
                                    opt.requiresConfirmation() ? 0xFFFFF5D4 : 0xFFE6DAC2);
                            badgeSpace = bw + 6;
                        }

                        String resolvedLabel = CinematicLabelResolver.resolveAudienceText(opt.label());
                        String numbered = (i + 1) + ". " + resolvedLabel;
                        int textMaxW = Math.max(16, rowRect.width() - 10 - badgeSpace);
                        boolean truncated = font.width(numbered) > textMaxW;
                        String drawn = fitWithEllipsis(font, numbered, textMaxW);
                        int textY = rowRect.y() + Math.max(2, (rowRect.height() - font.lineHeight) / 2);
                        g.drawString(font, drawn, rowRect.x() + 5, textY,
                                opt.enabled() ? (activeRow ? 0xFFFFF7E2 : 0xFFF2E8D3) : 0xFF948C80, false);

                        if (!opt.enabled() && activeRow && !opt.disabledReason().isBlank()) {
                            hoveredDisabledReason = CinematicLabelResolver.resolveAudienceText(opt.disabledReason());
                        }
                        if (hovered) {
                            List<Component> rowTip = buildOptionTooltip(opt, resolvedLabel, truncated);
                            if (!rowTip.isEmpty()) {
                                pendingTooltip = rowTip;
                            }
                        }
                        rowHits.add(new RowHit(rowRect, i, opt, resolvedLabel, truncated));
                        rowY += layout.rowStep();
                    }
                    g.flush();
                } finally {
                    g.disableScissor();
                }

                if (layout.optionsScrollbar() != null && layout.optionsThumb() != null) {
                    CompactKingdomsLayout.Rect track = layout.optionsScrollbar();
                    CompactKingdomsLayout.Rect thumb = layout.optionsThumb();
                    boolean thumbHover = draggingOptionsScrollbar || thumb.contains(mouseX, mouseY);
                    g.fill(track.x(), track.y(), track.right(), track.bottom(), SCROLL_TRACK);
                    g.fill(thumb.x(), thumb.y(), thumb.right(), thumb.bottom(),
                            thumbHover ? SCROLL_THUMB_HOVER : SCROLL_THUMB);
                }
            }

            // 8. Disjoint footer bar
            CompactKingdomsLayout.Rect footer = layout.footerBar();
            g.fill(footer.x(), footer.y(), footer.right(), footer.y() + 1, PANEL_DIVIDER);
            int footerTextY = footer.y() + 7;

            if (layout.checkButton() != null) {
                CompactKingdomsLayout.Rect chk = layout.checkButton();
                boolean hover = chk.contains(mouseX, mouseY);
                g.fill(chk.x(), chk.y(), chk.right(), chk.bottom(), hover ? 0xFF395043 : 0xFF2B3B32);
                g.renderOutline(chk.x(), chk.y(), chk.width(), chk.height(), hover ? 0xFF8CD6A8 : 0xFF567863);
                g.drawCenteredString(font, fitWithEllipsis(font, checkLabel.getString(), chk.width() - 8),
                        chk.x() + chk.width() / 2, chk.y() + 4, 0xFFD9F5E3);
            }

            int rangeReserved = 0;
            if (layout.optionsOverflow() && layout.rowPrevButton() != null && layout.rowNextButton() != null) {
                int firstShown = layout.rowScroll() + 1;
                int lastShown = Math.min(opts.size(), layout.rowScroll() + layout.visibleRowCapacity());
                String rangeStr = firstShown + "-" + lastShown + "/" + opts.size();
                int rangeW = font.width(rangeStr);
                if (layout.footerRangeRightX() - rangeW > layout.footerLeftX() + 4) {
                    g.drawString(font, rangeStr, layout.footerRangeRightX() - rangeW, footerTextY, 0xFFC7BA9E, false);
                    rangeReserved = rangeW + 6;
                }

                CompactKingdomsLayout.Rect prev = layout.rowPrevButton();
                boolean canUp = layout.rowScroll() > 0;
                boolean hoverUp = canUp && prev.contains(mouseX, mouseY);
                g.fill(prev.x(), prev.y(), prev.right(), prev.bottom(),
                        canUp ? (hoverUp ? 0xFF544432 : 0xFF382E23) : 0xFF221C16);
                g.renderOutline(prev.x(), prev.y(), prev.width(), prev.height(),
                        canUp ? (hoverUp ? 0xFFE6C260 : 0xFF7D6744) : 0xFF453C31);
                g.drawCenteredString(font, "^", prev.x() + prev.width() / 2, prev.y() + 4,
                        canUp ? 0xFFF0D58C : 0xFF696157);

                CompactKingdomsLayout.Rect next = layout.rowNextButton();
                boolean canDown = layout.rowScroll() < layout.maxRowScroll();
                boolean hoverDown = canDown && next.contains(mouseX, mouseY);
                g.fill(next.x(), next.y(), next.right(), next.bottom(),
                        canDown ? (hoverDown ? 0xFF544432 : 0xFF382E23) : 0xFF221C16);
                g.renderOutline(next.x(), next.y(), next.width(), next.height(),
                        canDown ? (hoverDown ? 0xFFE6C260 : 0xFF7D6744) : 0xFF453C31);
                g.drawCenteredString(font, "v", next.x() + next.width() / 2, next.y() + 4,
                        canDown ? 0xFFF0D58C : 0xFF696157);
            }

            int noteBudget = Math.max(0, layout.footerLeftMaxWidth() - rangeReserved);
            if (noteBudget >= 28) {
                if (!hoveredDisabledReason.isBlank()) {
                    g.drawString(font, fitWithEllipsis(font, hoveredDisabledReason, noteBudget),
                            layout.footerLeftX(), footerTextY, 0xFFE69D8A, false);
                } else if (layout.checkButton() == null) {
                    String hintText = page.acceptsInput()
                            ? "Enter · Esc"
                            : (opts.isEmpty() ? "Esc" : "1-" + Math.min(9, opts.size()) + " · Esc");
                    g.drawString(font, fitWithEllipsis(font, hintText, noteBudget),
                            layout.footerLeftX(), footerTextY, 0xFFA69A84, false);
                }
            }

            g.flush();
        } finally {
            g.pose().popPose();
        }

        // Render hover tooltip cleanly LAST, outside modal pose translation and scissor.
        if (pendingTooltip != null && !pendingTooltip.isEmpty()) {
            g.renderComponentTooltip(font, pendingTooltip, mouseX, mouseY);
        }
    }

    /** Legacy render entry point preserved for callers expecting a single call. */
    public void render(GuiGraphics g, int screenW, int screenH, int mouseX, int mouseY, @Nullable UUID villagerId) {
        if (open) {
            renderExclusiveModal(g, screenW, screenH, mouseX, mouseY, villagerId);
        } else {
            renderClosedTrigger(g, null, screenW, screenH, mouseX, mouseY, villagerId);
        }
    }

    public boolean mouseClicked(double mouseX, double mouseY, @Nullable UUID villagerId) {
        return mouseClicked(mouseX, mouseY, GLFW.GLFW_MOUSE_BUTTON_LEFT, villagerId);
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button, @Nullable UUID villagerId) {
        if (villagerId == null || !isAvailableFor(villagerId)) {
            if (open) {
                close();
            }
            return false;
        }
        if (!open) {
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && triggerRect != null && triggerRect.contains(mouseX, mouseY)) {
                open();
                arming.press(ConfirmationArming.POINTER);
                DialogueUiSounds.focus();
                return true;
            }
            return false;
        }
        // Modal is open: consume EVERY mouse button click (left, right, middle, inside or outside panel).
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return true;
        }
        CompactKingdomsLayout.Layout layout = lastLayout;
        if (layout == null) {
            return true;
        }
        if (layout.closeButton().contains(mouseX, mouseY)) {
            DialogueUiSounds.focus();
            close();
            return true;
        }
        if (layout.tabPrevButton() != null && layout.tabPrevButton().contains(mouseX, mouseY)) {
            tabScroll = Math.max(0, tabScroll - 1);
            DialogueUiSounds.focus();
            return true;
        }
        if (layout.tabNextButton() != null && layout.tabNextButton().contains(mouseX, mouseY)) {
            tabScroll = Math.min(layout.maxTabScroll(), tabScroll + 1);
            DialogueUiSounds.focus();
            return true;
        }
        for (TabHit th : tabHits) {
            if (th.rect().contains(mouseX, mouseY)) {
                switchCategoryIndex(villagerId, th.index());
                return true;
            }
        }
        if (layout.speakerScrollbar() != null && layout.speakerThumb() != null
                && layout.speakerScrollbar().contains(mouseX, mouseY)) {
            if (layout.speakerThumb().contains(mouseX, mouseY)) {
                draggingSpeakerScrollbar = true;
                dragAnchorOffset = (int) Math.round(mouseY) - layout.speakerThumb().y();
            } else {
                speakerScroll = CompactKingdomsLayout.scrollFromDragY(
                        layout.speakerScrollbar(), layout.speakerThumb(), mouseY,
                        layout.speakerThumb().height() / 2, layout.speakerMaxScroll());
            }
            return true;
        }
        if (layout.optionsScrollbar() != null && layout.optionsThumb() != null
                && layout.optionsScrollbar().contains(mouseX, mouseY)) {
            if (layout.optionsThumb().contains(mouseX, mouseY)) {
                draggingOptionsScrollbar = true;
                dragAnchorOffset = (int) Math.round(mouseY) - layout.optionsThumb().y();
            } else {
                rowScroll = CompactKingdomsLayout.scrollFromDragY(
                        layout.optionsScrollbar(), layout.optionsThumb(), mouseY,
                        layout.optionsThumb().height() / 2, layout.maxRowScroll());
            }
            return true;
        }
        if (layout.rowPrevButton() != null && layout.rowPrevButton().contains(mouseX, mouseY)) {
            rowScroll = Math.max(0, rowScroll - 1);
            DialogueUiSounds.focus();
            return true;
        }
        if (layout.rowNextButton() != null && layout.rowNextButton().contains(mouseX, mouseY)) {
            rowScroll = Math.min(layout.maxRowScroll(), rowScroll + 1);
            DialogueUiSounds.focus();
            return true;
        }
        Optional<DynamicAudiencePageS2C> pageOpt = ClientDynamicAudienceState.pageFor(villagerId);
        if (pageOpt.isEmpty()) {
            close();
            return true;
        }
        DynamicAudiencePageS2C page = pageOpt.get();
        if (layout.backButton() != null && layout.backButton().contains(mouseX, mouseY)
                && page.backChoiceHandle() != null) {
            if (arming.press(ConfirmationArming.POINTER)) {
                DialogueUiSounds.focus();
                ClientDynamicAudienceState.selectChoice(villagerId, page.backChoiceHandle());
            }
            return true;
        }
        if (layout.checkButton() != null && layout.checkButton().contains(mouseX, mouseY)
                && page.checkOperationId() != null) {
            if (arming.press(ConfirmationArming.POINTER)) {
                DialogueUiSounds.focus();
                ClientDynamicAudienceState.requestCheck(villagerId, page.checkOperationId());
            }
            return true;
        }
        for (RowHit rh : rowHits) {
            if (rh.rect().contains(mouseX, mouseY)) {
                focusedOptionIdx = rh.absoluteIdx();
                if (rh.option().enabled() && arming.press(ConfirmationArming.POINTER)) {
                    invokeOption(rh.option(), villagerId);
                }
                return true;
            }
        }
        return true;
    }

    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            draggingOptionsScrollbar = false;
            draggingSpeakerScrollbar = false;
            arming.release(ConfirmationArming.POINTER);
        } else if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            arming.release(ConfirmationArming.POINTER_RIGHT);
        }
        return open;
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (!open) {
            return false;
        }
        CompactKingdomsLayout.Layout layout = lastLayout;
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && layout != null) {
            if (draggingOptionsScrollbar && layout.optionsScrollbar() != null && layout.optionsThumb() != null) {
                rowScroll = CompactKingdomsLayout.scrollFromDragY(
                        layout.optionsScrollbar(), layout.optionsThumb(), mouseY, dragAnchorOffset,
                        layout.maxRowScroll());
                return true;
            }
            if (draggingSpeakerScrollbar && layout.speakerScrollbar() != null && layout.speakerThumb() != null) {
                speakerScroll = CompactKingdomsLayout.scrollFromDragY(
                        layout.speakerScrollbar(), layout.speakerThumb(), mouseY, dragAnchorOffset,
                        layout.speakerMaxScroll());
                return true;
            }
        }
        return true;
    }

    public boolean mouseScrolled(double delta) {
        return mouseScrolled(Double.NaN, Double.NaN, delta);
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!open) {
            return false;
        }
        int step = delta < 0.0D ? 1 : (delta > 0.0D ? -1 : 0);
        if (step == 0) {
            return true;
        }
        CompactKingdomsLayout.Layout layout = lastLayout;
        if (layout != null && !Double.isNaN(mouseX) && !Double.isNaN(mouseY)) {
            if (layout.tabBar().contains(mouseX, mouseY) && layout.maxTabScroll() > 0) {
                tabScroll = CompactKingdomsLayout.clamp(tabScroll + step, 0, layout.maxTabScroll());
                return true;
            }
            if (layout.speakerBox().contains(mouseX, mouseY) && layout.speakerOverflows()) {
                speakerScroll = CompactKingdomsLayout.clamp(speakerScroll + step, 0, layout.speakerMaxScroll());
                return true;
            }
        }
        if (layout != null && layout.optionsOverflow()) {
            rowScroll = CompactKingdomsLayout.clamp(rowScroll + step, 0, layout.maxRowScroll());
        }
        // Always consume scroll while modal is open so underlying dialogue never scrolls or flips pages.
        return true;
    }

    public boolean keyPressed(int keyCode, @Nullable UUID villagerId) {
        return keyPressed(keyCode, 0, 0, villagerId);
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers, @Nullable UUID villagerId) {
        if (!open) {
            return false;
        }
        Optional<DynamicAudiencePageS2C> pageOpt = ClientDynamicAudienceState.pageFor(villagerId);
        if (pageOpt.isEmpty()) {
            close();
            return false;
        }
        DynamicAudiencePageS2C page = pageOpt.get();
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            DialogueUiSounds.focus();
            close();
            return true;
        }
        boolean ctrl = (modifiers & GLFW.GLFW_MOD_CONTROL) != 0;
        boolean shift = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0;
        if (keyCode == GLFW.GLFW_KEY_V && ctrl && page.acceptsInput()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.keyboardHandler != null) {
                ClientDynamicAudienceState.pasteInput(mc.keyboardHandler.getClipboard());
            }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_BACKSPACE) {
            if (!ClientDynamicAudienceState.inputBuffer().isEmpty()) {
                if (ctrl) {
                    ClientDynamicAudienceState.clearInput();
                } else {
                    ClientDynamicAudienceState.backspaceInput();
                }
                return true;
            }
            if (page.canBack() && page.backChoiceHandle() != null && arming.press(keyCode)) {
                DialogueUiSounds.focus();
                ClientDynamicAudienceState.selectChoice(villagerId, page.backChoiceHandle());
            }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT || keyCode == GLFW.GLFW_KEY_TAB) {
            int count = page.categories().size();
            if (count > 1) {
                int delta = (keyCode == GLFW.GLFW_KEY_LEFT || (keyCode == GLFW.GLFW_KEY_TAB && shift)) ? -1 : 1;
                switchCategoryIndex(villagerId, Math.floorMod(selectedCategoryIdx + delta, count));
            }
            return true;
        }
        List<DynamicAudiencePageS2C.OptionPayload> opts = selectedCategoryIdx < page.categories().size()
                ? page.categories().get(selectedCategoryIdx).options()
                : List.of();
        int capacity = lastLayout != null ? lastLayout.visibleRowCapacity() : 6;
        if (keyCode == GLFW.GLFW_KEY_UP && !opts.isEmpty()) {
            focusedOptionIdx = Math.max(0, focusedOptionIdx - 1);
            DialogueUiSounds.focus();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_DOWN && !opts.isEmpty()) {
            focusedOptionIdx = Math.min(opts.size() - 1, focusedOptionIdx + 1);
            DialogueUiSounds.focus();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_PAGE_UP && !opts.isEmpty()) {
            focusedOptionIdx = Math.max(0, focusedOptionIdx - capacity);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_PAGE_DOWN && !opts.isEmpty()) {
            focusedOptionIdx = Math.min(opts.size() - 1, focusedOptionIdx + capacity);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_HOME && !opts.isEmpty() && !page.acceptsInput()) {
            focusedOptionIdx = 0;
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_END && !opts.isEmpty() && !page.acceptsInput()) {
            focusedOptionIdx = opts.size() - 1;
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            if (!arming.press(keyCode)) {
                return true;
            }
            if (page.acceptsInput() && !ClientDynamicAudienceState.inputBuffer().isEmpty()) {
                if (focusedOptionIdx >= 0 && focusedOptionIdx < opts.size()
                        && opts.get(focusedOptionIdx).acceptsInput() && opts.get(focusedOptionIdx).enabled()) {
                    invokeOption(opts.get(focusedOptionIdx), villagerId);
                    return true;
                }
                for (DynamicAudiencePageS2C.OptionPayload opt : opts) {
                    if (opt.acceptsInput() && opt.enabled()) {
                        invokeOption(opt, villagerId);
                        return true;
                    }
                }
            }
            if (focusedOptionIdx >= 0 && focusedOptionIdx < opts.size()) {
                invokeOption(opts.get(focusedOptionIdx), villagerId);
            }
            return true;
        }
        // Top-row 1-9 and numpad KP_1-KP_9 shortcuts when NOT in free-text input mode.
        if (!page.acceptsInput()) {
            OptionalInt digit = DialogueChoiceInput.digit(keyCode, modifiers);
            if (digit.isPresent()) {
                int idx = digit.getAsInt() - 1;
                if (idx >= 0 && idx < opts.size() && arming.press(keyCode)) {
                    focusedOptionIdx = idx;
                    invokeOption(opts.get(idx), villagerId);
                }
                return true;
            }
        }
        // Always consume all keys while modal is open so nothing leaks to MCA dialogue or shortcuts;
        // GLFW dispatches charTyped independently of keyPressed.
        return true;
    }

    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        arming.release(keyCode);
        return open;
    }

    public boolean charTyped(char codePoint, @Nullable UUID villagerId) {
        return charTyped(codePoint, 0, villagerId);
    }

    public boolean charTyped(char codePoint, int modifiers, @Nullable UUID villagerId) {
        if (!open) {
            return false;
        }
        if (villagerId == null || Character.isISOControl(codePoint)) {
            return true;
        }
        Optional<DynamicAudiencePageS2C> pageOpt = ClientDynamicAudienceState.pageFor(villagerId);
        if (pageOpt.isPresent() && pageOpt.get().acceptsInput()) {
            ClientDynamicAudienceState.appendInputChar(codePoint);
        }
        // Always consume typed characters while modal is open so hidden screen widgets never receive them.
        return true;
    }

    private CompactKingdomsLayout.Layout recomputeRowScroll(
            int screenW, int screenH, Font font, List<Integer> tabWidths, int speakerLineCount,
            DynamicAudiencePageS2C page, Component backLabel, Component checkLabel, int totalOptions) {
        return CompactKingdomsLayout.compute(
                screenW, screenH, font.lineHeight, tabWidths, selectedCategoryIdx, tabScroll,
                speakerLineCount, speakerScroll, page.acceptsInput(),
                page.canBack() && page.backChoiceHandle() != null, font.width(backLabel),
                totalOptions, rowScroll, page.checkOperationId() != null, font.width(checkLabel));
    }

    private void switchCategoryIndex(UUID villagerId, int index) {
        selectedCategoryIdx = index;
        focusedOptionIdx = 0;
        rowScroll = 0;
        speakerScroll = 0;
        ClientDynamicAudienceState.clearInput();
        DialogueUiSounds.focus();
        ClientDynamicAudienceState.pageFor(villagerId).ifPresent(p -> {
            if (index >= 0 && index < p.categories().size()) {
                String cid = p.categories().get(index).id();
                if (!cid.equals(p.activeCategoryId())) {
                    ClientDynamicAudienceState.switchCategory(villagerId, cid);
                }
            }
        });
    }

    private static void invokeOption(DynamicAudiencePageS2C.OptionPayload opt, UUID villagerId) {
        if (opt == null || !opt.enabled()) {
            return;
        }
        DialogueUiSounds.focus();
        if (!opt.handoffTarget().isBlank()) {
            ClientDynamicAudienceState.openKingdomsSpecialist(
                    opt.handoffTarget(), opt.handoffTaskId(), opt.handoffPrefill(), villagerId);
        } else {
            ClientDynamicAudienceState.selectChoice(villagerId, opt.choiceHandle(), opt.label());
        }
    }

    private static List<StyledLine> buildSpeakerLines(Font font, DynamicAudiencePageS2C page, int wrapWidth) {
        List<StyledLine> out = new ArrayList<>();
        int safeW = Math.max(24, wrapWidth);
        String speaker = CinematicLabelResolver.resolveAudienceText(page.speakerLine());
        if (!speaker.isBlank()) {
            for (String paragraph : speaker.split("\n")) {
                if (paragraph.isBlank()) {
                    continue;
                }
                for (FormattedCharSequence line : font.split(Component.literal(paragraph), safeW)) {
                    out.add(new StyledLine(line, 0xFFF2E8D2));
                }
            }
        }
        String scope = page.handoffPrefill().getOrDefault("_scope", "").trim();
        String status = CinematicLabelResolver.resolveAudienceText(page.statusLine()).trim();
        if (!status.isBlank() && !status.equals(scope)) {
            int statusColor = "REFUSED".equalsIgnoreCase(page.outcomeKind()) ? 0xFFE69D8A : 0xFFDDC389;
            for (String paragraph : status.split("\n")) {
                if (paragraph.isBlank()) {
                    continue;
                }
                for (FormattedCharSequence line : font.split(Component.literal(paragraph), safeW)) {
                    out.add(new StyledLine(line, statusColor));
                }
            }
        }
        if (out.isEmpty()) {
            out.add(new StyledLine(Component.literal("...").getVisualOrderText(), 0xFFA69C8B));
        }
        return out;
    }

    private static List<Component> buildOptionTooltip(
            DynamicAudiencePageS2C.OptionPayload opt, String resolvedLabel, boolean truncated) {
        String subtitle = opt.subtitle().isBlank() ? "" : CinematicLabelResolver.resolveAudienceText(opt.subtitle());
        String disabled = (!opt.enabled() && !opt.disabledReason().isBlank())
                ? CinematicLabelResolver.resolveAudienceText(opt.disabledReason()) : "";
        if (!truncated && subtitle.isBlank() && disabled.isBlank()) {
            return List.of();
        }
        List<Component> lines = new ArrayList<>(3);
        lines.add(Component.literal(resolvedLabel).withStyle(opt.enabled() ? ChatFormatting.GOLD : ChatFormatting.GRAY));
        if (!subtitle.isBlank()) {
            lines.add(Component.literal(subtitle).withStyle(ChatFormatting.GRAY));
        }
        if (!disabled.isBlank()) {
            lines.add(Component.literal(disabled).withStyle(ChatFormatting.RED));
        }
        return lines;
    }

    private static boolean hasAnyCategoryBadge(DynamicAudiencePageS2C page) {
        for (DynamicAudiencePageS2C.CategoryPayload cat : page.categories()) {
            if (!cat.badgeText().isBlank()) {
                return true;
            }
        }
        return false;
    }

    private static List<CompactKingdomsLayout.Rect> collectOccupiedWidgets(@Nullable Screen screen) {
        if (screen == null) {
            return List.of();
        }
        List<CompactKingdomsLayout.Rect> rects = new ArrayList<>();
        for (GuiEventListener child : screen.children()) {
            if (child instanceof AbstractWidget w && w.visible && w.getWidth() > 0 && w.getHeight() > 0) {
                rects.add(new CompactKingdomsLayout.Rect(w.getX(), w.getY(), w.getWidth(), w.getHeight()));
            }
        }
        return rects;
    }

    private static String fitWithEllipsis(Font font, String text, int maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0) {
            return "";
        }
        if (font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int ellipsisW = font.width(ellipsis);
        if (maxWidth <= ellipsisW) {
            return font.plainSubstrByWidth(text, maxWidth);
        }
        return font.plainSubstrByWidth(text, maxWidth - ellipsisW) + ellipsis;
    }

    private static String tailFit(Font font, String text, int maxWidth) {
        if (font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int avail = Math.max(8, maxWidth - font.width(ellipsis));
        int start = text.length();
        while (start > 0 && font.width(text.substring(start - 1)) <= avail) {
            start--;
        }
        return ellipsis + text.substring(start);
    }

    // --- Package-private test inspection seams ----------------------------------------------------

    int focusedOptionIdxForTest() {
        return focusedOptionIdx;
    }

    int selectedCategoryIdxForTest() {
        return selectedCategoryIdx;
    }

    int tabScrollForTest() {
        return tabScroll;
    }

    int rowScrollForTest() {
        return rowScroll;
    }

    int speakerScrollForTest() {
        return speakerScroll;
    }
}
