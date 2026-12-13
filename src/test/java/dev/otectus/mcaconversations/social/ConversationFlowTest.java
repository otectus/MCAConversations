package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.social.flow.ConversationPhase;
import dev.otectus.mcaconversations.social.flow.ConversationTurnContext;
import dev.otectus.mcaconversations.social.flow.InterruptedConversationCache;
import dev.otectus.mcaconversations.social.flow.PlayerAttitude;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConversationFlowTest {

    @AfterEach
    void cleanup() {
        InterruptedConversationCache.reset();
    }

    @Test
    void activeSessionDoesNotReGreetOrReIntroduceAndSupportsResume() {
        UUID sessionId = UUID.randomUUID();
        UUID villagerId = UUID.randomUUID();
        UUID playerId = UUID.randomUUID();

        ConversationTurnContext ctx = new ConversationTurnContext(sessionId, villagerId, playerId, 100L);
        assertTrue(ctx.shouldGreetOnTurn());
        ctx.markGreeted();
        assertFalse(ctx.shouldGreetOnTurn());

        ctx.advanceTurn(ConversationPhase.EXPLORATION, "everyday_stories", "node_2", PlayerAttitude.CURIOUS, 140L);
        assertFalse(ctx.shouldGreetOnTurn());
        assertFalse(ctx.shouldIntroduceOnTurn(true));
        assertEquals(Optional.of("everyday_stories"), ctx.activeTopicId());

        InterruptedConversationCache.storeInterrupted(ctx, 200L);
        Optional<ConversationTurnContext> resumed = InterruptedConversationCache.popResumable(playerId, villagerId, 500L);
        assertTrue(resumed.isPresent());
        assertEquals(ConversationPhase.EXPLORATION, resumed.get().phase());
        assertFalse(resumed.get().shouldGreetOnTurn(), "Resumed conversation must not re-greet");
    }

    @Test
    void expiredInterruptedContextDropsCleanly() {
        UUID villagerId = UUID.randomUUID();
        UUID playerId = UUID.randomUUID();
        ConversationTurnContext ctx = new ConversationTurnContext(UUID.randomUUID(), villagerId, playerId, 100L);
        ctx.advanceTurn(ConversationPhase.SMALL_TALK, "daily_chores", "start", PlayerAttitude.FRIENDLY, 100L);
        InterruptedConversationCache.storeInterrupted(ctx, 200L);

        assertTrue(InterruptedConversationCache.popResumable(
                playerId, villagerId, 200L + InterruptedConversationCache.RESUME_TTL_TICKS + 1L).isEmpty());
    }
}
