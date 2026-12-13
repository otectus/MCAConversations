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
}
