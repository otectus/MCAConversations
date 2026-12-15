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

        // Replaying days 1 and 2 must NOT re-emit day boundaries or pay wages twice.
        var replayDay1 = SocialClockGovernor.advancePure(data, 24_000L, 24_120L, 1, true, false, Set.of(player));
        var replayDay2 = SocialClockGovernor.advancePure(data, 48_000L, 48_120L, 1, true, false, Set.of(player));
        assertTrue(replayDay1.newlyCrossedDayBoundaries().isEmpty());
        assertTrue(replayDay2.newlyCrossedDayBoundaries().isEmpty());
        assertEquals(2L, data.monotonicBusinessDay());

        // Reaching raw day 3 advances monotonically to business day 3 once.
        var forwardDay3 = SocialClockGovernor.advancePure(data, 72_000L, 72_120L, 1, true, false, Set.of(player));
        assertEquals(3L, forwardDay3.businessDay());
        assertEquals(List.of(3L), forwardDay3.newlyCrossedDayBoundaries());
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
