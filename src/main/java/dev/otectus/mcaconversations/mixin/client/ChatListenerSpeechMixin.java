package dev.otectus.mcaconversations.mixin.client;

import dev.otectus.mcaconversations.client.speech.ChatModeSpeech;
import dev.otectus.mcaconversations.client.speech.VillagerChatInterceptor;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sees every system message before vanilla files it: hands chat-mode villager lines to MCA's speech
 * once when {@code [speech] chatModeSpeech} is on (feedback remediation WP-B3), intercepts all MCA
 * villager lines into overhead bubbles and suppresses them from chat when {@code spokenLineBubbles}
 * is enabled (2.0.2+), and statically formats emotion markup before chat display and narration.
 */
@Mixin(ChatListener.class)
public abstract class ChatListenerSpeechMixin {

    @Unique
    private final java.util.Deque<Component> mcaconversations$pendingReplacements = new java.util.ArrayDeque<>();

    @Unique
    private static final Component MCACONVERSATIONS$NO_REPLACEMENT = Component.empty();

    @Inject(method = "handleSystemMessage", at = @At("HEAD"), cancellable = true, require = 0)
    private void mcaconversations$speakChatModeLine(Component message, boolean overlay, CallbackInfo ci) {
        VillagerChatInterceptor.Result result = ChatModeSpeech.onSystemMessage(message, overlay);
        if (result.suppressChat()) {
            ci.cancel();
            return;
        }
        while (mcaconversations$pendingReplacements.size() >= 8) {
            mcaconversations$pendingReplacements.pollLast();
        }
        mcaconversations$pendingReplacements.push(
                result.replacementChat() != null ? result.replacementChat() : MCACONVERSATIONS$NO_REPLACEMENT);
    }

    @ModifyVariable(method = "handleSystemMessage",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/components/ChatComponent;addMessage(Lnet/minecraft/network/chat/Component;)V"),
            argsOnly = true, index = 1, require = 0)
    private Component mcaconversations$formatEmotionChatLine(Component message) {
        Component pending = mcaconversations$pendingReplacements.peek();
        if (pending != null && pending != MCACONVERSATIONS$NO_REPLACEMENT) {
            message = pending;
        }
        return ChatModeSpeech.formatIncomingSystemMessage(message);
    }

    @Inject(method = "handleSystemMessage", at = @At("RETURN"), require = 0)
    private void mcaconversations$clearPendingReplacement(Component message, boolean overlay, CallbackInfo ci) {
        if (!mcaconversations$pendingReplacements.isEmpty()) {
            mcaconversations$pendingReplacements.pop();
        }
    }
}
