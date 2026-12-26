package dev.otectus.mcaconversations.client.kingdoms;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure responsive geometry planner for {@link CompactKingdomsOverlay}.
 *
 * <p>Keeps all region sizing, tab auto-scrolling, speaker viewport budgeting, options pagination,
 * scrollbar metrics, footer bounds, and closed trigger placement free of GL/screen state so every
 * resolution, aspect ratio, GUI scale, and localized string length can be verified deterministically
 * in unit tests.
 */
public final class CompactKingdomsLayout {

    public static final int HEADER_HEIGHT = 20;
    public static final int TAB_HEIGHT = 16;
    public static final int TAB_GAP = 3;
    public static final int TAB_ARROW_WIDTH = 14;
    public static final int TAB_ARROW_GAP = 3;
    public static final int FOOTER_HEIGHT = 22;
    public static final int INPUT_HEIGHT = 18;
    public static final int BACK_HEIGHT = 16;
    public static final int SPEAKER_PAD_X = 6;
    public static final int SPEAKER_PAD_Y = 4;
    public static final int SCROLLBAR_WIDTH = 5;
    public static final int SCROLLBAR_GAP = 3;
    public static final int TRIGGER_HEIGHT = 18;

    private CompactKingdomsLayout() {
    }

    public record Rect(int x, int y, int width, int height) {
        public int right() {
            return x + width;
        }

        public int bottom() {
            return y + height;
        }

        public boolean contains(double mx, double my) {
            return width > 0 && height > 0 && mx >= x && mx < x + width && my >= y && my < y + height;
        }

        public boolean intersects(Rect other) {
            if (other == null || width <= 0 || height <= 0 || other.width <= 0 || other.height <= 0) {
                return false;
            }
            return x < other.right() && right() > other.x && y < other.bottom() && bottom() > other.y;
        }
    }

    public record TabPlacement(int index, Rect rect, boolean truncated) {
    }

    public record TriggerPlacement(Rect rect) {
    }

    public record Layout(
            Rect panel,
            Rect headerBar,
            Rect closeButton,
            int titleMaxWidth,
            Rect tabBar,
            int tabScroll,
            int maxTabScroll,
            @Nullable Rect tabPrevButton,
            @Nullable Rect tabNextButton,
            List<TabPlacement> tabs,
            Rect speakerBox,
            int speakerTextWidth,
            int speakerLineStep,
            int speakerVisibleLines,
            int speakerScroll,
            int speakerMaxScroll,
            boolean speakerOverflows,
            @Nullable Rect speakerScrollbar,
            @Nullable Rect speakerThumb,
            @Nullable Rect inputBox,
            @Nullable Rect backButton,
            Rect optionsViewport,
            int rowWidth,
            int rowHeight,
            int rowStep,
            int visibleRowCapacity,
            int rowScroll,
            int maxRowScroll,
            boolean optionsOverflow,
            @Nullable Rect optionsScrollbar,
            @Nullable Rect optionsThumb,
            Rect footerBar,
            @Nullable Rect checkButton,
            @Nullable Rect rowPrevButton,
            @Nullable Rect rowNextButton,
            int footerLeftX,
            int footerLeftMaxWidth,
            int footerRangeRightX) {
    }

    /**
     * Places the closed "Kingdom Affairs" trigger button in the top-right safe area while avoiding
     * overlap with any existing visible widget on MCA's {@code InteractScreen} (such as MCA
     * Reputation's Standing button or MCA Crime's Prison button).
     */
    public static TriggerPlacement computeTrigger(
            int screenW, int screenH, int labelWidth, List<Rect> occupiedWidgets) {
        int safeW = Math.max(40, screenW - 8);
        int w = Math.min(safeW, Math.max(88, labelWidth + 16));
        int h = Math.min(TRIGGER_HEIGHT, Math.max(12, screenH - 8));
        int x = Math.max(4, screenW - w - 10);
        int y = 8;

        if (occupiedWidgets != null && !occupiedWidgets.isEmpty()) {
            Rect candidate = new Rect(x, y, w, h);
            for (int guard = 0; guard < 12; guard++) {
                Rect hit = firstCollision(candidate, occupiedWidgets);
                if (hit == null) {
                    break;
                }
                int nextY = hit.bottom() + 4;
                if (nextY + h <= screenH - 4) {
                    candidate = new Rect(candidate.x(), nextY, w, h);
                } else {
                    int altX = Math.max(4, hit.x() - w - 4);
                    candidate = new Rect(altX, 8, w, h);
                    if (firstCollision(candidate, occupiedWidgets) != null) {
                        candidate = new Rect(x, Math.max(4, Math.min(screenH - h - 4, 8)), w, h);
                    }
                    break;
                }
            }
            x = Math.max(4, Math.min(screenW - w - 4, candidate.x()));
            y = Math.max(4, Math.min(screenH - h - 4, candidate.y()));
        } else {
            y = Math.max(4, Math.min(screenH - h - 4, y));
        }
        return new TriggerPlacement(new Rect(x, y, w, h));
    }

