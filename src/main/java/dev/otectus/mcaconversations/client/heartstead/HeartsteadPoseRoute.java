package dev.otectus.mcaconversations.client.heartstead;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.client.expression.McaPoseAdapter;
import dev.otectus.mcaconversations.client.expression.VillagerExpressionController;
import dev.otectus.mcaconversations.compat.McaCompat;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.fml.ModList;

/**
 * Client animation coordination between MCA: Conversations procedural expressions and Heartstead's
 * {@code Animator.animate} tail pass on {@code VillagerEntityModelMCA}.
 */
public final class HeartsteadPoseRoute {

    private static final String ANIMATOR_CLASS = "com.delirium.pueblovivo.client.Animator";
    private static final int UNOBSERVED_LIMIT = 400;

    private static Boolean verified;
    private static boolean stoodDown;
    private static int unobserved;
    private static long observations;
    private static long yields;

    private HeartsteadPoseRoute() {
    }

    /**
     * Returns true when {@link McaPoseAdapter#afterSetup} should stand aside so
     * {@link #afterHeartsteadAnimate} applies the Conversations pose right after Heartstead's
     * {@code Animator.animate} pass.
     */
    public static boolean handles(LivingEntity entity) {
        if (stoodDown || !verified() || !McaConversationsConfig.heartsteadEnabled()
                || entity == null || !McaCompat.isMcaVillager(entity)
                || !VillagerExpressionController.hasActiveFor(entity)) {
            return false;
        }
        if (++unobserved > UNOBSERVED_LIMIT) {
            stoodDown = true;
            McaConversations.LOGGER.warn(
                    "[expressions] Heartstead Animator is loaded but never ran for a gesturing villager; "
                            + "Conversations applies its gestures directly.");
            return false;
        }
        return true;
    }

    public static void afterHeartsteadAnimate(HumanoidModel<?> model, LivingEntity entity, float ageInTicks) {
        unobserved = 0;
        observations++;
        if (model == null || entity == null || !McaConversationsConfig.heartsteadEnabled()
                || !VillagerExpressionController.any()
                || !VillagerExpressionController.hasActiveFor(entity)) {
            return;
        }
        McaConversationsConfig.HeartsteadAnimationOwner owner =
                McaConversationsConfig.heartsteadAnimationOwner();
        long gameTime = entity.level() != null ? entity.level().getGameTime() : 0L;
        switch (owner) {
            case COORDINATED -> {
                if (HeartsteadClientBridge.hasActiveHeartsteadGesture(entity.getId(), gameTime)) {
                    yields++;
                    return;
                }
                McaPoseAdapter.applyFromExternalRoute(model, entity, ageInTicks);
                HeartsteadClientBridge.syncVillagerMCAWearParts(model);
            }
            case HEARTSTEAD_PRIORITY -> {
                HeartsteadClientBridge.ClientStateData state =
                        HeartsteadClientBridge.clientState(entity.getId(), gameTime);
                if (state.gestureActive() || state.holdActive()
                        || (!state.emotion().isEmpty() && !"NEUTRAL".equalsIgnoreCase(state.emotion()))) {
                    yields++;
                    return;
                }
                McaPoseAdapter.applyFromExternalRoute(model, entity, ageInTicks);
                HeartsteadClientBridge.syncVillagerMCAWearParts(model);
            }
            case CONVERSATIONS_PRIORITY -> {
                McaPoseAdapter.applyFromExternalRoute(model, entity, ageInTicks);
                HeartsteadClientBridge.syncVillagerMCAWearParts(model);
            }
        }
    }

    private static boolean verified() {
        if (verified == null) {
            verified = probe();
        }
        return verified;
    }

    private static boolean probe() {
        try {
            ModList mods = ModList.get();
            if (mods == null || !mods.isLoaded("pueblovivo")) {
                return false;
            }
            Class<?> cls = Class.forName(ANIMATOR_CLASS, false, HeartsteadPoseRoute.class.getClassLoader());
            for (var m : cls.getDeclaredMethods()) {
                if (m.getName().equals("animate")) {
                    return true;
                }
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    public static void forget() {
        unobserved = 0;
    }

    public static String describe() {
        String state = verified == null || !verified ? "not in use"
                : (stoodDown ? "stood down" : "active (" + McaConversationsConfig.heartsteadAnimationOwner() + ")");
        return "heartstead route " + state + ", " + observations + " pass(es), " + yields + " yield(s)";
    }
}
