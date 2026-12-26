package dev.otectus.mcaconversations.attention;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** "New" is per player, per source revision; looking writes nothing; eviction makes things quiet, never new. */
class NoveltyLedgerTest {

    private static final UUID A = UUID.randomUUID();
    private static final UUID B = UUID.randomUUID();
    private static final UUID VILLAGER = UUID.randomUUID();

    @Test
    void oneSourceDeliveredOnceToOnePlayerOnly() {
        NoveltyLedger ledger = new NoveltyLedger(10L);
        ledger.track(A, VILLAGER, "arc:us", 0L);
        ledger.track(B, VILLAGER, "arc:us", 0L);
        assertTrue(ledger.isNew(A, VILLAGER, "arc:us", 1L, false));
        ledger.markDelivered(A, VILLAGER, "arc:us", 1L);
        assertFalse(ledger.isNew(A, VILLAGER, "arc:us", 1L, false), "heard by A");
        assertTrue(ledger.isNew(B, VILLAGER, "arc:us", 1L, false), "B has not heard it");
        assertTrue(ledger.isNew(A, VILLAGER, "arc:us", 2L, false), "a meaningful revision is new again");
    }

    @Test
    void absenceIsTheProvidersCallAndScansWriteNothing() {
        NoveltyLedger ledger = new NoveltyLedger(10L);
        for (int i = 0; i < 100; i++) {
            ledger.isNew(A, UUID.randomUUID(), "thread:x", 5L, false);
        }
        assertEquals(0, ledger.pairCount(), "asking creates no record");
        assertFalse(ledger.isNew(A, VILLAGER, "thread:x", 5L, false), "a legacy thread is quiet");
        assertTrue(ledger.isNew(A, VILLAGER, "need:hunger", 1L, true), "a live need is new without a record");
    }

    @Test
    void aSnoozeHidesButKeepsTheSourceNew() {
        NoveltyLedger ledger = new NoveltyLedger(0L);
        ledger.track(A, VILLAGER, "promise:p", NoveltyLedger.NOTHING_DELIVERED);
        ledger.snooze(A, VILLAGER, "promise:p", 600L);
        assertTrue(ledger.snoozed(A, VILLAGER, "promise:p", 599L));
        assertFalse(ledger.snoozed(A, VILLAGER, "promise:p", 600L));
        assertTrue(ledger.isNew(A, VILLAGER, "promise:p", 1L, false), "snoozing consumes nothing");
        assertEquals(1, ledger.clearSnoozes(A, VILLAGER));
        assertFalse(ledger.snoozed(A, VILLAGER, "promise:p", 0L));
    }

    @Test
    void itRoundTripsAndANewerSchemaIsPreservedUntouched() {
        NoveltyLedger ledger = new NoveltyLedger(42L);
        ledger.markDelivered(A, VILLAGER, "episode:e", 3L);
        ledger.snooze(B, VILLAGER, "arc:family", 900L);
        ledger.mute(A, VILLAGER);
        CompoundTag saved = ledger.save();
        NoveltyLedger loaded = NoveltyLedger.load(saved, 99L);
        assertEquals(42L, loaded.trackingSinceDay());
        assertFalse(loaded.isNew(A, VILLAGER, "episode:e", 3L, true));
        assertTrue(loaded.snoozed(B, VILLAGER, "arc:family", 899L));
        assertTrue(loaded.isMuted(A, VILLAGER));

        CompoundTag future = saved.copy();
        future.putInt("schema", NoveltyLedger.SCHEMA + 1);
        NoveltyLedger frozen = NoveltyLedger.load(future, 99L);
        assertFalse(frozen.usable());
        assertFalse(frozen.isNew(A, VILLAGER, "need:hunger", 1L, true), "an unreadable ledger makes nothing new");
        frozen.markDelivered(A, VILLAGER, "x", 1L);
        assertEquals(future, frozen.save(), "and is written back exactly as found");
    }

    @Test
    void anOldSaveWithoutTheFeatureStartsTrackingToday() {
        NoveltyLedger fresh = NoveltyLedger.load(new CompoundTag(), 77L);
        assertEquals(77L, fresh.trackingSinceDay());
        assertTrue(fresh.usable());
    }

    @Test
    void cappedSourcesBecomeQuietNotNew() {
        NoveltyLedger ledger = new NoveltyLedger(0L);
        for (int i = 0; i < NoveltyLedger.MAX_SOURCES_PER_PAIR + 4; i++) {
            ledger.markDelivered(A, VILLAGER, "arc:a" + i, 1L);
        }
        assertFalse(ledger.isNew(A, VILLAGER, "arc:a0", 1L, false),
                "the evicted arc has no record, and an arc without a record is quiet");
    }

    @Test
    void aDeadVillagerIsForgottenByEveryone() {
        NoveltyLedger ledger = new NoveltyLedger(0L);
        ledger.markDelivered(A, VILLAGER, "episode:e", 1L);
        ledger.markDelivered(B, VILLAGER, "episode:e", 1L);
        ledger.mute(B, VILLAGER);
        assertEquals(2, ledger.forgetVillager(VILLAGER));
        assertFalse(ledger.isMuted(B, VILLAGER));
    }

    @Test
    void forgetVillagerCountsMuteOnlyVillager() {
        NoveltyLedger ledger = new NoveltyLedger(0L);
        ledger.mute(A, VILLAGER);
        assertTrue(ledger.isMuted(A, VILLAGER));
        assertEquals(1, ledger.forgetVillager(VILLAGER));
        assertFalse(ledger.isMuted(A, VILLAGER));
    }
}
