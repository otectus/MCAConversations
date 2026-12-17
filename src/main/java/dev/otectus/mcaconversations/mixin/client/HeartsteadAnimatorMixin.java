package dev.otectus.mcaconversations.mixin.client;

import dev.otectus.mcaconversations.client.heartstead.HeartsteadPoseRoute;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Coordinates Conversations procedural expressions right after Heartstead's {@code Animator.animate}
 * pass so Heartstead's {@code resetLoose} does not erase Conversations poses when Conversations owns
 * the frame.
 */
@Pseudo
@Mixin(targets = "com.delirium.pueblovivo.client.Animator", remap = false)
public abstract class HeartsteadAnimatorMixin {

    @Inject(method = "animate", at = @At("RETURN"), require = 0, remap = false)
    private static void mcaconversations$afterAnimate(
            @Coerce Object model, LivingEntity entity,
            float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch,
            CallbackInfo ci) {
        if (model instanceof HumanoidModel<?> humanoid) {
            HeartsteadPoseRoute.afterHeartsteadAnimate(humanoid, entity, ageInTicks);
        }
    }
}
