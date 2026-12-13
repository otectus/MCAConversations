package dev.otectus.mcaconversations.api.v1.model;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Immutable view of a social invitation or appointment.
 */
public record InvitationView(
        UUID invitationId,
        UUID issuerVillagerId,
        Set<UUID> participantIds,
        String kind,
        String state,
        ResourceLocation topicOrActivityId,
        Optional<BlockPos> proposedLocation,
        Optional<String> settlementName,
        long issuedGameDay,
        Optional<Long> windowStartTick,
        Optional<Long> windowEndTick,
        boolean strictCommitment,
        Optional<String> noteKey) {

    public InvitationView {
        participantIds = participantIds == null ? Set.of() : Set.copyOf(participantIds);
        kind = kind == null ? "" : kind;
        state = state == null ? "" : state;
        proposedLocation = proposedLocation == null ? Optional.empty() : proposedLocation;
        settlementName = settlementName == null ? Optional.empty() : settlementName;
        windowStartTick = windowStartTick == null ? Optional.empty() : windowStartTick;
        windowEndTick = windowEndTick == null ? Optional.empty() : windowEndTick;
        noteKey = noteKey == null ? Optional.empty() : noteKey;
    }
}
