package dev.otectus.mcaconversations.client.journal;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.client.ClientSocialSink;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import dev.otectus.mcaconversations.network.SocialJournalActionC2SPacket;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import java.util.Optional;

/**
 * Coordinates opening the social journal with optional keybind-collision awareness and shared tab
 * integration when other journal/map mods share the {@code J} key (CONV-207).
 */
public final class JournalSurfaceBridge {

    private JournalSurfaceBridge() {
    }

    /** Detects whether another registered KeyMapping currently occupies the same key code. */
    public static boolean hasKeyConflict(Minecraft mc, KeyMapping ownMapping) {
        if (mc == null || mc.options == null || ownMapping == null) {
            return false;
        }
        int ownValue = ownMapping.getKey().getValue();
        for (KeyMapping other : mc.options.keyMappings) {
            if (other != null && other != ownMapping && !other.isUnbound()
                    && other.getKey().getValue() == ownValue
                    && ownMapping.getKey().getType() == other.getKey().getType()) {
                return true;
            }
        }
        return false;
    }

    /** Opens the journal cleanly, requesting fresh S2C sync (both standard and Runecraft sync packets). */
    public static void openSocialJournal(Minecraft mc, int initialTab) {
        if (mc == null || mc.player == null || !McaConversationsConfig.socialJournalEnabled()) {
            return;
        }
        requestPageSync(mc, 0);
        mc.setScreen(new SocialJournalScreen(initialTab));
    }

    /** Requests a specific journal page from the server while tracking loading state. */
    public static void requestPageSync(Minecraft mc, int pageIndex) {
        if (mc == null || mc.getConnection() == null) {
            return;
        }
        int safePage = Math.max(0, pageIndex);
        ClientSocialSink.markSyncRequested(safePage);
        ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                SocialJournalActionC2SPacket.Action.REQUEST_SYNC,
                Optional.empty(),
                "page=" + safePage));
    }

    public static int availableTabCount() {
        return ClientSocialSink.latestRunecraftSync().isPresent() ? 5 : 3;
    }
}
