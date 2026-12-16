package dev.otectus.mcaconversations.client.dialogue;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OffscreenDialogueLinesTest {

    @Test
    void aLineIsUnshownUnlessADialogueWindowIsOnDisplay() {
        assertTrue(OffscreenDialogueLines.unshownOn(null));
        assertTrue(OffscreenDialogueLines.unshownOn("net.conczin.mca.client.gui.FamilyTreeScreen"));
        assertTrue(OffscreenDialogueLines.unshownOn("dev.otectus.mcaquests.client.QuestMenuScreen"));

        assertFalse(OffscreenDialogueLines.unshownOn("net.conczin.mca.client.gui.InteractScreen"));
        assertFalse(OffscreenDialogueLines.unshownOn("forge.net.mca.client.gui.InteractScreen"));
        assertFalse(OffscreenDialogueLines.unshownOn(
                "com.aetherianartificer.townstead.client.gui.dialogue.RpgDialogueScreen"));
    }
}
