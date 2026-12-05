package dev.otectus.mcaconversations.expression;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A gesture needs a settled reply and its delivered line, joined once, in either order. */
class DeliveryJoinTest {

    private static final UUID PLAYER = UUID.randomUUID();
    private static final UUID ACTOR = UUID.randomUUID();

    @Test
    void guiLineDeliveredBeforeTheReplySettlesJoinsOnce() {
        DeliveryJoin<String, String> join = new DeliveryJoin<>();
        assertTrue(join.delivered(7L, "line", PLAYER, ACTOR, 100L).isEmpty());
        var joined = join.settled(7L, "reply", PLAYER, ACTOR, 100L);
        assertTrue(joined.isPresent());
        assertEquals("line", joined.get().delivered());
        assertTrue(join.delivered(7L, "second line", PLAYER, ACTOR, 101L).isEmpty(), "only the first line counts");
        assertTrue(join.settled(7L, "replayed", PLAYER, ACTOR, 102L).isEmpty(), "a replayed settle joins nothing");
    }

    @Test
    void chatReplySettledBeforeItsDelayedLineJoinsOnce() {
        DeliveryJoin<String, String> join = new DeliveryJoin<>();
        assertTrue(join.settled(9L, "reply", PLAYER, ACTOR, 100L).isEmpty());
        assertTrue(join.delivered(9L, "line", PLAYER, ACTOR, 160L).isPresent());
        assertEquals(0, join.pending());
    }

    @Test
    void aDroppedLineNeverJoinsAndItsHalfExpires() {
        DeliveryJoin<String, String> join = new DeliveryJoin<>();
        join.settled(11L, "reply", PLAYER, ACTOR, 100L);
        assertEquals(1, join.expire(100L + DeliveryJoin.TTL_TICKS + 1L));
        assertTrue(join.delivered(11L, "late", PLAYER, ACTOR, 100L + DeliveryJoin.TTL_TICKS + 2L).isEmpty());
    }

    @Test
    void aTakenOverOrAttackedConversationLeavesNothingToJoin() {
        DeliveryJoin<String, String> join = new DeliveryJoin<>();
        join.settled(12L, "reply", PLAYER, ACTOR, 100L);
        assertEquals(1, join.dropPlayer(PLAYER));
        assertTrue(join.delivered(12L, "line", PLAYER, ACTOR, 101L).isEmpty());
        DeliveryJoin<String, String> attacked = new DeliveryJoin<>();
        attacked.settled(13L, "reply", PLAYER, ACTOR, 100L);
        assertEquals(1, attacked.dropActor(ACTOR));
        assertTrue(attacked.delivered(13L, "line", PLAYER, ACTOR, 101L).isEmpty());
    }

    @Test
    void pendingHalvesAreBounded() {
        DeliveryJoin<String, String> join = new DeliveryJoin<>();
        for (long i = 0; i < DeliveryJoin.MAX_PENDING * 3L; i++) {
            join.settled(i, "reply", PLAYER, ACTOR, 100L);
        }
        assertTrue(join.pending() <= DeliveryJoin.MAX_PENDING);
    }
}
