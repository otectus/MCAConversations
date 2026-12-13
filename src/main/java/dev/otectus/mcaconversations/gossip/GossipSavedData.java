package dev.otectus.mcaconversations.gossip;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * World-global persistence for the gossip log, the relationship snapshots, and the per-village
 * residency sets, pinned to the overworld's data storage ({@code data/mcaconversations_gossip.dat}).
 * Call {@link #setDirty()} after every mutation (the mutating helpers here do).
 */
public final class GossipSavedData extends SavedData {

    private static final String DATA_NAME = "mcaconversations_gossip";
    public static final String DEFAULT_DIMENSION = "minecraft:overworld";
    /** 14 Minecraft days (in game ticks) before a dead villager's durable stores are pruned. */
    public static final long DEATH_PRUNE_GRACE_TICKS = 14L * 24_000L;
    static final int MAX_SNAPSHOTS = 4096;
    static final int MAX_RESIDENCY_VILLAGES = 512;
    static final int MAX_PENDING_DEATH_PRUNES = 4096;

    public record ResidencyKey(String dimension, int villageId) {
        public ResidencyKey {
            dimension = normalizeDimension(dimension);
        }
    }

    private final GossipLog log = new GossipLog();
    private final Map<UUID, RelationshipSnapshot> snapshots = new java.util.LinkedHashMap<>();
    /** Last-seen resident UUID set per (dimension, villageId) — drives arrival/departure diffing. */
    private final Map<ResidencyKey, Set<UUID>> residency = new java.util.LinkedHashMap<>();
    /** Villagers whose durable state is queued for deletion once {@link #DEATH_PRUNE_GRACE_TICKS} elapses. */
    private final Map<UUID, Long> pendingDeathPrunes = new java.util.LinkedHashMap<>();
    /** What the sweep last saw of Townstead (1.8.0); empty in a world that never had it. */
    private TownsteadObservations townstead = new TownsteadObservations();

    /** Save format: 1 before 1.8.0 (no field), 2 adds event attributes and Townstead, 3 adds dimension/pending prunes. */
    public static final int FORMAT = 3;

    public static String normalizeDimension(String dimension) {
        return (dimension == null || dimension.isBlank()) ? DEFAULT_DIMENSION : dimension;
    }

    // 1.21.1 SavedData API: computeIfAbsent takes a SavedData.Factory (constructor + loader) plus
    // the file name, and both the loader and save() receive a HolderLookup.Provider. The DATA_NAME
    // and the stored payload are deliberately unchanged, so an upgraded world keeps its .dat file
    // and every record in it. The DataFixTypes is null: no vanilla data fixer applies to this file.
    public static GossipSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(GossipSavedData::new, GossipSavedData::load, null),
                DATA_NAME);
    }

    private static GossipSavedData load(CompoundTag tag, HolderLookup.Provider provider) {
        return load(tag);
    }

    public GossipLog log() {
        return log;
    }

    public Map<UUID, RelationshipSnapshot> snapshots() {
        return snapshots;
    }

    public boolean addEvent(GossipEvent event, int maxPerVillage) {
        boolean added = log.add(event, maxPerVillage);
        if (added) {
            setDirty();
        }
        return added;
    }

    public void putSnapshot(UUID villager, RelationshipSnapshot snapshot) {
        if (villager == null || snapshot == null) {
            return;
        }
        RelationshipSnapshot existing = snapshots.get(villager);
        if (existing == null) {
            evictOldestSnapshotIfNeeded();
        }
        snapshots.put(villager, snapshot);
        if (existing == null
                || !existing.partner().equals(snapshot.partner())
                || !existing.name().equals(snapshot.name())
                || existing.wasBaby() != snapshot.wasBaby()
                || snapshot.lastSeenTime() - existing.lastSeenTime() >= 24_000L) {
            setDirty();
        }
    }

    public boolean removeSnapshot(UUID villager) {
        if (villager != null && snapshots.remove(villager) != null) {
            setDirty();
            return true;
        }
        return false;
    }

    private void evictOldestSnapshotIfNeeded() {
        while (snapshots.size() >= MAX_SNAPSHOTS) {
            UUID oldestId = null;
            long oldestTime = Long.MAX_VALUE;
            for (Map.Entry<UUID, RelationshipSnapshot> entry : snapshots.entrySet()) {
                if (oldestId == null || entry.getValue().lastSeenTime() < oldestTime) {
                    oldestTime = entry.getValue().lastSeenTime();
                    oldestId = entry.getKey();
                }
            }
            if (oldestId == null) {
                break;
            }
            snapshots.remove(oldestId);
        }
    }

    /**
     * The last-seen resident set for a village in {@link #DEFAULT_DIMENSION}, or {@code null} if never
     * scanned.
     */
    public Set<UUID> getResidency(int villageId) {
        return getResidency(DEFAULT_DIMENSION, villageId);
    }

    /** The last-seen resident set for a village in {@code dimension}, or {@code null} if never scanned. */
    public Set<UUID> getResidency(String dimension, int villageId) {
        return residency.get(new ResidencyKey(dimension, villageId));
    }

    /** Records the current resident set for a village in {@link #DEFAULT_DIMENSION}. */
    public void putResidency(int villageId, Set<UUID> residents) {
        putResidency(DEFAULT_DIMENSION, villageId, residents);
    }

    /** Records the current resident set for a village in {@code dimension} (a defensive copy is stored). */
    public void putResidency(String dimension, int villageId, Set<UUID> residents) {
        ResidencyKey key = new ResidencyKey(dimension, villageId);
        Set<UUID> copy = new HashSet<>(residents);
        Set<UUID> existing = residency.get(key);
        if (copy.equals(existing)) {
            return;
        }
        while (existing == null && residency.size() >= MAX_RESIDENCY_VILLAGES) {
            residency.remove(residency.keySet().iterator().next());
        }
        residency.put(key, copy);
        setDirty();
    }

    public boolean hasPendingDeathPrune(UUID villager) {
        return villager != null && pendingDeathPrunes.containsKey(villager);
    }

    public void scheduleDeathPrune(UUID villager, long deathTick) {
        if (villager != null) {
            while (!pendingDeathPrunes.containsKey(villager)
                    && pendingDeathPrunes.size() >= MAX_PENDING_DEATH_PRUNES) {
                pendingDeathPrunes.remove(pendingDeathPrunes.keySet().iterator().next());
            }
            pendingDeathPrunes.put(villager, deathTick);
            setDirty();
        }
    }

    public boolean cancelDeathPrune(UUID villager) {
        if (villager != null && pendingDeathPrunes.remove(villager) != null) {
            setDirty();
            return true;
        }
        return false;
    }

    /** Returns UUIDs whose death-prune grace period ({@code graceTicks}) has elapsed. */
    public List<UUID> dueDeathPrunes(long now, long graceTicks) {
        if (pendingDeathPrunes.isEmpty()) {
            return List.of();
        }
        List<UUID> due = new ArrayList<>();
        for (Map.Entry<UUID, Long> entry : pendingDeathPrunes.entrySet()) {
            if (now - entry.getValue() >= graceTicks) {
                due.add(entry.getKey());
            }
        }
        return due;
    }

    public int removeEventsOfTypeForSubject(UUID subjectId, GossipEventType type) {
        int removed = log.removeTypeForSubject(subjectId, type);
        if (removed > 0) {
            setDirty();
        }
        return removed;
    }

    public int prune(long now, long retentionTicks) {
        int removed = log.pruneOlderThan(now, retentionTicks);
        // Townstead observations outlive the events they produced by a margin, so an unloaded resident
        // is not re-seeded (and a crisis forgotten) while their village is still being visited.
        if (removed > 0 | townstead.prune(now - 2L * retentionTicks)) {
            setDirty();
        }
        return removed;
    }

    public TownsteadObservations townstead() {
        return townstead;
    }

    public void townsteadChanged() {
        setDirty();
    }

    public void clearEvents() {
        log.clear();
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        ListTag eventsTag = new ListTag();
        for (GossipEvent event : log.events()) {
            eventsTag.add(event.toNbt());
        }
        tag.put("events", eventsTag);

        CompoundTag snapshotsTag = new CompoundTag();
        for (Map.Entry<UUID, RelationshipSnapshot> entry : snapshots.entrySet()) {
            snapshotsTag.put(entry.getKey().toString(), entry.getValue().toNbt());
        }
        tag.put("snapshots", snapshotsTag);

        CompoundTag residencyTag = new CompoundTag();
        for (Map.Entry<ResidencyKey, Set<UUID>> entry : residency.entrySet()) {
            ListTag members = new ListTag();
            for (UUID member : entry.getValue()) {
                members.add(StringTag.valueOf(member.toString()));
            }
            ResidencyKey key = entry.getKey();
            residencyTag.put(key.dimension() + "|" + key.villageId(), members);
        }
        tag.put("residency", residencyTag);

        CompoundTag prunesTag = new CompoundTag();
        for (Map.Entry<UUID, Long> entry : pendingDeathPrunes.entrySet()) {
            prunesTag.putLong(entry.getKey().toString(), entry.getValue());
        }
        tag.put("pendingDeathPrunes", prunesTag);

        tag.putInt("format", FORMAT);
        tag.put("townstead", townstead.toNbt());
        return tag;
    }

    public static GossipSavedData load(CompoundTag tag) {
        GossipSavedData data = new GossipSavedData();
        for (Tag t : tag.getList("events", Tag.TAG_COMPOUND)) {
            GossipEvent.fromNbt((CompoundTag) t).ifPresent(data.log::addRaw);
        }
        CompoundTag snapshotsTag = tag.getCompound("snapshots");
        for (String key : snapshotsTag.getAllKeys()) {
            try {
                data.snapshots.put(UUID.fromString(key), RelationshipSnapshot.fromNbt(snapshotsTag.getCompound(key)));
            } catch (IllegalArgumentException ignored) {
                // Corrupt key — skip the entry rather than failing the whole load.
            }
        }

        CompoundTag residencyTag = tag.getCompound("residency");
        for (String key : residencyTag.getAllKeys()) {
            try {
                Set<UUID> members = new HashSet<>();
                for (Tag member : residencyTag.getList(key, Tag.TAG_STRING)) {
                    members.add(UUID.fromString(member.getAsString()));
                }
                int sep = key.lastIndexOf('|');
                String dimension = sep >= 0 ? key.substring(0, sep) : DEFAULT_DIMENSION;
                int villageId = Integer.parseInt(sep >= 0 ? key.substring(sep + 1) : key);
                data.residency.put(new ResidencyKey(dimension, villageId), members);
            } catch (IllegalArgumentException ignored) {
                // Corrupt dimension, village id, or member uuid — skip rather than failing the whole load.
            }
        }
        CompoundTag prunesTag = tag.getCompound("pendingDeathPrunes");
        for (String key : prunesTag.getAllKeys()) {
            try {
                data.pendingDeathPrunes.put(UUID.fromString(key), prunesTag.getLong(key));
            } catch (IllegalArgumentException ignored) {
                // Corrupt uuid — skip rather than failing the whole load.
            }
        }
        // A missing section (every save before 1.8.0) is an empty one; a newer format is ignored and
        // re-seeded silently by the next sweeps rather than misread.
        data.townstead = TownsteadObservations.fromNbt(tag.getCompound("townstead"));
        return data;
    }
}
