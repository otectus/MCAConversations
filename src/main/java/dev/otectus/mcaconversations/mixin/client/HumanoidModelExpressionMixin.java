package dev.otectus.mcaconversations.mixin.client;

import dev.otectus.mcaconversations.client.expression.McaPoseAdapter;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The direct pose route for villager expressions (handoff §6.1): vanilla {@code HumanoidModel#setupAnim},
 * which MCA's villager model calls before its dimensions and its wear-layer copies.
 *
 * <p>HEAD undoes whatever a previous expression left on this shared model before the native pose is
 * computed; TAIL applies the current expression, if the entity has one. Both are a single identity-map
 * or hash-map lookup for every other humanoid in the world. A vanilla target with a refmap entry, so it
 * resolves on every MCA package root alike; {@code require = 0}, so a reshaped vanilla method costs the
 * gestures and nothing else.
 */
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelExpressionMixin {

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"), require = 0)
    private void mcaconversations$restoreBeforeSetup(LivingEntity entity, float limbSwing, float limbSwingAmount,
                                                     float ageInTicks, float netHeadYaw, float headPitch,
                                                     CallbackInfo ci) {
        McaPoseAdapter.beforeSetup((HumanoidModel<?>) (Object) this, entity, ageInTicks);
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"), require = 0)
    private void mcaconversations$applyExpression(LivingEntity entity, float limbSwing, float limbSwingAmount,
                                                  float ageInTicks, float netHeadYaw, float headPitch,
                                                  CallbackInfo ci) {
        McaPoseAdapter.afterSetup((HumanoidModel<?>) (Object) this, entity, ageInTicks);
    }
}
