package dev.otectus.mcaconversations.compat.ecosystem;

import dev.otectus.mcaconversations.compat.CrimeBridge;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;

/**
 * Reflection-safe legal awareness facade over MCA: Crime. Consumes authoritative wanted/band/heat
 * state while refusing to fabricate crimes, accuse suspects, or resolve legal cases autonomously.
 */
public final class CrimeSocialBridge {

    private CrimeSocialBridge() {
    }

    public static IntegrationRegistry.Entry probe() {
        boolean loaded = IntegrationRegistry.isModLoaded("mcacrime");
        if (!loaded) {
            return new IntegrationRegistry.Entry("mca_crime", "mcacrime", "MCA: Crime",
                    IntegrationStatus.ABSENT, "Mod not installed; legal witness/heat dialogue inactive.");
        }
        if (CrimeBridge.isAvailable()) {
            return new IntegrationRegistry.Entry("mca_crime", "mcacrime", "MCA: Crime",
                    IntegrationStatus.ACTIVE, "Bound Crime queries with witness/settlement isolation.");
        }
        return new IntegrationRegistry.Entry("mca_crime", "mcacrime", "MCA: Crime",
                IntegrationStatus.DEGRADED, "MCA: Crime present but CrimeBridge queries unavailable.");
    }

    public static Optional<String> legalBand(ServerPlayer player) {
        if (!CrimeBridge.isAvailable() || CrimeBridge.queries() == null || player == null) {
            return Optional.empty();
        }
        try {
            return CrimeBridge.queries().band(player);
        } catch (Throwable ignored) {
            return Optional.empty();
        }
    }

    public static long heatLevel(ServerPlayer player) {
        if (!CrimeBridge.isAvailable() || CrimeBridge.queries() == null || player == null) {
            return 0L;
        }
        try {
            return CrimeBridge.queries().heat(player);
        } catch (Throwable ignored) {
            return 0L;
        }
    }
}
