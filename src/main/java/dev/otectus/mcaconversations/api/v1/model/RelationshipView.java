package dev.otectus.mcaconversations.api.v1.model;

import java.util.Set;
import java.util.UUID;

/**
 * Immutable multidimensional relationship snapshot between an NPC and a player.
 */
public record RelationshipView(
        UUID villagerId,
        UUID targetPlayerId,
        int mcaHearts,
        String relationshipState,
        float familiarity,
        float trust,
        float respect,
        float affection,
        float professionalConfidence,
        float gratitude,
        float resentment,
        float rivalry,
        float romanticInterest,
        float reliability,
        Set<String> activeRoles,
        String courtshipStage,
        long lastInteractionDay,
        int interactionCount) {

    public RelationshipView {
        relationshipState = relationshipState == null ? "single" : relationshipState;
        activeRoles = activeRoles == null ? Set.of() : Set.copyOf(activeRoles);
        courtshipStage = courtshipStage == null ? "none" : courtshipStage;
    }
}
