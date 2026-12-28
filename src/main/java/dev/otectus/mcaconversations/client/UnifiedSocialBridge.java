package dev.otectus.mcaconversations.client;

import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicHudSuppressor;
import dev.otectus.mcaconversations.client.journal.JournalSurfaceBridge;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import dev.otectus.mcaconversations.network.SocialJournalActionC2SPacket;
import net.minecraft.client.Minecraft;

import java.util.Optional;
import java.util.UUID;
import java.util.function.IntPredicate;
import java.util.function.Predicate;

/**
 * Optional client-side cooperative presentation bridge (2.1.5+) for companion UI coordinators
 * such as MCA: Unified. Keeps {@code dev.otectus.mcaconversations.api.v1.*} strictly free of
 * client classes while enabling clean journal routing, HUD suppression awareness, and validated
 * social action dispatch.
 */
public final class UnifiedSocialBridge {
    private static volatile IntPredicate journalOpenHandler;
    private static volatile Predicate<String> initiativePromptInterceptor;

    private UnifiedSocialBridge() {}

    public static void setJournalOpenHandler(IntPredicate handler) {
        journalOpenHandler = handler;
    }

    public static boolean tryInterceptJournalOpen(int initialTab) {
        IntPredicate h = journalOpenHandler;
        return h != null && h.test(initialTab);
    }

    public static void setInitiativePromptInterceptor(Predicate<String> interceptor) {
        initiativePromptInterceptor = interceptor;
    }

    public static boolean tryInterceptInitiativePrompt(String message) {
        Predicate<String> i = initiativePromptInterceptor;
        return i != null && message != null && i.test(message);
    }

    public static boolean isCinematicHudSuppressed() {
        return CinematicHudSuppressor.isCurrentlySuppressing();
    }

    public static void requestSync(String query, int filterMode, int sortMode) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null && mc.getConnection() != null) {
            JournalSurfaceBridge.requestQuerySync(
                    mc, 0, 0, 0, query == null ? "" : query, filterMode, sortMode);
        }
    }

    public static void dispatchAction(String actionName, String payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.getConnection() == null || actionName == null) {
            return;
        }
        try {
            SocialJournalActionC2SPacket.Action action = SocialJournalActionC2SPacket.Action.valueOf(actionName);
            Optional<UUID> target = Optional.empty();
            String arg = payload == null ? "" : payload;
            try {
                if (!arg.isEmpty()) {
                    target = Optional.of(UUID.fromString(arg));
                    arg = "";
                }
            } catch (IllegalArgumentException ignored) {
            }
            ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(action, target, arg));
        } catch (IllegalArgumentException ignored) {
        }
    }
}
