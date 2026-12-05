package dev.otectus.mcaconversations.village;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * World-global persistence for village cultures ({@code data/mcaconversations_culture.dat}).
 *
 * <p>Its own file, on the same reasoning as the identity store: a culture belongs to a place and
 * outlives every villager in it, so tying it to a record with a different lifetime would mean a
 * schema change on one risking the other.
 *
 * <p>Reads never mark the world dirty. A culture is looked up on essentially every conversation in a
 * village, and a lookup that scheduled a save would be a write amplifier for a value that has not
 * changed since the village was founded.
 */
public final class VillageCultureSavedData extends SavedData {

    private static final String DATA_NAME = "mcaconversations_culture";
    private static final String KEY_VILLAGES = "villages";

    /** Bound on tracked villages, matching the order of magnitude of the other world-global stores. */
    public static final int MAX_VILLAGES = 1024;

    public record VillageKey(String dimension, int villageId) implements Comparable<VillageKey> {
        public VillageKey {
            dimension = VillageCultureRecord.normalizeDimension(dimension);
        }

        @Override
        public int compareTo(VillageKey other) {
            int cmp = dimension.compareTo(other.dimension);
            return cmp != 0 ? cmp : Integer.compare(villageId, other.villageId);
        }
    }

    private final Map<VillageKey, VillageCultureRecord> cultures;

    private VillageCultureSavedData(Map<VillageKey, VillageCultureRecord> cultures) {
        this.cultures = cultures;
    }

    // 1.21.1 SavedData API: computeIfAbsent takes a SavedData.Factory (constructor + loader) plus
    // the file name, and both the loader and save() receive a HolderLookup.Provider. The DATA_NAME
    // and the stored payload are deliberately unchanged, so an upgraded world keeps its .dat file
    // and every culture in it. The DataFixTypes is null: no vanilla data fixer applies to this file.
    public static VillageCultureSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(VillageCultureSavedData::create, VillageCultureSavedData::load, null),
                DATA_NAME);
    }

    private static VillageCultureSavedData create() {
        return new VillageCultureSavedData(new LinkedHashMap<>());
    }

    /** Overworld convenience overload preserving pre-1.8.6 callers. */
    public Optional<VillageCultureRecord> peek(int villageId) {
        return peek(VillageCultureRecord.DEFAULT_DIMENSION, villageId);
    }

    /**
     * The culture in force for {@code (dimension, villageId)}, following merges.
     *
     * <p>A village that was absorbed answers with the culture it was absorbed into, within the same
     * dimension, which is what keeps a resident who came across from being handed a culture nobody
     * there lives in any more.
     */
    public Optional<VillageCultureRecord> peek(String dimension, int villageId) {
        String normalized = VillageCultureRecord.normalizeDimension(dimension);
        VillageCultureRecord direct = cultures.get(new VillageKey(normalized, villageId));
        if (direct != null) {
            return Optional.of(direct);
        }
        for (VillageCultureRecord record : cultures.values()) {
            if (record.dimension().equals(normalized) && record.answersFor(villageId)) {
                return Optional.of(record);
            }
        }
        return Optional.empty();
    }

    /**
     * Stores a freshly generated culture unless the village already has one.
     *
     * @return the culture now in force, which is the pre-existing one on a race
     */
    public VillageCultureRecord putIfAbsent(VillageCultureRecord record) {
        if (record == null || !record.isComplete()) {
            return record;
        }
        Optional<VillageCultureRecord> existing = peek(record.dimension(), record.villageId());
        if (existing.isPresent()) {
            return existing.get();
        }
        if (cultures.size() >= MAX_VILLAGES) {
            return record;
        }
        cultures.put(new VillageKey(record.dimension(), record.villageId()), record);
        setDirty();
        return record;
    }

    /** Overworld convenience overload preserving pre-1.8.6 callers. */
    public boolean merge(int absorbedId, int survivingId) {
        return merge(VillageCultureRecord.DEFAULT_DIMENSION, absorbedId, survivingId);
    }

    /**
     * Folds {@code absorbedId}'s culture into {@code survivingId}'s within {@code dimension}.
     *
     * @return true when something actually changed
     */
    public boolean merge(String dimension, int absorbedId, int survivingId) {
        if (absorbedId == survivingId) {
            return false;
        }
        VillageKey survivingKey = new VillageKey(dimension, survivingId);
        VillageKey absorbedKey = new VillageKey(dimension, absorbedId);
        VillageCultureRecord surviving = cultures.get(survivingKey);
        if (surviving == null) {
            return false;
        }
        VillageCultureRecord absorbed = cultures.remove(absorbedKey);
        VillageCultureRecord merged = absorbed == null
                ? surviving.absorbing(new VillageCultureRecord(
                        surviving.dimension(), absorbedId, surviving.tokens(), surviving.createdDay(), java.util.Set.of()))
                : surviving.absorbing(absorbed);
        if (merged.equals(surviving) && absorbed == null) {
            return false;
        }
        cultures.put(survivingKey, merged);
        setDirty();
        return true;
    }

    /** Overworld convenience overload preserving pre-1.8.6 callers. */
    public boolean forget(int villageId) {
        return forget(VillageCultureRecord.DEFAULT_DIMENSION, villageId);
    }

    /** Forgets a village entirely, for a settlement that is genuinely gone. */
    public boolean forget(String dimension, int villageId) {
        if (cultures.remove(new VillageKey(dimension, villageId)) == null) {
            return false;
        }
        setDirty();
        return true;
    }

    public int size() {
        return cultures.size();
    }

    static VillageCultureSavedData load(CompoundTag tag, HolderLookup.Provider provider) {
        Map<VillageKey, VillageCultureRecord> cultures = new LinkedHashMap<>();
        if (tag != null && tag.contains(KEY_VILLAGES, Tag.TAG_LIST)) {
            ListTag list = tag.getList(KEY_VILLAGES, Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                VillageCultureRecord.load(list.getCompound(i))
                        .filter(VillageCultureRecord::isComplete)
                        .ifPresent(record -> cultures.put(new VillageKey(record.dimension(), record.villageId()), record));
            }
        }
        return new VillageCultureSavedData(cultures);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        ListTag list = new ListTag();
        for (VillageCultureRecord record : new java.util.TreeMap<>(cultures).values()) {
            list.add(record.save());
        }
        tag.put(KEY_VILLAGES, list);
        return tag;
    }
}
