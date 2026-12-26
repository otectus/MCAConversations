package dev.otectus.mcaconversations.social.network;

import dev.otectus.mcaconversations.api.v1.model.NpcRelationView;
import dev.otectus.mcaconversations.social.budget.SocialBudgets;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Sparse NPC-to-NPC social graph ({@code data/mcaconversations_social_network.dat}).
 * Strictly enforces soft/hard per-villager edge bounds to prevent O(N^2) growth.
 */
public final class SocialNetworkSavedData extends SavedData {

    private static final String DATA_NAME = "mcaconversations_social_network";
    public static final int MAX_VILLAGERS = 4096;

    private record EdgeKey(UUID a, UUID b) implements Comparable<EdgeKey> {
        static EdgeKey of(UUID u1, UUID u2) {
            return u1.compareTo(u2) <= 0 ? new EdgeKey(u1, u2) : new EdgeKey(u2, u1);
        }

        @Override
        public int compareTo(EdgeKey o) {
            int c = a.compareTo(o.a);
            return c != 0 ? c : b.compareTo(o.b);
        }
    }

    private final Map<EdgeKey, NpcRelationEdge> edges = new LinkedHashMap<>();
    private final Map<UUID, List<EdgeKey>> adjacency = new LinkedHashMap<>();

    private SocialNetworkSavedData() {
    }

    public static SocialNetworkSavedData createEmptyForTest() {
        return new SocialNetworkSavedData();
    }

