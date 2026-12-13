package dev.otectus.mcaconversations.api.v1.model;

import java.util.Set;
import java.util.UUID;

/**
 * Sparse NPC-to-NPC social edge view.
 */
public record NpcRelationView(
        UUID villagerA,
        UUID villagerB,
        Set<String> roles,
        float familiarity,
        float trust,
        float respect,
        float rivalry,
        float gratitude,
        long lastUpdatedDay,
        boolean dormant) {

    public NpcRelationView {
        roles = roles == null ? Set.of() : Set.copyOf(roles);
    }
}
