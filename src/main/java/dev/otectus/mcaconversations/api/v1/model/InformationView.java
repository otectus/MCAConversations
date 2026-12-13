package dev.otectus.mcaconversations.api.v1.model;

import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Immutable record of provenance-tracked information held by an NPC or settlement.
 */
public record InformationView(
        UUID infoId,
        EpistemicLevel epistemicLevel,
        ResourceLocation originMod,
        Optional<UUID> immediateSourceId,
        Set<UUID> involvedIds,
        Optional<Integer> settlementId,
        float reliability,
        long createdGameDay,
        long expiresGameDay,
        boolean privateRecord,
        ResourceLocation claimKey,
        Map<String, String> attributes) {

    public InformationView {
        immediateSourceId = immediateSourceId == null ? Optional.empty() : immediateSourceId;
        involvedIds = involvedIds == null ? Set.of() : Set.copyOf(involvedIds);
        settlementId = settlementId == null ? Optional.empty() : settlementId;
        attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
    }
}
