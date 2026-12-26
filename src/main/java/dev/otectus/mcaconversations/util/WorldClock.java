package dev.otectus.mcaconversations.util;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * Canonical day and tick clock shared across all MCA: Conversations subsystems.
 *
 * <p>Uses the overworld's day-time clock ({@code dayTime / 24000L}) whenever a server or
 * server level is available so sleeping, weather, initiatives, budgets, history pruning,
 * and memories agree on what Minecraft day it is.
 */
public final class WorldClock {

    public static final long TICKS_PER_DAY = 24_000L;

    private WorldClock() {
    }

    /** Current world calendar day ({@code floorDiv(dayTime, 24000)}). */
    public static long gameDay(Level level) {
        if (level == null) {
            return 0L;
        }
        if (level instanceof ServerLevel serverLevel && serverLevel.getServer() != null) {
            return gameDay(serverLevel.getServer());
        }
        return dayOf(level.getDayTime());
    }

    /**
     * Current world calendar day, the one every stored date is written in. It follows the overworld
     * day but never runs backwards, so {@code /time set} cannot push existing dates into the future.
     * Days that pass while the server is empty count; {@link dev.otectus.mcaconversations.social.clock.SocialClockGovernor#businessDay}
     * is the separate clock that pauses for them.
     */
    public static long gameDay(MinecraftServer server) {
        if (server == null || server.overworld() == null) {
            return 0L;
        }
        return dev.otectus.mcaconversations.social.clock.SocialClockSavedData.get(server)
                .calendarDay(dayOf(server.overworld().getDayTime()));
    }

    /** Current monotonic game time in ticks from the server's overworld (or fallback level). */
    public static long gameTime(Level level) {
        if (level == null) {
            return 0L;
        }
        if (level instanceof ServerLevel serverLevel && serverLevel.getServer() != null
                && serverLevel.getServer().overworld() != null) {
            return serverLevel.getServer().overworld().getGameTime();
        }
        return level.getGameTime();
    }

    /** Current monotonic game time in ticks from the server's overworld. */
    public static long gameTime(MinecraftServer server) {
        if (server == null || server.overworld() == null) {
            return 0L;
        }
        return server.overworld().getGameTime();
    }

    /** Converts a day-time or game-time tick timestamp into a Minecraft day index. */
    public static long dayOf(long ticks) {
        return Math.floorDiv(ticks, TICKS_PER_DAY);
    }
}
