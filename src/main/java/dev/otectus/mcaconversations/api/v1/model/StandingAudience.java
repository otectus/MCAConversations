package dev.otectus.mcaconversations.api.v1.model;

import java.util.Locale;

/**
 * Six distinct public/institutional audiences evaluated independently from personal NPC bonds.
 */
public enum StandingAudience {
    SETTLEMENT_COMMONS,
    GUILD_CRAFTERS,
    MERCHANT_EXCHANGE,
    CIVIC_COUNCIL,
    GUARD_JUSTICE,
    FAITH_TRADITION;

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static StandingAudience fromKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return SETTLEMENT_COMMONS;
        }
        for (StandingAudience audience : values()) {
            if (audience.name().equalsIgnoreCase(raw.trim())) {
                return audience;
            }
        }
        return SETTLEMENT_COMMONS;
    }
}
