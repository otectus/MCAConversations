package dev.otectus.mcaconversations.client.journal;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.client.ClientSocialSink;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import dev.otectus.mcaconversations.network.SocialJournalActionC2SPacket;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import java.util.Optional;

/**
 * Coordinates opening the social journal with optional keybind-collision awareness and correlated
 * paginated query synchronization (CONV-207 / Protocol 13).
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

    /** Opens the journal cleanly, requesting fresh correlated S2C sync (standard + Runecraft). */
    public static void openSocialJournal(Minecraft mc, int initialTab) {
        if (mc == null || mc.player == null || !McaConversationsConfig.socialJournalEnabled()) {
            return;
        }
        requestQuerySync(mc, 0, 0, 0, "", 0, 0);
        if (dev.otectus.mcaconversations.client.UnifiedSocialBridge.tryInterceptJournalOpen(initialTab)) {
            return;
        }
        mc.setScreen(new SocialJournalScreen(initialTab));
    }

    /** Requests a specific People page while preserving current Invitations & Letters pages. */
    public static void requestPageSync(Minecraft mc, int notesPage) {
        requestPagesSync(mc, notesPage,
                ClientSocialSink.requestedInvitesPage(),
                ClientSocialSink.requestedLettersPage());
    }

    /** Requests correlated sync for all three paginated collections (no search/filter). */
    public static void requestPagesSync(Minecraft mc, int notesPage, int invitesPage, int lettersPage) {
        requestQuerySync(mc, notesPage, invitesPage, lettersPage, "", 0, 0);
    }

    /** Requests correlated sync with People search, filter, and sort parameters (Protocol 13). */
    public static void requestQuerySync(
            Minecraft mc,
            int notesPage,
            int invitesPage,
            int lettersPage,
            String searchQuery,
            int filterMode,
            int sortMode) {
        if (mc == null || mc.getConnection() == null) {
            return;
        }
        int safeNotes = Math.max(0, notesPage);
        int safeInvites = Math.max(0, invitesPage);
        int safeLetters = Math.max(0, lettersPage);
        long reqId = ClientSocialSink.beginSyncRequest(safeNotes, safeInvites, safeLetters);
        ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                SocialJournalActionC2SPacket.Action.REQUEST_SYNC,
                Optional.empty(),
                SocialJournalActionC2SPacket.formatSyncArgument(
                        reqId, safeNotes, safeInvites, safeLetters, searchQuery, filterMode, sortMode)));
    }
}
