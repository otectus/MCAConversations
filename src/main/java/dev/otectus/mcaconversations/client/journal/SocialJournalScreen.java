package dev.otectus.mcaconversations.client.journal;

import dev.otectus.mcaconversations.UiSymbols;
import dev.otectus.mcaconversations.client.ClientSocialSink;
import dev.otectus.mcaconversations.client.dialogue.DialogueChoiceLayout;
import dev.otectus.mcaconversations.client.dialogue.DialogueChoiceLayout.Rect;
import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicLabelResolver;
import dev.otectus.mcaconversations.client.dialogue.DialogueUiSounds;
import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicNineSlice;
import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicPalette;
import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicTextures;
import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicTextures.Icon;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import dev.otectus.mcaconversations.network.SocialJournalActionC2SPacket;
import dev.otectus.mcaconversations.network.SocialJournalSyncS2CPacket;
import dev.otectus.mcaconversations.network.SocialRunecraftSyncS2CPacket;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * CINEMATIC two-pane RPG Social Journal presenting disclosed relationships, open invitations,
 * correspondence, public standing, and return summaries without exposing hidden numeric meters.
 */
public final class SocialJournalScreen extends Screen {

    private static final int TAB_PEOPLE = 0;
    private static final int TAB_INVITES = 1;
    private static final int TAB_LETTERS = 2;
    private static final int TAB_STANDING = 3;
    private static final int TAB_SUMMARY = 4;
    private static final int TAB_COUNT = 5;

    private record MasterItem(
            int index,
            Icon icon,
            String title,
            String subtitle,
            boolean unreadPip) {
    }

    private record PlacedRect<T>(Rect rect, T value) {
    }

    private record ActionSpec(
            Icon icon,
            Component label,
            Runnable onClick) {
    }

    private record DetailParagraph(
            List<FormattedCharSequence> lines,
            int color,
            int spacingAfter) {
    }

    private int activeTab;
    private int selectedIndex;
    @Nullable
    private UUID selectedPersonId;
    @Nullable
    private UUID selectedInviteId;
    @Nullable
    private UUID selectedLetterId;
    private int listScroll;
    private int detailScroll;
    private int listDocHeight;
    private int detailDocHeight;
    private static final long SYNC_TIMEOUT_MS = 4_000L;

    private final Set<UUID> markedReadLetterIds = new HashSet<>();

    // Transient frame hit-test geometry
    @Nullable
    private Rect closeButtonRect;
    @Nullable
    private Rect lastListViewport;
    @Nullable
    private Rect lastDetailViewport;
    private final List<PlacedRect<Integer>> placedTabs = new ArrayList<>(TAB_COUNT);
    private final List<PlacedRect<Integer>> placedListRows = new ArrayList<>();
    private final List<PlacedRect<ActionSpec>> placedActions = new ArrayList<>();
    @Nullable
    private Component pendingTooltip;

    public SocialJournalScreen(int initialTab) {
        super(Component.translatable("mcaconversations.journal.title"));
        this.activeTab = Math.max(0, Math.min(TAB_COUNT - 1, initialTab));
        this.selectedIndex = 0;
    }

    @Override
    protected void init() {
        clearWidgets();
        clampSelectedIndex();
        markSelectedLetterReadIfNeeded();
    }

    public void refreshFromSync() {
        restoreAnchoredSelection();
        clampSelectedIndex();
        captureAnchoredSelection();
        markSelectedLetterReadIfNeeded();
    }

    private void restoreAnchoredSelection() {
        SocialJournalSyncS2CPacket sync = ClientSocialSink.latestSync().orElse(null);
        if (sync == null) {
            return;
        }
        if (activeTab == TAB_PEOPLE && selectedPersonId != null) {
            for (int i = 0; i < sync.notes().size(); i++) {
                if (selectedPersonId.equals(sync.notes().get(i).villagerId())) {
                    selectedIndex = i;
                    return;
                }
            }
        } else if (activeTab == TAB_INVITES && selectedInviteId != null) {
            for (int i = 0; i < sync.invitations().size(); i++) {
                if (selectedInviteId.equals(sync.invitations().get(i).invitationId())) {
                    selectedIndex = i;
                    return;
                }
            }
        } else if (activeTab == TAB_LETTERS && selectedLetterId != null) {
            for (int i = 0; i < sync.letters().size(); i++) {
                if (selectedLetterId.equals(sync.letters().get(i).letterId())) {
                    selectedIndex = i;
                    return;
                }
            }
        }
    }

    private void captureAnchoredSelection() {
        SocialJournalSyncS2CPacket sync = ClientSocialSink.latestSync().orElse(null);
        if (sync == null) {
            return;
        }
        if (activeTab == TAB_PEOPLE) {
            selectedPersonId = sync.notes().isEmpty() ? null
                    : sync.notes().get(Math.min(selectedIndex, sync.notes().size() - 1)).villagerId();
        } else if (activeTab == TAB_INVITES) {
            selectedInviteId = sync.invitations().isEmpty() ? null
                    : sync.invitations().get(Math.min(selectedIndex, sync.invitations().size() - 1)).invitationId();
        } else if (activeTab == TAB_LETTERS) {
            selectedLetterId = sync.letters().isEmpty() ? null
                    : sync.letters().get(Math.min(selectedIndex, sync.letters().size() - 1)).letterId();
        }
    }

    private void clampSelectedIndex() {
        int count = currentEntryCount();
        if (count <= 0) {
            selectedIndex = 0;
        } else {
            selectedIndex = Math.max(0, Math.min(count - 1, selectedIndex));
        }
    }

    private int currentEntryCount() {
        SocialJournalSyncS2CPacket sync = ClientSocialSink.latestSync().orElse(null);
        SocialRunecraftSyncS2CPacket rSync = ClientSocialSink.latestRunecraftSync().orElse(null);
        return switch (activeTab) {
            case TAB_PEOPLE -> sync == null ? 0 : sync.notes().size();
            case TAB_INVITES -> sync == null ? 0 : sync.invitations().size();
            case TAB_LETTERS -> sync == null ? 0 : sync.letters().size();
            case TAB_STANDING -> rSync == null ? 0 : rSync.standingEntries().size();
            default -> rSync == null ? 0 : rSync.returnCards().size();
        };
    }

    private void switchTab(int tab) {
        int clamped = Math.max(0, Math.min(TAB_COUNT - 1, tab));
        if (this.activeTab == clamped) {
            return;
        }
        this.activeTab = clamped;
        this.selectedIndex = 0;
        this.listScroll = 0;
        this.detailScroll = 0;
        DialogueUiSounds.focus();
        markSelectedLetterReadIfNeeded();
    }

