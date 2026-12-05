package dev.otectus.mcaconversations.client.attention;

import dev.otectus.mcaconversations.network.AttentionDeltaS2C;
import dev.otectus.mcaconversations.network.AttentionEntry;
import dev.otectus.mcaconversations.network.AttentionSnapshotS2C;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The client shows exactly what it was sent: snapshots replace, deltas apply in order, leases expire. */
class ClientAttentionStateTest {

    private static final UUID V1 = UUID.randomUUID();
    private static final UUID V2 = UUID.randomUUID();

    private static AttentionEntry entry(UUID actor, long token, long expiry) {
        return new AttentionEntry(actor, 1, token, "general", 1, "gui.mcaconversations.signal.generic", 1, expiry, true);
    }

    @AfterEach
    void reset() {
        ClientAttentionState.clear();
    }

    @Test
    void aSnapshotReplacesAndAnInOrderDeltaApplies() {
        ClientAttentionState.snapshot(new AttentionSnapshotS2C(5L, 10L, List.of(entry(V1, 1L, 1000L))));
        ClientAttentionState.delta(new AttentionDeltaS2C(5L, 11L, List.of(entry(V2, 2L, 1000L)), List.of(V1)));
        assertTrue(ClientAttentionState.entry(V1).isEmpty());
        assertEquals(2L, ClientAttentionState.entry(V2).orElseThrow().token());
    }

    @Test
    void aGapOrAnotherEpochIsDiscardedNotGuessed() {
        ClientAttentionState.snapshot(new AttentionSnapshotS2C(5L, 10L, List.of(entry(V1, 1L, 1000L))));
        ClientAttentionState.delta(new AttentionDeltaS2C(5L, 13L, List.of(), List.of(V1)));
        assertTrue(ClientAttentionState.entry(V1).isPresent(), "revision 13 after 10 is a gap");
        ClientAttentionState.delta(new AttentionDeltaS2C(4L, 11L, List.of(), List.of(V1)));
        assertTrue(ClientAttentionState.entry(V1).isPresent(), "an older epoch is another world");
        ClientAttentionState.snapshot(new AttentionSnapshotS2C(4L, 99L, List.of()));
        assertTrue(ClientAttentionState.entry(V1).isPresent(), "an older epoch's snapshot is ignored too");
    }

    @Test
    void anEntryWhoseLeaseRanOutDisappearsOnItsOwn() {
        ClientAttentionState.snapshot(new AttentionSnapshotS2C(5L, 1L, List.of(entry(V1, 1L, 400L))));
        ClientAttentionState.tick(399L);
        assertTrue(ClientAttentionState.entry(V1).isPresent());
        ClientAttentionState.tick(401L);
        assertTrue(ClientAttentionState.entry(V1).isEmpty(), "a removal the client never received cannot leave a ghost");
    }
}
