package dev.otectus.mcaconversations.social.heartstead;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Versioned persistent deduplication and watermark ledger for Heartstead integration
 * ({@code data/mcaconversations_heartstead_bridge.dat}). Bounded at {@link #MAX_ENTRIES} villagers
 * so old/removed worlds never bloat save data and removing Heartstead leaves clean standalone state.
 */
public final class HeartsteadBridgeSavedData extends SavedData {

    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_ENTRIES = 4096;
    private static final int MAX_MEMORY_HASHES_PER_VILLAGER = 32;
    private static final int MAX_TIE_DIGESTS_PER_VILLAGER = 32;
    private static final String DATA_NAME = "mcaconversations_heartstead_bridge";

    public static final class VillagerWatermark {
        public long lastMoodSyncTick = Long.MIN_VALUE;
        public String lastSettlementRank = "";
        public int lastRpgLevel = 0;
        public String lastQuestId = "";
        public String lastQuestState = "";
        public final Deque<Integer> memoryHashes = new ArrayDeque<>();
        public final Map<UUID, Integer> tieDigests = new LinkedHashMap<>();

        boolean addMemoryHash(int hash) {
            if (memoryHashes.contains(hash)) {
                return false;
            }
            while (memoryHashes.size() >= MAX_MEMORY_HASHES_PER_VILLAGER) {
                memoryHashes.removeFirst();
            }
            memoryHashes.addLast(hash);
            return true;
        }

        boolean updateTieDigest(UUID other, int digest) {
            Integer prev = tieDigests.get(other);
            if (prev != null && prev == digest) {
                return false;
            }
            if (tieDigests.size() >= MAX_TIE_DIGESTS_PER_VILLAGER && !tieDigests.containsKey(other)) {
                UUID first = tieDigests.keySet().iterator().next();
                tieDigests.remove(first);
            }
            tieDigests.put(other, digest);
            return true;
        }
    }

    private int schemaVersion = SCHEMA_VERSION;
    private final Map<UUID, VillagerWatermark> entries = new LinkedHashMap<>(64, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, VillagerWatermark> eldest) {
            return size() > MAX_ENTRIES;
        }
    };

    private HeartsteadBridgeSavedData() {
    }

    public static HeartsteadBridgeSavedData createEmptyForTest() {
        return new HeartsteadBridgeSavedData();
    }

    public static HeartsteadBridgeSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(
                        HeartsteadBridgeSavedData::new,
                        (tag, registries) -> load(tag),
                        null),
                DATA_NAME);
    }

    public synchronized VillagerWatermark getOrCreate(UUID villagerId) {
        VillagerWatermark wm = entries.get(villagerId);
        if (wm == null) {
            wm = new VillagerWatermark();
            entries.put(villagerId, wm);
            setDirty();
        }
        return wm;
    }

    public synchronized boolean maySyncMood(UUID villagerId, long nowTick, int cooldownTicks) {
        VillagerWatermark wm = entries.get(villagerId);
        if (wm == null || wm.lastMoodSyncTick == Long.MIN_VALUE) {
            return true;
        }
        return nowTick < wm.lastMoodSyncTick || (nowTick - wm.lastMoodSyncTick) >= cooldownTicks;
    }

    public synchronized void markMoodSynced(UUID villagerId, long nowTick) {
        VillagerWatermark wm = getOrCreate(villagerId);
        wm.lastMoodSyncTick = nowTick;
        setDirty();
    }

    public synchronized boolean markMemoryIfNew(UUID villagerId, int hash) {
        VillagerWatermark wm = getOrCreate(villagerId);
        boolean added = wm.addMemoryHash(hash);
        if (added) {
            setDirty();
        }
        return added;
    }

    public synchronized boolean recordTieDigestIfChanged(UUID villagerId, UUID otherId, int digest) {
        VillagerWatermark wm = getOrCreate(villagerId);
        boolean changed = wm.updateTieDigest(otherId, digest);
        if (changed) {
            setDirty();
        }
        return changed;
    }

    public synchronized boolean updateRankIfChanged(UUID villagerId, String rank) {
        if (rank == null || rank.isBlank()) {
            return false;
        }
        VillagerWatermark wm = getOrCreate(villagerId);
        if (rank.equals(wm.lastSettlementRank)) {
            return false;
        }
        String prev = wm.lastSettlementRank;
        wm.lastSettlementRank = rank;
        setDirty();
        return !prev.isEmpty();
    }

    public synchronized int checkAndSetRpgLevel(UUID villagerId, int level) {
        if (level <= 0) {
            return 0;
        }
        VillagerWatermark wm = getOrCreate(villagerId);
        int prev = wm.lastRpgLevel;
        if (level > prev) {
            wm.lastRpgLevel = level;
            setDirty();
            return prev > 0 ? prev : 0;
        }
        return 0;
    }

    public synchronized boolean recordQuestStateChange(UUID villagerId, String questId, String state) {
        if (questId == null || questId.isBlank() || state == null) {
            return false;
        }
        VillagerWatermark wm = getOrCreate(villagerId);
        if (questId.equals(wm.lastQuestId) && state.equals(wm.lastQuestState)) {
            return false;
        }
        wm.lastQuestId = questId;
        wm.lastQuestState = state;
        setDirty();
        return true;
    }

    public synchronized int size() {
        return entries.size();
    }

    public synchronized int schemaVersion() {
        return schemaVersion;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return save(tag);
    }

    public synchronized CompoundTag save(CompoundTag tag) {
        tag.putInt("schemaVersion", SCHEMA_VERSION);
        ListTag list = new ListTag();
        for (Map.Entry<UUID, VillagerWatermark> entry : entries.entrySet()) {
            CompoundTag row = new CompoundTag();
            row.putUUID("villager", entry.getKey());
            VillagerWatermark wm = entry.getValue();
            if (wm.lastMoodSyncTick != Long.MIN_VALUE) {
                row.putLong("moodTick", wm.lastMoodSyncTick);
            }
            if (!wm.lastSettlementRank.isEmpty()) {
                row.putString("rank", wm.lastSettlementRank);
            }
            if (wm.lastRpgLevel > 0) {
                row.putInt("rpgLevel", wm.lastRpgLevel);
            }
            if (!wm.lastQuestId.isEmpty()) {
                row.putString("questId", wm.lastQuestId);
                row.putString("questState", wm.lastQuestState);
            }
            if (!wm.memoryHashes.isEmpty()) {
                row.putIntArray("memHashes", wm.memoryHashes.stream().mapToInt(Integer::intValue).toArray());
            }
            if (!wm.tieDigests.isEmpty()) {
                ListTag ties = new ListTag();
                for (Map.Entry<UUID, Integer> tie : wm.tieDigests.entrySet()) {
                    CompoundTag tTag = new CompoundTag();
                    tTag.putUUID("other", tie.getKey());
                    tTag.putInt("digest", tie.getValue());
                    ties.add(tTag);
                }
                row.put("ties", ties);
            }
            list.add(row);
        }
        tag.put("entries", list);
        return tag;
    }

    public static HeartsteadBridgeSavedData load(CompoundTag tag) {
        HeartsteadBridgeSavedData data = new HeartsteadBridgeSavedData();
        data.schemaVersion = tag.contains("schemaVersion") ? tag.getInt("schemaVersion") : SCHEMA_VERSION;
        ListTag list = tag.getList("entries", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size() && data.entries.size() < MAX_ENTRIES; i++) {
            CompoundTag row = list.getCompound(i);
            if (!row.hasUUID("villager")) {
                continue;
            }
            UUID vid = row.getUUID("villager");
            VillagerWatermark wm = new VillagerWatermark();
            if (row.contains("moodTick")) {
                wm.lastMoodSyncTick = row.getLong("moodTick");
            }
            wm.lastSettlementRank = row.getString("rank");
            wm.lastRpgLevel = row.getInt("rpgLevel");
            wm.lastQuestId = row.getString("questId");
            wm.lastQuestState = row.getString("questState");
            if (row.get("memHashes") instanceof IntArrayTag arr) {
                for (int h : arr.getAsIntArray()) {
                    wm.addMemoryHash(h);
                }
            }
            ListTag ties = row.getList("ties", Tag.TAG_COMPOUND);
            for (int j = 0; j < ties.size(); j++) {
                CompoundTag tTag = ties.getCompound(j);
                if (tTag.hasUUID("other")) {
                    wm.updateTieDigest(tTag.getUUID("other"), tTag.getInt("digest"));
                }
            }
            data.entries.put(vid, wm);
        }
        return data;
    }
}
