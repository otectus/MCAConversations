package dev.otectus.mcaconversations.gift;

import dev.otectus.mcaconversations.chat.ChatModePlayerState;
import dev.otectus.mcaconversations.chat.ChatModePlayerStateProvider;
import dev.otectus.mcaconversations.state.LastGift;
import net.minecraftforge.common.util.LazyOptional;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards P0-1: Forge invalidates player capability LazyOptionals prior to {@code PlayerEvent.Clone},
 * and {@code reviveCaps()} only flips {@code CapabilityProvider.valid} without recreating an
 * invalidated {@code LazyOptional}. Both providers must recreate their {@code LazyOptional} on demand
 * while preserving the underlying data instance across invalidation.
 */
class ForgeCapabilityInvalidationRegressionTest {

    @Test
    void giftMemoryProviderRecreatesLazyOptionalAfterInvalidation() {
        GiftMemoryProvider provider = new GiftMemoryProvider();
        UUID villagerId = UUID.randomUUID();
        LastGift recorded = new LastGift("minecraft:emerald", 2, 1234L);

        LazyOptional<GiftMemoryData> before = provider.activeOptional();
        assertTrue(before.isPresent(), "initial capability LazyOptional must be present");
        before.orElseThrow(IllegalStateException::new).recordGift(villagerId, recorded, 16);

        provider.invalidate();
        assertFalse(before.isPresent(), "invalidate() must invalidate the old LazyOptional");

        LazyOptional<GiftMemoryData> after = provider.activeOptional();
        assertTrue(after.isPresent(), "querying provider after invalidate() must recreate a present LazyOptional");
        assertEquals(recorded, after.orElseThrow(IllegalStateException::new).lastGiftTo(villagerId).orElse(null),
                "gift memory data must survive capability invalidation for PlayerEvent.Clone copy");
    }

    @Test
    void chatModeProviderRecreatesLazyOptionalAfterInvalidation() {
        ChatModePlayerStateProvider provider = new ChatModePlayerStateProvider();

        LazyOptional<ChatModePlayerState> before = provider.activeOptional();
        assertTrue(before.isPresent(), "initial chat-mode LazyOptional must be present");
        before.orElseThrow(IllegalStateException::new).setEnabled(true);

        provider.invalidate();
        assertFalse(before.isPresent(), "invalidate() must invalidate the old chat-mode LazyOptional");

        LazyOptional<ChatModePlayerState> after = provider.activeOptional();
        assertTrue(after.isPresent(), "querying chat-mode provider after invalidate() must recreate LazyOptional");
        assertTrue(after.orElseThrow(IllegalStateException::new).isEnabled(),
                "explicit chat-mode opt-in must survive capability invalidation for PlayerEvent.Clone copy");
    }
}
