package dev.otectus.mcaconversations.compat.ecosystem;

import dev.otectus.mcaconversations.compat.RomanticExpansion;
import dev.otectus.mcaconversations.compat.RomanticExpansionBridge;
import dev.otectus.mcaconversations.compat.RomanticExpansionCompat;
import dev.otectus.mcaconversations.compat.RomanticExpansionStatus;

/**
 * Ecosystem registry bridge tracking MCA: Romantic Expansion runtime status.
 */
public final class RomanticExpansionSocialBridge {

    private RomanticExpansionSocialBridge() {
    }

    public static IntegrationRegistry.Entry probe() {
        if (!IntegrationRegistry.isModLoaded(RomanticExpansionCompat.MOD_ID)) {
            return new IntegrationRegistry.Entry("romantic_expansion", RomanticExpansionCompat.MOD_ID,
                    "MCA: Romantic Expansion", IntegrationStatus.ABSENT,
                    "Mod not installed; standalone romance & marriage handling active.");
        }
        RomanticExpansionBridge bridge = RomanticExpansion.bridge();
        RomanticExpansionStatus st = bridge.status();
        if (st == RomanticExpansionStatus.BOUND || st == RomanticExpansionStatus.PARTIAL) {
            return new IntegrationRegistry.Entry("romantic_expansion", RomanticExpansionCompat.MOD_ID,
                    "MCA: Romantic Expansion", IntegrationStatus.ACTIVE,
                    "Romantic Expansion bound (" + st + ", v" + bridge.detectedVersion()
                            + ", API " + bridge.apiVersion().orElse("unknown")
                            + ", " + bridge.capabilities().size() + " capabilities).");
        }
        return new IntegrationRegistry.Entry("romantic_expansion", RomanticExpansionCompat.MOD_ID,
                "MCA: Romantic Expansion", IntegrationStatus.DEGRADED,
                "Romantic Expansion loaded with status: " + st);
    }
}
