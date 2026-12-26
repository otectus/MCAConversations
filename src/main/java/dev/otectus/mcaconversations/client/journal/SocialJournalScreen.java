package dev.otectus.mcaconversations.client.journal;

import dev.otectus.mcaconversations.UiSymbols;
import dev.otectus.mcaconversations.client.ClientSocialSink;
import dev.otectus.mcaconversations.client.dialogue.DialogueChoiceLayout;
import dev.otectus.mcaconversations.client.dialogue.DialogueChoiceLayout.Rect;
import dev.otectus.mcaconversations.client.dialogue.DialogueUiSounds;
import dev.otectus.mcaconversations.client.dialogue.SpeakerPortraitRenderer;
import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicLabelResolver;
import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicNineSlice;
import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicPalette;
import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicTextures;
import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicTextures.Icon;
import dev.otectus.mcaconversations.client.speech.MobCompatClientBridge;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import dev.otectus.mcaconversations.network.SocialJournalActionC2SPacket;
import dev.otectus.mcaconversations.network.SocialJournalSyncS2CPacket;
import dev.otectus.mcaconversations.network.SocialRunecraftSyncS2CPacket;
import dev.otectus.mcaconversations.social.journal.SocialJournalService;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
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
 * CINEMATIC two-pane RPG Social Journal presenting disclosed relationships (with portraits,
 * search, filtering, and sorting), open invitations, correspondence, six-audience standing,
 * and localized return summaries without exposing hidden numeric meters.
 */
public final class SocialJournalScreen extends Screen {

    private static final int TAB_PEOPLE = 0;
    private static final int TAB_INVITES = 1;
    private static final int TAB_LETTERS = 2;
    private static final int TAB_STANDING = 3;
    private static final int TAB_SUMMARY = 4;
    private static final int TAB_COUNT = 5;

