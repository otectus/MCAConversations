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
 * optional bounded text input, and explicit confirmation steps as the CINEMATIC sidebar.
 */
public final class CompactKingdomsOverlay {

    private boolean open;
    private int selectedCategoryIdx;
    private long lastSyncedRevision = -1L;
    private int focusedOptionIdx;
    private int btnX, btnY, btnW, btnH;
    private final List<int[]> catRects = new ArrayList<>();
    private final List<RowHit> rowHits = new ArrayList<>();
    private int[] backRect;
    private int[] closeRect;
    private int[] checkRect;

    private record RowHit(int x, int y, int w, int h, DynamicAudiencePageS2C.OptionPayload option) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    public void reset() {
        open = false;
        selectedCategoryIdx = 0;
        lastSyncedRevision = -1L;
        focusedOptionIdx = 0;
        catRects.clear();
        rowHits.clear();
        backRect = null;
        closeRect = null;
        checkRect = null;
    }

    public boolean isOpen() {
        return open;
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

        // Compact top-right trigger button when closed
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

        // Open compact card centered near top-middle
        List<DynamicAudiencePageS2C.CategoryPayload> cats = page.categories();
        if (page.pageRevision() != lastSyncedRevision) {
            lastSyncedRevision = page.pageRevision();
            for (int i = 0; i < cats.size(); i++) {
                if (cats.get(i).id().equals(page.activeCategoryId())) {
                    selectedCategoryIdx = i;
                    break;
                }
            }
        }
        if (selectedCategoryIdx >= cats.size()) selectedCategoryIdx = 0;
        DynamicAudiencePageS2C.CategoryPayload activeCat = cats.get(selectedCategoryIdx);

        int panelW = Math.min(340, screenW - 24);
        int panelH = Math.min(240, screenH - 28);
        int px = (screenW - panelW) / 2;
        int py = (screenH - panelH) / 2;

        g.fill(px, py, px + panelW, py + panelH, 0xEC1B1612);
        g.renderOutline(px, py, panelW, panelH, 0xFFD2AD5B);

        // Header + close
        g.drawString(font, trigger, px + 8, py + 6, 0xFFF0D58C, false);
        int cx = px + panelW - 18, cy = py + 4;
        closeRect = new int[]{cx, cy, 14, 14};
        g.fill(cx, cy, cx + 14, cy + 14, 0xAA552222);
        g.drawCenteredString(font, "X", cx + 7, cy + 3, 0xFFFFFFFF);

        // Category tab strip
        catRects.clear();
        int tx = px + 6;
        int ty = py + 22;
        for (int i = 0; i < cats.size(); i++) {
            String title = Component.translatable(cats.get(i).titleKey()).getString();
            int tw = Math.min(92, font.width(title) + 10);
            if (tx + tw > px + panelW - 6) break;
            boolean active = i == selectedCategoryIdx;
            g.fill(tx, ty, tx + tw, ty + 15, active ? 0xEE5C4626 : 0xBB2C241C);
            g.renderOutline(tx, ty, tw, 15, active ? 0xFFF0D58C : 0xFF6B5839);
            g.drawString(font, font.plainSubstrByWidth(title, tw - 6), tx + 3, ty + 4, active ? 0xFFFFF4D6 : 0xFFCCC0A8, false);
            catRects.add(new int[]{tx, ty, tw, 15, i});
            tx += tw + 3;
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
            String note = "[" + (page.inputHint().isBlank() ? "Note" : page.inputHint()) + ": "
                    + (ClientDynamicAudienceState.inputBuffer().isEmpty() ? "..." : ClientDynamicAudienceState.inputBuffer()) + "]";
            g.drawString(font, font.plainSubstrByWidth(note, panelW - 16), px + 8, curY + 1, 0xFFD9C382, false);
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

        // Option rows
        rowHits.clear();
        List<DynamicAudiencePageS2C.OptionPayload> opts = activeCat.options();
        if (focusedOptionIdx >= opts.size()) focusedOptionIdx = Math.max(0, opts.size() - 1);
        for (int i = 0; i < opts.size(); i++) {
            if (curY + 18 > py + panelH - 22) break;
            DynamicAudiencePageS2C.OptionPayload opt = opts.get(i);
            int rx = px + 8, rw = panelW - 16, rh = 16;
            boolean hovered = mouseX >= rx && mouseX < rx + rw && mouseY >= curY && mouseY < curY + rh;
            int bg = !opt.enabled() ? 0xAA23201E
                    : (opt.requiresConfirmation() ? (hovered ? 0xEE6E4C1B : 0xDD4D3614)
                    : (hovered || i == focusedOptionIdx ? 0xEE463826 : 0xCC2A221A));
            g.fill(rx, curY, rx + rw, curY + rh, bg);
            g.renderOutline(rx, curY, rw, rh, opt.requiresConfirmation() ? 0xFFE6BD53 : 0xFF705D3F);
            String label = (i + 1) + ". " + opt.label();
            g.drawString(font, font.plainSubstrByWidth(label, rw - 8), rx + 4, curY + 4,
                    opt.enabled() ? 0xFFF5EBD6 : 0xFF8C8478, false);
            rowHits.add(new RowHit(rx, curY, rw, rh, opt));
            curY += 18;
        }

        // Check button if an operation receipt exists
        checkRect = null;
        if (page.checkOperationId() != null) {
            checkRect = new int[]{px + 8, py + panelH - 19, 100, 15};
            g.fill(checkRect[0], checkRect[1], checkRect[0] + checkRect[2], checkRect[1] + checkRect[3], 0xCC2C3A32);
            g.drawCenteredString(font, Component.translatable("gui.mcaconversations.kingdoms.check_status"),
                    checkRect[0] + 50, checkRect[1] + 4, 0xFFCDEBD6);
        }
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
        for (int[] cr : catRects) {
            if (mouseX >= cr[0] && mouseX < cr[0] + cr[2] && mouseY >= cr[1] && mouseY < cr[1] + cr[3]) {
                selectedCategoryIdx = cr[4];
                focusedOptionIdx = 0;
                ClientDynamicAudienceState.pageFor(villagerId).ifPresent(p -> {
                    if (cr[4] >= 0 && cr[4] < p.categories().size()) {
                        String cid = p.categories().get(cr[4]).id();
                        if (!cid.equals(p.activeCategoryId())) {
                            ClientDynamicAudienceState.switchCategory(villagerId, cid);
                        }
                    }
                });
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
                if (!rh.option().enabled()) return true;
                if (!rh.option().handoffTarget().isBlank()) {
                    ClientDynamicAudienceState.openKingdomsSpecialist(
                            rh.option().handoffTarget(), rh.option().handoffTaskId(),
                            rh.option().handoffPrefill(), villagerId);
                } else {
                    ClientDynamicAudienceState.selectChoice(villagerId, rh.option().choiceHandle());
                }
                return true;
            }
        }
        return true;
    }

    public boolean keyPressed(int keyCode, UUID villagerId) {
        if (!open) return false;
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            open = false;
            ClientDynamicAudienceState.clearInput();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_BACKSPACE && !ClientDynamicAudienceState.inputBuffer().isEmpty()) {
            ClientDynamicAudienceState.backspaceInput();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_UP && !rowHits.isEmpty()) {
            focusedOptionIdx = Math.max(0, focusedOptionIdx - 1);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_DOWN && !rowHits.isEmpty()) {
            focusedOptionIdx = Math.min(rowHits.size() - 1, focusedOptionIdx + 1);
            return true;
        }
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)
                && focusedOptionIdx >= 0 && focusedOptionIdx < rowHits.size()) {
            var opt = rowHits.get(focusedOptionIdx).option();
            if (opt.enabled()) {
                if (!opt.handoffTarget().isBlank()) {
                    ClientDynamicAudienceState.openKingdomsSpecialist(
                            opt.handoffTarget(), opt.handoffTaskId(), opt.handoffPrefill(), villagerId);
                } else {
                    ClientDynamicAudienceState.selectChoice(villagerId, opt.choiceHandle());
                }
            }
            return true;
        }
        return true;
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

    private static boolean hit(int[] r, double mx, double my) {
        return r != null && mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
    }
}
