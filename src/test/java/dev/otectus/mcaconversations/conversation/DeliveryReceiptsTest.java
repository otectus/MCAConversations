package dev.otectus.mcaconversations.conversation;

import dev.otectus.mcaconversations.chat.UtteranceAudience;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * What a line uses up is spent when it is delivered, exactly once, and never when it is queued
 * (handoff §2.1, §8.1). The initiative regression: the follow-up rides on the line's intent, and only a
 * receipt runs it.
 */
class DeliveryReceiptsTest {

    private static LineContext context(DeliveryIntent intent) {
        return new LineContext(null, LineContext.NO_SUBMISSION, false, Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), false, Optional.empty(),
                UtteranceAudience.participantOnly("test"), intent, 0L);
    }

    @Test
    void anIntentsFollowUpRunsOnlyWhenTheLineIsDelivered() {
        AtomicInteger spent = new AtomicInteger();
        DeliveryIntent intent = DeliveryIntent.initiative(spent::incrementAndGet);
        LineContext queued = context(intent);
        assertEquals(0, spent.get(), "queuing a line (building its context) spends nothing");
        DeliveryReceipts.emit(new DeliveryReceipt(null, null, List.of(), null, -1L,
                ConversationSession.Frontend.CHAT, queued, 0L));
        assertEquals(1, spent.get(), "the delivery receipt spends it, once");
    }

    @Test
    void aBrokenFollowUpNeverReachesTheConversation() {
        DeliveryIntent intent = DeliveryIntent.initiative(() -> {
            throw new IllegalStateException("boom");
        });
        DeliveryReceipts.emit(new DeliveryReceipt(null, null, List.of(), null, -1L,
                ConversationSession.Frontend.GUI, context(intent), 0L));
    }
}
