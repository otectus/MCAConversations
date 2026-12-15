package dev.otectus.mcaconversations.api.v1.model;

import java.util.Locale;

/**
 * Narrative classification for unfulfilled, cancelled, or partially settled work contracts.
 */
public enum ContractFailureKind {
    EXPIRED_UNFILLED,
    CARRIER_LOST,
    QUALITY_REJECTED,
    PARTIAL_DELIVERY,
    CANCELLED_MUTUAL;

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static ContractFailureKind fromKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return EXPIRED_UNFILLED;
        }
        for (ContractFailureKind kind : values()) {
            if (kind.name().equalsIgnoreCase(raw.trim())) {
                return kind;
            }
        }
        return EXPIRED_UNFILLED;
    }
}
