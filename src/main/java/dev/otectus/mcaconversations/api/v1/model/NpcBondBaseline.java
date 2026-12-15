package dev.otectus.mcaconversations.api.v1.model;

/**
 * Underlying social bond baseline between two NPCs, independent of subject-specific disagreements.
 */
public enum NpcBondBaseline {
    FAMILIAL_LOVE,
    WARM_FRIEND,
    COLLEGIAL,
    POLITE_NEUTRAL,
    TENSE_RIVAL;

    public String toneKey() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public static NpcBondBaseline fromKey(String key) {
        if (key == null || key.isBlank()) {
            return POLITE_NEUTRAL;
        }
        try {
            return NpcBondBaseline.valueOf(key.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return POLITE_NEUTRAL;
        }
    }
}
