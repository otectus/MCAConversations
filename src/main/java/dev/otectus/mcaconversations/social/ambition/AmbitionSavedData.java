package dev.otectus.mcaconversations.social.ambition;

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
 * Bounded per-world storage for active NPC personal ambitions ({@code data/mcaconversations_ambitions.dat}).
 */
public final class AmbitionSavedData extends SavedData {

    private static final String DATA_NAME = "mcaconversations_ambitions";
    public static final int MAX_VILLAGERS = 4096;

    private final Map<UUID, AmbitionRecord> byVillager = new LinkedHashMap<>();

    private AmbitionSavedData() {
    }

    public static AmbitionSavedData createEmptyForTest() {
        return new AmbitionSavedData();
    }

    public static AmbitionSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(
                        AmbitionSavedData::new,
                        (tag, registries) -> load(tag),
                        null),
                DATA_NAME);
    }

    public Optional<AmbitionRecord> peek(UUID villagerId) {
        return villagerId == null ? Optional.empty() : Optional.ofNullable(byVillager.get(villagerId));
    }

    public void put(UUID villagerId, AmbitionRecord record) {
        if (villagerId == null || record == null) {
            return;
        }
        if (!byVillager.containsKey(villagerId) && byVillager.size() >= MAX_VILLAGERS) {
            var it = byVillager.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        byVillager.put(villagerId, record);
        setDirty();
    }

    public void removeVillager(UUID villagerId) {
        if (villagerId != null && byVillager.remove(villagerId) != null) {
            setDirty();
        }
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        return save(root);
    }

    public CompoundTag save(CompoundTag root) {
        ListTag list = new ListTag();
        for (Map.Entry<UUID, AmbitionRecord> entry : new TreeMap<>(byVillager).entrySet()) {
            CompoundTag row = new CompoundTag();
            row.putUUID("villager", entry.getKey());
            row.put("ambition", entry.getValue().save());
            list.add(row);
        }
        root.put("villagers", list);
        return root;
    }

    public static AmbitionSavedData load(CompoundTag root) {
        AmbitionSavedData data = new AmbitionSavedData();
        if (root != null && root.contains("villagers", Tag.TAG_LIST)) {
            ListTag list = root.getList("villagers", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size() && data.byVillager.size() < MAX_VILLAGERS; i++) {
                CompoundTag row = list.getCompound(i);
                if (row.hasUUID("villager") && row.contains("ambition", Tag.TAG_COMPOUND)) {
                    AmbitionRecord rec = AmbitionRecord.load(row.getCompound("ambition"));
                    if (rec != null) {
                        data.byVillager.put(row.getUUID("villager"), rec);
                    }
                }
            }
        }
        return data;
    }
}
