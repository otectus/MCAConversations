package dev.otectus.mcaconversations.social.relationship;

import java.util.Locale;
import java.util.Optional;

/**
 * Gradual, reciprocal, consent-based courtship progression synced with MCA Reborn's authoritative
 * promised/engaged/married state.
 */
public enum CourtshipStage {
    NONE("none"),
    INTERESTED("interested"),
    COURTING("courting"),
    PROMISED("promised"),
    ENGAGED("engaged"),
    PARTNERED("partnered"),
    FORMER_PARTNER("former_partner");

    private final String key;

    CourtshipStage(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }

    public static Optional<CourtshipStage> byKey(String key) {
        if (key == null) {
            return Optional.empty();
        }
        String norm = key.trim().toLowerCase(Locale.ROOT);
        for (CourtshipStage stage : values()) {
            if (stage.key.equals(norm)) {
                return Optional.of(stage);
            }
        }
        return Optional.empty();
    }
}
