package dev.otectus.mcaconversations.client.dialogue;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import dev.otectus.mcaconversations.network.NativeNpcDialogueCloseS2C;
import dev.otectus.mcaconversations.network.NativeNpcDialogueOpenS2C;
import dev.otectus.mcaconversations.network.NativeNpcDialogueSelectC2S;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Scale-safe dialogue screen for scoped native Vampirism/Werewolves NPCs (without MCA or
 * Townstead backing).
 */
public final class NativeNpcDialogueScreen extends Screen {

    private static final int CARD_MAX_WIDTH = 360;
    private static final int CARD_MARGIN = 14;
    private static final int PADDING = 12;
    private static final int CHOICE_H = 22;
    private static final int CHOICE_GAP = 4;

    private NativeNpcDialogueOpenS2C state;
    private final List<String> activeChoiceIds = new ArrayList<>();
    private final List<Button> choiceButtons = new ArrayList<>();
    private int scrollOffset;
    private int maxScroll;
    private boolean closedByServer;
    private int panelLeft;
    private int panelTop;
    private int panelWidth;
    private int panelHeight;
    private int bodyBottom;

    public NativeNpcDialogueScreen(NativeNpcDialogueOpenS2C initial) {
        super(Component.literal(initial.speakerName()));
        this.state = initial;
    }

