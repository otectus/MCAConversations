package dev.otectus.mcaconversations.client.dialogue.dev;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceController;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceState;
import dev.otectus.mcaconversations.client.dialogue.DialogueChoiceInput;
import dev.otectus.mcaconversations.client.dialogue.DialogueChoiceRenderer;
import dev.otectus.mcaconversations.client.dialogue.DialogueHitTarget;
import dev.otectus.mcaconversations.client.dialogue.DialoguePresentationBuilder;
import dev.otectus.mcaconversations.client.dialogue.DialogueStyleProfile;
import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicDialogueGui;
import dev.otectus.mcaconversations.client.dialogue.cinematic.McaClientScreenBridge;
import dev.otectus.mcaconversations.conversation.ConversationSession;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalInt;
import java.util.function.Function;

/**
 * Development-only harness for the response card.
 *
 * <p>It exists because {@code gradlew runClient} cannot show the real thing. MCA's Mixins ship with
 * no refmap and hard-coded SRG names, so MCA does not load in a development runtime at all, and the
 * {@code InteractScreen} this card attaches to never appears. Without this screen the only way to
 * look at a layout change is to build a jar and start a production instance, which is far too slow a
 * loop to iterate a visual design in, and GUI-scale regressions are exactly what gets skipped when
 * checking is expensive.
 *
 * <p>It drives the real {@link DialogueChoiceRenderer} against the real {@link ClientChoiceState},
 * so what appears here is what MCA's screen draws. Only the source of the offer is synthetic.
 */
public final class DialogueCardPreviewScreen extends Screen {

    private final DialogueChoiceRenderer renderer = new DialogueChoiceRenderer();
    private final CinematicDialogueGui cinematicGui = new CinematicDialogueGui();
    private int fixtureIndex;
    private long revision;

    private final CinematicDialogueGui.PreviewProvider cinematicPreview =
            new CinematicDialogueGui.PreviewProvider() {
                @Override
                public Function<String, Component> answerResolver() {
                    return id -> {
                        try {
                            int idx = Integer.parseInt(id);
                            List<Component> answers = fixture().answers();
                            if (idx >= 0 && idx < answers.size()) {
                                return answers.get(idx);
                            }
                        } catch (NumberFormatException ignored) {
                        }
                        return Component.literal(id);
                    };
                }

                @Override
                public McaClientScreenBridge.VillagerProfile profileOverride() {
                    return new McaClientScreenBridge.VillagerProfile(
                            null,
                            fixture().speaker(),
                            Component.literal("Blacksmith"),
                            Component.literal("Warm"),
                            0xFF8BE28B,
                            Component.literal("Curious"),
                            List.of(Component.literal("Observant"), Component.literal("Kind")),
                            84,
                            "",
                            Component.empty(),
                            "Arthur",
                            "Elena",
                            "",
                            "",
                            List.of("+20 Shared story", "+12 Polite greeting"),
                            "+32");
                }
            };

    public DialogueCardPreviewScreen() {
        super(Component.literal("MCA: Conversations response-card preview"));
    }

    private DialoguePreviewFixture fixture() {
        return DialoguePreviewFixture.ALL.get(fixtureIndex);
    }

    @Override
    protected void init() {
        loadFixture(0);
    }

    private void loadFixture(int delta) {
        fixtureIndex = Math.floorMod(fixtureIndex + delta, DialoguePreviewFixture.ALL.size());
        ClientChoiceState state = ClientChoiceMessages.state();
        revision = state.highestRevision() + 1L;
        List<String> answerIds = new ArrayList<>();
        for (int i = 0; i < fixture().answers().size(); i++) {
            answerIds.add(Integer.toString(i));
        }
        state.accept(new ClientChoiceState.ClientChoiceOffer(revision, null, "preview", answerIds,
                ConversationSession.Frontend.GUI, 0L));
        renderer.reset();
        cinematicGui.reset();
    }

