package dev.otectus.mcaconversations.compat.supernatural.native_dialogue;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Bounded per-world storage for scoped native supernatural NPC interaction memory and per-choice
 * cooldowns, keyed by {@code (npcUuid, playerUuid)}.
 *
 * <p>Never creates MCA villager records, fake hearts, family links, or inventories.
 */
public final class NativeNpcMemorySavedData extends SavedData {

    private static final String DATA_NAME = "mcaconversations_native_supernatural_memory";
    static final int MAX_PAIRS = 4096;
    static final int MAX_MEMORIES_PER_PAIR = 32;
    static final int MAX_COOLDOWNS_PER_PAIR = 32;

    public static final class PairMemory {
        private final Set<String> memories = new LinkedHashSet<>();
        private final Map<String, Long> cooldowns = new LinkedHashMap<>();
        private int interactions;
        private long lastUpdatedTick;

        public boolean hasMemory(String key) {
            return key != null && memories.contains(key);
        }

        public Set<String> memories() {
            return Set.copyOf(memories);
        }

        public boolean isOnCooldown(String choiceId, long gameTime) {
            Long expiry = cooldowns.get(choiceId);
            return expiry != null && gameTime < expiry;
        }

        public int interactions() {
            return interactions;
        }

        void record(String memoryKey, String choiceId, long cooldownExpiryTick, long gameTime) {
            if (memoryKey != null && !memoryKey.isBlank()) {
                memories.add(memoryKey);
                while (memories.size() > MAX_MEMORIES_PER_PAIR) {
                    var it = memories.iterator();
                    if (it.hasNext()) {
                        it.next();
                        it.remove();
                    }
                }
            }
            if (choiceId != null && !choiceId.isBlank() && cooldownExpiryTick > gameTime) {
                cooldowns.put(choiceId, cooldownExpiryTick);
                while (cooldowns.size() > MAX_COOLDOWNS_PER_PAIR) {
                    var it = cooldowns.entrySet().iterator();
                    if (it.hasNext()) {
                        it.next();
                        it.remove();
                    }
                }
            }
            interactions++;
            lastUpdatedTick = gameTime;
        }
    }

    private final LinkedHashMap<String, PairMemory> pairs = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, PairMemory> eldest) {
            return size() > MAX_PAIRS;
        }
    };

    public static NativeNpcMemorySavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(NativeNpcMemorySavedData::new, NativeNpcMemorySavedData::load, null),
                DATA_NAME);
    }

    public static NativeNpcMemorySavedData createStandalone() {
        return new NativeNpcMemorySavedData();
    }

    public PairMemory peek(UUID npcUuid, UUID playerUuid) {
        if (npcUuid == null || playerUuid == null) {
            return null;
        }
        return pairs.get(pairKey(npcUuid, playerUuid));
    }

    public void record(UUID npcUuid, UUID playerUuid, String memoryKey, String choiceId, long cooldownTicks, long gameTime) {
        if (npcUuid == null || playerUuid == null) {
            return;
        }
        String key = pairKey(npcUuid, playerUuid);
        PairMemory mem = pairs.computeIfAbsent(key, k -> new PairMemory());
        long expiry = cooldownTicks > 0 ? gameTime + cooldownTicks : 0L;
        mem.record(memoryKey, choiceId, expiry, gameTime);
        setDirty();
    }

    public int size() {
        return pairs.size();
    }

    private static String pairKey(UUID npcUuid, UUID playerUuid) {
        return npcUuid + "|" + playerUuid;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag pairsTag = new CompoundTag();
        for (Map.Entry<String, PairMemory> entry : pairs.entrySet()) {
            PairMemory mem = entry.getValue();
            CompoundTag pTag = new CompoundTag();
            ListTag memList = new ListTag();
            for (String m : mem.memories) {
                memList.add(StringTag.valueOf(m));
            }
            pTag.put("memories", memList);
            CompoundTag cdTag = new CompoundTag();
            for (Map.Entry<String, Long> cd : mem.cooldowns.entrySet()) {
                cdTag.putLong(cd.getKey(), cd.getValue());
            }
            pTag.put("cooldowns", cdTag);
            pTag.putInt("interactions", mem.interactions);
            pTag.putLong("lastTick", mem.lastUpdatedTick);
            pairsTag.put(entry.getKey(), pTag);
        }
        tag.put("pairs", pairsTag);
        return tag;
    }

    private static NativeNpcMemorySavedData load(CompoundTag tag, HolderLookup.Provider provider) {
        return load(tag);
    }

    public static NativeNpcMemorySavedData load(CompoundTag tag) {
        NativeNpcMemorySavedData data = new NativeNpcMemorySavedData();
        CompoundTag pairsTag = tag.getCompound("pairs");
        for (String key : pairsTag.getAllKeys()) {
            CompoundTag pTag = pairsTag.getCompound(key);
            PairMemory mem = new PairMemory();
            for (Tag t : pTag.getList("memories", Tag.TAG_STRING)) {
                if (mem.memories.size() < MAX_MEMORIES_PER_PAIR) {
                    mem.memories.add(t.getAsString());
                }
            }
            CompoundTag cdTag = pTag.getCompound("cooldowns");
            for (String cKey : cdTag.getAllKeys()) {
                if (mem.cooldowns.size() < MAX_COOLDOWNS_PER_PAIR) {
                    mem.cooldowns.put(cKey, cdTag.getLong(cKey));
                }
            }
            mem.interactions = pTag.getInt("interactions");
            mem.lastUpdatedTick = pTag.getLong("lastTick");
            data.pairs.put(key, mem);
        }
        return data;
    }
}
