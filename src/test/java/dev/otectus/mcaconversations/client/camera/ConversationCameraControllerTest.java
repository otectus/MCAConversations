package dev.otectus.mcaconversations.client.camera;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConversationCameraControllerTest {

    @Test
    void cubicEasingBoundsAndIdealFramingBehavePredictably() {
        assertEquals(0.0D, ConversationCameraController.easeCubic(0.0D), 1.0E-6D);
        assertEquals(1.0D, ConversationCameraController.easeCubic(1.0D), 1.0E-6D);
        assertTrue(ConversationCameraController.easeCubic(0.5D) > 0.5D);

        Vec3 playerEye = new Vec3(0.0D, 1.62D, 0.0D);
        Vec3 villagerEye = new Vec3(0.0D, 1.62D, 3.0D);
        ConversationCameraController.FramingPose pose =
                ConversationCameraController.computeIdealFraming(playerEye, villagerEye, 1.0F, -10.0D);

        assertEquals(-10.0D, pose.fovDelta(), 1.0E-6D);
        assertTrue(pose.cameraPos().z < playerEye.z(), "over-the-shoulder pulls slightly behind player");
        assertTrue(pose.pitch() >= -45.0F && pose.pitch() <= 45.0F);
    }

    @Test
    void collisionPullInClampsSafelyAndReleaseRestoresInactiveState() {
        double clipped = ConversationCameraController.clampClippedDistance(1.25D, 0.5D);
        assertTrue(clipped >= 0.25D && clipped < 1.25D);
        assertEquals(1.25D, ConversationCameraController.clampClippedDistance(1.25D, 1.0D));

        ConversationCameraController.release();
        assertFalse(ConversationCameraController.isActive());
    }
}
