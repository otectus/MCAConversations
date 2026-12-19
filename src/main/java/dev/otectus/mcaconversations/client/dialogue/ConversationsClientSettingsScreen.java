package dev.otectus.mcaconversations.client.dialogue;

import dev.otectus.mcaconversations.UiSymbols;
import dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver;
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
 * Accessible, GUI-scale-safe client settings screen for dialogue menu selection (MCA: Conversations
 * vs Townstead RPG) and MCA: Conversations presentation preferences.
 *
 * <p>Reachable from Mods -> Config and {@code /conversations client settings}, including while
 * Townstead RPG owns villager dialogue.
 */
public final class ConversationsClientSettingsScreen extends Screen {

    private static final int ROW_HEIGHT = 22;
    private static final int FOOTER_HEIGHT = 34;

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
        super(Component.translatable("gui.mcaconversations.settings.screen_title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        clearWidgets();
        bannerLines.clear();

        contentWidth = Math.min(340, Math.max(196, width - 24));
        contentLeft = (width - contentWidth) / 2;

        DialogueMenuResolver.Resolution resolution = DialogueMenuResolver.resolveCurrent();
        Component activeLine = DialogueMenuResolver.activeSummary(resolution);
        int activeColor = resolution.isFallback() ? 0xFFF2B84B : 0xFF9DE39D;
        for (FormattedCharSequence seq : font.split(activeLine, contentWidth)) {
            bannerLines.add(new BannerLine(seq, activeColor));
        }

        Component note = statusBanner != null ? statusBanner : DialogueMenuResolver.statusNote(resolution);
        if (note != null) {
            int noteColor = statusBanner != null ? 0xFFFFDF7A
                    : (resolution.isFallback() ? 0xFFF5C878 : 0xFFC5C9D1);
            for (FormattedCharSequence seq : font.split(note, contentWidth)) {
                bannerLines.add(new BannerLine(seq, noteColor));
            }
        }

        bannerTop = 24;
        int bannerHeight = bannerLines.size() * (font.lineHeight + 2);
        int selectorY = Math.max(30, bannerTop + bannerHeight + 6);

        CycleButton<DialogueMenuResolver.Choice> menuSelector = CycleButton
                .builder(DialogueMenuResolver::choiceLabel)
                .withValues(DialogueMenuResolver.Choice.CONVERSATIONS, DialogueMenuResolver.Choice.TOWNSTEAD_RPG)
                .withInitialValue(resolution.configured())
                .withTooltip(choice -> Tooltip.create(
                        Component.translatable("gui.mcaconversations.settings.dialogue_menu.tooltip")))
                .create(contentLeft, selectorY, contentWidth, 20,
                        Component.translatable("gui.mcaconversations.settings.dialogue_menu"),
                        (button, value) -> {
                            DialogueMenuResolver.setChoice(value);
                            DialogueUiSounds.focus();
                            resetArmed = false;
                            statusBanner = Component.translatable("gui.mcaconversations.settings.dialogue_menu.saved");
                            init();
                        });
        addRenderableWidget(menuSelector);

        int listTop = selectorY + 26;
        int listBottom = height - FOOTER_HEIGHT;
        maxVisibleRows = Math.max(1, (listBottom - listTop) / ROW_HEIGHT);

        List<PresentationSettings.Row> allRows = settings.rows();
        List<Integer> displayIndices = new ArrayList<>(allRows.size());
        for (int i = 0; i < allRows.size(); i++) {
            if (!"dialogue_menu".equals(allRows.get(i).id())) {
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
        int footerBtnWidth = Math.min(160, (contentWidth - 8) / 2);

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
        settings.applyRecommended();
        resetArmed = false;
        DialogueUiSounds.page();
        statusBanner = Component.translatable("gui.mcaconversations.settings.reset_applied");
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
        graphics.drawCenteredString(font, title, width / 2, 10, 0xFFFFFFFF);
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
