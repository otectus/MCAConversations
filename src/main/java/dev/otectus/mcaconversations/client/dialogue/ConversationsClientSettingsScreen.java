package dev.otectus.mcaconversations.client.dialogue;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.McaConversationsConfig.DialogueMenuStyle;
import dev.otectus.mcaconversations.UiSymbols;
import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicDialogueKeybinds;
import dev.otectus.mcaconversations.client.dialogue.cinematic.McaClientScreenBridge;
import dev.otectus.mcaconversations.client.journal.JournalSurfaceBridge;
import dev.otectus.mcaconversations.client.journal.SocialJournalKeybind;
import dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver;
import dev.otectus.mcaconversations.client.townstead.TownsteadClientV1;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Accessible, GUI-scale-safe client settings screen for dialogue menu host selection
 * ({@code MCA: Conversations} vs {@code Townstead RPG}), dialogue presentation style
 * ({@code Cinematic}, {@code Responsive}, {@code Minimal}, {@code Original MCA}), single-click
 * style recovery, and presentation preferences.
 *
 * <p>Reachable from Mods -> Config, the rebindable {@code Conversation Settings} keybind,
 * {@code /conversations client settings}, and in-dialogue settings menus.
 */
public final class ConversationsClientSettingsScreen extends Screen {

    private static final int ROW_HEIGHT = 22;
    private static final int FOOTER_HEIGHT = 34;

    private static final int COLOR_TEXT_HEADER = 0xFFE8E2D4;
    private static final int COLOR_STATUS_OK = 0xFFB8D4A8;
    private static final int COLOR_STATUS_WARN = 0xFFE3C07B;
    private static final int COLOR_NOTE = 0xFFC5BFA8;
    private static final int COLOR_BANNER = 0xFFF0D58C;

    private final @Nullable Screen parent;
    private final PresentationSettings settings = new PresentationSettings(ConfigPresentationStore.INSTANCE);

    private int rowScroll;
    private int maxVisibleRows = 1;
    private int scrollableCount;
    private boolean resetArmed;
    private @Nullable Component statusBanner;

    private int contentLeft;
    private int contentWidth;
    private int bannerTop;
    private final List<BannerLine> bannerLines = new ArrayList<>();

    private record BannerLine(FormattedCharSequence text, int color) {
    }

    public ConversationsClientSettingsScreen(@Nullable Screen parent) {
        this(parent, null);
    }

    public ConversationsClientSettingsScreen(@Nullable Screen parent, @Nullable Component initialBanner) {
        super(Component.translatable("gui.mcaconversations.settings.screen_title"));
        this.parent = isActiveDialogueScreen(parent) ? null : parent;
        this.statusBanner = initialBanner;
    }

    /**
     * Opens the full settings screen cleanly. If an active dialogue screen is currently open,
     * closes that conversation once first so camera/HUD suppression and server villager holds
     * release immediately rather than lingering behind a non-owned settings screen.
     */
    public static void openClosingActiveDialogue(Minecraft mc, @Nullable Screen activeScreen) {
        if (mc == null) {
            return;
        }
        boolean closedDialogue = false;
        if (activeScreen != null && isActiveDialogueScreen(activeScreen)) {
            closedDialogue = true;
            try {
                activeScreen.onClose();
            } catch (Throwable ignored) {
                mc.setScreen(null);
            }
        }
        Component note = closedDialogue
                ? Component.translatable("gui.mcaconversations.settings.closed_dialogue_note")
                : null;
        Screen returnParent = closedDialogue ? null : activeScreen;
        mc.tell(() -> mc.setScreen(new ConversationsClientSettingsScreen(returnParent, note)));
    }

    private static boolean isActiveDialogueScreen(@Nullable Screen screen) {
        if (screen == null) {
            return false;
        }
        return screen instanceof InteractScreenChoiceHost
                || McaClientScreenBridge.isMcaInteractScreen(screen)
                || TownsteadClientV1.isRpgDialogueScreen(screen)
                || screen instanceof NativeNpcDialogueScreen;
    }