    /** Computes the responsive text width available for wrapping speaker/status lines inside the modal. */
    public static int speakerWrapWidth(int screenW) {
        int panelW = computePanelWidth(screenW);
        int innerW = Math.max(60, panelW - 16);
        return Math.max(40, innerW - SPEAKER_PAD_X * 2 - SCROLLBAR_WIDTH - SCROLLBAR_GAP);
    }

    public static int computePanelWidth(int screenW) {
        int marginX = screenW >= 400 ? 12 : 6;
        int maxW = Math.max(120, screenW - 4);
        int preferred = Math.min(400, Math.max(200, screenW - marginX * 2));
        return Math.min(maxW, preferred);
    }

    public static int computePanelHeight(int screenH) {
        int marginY = screenH >= 220 ? 12 : 6;
        int maxH = Math.max(108, screenH - 4);
        int preferred = Math.min(286, Math.max(140, screenH - marginY * 2));
        return Math.min(maxH, preferred);
    }

    /**
     * Plans all modal regions for the given scaled GUI viewport and content metrics.
     */
    public static Layout compute(
            int screenW,
            int screenH,
            int fontLineHeight,
            List<Integer> tabTextWidths,
            int selectedCategoryIdx,
            int requestedTabScroll,
            int totalSpeakerLines,
            int requestedSpeakerScroll,
            boolean acceptsInput,
            boolean canBack,
            int backLabelWidth,
            int totalOptions,
            int requestedRowScroll,
            boolean hasCheck,
            int checkLabelWidth) {
        int panelW = computePanelWidth(screenW);
        int panelH = computePanelHeight(screenH);
        int px = Math.max(0, (screenW - panelW) / 2);
        int py = Math.max(0, (screenH - panelH) / 2);
        Rect panel = new Rect(px, py, panelW, panelH);

        // 1. Header bar + Close button
        Rect headerBar = new Rect(px + 1, py + 1, panelW - 2, HEADER_HEIGHT);
        Rect closeButton = new Rect(px + panelW - 19, py + 4, 15, 14);
        int titleMaxWidth = Math.max(24, closeButton.x() - (px + 8) - 4);

        // 2. Scrollable category tab strip
        Rect tabBar = new Rect(px + 6, py + HEADER_HEIGHT + 3, panelW - 12, TAB_HEIGHT);
        TabStripPlan tabPlan = planTabs(tabBar, tabTextWidths, selectedCategoryIdx, requestedTabScroll);

        // 3. Footer reserved at bottom before allocating body space
        int footerY = py + panelH - FOOTER_HEIGHT;
        Rect footerBar = new Rect(px + 1, footerY, panelW - 2, FOOTER_HEIGHT - 1);

        // 4. Vertical budget between tabBar and footerBar
        int bodyTop = tabBar.bottom() + 4;
        int bodyBottom = footerY - 3;
        int innerX = px + 8;
        int innerW = Math.max(40, panelW - 16);

        boolean compact = panelH < 210;
        int rowHeight = compact ? 16 : 18;
        int rowStep = rowHeight + 2;
        int lineStep = Math.max(9, fontLineHeight + 1);

        int inputReserved = acceptsInput ? INPUT_HEIGHT + 3 : 0;
        int backReserved = canBack ? BACK_HEIGHT + 3 : 0;
        int minRows = totalOptions <= 0 ? 1 : Math.min(totalOptions, panelH >= 200 ? 3 : 2);
        int minOptionsH = Math.max(rowHeight, minRows * rowStep - 2);

        int totalBodyH = Math.max(rowHeight, bodyBottom - bodyTop);
        int maxSpeakerBudget = Math.max(0, totalBodyH - inputReserved - backReserved - minOptionsH - 4);
        int minSpeakerH = lineStep + SPEAKER_PAD_Y * 2;
        int desiredSpeakerH = Math.max(1, totalSpeakerLines) * lineStep + SPEAKER_PAD_Y * 2;
        int softSpeakerCap = Math.max(lineStep * 2 + SPEAKER_PAD_Y * 2, (totalBodyH * 38) / 100);
        int speakerH;
        if (maxSpeakerBudget < minSpeakerH) {
            speakerH = Math.max(0, maxSpeakerBudget);
        } else {
            speakerH = Math.min(maxSpeakerBudget, Math.min(desiredSpeakerH, softSpeakerCap));
            speakerH = Math.max(minSpeakerH, speakerH);
        }

        int curY = bodyTop;
        Rect speakerBox = new Rect(innerX, curY, innerW, speakerH);
        int speakerVisibleLines = speakerH >= minSpeakerH
                ? Math.max(1, (speakerH - SPEAKER_PAD_Y * 2) / lineStep)
                : 0;
        boolean speakerOverflows = speakerVisibleLines > 0 && totalSpeakerLines > speakerVisibleLines;
        int speakerMaxScroll = speakerVisibleLines > 0 ? Math.max(0, totalSpeakerLines - speakerVisibleLines) : 0;
        int speakerScroll = clamp(requestedSpeakerScroll, 0, speakerMaxScroll);
        Rect speakerScrollbar = null;
        Rect speakerThumb = null;
        if (speakerOverflows && speakerBox.height() >= 12) {
            speakerScrollbar = new Rect(
                    speakerBox.right() - SCROLLBAR_WIDTH - 2,
                    speakerBox.y() + 2,
                    SCROLLBAR_WIDTH,
                    speakerBox.height() - 4);
            speakerThumb = thumbRect(speakerScrollbar, speakerScroll, speakerVisibleLines, totalSpeakerLines);
        }
        int speakerTextWidth = Math.max(24,
                speakerBox.width() - SPEAKER_PAD_X * 2 - (speakerOverflows ? SCROLLBAR_WIDTH + SCROLLBAR_GAP : 0));
        if (speakerH > 0) {
            curY = speakerBox.bottom() + 4;
        }

        // 5. Optional inline text input box
        Rect inputBox = null;
        if (acceptsInput && curY + INPUT_HEIGHT + rowHeight <= bodyBottom) {
            inputBox = new Rect(innerX, curY, innerW, INPUT_HEIGHT);
            curY = inputBox.bottom() + 3;
        }

        // 6. Optional Back bar
        Rect backButton = null;
        if (canBack && curY + BACK_HEIGHT + rowHeight <= bodyBottom) {
            int backW = Math.min(innerW, Math.max(56, backLabelWidth + 16));
            backButton = new Rect(innerX, curY, backW, BACK_HEIGHT);
            curY = backButton.bottom() + 3;
        }

        // 7. Scrollable options viewport
        int optionsH = Math.max(rowHeight, bodyBottom - curY);
        if (curY + optionsH > bodyBottom) {
            optionsH = Math.max(12, bodyBottom - curY);
        }
        Rect optionsViewport = new Rect(innerX, curY, innerW, optionsH);
        int visibleRowCapacity = Math.max(1, (optionsViewport.height() + 2) / rowStep);
        boolean optionsOverflow = totalOptions > visibleRowCapacity;
        int maxRowScroll = Math.max(0, totalOptions - visibleRowCapacity);
        int rowScroll = clamp(requestedRowScroll, 0, maxRowScroll);
        Rect optionsScrollbar = null;
        Rect optionsThumb = null;
        int rowWidth = optionsViewport.width();
        if (optionsOverflow && optionsViewport.width() > 36) {
            optionsScrollbar = new Rect(
                    optionsViewport.right() - SCROLLBAR_WIDTH,
                    optionsViewport.y(),
                    SCROLLBAR_WIDTH,
                    optionsViewport.height());
            optionsThumb = thumbRect(optionsScrollbar, rowScroll, visibleRowCapacity, totalOptions);
            rowWidth = Math.max(24, optionsViewport.width() - SCROLLBAR_WIDTH - SCROLLBAR_GAP);
        }

        // 8. Disjoint footer controls
        int footerCtrlY = footerY + 3;
        int footerCtrlH = 15;
        Rect rowPrevButton = null;
        Rect rowNextButton = null;
        int footerRightLimit = px + panelW - 8;
        int footerRangeRightX = footerRightLimit;
        if (optionsOverflow) {
            rowNextButton = new Rect(px + panelW - 8 - 18, footerCtrlY, 18, footerCtrlH);
            rowPrevButton = new Rect(rowNextButton.x() - 20, footerCtrlY, 18, footerCtrlH);
            footerRangeRightX = rowPrevButton.x() - 4;
            footerRightLimit = footerRangeRightX;
        }

        Rect checkButton = null;
        if (hasCheck) {
            int maxCheckW = Math.max(0, footerRightLimit - innerX);
            if (maxCheckW >= 44) {
                int checkW = Math.min(maxCheckW, Math.max(76, checkLabelWidth + 14));
                checkButton = new Rect(innerX, footerCtrlY, checkW, footerCtrlH);
            }
        }
        int footerLeftX = checkButton != null ? checkButton.right() + 6 : innerX;
        int footerLeftMaxWidth = Math.max(0, footerRightLimit - footerLeftX);

        return new Layout(
                panel,
                headerBar,
                closeButton,
                titleMaxWidth,
                tabBar,
                tabPlan.tabScroll,
                tabPlan.maxTabScroll,
                tabPlan.prevButton,
                tabPlan.nextButton,
                tabPlan.tabs,
                speakerBox,
                speakerTextWidth,
                lineStep,
                speakerVisibleLines,
                speakerScroll,
                speakerMaxScroll,
                speakerOverflows,
                speakerScrollbar,
                speakerThumb,
                inputBox,
                backButton,
                optionsViewport,
                rowWidth,
                rowHeight,
                rowStep,
                visibleRowCapacity,
                rowScroll,
                maxRowScroll,
                optionsOverflow,
                optionsScrollbar,
                optionsThumb,
                footerBar,
                checkButton,
                rowPrevButton,
                rowNextButton,
                footerLeftX,
                footerLeftMaxWidth,
                footerRangeRightX);
    }

