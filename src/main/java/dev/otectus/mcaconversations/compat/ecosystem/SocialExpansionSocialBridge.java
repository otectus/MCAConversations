package dev.otectus.mcaconversations.compat.ecosystem;

import dev.otectus.mcaconversations.compat.SocialExpansion;
import dev.otectus.mcaconversations.compat.SocialExpansionBridge;
import dev.otectus.mcaconversations.compat.SocialExpansionCompat;
import dev.otectus.mcaconversations.compat.SocialExpansionStatus;

/**
 * Ecosystem registry bridge tracking MCA Social Expansion ({@code mcasocial}) runtime status.
 */
public final class SocialExpansionSocialBridge {

    private SocialExpansionSocialBridge() {
    }

    public static IntegrationRegistry.Entry probe() {
        if (!IntegrationRegistry.isModLoaded(SocialExpansionCompat.MOD_ID)) {
            return new IntegrationRegistry.Entry("social_expansion", SocialExpansionCompat.MOD_ID,
                    "MCA Social Expansion", IntegrationStatus.ABSENT,
                    "Mod not installed; standalone correspondence and local dialogue active.");
        }
        SocialExpansionBridge bridge = SocialExpansion.bridge();
        SocialExpansionStatus st = bridge.status();
        if (st == SocialExpansionStatus.BOUND || st == SocialExpansionStatus.PARTIAL) {
            return new IntegrationRegistry.Entry("social_expansion", SocialExpansionCompat.MOD_ID,
                    "MCA Social Expansion", IntegrationStatus.ACTIVE,
                    "MCA Social Expansion bound (" + st + ", v" + bridge.detectedVersion()
                            + ", " + bridge.capabilities().size() + " capabilities).");
        }
        return new IntegrationRegistry.Entry("social_expansion", SocialExpansionCompat.MOD_ID,
                "MCA Social Expansion", IntegrationStatus.DEGRADED,
                "MCA Social Expansion loaded with status: " + st);
    }
}
