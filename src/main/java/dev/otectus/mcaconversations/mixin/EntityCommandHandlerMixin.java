package dev.otectus.mcaconversations.mixin;

import dev.otectus.mcaconversations.conversation.NativeGuiIntegration;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Prevents MCA's {@code EntityCommandHandler.stopInteracting()} from force-closing the player's
 * dialogue GUI when triggered by an in-GUI native dialogue option or command while
 * {@code keepDialogueGuiOpen} is active.
 */
@Pseudo
@Mixin(targets = {
        "forge.net.mca.entity.interaction.EntityCommandHandler",
        "forge.net.conczin.mca.entity.interaction.EntityCommandHandler",
}, remap = false)
public abstract class EntityCommandHandlerMixin {

    @Shadow(remap = false)
    protected Player interactingPlayer;

    @Shadow(remap = false)
    @Final
    protected Entity entity;

    @Inject(method = "stopInteracting()V", at = @At("HEAD"), cancellable = true, require = 0)
    private void mcaconversations$keepGuiOpen(CallbackInfo ci) {
        if (NativeGuiIntegration.trySuppressStopInteracting(interactingPlayer, entity)) {
            ci.cancel();
        }
    }
}
