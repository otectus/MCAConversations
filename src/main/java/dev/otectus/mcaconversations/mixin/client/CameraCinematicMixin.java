package dev.otectus.mcaconversations.mixin.client;

import dev.otectus.mcaconversations.client.camera.ConversationCameraController;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tail hook on {@link Camera#setup} applying 2.0.0 cinematic framing only while actively talking
 * with collision-checked pull-in and guaranteed restoration on exit.
 */
@Mixin(Camera.class)
public abstract class CameraCinematicMixin {

    @Shadow
    protected abstract void setPosition(double x, double y, double z);

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Inject(method = "setup", at = @At("TAIL"), require = 0)
    private void mcaconversations$applyCinematicCamera(
            BlockGetter level,
            Entity entity,
            boolean detached,
            boolean thirdPersonReverse,
            float partialTick,
            CallbackInfo ci) {
        ConversationCameraController.applyToCamera(
                (Camera) (Object) this,
                level,
                entity,
                partialTick,
                this::setPosition,
                this::setRotation);
    }
}
