package dev.otectus.mcaconversations.mixin.client;

import dev.otectus.mcaconversations.client.townstead.TownsteadClientV1;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;

import dev.otectus.mcaconversations.client.dialogue.ClientChoiceController;
import dev.otectus.mcaconversations.client.dialogue.DialogueChoiceInput;
import dev.otectus.mcaconversations.client.townstead.TownsteadChoiceAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The one input shim on Townstead's dialogue screen: Conversations owns number keys there, before
 * Townstead's own number branch runs, and delegates every selection back through Townstead's native
 * hub/submenu/story/Back routine.
 *
 * <p>On Townstead 0.8.0 and later (the public client API) the shim exists because Townstead's native
 * branch selects by top-row digit whenever its panel is numbered, without consulting Conversations'
 * separate {@code numericResponseShortcuts} preference or its modifier and keypad policy. So here: a
 * permitted digit selects the Nth visible row by that row's own index through {@code selectChoice}
 * and is consumed exactly once; a top-row digit Conversations does not accept — shortcuts off, or a
 * modifier held — is stopped before the native branch without being consumed; anything else is left
 * to Townstead. Numbers on screen and shortcuts stay independent preferences.
 *
 * <p>On older Townstead builds the legacy adapter selects through the decorated panel, as before.
 */
@Pseudo
@Mixin(targets = "com.aetherianartificer.townstead.client.gui.dialogue.RpgDialogueScreen", remap = false)
public abstract class TownsteadRpgDialogueScreenMixin {

    @Inject(method = {"keyPressed", "m_7933_"}, at = @At("HEAD"),
            cancellable = true, require = 0, remap = false)
    private void mcaconversations$numberedChoice(int keyCode, int scanCode, int modifiers,
                                                CallbackInfoReturnable<Boolean> cir) {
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
