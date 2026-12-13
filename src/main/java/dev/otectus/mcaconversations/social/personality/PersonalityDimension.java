package dev.otectus.mcaconversations.social.personality;

import java.util.Locale;
import java.util.Optional;

/**
 * Fifteen continuous personality dimensions ({@code [-1.0, 1.0]}) modulating wording, topic
 * affinity, initiative, boundaries, conflict resolution, and relationship pacing.
 */
public enum PersonalityDimension {
    SOCIABILITY("sociability"),
    RESERVEDNESS("reservedness"),
    CURIOSITY("curiosity"),
    EMPATHY("empathy"),
    CONFIDENCE("confidence"),
    HUMOR("humor"),
    PATIENCE("patience"),
    AMBITION("ambition"),
    GENEROSITY("generosity"),
    SUSPICION("suspicion"),
    FORMALITY("formality"),
    LOYALTY("loyalty"),
    RISK_TOLERANCE("risk_tolerance"),
    TRADITIONALISM("traditionalism"),
    EXPRESSIVENESS("expressiveness");

    private final String key;

    PersonalityDimension(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }

    public static Optional<PersonalityDimension> byKey(String key) {
        if (key == null) {
            return Optional.empty();
        }
        String norm = key.trim().toLowerCase(Locale.ROOT);
        for (PersonalityDimension dimension : values()) {
            if (dimension.key.equals(norm)) {
                return Optional.of(dimension);
            }
        }
        return Optional.empty();
    }
}
