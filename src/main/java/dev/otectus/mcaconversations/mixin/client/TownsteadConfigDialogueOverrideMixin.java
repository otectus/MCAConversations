package dev.otectus.mcaconversations.mixin.client;

import dev.otectus.mcaconversations.client.townstead.TownsteadDialogueGuiOverride;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Forces Townstead 0.8.0+'s {@code TownsteadConfig.isRpgDialogueEnabled()} to {@code false} while
 * MCA: Conversations' {@code overrideTownsteadDialogueGui} client preference is enabled, without
 * editing Townstead's own configuration file.
 */
@Pseudo
@Mixin(targets = "com.aetherianartificer.townstead.TownsteadConfig", remap = false)
public abstract class TownsteadConfigDialogueOverrideMixin {

    @Inject(method = "isRpgDialogueEnabled()Z", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void mcaconversations$overrideRpgDialogue(CallbackInfoReturnable<Boolean> cir) {
        if (dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.isBypassingConfigMixin()) {
            return;
        }
        if (TownsteadDialogueGuiOverride.shouldOverrideConfigGate()) {
            cir.setReturnValue(false);
        }
    }
}
