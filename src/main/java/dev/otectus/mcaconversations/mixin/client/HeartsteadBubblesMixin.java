package dev.otectus.mcaconversations.mixin.client;

import dev.otectus.mcaconversations.McaConversationsConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Coordinates Heartstead's overhead world-space speech/thought {@code Bubbles} with Conversations'
 * {@code AttentionRenderer} ownership preference.
 */
@Pseudo
@Mixin(targets = "com.delirium.pueblovivo.client.Bubbles", remap = false)
public abstract class HeartsteadBubblesMixin {

    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void mcaconversations$onRender(@Coerce Object context, CallbackInfo ci) {
        if (McaConversationsConfig.heartsteadEnabled()
                && McaConversationsConfig.heartsteadSpeechBubbleOwner()
                == McaConversationsConfig.HeartsteadSpeechBubbleOwner.CONVERSATIONS) {
            ci.cancel();
        }
    }

    @Inject(method = "showing(I)Z", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void mcaconversations$onShowing(int entityId, CallbackInfoReturnable<Boolean> cir) {
        if (McaConversationsConfig.heartsteadEnabled()
                && McaConversationsConfig.heartsteadSpeechBubbleOwner()
                == McaConversationsConfig.HeartsteadSpeechBubbleOwner.CONVERSATIONS) {
            cir.setReturnValue(false);
        }
    }
}
