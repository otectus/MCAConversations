package dev.otectus.mcaconversations.client.expression;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.expression.ExpressionBone;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Applies a sampled expression to an MCA villager's model, and takes it off again (handoff §6.1).
 *
 * <h2>Where</h2>
 *
 * <p>At the end of vanilla {@code HumanoidModel#setupAnim}: MCA's villager model calls it first, then
 * applies its dimensions and copies sleeves, trousers, body wear and the chest wear from the base parts,
 * and its layers copy the posed parts into the clothing, hair and armour models — so wear, armour and the
 * held item follow the gesture through MCA's own code, and the pose is applied exactly once. With
 * Townstead installed and its animation bridge verified ({@link TownsteadPoseRoute}), this direct hook
 * stands aside for MCA villagers and the same {@link #apply} runs from inside Townstead's bridge instead,
 * after Townstead's own sources and before it synchronises the dependent parts; when Townstead posed the
 * villager that frame, Conversations yields.
 *
 * <h2>What</h2>
 *
 * <p>Head and arms, rotation only. The head is additive — a nod dips from wherever the villager is
 * looking — and the arms are absolute targets blended from the native pose. Torso, legs and the root are
 * not applied in this release: MCA's 1.20.1 chest part is drawn outside the torso transform, so a torso
 * turn would leave it behind, and a conversational gesture never moves the root. Amplitude follows the
 * client's motion preference (reduced motion plays a smaller gesture, motion off plays none).
 *
 * <h2>Restoring</h2>
 *
 * <p>Renderer models are shared by every villager and re-used for GUI portraits in the same frame. Every
 * part this touches is snapshotted before it is changed and put back at the start of the model's next
 * {@code setupAnim} and when the entity's render ends, so nothing — not a head tilt {@code setupAnim}
 * would never reset — leaks into the next villager drawn with the same model.
 */
public final class McaPoseAdapter {

    private static final ExpressionBone[] APPLIED = {ExpressionBone.HEAD, ExpressionBone.RIGHT_ARM, ExpressionBone.LEFT_ARM};
    /** model -> the pose of head, hat, right arm and left arm before an application, 6 floats each. */
    private static final Map<HumanoidModel<?>, float[][]> DIRTY = new IdentityHashMap<>();
    private static final float[] SAMPLE = new float[3];

    private McaPoseAdapter() {
    }

    /**
     * {@code HumanoidModel#setupAnim} HEAD: undo a previous application before the native pose is computed,
     * and note which model and villager are being set up, for Townstead's bridge a moment later.
     */
    public static void beforeSetup(HumanoidModel<?> model, LivingEntity entity, float ageInTicks) {
        if (!DIRTY.isEmpty()) {
            restore(model);
        }
        TownsteadPoseRoute.recordSetup(model, entity, ageInTicks);
    }

    /** {@code HumanoidModel#setupAnim} TAIL: the direct route. */
    public static void afterSetup(HumanoidModel<?> model, LivingEntity entity, float ageInTicks) {
        if (!VillagerExpressionController.any() || entity == null) {
            return;
        }
        if (TownsteadPoseRoute.handles(entity)
                || dev.otectus.mcaconversations.client.heartstead.HeartsteadPoseRoute.handles(entity)) {
            return;
        }
        apply(model, entity, ageInTicks);
    }

    /** From inside Townstead's bridge, after its sources and before its dependent-part sync (no yield check here). */
    static void applyFromTownstead(HumanoidModel<?> model, LivingEntity entity, float ageInTicks) {
        if (VillagerExpressionController.any() && entity != null
                && !dev.otectus.mcaconversations.client.heartstead.HeartsteadPoseRoute.handles(entity)) {
            apply(model, entity, ageInTicks);
        }
    }

    /** From inside external animation routes (such as Heartstead), applying at most once per render pass. */
    public static void applyFromExternalRoute(HumanoidModel<?> model, LivingEntity entity, float ageInTicks) {
        if (VillagerExpressionController.any() && entity != null && !DIRTY.containsKey(model)) {
            apply(model, entity, ageInTicks);
        }
    }

    static void apply(HumanoidModel<?> model, LivingEntity entity, float ageInTicks) {
        Optional<VillagerExpressionController.Active> found = VillagerExpressionController.activeFor(entity);
        if (found.isEmpty()) {
            return;
        }
        VillagerExpressionController.Active active = found.get();
        float amplitude = McaConversationsConfig.gestureAmplitude() * active.weight();
        if (amplitude <= 0.0F) {
            return;
        }
        float rawPartial = ageInTicks - entity.tickCount;
        if (Math.abs(rawPartial) < 1.0E-5F) {
            rawPartial = net.minecraft.client.Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
        }
        float partial = Math.max(0.0F, Math.min(1.0F, rawPartial));
        snapshot(model);
        for (ExpressionBone bone : APPLIED) {
            if ((active.boneMask & bone.bit()) == 0) {
                continue;
            }
            ModelPart part = part(model, bone);
            if (bone == ExpressionBone.HEAD) {
                if (active.playback.rotation(bone, partial, 0.0F, 0.0F, 0.0F, SAMPLE)) {
                    part.xRot += amplitude * SAMPLE[0];
                    part.yRot += amplitude * SAMPLE[1];
                    part.zRot += amplitude * SAMPLE[2];
                }
            } else {
                float baseX = part.xRot;
                float baseY = part.yRot;
                float baseZ = part.zRot;
                if (active.playback.rotation(bone, partial, baseX, baseY, baseZ, SAMPLE)) {
                    part.xRot = baseX + amplitude * wrap(SAMPLE[0] - baseX);
                    part.yRot = baseY + amplitude * wrap(SAMPLE[1] - baseY);
                    part.zRot = baseZ + amplitude * wrap(SAMPLE[2] - baseZ);
                }
            }
        }
        // setupAnim copied the hat from the head before this ran; keep the hat on the head.
        model.hat.copyFrom(model.head);
    }

    /** Puts back what {@link #apply} changed on this model; a no-op for a model it never touched. */
    public static void restore(HumanoidModel<?> model) {
        float[][] saved = DIRTY.remove(model);
        if (saved == null) {
            return;
        }
        load(model.head, saved[0]);
        load(model.hat, saved[1]);
        load(model.rightArm, saved[2]);
        load(model.leftArm, saved[3]);
    }

    /** Restores every touched model; called when a frame's level rendering is done. */
    public static void restoreAll() {
        if (!DIRTY.isEmpty()) {
            for (HumanoidModel<?> model : java.util.List.copyOf(DIRTY.keySet())) {
                restore(model);
            }
        }
    }

    private static void snapshot(HumanoidModel<?> model) {
        if (DIRTY.containsKey(model)) {
            return;
        }
        DIRTY.put(model, new float[][] {save(model.head), save(model.hat), save(model.rightArm), save(model.leftArm)});
    }

    private static float[] save(ModelPart part) {
        return new float[] {part.x, part.y, part.z, part.xRot, part.yRot, part.zRot};
    }

    private static void load(ModelPart part, float[] saved) {
        part.x = saved[0];
        part.y = saved[1];
        part.z = saved[2];
        part.xRot = saved[3];
        part.yRot = saved[4];
        part.zRot = saved[5];
    }

    private static ModelPart part(HumanoidModel<?> model, ExpressionBone bone) {
        return switch (bone) {
            case HEAD -> model.head;
            case RIGHT_ARM -> model.rightArm;
            case LEFT_ARM -> model.leftArm;
            default -> throw new IllegalArgumentException("not applied: " + bone);
        };
    }

    /** The shortest signed angle, so blending never swings the long way round. */
    static float wrap(float radians) {
        float wrapped = (float) Math.IEEEremainder(radians, Math.PI * 2.0D);
        return wrapped <= (float) -Math.PI ? wrapped + (float) (Math.PI * 2.0D) : wrapped;
    }
}
