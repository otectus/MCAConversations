package dev.otectus.mcaconversations.client.dialogue.cinematic;

import dev.otectus.mcaconversations.client.dialogue.DialogueChoiceLayout;
import dev.otectus.mcaconversations.client.dialogue.DialogueChoiceLayout.Rect;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure, scale-responsive geometry calculation for the CINEMATIC RPG dialogue screen.
 *
 * <p>Guarantees zero overlap between the upper-right parchment dialogue box,
 * lower charcoal category/options panel, and bottom dynamic keybind hints bar across resolutions,
 * aspect ratios, Minecraft GUI scales, and {@code dialogueScale} settings.
 */
public final class CinematicLayout {

    public record Layout(
            Rect dialogueBox,
            Rect dialogueBody,
            Rect portraitFrame,
            Rect nameplate,
            Rect speechTail,
            List<Rect> utilityButtons,
            Rect dialogueScrollbar,
            Rect lowerPanel,
            Rect categoryPane,
            int dividerX,
            Rect optionsHeader,
            Rect optionsViewport,
            Rect optionsScrollbar,
            boolean compactCategories,
            Rect hintsBar,
            Rect giftBanner,
            Rect notificationBanner) {
        public Layout {
            utilityButtons = List.copyOf(utilityButtons);
        }
    }

    private CinematicLayout() {
    }

    private static int dialogueWidth(int screenW, double scale, boolean portrait, int utilityCount) {
        int controls = Math.max(1, Math.min(6, utilityCount)) * 20;
        int headerWidth = 18 + (portrait ? 32 : 0) + 54 + 6 + controls;
        return Math.min(screenW - 12, Math.max(headerWidth,
                (int) Math.round(Math.min(390 * scale, screenW * 0.54D))));
    }

    static int textWidth(int screenW, double scale, boolean portrait, int utilityCount) {
        return dialogueWidth(screenW, clampScale(scale), portrait, utilityCount) - 33;
    }

    private static double clampScale(double scale) {
        return Double.isFinite(scale) ? Math.max(0.75D, Math.min(1.5D, scale)) : 1.0D;
    }

