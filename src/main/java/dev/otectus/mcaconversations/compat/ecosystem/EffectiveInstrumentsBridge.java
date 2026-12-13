package dev.otectus.mcaconversations.compat.ecosystem;

import java.util.Optional;

/**
 * Reflection-only ecosystem facade for Effective Instruments musical performance reactions.
 */
public final class EffectiveInstrumentsBridge {

    private static volatile Optional<Class<?>> apiClass = Optional.empty();

    private EffectiveInstrumentsBridge() {
    }

    public static IntegrationRegistry.Entry probe() {
        if (!IntegrationRegistry.isModLoaded("effectiveinstruments")) {
            apiClass = Optional.empty();
            return new IntegrationRegistry.Entry("effective_instruments", "effectiveinstruments",
                    "Effective Instruments", IntegrationStatus.ABSENT, "Mod not installed.");
        }
        apiClass = IntegrationRegistry.findClass(
                "com.crims.effectiveinstruments.api.EffectiveInstrumentsAPI");
        return apiClass.map(c -> new IntegrationRegistry.Entry("effective_instruments", "effectiveinstruments",
                        "Effective Instruments", IntegrationStatus.ACTIVE,
                        "Reflectively bound " + c.getSimpleName() + "."))
                .orElseGet(() -> new IntegrationRegistry.Entry("effective_instruments", "effectiveinstruments",
                        "Effective Instruments", IntegrationStatus.DEGRADED,
                        "Mod present; EffectiveInstrumentsAPI class not located."));
    }

    public static boolean isAvailable() {
        return apiClass.isPresent();
    }
}
