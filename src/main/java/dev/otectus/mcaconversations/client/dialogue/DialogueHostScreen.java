package dev.otectus.mcaconversations.client.dialogue;

/**
 * Implemented by host-screen mixins whose {@code onClose()} requires an explicit signal to accept
 * a server-initiated termination (for example Townstead's {@code RpgDialogueScreen}, which guards
 * {@code onClose()} behind {@code userInitiatedClose}).
 */
public interface DialogueHostScreen {

    void mcaconversations$closeFromServer();
}
