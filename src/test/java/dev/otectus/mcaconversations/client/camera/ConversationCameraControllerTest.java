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

    @Test
    void cinematicFramingAdaptsToBabyAdultAndTallEntityHeights() {
        Vec3 playerEye = new Vec3(0.0D, 1.62D, 0.0D);
        Vec3 babyFocus = new Vec3(0.0D, 0.81D, 2.5D);
        Vec3 adultFocus = new Vec3(0.0D, 1.62D, 2.5D);
        Vec3 tallFocus = new Vec3(0.0D, 2.40D, 2.5D);

        ConversationCameraController.FramingPose baby = ConversationCameraController
                .computeCinematicFraming(playerEye, babyFocus, 0.81D, 1.0F, -6.0D);
        ConversationCameraController.FramingPose adult = ConversationCameraController
                .computeCinematicFraming(playerEye, adultFocus, 1.62D, 1.0F, -6.0D);
        ConversationCameraController.FramingPose tall = ConversationCameraController
                .computeCinematicFraming(playerEye, tallFocus, 2.40D, 1.0F, -6.0D);

        assertTrue(Double.isFinite(baby.cameraPos().y) && baby.cameraPos().y < adult.cameraPos().y);
        assertTrue(Double.isFinite(tall.cameraPos().y) && tall.cameraPos().y > adult.cameraPos().y);
        assertTrue(baby.cameraPos().distanceTo(babyFocus) < adult.cameraPos().distanceTo(adultFocus));
        assertTrue(tall.cameraPos().distanceTo(tallFocus) > adult.cameraPos().distanceTo(adultFocus));
        assertTrue(baby.pitch() >= -45.0F && baby.pitch() <= 45.0F);
        assertTrue(tall.pitch() >= -45.0F && tall.pitch() <= 45.0F);
    }
}
