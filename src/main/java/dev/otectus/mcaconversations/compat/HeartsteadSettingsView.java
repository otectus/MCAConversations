package dev.otectus.mcaconversations.compat;

/**
 * Effective Heartstead server configuration (`Ajustes`) and Townstead detection state.
 */
public record HeartsteadSettingsView(
        boolean vidaPropia,
        float frecuenciaActividades,
        boolean necesidades,
        boolean reaccionesVecinos,
        boolean misiones,
        boolean locales,
        boolean naciones,
        boolean mascotas,
        boolean zoologico,
        boolean rpg,
        boolean townsteadDetected,
        boolean known) {

    public static final HeartsteadSettingsView DEFAULT = new HeartsteadSettingsView(
            true, 1.0F, true, true, true, true, true, true, true, true, false, false);
}
