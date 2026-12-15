package dev.otectus.mcaconversations.compat.mobcompat;

import dev.otectus.mcaconversations.compat.ecosystem.IntegrationRegistry;
import dev.otectus.mcaconversations.compat.ecosystem.IntegrationStatus;

/**
 * Reports {@code MCA: Mob Compatibility} status to {@link IntegrationRegistry}.
 */
public final class MobCompatSocialBridge {

    private MobCompatSocialBridge() {
    }

    public static IntegrationRegistry.Entry probe() {
        if (!MobCompatBridge.isLoaded()) {
            return new IntegrationRegistry.Entry(
                    "mca_mob_compat",
                    MobCompatBridge.MOD_ID,
                    "MCA: Mob Compatibility",
                    IntegrationStatus.ABSENT,
                    "Mod not installed; standalone vanilla villager conversations only.");
        }
        if (MobCompatBridge.isBound()) {
            String summary = MobCompatBridge.hasSurrenderApi()
                    ? "Bound to MobCompatibilityAPI (0.4.1+); species voices, mannerisms, topics, surrender & redemption active (events="
                    + MobCompatEventObserver.isActive() + ")."
                    : "Bound to MobCompatibilityAPI; species voices, mannerisms, and topics active.";
            return new IntegrationRegistry.Entry(
                    "mca_mob_compat",
                    MobCompatBridge.MOD_ID,
                    "MCA: Mob Compatibility",
                    IntegrationStatus.ACTIVE,
                    summary);
        }
        return new IntegrationRegistry.Entry(
                "mca_mob_compat",
                MobCompatBridge.MOD_ID,
                "MCA: Mob Compatibility",
                IntegrationStatus.DEGRADED,
                "Loaded with NBT fallback (" + MobCompatBridge.statusDetail() + ").");
    }
}
