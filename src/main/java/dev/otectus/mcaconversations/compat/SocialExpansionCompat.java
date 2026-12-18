package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import net.minecraftforge.fml.ModList;

/**
 * Optional classloading seam for MCA Social Expansion ({@code mcasocial}).
 */
public final class SocialExpansionCompat {

    public static final String MOD_ID = "mcasocial";
    private static final String IMPLEMENTATION =
            "dev.otectus.mcaconversations.compat.socialexpansion.ReflectiveSocialExpansionBridge";

    private static volatile boolean initialised = false;

    private SocialExpansionCompat() {
    }

    public static synchronized void init() {
        if (initialised) {
            return;
        }
        initialised = true;
        if (!ModList.get().isLoaded(MOD_ID)) {
            NoopSocialExpansionBridge.INSTANCE.markAbsent();
            SocialExpansionBridge.Holder.set(NoopSocialExpansionBridge.INSTANCE);
            McaConversations.LOGGER.debug("MCA Social Expansion (mcasocial) is not installed.");
            return;
        }
        if (!McaConversationsConfig.socialExpansionEnabled()) {
            NoopSocialExpansionBridge.INSTANCE.markDisabled();
            SocialExpansionBridge.Holder.set(NoopSocialExpansionBridge.INSTANCE);
            McaConversations.LOGGER.info("MCA Social Expansion is installed, but [social_expansion].enabled = false.");
            return;
        }
        try {
            Class<?> impl = Class.forName(IMPLEMENTATION);
            SocialExpansionBridge bridge = (SocialExpansionBridge) impl.getDeclaredConstructor().newInstance();
            SocialExpansionBridge.Holder.set(bridge);
            report(bridge);
        } catch (Throwable t) {
            NoopSocialExpansionBridge.INSTANCE.markAbsent();
            SocialExpansionBridge.Holder.set(NoopSocialExpansionBridge.INSTANCE);
            McaConversations.LOGGER.warn(
                    "MCA Social Expansion is installed, but the compatibility bridge failed to start; "
                            + "standalone Conversations behavior remains active.", t);
        }
    }

    private static void report(SocialExpansionBridge bridge) {
        switch (bridge.status()) {
            case BOUND -> McaConversations.LOGGER.info(
                    "MCA Social Expansion {} bound cleanly; {}/{} capabilities active.",
                    bridge.detectedVersion(), bridge.capabilities().size(), bridge.declaredCapabilities().size());
            case PARTIAL -> McaConversations.LOGGER.warn(
                    "MCA Social Expansion {} partially bound ({}/{} capabilities); missing: {}. "
                            + "Run '/conversations compat socialexpansion status' for details.",
                    bridge.detectedVersion(), bridge.capabilities().size(), bridge.declaredCapabilities().size(),
                    bridge.unresolvedMembers());
            case INCOMPATIBLE -> McaConversations.LOGGER.warn(
                    "MCA Social Expansion {} detected, but core bindings failed{}.",
                    bridge.detectedVersion(), bridge.degradedReason().map(r -> ": " + r).orElse(""));
            default -> McaConversations.LOGGER.debug("Social Expansion bridge reported {}", bridge.status());
        }
    }

    public static synchronized void setBridgeForTest(SocialExpansionBridge replacement) {
        SocialExpansionBridge.Holder.set(replacement);
        initialised = true;
    }

    public static synchronized void resetForTest() {
        NoopSocialExpansionBridge.INSTANCE.markAbsent();
        SocialExpansionBridge.Holder.set(NoopSocialExpansionBridge.INSTANCE);
        initialised = false;
    }
}