    private record TabStripPlan(
            int tabScroll,
            int maxTabScroll,
            @Nullable Rect prevButton,
            @Nullable Rect nextButton,
            List<TabPlacement> tabs) {
    }

    private static TabStripPlan planTabs(
            Rect tabBar, List<Integer> tabTextWidths, int selectedIdx, int requestedScroll) {
        int count = tabTextWidths == null ? 0 : tabTextWidths.size();
        if (count == 0) {
            return new TabStripPlan(0, 0, null, null, List.of());
        }
        int maxTabWidth = Math.max(44, Math.min(112, Math.max(44, (tabBar.width() - 36) / 2)));
        int selected = clamp(selectedIdx, 0, count - 1);
        int scroll = clamp(requestedScroll, 0, count - 1);
        if (selected < scroll) {
            scroll = selected;
        }

        // Pull scroll left if everything from (scroll - 1) to the end already fits cleanly.
        while (scroll > 0) {
            TabStripPlan probe = layoutTabsFrom(tabBar, tabTextWidths, maxTabWidth, scroll - 1);
            if (probe.nextButton == null) {
                scroll--;
            } else {
                break;
            }
        }

        // Advance scroll right until the active tab is visible.
        TabStripPlan plan = layoutTabsFrom(tabBar, tabTextWidths, maxTabWidth, scroll);
        while (scroll < selected && !containsTab(plan.tabs, selected)) {
            scroll++;
            plan = layoutTabsFrom(tabBar, tabTextWidths, maxTabWidth, scroll);
        }

        // Compute the highest useful scroll offset where the last tab becomes visible.
        int maxScroll = 0;
        for (int candidate = 0; candidate < count; candidate++) {
            TabStripPlan probe = layoutTabsFrom(tabBar, tabTextWidths, maxTabWidth, candidate);
            maxScroll = candidate;
            if (probe.nextButton == null) {
                break;
            }
        }
        if (scroll > maxScroll) {
            scroll = maxScroll;
            plan = layoutTabsFrom(tabBar, tabTextWidths, maxTabWidth, scroll);
        }
        return new TabStripPlan(scroll, maxScroll, plan.prevButton, plan.nextButton, plan.tabs);
    }

