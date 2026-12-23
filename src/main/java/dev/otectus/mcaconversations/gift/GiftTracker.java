package dev.otectus.mcaconversations.gift;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.history.CommitmentObserver;
import dev.otectus.mcaconversations.state.ConversationState;
import dev.otectus.mcaconversations.state.LastGift;
import dev.otectus.mcaconversations.state.StateTracker;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Records an accepted gift (called from the {@code BreedableRelationship.acceptGift} mixin hook):
 * <ol>
 *   <li>player capability — last gift per villager, for the {@code last_gift_item} template var</li>
 *   <li>villager LongTermMemory — player-scoped {@code mcaconversations.state.grateful} with the
 *       configured expiry window, so pure-JSON dialogue can condition on recent gratitude</li>
 *   <li>any promise this gift keeps — {@code gift_tag_received} is the one commitment resolver that
 *       is a genuine event rather than something noticed later, so it is observed here</li>
 * </ol>
 */
public final class GiftTracker {

    private GiftTracker() {
    }

    public static void recordAcceptedGift(Entity villager, ServerPlayer player, ItemStack stack) {
        if (villager == null || player == null || stack == null || stack.isEmpty()) {
            return;
        }
        if (PrivateItemGuard.shouldSkipGiftTracking(stack)) {
            return;
        }
        // MCA still handles the gift itself. What Conversations layers on top (recognition, gratitude,
        // need relief, a settled promise) is generic material, withheld for a villager Townstead owns.
        if (!dev.otectus.mcaconversations.compat.policy.InteractionPolicy.generic(player, villager,
                dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Surface.SOCIAL)) {
            return;
        }
        // An accepted gift is a real meeting whatever the gift-memory settings below say, so it
        // counts toward recognition on its own (Stability spec §8.5). It pays no familiarity.
        dev.otectus.mcaconversations.conversation.Relationships.creditGiftContact(villager, player);
        try {
            dev.otectus.mcaconversations.social.journal.OrganicSocialDirector.onGiftAccepted(villager, player);
        } catch (Throwable ignored) {
        }
        // Whether it helped is Townstead's to say, a tick from now (Townstead spec §14).
        GiftNeedObservation.onAccepted(villager, player,
                String.valueOf(ForgeRegistries.ITEMS.getKey(stack.getItem())));

        long now = WorldClock.gameTime(player.serverLevel());
        long today = WorldClock.gameDay(player.serverLevel());

        // A promised delivery is settled at the moment it arrives, independent of state/template flags.
        if (dev.otectus.mcaconversations.history.History.enabled()) {
            try {
                CommitmentObserver.onGiftAccepted(villager, player, stack, today);
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("gift commitment observation failed; ignoring", t);
            }
        }

        recordGiftMemoryAndState(villager, player, stack, now);
    }

    /**
     * Records contact, gratitude state, and last-gift memory when a promised delivery was fulfilled
     * directly via {@link CommitmentObserver#tryFulfillPromisedGift}, without re-running commitment
     * settlement a second time.
     */
    public static void recordPromisedGiftFulfilled(Entity villager, ServerPlayer player, ItemStack stack) {
        if (villager == null || player == null || stack == null || stack.isEmpty()) {
            return;
        }
        dev.otectus.mcaconversations.conversation.Relationships.creditGiftContact(villager, player);
        try {
            dev.otectus.mcaconversations.social.journal.OrganicSocialDirector.onGiftAccepted(villager, player);
        } catch (Throwable ignored) {
        }
        GiftNeedObservation.onAccepted(villager, player,
                String.valueOf(ForgeRegistries.ITEMS.getKey(stack.getItem())));
        long now = WorldClock.gameTime(player.serverLevel());
        recordGiftMemoryAndState(villager, player, stack, now);
    }

    private static void recordGiftMemoryAndState(Entity villager, ServerPlayer player, ItemStack stack, long now) {
        if (!McaConversationsConfig.COMMON.enableStates.get() && !McaConversationsConfig.COMMON.enableTemplates.get()) {
            return;
        }
        try {
            String itemId = String.valueOf(ForgeRegistries.ITEMS.getKey(stack.getItem()));

            ConversationsCapabilities.get(player).ifPresent(data -> data.recordGift(
                    villager.getUUID(),
                    new LastGift(itemId, stack.getCount(), now),
                    McaConversationsConfig.COMMON.giftMemoryPerPlayerCap.get()));

            StateTracker.apply(villager, player, ConversationState.GRATEFUL);
            // A gift given while already very fond deepens gratitude into being smitten, strictly
            // for romance-eligible adults so family members or minors never acquire SMITTEN.
            if (McaCompat.isRomanceEligible(villager, player)
                    && McaCompat.getHearts(player, villager) >= McaConversationsConfig.COMMON.stateSmittenMinHearts.get()) {
                StateTracker.apply(villager, player, ConversationState.SMITTEN);
            }

            if (McaConversationsConfig.COMMON.debugLogging.get()) {
                McaConversations.LOGGER.info("Recorded gift {} x{} from {} to {}", itemId, stack.getCount(),
                        player.getGameProfile().getName(), villager.getUUID());
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Gift recording failed; ignoring", t);
        }
    }
}
