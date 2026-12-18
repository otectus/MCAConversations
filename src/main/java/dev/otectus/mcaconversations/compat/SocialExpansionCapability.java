package dev.otectus.mcaconversations.compat;

/**
 * Individual optional capabilities probed on MCA Social Expansion ({@code mcasocial}).
 */
public enum SocialExpansionCapability {
    CONTACTS_CAPABILITY("contacts_capability"),
    ENTITY_DATA_CAPABILITY("entity_data_capability"),
    SPONTANEOUS_READ("spontaneous_read"),
    MEMORY_AND_TENSION_READ("memory_and_tension_read"),
    DISCOVERY_READ("discovery_read"),
    CONFLICT_ACTION_ROUTE("conflict_action_route"),
    CONTACT_SCREEN_OPEN("contact_screen_open"),
    DEVICE_DETECTION("device_detection"),
    ROSTER_DECEASED("roster_deceased");

    private final String key;

    SocialExpansionCapability(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }
}
