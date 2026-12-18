package dev.otectus.mcaconversations.mixin;

import dev.otectus.mcaconversations.compat.supernatural.native_dialogue.NativeNpcDialogueService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fallback right-click hook for eligible native Vampirism/Werewolves NPCs that have no MCA
 * person, no Townstead WildCostume, and did not consume interaction for native training, cures,
 * tasks, minion binding, or items.
 */
@Mixin(Mob.class)
public abstract class MobInteractMixin {

    @Inject(method = "interact", at = @At("RETURN"), cancellable = true)
    private void mcaconversations$onInteractReturn(
            Player player,
            InteractionHand hand,
            CallbackInfoReturnable<InteractionResult> cir) {
        if (cir.getReturnValue() != null && cir.getReturnValue().consumesAction()) {
            return;
        }
        if (hand != InteractionHand.MAIN_HAND || player == null || player.isShiftKeyDown()) {
            return;
        }
        Mob self = (Mob) (Object) this;
        if (self.level().isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        if (NativeNpcDialogueService.tryOpen(serverPlayer, self)) {
            cir.setReturnValue(InteractionResult.CONSUME);
        }
    }
}
