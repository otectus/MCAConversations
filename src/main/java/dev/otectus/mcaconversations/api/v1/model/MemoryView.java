package dev.otectus.mcaconversations.api.v1.model;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;
import java.util.UUID;

/**
 * Immutable provenance-backed personal memory view supporting the 5-tier Runecraft memory taxonomy.
 */
public record MemoryView(
        UUID memoryId,
        UUID ownerVillagerId,
        Optional<UUID> otherParticipantId,
        Optional<ResourceLocation> dimension,
        Optional<BlockPos> location,
        long recordedGameDay,
        MemoryCategory category,
        MemoryTier tier,
        float emotionalSignificance,
        float relationshipRelevance,
        String provenance,
        ResourceLocation sourceMod,
        String topicOrTag,
        int recurrenceCount,
        boolean privateToParticipants,
        Optional<ResourceLocation> externalReference,
        MemoryArchetype archetype,
        VisibilityScope visibilityScope,
        Optional<String> originEventId,
        Optional<UUID> originWitnessId,
        Optional<UUID> immediateSpeakerId,
        int routeHops,
        float confidence,
        Optional<UUID> supersededByCorrectionId,
        Optional<PublicRecordRef> publicRecordRef,
        Optional<PromiseState> promiseState,
        Optional<Long> dueWindowStart,
        Optional<Long> dueWindowEnd,
        Optional<Long> graceEndDay,
        Optional<String> excuseOrResolution,
        float decayedWeight) {

    public MemoryView {
        otherParticipantId = otherParticipantId == null ? Optional.empty() : otherParticipantId;
        dimension = dimension == null ? Optional.empty() : dimension;
        location = location == null ? Optional.empty() : location;
        provenance = provenance == null ? "" : provenance;
        topicOrTag = topicOrTag == null ? "" : topicOrTag;
        externalReference = externalReference == null ? Optional.empty() : externalReference;
        archetype = archetype == null ? MemoryArchetype.fromLegacy(tier, category) : archetype;
        visibilityScope = visibilityScope == null
                ? (privateToParticipants ? VisibilityScope.PARTICIPANTS_ONLY : VisibilityScope.LOCAL_WITNESSES)
                : visibilityScope;
        originEventId = originEventId == null ? Optional.empty() : originEventId;
        originWitnessId = originWitnessId == null ? Optional.empty() : originWitnessId;
        immediateSpeakerId = immediateSpeakerId == null ? Optional.empty() : immediateSpeakerId;
        routeHops = Math.max(0, routeHops);
        confidence = Math.max(0.0F, Math.min(1.0F, confidence));
        supersededByCorrectionId = supersededByCorrectionId == null ? Optional.empty() : supersededByCorrectionId;
        publicRecordRef = publicRecordRef == null ? Optional.empty() : publicRecordRef;
        promiseState = promiseState == null ? Optional.empty() : promiseState;
        dueWindowStart = dueWindowStart == null ? Optional.empty() : dueWindowStart;
        dueWindowEnd = dueWindowEnd == null ? Optional.empty() : dueWindowEnd;
        graceEndDay = graceEndDay == null ? Optional.empty() : graceEndDay;
        excuseOrResolution = excuseOrResolution == null ? Optional.empty() : excuseOrResolution;
        decayedWeight = Math.max(0.0F, Math.min(1.0F, decayedWeight));
    }

    /** Backwards-compatible 16-argument constructor mapping 3-tier fields onto 5-tier defaults. */
    public MemoryView(
            UUID memoryId,
            UUID ownerVillagerId,
            Optional<UUID> otherParticipantId,
            Optional<ResourceLocation> dimension,
            Optional<BlockPos> location,
            long recordedGameDay,
            MemoryCategory category,
            MemoryTier tier,
            float emotionalSignificance,
            float relationshipRelevance,
            String provenance,
            ResourceLocation sourceMod,
            String topicOrTag,
            int recurrenceCount,
            boolean privateToParticipants,
            Optional<ResourceLocation> externalReference) {
        this(
                memoryId,
                ownerVillagerId,
                otherParticipantId,
                dimension,
                location,
                recordedGameDay,
                category,
                tier,
                emotionalSignificance,
                relationshipRelevance,
                provenance,
                sourceMod,
                topicOrTag,
                recurrenceCount,
                privateToParticipants,
                externalReference,
                MemoryArchetype.fromLegacy(tier, category),
                privateToParticipants ? VisibilityScope.PARTICIPANTS_ONLY : VisibilityScope.LOCAL_WITNESSES,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                0,
                1.0F,
                Optional.empty(),
                Optional.empty(),
                category == MemoryCategory.PROMISE ? Optional.of(PromiseState.ACTIVE) : Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Math.max(0.1F, emotionalSignificance));
    }
}
