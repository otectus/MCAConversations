package dev.otectus.mcaconversations.client.camera;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.client.ClientSocialSink;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceController;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.UUID;

/**
 * Smooth over-the-shoulder &amp; speaker-framing cinematic camera controller for 2.0.0
 * ({@code DialogueMenuStyle.CINEMATIC}). Automatically yields to Townstead screens, reduced-motion/OFF
 * profiles, combat danger, and pulls in along {@link ClipContext.Block#VISUAL} rays to prevent wall clipping.
 */
@Mod.EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT)
public final class ConversationCameraController {

    @FunctionalInterface
    public interface PosSetter {
        void set(double x, double y, double z);
    }

    @FunctionalInterface
    public interface RotSetter {
        void set(float yRot, float xRot);
    }

    public record FramingPose(Vec3 cameraPos, float yaw, float pitch, double fovDelta) {
    }

    private static float blendProgress;
    private static Vec3 smoothedCamPos;
    private static float smoothedYaw;
    private static float smoothedPitch;
    private static boolean hadPose;

    private ConversationCameraController() {
    }

    public static void release() {
        blendProgress = 0.0F;
        smoothedCamPos = null;
        hadPose = false;
    }

    public static boolean isActive() {
        return blendProgress > 0.01F;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        boolean want = shouldFrame(mc);
        float step = (float) Math.max(0.05D, McaConversationsConfig.cinematicSmoothness());
        if (want) {
            blendProgress = Math.min(1.0F, blendProgress + step);
        } else {
            blendProgress = Math.max(0.0F, blendProgress - Math.max(0.25F, step));
            if (blendProgress <= 0.001F) {
                release();
            }
        }
    }