    private static TabStripPlan layoutTabsFrom(
            Rect tabBar, List<Integer> tabTextWidths, int maxTabWidth, int scroll) {
        int count = tabTextWidths.size();
        int left = tabBar.x();
        int right = tabBar.right();
        Rect prev = null;
        if (scroll > 0) {
            prev = new Rect(left, tabBar.y(), TAB_ARROW_WIDTH, tabBar.height());
            left += TAB_ARROW_WIDTH + TAB_ARROW_GAP;
        }
        int tx = left;
        boolean overflowed = false;
        List<TabPlacement> placed = new ArrayList<>();
        for (int i = scroll; i < count; i++) {
            int rawTextW = Math.max(8, tabTextWidths.get(i));
            int naturalW = rawTextW + 10;
            int reserveNext = (i < count - 1) ? (TAB_ARROW_WIDTH + TAB_ARROW_GAP) : 0;
            int maxAllowedHere = Math.max(24, (right - reserveNext) - tx);
            int tw = Math.min(maxTabWidth, naturalW);
            if (tx + tw + reserveNext > right && i > scroll) {
                overflowed = true;
                break;
            }
            if (tx + tw + reserveNext > right) {
                tw = Math.max(24, Math.min(tw, maxAllowedHere));
            }
            boolean truncated = rawTextW > (tw - 8);
            placed.add(new TabPlacement(i, new Rect(tx, tabBar.y(), tw, tabBar.height()), truncated));
            tx += tw + TAB_GAP;
        }
        Rect next = null;
        if (overflowed) {
            next = new Rect(right - TAB_ARROW_WIDTH, tabBar.y(), TAB_ARROW_WIDTH, tabBar.height());
        }
        return new TabStripPlan(scroll, scroll, prev, next, List.copyOf(placed));
    }