    private static final long SYNC_TIMEOUT_NANOS = 4_000_000_000L;
    private static final long SEARCH_DEBOUNCE_NANOS = 250_000_000L;
    private static final long LETTER_READ_DWELL_NANOS = 750_000_000L;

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
            boolean primary,
            Runnable onClick) {
    }

    private record DetailParagraph(
            List<FormattedCharSequence> lines,
            int color,
            int spacingAfter) {
    }

    private int activeTab;
    private int selectedIndex;
    @Nullable private UUID selectedPersonId;
    @Nullable private UUID selectedInviteId;
    @Nullable private UUID selectedLetterId;
    private int listScroll;
    private int detailScroll;
    private int listDocHeight;
    private int detailDocHeight;
    private boolean renderingBackgroundHandled;

    // People query state (synced server-side across all pages via Protocol 13 REQUEST_SYNC)
    private String searchQuery = "";
    private int filterMode = SocialJournalService.FILTER_ALL;
    private int sortMode = SocialJournalService.SORT_RECENT;
    @Nullable private EditBox searchBox;
    private long searchDirtySinceNanos = 0L;

    // Dwell-gated unread-letter tracking (prevents transient arrow/tab hops marking unread letters read)
    private final Set<UUID> markedReadLetterIds = new HashSet<>();
    private long letterDwellStartNanos = 0L;
    @Nullable private UUID letterDwellCandidateId;

    // Transient frame hit-test geometry
    @Nullable private Rect closeButtonRect;
    @Nullable private Rect filterChipRect;
    @Nullable private Rect sortChipRect;
    @Nullable private Rect lastListViewport;
    @Nullable private Rect lastDetailViewport;
    private final List<PlacedRect<Integer>> placedTabs = new ArrayList<>(TAB_COUNT);
    private final List<PlacedRect<Integer>> placedListRows = new ArrayList<>();
    private final List<PlacedRect<ActionSpec>> placedActions = new ArrayList<>();
    @Nullable private Component pendingTooltip;

    public SocialJournalScreen(int initialTab) {
        super(Component.translatable("mcaconversations.journal.title"));
        this.activeTab = Math.max(0, Math.min(TAB_COUNT - 1, initialTab));
        this.selectedIndex = 0;
    }

    @Override
    protected void init() {
        clearWidgets();
        searchBox = new EditBox(this.font, 0, 0, 100, 14,
                Component.translatable("mcaconversations.journal.search_hint"));
        searchBox.setMaxLength(40);
        searchBox.setBordered(true);
        searchBox.setValue(searchQuery);
        searchBox.setHint(Component.translatable("mcaconversations.journal.search_hint"));
        searchBox.setResponder(this::onSearchChanged);
        searchBox.setVisible(activeTab == TAB_PEOPLE);
        addRenderableWidget(searchBox);
        positionSearchBox();

        clampSelectedIndex();
        captureAnchoredSelection();
        armLetterDwell();
    }

    private void onSearchChanged(String next) {
        String sanitized = next == null ? "" : next.trim();
        if (!sanitized.equals(searchQuery)) {
            searchQuery = sanitized;
            searchDirtySinceNanos = System.nanoTime();
        }
    }

    private void positionSearchBox() {
        if (searchBox == null) {
            return;
        }
        int panelW = Math.max(280, Math.min(520, this.width - 24));
        int hintsReserve = 26;
        int panelH = Math.max(186, Math.min(286, this.height - 20 - hintsReserve));
        int left = (this.width - panelW) / 2;
        int top = Math.max(14, (this.height - hintsReserve - panelH) / 2);
        int innerX = left + 10;
        int innerW = panelW - 20;
        int listW = Math.max(96, Math.min(182, Math.round(innerW * 0.36F)));
        int bodyTop = top + 44;
        searchBox.setX(innerX);
        searchBox.setY(bodyTop);
        searchBox.setWidth(listW);
        searchBox.setVisible(activeTab == TAB_PEOPLE);
    }

    @Override
    public void tick() {
        super.tick();
        long now = System.nanoTime();
        if (searchDirtySinceNanos != 0L && (now - searchDirtySinceNanos) >= SEARCH_DEBOUNCE_NANOS) {
            searchDirtySinceNanos = 0L;
            requestPeopleQueryChange(0);
        }
        if (activeTab == TAB_LETTERS && letterDwellCandidateId != null && letterDwellStartNanos != 0L
                && (now - letterDwellStartNanos) >= LETTER_READ_DWELL_NANOS) {
            markSelectedLetterReadNow();
            letterDwellStartNanos = 0L;
        }
    }

    public void refreshFromSync() {
        // Reconcile pending read marks: if server still reports a letter unread, allow future retry.
        ClientSocialSink.latestSync().ifPresent(sync -> {
            for (SocialJournalSyncS2CPacket.LetterEntry l : sync.letters()) {
                if (!l.read()) {
                    markedReadLetterIds.remove(l.letterId());
                }
            }
        });
        restoreAnchoredSelection();
        clampSelectedIndex();
        captureAnchoredSelection();
        armLetterDwell();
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

    private List<Integer> visibleTabs(@Nullable SocialRunecraftSyncS2CPacket rSync) {
        List<Integer> tabs = new ArrayList<>(TAB_COUNT);
        tabs.add(TAB_PEOPLE);
        tabs.add(TAB_INVITES);
        tabs.add(TAB_LETTERS);
        if (rSync == null || !rSync.standingEntries().isEmpty() || !rSync.mutedSettlements().isEmpty()) {
            tabs.add(TAB_STANDING);
        }
        tabs.add(TAB_SUMMARY);
        return tabs;
    }

    private void ensureActiveTabVisible() {
        List<Integer> visible = visibleTabs(ClientSocialSink.latestRunecraftSync().orElse(null));
        if (!visible.contains(this.activeTab)) {
            this.activeTab = visible.get(0);
            this.selectedIndex = 0;
            this.listScroll = 0;
            this.detailScroll = 0;
            if (searchBox != null) {
                searchBox.setVisible(activeTab == TAB_PEOPLE);
            }
        }
    }

    private void clampSelectedIndex() {
        ensureActiveTabVisible();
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
        List<Integer> visible = visibleTabs(ClientSocialSink.latestRunecraftSync().orElse(null));
        int clamped = visible.contains(tab) ? tab : visible.get(0);
        if (this.activeTab == clamped) {
            return;
        }
        this.activeTab = clamped;
        this.selectedIndex = 0;
        this.listScroll = 0;
        this.detailScroll = 0;
        if (searchBox != null) {
            searchBox.setVisible(activeTab == TAB_PEOPLE);
            if (activeTab != TAB_PEOPLE) {
                searchBox.setFocused(false);
            }
        }
        restoreAnchoredSelection();
        clampSelectedIndex();
        captureAnchoredSelection();
        DialogueUiSounds.focus();
        armLetterDwell();
    }

    private void selectEntry(int index, boolean explicitClick) {
        int count = currentEntryCount();
        if (count <= 0) {
            this.selectedIndex = 0;
            return;
        }
        int clamped = Math.max(0, Math.min(count - 1, index));
        boolean changed = clamped != this.selectedIndex;
        this.selectedIndex = clamped;
        captureAnchoredSelection();
        if (changed) {
            this.detailScroll = 0;
            ensureSelectionVisible();
            DialogueUiSounds.focus();
        }
        if (explicitClick && activeTab == TAB_LETTERS) {
            markSelectedLetterReadNow();
        } else {
            armLetterDwell();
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
            armLetterDwell();
        }
    }

    private void ensureSelectionVisible() {
        if (lastListViewport == null) {
            return;
        }
        int rowStride = 28;
        int topY = selectedIndex * rowStride;
        int bottomY = topY + 25;
        if (topY < listScroll) {
            listScroll = topY;
        } else if (bottomY > listScroll + lastListViewport.height()) {
            listScroll = Math.max(0, bottomY - lastListViewport.height());
        }
    }

    private void armLetterDwell() {
        if (activeTab != TAB_LETTERS) {
            letterDwellCandidateId = null;
            letterDwellStartNanos = 0L;
            return;
        }
        SocialJournalSyncS2CPacket sync = ClientSocialSink.latestSync().orElse(null);
        if (sync == null || sync.letters().isEmpty()) {
            letterDwellCandidateId = null;
            letterDwellStartNanos = 0L;
            return;
        }
        var letter = sync.letters().get(Math.min(selectedIndex, sync.letters().size() - 1));
        if (!letter.read()) {
            letterDwellCandidateId = letter.letterId();
            letterDwellStartNanos = System.nanoTime();
        } else {
            letterDwellCandidateId = null;
            letterDwellStartNanos = 0L;
        }
    }

    private void markSelectedLetterReadNow() {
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
        if (searchBox != null && searchBox.isVisible() && searchBox.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                searchBox.setFocused(false);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                searchDirtySinceNanos = 0L;
                requestPeopleQueryChange(0);
                searchBox.setFocused(false);
                return true;
            }
            if (searchBox.keyPressed(keyCode, scanCode, modifiers)) {
                return true;
            }
            // Swallow letter/number keys while typing in search so hotkeys 1-5 don't jump tabs.
            if (keyCode != GLFW.GLFW_KEY_TAB && keyCode != GLFW.GLFW_KEY_UP && keyCode != GLFW.GLFW_KEY_DOWN) {
                return true;
            }
        }
        if (SocialJournalKeybind.OPEN_JOURNAL != null
                && !SocialJournalKeybind.OPEN_JOURNAL.isUnbound()
                && SocialJournalKeybind.OPEN_JOURNAL.matches(keyCode, scanCode)) {
            this.onClose();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_UP) {
            armedKeyboardInviteId = null;
            moveSelection(-1);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_DOWN) {
            armedKeyboardInviteId = null;
            moveSelection(1);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_LEFT) {
            armedKeyboardInviteId = null;
            List<Integer> visible = visibleTabs(ClientSocialSink.latestRunecraftSync().orElse(null));
            int curPos = Math.max(0, visible.indexOf(activeTab));
            switchTab(visible.get(Math.floorMod(curPos - 1, visible.size())));
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_RIGHT) {
            armedKeyboardInviteId = null;
            List<Integer> visible = visibleTabs(ClientSocialSink.latestRunecraftSync().orElse(null));
            int curPos = Math.max(0, visible.indexOf(activeTab));
            switchTab(visible.get(Math.floorMod(curPos + 1, visible.size())));
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER || keyCode == GLFW.GLFW_KEY_SPACE) {
            if (activeTab == TAB_INVITES) {
                SocialJournalSyncS2CPacket sync = ClientSocialSink.latestSync().orElse(null);
                if (sync != null && !sync.invitations().isEmpty()) {
                    UUID invId = sync.invitations()
                            .get(Math.min(selectedIndex, sync.invitations().size() - 1)).invitationId();
                    if (!invId.equals(armedKeyboardInviteId)) {
                        armedKeyboardInviteId = invId;
                        DialogueUiSounds.focus();
                        return true;
                    }
                    armedKeyboardInviteId = null;
                }
            }
            for (PlacedRect<ActionSpec> act : placedActions) {
                if (act.value().primary()) {
                    DialogueUiSounds.focus();
                    act.value().onClick().run();
                    return true;
                }
            }
        }
        if (keyCode >= GLFW.GLFW_KEY_1 && keyCode <= GLFW.GLFW_KEY_5) {
            armedKeyboardInviteId = null;
            List<Integer> visible = visibleTabs(ClientSocialSink.latestRunecraftSync().orElse(null));
            int slot = keyCode - GLFW.GLFW_KEY_1;
            if (slot < visible.size()) {
                switchTab(visible.get(slot));
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (searchBox != null && searchBox.isVisible()) {
            boolean overSearch = mouseX >= searchBox.getX() && mouseX <= searchBox.getX() + searchBox.getWidth()
                    && mouseY >= searchBox.getY() && mouseY <= searchBox.getY() + searchBox.getHeight();
            if (overSearch) {
                searchBox.setFocused(true);
                return super.mouseClicked(mouseX, mouseY, button);
            } else if (searchBox.isFocused()) {
                searchBox.setFocused(false);
            }
        }
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        if (closeButtonRect != null && closeButtonRect.contains(mouseX, mouseY)) {
            DialogueUiSounds.page();
            onClose();
            return true;
        }
        if (activeTab == TAB_PEOPLE && filterChipRect != null && filterChipRect.contains(mouseX, mouseY)) {
            filterMode = (filterMode + 1) % 4;
            DialogueUiSounds.focus();
            requestPeopleQueryChange(0);
            return true;
        }
        if (activeTab == TAB_PEOPLE && sortChipRect != null && sortChipRect.contains(mouseX, mouseY)) {
            sortMode = (sortMode + 1) % 3;
            DialogueUiSounds.focus();
            requestPeopleQueryChange(0);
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
                selectEntry(row.value(), true);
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
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int step = (scrollY < 0.0D ? 1 : -1) * 18;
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
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (renderingBackgroundHandled) {
            return;
        }
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Run NeoForge 1.21.1's single background/blur pass BEFORE drawing the journal foreground
        // so the world blurs behind the panel rather than blurring over the journal itself (J01).
        super.renderBackground(graphics, mouseX, mouseY, partialTick);

        placedTabs.clear();
        placedListRows.clear();
        placedActions.clear();
        filterChipRect = null;
        sortChipRect = null;
        pendingTooltip = null;
        clampSelectedIndex();
        positionSearchBox();

        int panelW = Math.max(280, Math.min(520, this.width - 24));
        int hintsReserve = 26;
        int panelH = Math.max(186, Math.min(286, this.height - 20 - hintsReserve));
        int left = (this.width - panelW) / 2;
        int top = Math.max(14, (this.height - hintsReserve - panelH) / 2);

        CinematicNineSlice.blitNineSlice(graphics, CinematicTextures.PANEL_CHARCOAL, 48, 48, 12,
                left, top, panelW, panelH, 1.0F);

        drawHeaderPlaque(graphics, left, top, panelW, mouseX, mouseY);
        drawCloseButton(graphics, left, top, panelW, mouseX, mouseY);

        SocialJournalSyncS2CPacket sync = ClientSocialSink.latestSync().orElse(null);
        SocialRunecraftSyncS2CPacket rSync = ClientSocialSink.latestRunecraftSync().orElse(null);

        drawTabStrip(graphics, left, top, panelW, sync, rSync, mouseX, mouseY);

        int bodyTop = top + 44;
        int bodyH = panelH - 54;
        int innerX = left + 10;
        int innerW = panelW - 20;
        int listW = Math.max(96, Math.min(182, Math.round(innerW * 0.36F)));
        int dividerX = innerX + listW + 4;
        int pageX = dividerX + 5;
        int pageW = innerX + innerW - pageX;

        int listTop = bodyTop;
        int listH = bodyH;
        if (activeTab == TAB_PEOPLE) {
            drawPeopleToolbar(graphics, innerX, bodyTop + 16, listW, mouseX, mouseY);
            listTop = bodyTop + 34;
            listH = Math.max(24, bodyH - 34);
        }

        Rect listArea = new Rect(innerX, listTop, listW, listH);
        Rect pageArea = new Rect(pageX, bodyTop, pageW, bodyH);

        drawMasterList(graphics, listArea, sync, rSync, mouseX, mouseY);
        drawVerticalDivider(graphics, dividerX, bodyTop + 4, bodyTop + bodyH - 4);
        drawDetailPage(graphics, pageArea, sync, rSync, mouseX, mouseY);

        int hintsY = Math.min(this.height - 20, top + panelH + 5);
        int hintsW = Math.min(panelW, 340);
        Rect hintsBar = new Rect((this.width - hintsW) / 2, hintsY, hintsW, 17);
        drawHintsStrip(graphics, hintsBar);

        renderingBackgroundHandled = true;
        try {
            super.render(graphics, mouseX, mouseY, partialTick);
        } finally {
            renderingBackgroundHandled = false;
        }

        if (pendingTooltip != null) {
            graphics.renderTooltip(this.font, pendingTooltip, mouseX, mouseY);
        }
    }

    private void drawPeopleToolbar(GuiGraphics g, int x, int y, int width, int mouseX, int mouseY) {
        int gap = 3;
        int halfW = Math.max(36, (width - gap) / 2);
        filterChipRect = new Rect(x, y, halfW, 15);
        sortChipRect = new Rect(x + halfW + gap, y, Math.max(36, width - halfW - gap), 15);

        drawChip(g, filterChipRect, filterChipLabel(), filterMode != SocialJournalService.FILTER_ALL, mouseX, mouseY);
        drawChip(g, sortChipRect, sortChipLabel(), sortMode != SocialJournalService.SORT_RECENT, mouseX, mouseY);
    }

    private void drawChip(GuiGraphics g, Rect r, Component label, boolean active, int mouseX, int mouseY) {
        boolean hovered = r.contains(mouseX, mouseY);
        CinematicNineSlice.blitNineSlice(g,
                (active || hovered) ? CinematicTextures.SELECTION_CYAN : CinematicTextures.ROW_IDLE,
                (active || hovered) ? 36 : 32, (active || hovered) ? 24 : 20, (active || hovered) ? 8 : 6,
                r.x(), r.y(), r.width(), r.height(), hovered ? 1.0F : 0.90F);
        String raw = label.getString();
        String shown = clampString(this.font, raw, Math.max(12, r.width() - 8));
        g.drawString(this.font, shown, r.x() + (r.width() - this.font.width(shown)) / 2,
                DialogueChoiceLayout.centeredTextY(r, this.font.lineHeight),
                (active || hovered) ? CinematicPalette.TEXT_FOCUSED : CinematicPalette.TEXT_PRIMARY, false);
        if (hovered && this.font.width(raw) > r.width() - 8) {
            pendingTooltip = label;
        }
    }

    private Component filterChipLabel() {
        return switch (filterMode) {
            case SocialJournalService.FILTER_FRIENDS -> Component.translatable("mcaconversations.journal.filter.friends");
            case SocialJournalService.FILTER_FAMILY -> Component.translatable("mcaconversations.journal.filter.family");
            case SocialJournalService.FILTER_IN_MEMORY -> Component.translatable("mcaconversations.journal.filter.in_memory");
            default -> Component.translatable("mcaconversations.journal.filter.all");
        };
    }

    private Component sortChipLabel() {
        return switch (sortMode) {
            case SocialJournalService.SORT_NAME -> Component.translatable("mcaconversations.journal.sort.name");
            case SocialJournalService.SORT_RELATIONSHIP -> Component.translatable("mcaconversations.journal.sort.bond");
            default -> Component.translatable("mcaconversations.journal.sort.recent");
        };
    }

    private void drawHeaderPlaque(GuiGraphics g, int panelX, int panelY, int panelW, int mouseX, int mouseY) {
        String titleStr = this.title.getString();
        int plaqueW = Math.min(panelW - 76, Math.max(124, this.font.width(titleStr) + 34));
        int plaqueX = panelX + (panelW - plaqueW) / 2;
        int plaqueY = Math.max(2, panelY - 9);
        Rect plaque = new Rect(plaqueX, plaqueY, plaqueW, 20);

        CinematicNineSlice.blitNineSlice(g, CinematicTextures.NAMEPLATE_FRAME, 36, 24, 8,
                plaque.x(), plaque.y(), plaque.width(), plaque.height(), 1.0F);

        boolean hasConflict = JournalSurfaceBridge.hasKeyConflict(this.minecraft, SocialJournalKeybind.OPEN_JOURNAL);
        int conflictReserve = hasConflict ? 14 : 0;
        int contentW = 16 + 5 + this.font.width(titleStr) + conflictReserve;
        int startX = plaque.x() + Math.max(8, (plaque.width() - contentW) / 2);
        CinematicNineSlice.blitSprite(g, CinematicTextures.ICONS,
                startX, plaque.y() + (plaque.height() - 16) / 2, 16, 16,
                Icon.SOCIAL_JOURNAL.u(), Icon.SOCIAL_JOURNAL.v(),
                CinematicTextures.ICON_SIZE, CinematicTextures.ICON_SIZE,
                CinematicTextures.ICON_ATLAS_SIZE, CinematicTextures.ICON_ATLAS_SIZE, 1.0F);
        int maxTextW = Math.max(24, plaque.x() + plaque.width() - 8 - conflictReserve - (startX + 21));
        String shown = clampString(this.font, titleStr, maxTextW);
        int textX = startX + 21;
        int textY = DialogueChoiceLayout.centeredTextY(plaque, this.font.lineHeight);
        g.drawString(this.font, shown, textX, textY, CinematicPalette.SPEAKER_GOLD, true);

        if (hasConflict) {
            int warnX = Math.min(plaque.x() + plaque.width() - 14, textX + this.font.width(shown) + 4);
            int warnY = plaque.y() + (plaque.height() - 11) / 2;
            Rect warnBadge = new Rect(warnX, warnY, 11, 11);
            g.fill(warnBadge.x(), warnBadge.y(), warnBadge.x() + warnBadge.width(),
                    warnBadge.y() + warnBadge.height(), 0xCC3B2B14);
            g.renderOutline(warnBadge.x(), warnBadge.y(), warnBadge.width(), warnBadge.height(), 0xFFE3C07B);
            g.drawString(this.font, "!", warnBadge.x() + 4,
                    DialogueChoiceLayout.centeredTextY(warnBadge, this.font.lineHeight), 0xFFF0D58C, false);
            if (plaque.contains(mouseX, mouseY) || warnBadge.contains(mouseX, mouseY)) {
                pendingTooltip = Component.translatable("mcaconversations.journal.key_conflict_hint");
            }
        }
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
                sync == null ? 0 : sync.knownCount(),
                sync == null ? 0 : sync.pendingInvitations(),
                sync == null ? 0 : sync.unreadLetters(),
                0,
                rSync == null ? 0 : rSync.returnCards().size()
        };

        List<Integer> visible = visibleTabs(rSync);
        int visibleCount = Math.max(1, visible.size());
        int tabsX = panelX + 10;
        int tabsW = panelW - 20;
        int gap = 4;
        int tabW = (tabsW - gap * (visibleCount - 1)) / visibleCount;
        int tabY = panelY + 16;
        int tabH = 22;
        boolean compact = tabW < 72;

        for (int slot = 0; slot < visibleCount; slot++) {
            int i = visible.get(slot);
            int x = tabsX + slot * (tabW + gap);
            int w = (slot == visibleCount - 1) ? (tabsX + tabsW - x) : tabW;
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
            boolean hasData = (activeTab == TAB_STANDING || activeTab == TAB_SUMMARY) ? (rSync != null) : (sync != null);
            Component emptyMsg = emptyMessageForTab(hasData);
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
                        || "promised".equals(n.relationshipLabelKey())
                        || "romantic_partner".equals(n.relationshipLabelKey()) || "family_member".equals(n.relationshipLabelKey())
                        ? Icon.FAMILY_HEARTH : Icon.PEOPLE_TRIO);
                String rel = Component.translatable("mcaconversations.relationship.prose." + n.relationshipLabelKey()).getString();
                String prof = localizeProfession(n.profession());
                String sub = n.deceased()
                        ? rel + " · " + Component.translatable("mcaconversations.journal.in_memory").getString()
                        : (prof.isBlank() ? rel : rel + " · " + prof);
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
                String stateLabel = localizeInvitationState(inv.stateKey());
                String whoOrPlace = !inv.issuerName().isBlank() ? displayNameLabel(inv.issuerName())
                        : (!inv.settlementName().isBlank() ? inv.settlementName()
                                : Component.translatable("mcaconversations.journal.day_short",
                                        Long.toString(inv.expiryDay())).getString());
                String sub = stateLabel + " · " + whoOrPlace;
                items.add(new MasterItem(i, icon, title, sub, "pending".equals(inv.stateKey())));
            }
        } else if (activeTab == TAB_LETTERS && sync != null) {
            for (int i = 0; i < sync.letters().size(); i++) {
                SocialJournalSyncS2CPacket.LetterEntry l = sync.letters().get(i);
                String subject = localizeComponent(l.subjectKey()).getString();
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
                String band = localizeStandingBand(st.bandKey());
                items.add(new MasterItem(i, icon, title, band, false));
            }
        } else if (activeTab == TAB_SUMMARY && rSync != null) {
            for (int i = 0; i < rSync.returnCards().size(); i++) {
                var card = rSync.returnCards().get(i);
                String title = Component.translatable("mcaconversations.journal.summary_header",
                        Integer.toString(i + 1), Integer.toString(rSync.returnCards().size())).getString();
                items.add(new MasterItem(i, Icon.SHARED_HISTORY, title, resolveReturnCardText(card).getString(), false));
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

        // Render framed speaker portrait at top-right on People tab when a contact is selected.
        boolean showPortrait = activeTab == TAB_PEOPLE && sync != null && !sync.notes().isEmpty() && page.width() >= 150;
        int portraitSize = 32;
        if (showPortrait) {
            var n = sync.notes().get(Math.min(selectedIndex, sync.notes().size() - 1));
            Rect portraitRect = new Rect(page.x() + page.width() - padX - portraitSize - 4,
                    page.y() + padTop, portraitSize, portraitSize);
            CinematicNineSlice.blitNineSlice(g, CinematicTextures.NAMEPLATE_FRAME, 36, 24, 6,
                    portraitRect.x(), portraitRect.y(), portraitRect.width(), portraitRect.height(), 0.92F);
            LivingEntity liveEntity = n.deceased() ? null : findLoadedClientEntity(n.villagerId());
            SpeakerPortraitRenderer.render(g, portraitRect, 2, liveEntity);
        }

        int textAreaW = Math.max(40, page.width() - padX * 2 - 8);
        int headerWrapW = showPortrait ? Math.max(40, textAreaW - portraitSize - 10) : textAreaW;
        Rect viewport = new Rect(page.x() + padX, page.y() + padTop,
                page.width() - padX * 2, Math.max(24, page.height() - padTop - padBot));
        lastDetailViewport = viewport;

        List<DetailParagraph> paragraphs = buildDetailParagraphs(sync, rSync, textAreaW, headerWrapW);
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

    private UUID armedKeyboardInviteId;
    private DetailCacheKey detailCacheKey;
    private List<DetailParagraph> cachedDetailParagraphs;

    private record DetailCacheKey(int tab, int selectedIndex, int width, int headerWidth,
                                  int syncIdentity, int rSyncIdentity, boolean awaitingSync,
                                  boolean serverEnabled, boolean clientEnabled,
                                  int resGen, String searchQuery, int filterMode, int sortMode) {
    }

    @Nullable
    private LivingEntity findLoadedClientEntity(@Nullable UUID canonicalId) {
        if (canonicalId == null || this.minecraft == null || this.minecraft.level == null) {
            return null;
        }
        Entity direct = dev.otectus.mcaconversations.client.ClientPresentation
                .findLoadedEntity(this.minecraft.level, canonicalId);
        if (direct instanceof LivingEntity living && living.isAlive()) {
            return living;
        }
        for (Entity e : this.minecraft.level.entitiesForRendering()) {
            if (!(e instanceof LivingEntity living) || !living.isAlive()) {
                continue;
            }
            if (canonicalId.equals(living.getUUID())) {
                return living;
            }
            Entity body = MobCompatClientBridge.visibleBodyOf(living);
            if (body != null && canonicalId.equals(body.getUUID())) {
                return living;
            }
        }
        return null;
    }

    private List<DetailParagraph> buildDetailParagraphs(
            @Nullable SocialJournalSyncS2CPacket sync,
            @Nullable SocialRunecraftSyncS2CPacket rSync,
            int width,
            int headerWidth) {
        DetailCacheKey key = new DetailCacheKey(
                activeTab, selectedIndex, width, headerWidth,
                System.identityHashCode(sync), System.identityHashCode(rSync),
                ClientSocialSink.isAwaitingSync(),
                dev.otectus.mcaconversations.McaConversationsConfig.enableSocialJournal(),
                dev.otectus.mcaconversations.McaConversationsConfig.socialJournalEnabled(),
                dev.otectus.mcaconversations.client.ClientUiResourceGeneration.current(),
                searchQuery, filterMode, sortMode);
        if (key.equals(detailCacheKey) && cachedDetailParagraphs != null) {
            return cachedDetailParagraphs;
        }
        List<DetailParagraph> built = buildDetailParagraphsUncached(sync, rSync, width, headerWidth);
        detailCacheKey = key;
        cachedDetailParagraphs = built;
        return built;
    }

    private List<DetailParagraph> buildDetailParagraphsUncached(
            @Nullable SocialJournalSyncS2CPacket sync,
            @Nullable SocialRunecraftSyncS2CPacket rSync,
            int width,
            int headerWidth) {
        List<DetailParagraph> out = new ArrayList<>();
        if (activeTab == TAB_STANDING) {
            if (rSync == null || rSync.standingEntries().isEmpty()) {
                addParagraph(out, emptyMessageForTab(rSync != null),
                        width, CinematicPalette.PARCHMENT_INK_MUTED, 4);
                return out;
            }
            Component scopeHeader = rSync.activeSettlementName().isBlank()
                    ? Component.translatable("mcaconversations.journal.standing.regional")
                    : Component.translatable("mcaconversations.journal.standing.in_settlement", rSync.activeSettlementName());
            addParagraph(out, scopeHeader, width, CinematicPalette.PARCHMENT_INK_MUTED, 4);

            var st = rSync.standingEntries().get(Math.min(selectedIndex, rSync.standingEntries().size() - 1));
            addParagraph(out, Component.translatable("mcaconversations.standing.audience." + st.audienceKey()),
                    width, CinematicPalette.PARCHMENT_INK, 3);
            addParagraph(out, Component.literal(localizeStandingBand(st.bandKey())),
                    width, 0xFF3F2914, 5);
            if (!st.reasonKey().isBlank()) {
                addParagraph(out, localizeComponent(st.reasonKey()), width, CinematicPalette.PARCHMENT_INK, 5);
            }
            if (st.confidentialTrustSeparated()
                    && dev.otectus.mcaconversations.social.standing.SixAudienceStandingResolver
                            .isAdverseStandingBand(st.bandKey())) {
                addParagraph(out, Component.translatable("mcaconversations.journal.standing.personal_trust_kept"),
                        width, 0xFF355D35, 5);
            }
            if (!rSync.mutedSettlements().isEmpty()) {
                addParagraph(out, Component.translatable("mcaconversations.journal.muted_settlements",
                                String.join(", ", rSync.mutedSettlements())),
                        width, CinematicPalette.PARCHMENT_INK_MUTED, 4);
            }
            return out;
        }
        if (activeTab == TAB_SUMMARY) {
            if (rSync == null || rSync.returnCards().isEmpty()) {
                addParagraph(out, emptyMessageForTab(rSync != null),
                        width, CinematicPalette.PARCHMENT_INK_MUTED, 4);
                return out;
            }
            var card = rSync.returnCards().get(Math.min(selectedIndex, rSync.returnCards().size() - 1));
            addParagraph(out, Component.translatable("mcaconversations.journal.summary_header",
                            Integer.toString(selectedIndex + 1), Integer.toString(rSync.returnCards().size())),
                    width, CinematicPalette.PARCHMENT_INK, 5);
            addParagraph(out, resolveReturnCardText(card), width, CinematicPalette.PARCHMENT_INK, 5);
            if (card.recordedDay() >= 0L) {
                addParagraph(out, Component.translatable("mcaconversations.journal.day_label",
                                Long.toString(card.recordedDay())),
                        width, CinematicPalette.PARCHMENT_INK_MUTED, 3);
            }
            return out;
        }
        if (sync == null) {
            addParagraph(out, emptyMessageForTab(false),
                    width, CinematicPalette.PARCHMENT_INK_MUTED, 4);
            return out;
        }
        if (activeTab == TAB_PEOPLE) {
            if (sync.notes().isEmpty()) {
                Component msg = (!searchQuery.isEmpty() || filterMode != SocialJournalService.FILTER_ALL)
                        ? Component.translatable("mcaconversations.journal.no_matches")
                        : Component.translatable("mcaconversations.journal.no_people");
                addParagraph(out, msg, width, CinematicPalette.PARCHMENT_INK_MUTED, 4);
                return out;
            }
            var n = sync.notes().get(Math.min(selectedIndex, sync.notes().size() - 1));
            String personName = displayNameLabel(n.displayName());
            Component heading = n.deceased()
                    ? Component.literal(personName + " [")
                    .append(Component.translatable("mcaconversations.journal.in_memory"))
                    .append("]")
                    : Component.literal(personName);
            addParagraph(out, heading, headerWidth, CinematicPalette.PARCHMENT_INK, 3);

            Component subtitle = Component.translatable("mcaconversations.relationship.prose." + n.relationshipLabelKey());
            String profLabel = localizeProfession(n.profession());
            if (!profLabel.isBlank()) {
                subtitle = subtitle.copy().append(" · ").append(profLabel);
            }
            addParagraph(out, subtitle, headerWidth, 0xFF3F2914, 4);

            addParagraph(out, Component.translatable("mcaconversations.journal.summary_counts",
                            Integer.toString(sync.knownCount()),
                            Integer.toString(sync.friendsCount()),
                            Integer.toString(sync.familyCount())),
                    headerWidth, CinematicPalette.PARCHMENT_INK_MUTED, 4);

            if (sync.pageCount() > 1) {
                addParagraph(out, Component.translatable("mcaconversations.journal.page_info",
                                Integer.toString(sync.pageIndex() + 1),
                                Integer.toString(sync.pageCount()),
                                Integer.toString(sync.knownCount())),
                        width, CinematicPalette.PARCHMENT_INK_MUTED, 3);
            }
            if (ClientSocialSink.isAwaitingSync()) {
                addParagraph(out, Component.translatable("mcaconversations.journal.switching_page"),
                        width, CinematicPalette.PARCHMENT_INK_MUTED, 3);
            }

            if (!n.settlementName().isBlank()) {
                addParagraph(out, Component.translatable("mcaconversations.journal.settlement", n.settlementName()),
                        width, CinematicPalette.PARCHMENT_INK_MUTED, 3);
            }
            if (n.firstMetDay() >= 0L || n.lastSpokenDay() >= 0L) {
                if (n.firstMetDay() >= 0L && n.lastSpokenDay() >= 0L) {
                    addParagraph(out, Component.translatable("mcaconversations.journal.met_and_spoken",
                                    Long.toString(n.firstMetDay()), Long.toString(n.lastSpokenDay())),
                            width, CinematicPalette.PARCHMENT_INK_MUTED, 3);
                } else if (n.firstMetDay() >= 0L) {
                    addParagraph(out, Component.translatable("mcaconversations.journal.first_met",
                                    Long.toString(n.firstMetDay())),
                            width, CinematicPalette.PARCHMENT_INK_MUTED, 3);
                } else {
                    addParagraph(out, Component.translatable("mcaconversations.journal.last_spoken",
                                    Long.toString(n.lastSpokenDay())),
                            width, CinematicPalette.PARCHMENT_INK_MUTED, 3);
                }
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
                List<String> formattedFamily = new ArrayList<>(n.familyLinks().size());
                for (String raw : n.familyLinks()) {
                    formattedFamily.add(formatFamilyLink(raw));
                }
                addParagraph(out, Component.translatable("mcaconversations.journal.family",
                                String.join(", ", formattedFamily)),
                        width, CinematicPalette.PARCHMENT_INK_MUTED, 4);
            }
            if (!n.milestoneKeys().isEmpty()) {
                addParagraph(out, Component.translatable("mcaconversations.journal.milestones").copy().append(":"),
                        width, 0xFF3F2914, 2);
                for (String mKey : n.milestoneKeys()) {
                    addParagraph(out, Component.literal("★ ").append(localizeComponent(mKey)),
                            width, 0xFF355D35, 2);
                }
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
                    width, CinematicPalette.PARCHMENT_INK, 3);
            if (!inv.issuerName().isBlank()) {
                addParagraph(out, Component.translatable("mcaconversations.journal.invite_from",
                                displayNameLabel(inv.issuerName())),
                        width, 0xFF3F2914, 3);
            }
            if (sync.invitesPageCount() > 1) {
                addParagraph(out, Component.translatable("mcaconversations.journal.page_info_entries",
                                Integer.toString(sync.invitesPageIndex() + 1),
                                Integer.toString(sync.invitesPageCount())),
                        width, CinematicPalette.PARCHMENT_INK_MUTED, 3);
            }
            if (ClientSocialSink.isAwaitingSync()) {
                addParagraph(out, Component.translatable("mcaconversations.journal.switching_page"),
                        width, CinematicPalette.PARCHMENT_INK_MUTED, 3);
            }
            addParagraph(out, Component.translatable("mcaconversations.journal.invite_state",
                            localizeInvitationState(inv.stateKey()), Long.toString(inv.expiryDay())),
                    width, 0xFF3F2914, 4);
            if (!inv.settlementName().isBlank()) {
                addParagraph(out, Component.translatable("mcaconversations.journal.settlement", inv.settlementName()),
                        width, CinematicPalette.PARCHMENT_INK_MUTED, 3);
            }
            if (!inv.locationHint().isBlank()) {
                addParagraph(out, Component.translatable("mcaconversations.journal.invite_location", inv.locationHint()),
                        width, CinematicPalette.PARCHMENT_INK_MUTED, 3);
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
        if (sync.lettersPageCount() > 1) {
            addParagraph(out, Component.translatable("mcaconversations.journal.page_info_entries",
                            Integer.toString(sync.lettersPageIndex() + 1),
                            Integer.toString(sync.lettersPageCount())),
                    width, CinematicPalette.PARCHMENT_INK_MUTED, 3);
        }
        if (ClientSocialSink.isAwaitingSync()) {
            addParagraph(out, Component.translatable("mcaconversations.journal.switching_page"),
                    width, CinematicPalette.PARCHMENT_INK_MUTED, 3);
        }
        addParagraph(out, localizeComponent(l.subjectKey()), width, CinematicPalette.PARCHMENT_INK, 6);
        addParagraph(out, localizeComponent(l.bodyKey()), width, CinematicPalette.PARCHMENT_INK, 6);
        if (!l.replyKey().isBlank()) {
            addParagraph(out, Component.empty().append(UiSymbols.glyph("✓")).append(" ")
                            .append(localizeReplyKey(l.replyKey())),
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

    private void requestPeopleQueryChange(int notesPage) {
        selectedIndex = 0;
        listScroll = 0;
        detailScroll = 0;
        SocialJournalSyncS2CPacket sync = ClientSocialSink.latestSync().orElse(null);
        int invPage = sync == null ? ClientSocialSink.requestedInvitesPage() : sync.invitesPageIndex();
        int letPage = sync == null ? ClientSocialSink.requestedLettersPage() : sync.lettersPageIndex();
        JournalSurfaceBridge.requestQuerySync(this.minecraft, notesPage, invPage, letPage,
                searchQuery, filterMode, sortMode);
    }

    private void requestPageChange(int notesPage, int invitesPage, int lettersPage) {
        selectedIndex = 0;
        listScroll = 0;
        detailScroll = 0;
        JournalSurfaceBridge.requestQuerySync(this.minecraft, notesPage, invitesPage, lettersPage,
                searchQuery, filterMode, sortMode);
    }

    /** Asks the server to start something, and closes the journal so its choices in chat are visible. */
    private void startActivity(java.util.UUID targetId, String step) {
        ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                SocialJournalActionC2SPacket.Action.ACTIVITY_STEP, Optional.of(targetId), step));
        this.onClose();
    }

    /** Whether to offer a game at all; the server decides whether it may start. */
    private boolean isWithinPlayReach(java.util.UUID villagerId) {
        if (this.minecraft == null || this.minecraft.level == null || this.minecraft.player == null) {
            return false;
        }
        for (net.minecraft.world.entity.Entity entity : this.minecraft.level.getEntities(
                this.minecraft.player, this.minecraft.player.getBoundingBox().inflate(16.0D))) {
            if (villagerId.equals(entity.getUUID())) {
                return entity.isAlive();
            }
        }
        return false;
    }

    private List<ActionSpec> buildTabActions(
            @Nullable SocialJournalSyncS2CPacket sync,
            @Nullable SocialRunecraftSyncS2CPacket rSync) {
        List<ActionSpec> out = new ArrayList<>();
        if (isActiveTabTimedOut()) {
            out.add(new ActionSpec(Icon.SHARED_HISTORY,
                    Component.translatable("mcaconversations.journal.action.retry"),
                    true,
                    () -> JournalSurfaceBridge.requestQuerySync(this.minecraft,
                            ClientSocialSink.requestedNotesPage(),
                            ClientSocialSink.requestedInvitesPage(),
                            ClientSocialSink.requestedLettersPage(),
                            searchQuery, filterMode, sortMode)));
            boolean missing = (activeTab == TAB_STANDING || activeTab == TAB_SUMMARY) ? (rSync == null) : (sync == null);
            if (missing) {
                return out;
            }
        }
        var runningActivity = ClientSocialSink.activeActivity().orElse(null);
        if (sync != null && activeTab == TAB_PEOPLE && !sync.notes().isEmpty()) {
            var note = sync.notes().get(Math.min(selectedIndex, sync.notes().size() - 1));
            if (runningActivity != null) {
                if (runningActivity.hostVillagerId().map(note.villagerId()::equals).orElse(true)) {
                    out.add(new ActionSpec(Icon.VERB_DECLINE,
                            Component.translatable("mcaconversations.activity.button.stop"),
                            false,
                            () -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                                    SocialJournalActionC2SPacket.Action.ACTIVITY_CANCEL,
                                    Optional.of(runningActivity.sessionId()), Integer.toString(runningActivity.progressSteps())))));
                }
            } else if (isWithinPlayReach(note.villagerId())) {
                out.add(new ActionSpec(Icon.ACTIVITIES,
                        Component.translatable("mcaconversations.journal.action.play_chess"),
                        false,
                        () -> startActivity(note.villagerId(), SocialJournalActionC2SPacket.STEP_PLAY_CHESS)));
                out.add(new ActionSpec(Icon.ACTIVITIES,
                        Component.translatable("mcaconversations.journal.action.play_dice"),
                        false,
                        () -> startActivity(note.villagerId(), SocialJournalActionC2SPacket.STEP_PLAY_DICE)));
            }
        }
        if (sync != null && activeTab == TAB_PEOPLE && sync.pageCount() > 1) {
            if (sync.pageIndex() > 0) {
                int prev = sync.pageIndex() - 1;
                out.add(new ActionSpec(Icon.VERB_LEAVE,
                        Component.translatable("mcaconversations.journal.action.prev_page"),
                        false,
                        () -> requestPageChange(prev, sync.invitesPageIndex(), sync.lettersPageIndex())));
            }
            if (sync.pageIndex() + 1 < sync.pageCount()) {
                int next = sync.pageIndex() + 1;
                out.add(new ActionSpec(Icon.VERB_ACCEPT,
                        Component.translatable("mcaconversations.journal.action.next_page"),
                        false,
                        () -> requestPageChange(next, sync.invitesPageIndex(), sync.lettersPageIndex())));
            }
        } else if (sync != null && activeTab == TAB_INVITES) {
            if (!sync.invitations().isEmpty()) {
                var inv = sync.invitations().get(Math.min(selectedIndex, sync.invitations().size() - 1));
                if ("pending".equals(inv.stateKey()) || "postponed".equals(inv.stateKey())) {
                    out.add(new ActionSpec(Icon.VERB_ACCEPT,
                            Component.translatable("mcaconversations.journal.action.accept"),
                            true,
                            () -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                                    SocialJournalActionC2SPacket.Action.INVITATION_ACCEPT,
                                    Optional.of(inv.invitationId()), ""))));
                    out.add(new ActionSpec(Icon.REGRETS_HOURGLASS,
                            Component.translatable("mcaconversations.journal.action.postpone"),
                            false,
                            () -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                                    SocialJournalActionC2SPacket.Action.INVITATION_POSTPONE,
                                    Optional.of(inv.invitationId()), ""))));
                    out.add(new ActionSpec(Icon.VERB_DECLINE,
                            Component.translatable("mcaconversations.journal.action.decline"),
                            false,
                            () -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                                    SocialJournalActionC2SPacket.Action.INVITATION_DECLINE,
                                    Optional.of(inv.invitationId()), ""))));
                } else if ("accepted".equals(inv.stateKey())) {
                    if (runningActivity != null) {
                        out.add(new ActionSpec(Icon.VERB_DECLINE,
                                Component.translatable("mcaconversations.activity.button.stop"),
                                false,
                                () -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                                        SocialJournalActionC2SPacket.Action.ACTIVITY_CANCEL,
                                        Optional.of(runningActivity.sessionId()), Integer.toString(runningActivity.progressSteps())))));
                    } else {
                        out.add(new ActionSpec(Icon.VERB_ACCEPT,
                                Component.translatable("mcaconversations.journal.action.begin"),
                                true,
                                () -> startActivity(inv.invitationId(), SocialJournalActionC2SPacket.STEP_BEGIN)));
                        out.add(new ActionSpec(Icon.VERB_DECLINE,
                                Component.translatable("mcaconversations.journal.action.cancel"),
                                false,
                                () -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                                        SocialJournalActionC2SPacket.Action.INVITATION_DECLINE,
                                        Optional.of(inv.invitationId()), "cancel"))));
                    }
                }
            }
            if (sync.invitesPageCount() > 1) {
                if (sync.invitesPageIndex() > 0) {
                    int prev = sync.invitesPageIndex() - 1;
                    out.add(new ActionSpec(Icon.VERB_LEAVE,
                            Component.translatable("mcaconversations.journal.action.prev_page"),
                            false,
                            () -> requestPageChange(sync.pageIndex(), prev, sync.lettersPageIndex())));
                }
                if (sync.invitesPageIndex() + 1 < sync.invitesPageCount()) {
                    int next = sync.invitesPageIndex() + 1;
                    out.add(new ActionSpec(Icon.VERB_ACCEPT,
                            Component.translatable("mcaconversations.journal.action.next_page"),
                            false,
                            () -> requestPageChange(sync.pageIndex(), next, sync.lettersPageIndex())));
                }
            }
        } else if (sync != null && activeTab == TAB_LETTERS) {
            if (!sync.letters().isEmpty()) {
                var letter = sync.letters().get(Math.min(selectedIndex, sync.letters().size() - 1));
                boolean canClaim = letter.hasAttachment() && !letter.attachmentClaimed();
                if (canClaim) {
                    out.add(new ActionSpec(Icon.GIFT,
                            Component.translatable("mcaconversations.journal.action.claim"),
                            true,
                            () -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                                    SocialJournalActionC2SPacket.Action.LETTER_CLAIM_ATTACHMENT,
                                    Optional.of(letter.letterId()), "claim"))));
                }
                if (letter.replyKey().isBlank()) {
                    out.add(new ActionSpec(Icon.VERB_THANKS,
                            Component.translatable("mcaconversations.journal.action.reply"),
                            !canClaim,
                            () -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                                    SocialJournalActionC2SPacket.Action.LETTER_REPLY,
                                    Optional.of(letter.letterId()),
                                    "mcaconversations.journal.letter.reply.warm_thanks"))));
                }
                if (letter.replyKey().isBlank() && letter.lateEligible()) {
                    out.add(new ActionSpec(Icon.SHAKE_HAND,
                            Component.translatable("mcaconversations.journal.action.late_pivot"),
                            false,
                            () -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                                    SocialJournalActionC2SPacket.Action.LETTER_LATE_PIVOT,
                                    Optional.of(letter.letterId()),
                                    "acknowledge_warmly"))));
                }
            }
            if (sync.lettersPageCount() > 1) {
                if (sync.lettersPageIndex() > 0) {
                    int prev = sync.lettersPageIndex() - 1;
                    out.add(new ActionSpec(Icon.VERB_LEAVE,
                            Component.translatable("mcaconversations.journal.action.prev_page"),
                            false,
                            () -> requestPageChange(sync.pageIndex(), sync.invitesPageIndex(), prev)));
                }
                if (sync.lettersPageIndex() + 1 < sync.lettersPageCount()) {
                    int next = sync.lettersPageIndex() + 1;
                    out.add(new ActionSpec(Icon.VERB_ACCEPT,
                            Component.translatable("mcaconversations.journal.action.next_page"),
                            false,
                            () -> requestPageChange(sync.pageIndex(), sync.invitesPageIndex(), next)));
                }
            }
        } else if (activeTab == TAB_STANDING && rSync != null) {
            Component dndLabel = rSync.doNotDisturb()
                    ? Component.translatable("mcaconversations.journal.action.dnd_on")
                    : Component.translatable("mcaconversations.journal.action.dnd_off");
            out.add(new ActionSpec(Icon.SET_MUTE, dndLabel, false,
                    () -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                            SocialJournalActionC2SPacket.Action.QUIET_PREF_UPDATE,
                            Optional.empty(), "toggle_dnd"))));
            Component quietHoursLabel = rSync.quietHoursOnly()
                    ? Component.translatable("mcaconversations.journal.action.quiet_hours_on")
                    : Component.translatable("mcaconversations.journal.action.quiet_hours_off");
            out.add(new ActionSpec(Icon.CAMPFIRE_NIGHT, quietHoursLabel, false,
                    () -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                            SocialJournalActionC2SPacket.Action.QUIET_PREF_UPDATE,
                            Optional.empty(), "toggle_quiet_hours"))));
        } else if (activeTab == TAB_SUMMARY && rSync != null && !rSync.returnCards().isEmpty()) {
            var card = rSync.returnCards().get(Math.min(selectedIndex, rSync.returnCards().size() - 1));
            out.add(new ActionSpec(Icon.VERB_LEAVE,
                    Component.translatable("mcaconversations.journal.action.dismiss"),
                    true,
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
        int tabCount = visibleTabs(ClientSocialSink.latestRunecraftSync().orElse(null)).size();
        String[] caps = {"1-" + tabCount, "↑/↓", "Esc"};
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

    private boolean isActiveTabAwaitingSync() {
        return (activeTab == TAB_STANDING || activeTab == TAB_SUMMARY)
                ? ClientSocialSink.isAwaitingRunecraftSync()
                : ClientSocialSink.isAwaitingSync();
    }

    private boolean isActiveTabTimedOut() {
        return (activeTab == TAB_STANDING || activeTab == TAB_SUMMARY)
                ? ClientSocialSink.isRunecraftSyncTimedOut(SYNC_TIMEOUT_NANOS)
                : ClientSocialSink.isSyncTimedOut(SYNC_TIMEOUT_NANOS);
    }

    /**
     * Pure empty-state message resolver distinguishing disabled server/client journal states and
     * sync unavailability from an actually empty contact list.
     */
    public static String resolveEmptyMessageKey(
            int tab,
            boolean serverJournalEnabled,
            boolean clientJournalEnabled,
            boolean hasSync,
            boolean timedOut,
            boolean awaitingSync,
            boolean hasFilterOrSearch) {
        if (!serverJournalEnabled) {
            return "mcaconversations.journal.disabled_server";
        }
        if (!clientJournalEnabled) {
            return "mcaconversations.journal.disabled_client";
        }
        if (!hasSync) {
            if (timedOut) {
                return "mcaconversations.journal.unavailable";
            }
            if (awaitingSync) {
                return "mcaconversations.journal.loading";
            }
            return "mcaconversations.journal.empty";
        }
        return switch (tab) {
            case TAB_PEOPLE -> hasFilterOrSearch
                    ? "mcaconversations.journal.no_matches"
                    : "mcaconversations.journal.no_people";
            case TAB_INVITES -> "mcaconversations.journal.no_invitations";
            case TAB_LETTERS -> "mcaconversations.journal.no_letters";
            case TAB_STANDING -> "mcaconversations.journal.no_standing";
            default -> "mcaconversations.journal.no_summary";
        };
    }

    private Component emptyMessageForTab(boolean hasSync) {
        boolean hasFilter = !searchQuery.isEmpty() || filterMode != SocialJournalService.FILTER_ALL;
        return Component.translatable(resolveEmptyMessageKey(
                activeTab,
                dev.otectus.mcaconversations.McaConversationsConfig.enableSocialJournal(),
                dev.otectus.mcaconversations.McaConversationsConfig.socialJournalEnabled(),
                hasSync,
                isActiveTabTimedOut(),
                isActiveTabAwaitingSync(),
                hasFilter));
    }

    private static Component resolveReturnCardText(SocialRunecraftSyncS2CPacket.ReturnCardEntry card) {
        if (card.templateKey() != null && !card.templateKey().isBlank() && I18n.exists(card.templateKey())) {
            Component actor = displayNameComponent(card.actorLabel());
            Component detail = localizeComponent(card.detailKey());
            if (!card.settlementLabel().isBlank()) {
                return Component.translatable(card.templateKey(), actor, card.settlementLabel(), detail);
            }
            return Component.translatable(card.templateKey(), actor, detail);
        }
        return Component.literal(card.proseLine());
    }

    private static Component displayNameComponent(String name) {
        if (name == null || name.isBlank()) {
            return Component.translatable("mcaconversations.journal.villager_fallback");
        }
        if ("mcaconversations.townstead.someone".equals(name) || I18n.exists(name)) {
            return Component.translatable(name);
        }
        return Component.literal(name);
    }

    private static String displayNameLabel(String name) {
        return displayNameComponent(name).getString();
    }

    private static String localizeStandingBand(String rawBand) {
        if (rawBand == null || rawBand.isBlank()) {
            return "";
        }
        String key = "mcaconversations.standing.band." + rawBand.trim().toLowerCase(Locale.ROOT);
        if (I18n.exists(key)) {
            return I18n.get(key);
        }
        return localizeOrFormat(rawBand);
    }

    private static String localizeInvitationState(String rawState) {
        if (rawState == null || rawState.isBlank()) {
            return "";
        }
        String key = "mcaconversations.invitation.state." + rawState.trim().toLowerCase(Locale.ROOT);
        if (I18n.exists(key)) {
            return I18n.get(key);
        }
        return formatToken(rawState);
    }

    private static String localizeProfession(String rawProf) {
        if (rawProf == null || rawProf.isBlank()) {
            return "";
        }
        String norm = rawProf.trim().toLowerCase(Locale.ROOT);
        if ("villager".equals(norm) || "none".equals(norm)) {
            return Component.translatable("mcaconversations.journal.villager_fallback").getString();
        }
        String mcKey = "entity.minecraft.villager." + norm;
        if (I18n.exists(mcKey)) {
            return I18n.get(mcKey);
        }
        String mcaKey = "entity.minecraft.villager.mca." + norm;
        if (I18n.exists(mcaKey)) {
            return I18n.get(mcaKey);
        }
        return formatToken(norm);
    }

    private static Component localizeReplyKey(String rawReply) {
        if ("warm_thanks".equals(rawReply)) {
            return Component.translatable("mcaconversations.journal.letter.reply.warm_thanks");
        }
        if ("acknowledge_warmly".equals(rawReply)) {
            return Component.translatable("mcaconversations.journal.letter.reply.acknowledge_warmly");
        }
        return localizeComponent(rawReply);
    }

    private static String formatFamilyLink(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        int colon = raw.indexOf(':');
        if (colon > 0 && colon + 1 < raw.length()) {
            String rel = raw.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String who = raw.substring(colon + 1).trim();
            String key = "mcaconversations.journal.family_rel." + rel;
            if (I18n.exists(key)) {
                return Component.translatable(key, displayNameLabel(who)).getString();
            }
        }
        return raw;
    }

    private static Component localizeComponent(String raw) {
        if (raw == null || raw.isBlank()) {
            return Component.empty();
        }
        if (I18n.exists(raw)) {
            return Component.translatable(raw);
        }
        if (dev.otectus.mcaconversations.compat.AudienceTextSanitizer.containsTranslationKey(raw)
                || raw.startsWith("mcaconversations.") || raw.startsWith("gui.")) {
            return Component.literal(CinematicLabelResolver.resolveAudienceText(raw));
        }
        return Component.literal(raw);
    }

    private static String localizeOrFormat(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        if (I18n.exists(raw)) {
            return I18n.get(raw);
        }
        if (dev.otectus.mcaconversations.compat.AudienceTextSanitizer.containsTranslationKey(raw)) {
            return CinematicLabelResolver.resolveAudienceText(raw);
        }
        return formatToken(raw);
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
        return displayNameLabel(letter.senderName());
    }
}
