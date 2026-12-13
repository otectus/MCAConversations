package dev.otectus.mcaconversations.social.memory;

import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.api.v1.model.MemoryTier;
import dev.otectus.mcaconversations.api.v1.model.MemoryView;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Provenance-strict service for recording, consolidating, querying, and retaining personal memories.
 * Refuses fabricated or ungrounded claims lacking provenance or valid source identifiers.
 */
public final class SocialMemoryService {

    private SocialMemoryService() {
    }

    /** Records an authoritative internal experience after strict provenance validation. */
    public static Optional<MemoryView> recordVerified(
            ServerLevel level,
            UUID ownerVillagerId,
            Optional<UUID> otherParticipantId,
            Optional<BlockPos> location,
            MemoryCategory category,
            float emotionalSignificance,
            float relationshipRelevance,
            String provenance,
            ResourceLocation sourceMod,
            String topicOrTag,
            boolean privateToParticipants,
            Optional<ResourceLocation> externalReference) {
        if (level == null || level.getServer() == null) {
            return Optional.empty();
        }
        long today = WorldClock.gameDay(level.getServer());
        long nowTick = WorldClock.gameTime(level.getServer());
        MemoryTier tier = determineInitialTier(category, emotionalSignificance);
        SocialMemoryRecord candidate = new SocialMemoryRecord(
                UUID.randomUUID(),
                ownerVillagerId,
                otherParticipantId,
                Optional.ofNullable(level.dimension().location()),
                location,
                today,
                category,
                tier,
                emotionalSignificance,
                relationshipRelevance,
                provenance,
                sourceMod,
                topicOrTag,
                1,
                privateToParticipants,
                externalReference);
        if (!isValidProvenance(candidate)) {
            return Optional.empty();
        }
        SocialMemorySavedData.get(level.getServer()).putOrConsolidate(candidate);
        if (tier == MemoryTier.LONG_TERM) {
            Set<UUID> participants = otherParticipantId
                    .map(id -> Set.of(ownerVillagerId, id))
                    .orElse(Set.of(ownerVillagerId));
            SocialEventBus.emit(
                    SocialEventType.PERSONAL_MEMORY_RECORDED,
                    sourceMod,
                    Optional.of(ownerVillagerId),
                    otherParticipantId,
                    participants,
                    Optional.empty(),
                    today,
                    nowTick,
                    privateToParticipants ? SocialEventVisibility.PARTICIPANTS_ONLY : SocialEventVisibility.LOCAL_SETTLEMENT,
                    Map.of("category", category.name().toLowerCase(java.util.Locale.ROOT),
                            "provenance", provenance));
        }
        return Optional.of(candidate.toApiView());
    }

    /** External API entry point rejecting fabricated, unattributed, or blank-provenance memories. */
    public static boolean acceptExternal(ServerLevel level, MemoryView view) {
        if (level == null || level.getServer() == null || view == null) {
            return false;
        }
        MemoryTier tier = view.tier() != null ? view.tier()
                : determineInitialTier(view.category(), view.emotionalSignificance());
        SocialMemoryRecord rec = new SocialMemoryRecord(
                view.memoryId() == null ? UUID.randomUUID() : view.memoryId(),
                view.ownerVillagerId(),
                view.otherParticipantId(),
                view.dimension(),
                view.location(),
                view.recordedGameDay() > 0 ? view.recordedGameDay() : WorldClock.gameDay(level.getServer()),
                view.category(),
                tier,
                view.emotionalSignificance(),
                view.relationshipRelevance(),
                view.provenance(),
                view.sourceMod(),
                view.topicOrTag(),
                view.recurrenceCount(),
                view.privateToParticipants(),
                view.externalReference());
        if (!isValidProvenance(rec)) {
            return false;
        }
        SocialMemorySavedData.get(level.getServer()).putOrConsolidate(rec);
        return true;
    }

    public static List<MemoryView> query(MinecraftServer server, UUID villagerId,
                                         Optional<UUID> filterParticipantId, int limit) {
        if (server == null || villagerId == null || limit <= 0) {
            return List.of();
        }
        List<SocialMemoryRecord> raw = SocialMemorySavedData.get(server).rawMemories(villagerId);
        List<SocialMemoryRecord> memorials = SocialMemorySavedData.get(server).memorialsFor(villagerId);
        List<SocialMemoryRecord> combined = new ArrayList<>(raw.size() + memorials.size());
        combined.addAll(raw);
        if (combined.isEmpty() && !memorials.isEmpty()) {
            combined.addAll(memorials);
        }
        return combined.stream()
                .filter(rec -> filterParticipantId == null || filterParticipantId.isEmpty()
                        || rec.otherParticipantId().filter(filterParticipantId.get()::equals).isPresent()
                        || (!rec.privateToParticipants() && rec.otherParticipantId().isEmpty()))
                .sorted(Comparator.comparingInt((SocialMemoryRecord r) -> r.tier().ordinal()).reversed()
                        .thenComparingDouble(SocialMemoryRecord::emotionalSignificance).reversed()
                        .thenComparingLong(SocialMemoryRecord::recordedGameDay).reversed())
                .limit(limit)
                .map(SocialMemoryRecord::toApiView)
                .toList();
    }

    public static boolean isValidProvenance(SocialMemoryRecord rec) {
        if (rec == null || rec.memoryId() == null || rec.ownerVillagerId() == null
                || rec.category() == null || rec.tier() == null || rec.sourceMod() == null) {
            return false;
        }
        if (rec.provenance().isBlank() || "fabricated".equalsIgnoreCase(rec.provenance())) {
            return false;
        }
        if (rec.category() == MemoryCategory.SHARED_ACTIVITY && rec.otherParticipantId().isEmpty()) {
            return false;
        }
        if (rec.category() == MemoryCategory.QUEST_OUTCOME && rec.externalReference().isEmpty() && rec.topicOrTag().isEmpty()) {
            return false;
        }
        return true;
    }

    private static MemoryTier determineInitialTier(MemoryCategory category, float significance) {
        if (significance >= 0.70F) {
            return MemoryTier.LONG_TERM;
        }
        if (category == MemoryCategory.FAMILY_MILESTONE || category == MemoryCategory.BETRAYAL
                || category == MemoryCategory.APOLOGY || category == MemoryCategory.PERSONAL_ACHIEVEMENT) {
            return MemoryTier.LONG_TERM;
        }
        if (category == MemoryCategory.SHARED_ACTIVITY || category == MemoryCategory.ASSISTANCE
                || category == MemoryCategory.COMMISSION || category == MemoryCategory.QUEST_OUTCOME) {
            return significance >= 0.55F ? MemoryTier.LONG_TERM : MemoryTier.RECURRING;
        }
        return MemoryTier.SHORT_TERM;
    }
}
