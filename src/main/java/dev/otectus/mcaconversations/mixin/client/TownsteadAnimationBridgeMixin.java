package dev.otectus.mcaconversations.mixin.client;

import dev.otectus.mcaconversations.client.expression.TownsteadPoseRoute;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The guarded optional insertion point inside Townstead's villager animation bridge (handoff §9.2):
 * after Townstead has reset the stale channels and run its own sources, and before it synchronises the
 * dependent parts, where a Conversations pose is neither erased nor in competition.
 *
 * <p>Townstead publishes no animation-source hook, so this names its bridge's methods — by <em>name
 * only</em>, never by a descriptor that would put a Townstead type in this mod's constant pool
 * ({@code NoTownsteadStaticLinkTest}). The four names are verified against the published 0.7.6 and 0.8.0
 * Forge jars by {@code TownsteadAnimationProbeTest}; every injector is {@code require = 0}, the target is
 * {@code @Pseudo}, and {@code MixinTargetPlugin} skips it when Townstead is absent. The handlers take no
 * arguments: the model and villager being posed are the ones this client's own {@code HumanoidModel}
 * hook recorded a moment earlier in the same model setup (see {@link TownsteadPoseRoute}). Nothing here
 * changes Townstead's arguments, its sources or its results.
 */
@Pseudo
@Mixin(targets = "com.aetherianartificer.townstead.client.animation.McaAnimationBridge", remap = false)
public abstract class TownsteadAnimationBridgeMixin {

    /**
     * Both {@code apply} overloads: a new villager is being posed; it is not an alternate rig unless said.
     * Uses the Mixin {@code *} quantifier because {@code McaAnimationBridge} declares a 7-arg public wrapper
     * before the 9-arg private implementation; without {@code *}, Mixin stops at the first overload
     * ({@code maxMatchCount = 1}) and never inspects the 9-arg body.
     */
    @Inject(method = "apply*", at = @At("HEAD"), require = 0)
    private static void mcaconversations$frameStart(CallbackInfo ci) {
        TownsteadPoseRoute.frameStart();
    }

    /** The alternate-rig entry point: never posed by Conversations, for as long as it runs. */
    @Inject(method = "applyRig", at = @At("HEAD"), require = 0)
    private static void mcaconversations$rigStart(CallbackInfo ci) {
        TownsteadPoseRoute.rig(true);
    }

    @Inject(method = "applyRig", at = @At("RETURN"), require = 0)
    private static void mcaconversations$rigEnd(CallbackInfo ci) {
        TownsteadPoseRoute.rig(false);
    }

    /** Townstead has cleared stale channels: remember the parts as they stand before its sources. */
    @Inject(method = "apply*", at = @At(value = "INVOKE", target = "clearStaleResidue", shift = At.Shift.AFTER),
            require = 0)
    private static void mcaconversations$beforeSources(CallbackInfo ci) {
        TownsteadPoseRoute.beforeSources();
    }

    /** Townstead 0.8.2+: {@code clearStaleResidue} was replaced in {@code apply} by {@code clearStaleBend} + {@code clearRigResidue} + {@code BendStateRegistry.clearEntity(UUID)}. */
    @Inject(method = "apply*", at = @At(value = "INVOKE", target = "clearHostResidue", shift = At.Shift.AFTER),
            require = 0)
    private static void mcaconversations$beforeSourcesHost(CallbackInfo ci) {
        TownsteadPoseRoute.beforeSources();
    }

    /** Townstead 0.8.2+: residue cleaner invoked directly before source evaluation. */
    @Inject(method = "apply*", at = @At(value = "INVOKE", target = "clearRigResidue", shift = At.Shift.AFTER),
            require = 0)
    private static void mcaconversations$beforeSourcesRigResidue(CallbackInfo ci) {
        TownsteadPoseRoute.beforeSources();
    }

    /** Townstead 0.7.6–0.8.2+: runs right after residue clearing and right before iterating {@code SOURCES}. Idempotent with {@code beforeSources}. */
    @Inject(method = "apply*", at = @At(value = "INVOKE", target = "clearEntity(Ljava/util/UUID;)V", shift = At.Shift.AFTER),
            require = 0)
    private static void mcaconversations$beforeSourcesClearEntity(CallbackInfo ci) {
        TownsteadPoseRoute.beforeSources();
    }

    /** Townstead's sources ran: yield if they posed the villager, else apply the Conversations gesture. */
    @Inject(method = "apply*", at = @At(value = "INVOKE", target = "syncMcaDependentParts"), require = 0)
    private static void mcaconversations$beforeSync(CallbackInfo ci) {
        TownsteadPoseRoute.beforeSync();
    }
}
