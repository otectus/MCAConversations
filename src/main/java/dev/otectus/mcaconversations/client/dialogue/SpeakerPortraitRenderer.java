package dev.otectus.mcaconversations.client.dialogue;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.client.speech.MobCompatClientBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;

import java.util.Optional;

/**
 * Shared, pose-isolated, face-centered portrait renderer for all Conversations dialogue styles
 * and Social Journal surfaces.
 *
 * <p>Frames every speaker (adult, child, dwarf, tall villager, native nonhuman species such as
 * Ribbits/Guard Ribbits/Kobolds, sleeping, sitting, riding, crouching, or swimming) around its
 * standing eye height so its face is centered with consistent padding inside the portrait well.
 * Restores all temporary entity and GL/dispatcher state in {@code finally}, even on exceptions,
 * and NEVER mutates entity health or world state.
 */
@Mod.EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT)
public final class SpeakerPortraitRenderer {

    private static final float ADULT_EYE_HEIGHT = 1.62F;
    private static final float MIN_HEAD_SPAN = 0.44F;
    private static final float MAX_HEAD_SPAN = 0.78F;
    private static final float HEAD_SPAN_RATIO = 0.36F;
    private static final float EYE_VERTICAL_RATIO = 0.52F;

    private static boolean rendering;

    private SpeakerPortraitRenderer() {
    }

