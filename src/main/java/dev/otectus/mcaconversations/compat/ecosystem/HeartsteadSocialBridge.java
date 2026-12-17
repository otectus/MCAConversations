package dev.otectus.mcaconversations.compat.ecosystem;

import dev.otectus.mcaconversations.compat.Heartstead;
import dev.otectus.mcaconversations.compat.HeartsteadStatus;

/**
 * Ecosystem registry bridge tracking Heartstead ({@code pueblovivo}) runtime status.
 */
public final class HeartsteadSocialBridge {

    private HeartsteadSocialBridge() {
    }

    public static IntegrationRegistry.Entry probe() {
        if (!IntegrationRegistry.isModLoaded("pueblovivo")) {
            return new IntegrationRegistry.Entry("heartstead", "pueblovivo", "Heartstead",
                    IntegrationStatus.ABSENT, "Mod not installed; standalone social simulation active.");
        }
        HeartsteadStatus status = Heartstead.bridge().status();
        if (status == HeartsteadStatus.FULL || status == HeartsteadStatus.PARTIAL) {
            return new IntegrationRegistry.Entry("heartstead", "pueblovivo", "Heartstead",
                    IntegrationStatus.ACTIVE,
                    "Heartstead bound (" + status + ", v" + Heartstead.bridge().detectedVersion()
                            + ", " + Heartstead.bridge().capabilities().size() + " capabilities).");
        }
        return new IntegrationRegistry.Entry("heartstead", "pueblovivo", "Heartstead",
                IntegrationStatus.DEGRADED, "Heartstead loaded with status: " + status);
    }
}
