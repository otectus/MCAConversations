package dev.otectus.mcaconversations.api.v1.model;

import java.util.Locale;

/**
 * Activity lifecycle covering active shared activities, graceful pauses/interruptions,
 * clean teardown, and completion with zero friendship penalty on involuntary stops.
 */
public enum ActivityLifecycleState {
    ACTIVE,
    PAUSED_DANGER,
    PAUSED_CURFEW,
    INTERRUPTED_DISCONNECTED,
    INTERRUPTED_UNLOADED,
    INTERRUPTED_PATHING_BLOCKED,
    CANCELLED_CLEAN,
    COMPLETED,
    RESIGNED,
    FAILED;

    public boolean isPausedOrInterrupted() {
        return this == PAUSED_DANGER
                || this == PAUSED_CURFEW
                || this == INTERRUPTED_DISCONNECTED
                || this == INTERRUPTED_UNLOADED
                || this == INTERRUPTED_PATHING_BLOCKED;
    }

    public boolean isTerminal() {
        return this == CANCELLED_CLEAN || this == COMPLETED || this == RESIGNED || this == FAILED;
    }

    public String stateKey() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static ActivityLifecycleState fromKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return ACTIVE;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        if ("CANCELLED".equals(norm)) {
            return CANCELLED_CLEAN;
        }
        for (ActivityLifecycleState value : values()) {
            if (value.name().equals(norm)) {
                return value;
            }
        }
        return ACTIVE;
    }
}
