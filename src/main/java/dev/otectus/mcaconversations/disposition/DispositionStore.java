package dev.otectus.mcaconversations.disposition;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.ToIntFunction;

/**
 * Pure container for every {@link DispositionRecord}, keyed villager UUID → player UUID. This class
 * has no Minecraft-server dependencies beyond NBT so the clamp/migrate/prune/guard paths are plain
 * JUnit territory; {@link DispositionSavedData} is the thin world-storage wrapper around it.
 *
 * <p><b>Versioning:</b> {@link #save} stamps {@link #CURRENT_VERSION}. {@link #load} of a missing,
 * older-unknown, or future version yields an empty store — a pre-1.0 world simply has no data and
 * every read falls back to the personality baseline, which is the documented migration path.
 */
public final class DispositionStore {

    public static final int CURRENT_VERSION = 1;
    /** World-wide bound on tracked pairs; the least-recently-written record is evicted first. */
    private static final int DEFAULT_MAX_PAIRS = 4096;

    private final int maxPairs;
    private final Map<UUID, Map<UUID, DispositionRecord>> villagers = new HashMap<>();
    /** Non-null when loaded from a newer schema version: store stays read-only and preserves future bytes on save. */
    private CompoundTag retainedFutureTag;

    public DispositionStore() {
        this(DEFAULT_MAX_PAIRS);
    }

    DispositionStore(int maxPairs) {
        if (maxPairs < 1) {
            throw new IllegalArgumentException("maxPairs must be positive");
        }
        this.maxPairs = maxPairs;
    }

    public Optional<DispositionRecord> get(UUID villager, UUID player) {
        Map<UUID, DispositionRecord> players = villagers.get(villager);
        return players == null ? Optional.empty() : Optional.ofNullable(players.get(player));
    }

    public DispositionRecord getOrCreate(UUID villager, UUID player, long now) {
        DispositionRecord existing = get(villager, player).orElse(null);
        if (existing != null) {
            return existing;
        }
        while (pairCount() >= maxPairs) {
            evictOldest();
        }
        DispositionRecord record = new DispositionRecord(now);
        // Eviction may remove this villager's last pair and its map. Reacquire after eviction.
        villagers.computeIfAbsent(villager, v -> new HashMap<>()).put(player, record);
        return record;
    }

    /**
     * The decayed view of one axis — the value dialogue conditions and checks consume. Absent
     * records read as the personality baseline; reading never mutates stored state.
     */
    public int readAxis(UUID villager, UUID player, DispositionAxis axis, int baseline, long now,
                        double decayMultiplier) {
        return get(villager, player)
                .map(record -> DispositionMath.decayed(axis, record.axisRaw(axis), baseline,
                        now - record.lastUpdated(), decayMultiplier))
                .orElse(DispositionMath.clamp(axis, baseline));
    }

    /**
     * The single write path: folds pending decay into every axis, then applies each requested delta
     * through {@link FarmingGuard}, clamps, and advances the counters and decay anchor.
     *
     * @return the deltas actually applied after guards (for debug logging)
     */
    public Map<DispositionAxis, Integer> apply(UUID villager, UUID player, String topic,
                                               Map<DispositionAxis, Integer> deltas,
                                               ToIntFunction<DispositionAxis> baselines, long now,
                                               int dailyCap, double gainMultiplier, double decayMultiplier) {
        return apply(villager, player, topic, deltas, baselines, now, Math.floorDiv(now, 24_000L),
                dailyCap, gainMultiplier, decayMultiplier);
    }

    /** Overload accepting explicit calendar {@code day} (from {@code WorldClock.gameDay}) so sleeping resets daily caps. */
    public Map<DispositionAxis, Integer> apply(UUID villager, UUID player, String topic,
                                               Map<DispositionAxis, Integer> deltas,
                                               ToIntFunction<DispositionAxis> baselines, long now, long day,
                                               int dailyCap, double gainMultiplier, double decayMultiplier) {
        if (retainedFutureTag != null) {
            return Map.of();
        }
        boolean newPair = get(villager, player).isEmpty();
        DispositionRecord record = getOrCreate(villager, player, now);
        if (newPair) {
            for (DispositionAxis axis : DispositionAxis.values()) {
                record.setAxis(axis, baselines.applyAsInt(axis));
            }
        }
        long elapsed = now - record.lastUpdated();
        for (DispositionAxis axis : DispositionAxis.values()) {
            record.setAxis(axis, DispositionMath.decayed(axis, record.axisRaw(axis),
                    baselines.applyAsInt(axis), elapsed, decayMultiplier));
        }

        int repeat = record.repeatCountToday(topic, day);
        Map<DispositionAxis, Integer> applied = new EnumMap<>(DispositionAxis.class);
        for (Map.Entry<DispositionAxis, Integer> entry : deltas.entrySet()) {
            DispositionAxis axis = entry.getKey();
            int guarded = FarmingGuard.guardedDelta(entry.getValue(),
                    record.gainedToday(axis, day), dailyCap, repeat, gainMultiplier);
            int before = record.axisRaw(axis);
            record.setAxis(axis, before + guarded);
            int actual = record.axisRaw(axis) - before;
            record.addGained(axis, day, Math.abs(actual));
            applied.put(axis, actual);
        }
        record.recordStance(topic, day);
        record.touch(now);
        return applied;
    }

