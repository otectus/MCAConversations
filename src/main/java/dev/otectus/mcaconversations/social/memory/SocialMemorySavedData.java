package dev.otectus.mcaconversations.social.memory;

import dev.otectus.mcaconversations.api.v1.model.MemoryTier;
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
 * World-global storage for provenance-backed personal memories and deceased villager memorials
 * ({@code data/mcaconversations_social_memory.dat}).
 */
public final class SocialMemorySavedData extends SavedData {

    private static final String DATA_NAME = "mcaconversations_social_memory";
    public static final int MAX_VILLAGERS = 4096;
    public static final int MAX_MEMORIALS = 2048;

    private final Map<UUID, List<SocialMemoryRecord>> byVillager = new LinkedHashMap<>();
    private final Map<UUID, List<SocialMemoryRecord>> deceasedMemorials = new LinkedHashMap<>();

    private SocialMemorySavedData() {
    }

    public static SocialMemorySavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(
                        SocialMemorySavedData::new,
                        (tag, registries) -> load(tag),
                        null),
                DATA_NAME);
    }

    public List<SocialMemoryRecord> rawMemories(UUID villagerId) {
        List<SocialMemoryRecord> list = byVillager.get(villagerId);
        return list == null ? List.of() : List.copyOf(list);
    }

    public List<SocialMemoryRecord> memorialsFor(UUID deceasedId) {
        List<SocialMemoryRecord> list = deceasedMemorials.get(deceasedId);
        return list == null ? List.of() : List.copyOf(list);
    }

    public void putOrConsolidate(SocialMemoryRecord incoming) {
        if (incoming == null || incoming.ownerVillagerId() == null) {
            return;
        }
        if (!byVillager.containsKey(incoming.ownerVillagerId()) && byVillager.size() >= MAX_VILLAGERS) {
            var oldest = byVillager.keySet().iterator();
            if (oldest.hasNext()) {
                oldest.next();
                oldest.remove();
            }
        }
        List<SocialMemoryRecord> list = byVillager.computeIfAbsent(incoming.ownerVillagerId(), k -> new ArrayList<>());
        boolean merged = false;
        if (incoming.tier() != MemoryTier.LONG_TERM) {
            for (int i = 0; i < list.size(); i++) {
                SocialMemoryRecord existing = list.get(i);
                if (existing.tier() != MemoryTier.LONG_TERM && existing.matchesDedupeKey(
                        incoming.otherParticipantId(), incoming.category(), incoming.topicOrTag())) {
                    list.set(i, existing.consolidatedWith(
                            incoming.recordedGameDay(),
                            incoming.emotionalSignificance(),
                            incoming.relationshipRelevance()));
                    merged = true;
                    break;
                }
            }
        } else {
            for (int i = 0; i < list.size(); i++) {
                SocialMemoryRecord existing = list.get(i);
                if (existing.memoryId().equals(incoming.memoryId())) {
                    list.set(i, incoming);
                    merged = true;
                    break;
                }
            }
        }
        if (!merged) {
            list.add(incoming);
        }
        enforceCaps(list, incoming.otherParticipantId());
        setDirty();
    }

    public void archiveMemorialAndRemoveVillager(UUID villagerId) {
        if (villagerId == null) {
            return;
        }
        List<SocialMemoryRecord> removed = byVillager.remove(villagerId);
        if (removed == null) {
            return;
        }
        List<SocialMemoryRecord> longTerm = removed.stream()
                .filter(m -> m.tier() == MemoryTier.LONG_TERM || m.emotionalSignificance() >= 0.60F)
                .sorted(Comparator.comparingDouble(SocialMemoryRecord::emotionalSignificance).reversed())
                .limit(12)
                .toList();
        if (!longTerm.isEmpty()) {
            if (!deceasedMemorials.containsKey(villagerId) && deceasedMemorials.size() >= MAX_MEMORIALS) {
                var oldest = deceasedMemorials.keySet().iterator();
                if (oldest.hasNext()) {
                    oldest.next();
                    oldest.remove();
                }
            }
            deceasedMemorials.put(villagerId, new ArrayList<>(longTerm));
        }
        setDirty();
    }

    public int pruneExpired(long today) {
        int removedTotal = 0;
        var it = byVillager.entrySet().iterator();
        while (it.hasNext()) {
            List<SocialMemoryRecord> list = it.next().getValue();
            int before = list.size();
            list.removeIf(rec -> isExpired(rec, today));
            removedTotal += before - list.size();
            if (list.isEmpty()) {
                it.remove();
            }
        }
        if (removedTotal > 0) {
            setDirty();
        }
        return removedTotal;
    }

    private static boolean isExpired(SocialMemoryRecord rec, long today) {
        long age = Math.max(0L, today - rec.recordedGameDay());
        return switch (rec.tier()) {
            case SHORT_TERM -> age > 14L;
            case RECURRING -> age > 60L;
            case LONG_TERM -> false; // Significant long-term memories persist years of in-game time
        };
    }

    private static void enforceCaps(List<SocialMemoryRecord> list, Optional<UUID> otherParticipantId) {
        UUID other = otherParticipantId.orElse(null);
        // Cap short-term and recurring memories per pair
        if (other != null) {
            trimTierForPair(list, other, MemoryTier.SHORT_TERM, SocialBudgets.MAX_SHORT_TERM_MEMORIES_PER_PAIR);
            trimTierForPair(list, other, MemoryTier.RECURRING, SocialBudgets.MAX_RECURRING_MEMORIES_PER_PAIR);
        }
        // Cap long-term memories per villager (evict lowest significance/oldest)
        List<SocialMemoryRecord> longTerm = list.stream()
                .filter(r -> r.tier() == MemoryTier.LONG_TERM)
                .sorted(Comparator.comparingDouble(SocialMemoryRecord::emotionalSignificance)
                        .thenComparingLong(SocialMemoryRecord::recordedGameDay))
                .toList();
        if (longTerm.size() > SocialBudgets.MAX_LONG_TERM_MEMORIES_PER_VILLAGER) {
            int toDrop = longTerm.size() - SocialBudgets.MAX_LONG_TERM_MEMORIES_PER_VILLAGER;
            for (int i = 0; i < toDrop; i++) {
                SocialMemoryRecord victim = longTerm.get(i);
                list.remove(victim);
            }
        }
    }

    private static void trimTierForPair(List<SocialMemoryRecord> list, UUID other, MemoryTier tier, int max) {
        List<SocialMemoryRecord> matches = list.stream()
                .filter(r -> r.tier() == tier && r.otherParticipantId().filter(other::equals).isPresent())
                .sorted(Comparator.comparingLong(SocialMemoryRecord::recordedGameDay)
                        .thenComparingDouble(SocialMemoryRecord::emotionalSignificance))
                .toList();
        if (matches.size() > max) {
            int drop = matches.size() - max;
            for (int i = 0; i < drop; i++) {
                list.remove(matches.get(i));
            }
        }
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        return save(root);
    }

    public CompoundTag save(CompoundTag root) {
        ListTag villagers = new ListTag();
        for (Map.Entry<UUID, List<SocialMemoryRecord>> entry : new TreeMap<>(byVillager).entrySet()) {
            if (entry.getValue().isEmpty()) {
                continue;
            }
            CompoundTag vTag = new CompoundTag();
            vTag.putUUID("villager", entry.getKey());
            ListTag mems = new ListTag();
            for (SocialMemoryRecord rec : entry.getValue()) {
                mems.add(rec.save());
            }
            vTag.put("memories", mems);
            villagers.add(vTag);
        }
        root.put("villagers", villagers);

        ListTag memorials = new ListTag();
        for (Map.Entry<UUID, List<SocialMemoryRecord>> entry : new TreeMap<>(deceasedMemorials).entrySet()) {
            if (entry.getValue().isEmpty()) {
                continue;
            }
            CompoundTag mTag = new CompoundTag();
            mTag.putUUID("deceased", entry.getKey());
            ListTag mems = new ListTag();
            for (SocialMemoryRecord rec : entry.getValue()) {
                mems.add(rec.save());
            }
            mTag.put("memories", mems);
            memorials.add(mTag);
        }
        root.put("memorials", memorials);
        return root;
    }

    public static SocialMemorySavedData load(CompoundTag root) {
        SocialMemorySavedData data = new SocialMemorySavedData();
        if (root == null) {
            return data;
        }
        if (root.contains("villagers", Tag.TAG_LIST)) {
            ListTag villagers = root.getList("villagers", Tag.TAG_COMPOUND);
            for (int i = 0; i < villagers.size() && data.byVillager.size() < MAX_VILLAGERS; i++) {
                CompoundTag vTag = villagers.getCompound(i);
                if (!vTag.hasUUID("villager") || !vTag.contains("memories", Tag.TAG_LIST)) {
                    continue;
                }
                List<SocialMemoryRecord> mems = new ArrayList<>();
                ListTag raw = vTag.getList("memories", Tag.TAG_COMPOUND);
                for (int j = 0; j < raw.size(); j++) {
                    SocialMemoryRecord rec = SocialMemoryRecord.load(raw.getCompound(j));
                    if (rec != null) {
                        mems.add(rec);
                    }
                }
                if (!mems.isEmpty()) {
                    data.byVillager.put(vTag.getUUID("villager"), mems);
                }
            }
        }
        if (root.contains("memorials", Tag.TAG_LIST)) {
            ListTag memorials = root.getList("memorials", Tag.TAG_COMPOUND);
            for (int i = 0; i < memorials.size() && data.deceasedMemorials.size() < MAX_MEMORIALS; i++) {
                CompoundTag mTag = memorials.getCompound(i);
                if (!mTag.hasUUID("deceased") || !mTag.contains("memories", Tag.TAG_LIST)) {
                    continue;
                }
                List<SocialMemoryRecord> mems = new ArrayList<>();
                ListTag raw = mTag.getList("memories", Tag.TAG_COMPOUND);
                for (int j = 0; j < raw.size(); j++) {
                    SocialMemoryRecord rec = SocialMemoryRecord.load(raw.getCompound(j));
                    if (rec != null) {
                        mems.add(rec);
                    }
                }
                if (!mems.isEmpty()) {
                    data.deceasedMemorials.put(mTag.getUUID("deceased"), mems);
                }
            }
        }
        return data;
    }
}
