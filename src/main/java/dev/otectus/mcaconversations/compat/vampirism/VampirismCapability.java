package dev.otectus.mcaconversations.compat.vampirism;

/**
 * Discrete capabilities probed on optional {@code vampirism} classes via reflection.
 *
 * <p>Missing capabilities degrade only the dependent feature without throwing or aborting
 * conversation flows.
 */
public enum VampirismCapability {
    FACTIONS,
    PLAYER_HANDLER,
    DISGUISE,
    TOTEM,
    ENTITIES
}
