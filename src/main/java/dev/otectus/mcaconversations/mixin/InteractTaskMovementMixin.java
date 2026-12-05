package dev.otectus.mcaconversations.mixin;

import dev.otectus.mcaconversations.chat.VillagerAttention;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stops MCA walking a villager toward the player it is already talking to (spec §5.2 step 2).
 *
 * <p>MCA's {@code InteractTask} is the brain task that runs while a villager has an interacting
 * player, and its {@code followPlayer} step writes a walk target every tick so the villager closes
 * the distance. Erasing that walk target at the end of the server tick — which is all this mod used
 * to do — is a race the task can win: it proposes, the movement controls act, and only afterwards
 * does anything erase it. Cancelling the proposal at its source is the only version that actually
 * holds still, and it leaves the rest of the task alone, so MCA's own eligibility, its look
 * behaviour, and its {@code stop()} all keep working exactly as they do without this mod.
 *
 * <p><b>Why this method and not the Behavior lifecycle.</b> {@code InteractTask}'s lifecycle
 * overrides are named {@code shouldRun}/{@code shouldKeepRunning}/{@code run}/{@code keepRunning}/
 * {@code finishRunning} on MCA 7.6.20 and {@code checkExtraStartConditions}/{@code canStillUse}/
 * {@code start}/{@code tick}/{@code stop} on every later build — a rename this mixin would have to
 * straddle. {@code private void followPlayer(VillagerEntityMCA)} carries the same name and the same
 * descriptor on all five probed builds, and it is exactly the walking component the hold wants gone.
 *
 * <p><b>The villager arrives as an MCA type this mod may not name</b>, so it is taken as a
 * {@link Coerce}d {@link Object} and read only as a vanilla {@code Entity} for its UUID — which is
 * all {@link VillagerAttention#holdsMovement} needs. No MCA class is referenced from {@code src/}.
 *
 * <p><b>Two targets, one jar</b> — see {@link NetworkHandlerMixin} for why both MCA package roots
 * are listed and why {@link Pseudo} is set. {@code remap = false}: MCA's own method.
 * {@code require = 0}: a renamed target silently no-ops, leaving MCA's follow behaviour as it is
 * without this mod, and {@code MixinTargetProbeTest} turns that rename into a build failure rather
 * than a hold that quietly stopped working in somebody's world.
 *
 * <p><b>One mixin per shape of the target (1.8.4).</b> MCA 7.8.0-beta.1 changed the target to
 * {@code followPlayer(VillagerEntityMCA, long)}. Mixin rejects a handler whose parameters do not match
 * its target with an {@code InvalidInjectionException}, whatever {@code require} says, so the single
 * handler crashed every world on that build. This class handles {@code followPlayer(VillagerEntityMCA)};
 * {@link InteractTaskMovementTimedMixin} handles {@code followPlayer(VillagerEntityMCA, long)}, and
 * {@code compat.MixinTargetPlugin} reads the installed {@code InteractTask} and applies only the one
 * that fits (neither, for a shape it does not know: the villager then follows, as without this mod).
 * {@code MixinTargetProbeTest} fails the build when a probed MCA has a shape neither covers.
 */
@Pseudo
@Mixin(targets = {
        "forge.net.mca.entity.ai.brain.tasks.InteractTask",
        "forge.net.conczin.mca.entity.ai.brain.tasks.InteractTask",
}, remap = false)
public abstract class InteractTaskMovementMixin {

    /** Applied only where {@code followPlayer} takes the villager alone (MCA up to 7.7.x). */
    @Inject(method = "followPlayer", at = @At("HEAD"), cancellable = true, require = 0)
    private void mcaconversations$holdStillWhileTalking(@Coerce Object villager, CallbackInfo ci) {
        if (VillagerAttention.holdsFollow(villager)) {
            ci.cancel();
        }
    }
}
