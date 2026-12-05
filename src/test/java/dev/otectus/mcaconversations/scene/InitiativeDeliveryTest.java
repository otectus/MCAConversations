package dev.otectus.mcaconversations.scene;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * The queued-initiative guard (handoff §2.1): while a raised line is on its way it is not raised again,
 * and a line that was dropped frees the pair once its pending mark lapses, having spent nothing.
 */
class InitiativeDeliveryTest {

    @AfterEach
    void reset() {
        InitiativePlanner.resetPending();
    }

    @Test
    void nothingIsPendingUntilALineIsQueued() {
        assertFalse(InitiativePlanner.pending("villager|player", 100L));
    }

    @Test
    void thePendingMarkLapsesSoADroppedLineCostsNothing() throws Exception {
        java.lang.reflect.Field field = InitiativePlanner.class.getDeclaredField("PENDING");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        java.util.Map<String, Long> pending = (java.util.Map<String, Long>) field.get(null);
        pending.put("villager|player", 100L + InitiativePlanner.PENDING_TTL_TICKS);
        org.junit.jupiter.api.Assertions.assertTrue(InitiativePlanner.pending("villager|player", 150L),
                "still on its way: never raised twice");
        assertFalse(InitiativePlanner.pending("villager|player", 100L + InitiativePlanner.PENDING_TTL_TICKS),
                "lapsed: the budget, cooldown and remark were never spent, because no receipt ran");
    }
}
