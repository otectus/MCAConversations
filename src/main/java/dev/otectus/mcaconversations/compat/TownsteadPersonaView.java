package dev.otectus.mcaconversations.compat;

/**
 * Whether a villager is one of Townstead's authored Personas (plan "Protect authored Personas and
 * stories on the server").
 *
 * <p>Townstead 0.8.0 publishes no Persona or story policy in its v1 API, so this is read through an
 * isolated, exact-signature fallback. {@link #known()} false means the question could not be asked;
 * {@code known && !persona()} is an ordinary villager.
 */
public record TownsteadPersonaView(boolean known, boolean persona, String personaId) {

    public static final TownsteadPersonaView UNKNOWN = new TownsteadPersonaView(false, false, "");
    public static final TownsteadPersonaView ORDINARY = new TownsteadPersonaView(true, false, "");

    public TownsteadPersonaView {
        personaId = personaId == null ? "" : personaId;
    }
}
