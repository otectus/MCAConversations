package dev.otectus.mcaconversations.social.memory;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.api.v1.model.MemoryArchetype;
import dev.otectus.mcaconversations.api.v1.model.MemoryTier;
import dev.otectus.mcaconversations.api.v1.model.PromiseState;
import dev.otectus.mcaconversations.api.v1.model.PublicRecordRef;
import dev.otectus.mcaconversations.social.budget.SocialBudgets;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * World-global storage for provenance-backed personal memories across all 5 Runecraft archetypes
 * ({@link MemoryArchetype}) and deceased villager memorials ({@code data/mcaconversations_social_memory.dat}).
 */
public final class SocialMemorySavedData extends SavedData {

    private static final String DATA_NAME = "mcaconversations_social_memory";
    public static final int SCHEMA_VERSION = 200;
    public static final int MAX_VILLAGERS = 4096;
    public static final int MAX_MEMORIALS = 2048;
    public static final float IMPRESSION_PRUNE_WEIGHT = 0.05F;
    public static final double IMPRESSION_HALF_LIFE_DAYS = 7.0D;

    private final Map<UUID, List<SocialMemoryRecord>> byVillager = new LinkedHashMap<>();
    private final Map<UUID, List<SocialMemoryRecord>> deceasedMemorials = new LinkedHashMap<>();

    private SocialMemorySavedData() {
    }

    public static SocialMemorySavedData createEmptyForTest() {
        return new SocialMemorySavedData();
    }

