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

    private int schemaVersion = SCHEMA_VERSION;
    private boolean initialized;
    private long monotonicBusinessDay;
    private long lastObservedDayTime;
    private long highestSeenRawDay;
    private long lastProcessedGameTime;
    private long activePlayerTicks;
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
        recordBoundary(this.monotonicBusinessDay);
        setDirty();
    }

    void setLastObservedDayTime(long rawDayTime) {
        if (this.lastObservedDayTime != rawDayTime) {
            this.lastObservedDayTime = rawDayTime;
            setDirty();
        }
    }

    void setHighestSeenRawDay(long rawDay) {
        if (rawDay > this.highestSeenRawDay) {
            this.highestSeenRawDay = rawDay;
            setDirty();
        }
    }

    void setLastProcessedGameTime(long rawGameTime) {
        if (this.lastProcessedGameTime != rawGameTime) {
            this.lastProcessedGameTime = rawGameTime;
            setDirty();
        }
    }

    long advanceBusinessDayOnce() {
        this.monotonicBusinessDay++;
        recordBoundary(this.monotonicBusinessDay);
        setDirty();
        return this.monotonicBusinessDay;
    }

    void addActivePlayerTicks(long deltaTicks) {
        if (deltaTicks > 0L) {
            this.activePlayerTicks += deltaTicks;
            setDirty();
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
