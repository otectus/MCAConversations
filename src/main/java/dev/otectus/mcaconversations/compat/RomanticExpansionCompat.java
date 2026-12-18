package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import net.minecraftforge.fml.ModList;

/**
 * Optional classloading seam for MCA: Romantic Expansion ({@code mcaromanticexpansion}).
 *
 * <p>No always-loaded class outside {@code compat.romantic} may reference any
 * {@code com.xiaoshi2022.mcaromanticexpansion} type.
 */
public final class RomanticExpansionCompat {

    public static final String MOD_ID = "mcaromanticexpansion";
    private static final String IMPLEMENTATION =
            "dev.otectus.mcaconversations.compat.romantic.ReflectiveRomanticExpansionBridge";

    private static volatile boolean initialised = false;

    private RomanticExpansionCompat() {
    }

    public static synchronized void init() {
        if (initialised) {
            return;
        }
        initialised = true;
        if (!ModList.get().isLoaded(MOD_ID)) {
            NoopRomanticExpansionBridge.INSTANCE.markAbsent();
            RomanticExpansionBridge.Holder.set(NoopRomanticExpansionBridge.INSTANCE);
            McaConversations.LOGGER.debug("MCA: Romantic Expansion (mcaromanticexpansion) is not installed.");
            return;
        }
        if (!McaConversationsConfig.romanticExpansionEnabled()) {
            NoopRomanticExpansionBridge.INSTANCE.markDisabled();
            RomanticExpansionBridge.Holder.set(NoopRomanticExpansionBridge.INSTANCE);
            McaConversations.LOGGER.info("MCA: Romantic Expansion is installed, but [romantic_expansion].enabled = false.");
            return;
        }
        try {
            Class<?> impl = Class.forName(IMPLEMENTATION);
            RomanticExpansionBridge bridge = (RomanticExpansionBridge) impl.getDeclaredConstructor().newInstance();
            RomanticExpansionBridge.Holder.set(bridge);
            report(bridge);
        } catch (Throwable t) {
            NoopRomanticExpansionBridge.INSTANCE.markAbsent();
            RomanticExpansionBridge.Holder.set(NoopRomanticExpansionBridge.INSTANCE);
            McaConversations.LOGGER.warn(
                    "MCA: Romantic Expansion is installed, but the compatibility bridge failed to start; "
                            + "standalone Conversations behavior remains active.", t);
        }
    }

    private static void report(RomanticExpansionBridge bridge) {
        switch (bridge.status()) {
            case BOUND -> McaConversations.LOGGER.info(
                    "MCA: Romantic Expansion {} (API {}) bound cleanly; {}/{} capabilities active.",
                    bridge.detectedVersion(), bridge.apiVersion().orElse("unknown"),
                    bridge.capabilities().size(), bridge.declaredCapabilities().size());
            case PARTIAL -> McaConversations.LOGGER.warn(
                    "MCA: Romantic Expansion {} (API {}) partially bound ({}/{} capabilities); missing: {}. "
                            + "Run '/conversations compat romantic status' for details.",
                    bridge.detectedVersion(), bridge.apiVersion().orElse("unknown"),
                    bridge.capabilities().size(), bridge.declaredCapabilities().size(),
                    bridge.unresolvedMembers());
            case INCOMPATIBLE -> McaConversations.LOGGER.warn(
                    "MCA: Romantic Expansion {} detected, but core bindings failed{}.",
                    bridge.detectedVersion(), bridge.degradedReason().map(r -> ": " + r).orElse(""));
            default -> McaConversations.LOGGER.debug("Romantic Expansion bridge reported {}", bridge.status());
        }
    }

    public static synchronized void setBridgeForTest(RomanticExpansionBridge replacement) {
        RomanticExpansionBridge.Holder.set(replacement);
        initialised = true;
    }

    public static synchronized void resetForTest() {
        NoopRomanticExpansionBridge.INSTANCE.markAbsent();
        RomanticExpansionBridge.Holder.set(NoopRomanticExpansionBridge.INSTANCE);
        initialised = false;
    }
}