    public static SocialNetworkSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(
                        SocialNetworkSavedData::new,
                        (tag, registries) -> load(tag),
                        null),
                DATA_NAME);
    }

    public Optional<NpcRelationEdge> peek(UUID u1, UUID u2) {
        if (u1 == null || u2 == null || u1.equals(u2)) {
            return Optional.empty();
        }
        return Optional.ofNullable(edges.get(EdgeKey.of(u1, u2)));
    }

    public NpcRelationEdge recordInteraction(
            UUID u1, UUID u2, String role,
            float famDelta, float trustDelta, float respectDelta, float rivalryDelta, float gratDelta,
            long day) {
        if (u1 == null || u2 == null || u1.equals(u2)) {
            return null;
        }
        EdgeKey key = EdgeKey.of(u1, u2);
        NpcRelationEdge existing = edges.get(key);
        if (existing == null) {
            ensureVillagerCapacity(key.a(), key.b());
            enforceHardDegreeCap(key.a(), SocialBudgets.MAX_NPC_NETWORK_EDGES_HARD);
            enforceHardDegreeCap(key.b(), SocialBudgets.MAX_NPC_NETWORK_EDGES_HARD);
            existing = new NpcRelationEdge(key.a(), key.b(), day);
            edges.put(key, existing);
            adjacency.computeIfAbsent(key.a(), k -> new ArrayList<>()).add(key);
            adjacency.computeIfAbsent(key.b(), k -> new ArrayList<>()).add(key);
        }
        existing.bump(role, famDelta, trustDelta, respectDelta, rivalryDelta, gratDelta, day);
        setDirty();
        return existing;
    }

    public List<NpcRelationView> relationsOf(UUID villagerId) {
        if (villagerId == null) {
            return List.of();
        }
        List<EdgeKey> keys = adjacency.get(villagerId);
        if (keys == null || keys.isEmpty()) {
            return List.of();
        }
        List<NpcRelationView> out = new ArrayList<>(keys.size());
        for (EdgeKey key : keys) {
            NpcRelationEdge edge = edges.get(key);
            if (edge != null) {
                out.add(edge.toApiView());
            }
        }
        out.sort(Comparator.comparingDouble(NpcRelationView::familiarity).reversed());
        return List.copyOf(out);
    }

    public int degreeOf(UUID villagerId) {
        List<EdgeKey> list = adjacency.get(villagerId);
        return list == null ? 0 : list.size();
    }

    public int totalEdgeCount() {
        return edges.size();
    }

    public void removeVillager(UUID villagerId) {
        if (villagerId == null) {
            return;
        }
        List<EdgeKey> keys = adjacency.remove(villagerId);
        if (keys == null || keys.isEmpty()) {
            return;
        }
        for (EdgeKey key : List.copyOf(keys)) {
            NpcRelationEdge removed = edges.remove(key);
            if (removed != null) {
                UUID other = removed.other(villagerId);
                List<EdgeKey> otherKeys = adjacency.get(other);
                if (otherKeys != null) {
                    otherKeys.remove(key);
                    if (otherKeys.isEmpty()) {
                        adjacency.remove(other);
                    }
                }
            }
        }
        setDirty();
    }

    public void markStaleDormant(long today, long dormantThresholdDays) {
        boolean changed = false;
        for (NpcRelationEdge edge : edges.values()) {
            if (!edge.dormant() && (today - edge.lastUpdatedDay()) >= dormantThresholdDays) {
                edge.setDormant(true);
                changed = true;
            }
        }
        if (changed) {
            setDirty();
        }
    }

    private void enforceHardDegreeCap(UUID villagerId, int hardCap) {
        List<EdgeKey> list = adjacency.get(villagerId);
        if (list == null || list.size() < hardCap) {
            return;
        }
        EdgeKey weakestKey = null;
        float lowestScore = Float.MAX_VALUE;
        for (EdgeKey key : list) {
            NpcRelationEdge edge = edges.get(key);
            float score = edge == null ? -1.0F : edge.significanceScore();
            if (score < lowestScore) {
                lowestScore = score;
                weakestKey = key;
            }
        }
        if (weakestKey != null) {
            NpcRelationEdge dropped = edges.remove(weakestKey);
            list.remove(weakestKey);
            if (dropped != null) {
                UUID other = dropped.other(villagerId);
                List<EdgeKey> otherList = adjacency.get(other);
                if (otherList != null) {
                    otherList.remove(weakestKey);
                    if (otherList.isEmpty()) {
                        adjacency.remove(other);
                    }
                }
            }
        }
    }

    private void ensureVillagerCapacity(UUID keepA, UUID keepB) {
        while (adjacency.size() >= MAX_VILLAGERS) {
            UUID victim = null;
            for (UUID id : adjacency.keySet()) {
                if (!id.equals(keepA) && !id.equals(keepB)) {
                    victim = id;
                    break;
                }
            }
            if (victim == null) {
                return;
            }
            removeVillager(victim);
        }
    }

    public NpcRelationEdge getOrCreateEdge(UUID u1, UUID u2, long day) {
        EdgeKey key = EdgeKey.of(u1, u2);
        NpcRelationEdge existing = edges.get(key);
        if (existing == null) {
            ensureVillagerCapacity(key.a(), key.b());
            enforceHardDegreeCap(key.a(), SocialBudgets.MAX_NPC_NETWORK_EDGES_HARD);
            enforceHardDegreeCap(key.b(), SocialBudgets.MAX_NPC_NETWORK_EDGES_HARD);
            existing = new NpcRelationEdge(key.a(), key.b(), day);
            edges.put(key, existing);
            adjacency.computeIfAbsent(key.a(), k -> new ArrayList<>()).add(key);
            adjacency.computeIfAbsent(key.b(), k -> new ArrayList<>()).add(key);
            setDirty();
        }
        return existing;
    }

    public int countSchemaVersionBelow(int targetVersion) {
        int count = 0;
        for (NpcRelationEdge edge : edges.values()) {
            if (edge.schemaVersion() < targetVersion) {
                count++;
            }
        }
        return count;
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        return save(root);
    }

    public CompoundTag save(CompoundTag root) {
        root.putInt("schema_version", NpcRelationEdge.SCHEMA_VERSION);
        ListTag list = new ListTag();
        for (Map.Entry<EdgeKey, NpcRelationEdge> entry : new TreeMap<>(edges).entrySet()) {
            list.add(entry.getValue().save());
        }
        root.put("edges", list);
        return root;
    }

    public static SocialNetworkSavedData load(CompoundTag root) {
        SocialNetworkSavedData data = new SocialNetworkSavedData();
        if (root != null && root.contains("edges", Tag.TAG_LIST)) {
            ListTag list = root.getList("edges", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                NpcRelationEdge edge = NpcRelationEdge.load(list.getCompound(i));
                if (edge != null) {
                    EdgeKey key = EdgeKey.of(edge.villagerA(), edge.villagerB());
                    if (data.edges.containsKey(key)) {
                        continue;
                    }
                    if (data.degreeOf(key.a()) >= SocialBudgets.MAX_NPC_NETWORK_EDGES_HARD
                            || data.degreeOf(key.b()) >= SocialBudgets.MAX_NPC_NETWORK_EDGES_HARD) {
                        continue;
                    }
                    data.edges.put(key, edge);
                    data.adjacency.computeIfAbsent(key.a(), k -> new ArrayList<>()).add(key);
                    data.adjacency.computeIfAbsent(key.b(), k -> new ArrayList<>()).add(key);
                }
            }
        }
        return data;
    }
}
