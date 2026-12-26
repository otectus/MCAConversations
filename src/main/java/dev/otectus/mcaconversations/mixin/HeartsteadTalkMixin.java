package dev.otectus.mcaconversations.mixin;

import dev.otectus.mcaconversations.compat.HeartsteadChatCoordination;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses duplicate Heartstead ({@code com.delirium.pueblovivo.life.Talk#onChat}) replies when
 * MCA: Conversations Chat Mode already claimed the player's message.
 */
@Pseudo
@Mixin(targets = "com.delirium.pueblovivo.life.Talk", remap = false)
public abstract class HeartsteadTalkMixin {

    @Inject(method = "onChat(Lnet/minecraft/server/level/ServerPlayer;Ljava/lang/String;)V",
            at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void mcaconversations$onHeartsteadChat(ServerPlayer player, String message, CallbackInfo ci) {
        if (HeartsteadChatCoordination.shouldSuppressHeartsteadChat(player, message)) {
            ci.cancel();
        }
    }
}
