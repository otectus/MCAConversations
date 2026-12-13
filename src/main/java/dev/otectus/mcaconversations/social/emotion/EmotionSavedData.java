package dev.otectus.mcaconversations.social.emotion;

import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Bounded per-world storage for active NPC emotional causes (`data/mcaconversations_emotions.dat`).
 */
public final class EmotionSavedData extends SavedData {

    private static final String DATA_NAME = "mcaconversations_emotions";
    public static final int MAX_VILLAGERS = 4096;

    private final Map<UUID, EmotionRecord> records = new LinkedHashMap<>();
    private final MinecraftServer server;

    private EmotionSavedData(MinecraftServer server) {
        this.server = server;
    }

    public static EmotionSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(
                        () -> new EmotionSavedData(server),
                        (tag, registries) -> load(server, tag),
                        null),
                DATA_NAME);
    }

    public Optional<EmotionRecord> peek(UUID villagerId) {
        return Optional.ofNullable(records.get(villagerId));
    }

    public void record(UUID villagerId, EmotionalState state, float deltaIntensity, EmotionCause cause, long gameTime) {
        if (villagerId == null || state == null || cause == null || !cause.isValid()) {
            return;
        }
        if (!records.containsKey(villagerId) && records.size() >= MAX_VILLAGERS) {
            records.entrySet().removeIf(e -> e.getValue().isEmptyAt(gameTime));
            if (records.size() >= MAX_VILLAGERS) {
                var oldest = records.keySet().iterator();
                if (oldest.hasNext()) {
                    oldest.next();
                    oldest.remove();
                }
            }
        }
        EmotionRecord rec = records.computeIfAbsent(villagerId, id -> new EmotionRecord());
        rec.record(state, deltaIntensity, cause, gameTime);
        setDirty();
    }

    public void removeVillager(UUID villagerId) {
        if (villagerId != null && records.remove(villagerId) != null) {
            setDirty();
        }
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        return save(root);
    }

    public CompoundTag save(CompoundTag root) {
        long gameTime = WorldClock.gameTime(server);
        ListTag list = new ListTag();
        for (Map.Entry<UUID, EmotionRecord> entry : new TreeMap<>(records).entrySet()) {
            if (entry.getValue().isEmptyAt(gameTime)) {
                continue;
            }
            CompoundTag row = new CompoundTag();
            row.putUUID("villager", entry.getKey());
            row.put("emotions", entry.getValue().save(gameTime));
            list.add(row);
        }
        root.put("villagers", list);
        return root;
    }

    private static EmotionSavedData load(MinecraftServer server, CompoundTag root) {
        EmotionSavedData data = new EmotionSavedData(server);
        if (root != null && root.contains("villagers", Tag.TAG_LIST)) {
            ListTag list = root.getList("villagers", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size() && data.records.size() < MAX_VILLAGERS; i++) {
                CompoundTag row = list.getCompound(i);
                if (row.hasUUID("villager") && row.contains("emotions", Tag.TAG_COMPOUND)) {
                    data.records.put(row.getUUID("villager"), EmotionRecord.load(row.getCompound("emotions")));
                }
            }
        }
        return data;
    }
}
