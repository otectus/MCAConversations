package dev.otectus.mcaconversations.mixin.client;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Prevents duplicate Heartstead typewriter blips and overlapping voice clips while Conversations owns
 * the active dialogue UI.
 */
@Pseudo
@Mixin(targets = "com.delirium.pueblovivo.client.Voice", remap = false)
public abstract class HeartsteadVoiceMixin {

    @Inject(method = "blip", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void mcaconversations$onBlip(
            Entity entity, char ch, @Coerce Object face, CallbackInfo ci) {
        if (HeartsteadClientBridge.conversationsOwnsInteractUi()) {
            ci.cancel();
        }
    }

    @Inject(method = "say(Lnet/minecraft/world/entity/Entity;Ljava/lang/String;)V",
            at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void mcaconversations$onSay(Entity entity, String sound, CallbackInfo ci) {
        if (entity != null
                && HeartsteadClientBridge.conversationsOwnsInteractUi()
                && McaConversationsConfig.heartsteadSuppressDuplicateVoices()
                && entity.getId() == HeartsteadClientBridge.activeConversationsVillagerId()) {
            ci.cancel();
        }
    }
}
