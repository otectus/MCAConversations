package dev.otectus.mcaconversations.social.relationship;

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
 * Bounded per-world storage for multidimensional villager-player relationships
 * ({@code data/mcaconversations_relationships_v2.dat}). Dirty only on mutation.
 */
public final class RelationshipSavedData extends SavedData {

    private static final String DATA_NAME = "mcaconversations_relationships_v2";
    private final Map<UUID, Map<UUID, RelationshipRecord>> byVillager = new LinkedHashMap<>();

    private RelationshipSavedData() {
    }

    public static RelationshipSavedData createEmptyForTest() {
        return new RelationshipSavedData();
    }

    public static RelationshipSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(
                        RelationshipSavedData::new,
                        (tag, registries) -> load(tag),
                        null),
                DATA_NAME);
    }

    public Optional<RelationshipRecord> peek(UUID villagerId, UUID playerId) {
        if (villagerId == null || playerId == null) {
            return Optional.empty();
        }
        Map<UUID, RelationshipRecord> pairs = byVillager.get(villagerId);
        return pairs == null ? Optional.empty() : Optional.ofNullable(pairs.get(playerId));
    }

    public RelationshipRecord getOrCreate(UUID villagerId, UUID playerId) {
        if (villagerId == null || playerId == null) {
            return new RelationshipRecord();
        }
        Map<UUID, RelationshipRecord> pairs = byVillager.computeIfAbsent(villagerId, k -> new LinkedHashMap<>());
        RelationshipRecord existing = pairs.get(playerId);
        if (existing != null) {
            return existing;
        }
        RelationshipRecord created = new RelationshipRecord();
        pairs.put(playerId, created);
        setDirty();
        return created;
    }

    public java.util.Set<String> recentDialogue(UUID actor, UUID player, long today) {
        RelationshipRecord pair = peek(actor, player).orElse(null);
        if (pair == null) return java.util.Set.of();
        if (pair.expireDialogue(today)) setDirty();
        return pair.recentDialogue();
    }

    public boolean claimDialogue(UUID actor, UUID player, String topic, long today, int days) {
        RelationshipRecord pair = getOrCreate(actor, player);
        if (!pair.claimDialogue(topic, today, days)) return false;
        setDirty();
        return true;
    }

    public void expireDialogue(long today) {
        for (var pairs : byVillager.values()) {
            for (var pair : pairs.values()) if (pair.expireDialogue(today)) setDirty();
        }
    }

    public void markModified() {
        setDirty();
    }

    public void removeVillager(UUID villagerId) {
        if (villagerId != null && byVillager.remove(villagerId) != null) {
            setDirty();
        }
    }

    public Map<UUID, RelationshipRecord> pairsForVillager(UUID villagerId) {
        Map<UUID, RelationshipRecord> map = byVillager.get(villagerId);
        return map == null ? Map.of() : Map.copyOf(map);
    }

    /** Returns every villager UUID that has a persisted relationship record with {@code playerId}. */
    public java.util.Set<UUID> villagerIdsForPlayer(UUID playerId) {
        if (playerId == null) {
            return java.util.Set.of();
        }
        java.util.Set<UUID> out = new java.util.LinkedHashSet<>();
        for (Map.Entry<UUID, Map<UUID, RelationshipRecord>> e : byVillager.entrySet()) {
            if (e.getValue().containsKey(playerId)) {
                out.add(e.getKey());
            }
        }
        return java.util.Set.copyOf(out);
    }

    public int villagerCount() {
        return byVillager.size();
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        return save(root);
    }

    public CompoundTag save(CompoundTag root) {
        ListTag villagers = new ListTag();
        for (Map.Entry<UUID, Map<UUID, RelationshipRecord>> vEntry : new TreeMap<>(byVillager).entrySet()) {
            CompoundTag vTag = new CompoundTag();
            vTag.putUUID("villager", vEntry.getKey());
            ListTag pairList = new ListTag();
            for (Map.Entry<UUID, RelationshipRecord> pEntry : new TreeMap<>(vEntry.getValue()).entrySet()) {
                CompoundTag pTag = new CompoundTag();
                pTag.putUUID("player", pEntry.getKey());
                pTag.put("record", pEntry.getValue().save());
                pairList.add(pTag);
            }
            vTag.put("pairs", pairList);
            villagers.add(vTag);
        }
        root.put("villagers", villagers);
        return root;
    }

    public static RelationshipSavedData load(CompoundTag root) {
        RelationshipSavedData data = new RelationshipSavedData();
        if (root != null && root.contains("villagers", Tag.TAG_LIST)) {
            ListTag villagers = root.getList("villagers", Tag.TAG_COMPOUND);
            for (int i = 0; i < villagers.size(); i++) {
                CompoundTag vTag = villagers.getCompound(i);
                if (!vTag.hasUUID("villager") || !vTag.contains("pairs", Tag.TAG_LIST)) {
                    continue;
                }
                UUID villagerId = vTag.getUUID("villager");
                Map<UUID, RelationshipRecord> pairs = new LinkedHashMap<>();
                ListTag pairList = vTag.getList("pairs", Tag.TAG_COMPOUND);
                for (int j = 0; j < pairList.size(); j++) {
                    CompoundTag pTag = pairList.getCompound(j);
                    if (pTag.hasUUID("player") && pTag.contains("record", Tag.TAG_COMPOUND)) {
                        pairs.put(pTag.getUUID("player"), RelationshipRecord.load(pTag.getCompound("record")));
                    }
                }
                if (!pairs.isEmpty()) {
                    data.byVillager.put(villagerId, pairs);
                }
            }
        }
        return data;
    }
}
