package dev.otectus.mcaconversations.mixin.client;

import dev.otectus.mcaconversations.locale.OverlayLocales;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.BooleanSupplier;

/**
 * {@link DialogueTypeOverlayScopeMixin} for MCA 7.8.0-beta.1 and later, where {@code applyFallback}
 * takes {@code (String, BooleanSupplier)}. {@code MixinTargetPlugin} applies only the matching shape.
 */
@Pseudo
@Mixin(targets = {
        "forge.net.mca.entity.ai.DialogueType",
        "forge.net.conczin.mca.entity.ai.DialogueType",
}, remap = false)
public abstract class DialogueTypeGatedOverlayScopeMixin {

    @Inject(method = "applyFallback(Ljava/lang/String;Ljava/util/function/BooleanSupplier;)Ljava/lang/String;",
            at = @At("HEAD"), require = 0)
    private static void mcaconversations$enterFallbackKeyGated(String key, BooleanSupplier expanded,
                                                               CallbackInfoReturnable<String> cir) {
        OverlayLocales.enterFallbackKey(key);
    }

    @Inject(method = "applyFallback(Ljava/lang/String;Ljava/util/function/BooleanSupplier;)Ljava/lang/String;",
            at = @At("RETURN"), require = 0)
    private static void mcaconversations$exitFallbackKeyGated(String key, BooleanSupplier expanded,
                                                              CallbackInfoReturnable<String> cir) {
        OverlayLocales.exitFallbackKey();
    }
}
