package dev.otectus.mcaconversations.compat;

/**
 * Individual optional capabilities probed on MCA: Romantic Expansion ({@code mcaromanticexpansion}).
 */
public enum RomanticExpansionCapability {
    API_VERSION("api_version"),
    AFFECTION_READ("affection_read"),
    RELATIONSHIP_READ("relationship_read"),
    EVENTS_OBSERVE("events_observe"),
    SHARED_UMBRELLA("shared_umbrella"),
    CARRY_STATE("carry_state"),
    PREGNANCY_READ("pregnancy_read"),
    CONFIG_READ("config_read"),
    COOLDOWNS("cooldowns");

    private final String key;

    RomanticExpansionCapability(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }
}
