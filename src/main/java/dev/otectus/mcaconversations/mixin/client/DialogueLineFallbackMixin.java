package dev.otectus.mcaconversations.mixin.client;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.client.dialogue.OffscreenDialogueLines;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Shows a villager's line in chat when no dialogue window is open to receive it
 * ({@link OffscreenDialogueLines}). Never cancels: MCA's handler, and Townstead's hook on it, run
 * exactly as they would have.
 *
 * <p>{@code remap = false}: MCA's own class. {@code require = 0} (config default): if MCA reshapes the
 * handler the line is dropped, as it is without this mod; {@code MixinTargetProbeTest} checks the
 * method on every probed jar.
 */
@Pseudo
@Mixin(targets = {
        "forge.net.mca.network.ClientInteractionManagerImpl",
        "forge.net.conczin.mca.network.ClientInteractionManagerImpl",
}, remap = false)
public abstract class DialogueLineFallbackMixin {

    @Inject(method = "handleDialogueQuestionResponse", at = @At("HEAD"), require = 0)
    private void mcaconversations$sayUnshownLine(@Coerce Object payload, CallbackInfo ci) {
        try {
            OffscreenDialogueLines.onLine(payload);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("could not show an off-screen villager line", t);
        }
    }
}
