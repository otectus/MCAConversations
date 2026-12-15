package dev.otectus.mcaconversations.api.v1.model;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Sparse NPC-to-NPC social edge view carrying baseline affection, epistemic trust, and bounded
 * subject-scoped disagreement overlays.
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
        boolean dormant,
        NpcBondBaseline baselineTone,
        int epistemicTrust,
        List<SubjectStanceConflict> subjectConflicts) {

    public NpcRelationView {
        roles = roles == null ? Set.of() : Set.copyOf(roles);
        baselineTone = baselineTone == null ? NpcBondBaseline.POLITE_NEUTRAL : baselineTone;
        epistemicTrust = Math.max(-100, Math.min(100, epistemicTrust));
        subjectConflicts = subjectConflicts == null ? List.of() : List.copyOf(subjectConflicts);
    }

    /** Backwards-compatible 10-argument constructor. */
    public NpcRelationView(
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
        this(
                villagerA,
                villagerB,
                roles,
                familiarity,
                trust,
                respect,
                rivalry,
                gratitude,
                lastUpdatedDay,
                dormant,
                NpcBondBaseline.POLITE_NEUTRAL,
                0,
                List.of());
    }
}