    /** True while a GUI portrait render pass is active (suppresses nameplates cleanly via event). */
    public static boolean isRendering() {
        return rendering;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderNameTag(RenderNameTagEvent event) {
        if (rendering) {
            event.setResult(Event.Result.DENY);
        }
    }

    /** Computed portrait placement in GUI pixels for a speaker of given standing dimensions. */
    public record Framing(float scale, float eyeHeight, float anchorX, float anchorY) {
    }

    /**
     * Pure face-centering calculation testable without an OpenGL or Minecraft runtime.
     *
     * <p>Places {@code standingEyeHeight} at {@code EYE_VERTICAL_RATIO} down from the top of the
     * inner portrait rect, scaling so the head/upper-bust spans the inner frame height cleanly.
     */
    public static Framing computeFraming(int innerX, int innerY, int innerW, int innerH,
                                         float standingHeight, float standingEyeHeight) {
        int safeW = Math.max(4, innerW);
        int safeH = Math.max(4, innerH);
        float height = Float.isFinite(standingHeight) && standingHeight > 0.15F ? standingHeight : 1.95F;
        float eye = Float.isFinite(standingEyeHeight) && standingEyeHeight > 0.1F
                ? standingEyeHeight
                : Math.min(height * 0.83F, ADULT_EYE_HEIGHT);
        float headSpan = Mth.clamp(height * HEAD_SPAN_RATIO, MIN_HEAD_SPAN, MAX_HEAD_SPAN);
        float fitDim = Math.min(safeH, safeW * 1.15F);
        float scale = Math.max(8.0F, fitDim / headSpan);
        float anchorX = innerX + safeW * 0.5F;
        float targetEyeScreenY = innerY + safeH * EYE_VERTICAL_RATIO;
        // Entity space Y-up maps to screen Y-down: yScreen = anchorY - yEntity * scale.
        float anchorY = targetEyeScreenY + eye * scale;
        return new Framing(scale, eye, anchorX, anchorY);
    }

    /**
     * Draws a front-facing, upright close-up portrait of {@code speaker} inside {@code frame}
     * inset by {@code inset} pixels. Safe against exceptions, null speakers, sleeping/riding poses,
     * and recursive calls.
     */
    public static boolean render(GuiGraphics graphics, DialogueChoiceLayout.Rect frame,
                                 int inset, LivingEntity speaker) {
        if (rendering || graphics == null || frame == null) {
            return false;
        }
        int innerX = frame.x() + inset;
        int innerY = frame.y() + inset;
        int innerW = frame.width() - inset * 2;
        int innerH = frame.height() - inset * 2;
        if (innerW <= 4 || innerH <= 4) {
            return false;
        }
        if (speaker == null) {
            drawNeutralPlaceholder(graphics, innerX, innerY, innerW, innerH);
            return false;
        }
        LivingEntity resolved = MobCompatClientBridge.portraitTargetOf(speaker);
        LivingEntity target = resolved != null ? resolved : speaker;

        float standingHeight = resolveStandingHeight(target);
        float standingEye = resolveStandingEyeHeight(target, standingHeight);
        Framing framing = computeFraming(innerX, innerY, innerW, innerH, standingHeight, standingEye);
        // If the speaker is currently mounted/sitting, counteract the vertical sitting offset on the
        // render matrix only — never dismount or mutate world vehicle state.
        float sittingCompensation = target.isPassenger() ? Math.min(0.45F, standingHeight * 0.22F) * framing.scale() : 0.0F;

        // Save all transient client-side display fields before isolating GUI pose.
        // NEVER mutate entity health or server-synced data.
        float savedBodyRot = target.yBodyRot;
        float savedBodyRotO = target.yBodyRotO;
        float savedYRot = target.getYRot();
        float savedYRotO = target.yRotO;
        float savedXRot = target.getXRot();
        float savedXRotO = target.xRotO;
        float savedHeadRot = target.yHeadRot;
        float savedHeadRotO = target.yHeadRotO;
        Pose savedPose = target.getPose();
        Optional<BlockPos> savedSleepingPos = target.getSleepingPos();
        boolean savedShift = target.isShiftKeyDown();
        boolean savedSwim = target.isSwimming();
        boolean savedNameVisible = target.isCustomNameVisible();
        int savedFireTicks = target.getRemainingFireTicks();

        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        boolean scissorActive = false;
        rendering = true;
        try {
            if (savedSleepingPos.isPresent()) {
                target.clearSleepingPos();
            }
            if (savedPose != Pose.STANDING) {
                target.setPose(Pose.STANDING);
            }
            if (savedShift) {
                target.setShiftKeyDown(false);
            }
            if (savedSwim) {
                target.setSwimming(false);
            }
            if (savedNameVisible) {
                target.setCustomNameVisible(false);
            }
            if (savedFireTicks > 0) {
                target.setRemainingFireTicks(0);
            }

            target.yBodyRot = 180.0F;
            target.yBodyRotO = 180.0F;
            target.setYRot(180.0F);
            target.yRotO = 180.0F;
            target.setXRot(0.0F);
            target.xRotO = 0.0F;
            target.yHeadRot = 180.0F;
            target.yHeadRotO = 180.0F;

            graphics.enableScissor(innerX, innerY, innerX + innerW, innerY + innerH);
            scissorActive = true;

            Quaternionf flipZ = new Quaternionf().rotateZ((float) Math.PI);
            Quaternionf cameraPitch = new Quaternionf();
            graphics.pose().pushPose();
            try {
                graphics.pose().translate(framing.anchorX(), framing.anchorY() - sittingCompensation, 50.0F);
                graphics.pose().scale(framing.scale(), framing.scale(), -framing.scale());
                graphics.pose().mulPose(flipZ);
                Lighting.setupForEntityInInventory();
                dispatcher.overrideCameraOrientation(cameraPitch);
                dispatcher.setRenderShadow(false);
                RenderSystem.runAsFancy(() -> dispatcher.render(
                        target, 0.0D, 0.0D, 0.0D, 0.0F, 1.0F,
                        graphics.pose(), graphics.bufferSource(), 15728880));
                graphics.flush();
            } finally {
                dispatcher.setRenderShadow(true);
                graphics.pose().popPose();
                Lighting.setupFor3DItems();
            }
            return true;
        } catch (Throwable ignored) {
            drawNeutralPlaceholder(graphics, innerX, innerY, innerW, innerH);
            return false;
        } finally {
            if (scissorActive) {
                graphics.disableScissor();
            }
            target.yBodyRot = savedBodyRot;
            target.yBodyRotO = savedBodyRotO;
            target.setYRot(savedYRot);
            target.yRotO = savedYRotO;
            target.setXRot(savedXRot);
            target.xRotO = savedXRotO;
            target.yHeadRot = savedHeadRot;
            target.yHeadRotO = savedHeadRotO;
            if (target.getPose() != savedPose) {
                target.setPose(savedPose);
            }
            if (savedSleepingPos.isPresent()) {
                target.setSleepingPos(savedSleepingPos.get());
            }
            if (target.isShiftKeyDown() != savedShift) {
                target.setShiftKeyDown(savedShift);
            }
            if (target.isSwimming() != savedSwim) {
                target.setSwimming(savedSwim);
            }
            if (target.isCustomNameVisible() != savedNameVisible) {
                target.setCustomNameVisible(savedNameVisible);
            }
            if (savedFireTicks > 0) {
                target.setRemainingFireTicks(savedFireTicks);
            }
            rendering = false;
        }
    }

    private static void drawNeutralPlaceholder(GuiGraphics g, int x, int y, int w, int h) {
        int headSize = Math.max(6, Math.min(w, h) / 3);
        int cx = x + w / 2;
        int cy = y + Math.max(4, h / 3);
        g.fill(cx - headSize / 2, cy - headSize / 2, cx + headSize / 2, cy + headSize / 2, 0x554A3E32);
        int bodyW = Math.min(w - 4, headSize * 2);
        int bodyTop = cy + headSize / 2 + 2;
        int bodyBot = Math.min(y + h - 2, bodyTop + headSize);
        if (bodyBot > bodyTop) {
            g.fill(cx - bodyW / 2, bodyTop, cx + bodyW / 2, bodyBot, 0x444A3E32);
        }
    }

    private static float resolveStandingHeight(LivingEntity speaker) {
        try {
            float h = speaker.getDimensions(Pose.STANDING).height;
            if (Float.isFinite(h) && h > 0.15F) {
                return h;
            }
        } catch (Throwable ignored) {
        }
        float bb = speaker.getBbHeight();
        return Float.isFinite(bb) && bb > 0.15F ? bb : 1.95F;
    }

    private static float resolveStandingEyeHeight(LivingEntity speaker, float standingHeight) {
        try {
            float eye = speaker.getEyeHeight(Pose.STANDING);
            if (Float.isFinite(eye) && eye > 0.1F) {
                return eye;
            }
        } catch (Throwable ignored) {
        }
        return standingHeight * 0.83F;
    }
}
