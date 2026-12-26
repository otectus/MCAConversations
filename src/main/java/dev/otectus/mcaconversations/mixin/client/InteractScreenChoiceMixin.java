package dev.otectus.mcaconversations.mixin.client;

import dev.otectus.mcaconversations.client.dialogue.ClientChoiceController;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceState;
import dev.otectus.mcaconversations.client.dialogue.ClientDialogueHistory;
import dev.otectus.mcaconversations.client.dialogue.ConfirmationArming;
import dev.otectus.mcaconversations.client.dialogue.DialogueChoiceInput;
import dev.otectus.mcaconversations.client.dialogue.DialogueChoiceRenderer;
import dev.otectus.mcaconversations.client.dialogue.ClientUtteranceLedger;
import dev.otectus.mcaconversations.client.dialogue.DialogueHitTarget;
import dev.otectus.mcaconversations.client.dialogue.InteractScreenChoiceHost;
import dev.otectus.mcaconversations.client.dialogue.NativeSettingsOverlay;
import dev.otectus.mcaconversations.client.dialogue.UtteranceAgreement;
import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicDialogueGui;
import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicHudSuppressor;
import dev.otectus.mcaconversations.client.dialogue.cinematic.McaClientScreenBridge;
import dev.otectus.mcaconversations.client.dialogue.emotion.NativeInteractEmotionOverlay;
import dev.otectus.mcaconversations.conversation.UtteranceTag;
import dev.otectus.mcaconversations.conversation.ConversationSession;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.UUID;

/** Narrow responsive-choice adapter for MCA's existing interaction screen. */
@Pseudo
@Mixin(targets = "net.conczin.mca.client.gui.InteractScreen", priority = 1100, remap = false)
public abstract class InteractScreenChoiceMixin implements InteractScreenChoiceHost {

    @Shadow(remap = false) private List<String> dialogAnswers;
    @Shadow(remap = false) private String dialogAnswerHover;
    @Shadow(remap = false) private List<FormattedCharSequence> dialogQuestionText;
    @Shadow(remap = false) private String dialogQuestionId;
    @Shadow(remap = false) private boolean inGiftMode;
    @Shadow(remap = false) private String father;
    @Shadow(remap = false) private String mother;
    @Shadow(remap = false) private Component spouse;

    @Unique private final DialogueChoiceRenderer mcaconversations$renderer = new DialogueChoiceRenderer();
    @Unique private final CinematicDialogueGui mcaconversations$cinematic = new CinematicDialogueGui();
    @Unique private final dev.otectus.mcaconversations.client.kingdoms.CompactKingdomsOverlay mcaconversations$kingdomsCompact =
            new dev.otectus.mcaconversations.client.kingdoms.CompactKingdomsOverlay();
    @Unique private final NativeSettingsOverlay mcaconversations$nativeSettings =
            new NativeSettingsOverlay();
    @Unique private final NativeInteractEmotionOverlay mcaconversations$nativeOverlay =
            new NativeInteractEmotionOverlay();
    @Unique private final UUID mcaconversations$historyConversation = UUID.randomUUID();
    @Unique private List<FormattedCharSequence> mcaconversations$savedQuestion;
    @Unique private UUID mcaconversations$villagerId;
    @Unique private Component mcaconversations$speakerName;
    @Unique private LivingEntity mcaconversations$speaker;
    @Unique private String mcaconversations$marriageStateKey = "";
    @Unique private FormattedText mcaconversations$questionComponent;
    @Unique private long mcaconversations$questionRevision;
    @Unique private UtteranceTag.Id mcaconversations$questionUtterance;
    @Unique private boolean mcaconversations$silentQuestion;
    @Unique private boolean mcaconversations$suppressed;
    @Unique private int mcaconversations$refreshIn;
    @Unique private boolean mcaconversations$released;
    @Unique private int mcaconversations$lastStyleOrdinal = -1;

    @Inject(method = "<init>", at = @At("RETURN"), require = 0, remap = false)
    private void mcaconversations$captureVillager(@Coerce Object villager, CallbackInfo ci) {
        dev.otectus.mcaconversations.client.dialogue.dev.ClientDiagnostics.fired(
                dev.otectus.mcaconversations.client.dialogue.dev.ClientDiagnostics.Hook.INTERACT_SCREEN);
        Entity entity = null;
        if (villager instanceof Entity e) {
            entity = e;
            mcaconversations$villagerId = e.getUUID();
            mcaconversations$speakerName = e.getDisplayName().copy();
            // Held for the screen's lifetime only, which is the villager's own: MCA's screen already
            // owns this reference, and it is released in onClose alongside everything else.
            if (e instanceof LivingEntity living) {
                mcaconversations$speaker = living;
            }
        }
        // Require held opening inputs (right-click, Shift, Enter, Space) to be released before any
        // option can activate.
        mcaconversations$renderer.captureOpeningHeldInputs();
        mcaconversations$cinematic.captureOpeningHeldInputs();
        mcaconversations$nativeSettings.captureOpeningHeldInputs();
        mcaconversations$lastStyleOrdinal = ClientChoiceController.dialogueMenuStyle().ordinal();
        // Register this host screen with the single Talk/route ownership coordinator. When Townstead
        // is installed, ownership stays pending until the server route reply arrives; we do NOT claim
        // presentation, suppress HUD, start camera framing, or auto-Talk while pending or when the
        // player's resolved preference is Townstead RPG.
        var hostCtx = dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator
                .registerInteractScreen(this, entity);
        if (hostCtx.allowsConversationsPresentation()) {
            ClientChoiceMessages.screenOpened(this, mcaconversations$villagerId);
        }
    }

    @Inject(method = "setSpouse", at = @At("TAIL"), require = 0, remap = false)
    private void mcaconversations$captureMarriageState(@Coerce Object state, String spouseName,
                                                       CallbackInfo ci) {
        mcaconversations$marriageStateKey = state == null ? ""
                : state.toString().toLowerCase(java.util.Locale.ROOT);
    }

