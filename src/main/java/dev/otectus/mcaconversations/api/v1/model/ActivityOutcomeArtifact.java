package dev.otectus.mcaconversations.api.v1.model;

import java.util.Optional;

/**
 * Durable social or mnemonic outcome produced when a shared activity finishes cleanly
 * (e.g., a {@code RecipeNote}, chess/dice {@code PlayHabitTag}, trail note, or hearth toast).
 */
public record ActivityOutcomeArtifact(
        String artifactKind,
        String artifactKey,
        long createdBusinessDay,
        Optional<String> partnerName) {

    public ActivityOutcomeArtifact {
        artifactKind = artifactKind == null ? "" : artifactKind.trim();
        artifactKey = artifactKey == null ? "" : artifactKey.trim();
        createdBusinessDay = Math.max(0L, createdBusinessDay);
        partnerName = partnerName == null ? Optional.empty() : partnerName;
    }
}