    @Override
    public void tick() {
        renderer.tick();
        cinematicGui.tick();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        if (!DialogueStyleProfile.of(ClientChoiceController.dialogueMenuStyle()).customRenderer()) {
            // The style is real and the config really was changed, so say so rather than silently
            // skipping it. MCA cannot load in a development runtime, and a fake MCA screen drawn
            // here would be a lie about the one style whose whole point is that it is MCA's.
            graphics.drawCenteredString(this.font, ORIGINAL_MCA_NOTICE,
                    this.width / 2, this.height / 2, 0xFFFFFFFF);
            drawLegend(graphics);
            return;
        }
        DialoguePreviewFixture fixture = fixture();
        LivingEntity previewSpeaker = this.minecraft == null ? null : this.minecraft.player;
        if (ClientChoiceController.cinematicDialogueEnabled()) {
            DialoguePresentationBuilder.withAnswerText(
                    id -> fixture.answers().get(Integer.parseInt(id)),
                    () -> cinematicGui.render(graphics, mouseX, mouseY, partialTick,
                            new CinematicDialogueGui.RenderInput(
                                    null,
                                    null,
                                    fixture.speaker(),
                                    previewSpeaker,
                                    fixture.question(),
                                    revision,
                                    fixture.silent(),
                                    List.<FormattedCharSequence>of(),
                                    "preview",
                                    List.of(),
                                    false,
                                    "Arthur",
                                    "Elena",
                                    "",
                                    Component.empty(),
                                    cinematicPreview,
                                    () -> {},
                                    ClientChoiceMessages.state()::lock,
                                    null,
                                    () -> {})));
            drawLegend(graphics, 4);
            return;
        }
        DialoguePresentationBuilder.withAnswerText(
                id -> fixture.answers().get(Integer.parseInt(id)),
                () -> renderer.render(graphics, mouseX, mouseY, partialTick,
                        fixture.question(), revision, fixture.speaker(), fixture.silent(),
                        List.<FormattedCharSequence>of(),
                        // No villager in a preview, so the local player stands in for one.
                        previewSpeaker));
        drawLegend(graphics, 4);
    }

    /** Spelled out rather than translated: this harness is a development tool, not a shipped screen. */
    private static final String ORIGINAL_MCA_NOTICE =
            "MCA_ORIGINAL uses MCA's native screen and is not rendered by this preview.";

    private void drawLegend(GuiGraphics graphics) {
        drawLegend(graphics, 4);
    }

    private void drawLegend(GuiGraphics graphics, int startY) {
        int y = startY;
        for (String line : legend()) {
            graphics.drawString(this.font, line, 4, y, 0xFFB7B1A6, false);
            y += this.font.lineHeight + 1;
        }
    }

    private List<String> legend() {
        double scale = this.minecraft == null ? 0.0D : this.minecraft.getWindow().getGuiScale();
        McaConversationsConfig.DialogueMenuStyle style = ClientChoiceController.dialogueMenuStyle();
        // The legacy override is worth naming: with numberedResponses off, S appears to do nothing,
        // and the reason is a different key entirely.
        String override = read(McaConversationsConfig.CLIENT.numberedResponses).equals("false")
                ? "  (numberedResponses=false)" : "";
        String portraitNote = style == McaConversationsConfig.DialogueMenuStyle.MINIMAL
                ? "  (not shown in MINIMAL)" : "";
        return List.of(
                "[ ] fixture " + (fixtureIndex + 1) + "/" + DialoguePreviewFixture.ALL.size()
                        + "  " + fixture().name(),
                "S style " + styleName(style) + override,
                "M motion " + read(McaConversationsConfig.CLIENT.motionMode)
                        + "   H hints " + onOff(McaConversationsConfig.CLIENT.showResponseControlHints)
                        + "   P portrait " + onOff(McaConversationsConfig.CLIENT.showSpeakerPortrait)
                        + portraitNote,
                "E emotions " + onOff(McaConversationsConfig.CLIENT.emotionalDialogueEnabled)
                        + "   A anim " + onOff(McaConversationsConfig.CLIENT.emotionAnimationsEnabled)
                        + "   T replay typewriter (" + read(McaConversationsConfig.CLIENT.questionRevealMode) + ")",
                "R reset fixture   arrows / Home / End / PgUp / PgDn / digits drive the card",
                "gui scale " + (scale <= 0.0D ? "?" : String.valueOf((int) scale))
                        + "   viewport " + this.width + "x" + this.height);
    }

    /** The style's own display name, so the preview shows what a config screen would show. */
    private static String styleName(McaConversationsConfig.DialogueMenuStyle style) {
        String translated = Component.translatable("gui.mcaconversations.responses.style."
                + style.name().toLowerCase(Locale.ROOT)).getString();
        return style.name() + " (" + translated + ")";
    }

    private static String onOff(ModConfigSpec.ConfigValue<Boolean> value) {
        try {
            return value.get() ? "ON" : "OFF";
        } catch (Throwable ignored) {
            return "unavailable";
        }
    }

    private static String read(ModConfigSpec.ConfigValue<?> value) {
        try {
            return String.valueOf(value.get());
        } catch (Throwable ignored) {
            return "unavailable";
        }
    }

    private static <T> void cycle(ModConfigSpec.ConfigValue<T> value, List<T> options) {
        try {
            value.set(options.get(Math.floorMod(options.indexOf(value.get()) + 1, options.size())));
        } catch (Throwable ignored) {
            // A preview control must never take the development client down.
        }
    }

    private static void toggle(ModConfigSpec.ConfigValue<Boolean> value) {
        try {
            value.set(!value.get());
        } catch (Throwable ignored) {
            // A preview control must never take the development client down.
        }
    }