    public static Layout compute(
            int screenW,
            int screenH,
            int fontLineHeight,
            double dialogueScale,
            boolean showHints,
            boolean showPortrait,
            boolean hasBreadcrumb,
            int speakerNameWidth,
            int wrappedLines,
            int utilityCount) {
        int lineH = Math.max(8, fontLineHeight);
        double safeScale = clampScale(dialogueScale);
        int margin = screenW < 360 || screenH < 240 ? 6 : 12;

        // 1. Bottom hints bar reservation
        int hintsH = showHints ? Math.max(18, lineH + 9) : 0;
        int hintsGap = showHints ? 4 : 0;

        // 2. Main lower panel (charcoal + bronze/gold border)
        int maxLowerW = Math.max(220, screenW - margin * 2);
        int preferredLowerW = (int) Math.round(Math.min(680.0D * safeScale, screenW * 0.88D));
        int lowerW = Math.min(maxLowerW, Math.max(220, preferredLowerW));
        int lowerX = (screenW - lowerW) / 2;

        int maxLowerH = Math.max(76, screenH - margin * 2 - hintsH - hintsGap - 64);
        int preferredLowerH = (int) Math.round(Math.min(150.0D * safeScale, screenH * 0.36D));
        int lowerH = Math.min(maxLowerH, Math.max(80, preferredLowerH));
        int lowerY = Math.max(margin + 60, screenH - margin - hintsH - hintsGap - lowerH);

        Rect lowerPanel = new Rect(lowerX, lowerY, lowerW, lowerH);
        Rect hintsBar = showHints
                ? new Rect(Math.max(margin, (screenW - Math.min(lowerW, 560)) / 2),
                lowerY + lowerH + hintsGap, Math.min(lowerW, 560), hintsH)
                : null;

        // 3. Sidebar & options pane inside lowerPanel
        boolean compactCategories = lowerW < 310;
        int catW = compactCategories ? 32 : Math.max(96, Math.min(156, (int) Math.round(lowerW * 0.25D)));
        int innerPadX = 10;
        int innerPadY = 9;
        Rect categoryPane = new Rect(lowerX + innerPadX, lowerY + innerPadY, catW, Math.max(24, lowerH - innerPadY * 2));
        int dividerX = categoryPane.x() + categoryPane.width() + 6;
        int optX = dividerX + 7;
        int optRight = lowerX + lowerW - innerPadX;
        int scrollW = 10;
        int scrollGap = 4;
        int optViewportW = Math.max(48, optRight - optX - scrollW - scrollGap);

        Rect optionsHeader = hasBreadcrumb
                ? new Rect(optX, lowerY + innerPadY, optViewportW, lineH + 5)
                : null;
        int optTop = lowerY + innerPadY + (optionsHeader == null ? 0 : optionsHeader.height() + 3);
        int optH = Math.max(24, lowerY + lowerH - innerPadY - optTop);
        Rect optionsViewport = new Rect(optX, optTop, optViewportW, optH);
        Rect optionsScrollbar = new Rect(optRight - scrollW, optTop, scrollW, optH);

        int dlgTop = margin + (showPortrait ? 14 : 9);
        int dlgW = dialogueWidth(screenW, safeScale, showPortrait, utilityCount);
        int dlgX = screenW - margin - dlgW;

        // 5. Overlapping portrait frame, speaker nameplate, and utility buttons along top of dialogueBox
        int portraitSize = showPortrait ? Math.max(24, Math.min(34, lineH * 2 + 12)) : 0;
        Rect portraitFrame = showPortrait
                ? new Rect(dlgX + 8, Math.max(2, dlgTop - portraitSize / 2 - 2), portraitSize, portraitSize)
                : null;

        int btnCount = Math.max(1, Math.min(6, utilityCount));
        int btnSize = 20;
        int btnGap = 2;
        int utilTotalW = btnCount * btnSize + (btnCount - 1) * btnGap;
        int utilRight = dlgX + dlgW - 8;
        int utilStartX = utilRight - utilTotalW;
        int btnY = Math.max(2, dlgTop - btnSize / 2);
        List<Rect> utilityButtons = new ArrayList<>(btnCount);
        for (int i = 0; i < btnCount; i++) {
            utilityButtons.add(new Rect(utilStartX + i * (btnSize + btnGap), btnY, btnSize, btnSize));
        }

        int nameStartX = portraitFrame != null ? portraitFrame.x() + portraitFrame.width() - 2 : dlgX + 10;
        int maxNameW = Math.max(44, utilStartX - 6 - nameStartX);
        int nameW = Math.min(maxNameW, Math.max(54, Math.max(24, speakerNameWidth) + 18));
        int nameH = Math.max(16, lineH + 7);
        int nameY = Math.max(2, dlgTop - nameH / 2 - 1);
        Rect nameplate = new Rect(nameStartX, nameY, nameW, nameH);

        // 6. Dialogue reading body inside parchment box (clears overlapping portrait & nameplate cleanly)
        int topOverlapBottom = Math.max(
                nameplate.y() + nameplate.height() + 2,
                portraitFrame != null ? portraitFrame.y() + portraitFrame.height() + 1 : dlgTop + 8);
        int bodyTop = topOverlapBottom + 5;
        int lineStep = DialogueChoiceLayout.lineStep(lineH);
        int maxBodyH = Math.max(lineStep + 4, Math.min((int) Math.round(100 * safeScale), lowerY - 28 - bodyTop - 11));
        int bodyH = Math.max(lineStep + 4, Math.min(maxBodyH, Math.max(1, wrappedLines) * lineStep));
        int dlgH = bodyTop - dlgTop + bodyH + 11;
        Rect dialogueBox = new Rect(dlgX, dlgTop, dlgW, dlgH);
        int dlgScrollW = 6;
        Rect dialogueBody = new Rect(dlgX + 12, bodyTop, dlgW - 33, bodyH);
        Rect dialogueScrollbar = new Rect(dlgX + dlgW - 10 - dlgScrollW, bodyTop, dlgScrollW, bodyH);

        // 7. Speech pointer tail on lower-left of parchment box pointing toward villager
        // Six rows of overlap join the open paper throat seamlessly onto the parchment border.
        Rect speechTail = new Rect(dlgX + 8, dlgTop + dlgH - 6, 24, 18);

        // 8. Gift mode compact top banner + subtle toast notification strip
        int giftW = Math.min(screenW - margin * 2, Math.max(220, (int) Math.round(320 * safeScale)));
        Rect giftBanner = new Rect((screenW - giftW) / 2, margin, giftW, Math.max(28, lineH * 2 + 12));
        Rect notificationBanner = new Rect(lowerX, Math.max(margin, lowerY - Math.max(20, lineH + 8) - 4),
                lowerW, Math.max(20, lineH + 8));

        return new Layout(
                dialogueBox, dialogueBody, portraitFrame, nameplate, speechTail,
                utilityButtons, dialogueScrollbar, lowerPanel, categoryPane, dividerX,
                optionsHeader, optionsViewport, optionsScrollbar, compactCategories,
                hintsBar, giftBanner, notificationBanner);
    }
}
