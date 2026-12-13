package dev.otectus.mcaconversations.compat.ecosystem;

/**
 * Honest runtime availability classification for optional companion mods and future SPI contracts.
 */
public enum IntegrationStatus {
    ACTIVE,
    DEGRADED,
    ABSENT,
    CONTRACT_ONLY,
    DISABLED
}