    /** Drops records not written for {@code staleTicks}; returns how many were removed. */
    public int prune(long now, long staleTicks) {
        return pruneVillagers(villagerIds(), now, staleTicks);
    }

    /** The villagers this store holds records for, as a snapshot a batched prune can walk. */
    public java.util.List<UUID> villagerIds() {
        return java.util.List.copyOf(villagers.keySet());
    }

    /**
     * {@link #prune}, restricted to {@code batch}: one bounded step of a resumable pass. A villager
     * no longer in the store is skipped, so a pass over a snapshot of {@link #villagerIds()} removes
     * exactly what one unbatched call would have.
     */
    public int pruneVillagers(java.util.Collection<UUID> batch, long now, long staleTicks) {
        if (retainedFutureTag != null) {
            return 0;
        }
        int removed = 0;
        for (UUID villager : batch) {
            Map<UUID, DispositionRecord> players = villagers.get(villager);
            if (players == null) {
                continue;
            }
            Iterator<DispositionRecord> records = players.values().iterator();
            while (records.hasNext()) {
                if (records.next().lastUpdated() < now - staleTicks) {
                    records.remove();
                    removed++;
                }
            }
            if (players.isEmpty()) {
                villagers.remove(villager);
            }
        }
        return removed;
    }

    /** Drops every player's record for a villager (called when the villager entity dies). */
    public boolean removeVillager(UUID villager) {
        if (retainedFutureTag != null || villager == null) {
            return false;
        }
        return villagers.remove(villager) != null;
    }

    public boolean isReadOnly() {
        return retainedFutureTag != null;
    }

    public int pairCount() {
        int count = 0;
        for (Map<UUID, DispositionRecord> players : villagers.values()) {
            count += players.size();
        }
        return count;
    }

    private void evictOldest() {
        UUID oldestVillager = null;
        UUID oldestPlayer = null;
        long oldestTime = Long.MAX_VALUE;
        for (Map.Entry<UUID, Map<UUID, DispositionRecord>> villagerEntry : villagers.entrySet()) {
            for (Map.Entry<UUID, DispositionRecord> playerEntry : villagerEntry.getValue().entrySet()) {
                if (oldestVillager == null || playerEntry.getValue().lastUpdated() < oldestTime) {
                    oldestTime = playerEntry.getValue().lastUpdated();
                    oldestVillager = villagerEntry.getKey();
                    oldestPlayer = playerEntry.getKey();
                }
            }
        }
        if (oldestVillager != null) {
            Map<UUID, DispositionRecord> players = villagers.get(oldestVillager);
            players.remove(oldestPlayer);
            if (players.isEmpty()) {
                villagers.remove(oldestVillager);
            }
        }
    }

    public CompoundTag save(CompoundTag tag) {
        if (retainedFutureTag != null) {
            for (String key : retainedFutureTag.getAllKeys()) {
                Tag value = retainedFutureTag.get(key);
                if (value != null) {
                    tag.put(key, value.copy());
                }
            }
            return tag;
        }
        tag.putInt("version", CURRENT_VERSION);
        CompoundTag villagersTag = new CompoundTag();
        for (Map.Entry<UUID, Map<UUID, DispositionRecord>> villagerEntry : new java.util.TreeMap<>(villagers).entrySet()) {
            CompoundTag playersTag = new CompoundTag();
            for (Map.Entry<UUID, DispositionRecord> playerEntry : new java.util.TreeMap<>(villagerEntry.getValue()).entrySet()) {
                playersTag.put(playerEntry.getKey().toString(), playerEntry.getValue().toNbt());
            }
            villagersTag.put(villagerEntry.getKey().toString(), playersTag);
        }
        tag.put("villagers", villagersTag);
        return tag;
    }

    public static DispositionStore load(CompoundTag tag) {
        DispositionStore store = new DispositionStore();
        if (tag == null) {
            return store;
        }
        int version = tag.getInt("version");
        if (version <= 0) {
            return store;
        }
        if (version > CURRENT_VERSION) {
            // Newer schema version: keep the in-memory view empty and read-only while preserving the
            // future save data untouched so upgrading back never loses dispositions.
            store.retainedFutureTag = tag.copy();
            return store;
        }
        CompoundTag villagersTag = tag.getCompound("villagers");
        for (String villagerKey : villagersTag.getAllKeys()) {
            UUID villager = parseUuid(villagerKey);
            if (villager == null) {
                continue;
            }
            CompoundTag playersTag = villagersTag.getCompound(villagerKey);
            for (String playerKey : playersTag.getAllKeys()) {
                UUID player = parseUuid(playerKey);
                if (player == null) {
                    continue;
                }
                DispositionRecord.fromNbt(playersTag.getCompound(playerKey))
                        .ifPresent(record -> store.villagers
                                .computeIfAbsent(villager, v -> new HashMap<>())
                                .put(player, record));
            }
        }
        return store;
    }

    private static UUID parseUuid(String key) {
        try {
            return UUID.fromString(key);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
