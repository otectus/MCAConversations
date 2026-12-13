package dev.otectus.mcaconversations.api.v1.model;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;
import java.util.UUID;

/**
 * Immutable provenance-backed personal memory view.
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
        Optional<ResourceLocation> externalReference) {

    public MemoryView {
        otherParticipantId = otherParticipantId == null ? Optional.empty() : otherParticipantId;
        dimension = dimension == null ? Optional.empty() : dimension;
        location = location == null ? Optional.empty() : location;
        provenance = provenance == null ? "" : provenance;
        topicOrTag = topicOrTag == null ? "" : topicOrTag;
        externalReference = externalReference == null ? Optional.empty() : externalReference;
    }
}