    private void selectEntry(int index) {
        int count = currentEntryCount();
        if (count <= 0) {
            this.selectedIndex = 0;
            return;
        }
        int clamped = Math.max(0, Math.min(count - 1, index));
        if (clamped != this.selectedIndex) {
            this.selectedIndex = clamped;
            captureAnchoredSelection();
            this.detailScroll = 0;
            ensureSelectionVisible();
            DialogueUiSounds.focus();
            markSelectedLetterReadIfNeeded();
        }
    }

    private void moveSelection(int delta) {
        int count = currentEntryCount();
        if (count > 0) {
            selectedIndex = Math.floorMod(selectedIndex + delta, count);
            captureAnchoredSelection();
            detailScroll = 0;
            ensureSelectionVisible();
            DialogueUiSounds.focus();
            markSelectedLetterReadIfNeeded();
        }
    }

    private void ensureSelectionVisible() {
        if (lastListViewport == null) {
            return;
        }
        int rowStride = 28; // 25px row + 3px gap
        int topY = selectedIndex * rowStride;
        int bottomY = topY + 25;
        if (topY < listScroll) {
            listScroll = topY;
        } else if (bottomY > listScroll + lastListViewport.height()) {
            listScroll = Math.max(0, bottomY - lastListViewport.height());
        }
    }

