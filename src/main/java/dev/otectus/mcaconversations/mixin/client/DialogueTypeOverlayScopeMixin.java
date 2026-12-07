package dev.otectus.mcaconversations.mixin.client;

import dev.otectus.mcaconversations.locale.OverlayLocales;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Records the active dialogue translation key while MCA's {@code DialogueType.applyFallback(String)}
 * resolves personality overlays (up to MCA 7.7.x; see {@link DialogueTypeGatedOverlayScopeMixin} for
 * 7.8.0+). {@link MCAClientMixin} reads that scope so personality translation widening applies only
 * to dialogue keys covered by this mod's overlays, never leaking MCA's English-only personality files
 * into {@code pt_br} native dialogue.
 *
 * <p>{@code MixinTargetPlugin} enables only the shape matching the installed MCA jar.
 */
@Pseudo
@Mixin(targets = {
        "forge.net.mca.entity.ai.DialogueType",
        "forge.net.conczin.mca.entity.ai.DialogueType",
}, remap = false)
public abstract class DialogueTypeOverlayScopeMixin {

    @Inject(method = "applyFallback(Ljava/lang/String;)Ljava/lang/String;", at = @At("HEAD"), require = 0)
    private static void mcaconversations$enterFallbackKey(String key, CallbackInfoReturnable<String> cir) {
        OverlayLocales.enterFallbackKey(key);
    }

    @Inject(method = "applyFallback(Ljava/lang/String;)Ljava/lang/String;", at = @At("RETURN"), require = 0)
    private static void mcaconversations$exitFallbackKey(String key, CallbackInfoReturnable<String> cir) {
        OverlayLocales.exitFallbackKey();
    }
}
