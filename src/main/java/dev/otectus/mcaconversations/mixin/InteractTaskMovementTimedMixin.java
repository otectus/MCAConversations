package dev.otectus.mcaconversations.mixin;

import dev.otectus.mcaconversations.chat.VillagerAttention;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * {@link InteractTaskMovementMixin} for MCA 7.8.0-beta.1 and later, where the target is
 * {@code followPlayer(VillagerEntityMCA, long)} (1.8.4). {@code compat.MixinTargetPlugin} applies exactly one of
 * the two, by the shape of the installed {@code InteractTask}; both ask {@code VillagerAttention.holdsFollow}.
 */
@Pseudo
@Mixin(targets = {
        "forge.net.mca.entity.ai.brain.tasks.InteractTask",
        "forge.net.conczin.mca.entity.ai.brain.tasks.InteractTask",
}, remap = false)
public abstract class InteractTaskMovementTimedMixin {

    @Inject(method = "followPlayer", at = @At("HEAD"), cancellable = true, require = 0)
    private void mcaconversations$holdStillWhileTalkingTimed(@Coerce Object villager, long time, CallbackInfo ci) {
        if (VillagerAttention.holdsFollow(villager)) {
            ci.cancel();
        }
    }
}
