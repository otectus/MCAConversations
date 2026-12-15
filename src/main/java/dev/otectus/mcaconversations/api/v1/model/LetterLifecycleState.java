package dev.otectus.mcaconversations.api.v1.model;

import java.util.Locale;
import java.util.Optional;

/**
 * Explicit lifecycle progression for player-NPC correspondence, including graceful
 * {@link #LATE_PIVOTED_FOLLOWUP} handling when a player returns after personal grace expiry.
 */
public enum LetterLifecycleState {
    IN_TRANSIT("in_transit"),
    DELIVERED("delivered"),
    READ("read"),
    REPLIED("replied"),
    LATE_PIVOTED_FOLLOWUP("late_pivoted_followup"),
    ARCHIVED("archived");

    private final String key;

    LetterLifecycleState(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }

    public static Optional<LetterLifecycleState> byKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (LetterLifecycleState value : values()) {
            if (value.key.equals(norm) || value.name().equalsIgnoreCase(norm)) {
                return Optional.of(value);
            }
        }
        return Optional.empty();
    }
}
