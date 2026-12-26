package dev.otectus.mcaconversations.client.expression;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.compat.McaCompat;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.fml.ModList;

/**
 * Coordination with Townstead's own villager animation (handoff §9.2), on the client.
 *
 * <p>Townstead poses MCA villagers from the tail of MCA's villager model setup: it resets the channels
 * {@code setupAnim} leaves stale (every translation, the torso's tilt, the head's roll), runs its sources
 * — CEM, root, seated, performance and emote poses — and then synchronises sleeves, trousers, body wear
 * and the chest. A Conversations pose applied before that would be half erased; one applied after would
 * compete by mixin order. So when Townstead is installed and its bridge is verified, the direct hook
 * stands aside for MCA villagers, and a guarded optional mixin runs the same pose at the one point between
 * Townstead's sources and its sync — and only when Townstead's sources left the villager's parts exactly
 * as they found them. Whatever Townstead posed that frame, it owns; Conversations yields.
 *
 * <p>That last test is made by comparison rather than by reading Townstead: the parts' rotations are
 * snapshotted right after Townstead clears its residue and compared just before its sync. It needs no
 * Townstead type, no private field and no list of Townstead's sources, so it holds for whatever sources a
 * future Townstead adds. Alternate rigs ({@code applyRig}) are never posed.
 *
 * <p>"Verified" means the insertion point exists in the installed jar: the bridge class with its
 * {@code apply}, {@code applyRig}, {@code clearStaleResidue} and {@code syncMcaDependentParts}, the check
 * {@code TownsteadAnimationProbeTest} runs against the published 0.7.6 and 0.8.0 jars. If it is verified but
 * never reached — Townstead's own model mixin did not apply — the route reports that once and stands down,
 * and the direct hook resumes, since nothing of Townstead's is then posing these villagers.
 */
public final class TownsteadPoseRoute {

    static final String BRIDGE = "com.aetherianartificer.townstead.client.animation.McaAnimationBridge";
    /** Villager renders with an active expression that reached neither hook before the route stands down. */
    static final int UNOBSERVED_LIMIT = 400;
    private static final float EPSILON = 1.0E-4F;

    private static Boolean verified;
    private static boolean stoodDown;
    private static boolean rig;
    private static boolean snapshotTaken;
    private static final float[] SNAPSHOT = new float[18];
    private static HumanoidModel<?> currentModel;
    private static LivingEntity currentEntity;
    private static float currentAge;
    private static int unobserved;
    private static long observations;
    private static long yields;

    private TownsteadPoseRoute() {
    }

    /** From the {@code HumanoidModel#setupAnim} HEAD hook: the model and villager being set up. */
    static void recordSetup(HumanoidModel<?> model, LivingEntity entity, float ageInTicks) {
        currentModel = model;
        currentEntity = entity;
        currentAge = ageInTicks;
    }

    /** True when Townstead's bridge, not the direct hook, applies this villager's expression. */
    static boolean handles(LivingEntity entity) {
        if (stoodDown || !verified() || !McaCompat.isMcaVillager(entity)
                || VillagerExpressionController.activeFor(entity).isEmpty()) {
            return false;
        }
        if (++unobserved > UNOBSERVED_LIMIT) {
            stoodDown = true;
            McaConversations.LOGGER.warn("[expressions] Townstead's animation bridge is installed but never ran for a "
                    + "gesturing villager; Conversations applies its gestures directly from now on.");
            return false;
        }
        return true;
    }

    // --- the bridge's four moments ---------------------------------------------------------------

    public static void frameStart() {
        snapshotTaken = false;
    }

    public static void rig(boolean inRig) {
        if (inRig) {
            unobserved = 0;
        }
        rig = inRig;
    }

    public static void beforeSources() {
        HumanoidModel<?> model = currentModel;
        if (model == null || rig || snapshotTaken) {
            return;
        }
        save(model, SNAPSHOT);
        snapshotTaken = true;
    }

    public static void beforeSync() {
        unobserved = 0;
        observations++;
        HumanoidModel<?> model = currentModel;
        LivingEntity entity = currentEntity;
        if (rig || !snapshotTaken || model == null || entity == null || !VillagerExpressionController.any()
                || VillagerExpressionController.activeFor(entity).isEmpty()) {
            return;
        }
        if (changedSinceSnapshot(model)) {
            yields++;
            return;
        }
        McaPoseAdapter.applyFromTownstead(model, entity, currentAge);
    }

    private static void save(HumanoidModel<?> model, float[] out) {
        ModelPart[] parts = {model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
        for (int i = 0; i < parts.length; i++) {
            out[i * 3] = parts[i].xRot;
            out[i * 3 + 1] = parts[i].yRot;
            out[i * 3 + 2] = parts[i].zRot;
        }
    }

    private static boolean changedSinceSnapshot(HumanoidModel<?> model) {
        float[] now = new float[18];
        save(model, now);
        for (int i = 0; i < now.length; i++) {
            if (Math.abs(now[i] - SNAPSHOT[i]) > EPSILON) {
                return true;
            }
        }
        return false;
    }

    static boolean verified() {
        if (verified == null) {
            verified = probe();
            if (verified) {
                McaConversations.LOGGER.info("[expressions] Townstead animation bridge verified; gestures are applied "
                        + "through it and yield to Townstead's own poses.");
            }
        }
        return verified;
    }

    private static boolean probe() {
        try {
            if (!ModList.get().isLoaded("townstead")) {
                return false;
            }
            Class<?> bridge = Class.forName(BRIDGE, false, TownsteadPoseRoute.class.getClassLoader());
            bridge.getDeclaredMethod("syncMcaDependentParts", HumanoidModel.class, ModelPart.class,
                    float.class, float.class, float.class);
            boolean apply = false;
            boolean residue = false;
            boolean applyRig = false;
            for (var method : bridge.getDeclaredMethods()) {
                String name = method.getName();
                apply |= name.equals("apply");
                residue |= name.equals("clearStaleResidue") || name.equals("clearHostResidue")
                        || name.equals("clearStaleBend") || name.equals("clearRigResidue");
                applyRig |= name.equals("applyRig");
            }
            if (!apply || !residue || !applyRig) {
                throw new NoSuchMethodException("apply/applyRig/clearStaleResidue|clearHostResidue|clearStaleBend");
            }
            return true;
        } catch (Throwable absent) {
            if (ModList.get() != null && ModList.get().isLoaded("townstead")) {
                McaConversations.LOGGER.warn("[expressions] Townstead is installed but its animation bridge could not "
                        + "be verified ({}); gestures are applied directly.", absent.toString());
            }
            return false;
        }
    }

    /** Releases per-entity render refs as soon as RenderLivingEvent.Post completes. */
    public static void clearFrameRefs() {
        currentModel = null;
        currentEntity = null;
        snapshotTaken = false;
    }

    /** Logout or world change: no reference to the last model or villager outlives its world. */
    public static void forget() {
        currentModel = null;
        currentEntity = null;
        snapshotTaken = false;
        rig = false;
        stoodDown = false;
        unobserved = 0;
    }

    /** For diagnostics: whether the route is in use, how often it ran and how often it yielded. */
    public static String describe() {
        return "townstead route " + (verified != null && verified ? (stoodDown ? "stood down" : "active") : "not in use")
                + ", " + observations + " pass(es), " + yields + " yield(s)";
    }
}
