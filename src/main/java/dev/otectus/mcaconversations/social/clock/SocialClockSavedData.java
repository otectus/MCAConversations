package dev.otectus.mcaconversations.social.clock;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Persistent monotonic social clock ledger ({@code data/mcaconversations_social_clock.dat}).
 * Immune to backward {@code /time set} jumps and empty-server runaway advancement.
 */
public final class SocialClockSavedData extends SavedData {

    private static final String DATA_NAME = "mcaconversations_social_clock";
    public static final int SCHEMA_VERSION = 200;
    public static final int MAX_BOUNDARY_WINDOW = 256;
    public static final int MAX_TRACKED_PLAYERS = 2048;
    private static final long CHECKPOINT_DIRTY_INTERVAL_TICKS = 1200L;

    private int schemaVersion = SCHEMA_VERSION;
    private boolean initialized;
    private long monotonicBusinessDay;
    private long lastObservedDayTime;
    /** Raw world day the calendar was last anchored to; follows the raw day down after a rollback. */
    private long highestSeenRawDay;
    /** Days added to the raw world day so the social calendar never runs backwards. */
    private long calendarOffsetDays;
    /** Unrepaid backward jump not yet committed to a new day-by-day timeline. */
    private long pendingRollbackDays;
    private long lastProcessedGameTime;
    private long activePlayerTicks;
    private transient long lastDirtyCheckpointGameTime = Long.MIN_VALUE;
    private final Map<UUID, Long> playerActiveDays = new LinkedHashMap<>();
    private final Map<UUID, Long> playerLastSeenBusinessDay = new LinkedHashMap<>();
    private final Set<Long> processedDayBoundaries = new LinkedHashSet<>();

    private SocialClockSavedData() {
    }

    public static SocialClockSavedData createEmptyForTest() {
        return new SocialClockSavedData();
    }