    public static void handleOpen(NativeNpcDialogueOpenS2C packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof NativeNpcDialogueScreen current
                && current.state.sessionId().equals(packet.sessionId())) {
            current.applyUpdate(packet);
            return;
        }
        mc.setScreen(new NativeNpcDialogueScreen(packet));
    }

    public static void handleClose(NativeNpcDialogueCloseS2C packet) {
        Minecraft mc = Minecraft.getInstance();
        if (packet.reasonKey() != null && !packet.reasonKey().isBlank() && mc.player != null) {
            mc.player.displayClientMessage(Component.translatable(packet.reasonKey()), true);
        }
        if (mc.screen instanceof NativeNpcDialogueScreen current
                && current.state.sessionId().equals(packet.sessionId())) {
            current.closedByServer = true;
            mc.setScreen(null);
        }
    }

    private void applyUpdate(NativeNpcDialogueOpenS2C updated) {
        this.state = updated;
        this.scrollOffset = 0;
        rebuildWidgets();
    }

    @Override
    protected void init() {
        super.init();
        choiceButtons.clear();
        activeChoiceIds.clear();

        panelWidth = Math.min(CARD_MAX_WIDTH, Math.max(220, this.width - CARD_MARGIN * 2));
        panelHeight = Math.min(310, Math.max(165, this.height - CARD_MARGIN * 2));
        panelLeft = (this.width - panelWidth) / 2;
        panelTop = (this.height - panelHeight) / 2;

        int innerWidth = panelWidth - PADDING * 2;
        int headerY = panelTop + PADDING;

        Button settingsBtn = Button.builder(
                        Component.translatable("gui.mcaconversations.settings.button"),
                        b -> Minecraft.getInstance().setScreen(new ConversationsClientSettingsScreen(this)))
                .bounds(panelLeft + panelWidth - PADDING - 74, headerY, 74, 18)
                .build();
        addRenderableWidget(settingsBtn);

        Component bodyComp = buildBodyComponent();
        int bodyHeight = font.wordWrapHeight(bodyComp, innerWidth);
        int textStartY = headerY + 26;
        bodyBottom = Math.min(panelTop + panelHeight - 90, textStartY + bodyHeight + 6);

        int footerTop = panelTop + panelHeight - PADDING - 20;
        int listTop = bodyBottom + 6;
        int listHeight = Math.max(CHOICE_H, footerTop - 6 - listTop);

        List<NativeNpcDialogueOpenS2C.ChoiceView> views = state.choices();
        int totalHeight = views.size() * (CHOICE_H + CHOICE_GAP);
        maxScroll = Math.max(0, totalHeight - listHeight);
        if (scrollOffset > maxScroll) {
            scrollOffset = maxScroll;
        }

        boolean numbered = Boolean.TRUE.equals(McaConversationsConfig.CLIENT.numberedResponses.get());
        int y = listTop - scrollOffset;
        for (int i = 0; i < views.size(); i++) {
            NativeNpcDialogueOpenS2C.ChoiceView choice = views.get(i);
            Component rawLabel = Component.translatable(choice.labelKey());
            Component display = numbered
                    ? Component.literal((i + 1) + ". ").append(rawLabel)
                    : rawLabel;
            Button btn = Button.builder(display, b -> selectChoice(choice.choiceId()))
                    .bounds(panelLeft + PADDING, y, innerWidth, CHOICE_H)
                    .build();
            btn.active = choice.enabled();
            btn.visible = y >= listTop - 2 && (y + CHOICE_H) <= (footerTop - 4);
            addRenderableWidget(btn);
            choiceButtons.add(btn);
            activeChoiceIds.add(choice.choiceId());
            y += CHOICE_H + CHOICE_GAP;
        }

        int footerHalf = (innerWidth - 6) / 2;
        if (state.hasBack()) {
            addRenderableWidget(Button.builder(
                            Component.translatable("gui.mcaconversations.native_dialogue.back"),
                            b -> selectChoice("__back__"))
                    .bounds(panelLeft + PADDING, footerTop, footerHalf, 20)
                    .build());
            addRenderableWidget(Button.builder(
                            Component.translatable("gui.done"),
                            b -> onClose())
                    .bounds(panelLeft + PADDING + footerHalf + 6, footerTop, footerHalf, 20)
                    .build());
        } else {
            addRenderableWidget(Button.builder(
                            Component.translatable("gui.done"),
                            b -> onClose())
                    .bounds(panelLeft + PADDING, footerTop, innerWidth, 20)
                    .build());
        }
    }

    private Component buildBodyComponent() {
        if (state.replyKey() != null && !state.replyKey().isBlank()) {
            return Component.translatable(state.replyKey());
        }
        if (state.promptKey() != null && !state.promptKey().isBlank()) {
            return Component.translatable(state.promptKey());
        }
        return Component.empty();
    }

    private void selectChoice(String choiceId) {
        ConversationsNetwork.sendNativeDialogueSelect(new NativeNpcDialogueSelectC2S(
                state.sessionId(), state.revision(), choiceId, false));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (maxScroll > 0) {
            int next = Math.max(0, Math.min(maxScroll, scrollOffset - (int) Math.signum(scrollY) * 14));
            if (next != scrollOffset) {
                scrollOffset = next;
                rebuildWidgets();
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (Boolean.TRUE.equals(McaConversationsConfig.CLIENT.numberedResponses.get())
                && keyCode >= GLFW.GLFW_KEY_1 && keyCode <= GLFW.GLFW_KEY_9) {
            int index = keyCode - GLFW.GLFW_KEY_1;
            if (index >= 0 && index < activeChoiceIds.size() && index < choiceButtons.size()
                    && choiceButtons.get(index).visible && choiceButtons.get(index).active) {
                selectChoice(activeChoiceIds.get(index));
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        g.fillGradient(0, 0, this.width, this.height, 0xA00D1017, 0xC0090B10);
        g.fill(panelLeft, panelTop, panelLeft + panelWidth, panelTop + panelHeight, 0xEC161A22);
        g.renderOutline(panelLeft, panelTop, panelWidth, panelHeight, 0xFF5A657A);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);

        int innerX = panelLeft + PADDING;
        int innerWidth = panelWidth - PADDING * 2;
        int headerY = panelTop + PADDING;
        g.drawString(font, Component.literal(state.speakerName()), innerX, headerY + 2, 0xFFF3EFE6, false);
        if (state.roleBadgeKey() != null && !state.roleBadgeKey().isBlank()) {
            g.drawString(font, Component.translatable(state.roleBadgeKey()), innerX, headerY + 13, 0xFFB5BAC6, false);
        }

        Component bodyComp = buildBodyComponent();
        g.drawWordWrap(font, bodyComp, innerX, headerY + 28, innerWidth, 0xFFE2E6EF);
    }

    private boolean closeNotified;

    private void notifyCloseOnce() {
        if (!closedByServer && !closeNotified) {
            closeNotified = true;
            ConversationsNetwork.sendNativeDialogueSelect(new NativeNpcDialogueSelectC2S(
                    state.sessionId(), state.revision(), "", true));
        }
    }

    @Override
    public void onClose() {
        notifyCloseOnce();
        super.onClose();
    }

    @Override
    public void removed() {
        notifyCloseOnce();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
