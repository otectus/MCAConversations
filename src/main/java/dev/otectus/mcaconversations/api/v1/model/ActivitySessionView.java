package dev.otectus.mcaconversations.api.v1.model;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Immutable snapshot of an orchestrated social activity session.
 */
public record ActivitySessionView(
        UUID sessionId,
        ResourceLocation activityId,
        UUID hostVillagerId,
        Set<UUID> participantIds,
        String state,
        Optional<BlockPos> location,
        long startedGameDay,
        int progressSteps,
        int targetSteps,
        boolean playerParticipated) {

    public ActivitySessionView {
        participantIds = participantIds == null ? Set.of() : Set.copyOf(participantIds);
        state = state == null ? "" : state;
        location = location == null ? Optional.empty() : location;
    }
}
