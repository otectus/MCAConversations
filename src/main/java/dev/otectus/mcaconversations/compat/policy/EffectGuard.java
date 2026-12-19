package dev.otectus.mcaconversations.compat.policy;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;

/**
 * The last check before Conversations commits an effect of its own (affection, a settled promise, a
 * reaction, a reply's bookkeeping) for a player and a villager.
 *
 * <p>The entry gates already keep villagers Townstead owns out of generic dialogue. This guard is for
 * the effects that can arrive later or by another route (a queued reply settling, a gift, a quest
 * event, a reconnect), so ownership is checked again when the effect is committed. It only acts where
 * Personas can exist: without Townstead, or with the 0.7.x facade, nothing can own a villager and
 * every effect proceeds exactly as before.
 */
public final class EffectGuard {

    private EffectGuard() {
    }

    /** True when this effect must not be committed: the villager is not, or not provably, generic. */
    public static boolean withheld(@Nullable ServerPlayer player, @Nullable Entity villager) {
        if (villager == null || !PersonaAccess.modern()) {
            return false;
        }
        return !InteractionPolicy.evaluate(player, villager, InteractionPolicy.Surface.SOCIAL).allowEffects();
    }
}