    @Inject(method = "setLastPhrase(Lnet/minecraft/network/chat/Component;Z)V", at = @At("HEAD"), require = 0, remap = false)
    private void mcaconversations$captureSilentQuestion(Component phrase, boolean silent,
                                                        CallbackInfo ci) {
        mcaconversations$silentQuestion = silent;
        // MCA's popup draws the question and then walks the answers, and only its dialogue response
        // ever sets those. A villager line shown before the first question (the reply to a chore or a
        // home order, which the server sends here to keep this window open) would leave them null,
        // and the next frame would end the game.
        if (dialogAnswers == null) {
            dialogAnswers = List.of();
        }
        dev.otectus.mcaconversations.client.speech.VillagerChatInterceptor.enterDialogueGuiPhrase();
        dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.noteLineSpoken(this);
    }

    @Inject(method = "setLastPhrase(Lnet/minecraft/network/chat/Component;Z)V", at = @At("RETURN"), require = 0, remap = false)
    private void mcaconversations$exitDialogueGuiPhrase(Component phrase, boolean silent,
                                                        CallbackInfo ci) {
        dev.otectus.mcaconversations.client.speech.VillagerChatInterceptor.exitDialogueGuiPhrase();
    }

    @ModifyArg(method = "setLastPhrase(Lnet/minecraft/network/chat/Component;Z)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/Font;split(Lnet/minecraft/network/chat/FormattedText;I)Ljava/util/List;",
            remap = true), index = 0, require = 0, remap = false)
    private FormattedText mcaconversations$captureDisplayedQuestion(FormattedText question) {
        mcaconversations$questionComponent = question instanceof Component component
                ? component.copy() : question;
        mcaconversations$questionRevision++;
        mcaconversations$questionUtterance = null;
        Component[] storedOut = new Component[1];
        Component cleanStatic = mcaconversations$nativeOverlay.onPhraseCaptured(
                question, mcaconversations$speakerName, mcaconversations$silentQuestion, storedOut);
        // The one point where this client has the villager's line as a resolved component. Recording
        // it here is what keeps the history the conversation that happened: a pooled line asked for
        // again resolves to a different sentence, so an id kept for later would not be this line.
        if (mcaconversations$questionComponent instanceof Component spoken) {
            UtteranceTag.Id utterance = UtteranceTag.read(spoken).orElse(null);
            mcaconversations$questionUtterance = utterance;
            // The ledger learns what the card now shows; paging, resizing, the utilities and the
            // reveal never come through here, so none of them can move it.
            if (utterance != null) {
                ClientUtteranceLedger.get().record(utterance, spoken, ClientUtteranceLedger.Surface.SCREEN,
                        mcaconversations$clientTick());
            } else {
                ClientUtteranceLedger.get().displayedUntagged();
            }
            ClientDialogueHistory.spoken(utterance != null
                            ? ClientDialogueHistory.spokenIdentity(utterance)
                            : ClientDialogueHistory.spokenIdentity(mcaconversations$historyConversation,
                                    mcaconversations$questionRevision),
                    mcaconversations$speakerName, storedOut[0] != null ? storedOut[0] : spoken);
        }
        return cleanStatic;
    }

    @Unique
    private static long mcaconversations$clientTick() {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        return minecraft.player == null ? 0L : minecraft.player.tickCount;
    }

    /**
     * The identity the renderer's model is keyed on: the utterance when the line carries one, so one
     * line is one presentation however many times MCA hands it over, and the local count otherwise.
     */
    @Unique
    private long mcaconversations$presentationRevision() {
        UtteranceTag.Id utterance = mcaconversations$questionUtterance;
        if (utterance == null) {
            return mcaconversations$questionRevision;
        }
        long identity = utterance.identity().getMostSignificantBits() ^ utterance.identity().getLeastSignificantBits();
        return (identity * 31L + utterance.seq()) | Long.MIN_VALUE;
    }

    @Inject(method = "tick()V", at = @At("TAIL"), require = 0, remap = false)
    private void mcaconversations$tickChoiceCard(CallbackInfo ci) {
        Screen self = (Screen) (Object) this;
        boolean hasGuiOffer = ClientChoiceMessages.state().offer()
                .filter(o -> o.frontend() == ConversationSession.Frontend.GUI)
                .isPresent();
        boolean subjectAlive = mcaconversations$speaker == null
                || (mcaconversations$speaker.isAlive() && !mcaconversations$speaker.isRemoved());
        dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.tickHost(
                self,
                inGiftMode,
                dialogQuestionId,
                hasGuiOffer,
                ClientChoiceController.cinematicAutoOpenDialogue(),
                subjectAlive);
        mcaconversations$renderer.tick();
        mcaconversations$cinematic.tick();
        mcaconversations$kingdomsCompact.tick();
        if (inGiftMode && mcaconversations$kingdomsCompact.isOpen()) {
            mcaconversations$kingdomsCompact.close();
        }
        mcaconversations$nativeOverlay.tick(mcaconversations$active(), dialogQuestionText != null);
        if (mcaconversations$refreshIn > 0 && --mcaconversations$refreshIn == 0
                && !self.children().isEmpty()) {
            McaClientScreenBridge.requestInteractDataRefresh(self, mcaconversations$speaker);
        }
    }

    @Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V", at = @At("HEAD"),
            cancellable = true, require = 0, remap = false)
    private void mcaconversations$hideLegacyChoices(GuiGraphics graphics, int mouseX, int mouseY,
                                                    float partialTick, CallbackInfo ci) {
        dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.ensureInstalled(this);
        if (dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge
                .shouldYieldInteractUiToHeartstead()) {
            CinematicHudSuppressor.clear();
            return;
        }
        if (dialogQuestionText == null) {
            List<FormattedCharSequence> restored =
                    dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge
                            .consumeStashedQuestion(this);
            if (restored != null) {
                dialogQuestionText = restored;
            }
        }
        mcaconversations$restoreReofferedChoices();
        // Unconditional: a confirmation key released while no offer is up is still a release, and
        // the next press has to be able to act on it.
        mcaconversations$renderer.syncConfirmationInput();
        mcaconversations$cinematic.syncConfirmationInput();
        mcaconversations$kingdomsCompact.syncConfirmationInput();
        mcaconversations$nativeSettings.syncConfirmationInput();
        mcaconversations$syncStyleTransition();
        var hostCtx = dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.contextFor(this);
        if (hostCtx != null && !hostCtx.allowsConversationsPresentation()) {
            CinematicHudSuppressor.clear();
            dev.otectus.mcaconversations.client.camera.ConversationCameraController.release();
            if (mcaconversations$kingdomsCompact.isOpen()) {
                mcaconversations$kingdomsCompact.close();
            }
            if (mcaconversations$nativeSettings.isOpen()) {
                mcaconversations$nativeSettings.close();
            }
            return;
        }
        if (mcaconversations$nativeSettingsExclusive()) {
            CinematicHudSuppressor.clear();
            dialogAnswerHover = null;
            Screen self = (Screen) (Object) this;
            if (self.getFocused() != null) {
                self.setFocused(null);
            }
            mcaconversations$nativeSettings.renderExclusiveModal(
                    graphics, self, self.width, self.height, mouseX, mouseY);
            ci.cancel();
            return;
        }
        if (mcaconversations$kingdomsCompactExclusive()) {
            CinematicHudSuppressor.clear();
            dialogAnswerHover = null;
            Screen self = (Screen) (Object) this;
            if (self.getFocused() != null) {
                self.setFocused(null);
            }
            dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                    .onHostScreenResumed(mcaconversations$villagerId);
            mcaconversations$kingdomsCompact.renderExclusiveModal(
                    graphics, self.width, self.height, mouseX, mouseY, mcaconversations$villagerId);
            ci.cancel();
            return;
        }
        if (mcaconversations$active() || mcaconversations$renderer.hasOutgoingPresentation()) {
            if (ClientChoiceController.cinematicDialogueEnabled()) {
                CinematicHudSuppressor.update(true, inGiftMode);
                mcaconversations$cinematic.render(graphics, mouseX, mouseY, partialTick,
                        mcaconversations$cinematicInput());
                ci.cancel();
                return;
            }
            CinematicHudSuppressor.clear();
            mcaconversations$savedQuestion = dialogQuestionText;
            dialogQuestionText = null;
            mcaconversations$suppressed = true;
        } else {
            CinematicHudSuppressor.clear();
            List<FormattedCharSequence> blanks = mcaconversations$nativeOverlay.beforeNativeRender(
                    mcaconversations$questionComponent, mcaconversations$speakerName, mcaconversations$silentQuestion,
                    mcaconversations$presentationRevision(), dialogQuestionText, partialTick);
            if (blanks != null) {
                dialogQuestionText = blanks;
            }
        }
    }

    @Unique
    private boolean mcaconversations$nonCinematicOverlaysAllowed() {
        var hostCtx = dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.contextFor(this);
        return (hostCtx == null || hostCtx.allowsConversationsPresentation())
                && ClientChoiceController.conversationsDialogueEnabled()
                && !ClientChoiceController.cinematicDialogueEnabled();
    }

    @Unique
    private boolean mcaconversations$kingdomsCompactAllowed() {
        if (inGiftMode) {
            return false;
        }
        if (dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge
                .shouldYieldInteractUiToHeartstead()) {
            return false;
        }
        var hostCtx = dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.contextFor(this);
        if (hostCtx != null && !hostCtx.allowsConversationsPresentation()) {
            return false;
        }
        return !ClientChoiceController.cinematicDialogueEnabled()
                && mcaconversations$kingdomsCompact.isAvailableFor(mcaconversations$villagerId);
    }

    @Unique
    private boolean mcaconversations$kingdomsCompactExclusive() {
        if (!mcaconversations$kingdomsCompact.isOpen()) {
            return false;
        }
        if (!mcaconversations$kingdomsCompactAllowed()) {
            mcaconversations$kingdomsCompact.close();
            return false;
        }
        return true;
    }

    @Unique
    private void mcaconversations$syncStyleTransition() {
        int nowOrdinal = ClientChoiceController.dialogueMenuStyle().ordinal();
        if (mcaconversations$lastStyleOrdinal >= 0 && mcaconversations$lastStyleOrdinal != nowOrdinal) {
            mcaconversations$lastStyleOrdinal = nowOrdinal;
            mcaconversations$renderer.captureOpeningHeldInputs();
            mcaconversations$cinematic.captureOpeningHeldInputs();
            mcaconversations$nativeSettings.captureOpeningHeldInputs();
            if (!ClientChoiceController.cinematicDialogueEnabled()) {
                CinematicHudSuppressor.clear();
                dev.otectus.mcaconversations.client.camera.ConversationCameraController.release();
            }
            if (mcaconversations$active() && mcaconversations$nativeSettings.isOpen()) {
                mcaconversations$nativeSettings.close();
            }
        } else if (mcaconversations$lastStyleOrdinal < 0) {
            mcaconversations$lastStyleOrdinal = nowOrdinal;
        }
    }

    @Unique
    private boolean mcaconversations$nativeSettingsAllowed() {
        if (inGiftMode) {
            return false;
        }
        if (dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge
                .shouldYieldInteractUiToHeartstead()) {
            return false;
        }
        var hostCtx = dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.contextFor(this);
        if (hostCtx != null && !hostCtx.allowsConversationsPresentation()) {
            return false;
        }
        return !mcaconversations$active() || mcaconversations$nativeSettings.isOpen();
    }

    @Unique
    private boolean mcaconversations$nativeSettingsExclusive() {
        if (!mcaconversations$nativeSettings.isOpen()) {
            return false;
        }
        if (!mcaconversations$nativeSettingsAllowed()) {
            mcaconversations$nativeSettings.close();
            return false;
        }
        return true;
    }

    @Unique
    private void mcaconversations$renderNativeSettingsClosedTrigger(
            Screen self, GuiGraphics graphics, int mouseX, int mouseY) {
        if (!mcaconversations$active() && mcaconversations$nativeSettingsAllowed()) {
            mcaconversations$nativeSettings.renderClosedTrigger(
                    graphics,
                    self,
                    self.width,
                    self.height,
                    mouseX,
                    mouseY,
                    mcaconversations$kingdomsCompactAllowed()
                            ? mcaconversations$kingdomsCompact.closedTriggerRect()
                            : null);
        }
    }

    @Unique
    private void mcaconversations$renderKingdomsClosedTrigger(
            Screen self, GuiGraphics graphics, int mouseX, int mouseY) {
        if (mcaconversations$kingdomsCompactAllowed()) {
            dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                    .onHostScreenResumed(mcaconversations$villagerId);
            mcaconversations$kingdomsCompact.renderClosedTrigger(
                    graphics, self, self.width, self.height, mouseX, mouseY, mcaconversations$villagerId);
        }
    }

    @Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V", at = @At("TAIL"), require = 0, remap = false)
    private void mcaconversations$renderChoiceCard(GuiGraphics graphics, int mouseX, int mouseY,
                                                   float partialTick, CallbackInfo ci) {
        Screen self = (Screen) (Object) this;
        List<FormattedCharSequence> restored = mcaconversations$nativeOverlay.afterNativeRender(
                graphics, self.width, self.height, partialTick);
        if (restored != null) {
            dialogQuestionText = restored;
            if (mcaconversations$nonCinematicOverlaysAllowed()) {
                dev.otectus.mcaconversations.client.townstead.TownsteadDialogueGuiOverride
                        .renderNonCinematicActionPills(self, graphics, mouseX, mouseY, mcaconversations$villagerId);
            }
            mcaconversations$renderKingdomsClosedTrigger(self, graphics, mouseX, mouseY);
            mcaconversations$renderNativeSettingsClosedTrigger(self, graphics, mouseX, mouseY);
            return;
        }
        if (!mcaconversations$suppressed) {
            if (mcaconversations$nonCinematicOverlaysAllowed()) {
                dev.otectus.mcaconversations.client.townstead.TownsteadDialogueGuiOverride
                        .renderNonCinematicActionPills(self, graphics, mouseX, mouseY, mcaconversations$villagerId);
            }
            mcaconversations$renderKingdomsClosedTrigger(self, graphics, mouseX, mouseY);
            mcaconversations$renderNativeSettingsClosedTrigger(self, graphics, mouseX, mouseY);
            return;
        }
        dialogQuestionText = mcaconversations$savedQuestion;
        mcaconversations$suppressed = false;
        // The card is drawn either way; while its line is still on the way it shows the footer it
        // shows after a selection, and nothing on it can be chosen.
        mcaconversations$renderer.waiting(ClientChoiceMessages.agreement() == UtteranceAgreement.Verdict.WAITING);
        mcaconversations$renderer.render(graphics, mouseX, mouseY, partialTick,
                mcaconversations$questionComponent, mcaconversations$presentationRevision(),
                mcaconversations$speakerName, mcaconversations$silentQuestion, dialogQuestionText,
                mcaconversations$speaker);
        mcaconversations$renderer.lapseReturn(() -> ClientChoiceController.returnToTopics(
                mcaconversations$villagerId));
        if (mcaconversations$nonCinematicOverlaysAllowed()) {
            dev.otectus.mcaconversations.client.townstead.TownsteadDialogueGuiOverride
                    .renderNonCinematicActionPills(self, graphics, mouseX, mouseY, mcaconversations$villagerId);
        }
        mcaconversations$renderKingdomsClosedTrigger(self, graphics, mouseX, mouseY);
    }

    @Inject(method = "keyPressed(III)Z", at = @At("HEAD"),
            cancellable = true, require = 0, remap = false)
    private void mcaconversations$keyPressed(int keyCode, int scanCode, int modifiers,
                                             CallbackInfoReturnable<Boolean> cir) {
        if (dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge
                .shouldYieldInteractUiToHeartstead()) {
            return;
        }
        if (mcaconversations$nativeSettingsExclusive()) {
            mcaconversations$nativeSettings.keyPressed((Screen) (Object) this, keyCode, scanCode, modifiers);
            cir.setReturnValue(true);
            return;
        }
        if (mcaconversations$kingdomsCompactExclusive()) {
            mcaconversations$kingdomsCompact.keyPressed(keyCode, scanCode, modifiers, mcaconversations$villagerId);
            cir.setReturnValue(true);
            return;
        }
        if (!mcaconversations$active()) {
            if (keyCode == GLFW.GLFW_KEY_P
                    && (modifiers & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_SUPER)) == 0
                    && !mcaconversations$isTextEntryActive()
                    && mcaconversations$nativeSettingsAllowed()) {
                mcaconversations$nativeSettings.toggle();
                cir.setReturnValue(true);
                return;
            }
            if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER || keyCode == GLFW.GLFW_KEY_SPACE)
                    && mcaconversations$nativeOverlay.skipRevealIfInProgress(dialogQuestionText)) {
                cir.setReturnValue(true);
            }
            return;
        }
        if (ClientChoiceController.cinematicDialogueEnabled()) {
            if (mcaconversations$cinematic.keyPressed(keyCode, scanCode, modifiers)) {
                cir.setReturnValue(true);
            }
            return;
        }
        if (ClientChoiceMessages.state().lapseFor(ConversationSession.Frontend.GUI,
                mcaconversations$villagerId)) {
            mcaconversations$renderer.lapseKey(keyCode);
            cir.setReturnValue(true);
            return;
        }
        // An open utility owns the keyboard outright. Asked before the digit branch and before the
        // confirmation keys, so opening the history or the settings pane cannot select an answer.
        if (mcaconversations$renderer.utilityOpen()) {
            mcaconversations$renderer.utilityKey(keyCode, (modifiers & GLFW.GLFW_MOD_SHIFT) != 0);
            cir.setReturnValue(true);
            return;
        }
        ClientChoiceState state = ClientChoiceMessages.state();
        if (ClientChoiceController.numericShortcutsEnabled()) {
            java.util.OptionalInt digit = DialogueChoiceInput.digit(keyCode, modifiers);
            if (digit.isPresent()) {
                mcaconversations$renderer.keyboardInput();
                // Reveal-first protection: a key that finishes revealing text must never also select a choice.
                if (!mcaconversations$renderer.isRevealComplete()) {
                    mcaconversations$renderer.completeReveal();
                    cir.setReturnValue(true);
                    return;
                }
                // Consumed whether or not it confirms. An auto-repeat that we decline must not fall
                // through to whatever the host screen would have done with the same digit.
                if (mcaconversations$renderer.confirmPress(keyCode)) {
                    int index = state.firstOnPage() + digit.getAsInt() - 1;
                    if (index < state.firstOnPage() + state.visibleCount()) {
                        mcaconversations$select(index);
                    }
                }
                cir.setReturnValue(true);
                return;
            }
        }
        switch (keyCode) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_SPACE -> {
                mcaconversations$renderer.keyboardInput();
                if (!mcaconversations$renderer.isRevealComplete()) {
                    mcaconversations$renderer.completeReveal();
                    cir.setReturnValue(true);
                    return;
                }
                if (mcaconversations$renderer.confirmPress(keyCode)) {
                    mcaconversations$select(state.focusedIndex());
                }
                cir.setReturnValue(true);
            }
            default -> {
                boolean shift = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0;
                if (mcaconversations$renderer.navigationKey(keyCode, shift)) {
                    cir.setReturnValue(true);
                }
            }
        }
    }

    /**
     * Re-reads the villager's state after one of MCA's own buttons has changed it.
     *
     * <p>MCA builds its buttons from constraints it asks for once, when the window opens, because its
     * own commands always close the window. Kept open, the window would go on offering "Follow" to a
     * villager who is already following. The menus are rebuilt only while they are on display: the
     * delayed check is what keeps a question the player has since opened from being covered by them.
     * The cinematic presentation schedules its own refresh.
     */
    @Inject(method = "buttonPressed", at = @At("TAIL"), require = 0, remap = false)
    private void mcaconversations$refreshAfterCommand(@Coerce Object button, CallbackInfo ci) {
        String buttonId = McaClientScreenBridge.buttonIdentifier(button);
        if (buttonId != null && !"gui.button.talk".equals(buttonId)) {
            dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.noteManualInteraction(this);
        }
        mcaconversations$refreshIn = McaClientScreenBridge.notifiesServer(button)
                && !ClientChoiceController.cinematicDialogueEnabled() ? 3 : 0;
    }

    /**
     * Dispatched from {@link dev.otectus.mcaconversations.client.dialogue.InteractScreenChoiceEvents}
     * because MCA's {@code InteractScreen} does not consistently declare {@code charTyped},
     * {@code keyReleased}, {@code mouseReleased}, {@code mouseDragged}, or {@code removed} directly.
     */
    @Override
    public boolean mcaconversations$isKingdomsOverlayOpen() {
        return mcaconversations$kingdomsCompactExclusive();
    }

    @Override
    public boolean mcaconversations$onKingdomsMouseClicked(double mouseX, double mouseY, int button) {
        if (!mcaconversations$kingdomsCompactExclusive()) {
            return false;
        }
        mcaconversations$kingdomsCompact.mouseClicked(mouseX, mouseY, button, mcaconversations$villagerId);
        return true;
    }

    @Override
    public boolean mcaconversations$onKingdomsMouseScrolled(double mouseX, double mouseY, double delta) {
        if (!mcaconversations$kingdomsCompactExclusive()) {
            return false;
        }
        mcaconversations$kingdomsCompact.mouseScrolled(mouseX, mouseY, delta);
        return true;
    }

    @Override
    public boolean mcaconversations$onKingdomsKeyPressed(int keyCode, int scanCode, int modifiers) {
        if (!mcaconversations$kingdomsCompactExclusive()) {
            return false;
        }
        mcaconversations$kingdomsCompact.keyPressed(keyCode, scanCode, modifiers, mcaconversations$villagerId);
        return true;
    }

    @Override
    public boolean mcaconversations$isNativeSettingsOpen() {
        return mcaconversations$nativeSettingsExclusive();
    }

    @Override
    public boolean mcaconversations$onNativeSettingsMouseClicked(double mouseX, double mouseY, int button) {
        if (!mcaconversations$nativeSettingsExclusive()) {
            return false;
        }
        mcaconversations$nativeSettings.mouseClicked((Screen) (Object) this, mouseX, mouseY, button);
        return true;
    }

    @Override
    public boolean mcaconversations$onNativeSettingsMouseScrolled(double mouseX, double mouseY, double delta) {
        if (!mcaconversations$nativeSettingsExclusive()) {
            return false;
        }
        mcaconversations$nativeSettings.mouseScrolled(mouseX, mouseY, delta);
        return true;
    }

    @Override
    public boolean mcaconversations$onNativeSettingsKeyPressed(int keyCode, int scanCode, int modifiers) {
        if (!mcaconversations$nativeSettingsExclusive()) {
            return false;
        }
        mcaconversations$nativeSettings.keyPressed((Screen) (Object) this, keyCode, scanCode, modifiers);
        return true;
    }

    @Override
    public boolean mcaconversations$toggleSettingsUi() {
        if (dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge
                .shouldYieldInteractUiToHeartstead()) {
            return false;
        }
        var hostCtx = dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.contextFor(this);
        if (hostCtx != null && !hostCtx.allowsConversationsPresentation()) {
            return false;
        }
        if (mcaconversations$kingdomsCompactExclusive()) {
            if (mcaconversations$isTextEntryActive()) {
                return false;
            }
            mcaconversations$kingdomsCompact.close();
        }
        if (mcaconversations$nativeSettings.isOpen()) {
            return mcaconversations$nativeSettings.toggle();
        }
        if (mcaconversations$active()) {
            if (ClientChoiceController.cinematicDialogueEnabled()) {
                return mcaconversations$cinematic.toggleSettingsDrawer();
            }
            return mcaconversations$renderer.toggleSettingsUtility();
        }
        if (mcaconversations$nativeSettingsAllowed()) {
            return mcaconversations$nativeSettings.toggle();
        }
        return false;
    }

    @Override
    public boolean mcaconversations$isTextEntryActive() {
        Screen self = (Screen) (Object) this;
        if (self.getFocused() instanceof net.minecraft.client.gui.components.EditBox) {
            return true;
        }
        if (mcaconversations$kingdomsCompactExclusive()
                && dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                        .pageFor(mcaconversations$villagerId)
                        .map(dev.otectus.mcaconversations.network.DynamicAudiencePageS2C::acceptsInput)
                        .orElse(false)) {
            return true;
        }
        return mcaconversations$active()
                && ClientChoiceController.cinematicDialogueEnabled()
                && mcaconversations$cinematic.isDynamicInputFocused();
    }

    @Override
    public boolean mcaconversations$onCharTyped(char codePoint, int modifiers) {
        if (dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge
                .shouldYieldInteractUiToHeartstead()) {
            return false;
        }
        if (mcaconversations$nativeSettingsExclusive()) {
            return true;
        }
        if (mcaconversations$kingdomsCompactExclusive()) {
            mcaconversations$kingdomsCompact.charTyped(codePoint, modifiers, mcaconversations$villagerId);
            return true;
        }
        return mcaconversations$active() && ClientChoiceController.cinematicDialogueEnabled()
                && mcaconversations$cinematic.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean mcaconversations$onKeyReleased(int keyCode, int scanCode, int modifiers) {
        mcaconversations$renderer.confirmRelease(keyCode);
        mcaconversations$cinematic.confirmRelease(keyCode);
        mcaconversations$nativeSettings.confirmRelease(keyCode);
        return mcaconversations$kingdomsCompact.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mcaconversations$onMouseReleased(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            mcaconversations$renderer.confirmRelease(ConfirmationArming.POINTER);
            mcaconversations$nativeSettings.confirmRelease(ConfirmationArming.POINTER);
        } else if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            mcaconversations$renderer.confirmRelease(ConfirmationArming.POINTER_RIGHT);
            mcaconversations$cinematic.confirmRelease(ConfirmationArming.POINTER_RIGHT);
            mcaconversations$nativeSettings.confirmRelease(ConfirmationArming.POINTER_RIGHT);
        }
        if (mcaconversations$nativeSettingsExclusive()) {
            return true;
        }
        boolean kingdomsConsumed = mcaconversations$kingdomsCompact.mouseReleased(mouseX, mouseY, button);
        if (kingdomsConsumed) {
            return true;
        }
        if (dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge
                .shouldYieldInteractUiToHeartstead()) {
            return false;
        }
        return mcaconversations$active() && ClientChoiceController.cinematicDialogueEnabled()
                && mcaconversations$cinematic.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mcaconversations$onMouseDragged(double mouseX, double mouseY, int button,
                                                   double dragX, double dragY) {
        if (mcaconversations$nativeSettingsExclusive()) {
            return true;
        }
        if (mcaconversations$kingdomsCompactExclusive()) {
            return mcaconversations$kingdomsCompact.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        }
        if (dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge
                .shouldYieldInteractUiToHeartstead()) {
            return false;
        }
        return mcaconversations$active() && ClientChoiceController.cinematicDialogueEnabled()
                && mcaconversations$cinematic.mouseDragged(mouseX, mouseY, button);
    }

    @Override
    public void mcaconversations$onScreenClosing() {
        mcaconversations$releaseScreen();
    }

    @Inject(method = "mouseClicked(DDI)Z", at = @At("HEAD"),
            cancellable = true, require = 0, remap = false)
    private void mcaconversations$mouseClicked(double mouseX, double mouseY, int button,
                                               CallbackInfoReturnable<Boolean> cir) {
        if (dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge
                .shouldYieldInteractUiToHeartstead()) {
            return;
        }
        if (mcaconversations$nativeSettingsExclusive()) {
            mcaconversations$nativeSettings.mouseClicked((Screen) (Object) this, mouseX, mouseY, button);
            cir.setReturnValue(true);
            return;
        }
        if (mcaconversations$kingdomsCompactExclusive()) {
            mcaconversations$kingdomsCompact.mouseClicked(mouseX, mouseY, button, mcaconversations$villagerId);
            cir.setReturnValue(true);
            return;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT
                && mcaconversations$kingdomsCompactAllowed()
                && mcaconversations$kingdomsCompact.mouseClicked(mouseX, mouseY, button, mcaconversations$villagerId)) {
            dialogAnswerHover = null;
            Screen self = (Screen) (Object) this;
            if (self.getFocused() != null) {
                self.setFocused(null);
            }
            cir.setReturnValue(true);
            return;
        }
        if (!mcaconversations$active()) {
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT
                    && mcaconversations$nativeSettingsAllowed()
                    && mcaconversations$nativeSettings.clickClosedTrigger(mouseX, mouseY, button)) {
                dialogAnswerHover = null;
                Screen self = (Screen) (Object) this;
                if (self.getFocused() != null) {
                    self.setFocused(null);
                }
                cir.setReturnValue(true);
                return;
            }
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT
                    && mcaconversations$nonCinematicOverlaysAllowed()
                    && dev.otectus.mcaconversations.client.townstead.TownsteadDialogueGuiOverride
                            .clickNonCinematicActionPill((Screen) (Object) this, mouseX, mouseY,
                                    mcaconversations$villagerId)) {
                cir.setReturnValue(true);
                return;
            }
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT
                    && mcaconversations$nativeOverlay.skipRevealIfInProgress(dialogQuestionText)) {
                cir.setReturnValue(true);
            }
            return;
        }
        if (ClientChoiceController.cinematicDialogueEnabled()) {
            if (mcaconversations$cinematic.mouseClicked(mouseX, mouseY, button)) {
                cir.setReturnValue(true);
            }
            return;
        }
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return;
        }
        if (mcaconversations$nonCinematicOverlaysAllowed()
                && dev.otectus.mcaconversations.client.townstead.TownsteadDialogueGuiOverride
                        .clickNonCinematicActionPill((Screen) (Object) this, mouseX, mouseY, mcaconversations$villagerId)) {
            cir.setReturnValue(true);
            return;
        }
        if (!mcaconversations$renderer.isRevealComplete()) {
            mcaconversations$renderer.completeReveal();
            cir.setReturnValue(true);
            return;
        }
        DialogueHitTarget target = mcaconversations$renderer.click(mouseX, mouseY);
        if (target instanceof DialogueHitTarget.Choice choice) {
            if (mcaconversations$renderer.confirmPress(ConfirmationArming.POINTER)) {
                mcaconversations$select(choice.absoluteIndex());
            }
            cir.setReturnValue(true);
        } else if (target instanceof DialogueHitTarget.PreviousPage
                || target instanceof DialogueHitTarget.NextPage
                || target instanceof DialogueHitTarget.Question
                || target instanceof DialogueHitTarget.Responses) {
            cir.setReturnValue(true);
        } else {
            // Preserve MCA's icon/button handling without letting a stale legacy hover submit.
            dialogAnswerHover = null;
        }
    }

    @Inject(method = "mouseScrolled(DDDD)Z", at = @At("HEAD"),
            cancellable = true, require = 0, remap = false)
    private void mcaconversations$mouseScrolled(double mouseX, double mouseY, double scrollX,
                                                double scrollY,
                                                CallbackInfoReturnable<Boolean> cir) {
        // 1.21.1 splits the old single scroll delta into two axes; the vertical one is that delta.
        double delta = scrollY;
        if (dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge
                .shouldYieldInteractUiToHeartstead()) {
            return;
        }
        if (mcaconversations$nativeSettingsExclusive()) {
            mcaconversations$nativeSettings.mouseScrolled(mouseX, mouseY, delta);
            cir.setReturnValue(true);
            return;
        }
        if (mcaconversations$kingdomsCompactExclusive()) {
            mcaconversations$kingdomsCompact.mouseScrolled(mouseX, mouseY, delta);
            cir.setReturnValue(true);
            return;
        }
        if (mcaconversations$active()) {
            if (ClientChoiceController.cinematicDialogueEnabled()) {
                if (mcaconversations$cinematic.mouseScrolled(mouseX, mouseY, delta)) {
                    cir.setReturnValue(true);
                }
                return;
            }
            // The renderer routes the wheel to the region it is over. An event it does not claim is
            // consumed and dropped: it must never turn the answer page from over the question, or
            // from a reading region that has simply reached its end.
            mcaconversations$renderer.scroll(mouseX, mouseY, delta);
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "onClose()V", at = @At("TAIL"), require = 0, remap = false)
    private void mcaconversations$onClose(CallbackInfo ci) {
        mcaconversations$releaseScreen();
    }

    /**
     * Retires everything this screen owned.
     *
     * <p>Unconditional, and both halves. The old guard asked whether a GUI offer was live, but a
     * lapse has no offer — clearing it was exactly the case the guard excluded — so the explanation
     * survived the close and was still on the state when the player opened the next villager's
     * screen. Only the graphical frontend is dropped: a chat conversation is not this screen's.
     *
     * <p>The server is told too. MCA sends its own tokenless close from the same place, but that
     * payload names a villager and not a discussion, so it cannot say <em>which</em> conversation
     * ended; this one can, and it is what lets the server end the handle as {@code CLIENT_CLOSED}
     * instead of waiting for a lapsed heartbeat to infer it.
     */
    @Unique
    private void mcaconversations$releaseScreen() {
        if (dev.otectus.mcaconversations.client.townstead.TownsteadDialogueGuiOverride
                .isSuspendingParentRelease(this)
                || dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                .isSuspendingParentRelease(this)) {
            CinematicHudSuppressor.clear();
            dev.otectus.mcaconversations.client.camera.ConversationCameraController.release();
            return;
        }
        if (mcaconversations$released) {
            return;
        }
        mcaconversations$released = true;
        ClientChoiceMessages.state().clearLocal(ConversationSession.Frontend.GUI);
        if (!ClientChoiceMessages.retiredByServer()) {
            // The one exception: this window is closing because the server already ended the
            // discussion and said so. Telling it again would name a handle it has just retired.
            dev.otectus.mcaconversations.client.dialogue.ClientChoiceController.closeConversation();
        }
        ClientChoiceMessages.screenClosed(this);
        dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.releaseHost(this);
        mcaconversations$renderer.reset();
        mcaconversations$cinematic.reset();
        mcaconversations$kingdomsCompact.reset();
        mcaconversations$nativeSettings.reset();
        dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState.clear();
        dev.otectus.mcaconversations.client.dialogue.cinematic.quests.QuestCinematicBridge
                .onDialogueClosed(mcaconversations$villagerId);
        dev.otectus.mcaconversations.client.dialogue.cinematic.crime.CrimeCinematicBridge
                .onDialogueClosed(mcaconversations$villagerId);
        CinematicHudSuppressor.clear();
        mcaconversations$speaker = null;
        mcaconversations$marriageStateKey = "";
        mcaconversations$nativeOverlay.reset();
        dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge.clearInteractState();
        dev.otectus.mcaconversations.client.camera.ConversationCameraController.release();
    }

    /**
     * Puts the answer list back when the server re-offered the same question after a say-only reply.
     *
     * <p>MCA sends no response packet for a terminal answer, so its own fields stay blanked by
     * {@link #mcaconversations$select}. Restoring them from the fresh offer is what makes the card
     * reappear beneath the villager's line, matching vanilla MCA, where the buttons simply remain.
     */
    @Unique
    private void mcaconversations$restoreReofferedChoices() {
        if (dialogQuestionId == null || dialogAnswers == null || !dialogAnswers.isEmpty()
                || ClientChoiceMessages.state().locked()) {
            return;
        }
        ClientChoiceState.ClientChoiceOffer offer = ClientChoiceMessages.state().offer().orElse(null);
        if (offer != null && offer.frontend() == ConversationSession.Frontend.GUI
                && offer.questionId().equals(dialogQuestionId) && !offer.answerIds().isEmpty()) {
            dialogAnswers = offer.answerIds();
        }
    }

    /**
     * The sole ownership gate: every injector above asks this, and it reads the effective dialogue
     * style through the controller, so a style change takes effect atomically per frame and per
     * event. Under MCA_ORIGINAL it answers false and MCA keeps its own question, answers, clicks,
     * wheel and digits.
     *
     * <p>A lapse must also name this screen's villager. One left by another conversation, or one
     * that names nobody, is not this screen's to show: without that test the sentence explaining why
     * the last villager stopped answering took over the next villager's screen, and MCA's own
     * dialogue never appeared.
     */
    @Unique
    private boolean mcaconversations$active() {
        var hostCtx = dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.contextFor(this);
        if (hostCtx != null && !hostCtx.allowsConversationsPresentation()) {
            return false;
        }
        if (ClientChoiceController.cinematicDialogueEnabled()) {
            return ClientChoiceController.numberingEnabled();
        }
        if (ClientChoiceController.numberingEnabled()
                && ClientChoiceMessages.state().lapseFor(ConversationSession.Frontend.GUI,
                        mcaconversations$villagerId)) {
            return true;
        }
        if (!ClientChoiceController.numberingEnabled() || dialogQuestionText == null
                || dialogQuestionId == null || dialogAnswers == null) {
            return false;
        }
        ClientChoiceState.ClientChoiceOffer offer = ClientChoiceMessages.state().offer().orElse(null);
        return offer != null && offer.frontend() == ConversationSession.Frontend.GUI
                && offer.questionId().equals(dialogQuestionId)
                && (offer.answerIds().equals(dialogAnswers) || ClientChoiceMessages.state().locked())
                // A later line of the same discussion retires the offer here (the call clears it);
                // waiting for the offer's own line keeps the card, unanswerable.
                && ClientChoiceMessages.agreement() != UtteranceAgreement.Verdict.SUPERSEDED;
    }

    /**
     * MCA normally leaves the submitted answer list in its screen fields until another response
     * packet replaces it. Our synchronized offer is one-shot, so retaining those answers exposes
     * the old clickable menu as soon as the consumed offer clears. Retire only the answer list; the
     * latest villager phrase remains visible and a genuine next response repopulates the fields via
     * MCA's ordinary {@code setDialogue} packet handler.
     *
     * <p>A say-only answer sends no such response, so the server re-offers the same question under a
     * new revision and {@link #mcaconversations$restoreReofferedChoices} refills the list on the next
     * frame. The blanking still matters in between: it keeps MCA's native rows unclickable while the
     * card plays its exit animation.
     */
    @Unique
    private boolean mcaconversations$select(int absoluteIndex) {
        // Digits, Enter, Space and clicks all end here, already consumed by their handlers: while the
        // offer's line has not been drawn, choosing does nothing at all.
        if (!ClientChoiceMessages.agreement().answerable()) {
            mcaconversations$renderer.announceWaiting();
            return false;
        }
        Component answerText = ClientChoiceController.cinematicDialogueEnabled()
                ? mcaconversations$cinematic.answerText(absoluteIndex)
                : mcaconversations$renderer.answerText(absoluteIndex);
        if (!ClientChoiceController.select(absoluteIndex, mcaconversations$villagerId, answerText)) {
            return false;
        }
        dialogAnswerHover = null;
        dialogAnswers = List.of();
        return true;
    }

    @Unique
    private CinematicDialogueGui.RenderInput mcaconversations$cinematicInput() {
        Object self = this;
        Screen host = self instanceof Screen screen ? screen : null;
        return new CinematicDialogueGui.RenderInput(
                host,
                mcaconversations$villagerId,
                mcaconversations$speakerName,
                mcaconversations$speaker,
                mcaconversations$questionComponent,
                mcaconversations$presentationRevision(),
                mcaconversations$silentQuestion,
                dialogQuestionText,
                dialogQuestionId,
                dialogAnswers,
                inGiftMode,
                father,
                mother,
                mcaconversations$marriageStateKey,
                spouse,
                null,
                () -> {
                    inGiftMode = false;
                    McaClientScreenBridge.setLayout(host, "main");
                },
                this::mcaconversations$select,
                (questionId, answerId) -> {
                    if (McaClientScreenBridge.sendMcaDialogueAnswer(
                            host, mcaconversations$villagerId, questionId, answerId)) {
                        dialogAnswerHover = null;
                        dialogAnswers = List.of();
                    }
                },
                () -> dialogAnswerHover = null);
    }
}
