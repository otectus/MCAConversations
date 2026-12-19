package dev.otectus.mcaconversations.mixin.client;

import dev.otectus.mcaconversations.client.dialogue.ClientChoiceController;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages;
import dev.otectus.mcaconversations.client.dialogue.DialogueChoiceInput;
import dev.otectus.mcaconversations.client.dialogue.DialogueHostScreen;
import dev.otectus.mcaconversations.client.townstead.TownsteadChoiceAccess;
import dev.otectus.mcaconversations.client.townstead.TownsteadClientV1;
import dev.otectus.mcaconversations.conversation.ConversationSession;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/**
 * Dialogue lifecycle and input shim on Townstead's {@code RpgDialogueScreen}.
 *
 * <p>Lifecycle: Townstead replaces MCA's {@code InteractScreen} when active, so this mixin also
 * claims the graphical frontend on {@link ClientChoiceMessages} for the screen's lifetime. That
 * lets {@code ConversationPresenceTracker} send periodic presence heartbeats so active discussions
 * do not time out after the 5-second lease, releases cleanly on close/removal, and honors
 * server-initiated termination despite Townstead's {@code userInitiatedClose} guard.
 *
 * <p>On Townstead 0.8.0 and later (the public client API) the input shim exists because Townstead's
 * native branch selects by top-row digit whenever its panel is numbered, without consulting
 * Conversations' separate {@code numericResponseShortcuts} preference or its modifier and keypad
 * policy. So here: a permitted digit selects the Nth visible row by that row's own index through
 * {@code selectChoice} and is consumed exactly once; a top-row digit Conversations does not accept
 * — shortcuts off, or a modifier held — is stopped before the native branch without being consumed;
 * anything else is left to Townstead. Numbers on screen and shortcuts stay independent preferences.
 *
 * <p>On older Townstead builds the legacy adapter selects through the decorated panel, as before.
 */
@Pseudo
@Mixin(targets = "com.aetherianartificer.townstead.client.gui.dialogue.RpgDialogueScreen", remap = false)
public abstract class TownsteadRpgDialogueScreenMixin implements DialogueHostScreen {

    @Shadow(remap = false) private UUID villagerUUID;
    @Shadow(remap = false) private boolean userInitiatedClose;
    @Shadow(remap = false)
    private void closeByUser() {
        throw new AssertionError();
    }

    @Unique private boolean mcaconversations$released;
    @Unique private boolean mcaconversations$closedByServer;
    @Unique private boolean mcaconversations$skipSessionLifecycle;

    /**
     * Claims Townstead's screen as this mod's graphical frontend only for a villager the server granted
     * a generic route on this screen. A Persona, a story, a costume, or a villager whose route is still
     * pending or unknown keeps a purely native screen: no lifecycle claim, no digit capture, no local
     * clearing and no close packet from this mod.
     */
    @Inject(method = "<init>", at = @At("RETURN"), require = 0, remap = false)
    private void mcaconversations$claimDialogueScreen(@Coerce Object villager, CallbackInfo ci) {
        mcaconversations$closedByServer = false;
        boolean isCostume = dev.otectus.mcaconversations.client.townstead
                .TownsteadDialogueGuiOverride.isCostumeScreen(this);
        boolean granted = dev.otectus.mcaconversations.client.townstead.TownsteadSpecialActionsClient
                .genericGranted(villagerUUID);
        mcaconversations$skipSessionLifecycle = isCostume || !granted;
        if (mcaconversations$skipSessionLifecycle
                || dev.otectus.mcaconversations.client.townstead.TownsteadDialogueGuiOverride
                        .shouldSuppressScreen(this)) {
            mcaconversations$released = true;
            return;
        }
        mcaconversations$released = false;
        ClientChoiceMessages.screenOpened(this, villagerUUID);
    }

    @Inject(method = {"onClose", "m_7379_"}, at = @At("TAIL"), require = 0, remap = false)
    private void mcaconversations$onClose(CallbackInfo ci) {
        if (!userInitiatedClose) {
            return;
        }
        mcaconversations$releaseScreen();
    }

    @Inject(method = {"removed", "m_7861_"}, at = @At("TAIL"), require = 0, remap = false)
    private void mcaconversations$onRemoved(CallbackInfo ci) {
        if (!userInitiatedClose) {
            return;
        }
        mcaconversations$releaseScreen();
    }

    @Override
    public void mcaconversations$closeFromServer() {
        mcaconversations$closedByServer = true;
        closeByUser();
    }

    @Unique
    private void mcaconversations$releaseScreen() {
        dev.otectus.mcaconversations.client.townstead.TownsteadDialogueGuiOverride
                .onChildScreenClosed(this, villagerUUID);
        if (mcaconversations$released || mcaconversations$skipSessionLifecycle) {
            mcaconversations$released = true;
            return;
        }
        mcaconversations$released = true;
        ClientChoiceMessages.state().clearLocal(ConversationSession.Frontend.GUI);
        if (!mcaconversations$closedByServer && !ClientChoiceMessages.retiredByServer()) {
            ClientChoiceController.closeConversation();
        }
        ClientChoiceMessages.screenClosed(this);
    }

    @Inject(method = {"keyPressed", "m_7933_"}, at = @At("HEAD"),
            cancellable = true, require = 0, remap = false)
    private void mcaconversations$numberedChoice(int keyCode, int scanCode, int modifiers,
                                                CallbackInfoReturnable<Boolean> cir) {
        if (mcaconversations$skipSessionLifecycle || mcaconversations$released
                || dev.otectus.mcaconversations.client.townstead.TownsteadDialogueGuiOverride.isCostumeScreen(this)
                || !dev.otectus.mcaconversations.client.townstead.TownsteadSpecialActionsClient
                        .numericOverlayGranted(villagerUUID)) {
            // Not ours: every key, digits included, goes to Townstead's own handling.
            return;
        }
        if (TownsteadClientV1.available()) {
            Screen screen = (Screen) (Object) this;
            if (!TownsteadClientV1.isDialogueScreen(screen)) {
                return;
            }
            boolean topRow = keyCode >= GLFW.GLFW_KEY_1 && keyCode <= GLFW.GLFW_KEY_9;
            boolean keypad = keyCode >= GLFW.GLFW_KEY_KP_1 && keyCode <= GLFW.GLFW_KEY_KP_9;
            if (!topRow && !keypad) {
                return;
            }
            java.util.OptionalInt digit = ClientChoiceController.numericShortcutsEnabled()
                    ? DialogueChoiceInput.digit(keyCode, modifiers) : java.util.OptionalInt.empty();
            if (digit.isPresent()) {
                int row = TownsteadClientV1.rowForDigit(TownsteadClientV1.visibleRowIndices(screen), digit.getAsInt());
                if (row >= 0) {
                    TownsteadClientV1.select(screen, row);
                }
                cir.setReturnValue(true);
            } else if (topRow) {
                cir.setReturnValue(false);
            }
            return;
        }
        if (!ClientChoiceController.numericShortcutsEnabled()) {
            return;
        }
        java.util.OptionalInt digit = DialogueChoiceInput.digit(keyCode, modifiers);
        if (digit.isPresent() && TownsteadChoiceAccess.selectVisibleDigit(this, digit.getAsInt())) {
            cir.setReturnValue(true);
        }
    }
}
