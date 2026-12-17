package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import net.minecraftforge.fml.ModList;

/**
 * Optional classloading seam for Heartstead ({@code pueblovivo}).
 *
 * <p>No always-loaded class outside {@code compat.heartstead} may reference any
 * {@code com.delirium.pueblovivo} type. The real bridge is loaded strictly by dotted name after
 * {@link ModList} confirms {@code pueblovivo} is present.
 */
public final class HeartsteadCompat {

    public static final String MOD_ID = "pueblovivo";

    private static final String IMPLEMENTATION =
            "dev.otectus.mcaconversations.compat.heartstead.ReflectiveHeartsteadBridge";

    private static boolean initialised;

    private HeartsteadCompat() {
    }

    public static synchronized void init() {
        if (initialised) {
            return;
        }
        if (!ModList.get().isLoaded(MOD_ID)) {
            initialised = true;
            McaConversations.LOGGER.debug("Heartstead (pueblovivo) is not installed; integration inactive.");
            return;
        }
        if (!McaConversationsConfig.heartsteadEnabled()) {
            initialised = true;
            McaConversations.LOGGER.info("Heartstead (pueblovivo) is installed, but [heartstead].enabled = false.");
            return;
        }
        initialised = true;

        try {
            Class<?> impl = Class.forName(IMPLEMENTATION);
            HeartsteadBridge bridge = (HeartsteadBridge) impl.getDeclaredConstructor().newInstance();
            HeartsteadBridge.Holder.set(bridge);
            report(bridge);
        } catch (Throwable t) {
            McaConversations.LOGGER.error(
                    "Heartstead (pueblovivo) is installed, but the compatibility bridge failed to start; "
                            + "Heartstead features stay disabled and Conversations remains unaffected.", t);
        }
    }

    private static void report(HeartsteadBridge bridge) {
        String version = bridge.detectedVersion();
        String variant = bridge.variant().orElse("unknown");
        switch (bridge.status()) {
            case FULL -> McaConversations.LOGGER.info(
                    "Heartstead {} detected (adapter {}, MCA root {}); {}/{} capabilities bound.",
                    version, bridge.adapter(), variant,
                    bridge.capabilities().size(), bridge.declaredCapabilities().size());
            case PARTIAL -> McaConversations.LOGGER.warn(
                    "Heartstead {} detected (adapter {}, MCA root {}), {}/{} capabilities bound; unresolved: {}. "
                            + "Run '/conversations compat heartstead status' for details.",
                    version, bridge.adapter(), variant,
                    bridge.capabilities().size(), bridge.declaredCapabilities().size(), bridge.unresolvedMembers());
            case INCOMPATIBLE -> McaConversations.LOGGER.warn(
                    "Heartstead {} detected (MCA root {}), but core bindings failed{}. "
                            + "Run '/conversations compat heartstead status' for details.",
                    version, variant,
                    bridge.degradedReason().map(r -> ": " + r).orElse(""));
            default -> McaConversations.LOGGER.debug("Heartstead bridge reported {}", bridge.status());
        }
    }

    public static synchronized void setBridgeForTest(HeartsteadBridge replacement) {
        HeartsteadBridge.Holder.set(replacement);
        initialised = true;
    }

    public static synchronized void resetForTest() {
        HeartsteadBridge.Holder.set(null);
        initialised = false;
    }
}
