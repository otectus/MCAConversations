package dev.otectus.mcaconversations.api.v1.event;

import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Immutable provenance-stamped social event payload.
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
        Map<String, String> payload) {

    public SocialEventView {
        primaryActorId = primaryActorId == null ? Optional.empty() : primaryActorId;
        secondaryActorId = secondaryActorId == null ? Optional.empty() : secondaryActorId;
        participants = participants == null ? Set.of() : Set.copyOf(participants);
        settlementId = settlementId == null ? Optional.empty() : settlementId;
        correlationId = correlationId == null ? Optional.empty() : correlationId;
        visibility = visibility == null ? SocialEventVisibility.PARTICIPANTS_ONLY : visibility;
        payload = payload == null ? Map.of() : Map.copyOf(payload);
    }
}
