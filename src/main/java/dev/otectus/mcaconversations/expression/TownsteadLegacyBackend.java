package dev.otectus.mcaconversations.expression;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.compat.Townstead;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.Set;

/**
 * Delegation to Townstead's own reaction system, kept for its explicit meaning (handoff §9.2): the
 * {@code conversations_townstead_react} directive, and the {@code TOWNSTEAD_LEGACY} backend policy for
 * a server that prefers the pre-1.8.3 behaviour.
 *
 * <p>Townstead plays a reaction through its scheduler, which broadcasts to every player tracking the
 * villager, so this backend is only ever offered public events; a private one is refused by the
 * director before it gets here. Townstead's reaction is fired with the CONTEXT cause, so its sleep,
 * reaction-lock, cooldown, chance and movement gates all stay in force, and a decline is final: the
 * director never replays a declined event through native playback.
 */
final class TownsteadLegacyBackend {

    private TownsteadLegacyBackend() {
    }

    /**
     * Fires one reaction. {@code SUPPRESSED} when Townstead declined (its gates are authoritative),
     * {@code UNAVAILABLE} when the integration or its reactions are off.
     */
    static ExpressionBackend.Outcome fire(Entity villager, ServerPlayer player, ResourceLocation reaction,
                                          Set<String> tags) {
        if (villager == null || player == null || reaction == null || !Townstead.reactionsEnabled()
                || !(villager.level() instanceof ServerLevel level)) {
            return ExpressionBackend.Outcome.UNAVAILABLE;
        }
        try {
            boolean played = Townstead.bridge().fireReaction(level, villager, player, reaction, tags);
            if (played) {
                // The villager is now reaction-locked; the next hold judgement must see it at once.
                dev.otectus.mcaconversations.chat.TownsteadChatPolicy.Facts.invalidateHold(villager);
            }
            if (Townstead.debug()) {
                McaConversations.LOGGER.info("[townstead] reaction {} for {} {} (tags {})", reaction,
                        villager.getUUID(), played ? "played" : "declined", tags);
            }
            return played ? ExpressionBackend.Outcome.STARTED : ExpressionBackend.Outcome.SUPPRESSED;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Townstead reaction failed; the conversation is unaffected", t);
            return ExpressionBackend.Outcome.UNAVAILABLE;
        }
    }
}
