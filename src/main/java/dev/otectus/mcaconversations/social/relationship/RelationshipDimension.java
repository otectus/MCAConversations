package dev.otectus.mcaconversations.social.relationship;

import java.util.Locale;
import java.util.Optional;

/**
 * Ten distinct social dimensions representing independent facets of a relationship rather than a
 * single interchangeable progression bar.
 */
public enum RelationshipDimension {
    FAMILIARITY("familiarity", 0.0F, 1.0F),
    TRUST("trust", -1.0F, 1.0F),
    RESPECT("respect", -1.0F, 1.0F),
    AFFECTION("affection", -1.0F, 1.0F),
    PROFESSIONAL_CONFIDENCE("professional_confidence", 0.0F, 1.0F),
    GRATITUDE("gratitude", 0.0F, 1.0F),
    RESENTMENT("resentment", 0.0F, 1.0F),
    RIVALRY("rivalry", 0.0F, 1.0F),
    ROMANTIC_INTEREST("romantic_interest", 0.0F, 1.0F),
    RELIABILITY("reliability", 0.0F, 1.0F);

    private final String key;
    private final float min;
    private final float max;

    RelationshipDimension(String key, float min, float max) {
        this.key = key;
        this.min = min;
        this.max = max;
    }

    public String key() {
        return key;
    }

    public float min() {
        return min;
    }

    public float max() {
        return max;
    }

    public float clamp(float value) {
        if (!Float.isFinite(value)) {
            return 0.0F;
        }
        return Math.max(min, Math.min(max, value));
    }

    public static Optional<RelationshipDimension> byKey(String key) {
        if (key == null) {
            return Optional.empty();
        }
        String norm = key.trim().toLowerCase(Locale.ROOT);
        for (RelationshipDimension d : values()) {
            if (d.key.equals(norm)) {
                return Optional.of(d);
            }
        }
        return Optional.empty();
    }
}