    @Override
    protected void init() {
        clearWidgets();
        bannerLines.clear();

        contentWidth = Math.min(348, Math.max(196, width - 24));
        contentLeft = (width - contentWidth) / 2;

        DialogueMenuResolver.Resolution resolution = settings.dialogueMenuResolution();
        DialogueMenuStyle configuredStyle = settings.configuredStyle();
        DialogueMenuStyle effectiveStyle = settings.effectiveStyle();
        boolean legacyOverride = settings.hasLegacyOverride();

        Component activeMenuLine = DialogueMenuResolver.activeSummary(resolution);
        int menuColor = resolution.isFallback() ? COLOR_STATUS_WARN : COLOR_STATUS_OK;
        addWrappedBanner(activeMenuLine, menuColor);

        Component activeStyleLine = legacyOverride
                ? Component.translatable("gui.mcaconversations.settings.style.legacy_active",
                        PresentationSettings.styleName(configuredStyle),
                        PresentationSettings.styleName(effectiveStyle))
                : Component.translatable("gui.mcaconversations.settings.style.active",
                        PresentationSettings.styleName(effectiveStyle));
        addWrappedBanner(activeStyleLine, legacyOverride ? COLOR_STATUS_WARN : COLOR_NOTE);

        Component note = statusBanner != null ? statusBanner : DialogueMenuResolver.statusNote(resolution);
        if (note != null) {
            int noteColor = statusBanner != null ? COLOR_BANNER
                    : (resolution.isFallback() ? COLOR_STATUS_WARN : COLOR_NOTE);
            addWrappedBanner(note, noteColor);
        }

        String settingsKey = ConversationSettingsKeybind.keyLabel();
        String journalKey = SocialJournalKeybind.OPEN_JOURNAL.isUnbound()
                ? Component.translatable("key.keyboard.unknown").getString()
                : CinematicDialogueKeybinds.keyCapLabel(SocialJournalKeybind.OPEN_JOURNAL, "J");
        boolean journalConflict = JournalSurfaceBridge.hasKeyConflict(minecraft, SocialJournalKeybind.OPEN_JOURNAL);
        Component keysLine = Component.translatable(
                journalConflict
                        ? "gui.mcaconversations.settings.shortcuts_summary_conflict"
                        : "gui.mcaconversations.settings.shortcuts_summary",
                settingsKey,
                journalKey);
        addWrappedBanner(keysLine, journalConflict ? COLOR_STATUS_WARN : COLOR_NOTE);

        bannerTop = 22;
        int bannerHeight = bannerLines.size() * (font.lineHeight + 2);
        int topControlsY = Math.max(28, bannerTop + bannerHeight + 5);

        CycleButton<DialogueMenuResolver.Choice> menuSelector = CycleButton
                .builder(DialogueMenuResolver::choiceLabel)
                .withValues(DialogueMenuResolver.Choice.CONVERSATIONS, DialogueMenuResolver.Choice.TOWNSTEAD_RPG)
                .withInitialValue(resolution.configured())
                .withTooltip(choice -> Tooltip.create(
                        Component.translatable("gui.mcaconversations.settings.dialogue_menu.tooltip")))
                .create(contentLeft, topControlsY, contentWidth, 20,
                        Component.translatable("gui.mcaconversations.settings.dialogue_menu"),
                        (button, value) -> {
                            PresentationSettings.UpdateResult res = settings.selectMenuHost(value, false);
                            DialogueUiSounds.focus();
                            resetArmed = false;
                            statusBanner = res.statusMessage();
                            init();
                        });
        addRenderableWidget(menuSelector);

        int styleSelectorY = topControlsY + 22;
        CycleButton<DialogueMenuStyle> styleSelector = CycleButton
                .builder(PresentationSettings::styleName)
                .withValues(DialogueMenuStyle.values())
                .withInitialValue(effectiveStyle)
                .withTooltip(choice -> Tooltip.create(
                        Component.translatable("gui.mcaconversations.settings.style.tooltip")))
                .create(contentLeft, styleSelectorY, contentWidth, 20,
                        Component.translatable("gui.mcaconversations.settings.style"),
                        (button, value) -> {
                            PresentationSettings.UpdateResult res = settings.selectStyle(value);
                            DialogueUiSounds.focus();
                            resetArmed = false;
                            statusBanner = res.statusMessage();
                            init();
                        });
        addRenderableWidget(styleSelector);

        int listTop = styleSelectorY + 25;
        int listBottom = height - FOOTER_HEIGHT;
        maxVisibleRows = Math.max(1, (listBottom - listTop) / ROW_HEIGHT);

        List<PresentationSettings.Row> allRows = settings.rows();
        List<Integer> displayIndices = new ArrayList<>(allRows.size());
        for (int i = 0; i < allRows.size(); i++) {
            String id = allRows.get(i).id();
            if (!"dialogue_menu".equals(id) && !"style".equals(id)) {
                displayIndices.add(i);
            }
        }

        scrollableCount = displayIndices.size();
        int maxScroll = Math.max(0, scrollableCount - maxVisibleRows);
        rowScroll = Math.max(0, Math.min(rowScroll, maxScroll));

        boolean needsScroll = scrollableCount > maxVisibleRows;
        int rowButtonWidth = needsScroll ? contentWidth - 22 : contentWidth;

        for (int slot = 0; slot < maxVisibleRows && (rowScroll + slot) < scrollableCount; slot++) {
            final int actualIndex = displayIndices.get(rowScroll + slot);
            PresentationSettings.Row row = allRows.get(actualIndex);
            Component buttonText = Component.translatable(
                    "gui.mcaconversations.settings.row_pair", row.label(), row.value());
            Button rowBtn = Button.builder(buttonText, btn -> {
                        int delta = Screen.hasShiftDown() ? -1 : 1;
                        if (settings.cycle(actualIndex, delta)) {
                            DialogueUiSounds.focus();
                            resetArmed = false;
                            statusBanner = null;
                            init();
                        }
                    })
                    .bounds(contentLeft, listTop + slot * ROW_HEIGHT, rowButtonWidth, 20)
                    .build();
            if (row.tooltip() != null) {
                rowBtn.setTooltip(Tooltip.create(row.tooltip()));
            }
            addRenderableWidget(rowBtn);
        }

        if (needsScroll) {
            int scrollX = contentLeft + contentWidth - 18;
            int listAreaHeight = Math.max(44, maxVisibleRows * ROW_HEIGHT - 2);
            Button upBtn = Button.builder(UiSymbols.glyph("^"), btn -> {
                        rowScroll = Math.max(0, rowScroll - 1);
                        init();
                    })
                    .bounds(scrollX, listTop, 18, 20)
                    .build();
            upBtn.active = rowScroll > 0;
            addRenderableWidget(upBtn);

            Button downBtn = Button.builder(UiSymbols.glyph("v"), btn -> {
                        rowScroll = Math.min(maxScroll, rowScroll + 1);
                        init();
                    })
                    .bounds(scrollX, listTop + listAreaHeight - 20, 18, 20)
                    .build();
            downBtn.active = rowScroll < maxScroll;
            addRenderableWidget(downBtn);
        }

        int footerY = height - 26;
        boolean showRestoreStyle = effectiveStyle != McaConversationsConfig.DEFAULT_DIALOGUE_MENU_STYLE
                || legacyOverride;
        if (showRestoreStyle) {
            int gap = 6;
            int thirdW = Math.max(58, (contentWidth - gap * 2) / 3);
            int doneW = contentWidth - (thirdW * 2 + gap * 2);

            Button restoreStyleBtn = Button.builder(
                            Component.translatable("gui.mcaconversations.settings.restore_style"),
                            btn -> {
                                PresentationSettings.UpdateResult res = settings.restoreDefaultStyle();
                                resetArmed = false;
                                DialogueUiSounds.page();
                                statusBanner = res.statusMessage();
                                init();
                            })
                    .bounds(contentLeft, footerY, thirdW, 20)
                    .tooltip(Tooltip.create(
                            Component.translatable("gui.mcaconversations.settings.restore_style.tooltip")))
                    .build();
            addRenderableWidget(restoreStyleBtn);

            Button resetBtn = Button.builder(
                            Component.translatable("gui.mcaconversations.settings.reset"),
                            btn -> onResetPressed())
                    .bounds(contentLeft + thirdW + gap, footerY, thirdW, 20)
                    .build();
            addRenderableWidget(resetBtn);

            Button doneBtn = Button.builder(CommonComponents.GUI_DONE, btn -> onClose())
                    .bounds(contentLeft + (thirdW + gap) * 2, footerY, doneW, 20)
                    .build();
            addRenderableWidget(doneBtn);
        } else {
            int footerBtnWidth = Math.min(164, (contentWidth - 8) / 2);

            Button resetBtn = Button.builder(
                            Component.translatable("gui.mcaconversations.settings.reset"),
                            btn -> onResetPressed())
                    .bounds(contentLeft, footerY, footerBtnWidth, 20)
                    .build();
            addRenderableWidget(resetBtn);

            Button doneBtn = Button.builder(CommonComponents.GUI_DONE, btn -> onClose())
                    .bounds(contentLeft + contentWidth - footerBtnWidth, footerY, footerBtnWidth, 20)
                    .build();
            addRenderableWidget(doneBtn);
        }
    }