    private void markSelectedLetterReadIfNeeded() {
        if (activeTab != TAB_LETTERS) {
            return;
        }
        SocialJournalSyncS2CPacket sync = ClientSocialSink.latestSync().orElse(null);
        if (sync == null || sync.letters().isEmpty()) {
            return;
        }
        SocialJournalSyncS2CPacket.LetterEntry letter = sync.letters()
                .get(Math.min(selectedIndex, sync.letters().size() - 1));
        if (!letter.read() && markedReadLetterIds.add(letter.letterId())) {
            ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                    SocialJournalActionC2SPacket.Action.LETTER_MARK_READ,
                    Optional.of(letter.letterId()), ""));
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_LEFT) {
            moveSelection(-1);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_DOWN || keyCode == GLFW.GLFW_KEY_RIGHT) {
            moveSelection(1);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_1) {
            switchTab(TAB_PEOPLE);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_2) {
            switchTab(TAB_INVITES);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_3) {
            switchTab(TAB_LETTERS);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_4) {
            switchTab(TAB_STANDING);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_5) {
            switchTab(TAB_SUMMARY);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        if (closeButtonRect != null && closeButtonRect.contains(mouseX, mouseY)) {
            DialogueUiSounds.page();
            onClose();
            return true;
        }
        for (PlacedRect<Integer> tab : placedTabs) {
            if (tab.rect().contains(mouseX, mouseY)) {
                switchTab(tab.value());
                return true;
            }
        }
        for (PlacedRect<Integer> row : placedListRows) {
            if (row.rect().contains(mouseX, mouseY)) {
                selectEntry(row.value());
                return true;
            }
        }
        for (PlacedRect<ActionSpec> act : placedActions) {
            if (act.rect().contains(mouseX, mouseY)) {
                DialogueUiSounds.page();
                act.value().onClick().run();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        int step = (delta < 0.0D ? 1 : -1) * 18;
        if (lastDetailViewport != null && lastDetailViewport.contains(mouseX, mouseY)) {
            int maxDetail = Math.max(0, detailDocHeight - lastDetailViewport.height());
            detailScroll = Math.max(0, Math.min(maxDetail, detailScroll + step));
            return true;
        }
        if (lastListViewport != null && lastListViewport.contains(mouseX, mouseY)) {
            int maxList = Math.max(0, listDocHeight - lastListViewport.height());
            listScroll = Math.max(0, Math.min(maxList, listScroll + step));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);

        placedTabs.clear();
        placedListRows.clear();
        placedActions.clear();
        pendingTooltip = null;
        clampSelectedIndex();

        int panelW = Math.max(280, Math.min(520, this.width - 24));
        int hintsReserve = 26;
        int panelH = Math.max(186, Math.min(286, this.height - 20 - hintsReserve));
        int left = (this.width - panelW) / 2;
        int top = Math.max(14, (this.height - hintsReserve - panelH) / 2);

        // Outer charcoal RPG frame
        CinematicNineSlice.blitNineSlice(graphics, CinematicTextures.PANEL_CHARCOAL, 48, 48, 12,
                left, top, panelW, panelH, 1.0F);

        // Centered overlapping header plaque + Close button
        drawHeaderPlaque(graphics, left, top, panelW);
        drawCloseButton(graphics, left, top, panelW, mouseX, mouseY);

        SocialJournalSyncS2CPacket sync = ClientSocialSink.latestSync().orElse(null);
        SocialRunecraftSyncS2CPacket rSync = ClientSocialSink.latestRunecraftSync().orElse(null);

        // 5 category tabs
        drawTabStrip(graphics, left, top, panelW, sync, rSync, mouseX, mouseY);

        // Two-pane body
        int bodyTop = top + 44;
        int bodyH = panelH - 54;
        int innerX = left + 10;
        int innerW = panelW - 20;
        int listW = Math.max(96, Math.min(182, Math.round(innerW * 0.36F)));
        int dividerX = innerX + listW + 4;
        int pageX = dividerX + 5;
        int pageW = innerX + innerW - pageX;

        Rect listArea = new Rect(innerX, bodyTop, listW, bodyH);
        Rect pageArea = new Rect(pageX, bodyTop, pageW, bodyH);

        drawMasterList(graphics, listArea, sync, rSync, mouseX, mouseY);
        drawVerticalDivider(graphics, dividerX, bodyTop + 4, bodyTop + bodyH - 4);
        drawDetailPage(graphics, pageArea, sync, rSync, mouseX, mouseY);

        // Keybind hints strip below panel
        int hintsY = Math.min(this.height - 20, top + panelH + 5);
        int hintsW = Math.min(panelW, 340);
        Rect hintsBar = new Rect((this.width - hintsW) / 2, hintsY, hintsW, 17);
        drawHintsStrip(graphics, hintsBar);

        super.render(graphics, mouseX, mouseY, partialTick);

        if (pendingTooltip != null) {
            graphics.renderTooltip(this.font, pendingTooltip, mouseX, mouseY);
        }
    }

    private void drawHeaderPlaque(GuiGraphics g, int panelX, int panelY, int panelW) {
        String titleStr = this.title.getString();
        int plaqueW = Math.min(panelW - 76, Math.max(124, this.font.width(titleStr) + 34));
        int plaqueX = panelX + (panelW - plaqueW) / 2;
        int plaqueY = Math.max(2, panelY - 9);
        Rect plaque = new Rect(plaqueX, plaqueY, plaqueW, 20);

        CinematicNineSlice.blitNineSlice(g, CinematicTextures.NAMEPLATE_FRAME, 36, 24, 8,
                plaque.x(), plaque.y(), plaque.width(), plaque.height(), 1.0F);

        int contentW = 16 + 5 + this.font.width(titleStr);
        int startX = plaque.x() + Math.max(8, (plaque.width() - contentW) / 2);
        CinematicNineSlice.blitSprite(g, CinematicTextures.ICONS,
                startX, plaque.y() + (plaque.height() - 16) / 2, 16, 16,
                Icon.SOCIAL_JOURNAL.u(), Icon.SOCIAL_JOURNAL.v(),
                CinematicTextures.ICON_SIZE, CinematicTextures.ICON_SIZE,
                CinematicTextures.ICON_ATLAS_SIZE, CinematicTextures.ICON_ATLAS_SIZE, 1.0F);
        int maxTextW = Math.max(24, plaque.x() + plaque.width() - 8 - (startX + 21));
        String shown = clampString(this.font, titleStr, maxTextW);
        g.drawString(this.font, shown, startX + 21,
                DialogueChoiceLayout.centeredTextY(plaque, this.font.lineHeight),
                CinematicPalette.SPEAKER_GOLD, true);
    }

    private void drawCloseButton(GuiGraphics g, int panelX, int panelY, int panelW, int mouseX, int mouseY) {
        closeButtonRect = new Rect(panelX + panelW - 24, Math.max(2, panelY - 6), 20, 20);
        boolean hovered = closeButtonRect.contains(mouseX, mouseY);
        CinematicNineSlice.blitSprite(g, CinematicTextures.UTILITY_BUTTON,
                closeButtonRect.x(), closeButtonRect.y(), closeButtonRect.width(), closeButtonRect.height(),
                hovered ? 20 : 0, 0, 20, 20, 60, 20, 1.0F);
        CinematicNineSlice.blitSprite(g, CinematicTextures.ICONS,
                closeButtonRect.x() + 2, closeButtonRect.y() + 2, 16, 16,
                Icon.VERB_DECLINE.u(), Icon.VERB_DECLINE.v(),
                CinematicTextures.ICON_SIZE, CinematicTextures.ICON_SIZE,
                CinematicTextures.ICON_ATLAS_SIZE, CinematicTextures.ICON_ATLAS_SIZE, 1.0F);
        if (hovered) {
            pendingTooltip = Component.translatable("gui.done");
        }
    }

    private void drawTabStrip(
            GuiGraphics g, int panelX, int panelY, int panelW,
            @Nullable SocialJournalSyncS2CPacket sync,
            @Nullable SocialRunecraftSyncS2CPacket rSync,
            int mouseX, int mouseY) {
        Icon[] icons = {
                Icon.PEOPLE_TRIO,
                Icon.ACTIVITIES,
                Icon.LIFE_QUILL,
                Icon.LAUREL_STANDING,
                Icon.SHARED_HISTORY
        };
        Component[] labels = {
                Component.translatable("mcaconversations.journal.tab.people"),
                Component.translatable("mcaconversations.journal.tab.invitations"),
                Component.translatable("mcaconversations.journal.tab.letters"),
                Component.translatable("mcaconversations.journal.tab.standing"),
                Component.translatable("mcaconversations.journal.tab.summary")
        };
        int[] counts = {
                0,
                sync == null ? 0 : sync.pendingInvitations(),
                sync == null ? 0 : sync.unreadLetters(),
                0,
                rSync == null ? 0 : rSync.returnCards().size()
        };

        int tabsX = panelX + 10;
        int tabsW = panelW - 20;
        int gap = 4;
        int tabW = (tabsW - gap * (TAB_COUNT - 1)) / TAB_COUNT;
        int tabY = panelY + 16;
        int tabH = 22;
        boolean compact = tabW < 72;

        for (int i = 0; i < TAB_COUNT; i++) {
            int x = tabsX + i * (tabW + gap);
            int w = (i == TAB_COUNT - 1) ? (tabsX + tabsW - x) : tabW;
            Rect r = new Rect(x, tabY, w, tabH);
            placedTabs.add(new PlacedRect<>(r, i));

            boolean active = i == activeTab;
            boolean hovered = r.contains(mouseX, mouseY);
            if (active) {
                CinematicNineSlice.blitNineSlice(g, CinematicTextures.SELECTION_CYAN, 36, 24, 8,
                        r.x(), r.y(), r.width(), r.height(), 1.0F);
            } else {
                CinematicNineSlice.blitNineSlice(g,
                        hovered ? CinematicTextures.ROW_HOVER : CinematicTextures.ROW_IDLE,
                        32, 20, 6, r.x(), r.y(), r.width(), r.height(), hovered ? 0.95F : 0.85F);
            }

            int badgeCount = counts[i];
            if (compact) {
                int iconX = r.x() + (r.width() - 16) / 2;
                int iconY = r.y() + (r.height() - 16) / 2;
                CinematicNineSlice.blitSprite(g, CinematicTextures.ICONS, iconX, iconY, 16, 16,
                        icons[i].u(), icons[i].v(),
                        CinematicTextures.ICON_SIZE, CinematicTextures.ICON_SIZE,
                        CinematicTextures.ICON_ATLAS_SIZE, CinematicTextures.ICON_ATLAS_SIZE, 1.0F);
                if (badgeCount > 0) {
                    CinematicNineSlice.blitSprite(g, CinematicTextures.ORNAMENTS,
                            r.x() + r.width() - 9, r.y() + 2, 7, 7,
                            24, 0, 7, 7, 64, 32, 1.0F);
                }
                if (hovered) {
                    pendingTooltip = labels[i];
                }
            } else {
                int iconX = r.x() + 5;
                int iconY = r.y() + (r.height() - 16) / 2;
                CinematicNineSlice.blitSprite(g, CinematicTextures.ICONS, iconX, iconY, 16, 16,
                        icons[i].u(), icons[i].v(),
                        CinematicTextures.ICON_SIZE, CinematicTextures.ICON_SIZE,
                        CinematicTextures.ICON_ATLAS_SIZE, CinematicTextures.ICON_ATLAS_SIZE, 1.0F);

                int badgeW = 0;
                if (badgeCount > 0) {
                    String num = badgeCount > 99 ? "99+" : String.valueOf(badgeCount);
                    badgeW = Math.max(13, this.font.width(num) + 6);
                    int bx = r.x() + r.width() - badgeW - 4;
                    int bh = Math.max(11, this.font.lineHeight + 2);
                    int by = r.y() + (r.height() - bh) / 2;
                    g.fill(bx, by, bx + badgeW, by + bh, CinematicPalette.BADGE_NEW_BG);
                    g.renderOutline(bx, by, badgeW, bh, CinematicPalette.BADGE_NEW_BORDER);
                    g.drawString(this.font, num, bx + (badgeW - this.font.width(num)) / 2,
                            DialogueChoiceLayout.centeredTextY(new Rect(bx, by, badgeW, bh), this.font.lineHeight),
                            CinematicPalette.CYAN_TEXT, false);
                }

                int textX = iconX + 19;
                int maxTextW = Math.max(14, r.x() + r.width() - (badgeW > 0 ? badgeW + 8 : 5) - textX);
                String raw = labels[i].getString();
                String shown = clampString(this.font, raw, maxTextW);
                g.drawString(this.font, shown, textX,
                        DialogueChoiceLayout.centeredTextY(r, this.font.lineHeight),
                        active ? CinematicPalette.TEXT_FOCUSED : CinematicPalette.TEXT_PRIMARY, true);
                if (hovered && this.font.width(raw) > maxTextW) {
                    pendingTooltip = labels[i];
                }
            }
        }
    }

    private void drawMasterList(
            GuiGraphics g, Rect area,
            @Nullable SocialJournalSyncS2CPacket sync,
            @Nullable SocialRunecraftSyncS2CPacket rSync,
            int mouseX, int mouseY) {
        List<MasterItem> items = buildMasterItems(sync, rSync);
        if (items.isEmpty()) {
            lastListViewport = area;
            listDocHeight = 0;
            listScroll = 0;
            Component emptyMsg = emptyMessageForTab(sync != null);
            g.drawWordWrap(this.font, emptyMsg, area.x() + 4, area.y() + 8, Math.max(40, area.width() - 8),
                    CinematicPalette.TEXT_MUTED);
            return;
        }

        int rowH = 25;
        int gap = 3;
        listDocHeight = items.size() * rowH + Math.max(0, items.size() - 1) * gap;
        boolean hasScroll = listDocHeight > area.height();
        int rowAreaW = hasScroll ? area.width() - 7 : area.width();
        lastListViewport = new Rect(area.x(), area.y(), rowAreaW, area.height());
        int maxScroll = Math.max(0, listDocHeight - area.height());
        listScroll = Math.max(0, Math.min(maxScroll, listScroll));

        g.enableScissor(area.x(), area.y(), area.x() + rowAreaW, area.y() + area.height());
        try {
            int y = area.y() - listScroll;
            for (int i = 0; i < items.size(); i++) {
                MasterItem item = items.get(i);
                Rect r = new Rect(area.x(), y, rowAreaW, rowH);
                if (r.y() + r.height() >= area.y() && r.y() <= area.y() + area.height()) {
                    Rect hit = new Rect(
                            r.x(), Math.max(area.y(), r.y()),
                            r.width(), Math.min(area.y() + area.height(), r.y() + r.height()) - Math.max(area.y(), r.y()));
                    if (hit.height() > 0) {
                        placedListRows.add(new PlacedRect<>(hit, i));
                    }
                    boolean selected = i == selectedIndex;
                    boolean hovered = hit.contains(mouseX, mouseY);
                    if (selected) {
                        CinematicNineSlice.blitNineSlice(g, CinematicTextures.SELECTION_CYAN, 36, 24, 8,
                                r.x(), r.y(), r.width(), r.height(), 1.0F);
                    } else {
                        CinematicNineSlice.blitNineSlice(g,
                                hovered ? CinematicTextures.ROW_HOVER : CinematicTextures.ROW_IDLE,
                                32, 20, 6, r.x(), r.y(), r.width(), r.height(), hovered ? 0.95F : 0.85F);
                    }

                    CinematicNineSlice.blitSprite(g, CinematicTextures.ICONS,
                            r.x() + 5, r.y() + (r.height() - 16) / 2, 16, 16,
                            item.icon().u(), item.icon().v(),
                            CinematicTextures.ICON_SIZE, CinematicTextures.ICON_SIZE,
                            CinematicTextures.ICON_ATLAS_SIZE, CinematicTextures.ICON_ATLAS_SIZE, 1.0F);

                    int rightReserve = item.unreadPip() ? 13 : 5;
                    int textX = r.x() + 25;
                    int maxTextW = Math.max(18, r.x() + r.width() - rightReserve - textX);
                    String titleShown = clampString(this.font, item.title(), maxTextW);
                    g.drawString(this.font, titleShown, textX, r.y() + 3,
                            selected ? CinematicPalette.TEXT_FOCUSED : CinematicPalette.TEXT_PRIMARY, true);
                    if (!item.subtitle().isBlank()) {
                        String subShown = clampString(this.font, item.subtitle(), maxTextW);
                        g.drawString(this.font, subShown, textX, r.y() + 13,
                                selected ? CinematicPalette.GOLD_ACCENT : CinematicPalette.TEXT_MUTED, false);
                    }
                    if (item.unreadPip()) {
                        CinematicNineSlice.blitSprite(g, CinematicTextures.ORNAMENTS,
                                r.x() + r.width() - 10, r.y() + 4, 7, 7,
                                24, 0, 7, 7, 64, 32, 1.0F);
                    }
                }
                y += rowH + gap;
            }
        } finally {
            g.disableScissor();
        }

        if (hasScroll) {
            int trackX = area.x() + area.width() - 4;
            int trackTop = area.y() + 2;
            int trackH = Math.max(12, area.height() - 4);
            g.fill(trackX, trackTop, trackX + 4, trackTop + trackH, CinematicPalette.SCROLL_TRACK_BG);
            int thumbH = Math.max(12, trackH * area.height() / Math.max(1, listDocHeight));
            int travel = Math.max(0, trackH - thumbH);
            int thumbY = trackTop + Math.round(travel * (listScroll / (float) Math.max(1, maxScroll)));
            g.fill(trackX, thumbY, trackX + 4, thumbY + thumbH, CinematicPalette.CYAN_ACCENT);
        }
    }

    private List<MasterItem> buildMasterItems(
            @Nullable SocialJournalSyncS2CPacket sync,
            @Nullable SocialRunecraftSyncS2CPacket rSync) {
        List<MasterItem> items = new ArrayList<>();
        if (activeTab == TAB_PEOPLE && sync != null) {
            for (int i = 0; i < sync.notes().size(); i++) {
                SocialJournalSyncS2CPacket.NoteEntry n = sync.notes().get(i);
                Icon icon = n.deceased() ? Icon.SHARED_HISTORY
                        : ("spouse".equals(n.relationshipLabelKey()) || "engaged".equals(n.relationshipLabelKey())
                        || "romantic_partner".equals(n.relationshipLabelKey()) || "family_member".equals(n.relationshipLabelKey())
                        ? Icon.FAMILY_HEARTH : Icon.PEOPLE_TRIO);
                String rel = Component.translatable("mcaconversations.relationship.prose." + n.relationshipLabelKey()).getString();
                String sub = n.deceased()
                        ? rel + " · " + Component.translatable("mcaconversations.journal.in_memory").getString()
                        : (n.profession().isBlank() ? rel : rel + " · " + formatToken(n.profession()));
                items.add(new MasterItem(i, icon, displayNameLabel(n.displayName()), sub, false));
            }
        } else if (activeTab == TAB_INVITES && sync != null) {
            for (int i = 0; i < sync.invitations().size(); i++) {
                SocialJournalSyncS2CPacket.InviteEntry inv = sync.invitations().get(i);
                Icon icon = switch (inv.kindKey()) {
                    case "wedding", "ceremony" -> Icon.WEDDING_RINGS;
                    case "workshop_tour", "craft_commission" -> Icon.PROFESSION_ANVIL;
                    case "fishing_trip" -> Icon.WORK_FISHING;
                    case "merchant_meeting" -> Icon.TRADE;
                    case "campfire_gathering", "sunset_watch" -> Icon.CAMPFIRE_NIGHT;
                    case "dinner", "tavern_evening" -> Icon.FOOD_BREAD;
                    default -> Icon.ACTIVITIES;
                };
                String title = Component.translatable("mcaconversations.invitation." + inv.kindKey()).getString();
                String sub = formatToken(inv.stateKey()) + " · " + (inv.settlementName().isBlank()
                        ? ("d" + inv.expiryDay()) : inv.settlementName());
                items.add(new MasterItem(i, icon, title, sub, "pending".equals(inv.stateKey())));
            }
        } else if (activeTab == TAB_LETTERS && sync != null) {
            for (int i = 0; i < sync.letters().size(); i++) {
                SocialJournalSyncS2CPacket.LetterEntry l = sync.letters().get(i);
                String subject = Component.translatable(l.subjectKey()).getString();
                items.add(new MasterItem(i, Icon.LIFE_QUILL, senderLabel(l), subject, !l.read()));
            }
        } else if (activeTab == TAB_STANDING && rSync != null) {
            for (int i = 0; i < rSync.standingEntries().size(); i++) {
                SocialRunecraftSyncS2CPacket.StandingSummaryEntry st = rSync.standingEntries().get(i);
                Icon icon = switch (st.audienceKey()) {
                    case "guard_justice" -> Icon.COURT_GAVEL;
                    case "merchant_exchange" -> Icon.TRADE;
                    case "guild_crafters" -> Icon.PROFESSION_ANVIL;
                    case "civic_council" -> Icon.REALM_COURT;
                    case "faith_tradition" -> Icon.FAMILY_HEARTH;
                    default -> Icon.LAUREL_STANDING;
                };
                String title = Component.translatable("mcaconversations.standing.audience." + st.audienceKey()).getString();
                String band = localizeOrFormat(st.bandKey());
                items.add(new MasterItem(i, icon, title, band, false));
            }
        } else if (activeTab == TAB_SUMMARY && rSync != null) {
            for (int i = 0; i < rSync.returnCards().size(); i++) {
                var card = rSync.returnCards().get(i);
                String title = Component.translatable("mcaconversations.journal.summary_header",
                        Integer.toString(i + 1), Integer.toString(rSync.returnCards().size())).getString();
                items.add(new MasterItem(i, Icon.SHARED_HISTORY, title, card.proseLine(), false));
            }
        }
        return items;
    }

    private void drawDetailPage(
            GuiGraphics g, Rect page,
            @Nullable SocialJournalSyncS2CPacket sync,
            @Nullable SocialRunecraftSyncS2CPacket rSync,
            int mouseX, int mouseY) {
        CinematicNineSlice.blitNineSlice(g, CinematicTextures.PANEL_PARCHMENT, 48, 48, 12,
                page.x(), page.y(), page.width(), page.height(), 1.0F);

        List<ActionSpec> actions = buildTabActions(sync, rSync);
        int footerH = actions.isEmpty() ? 0 : layoutAndDrawActions(g, page, actions, mouseX, mouseY);

        int padX = 11;
        int padTop = 9;
        int padBot = footerH > 0 ? footerH + 10 : 9;
        int textAreaW = Math.max(40, page.width() - padX * 2 - 8);
        Rect viewport = new Rect(page.x() + padX, page.y() + padTop,
                page.width() - padX * 2, Math.max(24, page.height() - padTop - padBot));
        lastDetailViewport = viewport;

        List<DetailParagraph> paragraphs = buildDetailParagraphs(sync, rSync, textAreaW);
        int step = DialogueChoiceLayout.lineStep(this.font.lineHeight);
        int totalH = 0;
        for (DetailParagraph p : paragraphs) {
            totalH += p.lines().size() * step + p.spacingAfter();
        }
        detailDocHeight = totalH;
        int maxScroll = Math.max(0, detailDocHeight - viewport.height());
        detailScroll = Math.max(0, Math.min(maxScroll, detailScroll));

        g.enableScissor(viewport.x(), viewport.y(), viewport.x() + viewport.width(), viewport.y() + viewport.height());
        try {
            int y = viewport.y() - detailScroll;
            for (DetailParagraph p : paragraphs) {
                for (FormattedCharSequence seq : p.lines()) {
                    if (y + step >= viewport.y() && y <= viewport.y() + viewport.height()) {
                        g.drawString(this.font, seq, viewport.x(), y, p.color(), false);
                    }
                    y += step;
                }
                y += p.spacingAfter();
            }
        } finally {
            g.disableScissor();
        }

        if (maxScroll > 0) {
            int trackX = page.x() + page.width() - 10;
            int trackY = viewport.y();
            int trackH = viewport.height();
            g.fill(trackX, trackY, trackX + 3, trackY + trackH, CinematicPalette.PARCHMENT_SCROLL_TRACK);
            int thumbH = Math.max(12, trackH * viewport.height() / Math.max(1, detailDocHeight));
            int travel = Math.max(0, trackH - thumbH);
            int thumbY = trackY + Math.round(travel * (detailScroll / (float) maxScroll));
            g.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, CinematicPalette.PARCHMENT_SCROLL_THUMB);
        }
    }

    private List<DetailParagraph> buildDetailParagraphs(
            @Nullable SocialJournalSyncS2CPacket sync,
            @Nullable SocialRunecraftSyncS2CPacket rSync,
            int width) {
        List<DetailParagraph> out = new ArrayList<>();
        if (activeTab == TAB_STANDING) {
            if (rSync == null || rSync.standingEntries().isEmpty()) {
                addParagraph(out, Component.translatable("mcaconversations.journal.no_standing"),
                        width, CinematicPalette.PARCHMENT_INK_MUTED, 4);
                return out;
            }
            var st = rSync.standingEntries().get(Math.min(selectedIndex, rSync.standingEntries().size() - 1));
            addParagraph(out, Component.translatable("mcaconversations.standing.audience." + st.audienceKey()),
                    width, CinematicPalette.PARCHMENT_INK, 4);
            addParagraph(out, Component.literal(localizeOrFormat(st.bandKey())),
                    width, 0xFF3F2914, 6);
            if (!st.reasonKey().isBlank()) {
                addParagraph(out, localizeComponent(st.reasonKey()), width, CinematicPalette.PARCHMENT_INK, 6);
            }
            return out;
        }
        if (activeTab == TAB_SUMMARY) {
            if (rSync == null || rSync.returnCards().isEmpty()) {
                addParagraph(out, Component.translatable("mcaconversations.journal.no_summary"),
                        width, CinematicPalette.PARCHMENT_INK_MUTED, 4);
                return out;
            }
            var card = rSync.returnCards().get(Math.min(selectedIndex, rSync.returnCards().size() - 1));
            addParagraph(out, Component.translatable("mcaconversations.journal.summary_header",
                            Integer.toString(selectedIndex + 1), Integer.toString(rSync.returnCards().size())),
                    width, CinematicPalette.PARCHMENT_INK, 6);
            addParagraph(out, Component.literal(card.proseLine()), width, CinematicPalette.PARCHMENT_INK, 6);
            return out;
        }
        if (sync == null) {
            addParagraph(out, emptyMessageForTab(false),
                    width, CinematicPalette.PARCHMENT_INK_MUTED, 4);
            return out;
        }
        if (activeTab == TAB_PEOPLE) {
            if (sync.notes().isEmpty()) {
                addParagraph(out, Component.translatable("mcaconversations.journal.no_people"),
                        width, CinematicPalette.PARCHMENT_INK_MUTED, 4);
                return out;
            }
            var n = sync.notes().get(Math.min(selectedIndex, sync.notes().size() - 1));
            String personName = displayNameLabel(n.displayName());
            Component heading = n.deceased()
                    ? Component.literal(personName + " [")
                    .append(Component.translatable("mcaconversations.journal.in_memory"))
                    .append("]")
                    : Component.literal(personName);
            addParagraph(out, heading, width, CinematicPalette.PARCHMENT_INK, 3);
            if (sync.pageCount() > 1) {
                addParagraph(out, Component.translatable("mcaconversations.journal.page_info",
                                Integer.toString(sync.pageIndex() + 1),
                                Integer.toString(sync.pageCount()),
                                Integer.toString(sync.knownCount())),
                        width, CinematicPalette.PARCHMENT_INK_MUTED, 3);
            }

            Component subtitle = Component.translatable("mcaconversations.relationship.prose." + n.relationshipLabelKey());
            if (!n.profession().isBlank()) {
                subtitle = subtitle.copy().append(" · ").append(formatToken(n.profession()));
            }
            addParagraph(out, subtitle, width, 0xFF3F2914, 6);

            if (!n.settlementName().isBlank()) {
                addParagraph(out, Component.translatable("mcaconversations.journal.settlement", n.settlementName()),
                        width, CinematicPalette.PARCHMENT_INK_MUTED, 3);
            }
            if (!n.disclosedAmbition().isBlank()) {
                addParagraph(out, Component.translatable("mcaconversations.journal.ambition",
                                CinematicLabelResolver.resolveKeyOrHumanize(n.disclosedAmbition())),
                        width, CinematicPalette.PARCHMENT_INK, 3);
            }
            if (!n.interests().isEmpty()) {
                List<String> formatted = new ArrayList<>(n.interests().size());
                for (String token : n.interests()) {
                    formatted.add(localizeOrFormat(token));
                }
                addParagraph(out, Component.translatable("mcaconversations.journal.interests", String.join(", ", formatted)),
                        width, CinematicPalette.PARCHMENT_INK, 3);
            }
            if (!n.familyLinks().isEmpty()) {
                addParagraph(out, Component.literal(String.join(", ", n.familyLinks())),
                        width, CinematicPalette.PARCHMENT_INK_MUTED, 4);
            }
            if (!n.memoryKeys().isEmpty()) {
                addParagraph(out, Component.translatable("mcaconversations.journal.memories").copy().append(":"),
                        width, 0xFF3F2914, 2);
                for (String memKey : n.memoryKeys()) {
                    addParagraph(out, Component.literal("• ").append(localizeComponent(memKey)),
                            width, CinematicPalette.PARCHMENT_INK, 2);
                }
            }
            return out;
        }
        if (activeTab == TAB_INVITES) {
            if (sync.invitations().isEmpty()) {
                addParagraph(out, Component.translatable("mcaconversations.journal.no_invitations"),
                        width, CinematicPalette.PARCHMENT_INK_MUTED, 4);
                return out;
            }
            var inv = sync.invitations().get(Math.min(selectedIndex, sync.invitations().size() - 1));
            addParagraph(out, Component.translatable("mcaconversations.invitation." + inv.kindKey()),
                    width, CinematicPalette.PARCHMENT_INK, 4);
            addParagraph(out, Component.translatable("mcaconversations.journal.invite_state",
                            formatToken(inv.stateKey()), Long.toString(inv.expiryDay())),
                    width, 0xFF3F2914, 4);
            if (!inv.settlementName().isBlank()) {
                addParagraph(out, Component.translatable("mcaconversations.journal.settlement", inv.settlementName()),
                        width, CinematicPalette.PARCHMENT_INK_MUTED, 4);
            }
            if (!inv.noteKey().isBlank()) {
                addParagraph(out, localizeComponent(inv.noteKey()),
                        width, CinematicPalette.PARCHMENT_INK, 4);
            }
            return out;
        }

        // TAB_LETTERS
        if (sync.letters().isEmpty()) {
            addParagraph(out, Component.translatable("mcaconversations.journal.no_letters"),
                    width, CinematicPalette.PARCHMENT_INK_MUTED, 4);
            return out;
        }
        var l = sync.letters().get(Math.min(selectedIndex, sync.letters().size() - 1));
        String header = l.settlementName().isBlank()
                ? senderLabel(l)
                : senderLabel(l) + " · " + l.settlementName();
        addParagraph(out, Component.literal(header), width, 0xFF3F2914, 3);
        addParagraph(out, localizeComponent(l.subjectKey()), width, CinematicPalette.PARCHMENT_INK, 6);
        addParagraph(out, localizeComponent(l.bodyKey()), width, CinematicPalette.PARCHMENT_INK, 6);
        if (!l.replyKey().isBlank()) {
            addParagraph(out, Component.empty().append(UiSymbols.glyph("✓")).append(" ").append(localizeComponent(l.replyKey())),
                    width, 0xFF355D35, 4);
        }
        return out;
    }

    private void addParagraph(List<DetailParagraph> out, Component text, int width, int color, int spacingAfter) {
        List<FormattedCharSequence> wrapped = this.font.split(text, Math.max(24, width));
        if (!wrapped.isEmpty()) {
            out.add(new DetailParagraph(wrapped, color, spacingAfter));
        }
    }

    private List<ActionSpec> buildTabActions(
            @Nullable SocialJournalSyncS2CPacket sync,
            @Nullable SocialRunecraftSyncS2CPacket rSync) {
        List<ActionSpec> out = new ArrayList<>();
        if (sync == null && (activeTab == TAB_PEOPLE || activeTab == TAB_INVITES || activeTab == TAB_LETTERS)
                && isSyncTimedOut()) {
            out.add(new ActionSpec(Icon.SHARED_HISTORY,
                    Component.translatable("mcaconversations.journal.action.retry"),
                    () -> JournalSurfaceBridge.requestPageSync(this.minecraft, ClientSocialSink.requestedPage())));
            return out;
        }
        if (sync != null && activeTab == TAB_PEOPLE && sync.pageCount() > 1) {
            if (sync.pageIndex() > 0) {
                int prev = sync.pageIndex() - 1;
                out.add(new ActionSpec(Icon.VERB_LEAVE,
                        Component.translatable("mcaconversations.journal.action.prev_page"),
                        () -> JournalSurfaceBridge.requestPageSync(this.minecraft, prev)));
            }
            if (sync.pageIndex() + 1 < sync.pageCount()) {
                int next = sync.pageIndex() + 1;
                out.add(new ActionSpec(Icon.VERB_ACCEPT,
                        Component.translatable("mcaconversations.journal.action.next_page"),
                        () -> JournalSurfaceBridge.requestPageSync(this.minecraft, next)));
            }
        } else if (sync != null && activeTab == TAB_INVITES && !sync.invitations().isEmpty()) {
            var inv = sync.invitations().get(Math.min(selectedIndex, sync.invitations().size() - 1));
            if ("pending".equals(inv.stateKey()) || "postponed".equals(inv.stateKey())) {
                out.add(new ActionSpec(Icon.VERB_ACCEPT,
                        Component.translatable("mcaconversations.journal.action.accept"),
                        () -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                                SocialJournalActionC2SPacket.Action.INVITATION_ACCEPT,
                                Optional.of(inv.invitationId()), ""))));
                out.add(new ActionSpec(Icon.REGRETS_HOURGLASS,
                        Component.translatable("mcaconversations.journal.action.postpone"),
                        () -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                                SocialJournalActionC2SPacket.Action.INVITATION_POSTPONE,
                                Optional.of(inv.invitationId()), ""))));
                out.add(new ActionSpec(Icon.VERB_DECLINE,
                        Component.translatable("mcaconversations.journal.action.decline"),
                        () -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                                SocialJournalActionC2SPacket.Action.INVITATION_DECLINE,
                                Optional.of(inv.invitationId()), ""))));
            }
        } else if (sync != null && activeTab == TAB_LETTERS && !sync.letters().isEmpty()) {
            var letter = sync.letters().get(Math.min(selectedIndex, sync.letters().size() - 1));
            if (letter.replyKey().isBlank()) {
                out.add(new ActionSpec(Icon.VERB_THANKS,
                        Component.translatable("mcaconversations.journal.action.reply"),
                        () -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                                SocialJournalActionC2SPacket.Action.LETTER_REPLY,
                                Optional.of(letter.letterId()), "warm_thanks"))));
            }
            out.add(new ActionSpec(Icon.GIFT,
                    Component.translatable("mcaconversations.journal.action.claim"),
                    () -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                            SocialJournalActionC2SPacket.Action.LETTER_CLAIM_ATTACHMENT,
                            Optional.of(letter.letterId()), "claim"))));
            out.add(new ActionSpec(Icon.SHAKE_HAND,
                    Component.translatable("mcaconversations.journal.action.late_pivot"),
                    () -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                            SocialJournalActionC2SPacket.Action.LETTER_LATE_PIVOT,
                            Optional.of(letter.letterId()), "acknowledge_warmly"))));
        } else if (activeTab == TAB_STANDING) {
            Component quietLabel = rSync != null && rSync.doNotDisturb()
                    ? Component.translatable("mcaconversations.journal.action.dnd_on")
                    : Component.translatable("mcaconversations.journal.action.dnd_off");
            out.add(new ActionSpec(Icon.SET_MUTE, quietLabel,
                    () -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                            SocialJournalActionC2SPacket.Action.QUIET_PREF_UPDATE,
                            Optional.empty(), "toggle_dnd"))));
        } else if (activeTab == TAB_SUMMARY && rSync != null && !rSync.returnCards().isEmpty()) {
            var card = rSync.returnCards().get(Math.min(selectedIndex, rSync.returnCards().size() - 1));
            out.add(new ActionSpec(Icon.VERB_LEAVE,
                    Component.translatable("mcaconversations.journal.action.dismiss"),
                    () -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                            SocialJournalActionC2SPacket.Action.RETURN_SUMMARY_DISMISS,
                            Optional.empty(), card.cardId()))));
        }
        return out;
    }

    private int layoutAndDrawActions(
            GuiGraphics g, Rect page, List<ActionSpec> actions, int mouseX, int mouseY) {
        int btnH = 20;
        int gapX = 5;
        int gapY = 4;
        int maxRowW = Math.max(60, page.width() - 20);

        List<List<ActionSpec>> rows = new ArrayList<>();
        List<ActionSpec> current = new ArrayList<>();
        int curW = 0;
        for (ActionSpec spec : actions) {
            int w = Math.min(maxRowW, Math.max(52, this.font.width(spec.label()) + 28));
            if (!current.isEmpty() && curW + gapX + w > maxRowW) {
                rows.add(current);
                current = new ArrayList<>();
                curW = 0;
            }
            current.add(spec);
            curW += (current.size() == 1 ? 0 : gapX) + w;
        }
        if (!current.isEmpty()) {
            rows.add(current);
        }

        int totalH = rows.size() * btnH + Math.max(0, rows.size() - 1) * gapY;
        int y = page.y() + page.height() - 8 - totalH;
        for (List<ActionSpec> row : rows) {
            int x = page.x() + 10;
            for (ActionSpec spec : row) {
                int w = Math.min(maxRowW, Math.max(52, this.font.width(spec.label()) + 28));
                Rect r = new Rect(x, y, w, btnH);
                placedActions.add(new PlacedRect<>(r, spec));
                boolean hovered = r.contains(mouseX, mouseY);
                CinematicNineSlice.blitNineSlice(g,
                        hovered ? CinematicTextures.SELECTION_CYAN : CinematicTextures.ROW_IDLE,
                        hovered ? 36 : 32, hovered ? 24 : 20, hovered ? 8 : 6,
                        r.x(), r.y(), r.width(), r.height(), 1.0F);
                CinematicNineSlice.blitSprite(g, CinematicTextures.ICONS,
                        r.x() + 5, r.y() + (r.height() - 16) / 2, 16, 16,
                        spec.icon().u(), spec.icon().v(),
                        CinematicTextures.ICON_SIZE, CinematicTextures.ICON_SIZE,
                        CinematicTextures.ICON_ATLAS_SIZE, CinematicTextures.ICON_ATLAS_SIZE, 1.0F);
                int maxLblW = Math.max(16, r.width() - 27);
                String shown = clampString(this.font, spec.label().getString(), maxLblW);
                g.drawString(this.font, shown, r.x() + 23,
                        DialogueChoiceLayout.centeredTextY(r, this.font.lineHeight),
                        hovered ? CinematicPalette.TEXT_FOCUSED : CinematicPalette.TEXT_PRIMARY, true);
                x += w + gapX;
            }
            y += btnH + gapY;
        }
        return totalH;
    }

    private void drawVerticalDivider(GuiGraphics g, int x, int topY, int bottomY) {
        if (bottomY <= topY + 2) {
            return;
        }
        int midY = (topY + bottomY) / 2;
        g.fillGradient(x, topY, x + 1, midY, CinematicPalette.GOLD_DIVIDER_FADE, CinematicPalette.GOLD_DIVIDER);
        g.fillGradient(x, midY, x + 1, bottomY, CinematicPalette.GOLD_DIVIDER, CinematicPalette.GOLD_DIVIDER_FADE);
    }

    private void drawHintsStrip(GuiGraphics g, Rect bar) {
        CinematicNineSlice.blitNineSlice(g, CinematicTextures.NAMEPLATE_FRAME, 36, 24, 8,
                bar.x(), bar.y(), bar.width(), bar.height(), 0.92F);
        String[] caps = {"1-5", "↑/↓", "Esc"};
        String[] labels = {
                Component.translatable("gui.mcaconversations.cinematic.hint.quick_select").getString(),
                Component.translatable("gui.mcaconversations.cinematic.hint.navigate").getString(),
                Component.translatable("gui.mcaconversations.cinematic.hint.close").getString()
        };
        int itemGap = 12;
        int totalW = 0;
        List<Integer> show = new ArrayList<>();
        for (int i = 0; i < caps.length; i++) {
            int w = Math.max(15, this.font.width(caps[i]) + 8) + 4 + this.font.width(labels[i]);
            int nextW = show.isEmpty() ? w : totalW + itemGap + w;
            if (nextW <= bar.width() - 16) {
                show.add(i);
                totalW = nextW;
            }
        }
        int cursorX = bar.x() + Math.max(8, (bar.width() - totalW) / 2);
        int textY = DialogueChoiceLayout.centeredTextY(bar, this.font.lineHeight);
        int capH = Math.max(11, this.font.lineHeight + 2);
        int capY = bar.y() + (bar.height() - capH) / 2;
        for (int idx : show) {
            int capW = Math.max(15, this.font.width(caps[idx]) + 8);
            CinematicNineSlice.blitNineSliceRegion(g, CinematicTextures.ORNAMENTS,
                    0, 12, 16, 14, 4, 64, 32, cursorX, capY, capW, capH, 0.95F);
            g.drawString(this.font, caps[idx], cursorX + (capW - this.font.width(caps[idx])) / 2,
                    capY + Math.max(0, (capH - this.font.lineHeight) / 2),
                    CinematicPalette.TEXT_PRIMARY, false);
            cursorX += capW + 4;
            g.drawString(this.font, labels[idx], cursorX, textY, CinematicPalette.TEXT_PRIMARY, true);
            cursorX += this.font.width(labels[idx]) + itemGap;
        }
    }

    private boolean isSyncTimedOut() {
        long requestedAt = ClientSocialSink.syncRequestedAtMs();
        return ClientSocialSink.isAwaitingSync()
                && requestedAt > 0L
                && (System.currentTimeMillis() - requestedAt) >= SYNC_TIMEOUT_MS;
    }

    private Component emptyMessageForTab(boolean hasSync) {
        if (activeTab == TAB_STANDING) {
            return Component.translatable("mcaconversations.journal.no_standing");
        }
        if (activeTab == TAB_SUMMARY) {
            return Component.translatable("mcaconversations.journal.no_summary");
        }
        if (!hasSync) {
            if (isSyncTimedOut()) {
                return Component.translatable("mcaconversations.journal.unavailable");
            }
            if (ClientSocialSink.isAwaitingSync()) {
                return Component.translatable("mcaconversations.journal.loading");
            }
            return Component.translatable("mcaconversations.journal.empty");
        }
        return switch (activeTab) {
            case TAB_PEOPLE -> Component.translatable("mcaconversations.journal.no_people");
            case TAB_INVITES -> Component.translatable("mcaconversations.journal.no_invitations");
            default -> Component.translatable("mcaconversations.journal.no_letters");
        };
    }

    private static String displayNameLabel(String name) {
        if (name == null || name.isBlank()) {
            return "Villager";
        }
        return "mcaconversations.townstead.someone".equals(name)
                ? Component.translatable(name).getString() : name;
    }

    private static Component localizeComponent(String raw) {
        if (raw == null || raw.isBlank()) {
            return Component.empty();
        }
        if (I18n.exists(raw) || raw.startsWith("mcaconversations.") || raw.startsWith("gui.")) {
            return Component.translatable(raw);
        }
        return Component.literal(raw);
    }

    private static String localizeOrFormat(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        return I18n.exists(raw) ? I18n.get(raw) : formatToken(raw);
    }

    private static String formatToken(String token) {
        if (token == null || token.isBlank()) {
            return "";
        }
        String[] words = token.replace('.', ' ').replace('_', ' ').trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            String w = words[i];
            if (w.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(w.charAt(0)));
            if (w.length() > 1) {
                sb.append(w.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return sb.toString();
    }

    private static String clampString(Font font, String text, int maxW) {
        if (text == null || text.isEmpty() || maxW <= 6) {
            return "";
        }
        if (font.width(text) <= maxW) {
            return text;
        }
        return font.plainSubstrByWidth(text, Math.max(4, maxW - font.width(".."))) + "..";
    }

    /** The sender as sent, or the neutral reference the server substitutes for a protected sender. */
    private static String senderLabel(SocialJournalSyncS2CPacket.LetterEntry letter) {
        String name = letter.senderName();
        return "mcaconversations.townstead.someone".equals(name)
                ? Component.translatable(name).getString() : name;
    }
}