    public static SocialMemorySavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(
                        SocialMemorySavedData::new,
                        (tag, registries) -> load(tag),
                        null),
                DATA_NAME);
    }

    public List<UUID> villagerIds() {
        return List.copyOf(byVillager.keySet());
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

        if (incoming.archetype() == MemoryArchetype.SECONDHAND && incoming.originEventId().isPresent()) {
            String eventId = incoming.originEventId().get();
            UUID witnessId = incoming.originWitnessId().orElse(null);
            for (int i = 0; i < list.size(); i++) {
                SocialMemoryRecord existing = list.get(i);
                if (existing.archetype() == MemoryArchetype.SECONDHAND && existing.matchesOrigin(eventId, witnessId)) {
                    // Single-origin deduplication: update only if newer or amended, never append a second copy.
                    if (incoming.supersededByCorrectionId().isPresent()
                            || incoming.routeHops() < existing.routeHops()) {
                        list.set(i, incoming);
                    }
                    merged = true;
                    break;
                }
            }
        } else if (incoming.archetype() == MemoryArchetype.PUBLIC_REF && incoming.publicRecordRef().isPresent()) {
            PublicRecordRef ref = incoming.publicRecordRef().get();
            for (int i = 0; i < list.size(); i++) {
                SocialMemoryRecord existing = list.get(i);
                if (existing.archetype() == MemoryArchetype.PUBLIC_REF && existing.publicRecordRef().isPresent()) {
                    PublicRecordRef exRef = existing.publicRecordRef().get();
                    if (exRef.domainOwner().equals(ref.domainOwner()) && exRef.recordId().equals(ref.recordId())) {
                        list.set(i, incoming);
                        merged = true;
                        break;
                    }
                }
            }
        } else if (incoming.archetype() == MemoryArchetype.IMPRESSION && incoming.tier() != MemoryTier.LONG_TERM) {
            for (int i = 0; i < list.size(); i++) {
                SocialMemoryRecord existing = list.get(i);
                if (existing.tier() != MemoryTier.LONG_TERM
                        && (existing.matchesImpressionKey(
                                incoming.otherParticipantId(), incoming.topicOrTag(), incoming.valenceTag())
                        || existing.matchesDedupeKey(
                                incoming.otherParticipantId(), incoming.category(), incoming.topicOrTag()))) {
                    list.set(i, existing.consolidatedWith(
                            incoming.recordedGameDay(),
                            incoming.emotionalSignificance(),
                            incoming.relationshipRelevance()));
                    merged = true;
                    break;
                }
            }
        } else if (incoming.archetype() == MemoryArchetype.PROMISE) {
            for (int i = 0; i < list.size(); i++) {
                SocialMemoryRecord existing = list.get(i);
                if (existing.memoryId().equals(incoming.memoryId())
                        || (existing.archetype() == MemoryArchetype.PROMISE
                                && existing.promiseState().filter(s -> s == PromiseState.ACTIVE).isPresent()
                                && existing.matchesDedupeKey(
                                        incoming.otherParticipantId(), incoming.category(), incoming.topicOrTag()))) {
                    list.set(i, incoming);
                    merged = true;
                    break;
                }
            }
        } else if (incoming.tier() != MemoryTier.LONG_TERM) {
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

    public int supersedeByOrigin(
            Collection<UUID> targetVillagerIds,
            String originEventId,
            UUID correctionId,
            long amendedDay) {
        if (originEventId == null || originEventId.isBlank() || correctionId == null) {
            return 0;
        }
        String normOrigin = originEventId.trim();
        int updated = 0;
        Iterable<UUID> targets = targetVillagerIds == null ? List.copyOf(byVillager.keySet()) : targetVillagerIds;
        for (UUID villagerId : targets) {
            List<SocialMemoryRecord> list = byVillager.get(villagerId);
            if (list == null) {
                continue;
            }
            for (int i = 0; i < list.size(); i++) {
                SocialMemoryRecord rec = list.get(i);
                if (rec.originEventId().filter(normOrigin::equals).isPresent()
                        && rec.supersededByCorrectionId().isEmpty()) {
                    if (rec.archetype() == MemoryArchetype.PUBLIC_REF && rec.publicRecordRef().isPresent()) {
                        list.set(i, rec.withUpdatedPublicRefRevision(rec.publicRecordRef().get().lastKnownRevision() + 1, amendedDay)
                                .withSupersededBy(correctionId, amendedDay));
                    } else {
                        list.set(i, rec.withSupersededBy(correctionId, amendedDay));
                    }
                    updated++;
                }
            }
        }
        if (updated > 0) {
            setDirty();
        }
        return updated;
    }

    public boolean updatePromiseState(
            UUID villagerId,
            UUID promiseId,
            PromiseState nextState,
            String resolutionNote,
            long day) {
        List<SocialMemoryRecord> list = byVillager.get(villagerId);
        if (list == null || promiseId == null || nextState == null) {
            return false;
        }
        for (int i = 0; i < list.size(); i++) {
            SocialMemoryRecord rec = list.get(i);
            if (rec.memoryId().equals(promiseId) && rec.archetype() == MemoryArchetype.PROMISE) {
                list.set(i, rec.withPromiseResolution(nextState, resolutionNote, day));
                setDirty();
                return true;
            }
        }
        return false;
    }

    public void archiveMemorialAndRemoveVillager(UUID villagerId) {
        if (villagerId == null) {
            return;
        }
        List<SocialMemoryRecord> removed = byVillager.remove(villagerId);
        if (removed == null) {
            return;
        }
        List<SocialMemoryRecord> significant = removed.stream()
                .filter(m -> m.archetype() == MemoryArchetype.TURNING_POINT
                        || m.tier() == MemoryTier.LONG_TERM
                        || m.emotionalSignificance() >= 0.60F)
                .sorted(Comparator.comparingDouble(SocialMemoryRecord::emotionalSignificance).reversed())
                .limit(SocialBudgets.MAX_TURNING_POINTS_PER_PAIR)
                .toList();
        if (!significant.isEmpty()) {
            if (!deceasedMemorials.containsKey(villagerId) && deceasedMemorials.size() >= MAX_MEMORIALS) {
                var oldest = deceasedMemorials.keySet().iterator();
                if (oldest.hasNext()) {
                    oldest.next();
                    oldest.remove();
                }
            }
            deceasedMemorials.put(villagerId, new ArrayList<>(significant));
        }
        setDirty();
    }

    public int pruneExpired(long today) {
        int removedTotal = 0;
        boolean mutated = false;
        double retentionMult = Math.max(0.25D, McaConversationsConfig.memoryRetentionMultiplier());
        var it = byVillager.entrySet().iterator();
        while (it.hasNext()) {
            List<SocialMemoryRecord> list = it.next().getValue();
            int before = list.size();
            for (int i = list.size() - 1; i >= 0; i--) {
                SocialMemoryRecord rec = list.get(i);
                if (rec.archetype() == MemoryArchetype.PROMISE
                        && rec.promiseState().filter(s -> s == PromiseState.ACTIVE).isPresent()
                        && rec.graceEndDay().isPresent()
                        && today > rec.graceEndDay().get()) {
                    list.set(i, rec.withPromiseResolution(
                            PromiseState.EXPIRED_CONDENSED, "expired_past_grace", today));
                    mutated = true;
                    continue;
                }
                if (rec.archetype() == MemoryArchetype.IMPRESSION && rec.tier() != MemoryTier.LONG_TERM) {
                    float w = rec.evaluateDecayedWeight(today, IMPRESSION_HALF_LIFE_DAYS * retentionMult);
                    if (w < IMPRESSION_PRUNE_WEIGHT || isLegacyTierExpired(rec, today, retentionMult)) {
                        list.remove(i);
                    } else if (Math.abs(w - rec.decayedWeight()) > 0.01F) {
                        list.set(i, rec.withDecayedWeight(w));
                        mutated = true;
                    }
                    continue;
                }
                if (isExpired(rec, today, retentionMult)) {
                    list.remove(i);
                }
            }
            removedTotal += before - list.size();
            if (list.isEmpty()) {
                it.remove();
            }
        }
        if (removedTotal > 0 || mutated) {
            setDirty();
        }
        return removedTotal;
    }

    /**
     * Purges only memories owned by {@code (villagerId, playerId)} whose {@code sourceMod} equals
     * {@code targetSource}, preserving all unrelated Conversations memories for that pair.
     */
    public int removePairMemoriesBySource(UUID villagerId, UUID playerId, net.minecraft.resources.ResourceLocation targetSource) {
        if (villagerId == null || playerId == null || targetSource == null) {
            return 0;
        }
        List<SocialMemoryRecord> list = byVillager.get(villagerId);
        if (list == null || list.isEmpty()) {
            return 0;
        }
        int before = list.size();
        list.removeIf(rec -> targetSource.equals(rec.sourceMod())
                && rec.otherParticipantId().map(playerId::equals).orElse(false));
        int removed = before - list.size();
        if (removed > 0) {
            if (list.isEmpty()) {
                byVillager.remove(villagerId);
            }
            setDirty();
        }
        return removed;
    }

    private static boolean isLegacyTierExpired(SocialMemoryRecord rec, long today, double retentionMult) {
        long age = Math.max(0L, today - rec.recordedGameDay());
        return switch (rec.tier()) {
            case SHORT_TERM -> age > Math.round(14L * retentionMult);
            case RECURRING -> age > Math.round(60L * retentionMult);
            case LONG_TERM -> false;
        };
    }

    private static boolean isExpired(SocialMemoryRecord rec, long today, double retentionMult) {
        long age = Math.max(0L, today - rec.recordedGameDay());
        return switch (rec.archetype()) {
            case TURNING_POINT -> false; // Permanent across world lifetime & memorials
            case PUBLIC_REF -> age > Math.round(90L * retentionMult);
            case SECONDHAND -> age > Math.round(45L * retentionMult)
                    || (rec.supersededByCorrectionId().isPresent() && age > 14L)
                    || rec.confidence() < 0.08F;
            case PROMISE -> rec.promiseState()
                    .filter(s -> s == PromiseState.EXPIRED_CONDENSED || s == PromiseState.FULFILLED || s == PromiseState.EXCUSED)
                    .isPresent() && age > Math.round(30L * retentionMult);
            case IMPRESSION -> isLegacyTierExpired(rec, today, retentionMult);
        };
    }

    private static void enforceCaps(List<SocialMemoryRecord> list, Optional<UUID> otherParticipantId) {
        UUID other = otherParticipantId.orElse(null);
        if (other != null) {
            trimTierForPair(list, other, MemoryTier.SHORT_TERM, SocialBudgets.MAX_SHORT_TERM_MEMORIES_PER_PAIR);
            trimTierForPair(list, other, MemoryTier.RECURRING, SocialBudgets.MAX_RECURRING_MEMORIES_PER_PAIR);
            // Bounded archive cap (16) for v200 explicit TURNING_POINT memories per (npcUuid, playerUuid) pair
            List<SocialMemoryRecord> turningPoints = list.stream()
                    .filter(r -> r.schemaVersion() >= SCHEMA_VERSION
                            && r.archetype() == MemoryArchetype.TURNING_POINT
                            && r.otherParticipantId().filter(other::equals).isPresent())
                    .sorted(Comparator.comparingDouble(SocialMemoryRecord::emotionalSignificance)
                            .thenComparingLong(SocialMemoryRecord::recordedGameDay))
                    .toList();
            if (turningPoints.size() > SocialBudgets.MAX_TURNING_POINTS_PER_PAIR) {
                int drop = turningPoints.size() - SocialBudgets.MAX_TURNING_POINTS_PER_PAIR;
                for (int i = 0; i < drop; i++) {
                    list.remove(turningPoints.get(i));
                }
            }
        }
        // Bounded ring buffer cap (24) for SECONDHAND accounts per NPC
        List<SocialMemoryRecord> secondhand = list.stream()
                .filter(r -> r.archetype() == MemoryArchetype.SECONDHAND)
                .sorted(Comparator.comparingLong(SocialMemoryRecord::recordedGameDay)
                        .thenComparingDouble(SocialMemoryRecord::confidence))
                .toList();
        if (secondhand.size() > SocialBudgets.MAX_SECONDHAND_BUFFER_PER_NPC) {
            int drop = secondhand.size() - SocialBudgets.MAX_SECONDHAND_BUFFER_PER_NPC;
            for (int i = 0; i < drop; i++) {
                list.remove(secondhand.get(i));
            }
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
                list.remove(longTerm.get(i));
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

    public int countSchemaVersionBelow(int targetVersion) {
        int count = 0;
        for (List<SocialMemoryRecord> mems : byVillager.values()) {
            for (SocialMemoryRecord rec : mems) {
                if (rec.schemaVersion() < targetVersion) {
                    count++;
                }
            }
        }
        return count;
    }

    public int migrateAllRecordsToV200() {
        int upgraded = 0;
        for (Map.Entry<UUID, List<SocialMemoryRecord>> entry : byVillager.entrySet()) {
            List<SocialMemoryRecord> list = entry.getValue();
            for (int i = 0; i < list.size(); i++) {
                SocialMemoryRecord rec = list.get(i);
                if (rec.schemaVersion() < SCHEMA_VERSION) {
                    String honestProv = rec.provenance().isBlank() ? "UNKNOWN_LEGACY" : rec.provenance();
                    Optional<String> honestOrigin = rec.originEventId().isPresent()
                            ? rec.originEventId() : Optional.of("UNKNOWN_LEGACY");
                    list.set(i, new SocialMemoryRecord(
                            rec.memoryId(), rec.ownerVillagerId(), rec.otherParticipantId(),
                            rec.dimension(), rec.location(), rec.recordedGameDay(), rec.category(),
                            rec.tier(), rec.emotionalSignificance(), rec.relationshipRelevance(),
                            honestProv, rec.sourceMod(), rec.topicOrTag(), rec.recurrenceCount(),
                            rec.privateToParticipants(), rec.externalReference(),
                            SCHEMA_VERSION, rec.archetype(), rec.visibilityScope(), rec.firstRecordedDay(),
                            honestOrigin, rec.originWitnessId(), rec.immediateSpeakerId(),
                            rec.routeHops(), rec.confidence(), rec.supersededByCorrectionId(),
                            rec.publicRecordRef(), rec.promiseState(), rec.dueWindowStart(),
                            rec.dueWindowEnd(), rec.graceEndDay(), rec.excuseOrResolution(),
                            rec.decayedWeight()));
                    upgraded++;
                }
            }
        }
        if (upgraded > 0) {
            setDirty();
        }
        return upgraded;
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        return save(root);
    }

    public CompoundTag save(CompoundTag root) {
        root.putInt("schema_version", SCHEMA_VERSION);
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
