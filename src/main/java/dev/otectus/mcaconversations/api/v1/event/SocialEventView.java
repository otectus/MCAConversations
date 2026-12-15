package dev.otectus.mcaconversations.api.v1.event;

import dev.otectus.mcaconversations.api.v1.model.VisibilityScope;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Immutable provenance-stamped social event payload with explicit {@link VisibilityScope} and
 * actor-stripped {@code publicSummary}.
 */
public record SocialEventView(
        UUID eventId,
        SocialEventType type,
        ResourceLocation sourceMod,
        Optional<UUID> primaryActorId,
        Optional<UUID> secondaryActorId,
        Set<UUID> participants,
        Optional<Integer> settlementId,
        long gameDay,
        long gameTime,
        Optional<UUID> correlationId,
        int hopDepth,
        SocialEventVisibility visibility,
        Map<String, String> payload,
        VisibilityScope visibilityScope,
        Map<String, String> publicSummary) {

    public SocialEventView {
        primaryActorId = primaryActorId == null ? Optional.empty() : primaryActorId;
        secondaryActorId = secondaryActorId == null ? Optional.empty() : secondaryActorId;
        participants = participants == null ? Set.of() : Set.copyOf(participants);
        settlementId = settlementId == null ? Optional.empty() : settlementId;
        correlationId = correlationId == null ? Optional.empty() : correlationId;
        visibility = visibility == null ? SocialEventVisibility.PARTICIPANTS_ONLY : visibility;
        payload = payload == null ? Map.of() : Map.copyOf(payload);
        visibilityScope = visibilityScope == null ? VisibilityScope.fromEventVisibility(visibility) : visibilityScope;
        publicSummary = publicSummary == null ? sanitizePublicSummary(payload) : Map.copyOf(publicSummary);
    }

    /** Backwards-compatible 13-argument constructor deriving visibilityScope and stripped publicSummary. */
    public SocialEventView(
            UUID eventId,
            SocialEventType type,
            ResourceLocation sourceMod,
            Optional<UUID> primaryActorId,
            Optional<UUID> secondaryActorId,
            Set<UUID> participants,
            Optional<Integer> settlementId,
            long gameDay,
            long gameTime,
            Optional<UUID> correlationId,
            int hopDepth,
            SocialEventVisibility visibility,
            Map<String, String> payload) {
        this(
                eventId,
                type,
                sourceMod,
                primaryActorId,
                secondaryActorId,
                participants,
                settlementId,
                gameDay,
                gameTime,
                correlationId,
                hopDepth,
                visibility,
                payload,
                VisibilityScope.fromEventVisibility(visibility),
                sanitizePublicSummary(payload));
    }

    /** Strips private actor UUID/name keys when producing a public summary payload. */
    public static Map<String, String> sanitizePublicSummary(Map<String, String> raw) {
        if (raw == null || raw.isEmpty()) {
            return Map.of();
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : raw.entrySet()) {
            String k = e.getKey();
            if (k == null) {
                continue;
            }
            String lower = k.toLowerCase(java.util.Locale.ROOT);
            if (lower.contains("actor") || lower.contains("player_uuid") || lower.contains("player_id")
                    || lower.contains("witness_id") || lower.contains("private")) {
                continue;
            }
            out.put(k, e.getValue());
        }
        return Map.copyOf(out);
    }
}
