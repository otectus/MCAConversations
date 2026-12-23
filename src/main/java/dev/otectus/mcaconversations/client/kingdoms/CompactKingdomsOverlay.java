package dev.otectus.mcaconversations.client.kingdoms;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.network.DynamicAudiencePageS2C;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.*;

/**
 * Compact "Kingdom affairs" button and in-place governance overlay for {@code RESPONSIVE} and
 * {@code MINIMAL} dialogue menu styles (0.6.0 §9.3).
 *
 * <p>Uses the exact same server-authoritative {@link DynamicAudiencePageS2C} choices, speaker line,
 * optional bounded text input, scrollable option & category lists, numeric shortcuts, and explicit
 * confirmation steps as the CINEMATIC sidebar.
 */
public final class CompactKingdomsOverlay {

    private boolean open;
    private int selectedCategoryIdx;
    private int tabScroll;
    private int rowScroll;
    private long lastSyncedRevision = -1L;
    private int focusedOptionIdx;
    private int btnX, btnY, btnW, btnH;
    private final List<int[]> catRects = new ArrayList<>();
    private final List<RowHit> rowHits = new ArrayList<>();
    private int totalVisibleRowCapacity = 6;
    private int lastTotalRows;
    private int[] backRect;
    private int[] closeRect;
    private int[] checkRect;
    private int[] tabPrevRect;
    private int[] tabNextRect;
    private int[] rowPrevRect;
    private int[] rowNextRect;

    private record RowHit(int x, int y, int w, int h, int absoluteIdx, DynamicAudiencePageS2C.OptionPayload option) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    public void reset() {
        open = false;
        selectedCategoryIdx = 0;
        tabScroll = 0;
        rowScroll = 0;
        lastSyncedRevision = -1L;
        focusedOptionIdx = 0;
        lastTotalRows = 0;
        catRects.clear();
        rowHits.clear();
        backRect = null;
        closeRect = null;
        checkRect = null;
        tabPrevRect = null;
        tabNextRect = null;
        rowPrevRect = null;
        rowNextRect = null;
    }

    public boolean isOpen() {
        return open;
    }

    public boolean mouseScrolled(double delta) {
        if (!open || lastTotalRows <= totalVisibleRowCapacity) {
            return false;
        }
        int step = delta < 0.0D ? 1 : -1;
        int maxScroll = Math.max(0, lastTotalRows - totalVisibleRowCapacity);
        rowScroll = Math.max(0, Math.min(maxScroll, rowScroll + step));
        return true;
    }

