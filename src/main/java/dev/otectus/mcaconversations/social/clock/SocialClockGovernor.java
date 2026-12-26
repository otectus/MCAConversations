package dev.otectus.mcaconversations.social.clock;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Authoritative monotonic social clock governor (CONV-207 / Runecraft Ch. 17).
 *
 * <p>Guarantees:
 * <ul>
 *   <li>Empty-server social pause by default ({@code pauseSocialClocksWhenServerEmpty = true})</li>
 *   <li>Monotonic business-day ledger: a backward {@code /time set} never repeats a day, and the next
 *       new world day advances it again</li>
 *   <li>Single-pass sleep catch-up emitting each crossed day boundary at most once</li>
 *   <li>Clean separation of {@link DeadlineClockPolicy#WORLD_DEADLINE} and {@link DeadlineClockPolicy#PERSONAL_GRACE}</li>
 *   <li>Zero forced chunk tickets for distant simulation LODs</li>
 * </ul>
 */
public final class SocialClockGovernor {

    public static final int MAX_CATCHUP_DAYS_PER_TICK = 30;
    private static final long SLEEP_JUMP_THRESHOLD_TICKS = 2_000L;

    private SocialClockGovernor() {
    }

    public enum SimulationLod {
        /** Chunks loaded near observers: full physical entities, dialogue, and visible steps. */
        PRESENT,
        /** Unloaded chunks with active shipment/promise/traveler: advances without chunk tickets. */
        INVOLVED_DISTANT,
        /** Unloaded quiet settlement: bounded periodic aggregate updates only. */
        QUIET_DISTANT;

        public boolean allowsForcedChunkTickets() {
            return false;
        }
    }

    public record TickAdvance(
            boolean pausedEmptyServer,
            long businessDay,
            List<Long> newlyCrossedDayBoundaries,
            boolean backwardTimeSetDetected,
            boolean sleepJumpDetected) {
    }

    public static SimulationLod resolveLod(boolean chunksLoaded, boolean hasActiveCommitmentOrTravel) {
        if (chunksLoaded) {
            return SimulationLod.PRESENT;
        }
        return hasActiveCommitmentOrTravel ? SimulationLod.INVOLVED_DISTANT : SimulationLod.QUIET_DISTANT;
    }

    public static TickAdvance advanceTick(MinecraftServer server) {
        if (server == null || server.overworld() == null) {
            return new TickAdvance(true, 0L, List.of(), false, false);
        }
        SocialClockSavedData data = SocialClockSavedData.get(server);
        long rawDayTime = server.overworld().getDayTime();
        long rawGameTime = server.overworld().getGameTime();
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        List<UUID> playerIds;
        if (players.isEmpty()) {
            playerIds = List.of();
        } else {
            playerIds = new ArrayList<>(players.size());
            for (ServerPlayer player : players) {
                playerIds.add(player.getUUID());
            }
        }
        return advancePure(
                data,
                rawDayTime,
                rawGameTime,
                players.size(),
                McaConversationsConfig.pauseSocialClocksWhenServerEmpty(),
                McaConversationsConfig.allowBackgroundCivicAdvancement(),
                playerIds);
    }

    /** Pure deterministic clock step unit-testable without a running Minecraft server. */
    public static TickAdvance advancePure(
            SocialClockSavedData data,
            long rawDayTime,
            long rawGameTime,
            int onlinePlayerCount,
            boolean pauseWhenEmpty,
            boolean allowBackgroundCivic,
            Collection<UUID> onlinePlayerIds) {
        if (data == null) {
            return new TickAdvance(true, WorldClock.dayOf(rawDayTime), List.of(), false, false);
        }
        long rawDay = WorldClock.dayOf(rawDayTime);
        if (!data.isInitialized()) {
            long initialDay = Math.max(0L, rawDay);
            data.markInitialized(initialDay, rawDayTime, rawDay, rawGameTime);
            if (onlinePlayerIds != null && onlinePlayerCount > 0) {
                for (UUID pid : onlinePlayerIds) {
                    data.markPlayerSeenOnCurrentDay(pid);
                }
            }
            return new TickAdvance(
                    pauseWhenEmpty && onlinePlayerCount <= 0 && !allowBackgroundCivic,
                    data.monotonicBusinessDay(),
                    List.of(),
                    false,
                    false);
        }

        boolean backwardTimeSet = rawDayTime < data.lastObservedDayTime();
        if (pauseWhenEmpty && onlinePlayerCount <= 0 && !allowBackgroundCivic) {
            // Keep world clock anchors current so when a player returns, idle empty-server days do not
            // erupt as a catch-up flood. Never advance monotonicBusinessDay while paused.
            data.setLastObservedDayTime(rawDayTime);
            data.advanceCalendar(rawDay);
            data.setLastProcessedGameTime(rawGameTime);
            return new TickAdvance(true, data.monotonicBusinessDay(), List.of(), backwardTimeSet, false);
        }

        long deltaGame = Math.max(0L, rawGameTime - data.lastProcessedGameTime());
        if (onlinePlayerCount > 0 && deltaGame > 0L) {
            data.addActivePlayerTicks(Math.min(deltaGame, 200L));
        }

        boolean sleepJump = !backwardTimeSet
                && (rawDayTime - data.lastObservedDayTime()) > SLEEP_JUMP_THRESHOLD_TICKS;

        List<Long> crossed = new ArrayList<>();
        long calendarDays = data.advanceCalendar(rawDay);
        if (calendarDays > 0L) {
            long deltaDays = Math.min(MAX_CATCHUP_DAYS_PER_TICK, calendarDays);
            if (deltaDays > 1L) {
                sleepJump = true;
            }
            for (long i = 0L; i < deltaDays; i++) {
                long nextDay = data.monotonicBusinessDay() + 1L;
                if (!data.hasProcessedBoundary(nextDay)) {
                    long assigned = data.advanceBusinessDayOnce();
                    crossed.add(assigned);
                }
            }
        }

        data.setLastObservedDayTime(rawDayTime);
        data.setLastProcessedGameTime(rawGameTime);

        if (onlinePlayerIds != null && onlinePlayerCount > 0) {
            for (UUID pid : onlinePlayerIds) {
                data.markPlayerSeenOnCurrentDay(pid);
            }
        }

        return new TickAdvance(
                false,
                data.monotonicBusinessDay(),
                List.copyOf(crossed),
                backwardTimeSet,
                sleepJump);
    }

    public static long businessDay(MinecraftServer server) {
        if (server == null || server.overworld() == null) {
            return 0L;
        }
        SocialClockSavedData data = SocialClockSavedData.get(server);
        if (data.isInitialized()) {
            return data.monotonicBusinessDay();
        }
        return WorldClock.gameDay(server);
    }

    public static boolean isExpired(
            DeadlineClockPolicy policy,
            long deadlineDay,
            UUID playerId,
            long graceDays,
            SocialClockSavedData data) {
        if (data == null) {
            return false;
        }
        if (policy == DeadlineClockPolicy.WORLD_DEADLINE) {
            return data.monotonicBusinessDay() > deadlineDay;
        }
        long personalDays = data.playerActiveDays(playerId);
        return data.monotonicBusinessDay() > deadlineDay && personalDays >= Math.max(0L, graceDays);
    }

    public static boolean isPersonalGraceExpired(
            long playerActiveDaysAtAccept,
            long graceDays,
            UUID playerId,
            SocialClockSavedData data) {
        if (data == null || playerId == null) {
            return false;
        }
        long elapsedPersonal = data.playerActiveDays(playerId) - playerActiveDaysAtAccept;
        return elapsedPersonal > Math.max(0L, graceDays);
    }
}
