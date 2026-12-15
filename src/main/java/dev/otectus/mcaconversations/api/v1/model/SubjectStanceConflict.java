package dev.otectus.mcaconversations.api.v1.model;

import net.minecraft.resources.ResourceLocation;

/**
 * Bounded subject-specific disagreement overlay between two NPCs (e.g. road tolls or inn lease plans),
 * ensuring one civic argument does not erase years of friendship (Runecraft Ch. 06).
 */
public record SubjectStanceConflict(
        ResourceLocation subjectTag,
        String stanceA,
        String stanceB,
        int frictionIntensity,
        long lastDiscussedDay,
        boolean settledByCompromise) {

    public SubjectStanceConflict {
        stanceA = stanceA == null ? "" : stanceA.trim();
        stanceB = stanceB == null ? "" : stanceB.trim();
        frictionIntensity = Math.max(0, Math.min(100, frictionIntensity));
    }
}
