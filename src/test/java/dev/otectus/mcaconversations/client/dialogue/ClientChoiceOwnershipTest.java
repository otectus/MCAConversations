package dev.otectus.mcaconversations.client.dialogue;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies screen ownership claims and server-initiated closing on {@link ClientChoiceMessages}
 * (including {@link DialogueHostScreen} hosts such as Townstead's {@code RpgDialogueScreen}).
 */
class ClientChoiceOwnershipTest {

    @AfterEach
    void cleanup() {
        ClientChoiceMessages.screenClosed(null);
    }

    @Test
    void openingAndClosingClaimsOnlyReleaseMatchingOwner() {
        Object firstOwner = new Object();
        Object secondOwner = new Object();
        UUID villagerA = UUID.randomUUID();
        UUID villagerB = UUID.randomUUID();

        ClientChoiceMessages.screenOpened(firstOwner, villagerA);
        assertTrue(ClientChoiceMessages.isClaimedOwnerForTest(firstOwner));
        assertFalse(ClientChoiceMessages.isClaimedOwnerForTest(secondOwner));
        assertEquals(villagerA, ClientChoiceMessages.claimedVillagerForTest());

        ClientChoiceMessages.screenClosed(secondOwner);
        assertTrue(ClientChoiceMessages.isClaimedOwnerForTest(firstOwner),
                "an unrelated owner must not release another screen's claim");

        ClientChoiceMessages.screenOpened(secondOwner, villagerB);
        assertFalse(ClientChoiceMessages.isClaimedOwnerForTest(firstOwner));
        assertTrue(ClientChoiceMessages.isClaimedOwnerForTest(secondOwner));
        assertEquals(villagerB, ClientChoiceMessages.claimedVillagerForTest());

        ClientChoiceMessages.screenClosed(secondOwner);
        assertNull(ClientChoiceMessages.claimedScreenForTest());
        assertNull(ClientChoiceMessages.claimedVillagerForTest());
    }

    @Test
    void closeHostUsesDialogueHostScreenHookWithRetiredByServerSet() {
        final boolean[] calledCloseFromServer = {false};
        final boolean[] sawRetiredFlag = {false};
        final boolean[] calledSuperOnClose = {false};

        final class HostScreen extends Screen implements DialogueHostScreen {
            HostScreen() {
                super(Component.empty());
            }

            @Override
            public void mcaconversations$closeFromServer() {
                calledCloseFromServer[0] = true;
                sawRetiredFlag[0] = ClientChoiceMessages.retiredByServer();
            }

            @Override
            public void onClose() {
                calledSuperOnClose[0] = true;
            }
        }

        ClientChoiceMessages.closeHost(new HostScreen());

        assertTrue(calledCloseFromServer[0]);
        assertTrue(sawRetiredFlag[0]);
        assertFalse(calledSuperOnClose[0]);
        assertFalse(ClientChoiceMessages.retiredByServer(),
                "retiredByServer must reset once closeHost finishes");
    }

    @Test
    void registeredChildScreenPreservesHostClaimAndPresenceHoldUntilReturnedOrAbandoned() {
        Object host = new Object();
        Object childMenu = new Object();
        Object subChild = new Object();
        Object unrelated = new Object();
        UUID villagerA = UUID.randomUUID();
        UUID villagerB = UUID.randomUUID();

        ClientChoiceMessages.screenOpened(host, villagerA);
        ClientChoiceMessages.reconcileScreen(host);
        assertTrue(ClientChoiceMessages.isPresenceHeldForTest(host));

        // Wrong villager cannot claim child ownership over host's conversation.
        ClientChoiceMessages.registerChildScreen(childMenu, villagerB);
        assertNull(ClientChoiceMessages.claimedChildScreenForTest());

        // Switching from host -> childMenu -> subChild -> childMenu -> host keeps host claimed.
        ClientChoiceMessages.registerChildScreen(childMenu, villagerA);
        assertEquals(childMenu, ClientChoiceMessages.claimedChildScreenForTest());
        // Before childMenu is shown (e.g., cancelled during ScreenEvent.Opening), host stays active.
        ClientChoiceMessages.reconcileScreen(host);
        assertTrue(ClientChoiceMessages.isClaimedOwnerForTest(host));

        // Now childMenu actually renders on top.
        ClientChoiceMessages.reconcileScreen(childMenu);
        assertTrue(ClientChoiceMessages.isClaimedOwnerForTest(host));
        assertTrue(ClientChoiceMessages.isPresenceHeldForTest(childMenu));

        // Moving deeper to a sub-screen (e.g. QuestAskScreen / ProjectMenuScreen) keeps the lease alive.
        ClientChoiceMessages.registerChildScreen(subChild, villagerA);
        ClientChoiceMessages.reconcileScreen(subChild);
        assertTrue(ClientChoiceMessages.isClaimedOwnerForTest(host));
        assertTrue(ClientChoiceMessages.isPresenceHeldForTest(subChild));

        // Backing out from subChild to childMenu and then returning to host clears child cleanly.
        ClientChoiceMessages.unregisterChildScreen(subChild);
        ClientChoiceMessages.registerChildScreen(childMenu, villagerA);
        ClientChoiceMessages.reconcileScreen(childMenu);
        assertTrue(ClientChoiceMessages.isClaimedOwnerForTest(host));
        assertTrue(ClientChoiceMessages.isPresenceHeldForTest(childMenu));

        ClientChoiceMessages.unregisterChildScreen(childMenu);
        ClientChoiceMessages.reconcileScreen(host);
        assertTrue(ClientChoiceMessages.isClaimedOwnerForTest(host));
        assertNull(ClientChoiceMessages.claimedChildScreenForTest());

        // Switching from a shown child screen to an unrelated screen drops the claim.
        ClientChoiceMessages.registerChildScreen(childMenu, villagerA);
        ClientChoiceMessages.reconcileScreen(childMenu);
        ClientChoiceMessages.reconcileScreen(unrelated);
        assertNull(ClientChoiceMessages.claimedScreenForTest());
        assertNull(ClientChoiceMessages.claimedChildScreenForTest());
        assertNull(ClientChoiceMessages.claimedVillagerForTest());
        assertFalse(ClientChoiceMessages.isPresenceHeldForTest(unrelated));
    }

    @Test
    void cancelPendingQuestCaptureClearsDiscardedGuardOnlyForMatchingVillager() throws Exception {
        Class<?> bridgeClass = Class.forName(
                "dev.otectus.mcaconversations.client.dialogue.cinematic.quests.QuestCinematicBridge");
        Class<?> pendingClass = Class.forName(
                "dev.otectus.mcaconversations.client.dialogue.cinematic.quests.QuestCinematicBridge$Pending");
        var pendingField = bridgeClass.getDeclaredField("pending");
        pendingField.setAccessible(true);
        var pendingCtor = pendingClass.getDeclaredConstructor(UUID.class, Screen.class, long.class, boolean.class);
        pendingCtor.setAccessible(true);

        UUID villagerA = UUID.randomUUID();
        UUID villagerB = UUID.randomUUID();
        try {
            pendingField.set(null, pendingCtor.newInstance(villagerA, null, System.nanoTime(), true));

            // Mismatched villager does not clear the guard.
            dev.otectus.mcaconversations.client.dialogue.cinematic.quests.QuestCinematicBridge
                    .cancelPendingCapture(villagerB);
            assertTrue(pendingField.get(null) != null);

            // Matching villager clears the discarded guard so explicit Quests opens are never canceled.
            dev.otectus.mcaconversations.client.dialogue.cinematic.quests.QuestCinematicBridge
                    .cancelPendingCapture(villagerA);
            assertNull(pendingField.get(null));
        } finally {
            pendingField.set(null, null);
        }
    }
}
