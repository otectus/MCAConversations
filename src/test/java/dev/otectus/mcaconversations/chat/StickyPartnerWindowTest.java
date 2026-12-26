package dev.otectus.mcaconversations.chat;

import dev.otectus.mcaconversations.conversation.CloseReason;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StickyPartnerWindowTest {

    @Test
    void aPastConversationStopsClaimingChatOnceItsWindowEnds() {
        UUID player = UUID.randomUUID();
        try {
            assertFalse(ChatModeSession.hasActiveStickyOrOffer(player, 0L, 600));
            ChatModeSession.recordExchange(player, UUID.randomUUID(), 1_000L);
            assertTrue(ChatModeSession.hasActiveStickyOrOffer(player, 1_599L, 600));
            assertFalse(ChatModeSession.hasActiveStickyOrOffer(player, 1_600L, 600));
            assertTrue(ChatModeSession.hasActiveStickyOrOffer(player, 1_000_000L, 0), "0 means it never lapses");
        } finally {
            ChatModeSession.clear(player, CloseReason.values()[0]);
        }
    }
}
