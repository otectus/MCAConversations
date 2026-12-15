package dev.otectus.mcaconversations.mixin.client;

import dev.otectus.mcaconversations.client.speech.ChatModeSpeech;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sees every system message before vanilla files it, so a chat-mode villager line can be handed to
 * MCA's speech once when {@code [speech] chatModeSpeech} is on (feedback remediation WP-B3), and
 * incoming dialogue markup/sidecar emotions are rendered statically before chat display and narration
 * when Townstead did not intercept the line.
 */
@Mixin(ChatListener.class)
public abstract class ChatListenerSpeechMixin {

    @Inject(method = "handleSystemMessage", at = @At("HEAD"), require = 0)
    private void mcaconversations$speakChatModeLine(Component message, boolean overlay, CallbackInfo ci) {
        ChatModeSpeech.onSystemMessage(message, overlay);
    }

    @ModifyVariable(method = "handleSystemMessage",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/components/ChatComponent;addMessage(Lnet/minecraft/network/chat/Component;)V"),
            argsOnly = true, index = 1, require = 0)
    private Component mcaconversations$formatEmotionChatLine(Component message) {
        return ChatModeSpeech.formatIncomingSystemMessage(message);
    }
}
