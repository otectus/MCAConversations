package dev.otectus.mcaconversations.api.v1.model;

import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Immutable record of provenance-tracked information held by an NPC or settlement, preserving
 * immutable {@code (originEventId, originWitnessId)} origin keys and visibility-scoped summaries.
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
        Map<String, String> attributes,
        VisibilityScope visibilityScope,
        String originEventId,
        Optional<UUID> originWitnessId,
        int routeHops,
        Optional<UUID> supersededByCorrectionId,
        Map<String, String> publicSummary) {

    public InformationView {
        immediateSourceId = immediateSourceId == null ? Optional.empty() : immediateSourceId;
        involvedIds = involvedIds == null ? Set.of() : Set.copyOf(involvedIds);
        settlementId = settlementId == null ? Optional.empty() : settlementId;
        attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
        visibilityScope = visibilityScope == null
                ? (privateRecord ? VisibilityScope.PARTICIPANTS_ONLY : VisibilityScope.LOCAL_WITNESSES)
                : visibilityScope;
        originEventId = originEventId == null || originEventId.isBlank()
                ? (infoId != null ? infoId.toString() : "unknown")
                : originEventId.trim();
        originWitnessId = originWitnessId == null ? immediateSourceId : originWitnessId;
        routeHops = Math.max(0, routeHops);
        supersededByCorrectionId = supersededByCorrectionId == null ? Optional.empty() : supersededByCorrectionId;
        publicSummary = publicSummary == null ? Map.of() : Map.copyOf(publicSummary);
    }

    /** Backwards-compatible 12-argument constructor. */
    public InformationView(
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
        this(
                infoId,
                epistemicLevel,
                originMod,
                immediateSourceId,
                involvedIds,
                settlementId,
                reliability,
                createdGameDay,
                expiresGameDay,
                privateRecord,
                claimKey,
                attributes,
                privateRecord ? VisibilityScope.PARTICIPANTS_ONLY : VisibilityScope.LOCAL_WITNESSES,
                attributes != null && attributes.containsKey("origin_event_id")
                        ? attributes.get("origin_event_id")
                        : (infoId != null ? infoId.toString() : "unknown"),
                immediateSourceId,
                0,
                Optional.empty(),
                Map.of());
    }
}