    private void addWrappedBanner(Component line, int color) {
        for (FormattedCharSequence seq : font.split(line, contentWidth)) {
            bannerLines.add(new BannerLine(seq, color));
        }
    }

    private void onResetPressed() {
        List<Component> changes = settings.recommendedChanges();
        if (changes.isEmpty()) {
            resetArmed = false;
            statusBanner = Component.translatable("gui.mcaconversations.settings.reset_none");
            init();
            return;
        }
        if (!resetArmed) {
            resetArmed = true;
            statusBanner = Component.translatable("gui.mcaconversations.settings.reset_listed", changes.size());
            init();
            return;
        }
        boolean applied = settings.applyRecommended();
        resetArmed = false;
        DialogueUiSounds.page();
        statusBanner = Component.translatable(applied
                ? "gui.mcaconversations.settings.reset_applied"
                : "gui.mcaconversations.settings.save_failed");
        init();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        if (scrollableCount > maxVisibleRows && scrollY != 0.0D) {
            int maxScroll = Math.max(0, scrollableCount - maxVisibleRows);
            int next = Math.max(0, Math.min(maxScroll, rowScroll + (scrollY < 0 ? 1 : -1)));
            if (next != rowScroll) {
                rowScroll = next;
                init();
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollY);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 8, COLOR_TEXT_HEADER);
        int y = bannerTop;
        for (BannerLine line : bannerLines) {
            graphics.drawString(font, line.text(), contentLeft, y, line.color(), false);
            y += font.lineHeight + 2;
        }
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }
}