    public void render(GuiGraphics g, int screenW, int screenH, int mouseX, int mouseY, UUID villagerId) {
        if (!McaConversationsConfig.showKingdomsCategories() || villagerId == null) {
            open = false;
            return;
        }
        Optional<DynamicAudiencePageS2C> pageOpt = ClientDynamicAudienceState.pageFor(villagerId);
        if (pageOpt.isEmpty() || pageOpt.get().categories().isEmpty()) {
            open = false;
            return;
        }
        DynamicAudiencePageS2C page = pageOpt.get();
        Font font = Minecraft.getInstance().font;

        Component trigger = Component.translatable("gui.mcaconversations.kingdoms.compact_trigger");
        btnW = Math.max(96, font.width(trigger) + 16);
        btnH = 18;
        btnX = screenW - btnW - 10;
        btnY = 8;

        if (!open) {
            boolean hover = mouseX >= btnX && mouseX < btnX + btnW && mouseY >= btnY && mouseY < btnY + btnH;
            g.fill(btnX, btnY, btnX + btnW, btnY + btnH, hover ? 0xE03A2E20 : 0xD0241C14);
            g.renderOutline(btnX, btnY, btnW, btnH, hover ? 0xFFE6C260 : 0xFF8C7346);
            g.drawCenteredString(font, trigger, btnX + btnW / 2, btnY + 5, 0xFFF5E9D0);
            return;
        }

        List<DynamicAudiencePageS2C.CategoryPayload> cats = page.categories();
        if (page.pageRevision() != lastSyncedRevision) {
            lastSyncedRevision = page.pageRevision();
            rowScroll = 0;
            focusedOptionIdx = 0;
            for (int i = 0; i < cats.size(); i++) {
                if (cats.get(i).id().equals(page.activeCategoryId())) {
                    selectedCategoryIdx = i;
                    break;
                }
            }
        }
        if (selectedCategoryIdx >= cats.size()) selectedCategoryIdx = 0;
        if (selectedCategoryIdx < tabScroll) tabScroll = selectedCategoryIdx;
        DynamicAudiencePageS2C.CategoryPayload activeCat = cats.get(selectedCategoryIdx);

        int panelW = Math.min(360, screenW - 20);
        int panelH = Math.min(256, screenH - 24);
        int px = (screenW - panelW) / 2;
        int py = (screenH - panelH) / 2;

        g.fill(px, py, px + panelW, py + panelH, 0xEC1B1612);
        g.renderOutline(px, py, panelW, panelH, 0xFFD2AD5B);

        // Header + close
        String scope = page.handoffPrefill().getOrDefault("_scope", "").trim();
        Component hdrTitle = scope.isEmpty()
                ? trigger
                : Component.empty().append(trigger).append(" \u2014 ").append(Component.literal(scope));
        g.drawString(font, font.plainSubstrByWidth(hdrTitle.getString(), panelW - 32), px + 8, py + 6, 0xFFF0D58C, false);
        int cx = px + panelW - 18, cy = py + 4;
        closeRect = new int[]{cx, cy, 14, 14};
        g.fill(cx, cy, cx + 14, cy + 14, 0xAA552222);
        g.drawCenteredString(font, "X", cx + 7, cy + 3, 0xFFFFFFFF);

        // Scrollable category tab strip
        catRects.clear();
        tabPrevRect = null;
        tabNextRect = null;
        int ty = py + 22;
        int tabLeft = px + 6;
        int tabRight = px + panelW - 6;
        if (tabScroll > 0) {
            tabPrevRect = new int[]{tabLeft, ty, 14, 15};
            g.fill(tabLeft, ty, tabLeft + 14, ty + 15, 0xCC3A3024);
            g.drawCenteredString(font, "<", tabLeft + 7, ty + 4, 0xFFF0D58C);
            tabLeft += 17;
        }
        int tx = tabLeft;
        boolean overflowedTabs = false;
        for (int i = tabScroll; i < cats.size(); i++) {
            String key = KingdomsCinematicExtension.titleKeyForCategory(cats.get(i).id(), cats.get(i).titleKey());
            String title = Component.translatable(key).getString();
            int tw = Math.min(92, font.width(title) + 10);
            int reserveNext = (i < cats.size() - 1) ? 17 : 0;
            if (tx + tw + reserveNext > tabRight && i > tabScroll) {
                overflowedTabs = true;
                break;
            }
            boolean active = i == selectedCategoryIdx;
            g.fill(tx, ty, tx + tw, ty + 15, active ? 0xEE5C4626 : 0xBB2C241C);
            g.renderOutline(tx, ty, tw, 15, active ? 0xFFF0D58C : 0xFF6B5839);
            g.drawString(font, font.plainSubstrByWidth(title, tw - 6), tx + 3, ty + 4, active ? 0xFFFFF4D6 : 0xFFCCC0A8, false);
            catRects.add(new int[]{tx, ty, tw, 15, i});
            tx += tw + 3;
        }
        if (overflowedTabs) {
            tabNextRect = new int[]{tabRight - 14, ty, 14, 15};
            g.fill(tabNextRect[0], ty, tabNextRect[0] + 14, ty + 15, 0xCC3A3024);
            g.drawCenteredString(font, ">", tabNextRect[0] + 7, ty + 4, 0xFFF0D58C);
        }

        // Speaker line + optional status line
        int curY = ty + 20;
        String prompt = page.speakerLine();
        if (!page.statusLine().isBlank()) {
            prompt = prompt.isBlank() ? page.statusLine() : prompt + " — " + page.statusLine();
        }
        List<FormattedCharSequence> lines = font.split(Component.literal(prompt), panelW - 16);
        int maxPromptLines = Math.min(lines.size(), 3);
        for (int i = 0; i < maxPromptLines; i++) {
            g.drawString(font, lines.get(i), px + 8, curY, 0xFFEFE4CC, false);
            curY += font.lineHeight + 1;
        }
        if (page.acceptsInput()) {
            String hint = page.inputHint().isBlank() ? "Input" : page.inputHint();
            String buf = ClientDynamicAudienceState.inputBuffer();
            String prefix = "[" + hint + ": ";
            int availForBuf = Math.max(24, (panelW - 16) - font.width(prefix) - font.width("]"));
            String shownBuf = buf.isEmpty() ? "..." : tailFit(font, buf, availForBuf);
            g.drawString(font, prefix + shownBuf + "]", px + 8, curY + 1, 0xFFD9C382, false);
            curY += font.lineHeight + 3;
        }
        curY += 3;

        // Back button if nested
        backRect = null;
        if (page.canBack() && page.backChoiceHandle() != null) {
            backRect = new int[]{px + 8, curY, 64, 15};
            g.fill(backRect[0], backRect[1], backRect[0] + backRect[2], backRect[1] + backRect[3], 0xCC3A3024);
            g.drawCenteredString(font, Component.translatable("gui.mcaconversations.utility.back"),
                    backRect[0] + 32, backRect[1] + 4, 0xFFEEE2C8);
            curY += 18;
        }

        // Scrollable option rows
        rowHits.clear();
        rowPrevRect = null;
        rowNextRect = null;
        List<DynamicAudiencePageS2C.OptionPayload> opts = activeCat.options();
        lastTotalRows = opts.size();
        int availableHeight = (py + panelH - 22) - curY;
        totalVisibleRowCapacity = Math.max(1, availableHeight / 18);
        if (focusedOptionIdx >= opts.size()) focusedOptionIdx = Math.max(0, opts.size() - 1);
        int maxRowScroll = Math.max(0, opts.size() - totalVisibleRowCapacity);
        rowScroll = Math.max(0, Math.min(maxRowScroll, rowScroll));
        if (focusedOptionIdx < rowScroll) rowScroll = focusedOptionIdx;
        if (focusedOptionIdx >= rowScroll + totalVisibleRowCapacity) {
            rowScroll = Math.min(maxRowScroll, focusedOptionIdx - totalVisibleRowCapacity + 1);
        }

        int endIdx = Math.min(opts.size(), rowScroll + totalVisibleRowCapacity);
        String hoveredDisabledReason = "";
        for (int i = rowScroll; i < endIdx; i++) {
            DynamicAudiencePageS2C.OptionPayload opt = opts.get(i);
            int rx = px + 8, rw = panelW - 16, rh = 16;
            boolean hovered = mouseX >= rx && mouseX < rx + rw && mouseY >= curY && mouseY < curY + rh;
            int bg = !opt.enabled() ? 0xAA23201E
                    : (opt.requiresConfirmation() ? (hovered || i == focusedOptionIdx ? 0xEE6E4C1B : 0xDD4D3614)
                    : (hovered || i == focusedOptionIdx ? 0xEE463826 : 0xCC2A221A));
            g.fill(rx, curY, rx + rw, curY + rh, bg);
            g.renderOutline(rx, curY, rw, rh, opt.requiresConfirmation() ? 0xFFE6BD53 : 0xFF705D3F);
            String label = (i + 1) + ". " + opt.label();
            g.drawString(font, font.plainSubstrByWidth(label, rw - 8), rx + 4, curY + 4,
                    opt.enabled() ? 0xFFF5EBD6 : 0xFF8C8478, false);
            if (!opt.enabled() && (hovered || i == focusedOptionIdx) && !opt.disabledReason().isBlank()) {
                hoveredDisabledReason = opt.disabledReason();
            }
            rowHits.add(new RowHit(rx, curY, rw, rh, i, opt));
            curY += 18;
        }

        // Footer: Check button / disabled reason + row scroll buttons when > capacity
        int footerY = py + panelH - 19;
        checkRect = null;
        if (page.checkOperationId() != null) {
            checkRect = new int[]{px + 8, footerY, 100, 15};
            g.fill(checkRect[0], checkRect[1], checkRect[0] + checkRect[2], checkRect[1] + checkRect[3], 0xCC2C3A32);
            g.drawCenteredString(font, Component.translatable("gui.mcaconversations.kingdoms.check_status"),
                    checkRect[0] + 50, checkRect[1] + 4, 0xFFCDEBD6);
        } else if (!hoveredDisabledReason.isBlank()) {
            int maxNoteW = panelW - 60;
            g.drawString(font, font.plainSubstrByWidth(hoveredDisabledReason, Math.max(40, maxNoteW)),
                    px + 8, footerY + 4, 0xFFD99A88, false);
        }
        if (opts.size() > totalVisibleRowCapacity) {
            int rightX = px + panelW - 8;
            rowNextRect = new int[]{rightX - 18, footerY, 18, 15};
            rowPrevRect = new int[]{rightX - 40, footerY, 18, 15};
            g.fill(rowPrevRect[0], footerY, rowPrevRect[0] + 18, footerY + 15, rowScroll > 0 ? 0xCC3A3024 : 0x66221C16);
            g.drawCenteredString(font, "^", rowPrevRect[0] + 9, footerY + 4, rowScroll > 0 ? 0xFFF0D58C : 0xFF666058);
            g.fill(rowNextRect[0], footerY, rowNextRect[0] + 18, footerY + 15, rowScroll < maxRowScroll ? 0xCC3A3024 : 0x66221C16);
            g.drawCenteredString(font, "v", rowNextRect[0] + 9, footerY + 4, rowScroll < maxRowScroll ? 0xFFF0D58C : 0xFF666058);
        }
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

    public boolean mouseClicked(double mouseX, double mouseY, UUID villagerId) {
        if (villagerId == null || !ClientDynamicAudienceState.hasActivePageFor(villagerId)) {
            return false;
        }
        if (!open) {
            if (mouseX >= btnX && mouseX < btnX + btnW && mouseY >= btnY && mouseY < btnY + btnH) {
                open = true;
                return true;
            }
            return false;
        }
        if (hit(closeRect, mouseX, mouseY)) {
            open = false;
            ClientDynamicAudienceState.clearInput();
            return true;
        }
        if (hit(tabPrevRect, mouseX, mouseY)) {
            tabScroll = Math.max(0, tabScroll - 1);
            return true;
        }
        if (hit(tabNextRect, mouseX, mouseY)) {
            tabScroll++;
            return true;
        }
        if (hit(rowPrevRect, mouseX, mouseY)) {
            rowScroll = Math.max(0, rowScroll - 1);
            return true;
        }
        if (hit(rowNextRect, mouseX, mouseY)) {
            rowScroll = Math.min(Math.max(0, lastTotalRows - totalVisibleRowCapacity), rowScroll + 1);
            return true;
        }
        for (int[] cr : catRects) {
            if (mouseX >= cr[0] && mouseX < cr[0] + cr[2] && mouseY >= cr[1] && mouseY < cr[1] + cr[3]) {
                switchCategoryIndex(villagerId, cr[4]);
                return true;
            }
        }
        Optional<DynamicAudiencePageS2C> pageOpt = ClientDynamicAudienceState.pageFor(villagerId);
        if (pageOpt.isEmpty()) {
            open = false;
            return true;
        }
        DynamicAudiencePageS2C page = pageOpt.get();
        if (backRect != null && hit(backRect, mouseX, mouseY) && page.backChoiceHandle() != null) {
            ClientDynamicAudienceState.selectChoice(villagerId, page.backChoiceHandle());
            return true;
        }
        if (checkRect != null && hit(checkRect, mouseX, mouseY) && page.checkOperationId() != null) {
            ClientDynamicAudienceState.requestCheck(villagerId, page.checkOperationId());
            return true;
        }
        for (RowHit rh : rowHits) {
            if (rh.contains(mouseX, mouseY)) {
                focusedOptionIdx = rh.absoluteIdx();
                invokeOption(rh.option(), villagerId);
                return true;
            }
        }
        return true;
    }

    public boolean keyPressed(int keyCode, UUID villagerId) {
        if (!open) return false;
        Optional<DynamicAudiencePageS2C> pageOpt = ClientDynamicAudienceState.pageFor(villagerId);
        if (pageOpt.isEmpty()) {
            open = false;
            return false;
        }
        DynamicAudiencePageS2C page = pageOpt.get();
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            open = false;
            ClientDynamicAudienceState.clearInput();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_BACKSPACE) {
            if (!ClientDynamicAudienceState.inputBuffer().isEmpty()) {
                ClientDynamicAudienceState.backspaceInput();
                return true;
            }
            if (page.canBack() && page.backChoiceHandle() != null) {
                ClientDynamicAudienceState.selectChoice(villagerId, page.backChoiceHandle());
                return true;
            }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT || keyCode == GLFW.GLFW_KEY_TAB) {
            int count = page.categories().size();
            if (count > 1) {
                int delta = keyCode == GLFW.GLFW_KEY_LEFT ? -1 : 1;
                switchCategoryIndex(villagerId, Math.floorMod(selectedCategoryIdx + delta, count));
            }
            return true;
        }
        List<DynamicAudiencePageS2C.OptionPayload> opts = selectedCategoryIdx < page.categories().size()
                ? page.categories().get(selectedCategoryIdx).options() : List.of();
        if (keyCode == GLFW.GLFW_KEY_UP && !opts.isEmpty()) {
            focusedOptionIdx = Math.max(0, focusedOptionIdx - 1);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_DOWN && !opts.isEmpty()) {
            focusedOptionIdx = Math.min(opts.size() - 1, focusedOptionIdx + 1);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            if (page.acceptsInput() && !ClientDynamicAudienceState.inputBuffer().isEmpty()) {
                // Target the focused option if it accepts input, else the first enabled acceptsInput option.
                if (focusedOptionIdx >= 0 && focusedOptionIdx < opts.size()
                        && opts.get(focusedOptionIdx).acceptsInput() && opts.get(focusedOptionIdx).enabled()) {
                    invokeOption(opts.get(focusedOptionIdx), villagerId);
                    return true;
                }
                for (var opt : opts) {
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
        // Numeric 1-9 shortcuts when NOT actively typing into an input field.
        boolean typingInput = page.acceptsInput() && !ClientDynamicAudienceState.inputBuffer().isEmpty();
        if (!typingInput && keyCode >= GLFW.GLFW_KEY_1 && keyCode <= GLFW.GLFW_KEY_9) {
            int idx = keyCode - GLFW.GLFW_KEY_1;
            if (!page.acceptsInput() && idx >= 0 && idx < opts.size()) {
                focusedOptionIdx = idx;
                invokeOption(opts.get(idx), villagerId);
                return true;
            }
        }
        // When acceptsInput is active, let printable characters reach charTyped cleanly.
        return !page.acceptsInput();
    }

    public boolean charTyped(char codePoint, UUID villagerId) {
        if (!open || villagerId == null || Character.isISOControl(codePoint)) return false;
        Optional<DynamicAudiencePageS2C> pageOpt = ClientDynamicAudienceState.pageFor(villagerId);
        if (pageOpt.isPresent() && pageOpt.get().acceptsInput()) {
            ClientDynamicAudienceState.appendInputChar(codePoint);
            return true;
        }
        return false;
    }

    private void switchCategoryIndex(UUID villagerId, int index) {
        selectedCategoryIdx = index;
        focusedOptionIdx = 0;
        rowScroll = 0;
        ClientDynamicAudienceState.clearInput();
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
        if (!opt.handoffTarget().isBlank()) {
            ClientDynamicAudienceState.openKingdomsSpecialist(
                    opt.handoffTarget(), opt.handoffTaskId(), opt.handoffPrefill(), villagerId);
        } else {
            ClientDynamicAudienceState.selectChoice(villagerId, opt.choiceHandle(), opt.label());
        }
    }

    private static boolean hit(int[] r, double mx, double my) {
        return r != null && mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
    }
}
