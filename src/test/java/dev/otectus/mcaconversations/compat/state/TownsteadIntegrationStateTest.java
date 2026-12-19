package dev.otectus.mcaconversations.compat.state;

import dev.otectus.mcaconversations.compat.state.TownsteadIntegrationState.Edge;
import dev.otectus.mcaconversations.compat.state.TownsteadIntegrationState.Suspension;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TownsteadIntegrationStateTest {

    private static final UUID SUBJECT = new UUID(1L, 1L);

    @Test
    void firstSightSeedsSilentlyAndOnlyARealChangeAdvancesTheSequence() {
        TownsteadIntegrationState state = new TownsteadIntegrationState();
        assertEquals(Edge.SEEDED, state.observe("minecraft:overworld", "tier", SUBJECT, null, null, "2", 10L).edge());
        assertEquals(Edge.UNCHANGED, state.observe("minecraft:overworld", "tier", SUBJECT, null, null, "2", 11L).edge());
        var up = state.observe("minecraft:overworld", "tier", SUBJECT, null, null, "3", 12L);
        assertEquals(Edge.CHANGED, up.edge());
        assertEquals(1L, up.sequence());
        assertEquals(64, up.eventKey().length());
        var back = state.observe("minecraft:overworld", "tier", SUBJECT, null, null, "2", 13L);
        var again = state.observe("minecraft:overworld", "tier", SUBJECT, null, null, "3", 14L);
        assertNotEquals(up.eventKey(), again.eventKey(), "a repeat after a real reversal is a new edge");
        assertEquals(3L, again.sequence());
        assertEquals(Edge.CHANGED, back.edge());
    }

    @Test
    void partitionsAreSeparatedByDimension() {
        TownsteadIntegrationState state = new TownsteadIntegrationState();
        state.observe("minecraft:overworld", "spirit", null, 7, null, "a", 1L);
        assertEquals(Edge.SEEDED, state.observe("minecraft:the_nether", "spirit", null, 7, null, "b", 2L).edge());
    }

    @Test
    void aClaimIsHonouredOnceUntilItExpires() {
        TownsteadIntegrationState state = new TownsteadIntegrationState();
        assertTrue(state.claim("k", 10L, 100L));
        assertFalse(state.claim("k", 50L, 200L));
        assertTrue(state.claimed("k", 99L));
        assertTrue(state.claim("k", 100L, 300L), "an expired claim may be claimed again");
    }

    @Test
    void aFullLedgerRefusesNewsRatherThanDroppingALiveClaim() {
        TownsteadIntegrationState state = new TownsteadIntegrationState();
        for (int i = 0; i < TownsteadIntegrationState.MAX_SEEN; i++) {
            assertTrue(state.claim("k" + i, 0L, 1_000L));
        }
        assertFalse(state.claim("overflow", 10L, 2_000L));
        assertTrue(state.claimed("k0", 10L));
        assertTrue(state.claim("overflow", 1_000L, 2_000L), "after expiry the oldest claims are pruned");
    }

    @Test
    void suspensionsKeepTheirFirstPauseAndRespectTheCap() {
        TownsteadIntegrationState state = new TownsteadIntegrationState();
        UUID obligation = UUID.randomUUID();
        Suspension first = new Suspension(obligation, UUID.randomUUID(), SUBJECT, "minecraft:overworld", "dep", 3L,
                TownsteadIntegrationState.UNIT_DAY, 10L);
        assertTrue(state.suspend(first));
        assertTrue(state.suspend(new Suspension(obligation, first.player(), SUBJECT, "minecraft:overworld", "dep", 1L,
                TownsteadIntegrationState.UNIT_DAY, 12L)));
        assertEquals(3L, state.suspension(obligation).orElseThrow().remaining());
        assertFalse(state.suspend(new Suspension(UUID.randomUUID(), first.player(), SUBJECT, "minecraft:overworld",
                "dep", 1L, "fortnight", 1L)), "only game_tick and game_day are clocks");
        assertEquals(first, state.resume(obligation).orElseThrow());
        assertTrue(state.suspension(obligation).isEmpty());
    }

    @Test
    void theCodecRoundTripsEveryCollection() {
        TownsteadIntegrationState state = new TownsteadIntegrationState();
        state.observe("minecraft:overworld", "stage", SUBJECT, null, null, "adult", 5L);
        state.observe("minecraft:overworld", "building", null, 3, "townstead:bakery", "established", 6L);
        state.claim("abc", 1L, 9L);
        state.suspend(new Suspension(UUID.randomUUID(), UUID.randomUUID(), SUBJECT, "minecraft:overworld", "dep", 2L,
                TownsteadIntegrationState.UNIT_TICK, 4L));
        CompoundTag written = state.write(new CompoundTag());
        TownsteadIntegrationState read = TownsteadIntegrationState.read(written);
        assertEquals(written, read.write(new CompoundTag()));
        assertEquals(0, read.quarantined());
        assertEquals(TownsteadIntegrationState.FORMAT, written.getInt("format"));
    }

    @Test
    void malformedRowsAreDroppedAndCounted() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("format", 1);
        ListTag transitions = new ListTag();
        CompoundTag bad = new CompoundTag();
        bad.putString("dim", "minecraft:overworld");
        bad.putString("kind", "tier");
        bad.putString("baseline", "2");
        bad.putLong("sequence", -4L);
        transitions.add(bad);
        tag.put("transitions", transitions);
        ListTag seen = new ListTag();
        CompoundTag backwards = new CompoundTag();
        backwards.putString("key", "x");
        backwards.putLong("firstGameTick", 10L);
        backwards.putLong("expiresGameTick", 5L);
        seen.add(backwards);
        tag.put("seen", seen);
        TownsteadIntegrationState read = TownsteadIntegrationState.read(tag);
        assertEquals(2, read.quarantined());
        assertEquals(0, read.transitionCount());
        assertEquals(0, read.seenCount());
    }

    @Test
    void aNewerFormatIsPreservedUnchangedAndNeverWritten() {
        CompoundTag future = new CompoundTag();
        future.putInt("format", 99);
        future.putString("somethingNew", "kept");
        TownsteadIntegrationState read = TownsteadIntegrationState.read(future);
        assertFalse(read.writable());
        assertFalse(read.claim("k", 0L, 10L));
        assertEquals(Edge.SKIPPED, read.observe("d", "k", null, null, null, "b", 0L).edge());
        assertEquals(future, read.write(new CompoundTag()));
    }

    @Test
    void aMissingFileIsAnEmptyWritableState() {
        TownsteadIntegrationState read = TownsteadIntegrationState.read(null);
        assertTrue(read.writable());
        assertEquals(0, read.transitionCount());
    }

    @Test
    void oversizedIdsAreRefused() {
        TownsteadIntegrationState state = new TownsteadIntegrationState();
        String huge = "x".repeat(TownsteadIntegrationState.MAX_ID_BYTES + 1);
        assertEquals(Edge.SKIPPED, state.observe("minecraft:overworld", huge, null, null, null, "b", 0L).edge());
        assertFalse(state.claim(huge, 0L, 1L));
    }
}