    public static SocialClockSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(
                        SocialClockSavedData::new,
                        (tag, registries) -> load(tag),
                        null),
                DATA_NAME);
    }

    public int schemaVersion() {
        return schemaVersion;
    }

    public boolean isInitialized() {
        return initialized;
    }

    public long monotonicBusinessDay() {
        return monotonicBusinessDay;
    }

    public long lastObservedDayTime() {
        return lastObservedDayTime;
    }

    public long highestSeenRawDay() {
        return highestSeenRawDay;
    }

    public long calendarOffsetDays() {
        return calendarOffsetDays;
    }

    /**
     * The world day every stored date is written in: the raw day until time is set backwards, and
     * from then on the raw day plus whatever permanent offset was locked in, so an older date never
     * lies in the future and mid-tick reads before {@code advanceCalendar} agree with end-of-tick.
     */
    public long calendarDay(long rawDay) {
        if (!initialized) {
            return rawDay;
        }
        long base = highestSeenRawDay + calendarOffsetDays;
        if (rawDay <= highestSeenRawDay) {
            return base;
        }
        long delta = rawDay - highestSeenRawDay;
        long repaid = delta == 1L ? 0L : Math.min(pendingRollbackDays, delta);
        return base + (delta - repaid);
    }

    public long lastProcessedGameTime() {
        return lastProcessedGameTime;
    }

    public long activePlayerTicks() {
        return activePlayerTicks;
    }

    public long playerActiveDays(UUID playerId) {
        return playerId == null ? 0L : playerActiveDays.getOrDefault(playerId, 0L);
    }

    public Map<UUID, Long> playerActiveDaysView() {
        return Collections.unmodifiableMap(playerActiveDays);
    }

    public Set<Long> processedDayBoundariesView() {
        return Collections.unmodifiableSet(processedDayBoundaries);
    }

    public boolean hasProcessedBoundary(long businessDay) {
        return processedDayBoundaries.contains(businessDay);
    }

    void markInitialized(long initialBusinessDay, long rawDayTime, long rawDay, long rawGameTime) {
        this.initialized = true;
        this.monotonicBusinessDay = Math.max(0L, initialBusinessDay);
        this.lastObservedDayTime = rawDayTime;
        this.highestSeenRawDay = rawDay;
        this.lastProcessedGameTime = rawGameTime;
        this.lastDirtyCheckpointGameTime = rawGameTime;
        recordBoundary(this.monotonicBusinessDay);
        setDirty();
    }

    void setLastObservedDayTime(long rawDayTime) {
        this.lastObservedDayTime = rawDayTime;
    }

    /**
     * Moves the calendar to {@code rawDay} and returns how many days it advanced.
     *
     * <p>A backward change advances nothing and records a pending rollback, so an immediate forward
     * restore ({@code /time set 0} then {@code /time set 100d}) pays it back without counting
     * phantom days, while the first natural 1-day rollover commits the new timeline so future
     * {@code /time add} multi-day jumps advance every added day.
     */
    long advanceCalendar(long rawDay) {
        if (rawDay == highestSeenRawDay) {
            return 0L;
        }
        long delta = rawDay - highestSeenRawDay;
        highestSeenRawDay = rawDay;
        setDirty();
        if (delta < 0L) {
            calendarOffsetDays -= delta;
            pendingRollbackDays -= delta;
            return 0L;
        }
        if (delta == 1L) {
            pendingRollbackDays = 0L;
            return 1L;
        }
        long repaid = Math.min(pendingRollbackDays, delta);
        calendarOffsetDays -= repaid;
        pendingRollbackDays -= repaid;
        return delta - repaid;
    }

    void setLastProcessedGameTime(long rawGameTime) {
        if (this.lastProcessedGameTime != rawGameTime) {
            this.lastProcessedGameTime = rawGameTime;
            if (lastDirtyCheckpointGameTime == Long.MIN_VALUE
                    || Math.abs(rawGameTime - lastDirtyCheckpointGameTime) >= CHECKPOINT_DIRTY_INTERVAL_TICKS) {
                lastDirtyCheckpointGameTime = rawGameTime;
                setDirty();
            }
        }
    }

    long advanceBusinessDayOnce() {
        this.monotonicBusinessDay++;
        recordBoundary(this.monotonicBusinessDay);
        lastDirtyCheckpointGameTime = this.lastProcessedGameTime;
        setDirty();
        return this.monotonicBusinessDay;
    }

    void addActivePlayerTicks(long deltaTicks) {
        if (deltaTicks > 0L) {
            this.activePlayerTicks += deltaTicks;
        }
    }

    /** Forces persistence of the latest tick/day checkpoint before world save on server shutdown. */
    public static void flushCheckpoint(MinecraftServer server) {
        if (server == null || server.overworld() == null) {
            return;
        }
        SocialClockSavedData data = server.overworld().getDataStorage().get(
                new SavedData.Factory<>(
                        SocialClockSavedData::new,
                        (tag, registries) -> load(tag),
                        null),
                DATA_NAME);
        if (data != null && data.isInitialized()) {
            data.lastDirtyCheckpointGameTime = data.lastProcessedGameTime;
            data.setDirty();
        }
    }

    void markPlayerSeenOnCurrentDay(UUID playerId) {
        if (playerId == null) {
            return;
        }
        Long lastDay = playerLastSeenBusinessDay.get(playerId);
        if (lastDay == null || lastDay < monotonicBusinessDay) {
            if (!playerActiveDays.containsKey(playerId) && playerActiveDays.size() >= MAX_TRACKED_PLAYERS) {
                var oldest = playerActiveDays.keySet().iterator();
                if (oldest.hasNext()) {
                    UUID evicted = oldest.next();
                    oldest.remove();
                    playerLastSeenBusinessDay.remove(evicted);
                }
            }
            playerLastSeenBusinessDay.put(playerId, monotonicBusinessDay);
            playerActiveDays.merge(playerId, 1L, Long::sum);
            setDirty();
        }
    }

    private void recordBoundary(long boundary) {
        processedDayBoundaries.add(boundary);
        while (processedDayBoundaries.size() > MAX_BOUNDARY_WINDOW) {
            var it = processedDayBoundaries.iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            } else {
                break;
            }
        }
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        return save(root);
    }

    public CompoundTag save(CompoundTag root) {
        root.putInt("schema_version", SCHEMA_VERSION);
        root.putBoolean("initialized", initialized);
        root.putLong("business_day", monotonicBusinessDay);
        root.putLong("last_day_time", lastObservedDayTime);
        root.putLong("highest_raw_day", highestSeenRawDay);
        root.putLong("calendar_offset_days", calendarOffsetDays);
        root.putLong("pending_rollback_days", pendingRollbackDays);
        root.putLong("last_game_time", lastProcessedGameTime);
        root.putLong("active_player_ticks", activePlayerTicks);

        ListTag playerList = new ListTag();
        for (Map.Entry<UUID, Long> entry : new TreeMap<>(playerActiveDays).entrySet()) {
            CompoundTag row = new CompoundTag();
            row.putUUID("player", entry.getKey());
            row.putLong("active_days", entry.getValue());
            row.putLong("last_seen_day", playerLastSeenBusinessDay.getOrDefault(entry.getKey(), -1L));
            playerList.add(row);
        }
        root.put("players", playerList);

        ListTag boundaries = new ListTag();
        for (Long day : processedDayBoundaries) {
            boundaries.add(LongTag.valueOf(day));
        }
        root.put("boundaries", boundaries);
        return root;
    }

    public static SocialClockSavedData load(CompoundTag root) {
        SocialClockSavedData data = new SocialClockSavedData();
        if (root == null) {
            return data;
        }
        data.schemaVersion = root.contains("schema_version") ? root.getInt("schema_version") : SCHEMA_VERSION;
        data.initialized = root.getBoolean("initialized");
        data.monotonicBusinessDay = Math.max(0L, root.getLong("business_day"));
        data.lastObservedDayTime = root.getLong("last_day_time");
        data.highestSeenRawDay = root.getLong("highest_raw_day");
        data.calendarOffsetDays = Math.max(0L, root.getLong("calendar_offset_days"));
        data.pendingRollbackDays = Math.max(0L, root.getLong("pending_rollback_days"));
        data.lastProcessedGameTime = root.getLong("last_game_time");
        data.activePlayerTicks = Math.max(0L, root.getLong("active_player_ticks"));

        if (root.contains("players", Tag.TAG_LIST)) {
            ListTag list = root.getList("players", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size() && data.playerActiveDays.size() < MAX_TRACKED_PLAYERS; i++) {
                CompoundTag row = list.getCompound(i);
                if (row.hasUUID("player")) {
                    UUID pid = row.getUUID("player");
                    data.playerActiveDays.put(pid, Math.max(0L, row.getLong("active_days")));
                    long lastSeen = row.getLong("last_seen_day");
                    if (lastSeen >= 0L) {
                        data.playerLastSeenBusinessDay.put(pid, lastSeen);
                    }
                }
            }
        }
        if (root.contains("boundaries", Tag.TAG_LIST)) {
            ListTag boundaries = root.getList("boundaries", Tag.TAG_LONG);
            for (int i = 0; i < boundaries.size(); i++) {
                if (boundaries.get(i) instanceof LongTag lt) {
                    data.recordBoundary(lt.getAsLong());
                }
            }
        }
        return data;
    }
}