    private static void writeValue(Runnable action) {
        try {
            action.run();
        } catch (Throwable ignored) {
            // A preview control must never take the development client down.
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        ClientChoiceState state = ClientChoiceMessages.state();
        switch (keyCode) {
            case GLFW.GLFW_KEY_LEFT_BRACKET -> {
                loadFixture(-1);
                return true;
            }
            case GLFW.GLFW_KEY_RIGHT_BRACKET -> {
                loadFixture(1);
                return true;
            }
            case GLFW.GLFW_KEY_R -> {
                loadFixture(0);
                return true;
            }
            case GLFW.GLFW_KEY_S -> {
                cycle(McaConversationsConfig.CLIENT.dialogueMenuStyle,
                        List.of(McaConversationsConfig.DialogueMenuStyle.values()));
                return true;
            }
            case GLFW.GLFW_KEY_P -> {
                toggle(McaConversationsConfig.CLIENT.showSpeakerPortrait);
                return true;
            }
            case GLFW.GLFW_KEY_M -> {
                cycle(McaConversationsConfig.CLIENT.motionMode,
                        List.of(McaConversationsConfig.MotionMode.values()));
                return true;
            }
            case GLFW.GLFW_KEY_H -> {
                toggle(McaConversationsConfig.CLIENT.showResponseControlHints);
                return true;
            }
            case GLFW.GLFW_KEY_E -> {
                toggle(McaConversationsConfig.CLIENT.emotionalDialogueEnabled);
                return true;
            }
            case GLFW.GLFW_KEY_A -> {
                toggle(McaConversationsConfig.CLIENT.emotionAnimationsEnabled);
                return true;
            }
            case GLFW.GLFW_KEY_T -> {
                if ((modifiers & GLFW.GLFW_MOD_SHIFT) != 0) {
                    cycle(McaConversationsConfig.CLIENT.questionRevealMode,
                            List.of(McaConversationsConfig.QuestionReveal.values()));
                } else if (ClientChoiceController.questionRevealMode() == McaConversationsConfig.QuestionReveal.OFF) {
                    writeValue(() -> McaConversationsConfig.CLIENT.questionRevealMode.set(
                            McaConversationsConfig.QuestionReveal.NORMAL));
                }
                loadFixture(0);
                return true;
            }
            default -> {
                if (ClientChoiceController.cinematicDialogueEnabled()) {
                    if (cinematicGui.keyPressed(keyCode, scanCode, modifiers)) {
                        return true;
                    }
                    return super.keyPressed(keyCode, scanCode, modifiers);
                }
            }
        }
        switch (keyCode) {
            case GLFW.GLFW_KEY_UP -> {
                renderer.moveFocus(-1);
                return true;
            }
            case GLFW.GLFW_KEY_DOWN -> {
                renderer.moveFocus(1);
                return true;
            }
            case GLFW.GLFW_KEY_HOME -> {
                renderer.focusBoundary(false);
                return true;
            }
            case GLFW.GLFW_KEY_END -> {
                renderer.focusBoundary(true);
                return true;
            }
            case GLFW.GLFW_KEY_PAGE_UP -> {
                renderer.changePage(-1);
                return true;
            }
            case GLFW.GLFW_KEY_PAGE_DOWN -> {
                renderer.changePage(1);
                return true;
            }
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_SPACE -> {
                renderer.keyboardInput();
                // Locked directly rather than through the controller: the preview shows the
                // confirmed visual state without putting a selection packet on the wire.
                state.lock(state.focusedIndex());
                return true;
            }
            default -> {
                OptionalInt digit = DialogueChoiceInput.digit(keyCode, modifiers);
                if (digit.isPresent()) {
                    renderer.keyboardInput();
                    state.lock(state.firstOnPage() + digit.getAsInt() - 1);
                    return true;
                }
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        cinematicGui.confirmRelease(keyCode);
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (ClientChoiceController.cinematicDialogueEnabled()) {
            if (cinematicGui.mouseClicked(mouseX, mouseY, button)) {
                return true;
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            DialogueHitTarget target = renderer.click(mouseX, mouseY);
            if (target instanceof DialogueHitTarget.Choice choice) {
                ClientChoiceMessages.state().lock(choice.absoluteIndex());
                return true;
            }
            if (!(target instanceof DialogueHitTarget.None)) {
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        cinematicGui.mouseReleased(mouseX, mouseY, button);
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (ClientChoiceController.cinematicDialogueEnabled()
                && cinematicGui.mouseDragged(mouseX, mouseY, button)) {
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        double delta = scrollY;
        if (ClientChoiceController.cinematicDialogueEnabled()) {
            return cinematicGui.mouseScrolled(mouseX, mouseY, delta);
        }
        if (!renderer.scroll(mouseX, mouseY, delta)) {
            renderer.changePage(delta < 0.0D ? 1 : -1);
        }
        return true;
    }

    @Override
    public void onClose() {
        ClientChoiceMessages.state().clearLocal();
        renderer.reset();
        cinematicGui.reset();
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