    @SubscribeEvent
    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (blendProgress <= 0.01F || !shouldFrame(Minecraft.getInstance())) {
            return;
        }
        double delta = McaConversationsConfig.cinematicFovOffset() * easeCubic(blendProgress);
        event.setFOV(Math.max(30.0D, event.getFOV() + delta));
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        release();
    }

    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone event) {
        release();
    }

    public static boolean shouldFrame(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null || !mc.player.isAlive() || mc.player.isSleeping()) {
            return false;
        }
        if (!ClientChoiceController.cinematicDialogueEnabled()
                || !McaConversationsConfig.cinematicCameraEnabled()
                || ClientChoiceController.motionMode() == McaConversationsConfig.MotionMode.OFF) {
            return false;
        }
        if (mc.player.hurtTime > 0) {
            return false;
        }
        Object currentScreen = mc.screen;
        if (currentScreen == null) {
            return false;
        }
        if (McaConversationsConfig.cinematicYieldToTownstead()
                && currentScreen.getClass().getName().startsWith("com.aetherianartificer.townstead.")) {
            return false;
        }
        return ClientChoiceMessages.isOwnedDialogueScreen(currentScreen);
    }

    public static void applyToCamera(
            Camera camera,
            BlockGetter level,
            Entity cameraEntity,
            float partialTick,
            PosSetter posSetter,
            RotSetter rotSetter) {
        if (blendProgress <= 0.01F || camera == null || level == null || cameraEntity == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        Vec3 targetFocus = resolveFocusPoint(mc, partialTick);
        if (targetFocus == null) {
            return;
        }

        Vec3 basePos = camera.getPosition();
        Vec3 eye = cameraEntity.getEyePosition(partialTick);
        FramingPose ideal = computeIdealFraming(eye, targetFocus, blendProgress, McaConversationsConfig.cinematicFovOffset());
        Vec3 clippedPos = resolveCollisionClip(level, eye, ideal.cameraPos(), cameraEntity);
        Vec3 blendedPos = basePos.lerp(clippedPos, easeCubic(blendProgress));

        double smoothRate = ClientChoiceController.motionMode() == McaConversationsConfig.MotionMode.REDUCED
                ? Math.min(1.0D, McaConversationsConfig.cinematicSmoothness() * 1.8D)
                : McaConversationsConfig.cinematicSmoothness();
        if (!hadPose || smoothedCamPos == null) {
            smoothedCamPos = blendedPos;
            smoothedYaw = ideal.yaw();
            smoothedPitch = ideal.pitch();
            hadPose = true;
        } else {
            smoothedCamPos = smoothedCamPos.lerp(blendedPos, smoothRate);
            smoothedYaw = Mth.rotLerp((float) smoothRate, smoothedYaw, ideal.yaw());
            smoothedPitch = Mth.lerp((float) smoothRate, smoothedPitch, ideal.pitch());
        }
        posSetter.set(smoothedCamPos.x, smoothedCamPos.y, smoothedCamPos.z);
        rotSetter.set(smoothedYaw, smoothedPitch);
    }

    /** Pure framing calculation supporting both single speaker and group conversation targets. */
    public static FramingPose computeIdealFraming(Vec3 playerEye, Vec3 targetFocus, float alpha, double fovOffset) {
        double eased = easeCubic(Math.max(0.0F, Math.min(1.0F, alpha)));
        Vec3 toTarget = targetFocus.subtract(playerEye);
        double flatLen = Math.hypot(toTarget.x, toTarget.z);
        Vec3 forward = flatLen > 1.0E-4D
                ? new Vec3(toTarget.x / flatLen, 0.0D, toTarget.z / flatLen)
                : new Vec3(0.0D, 0.0D, 1.0D);
        // Right-hand perpendicular vector for gentle over-the-shoulder offset
        Vec3 right = new Vec3(-forward.z, 0.0D, forward.x);

        Vec3 camPos = playerEye
                .add(forward.scale(-1.25D * eased))
                .add(right.scale(0.65D * eased))
                .add(0.0D, 0.15D * eased, 0.0D);

        Vec3 lookPoint = targetFocus.add(0.0D, -0.05D, 0.0D);
        Vec3 dir = lookPoint.subtract(camPos);
        double horiz = Math.hypot(dir.x, dir.z);
        float yaw = (float) (Mth.atan2(dir.z, dir.x) * (180.0D / Math.PI)) - 90.0F;
        float pitch = (float) -(Mth.atan2(dir.y, Math.max(1.0E-4D, horiz)) * (180.0D / Math.PI));
        return new FramingPose(camPos, yaw, Mth.clamp(pitch, -45.0F, 45.0F), fovOffset * eased);
    }

    /** Pulls camera forward cleanly when solid blocks obstruct the visual ray. */
    public static Vec3 resolveCollisionClip(BlockGetter level, Vec3 origin, Vec3 desired, Entity entity) {
        if (level == null || origin == null || desired == null || entity == null) {
            return desired;
        }
        try {
            BlockHitResult hit = level.clip(new ClipContext(
                    origin, desired, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity));
            if (hit.getType() != HitResult.Type.MISS) {
                Vec3 hitLoc = hit.getLocation();
                Vec3 back = origin.subtract(hitLoc);
                double len = back.length();
                return len > 0.25D ? hitLoc.add(back.scale(0.18D / len)) : origin;
            }
        } catch (Throwable ignored) {
        }
        return desired;
    }

    /** Clamps collision distance analytically for unit-testable bounds. */
    public static double clampClippedDistance(double desiredDistance, double hitFraction) {
        if (hitFraction < 1.0D) {
            return Math.max(0.25D, desiredDistance * Math.max(0.1D, hitFraction) - 0.18D);
        }
        return desiredDistance;
    }

    public static double easeCubic(double t) {
        double c = Math.max(0.0D, Math.min(1.0D, t));
        return 1.0D - Math.pow(1.0D - c, 3.0D);
    }

    private static Vec3 resolveFocusPoint(Minecraft mc, float partialTick) {
        var groupOpt = ClientSocialSink.activeGroup();
        if (groupOpt.isPresent() && !groupOpt.get().participantVillagerIds().isEmpty()) {
            List<UUID> ids = groupOpt.get().participantVillagerIds();
            Vec3 sum = Vec3.ZERO;
            int count = 0;
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (ids.contains(entity.getUUID())) {
                    sum = sum.add(entity.getEyePosition(partialTick));
                    count++;
                }
            }
            if (count > 0) {
                return sum.scale(1.0D / count);
            }
        }
        UUID speakerId = ClientChoiceMessages.screenVillagerId();
        if (speakerId == null) {
            return null;
        }
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (speakerId.equals(entity.getUUID())) {
                return entity.getEyePosition(partialTick);
            }
        }
        return null;
    }
}
