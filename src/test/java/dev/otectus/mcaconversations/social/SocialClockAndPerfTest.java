package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.debug.PerfCounters;
import dev.otectus.mcaconversations.social.budget.SocialBudgets;
import dev.otectus.mcaconversations.social.clock.DeadlineClockPolicy;
import dev.otectus.mcaconversations.social.clock.SocialClockGovernor;
import dev.otectus.mcaconversations.social.clock.SocialClockSavedData;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SocialClockAndPerfTest {

    @Test
    void emptyServerPausePreventsBacklogFloodOnReconnect() {
        SocialClockSavedData data = SocialClockSavedData.createEmptyForTest();
        UUID player = UUID.randomUUID();

        // Initialize at day 1 with a player online.
        var init = SocialClockGovernor.advancePure(data, 24_000L, 100L, 1, true, false, Set.of(player));
        assertFalse(init.pausedEmptyServer());
        assertEquals(1L, init.businessDay());
        assertTrue(init.newlyCrossedDayBoundaries().isEmpty());

        // Player logs off; world daylight advances 5 MC days while server is empty.
        for (int day = 2; day <= 6; day++) {
            var emptyTick = SocialClockGovernor.advancePure(
                    data, day * 24_000L, day * 24_000L, 0, true, false, Set.of());
            assertTrue(emptyTick.pausedEmptyServer());
            assertEquals(1L, emptyTick.businessDay(), "Business day must stay paused while server is empty");
            assertTrue(emptyTick.newlyCrossedDayBoundaries().isEmpty());
        }

        // Player returns at day 6: zero phantom backlog days fire.
        var returnTick = SocialClockGovernor.advancePure(
                data, 6 * 24_000L + 500L, 6 * 24_000L + 500L, 1, true, false, Set.of(player));
        assertFalse(returnTick.pausedEmptyServer());
        assertEquals(1L, returnTick.businessDay());
        assertTrue(returnTick.newlyCrossedDayBoundaries().isEmpty());

        // Advancing to the next morning (day 7) advances cleanly to businessDay 2.
        var nextMorning = SocialClockGovernor.advancePure(
                data, 7 * 24_000L, 7 * 24_000L, 1, true, false, Set.of(player));
        assertEquals(2L, nextMorning.businessDay());
        assertEquals(List.of(2L), nextMorning.newlyCrossedDayBoundaries());
    }

    @Test
    void backwardTimeSetNeverReplaysProcessedBusinessDays() {
        SocialClockSavedData data = SocialClockSavedData.createEmptyForTest();
        UUID player = UUID.randomUUID();
        SocialClockGovernor.advancePure(data, 48_000L, 100L, 1, true, false, Set.of(player));
        assertEquals(2L, data.monotonicBusinessDay());

        // Admin executes /time set 0
        var rewound = SocialClockGovernor.advancePure(data, 0L, 120L, 1, true, false, Set.of(player));
        assertTrue(rewound.backwardTimeSetDetected());
        assertEquals(2L, rewound.businessDay());
        assertTrue(rewound.newlyCrossedDayBoundaries().isEmpty());

        // Days keep passing from there: each is a new business day, and none is processed twice.
        for (long day = 1L; day <= 3L; day++) {
            var next = SocialClockGovernor.advancePure(
                    data, day * 24_000L, day * 24_000L + 120L, 1, true, false, Set.of(player));
            assertEquals(2L + day, next.businessDay());
            assertEquals(List.of(2L + day), next.newlyCrossedDayBoundaries());
            assertEquals(2L + day, data.calendarDay(day), "stored dates must never lie in the future");
        }
    }

    @Test
    void settingTimeBackAndForwardAgainDoesNotCountTheSameDaysTwice() {
        SocialClockSavedData data = SocialClockSavedData.createEmptyForTest();
        Set<UUID> online = Set.of(UUID.randomUUID());
        SocialClockGovernor.advancePure(data, 100 * 24_000L, 100L, 1, true, false, online);
        SocialClockGovernor.advancePure(data, 0L, 120L, 1, true, false, online);
        assertEquals(100L, data.calendarDay(0L));
        SocialClockGovernor.advancePure(data, 100 * 24_000L, 140L, 1, true, false, online);
        assertEquals(100L, data.monotonicBusinessDay());
        assertEquals(100L, data.calendarDay(100L));
        assertEquals(0L, data.calendarOffsetDays());

        SocialClockSavedData reloaded = SocialClockSavedData.load(data.save(new CompoundTag()));
        assertEquals(100L, reloaded.calendarDay(100L), "restored clock must survive a restart");
    }

    @Test
    void multiDayJumpAfterCommittedRollbackAdvancesEveryAddedDay() {
        SocialClockSavedData data = SocialClockSavedData.createEmptyForTest();
        Set<UUID> online = Set.of(UUID.randomUUID());
        // Day 50 -> admin runs /time set day (rawDay 0)
        SocialClockGovernor.advancePure(data, 50 * 24_000L, 100L, 1, true, false, online);
        SocialClockGovernor.advancePure(data, 1_000L, 120L, 1, true, false, online);
        assertEquals(50L, data.calendarDay(0L));

        // Players play 3 natural days on the rewound timeline (calendarDays 51..53)
        for (long rawDay = 1L; rawDay <= 3L; rawDay++) {
            SocialClockGovernor.advancePure(data, rawDay * 24_000L, 120L + rawDay * 24_000L, 1, true, false, online);
        }
        assertEquals(53L, data.monotonicBusinessDay());
        assertEquals(53L, data.calendarDay(3L));

        // Mid-tick read after /time add 10d (before advancePure runs) must already reflect day 63
        assertEquals(63L, data.calendarDay(13L));

        // End-of-tick advancePure for /time add 10d must advance all 10 days, not swallow 9 of them
        var jumped = SocialClockGovernor.advancePure(data, 13 * 24_000L, 500_000L, 1, true, false, online);
        assertEquals(63L, jumped.businessDay());
        assertEquals(63L, data.calendarDay(13L));
    }

    @Test
    void calendarPassesWhileTheServerIsEmpty() {
        SocialClockSavedData data = SocialClockSavedData.createEmptyForTest();
        SocialClockGovernor.advancePure(data, 0L, 0L, 1, true, false, Set.of(UUID.randomUUID()));
        for (long day = 1L; day <= 10L; day++) {
            SocialClockGovernor.advancePure(data, day * 24_000L, day * 24_000L, 0, true, false, Set.of());
        }
        assertEquals(0L, data.monotonicBusinessDay(), "villager life waits for players");
        assertEquals(10L, data.calendarDay(10L), "a friend still notices ten days away");
    }

    @Test
    void sleepJumpEmitsCrossedBoundariesOnceAndSeparatesWorldVsPersonalClocks() {
        SocialClockSavedData data = SocialClockSavedData.createEmptyForTest();
        UUID presentPlayer = UUID.randomUUID();
        UUID absentPlayer = UUID.randomUUID();

        SocialClockGovernor.advancePure(data, 0L, 10L, 1, true, false, Set.of(presentPlayer, absentPlayer));
        long absentBaselineDays = data.playerActiveDays(absentPlayer);

        // Sleep / advance across 3 days with only presentPlayer online
        var sleepJump = SocialClockGovernor.advancePure(data, 72_000L, 120L, 1, true, false, Set.of(presentPlayer));
        assertTrue(sleepJump.sleepJumpDetected());
        assertEquals(3L, sleepJump.businessDay());
        assertEquals(List.of(1L, 2L, 3L), sleepJump.newlyCrossedDayBoundaries());

        // World deadline on day 2 is expired; personal grace for absentPlayer is NOT expired!
        assertTrue(SocialClockGovernor.isExpired(DeadlineClockPolicy.WORLD_DEADLINE, 2L, absentPlayer, 2L, data));
        assertFalse(SocialClockGovernor.isPersonalGraceExpired(absentBaselineDays, 2L, absentPlayer, data));

        // Round-trip SavedData persistence
        SocialClockSavedData reloaded = SocialClockSavedData.load(data.save(new CompoundTag()));
        assertEquals(3L, reloaded.monotonicBusinessDay());
        assertEquals(1L, reloaded.playerActiveDays(absentPlayer));
        assertTrue(reloaded.hasProcessedBoundary(3L));
        assertTrue(SocialBudgets.measureTagBytes(reloaded.save(new CompoundTag())) > 0L);
    }

    @Test
    void distantLodsNeverForceChunkTicketsAndBackpressureShedsTwoStages() {
        assertEquals(SocialClockGovernor.SimulationLod.PRESENT, SocialClockGovernor.resolveLod(true, false));
        assertEquals(SocialClockGovernor.SimulationLod.INVOLVED_DISTANT, SocialClockGovernor.resolveLod(false, true));
        assertEquals(SocialClockGovernor.SimulationLod.QUIET_DISTANT, SocialClockGovernor.resolveLod(false, false));
        for (SocialClockGovernor.SimulationLod lod : SocialClockGovernor.SimulationLod.values()) {
            assertFalse(lod.allowsForcedChunkTickets());
        }

        assertEquals(SocialBudgets.BackpressureStage.NORMAL,
                SocialBudgets.evaluateBackpressure(400L, 10, 2500, 5000));
        assertEquals(SocialBudgets.BackpressureStage.DEFER_AMBIENT,
                SocialBudgets.evaluateBackpressure(3000L, 10, 2500, 5000));
        assertEquals(SocialBudgets.BackpressureStage.SHED_DECORATIVE,
                SocialBudgets.evaluateBackpressure(6000L, 10, 2500, 5000));
        assertEquals(SocialBudgets.BackpressureStage.SHED_DECORATIVE,
                SocialBudgets.evaluateBackpressure(100L, 400, 2500, 5000));

        assertTrue(McaConversationsConfig.pauseSocialClocksWhenServerEmpty());
        PerfCounters perf = new PerfCounters();
        for (int i = 1; i <= 100; i++) {
            perf.record(PerfCounters.Section.SOCIAL_SYSTEMS, i * 1000L);
            perf.endTick();
        }
        assertEquals(99_000L, perf.stats(PerfCounters.Section.SOCIAL_SYSTEMS).p99());
        assertEquals(0L, perf.count(PerfCounters.Count.FORCED_CHUNK_TICKETS_ADDED));
    }
}