    private static boolean containsTab(List<TabPlacement> tabs, int index) {
        for (TabPlacement tab : tabs) {
            if (tab.index() == index) {
                return true;
            }
        }
        return false;
    }

    static Rect thumbRect(Rect track, int scroll, int visible, int total) {
        if (track == null || total <= visible || track.height() <= 0) {
            return track;
        }
        int thumbH = Math.max(10, Math.min(track.height(), (track.height() * visible) / Math.max(1, total)));
        int maxScroll = Math.max(1, total - visible);
        int travel = Math.max(0, track.height() - thumbH);
        int thumbY = track.y() + Math.round(travel * (clamp(scroll, 0, maxScroll) / (float) maxScroll));
        return new Rect(track.x(), thumbY, track.width(), thumbH);
    }

    /** Maps a dragged pointer Y coordinate on a scrollbar track back to a clamped scroll offset. */
    public static int scrollFromDragY(Rect track, Rect thumb, double mouseY, int anchorOffset, int maxScroll) {
        if (track == null || thumb == null || maxScroll <= 0) {
            return 0;
        }
        int travel = Math.max(1, track.height() - thumb.height());
        int desiredTop = clamp((int) Math.round(mouseY) - anchorOffset, track.y(), track.y() + travel);
        float ratio = (desiredTop - track.y()) / (float) travel;
        return clamp(Math.round(ratio * maxScroll), 0, maxScroll);
    }

    @Nullable
    private static Rect firstCollision(Rect candidate, List<Rect> occupied) {
        for (Rect rect : occupied) {
            if (candidate.intersects(rect)) {
                return rect;
            }
        }
        return null;
    }

    public static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
