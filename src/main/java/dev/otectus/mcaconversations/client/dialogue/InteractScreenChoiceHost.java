package dev.otectus.mcaconversations.client.dialogue;

/**
 * Client-only dispatch contract implemented by {@code InteractScreenChoiceMixin} so loader
 * {@code ScreenEvent} listeners can forward inherited {@code Screen} callbacks that MCA's
 * {@code InteractScreen} does not override consistently across versions ({@code charTyped},
 * {@code keyReleased}, {@code mouseReleased}, {@code mouseDragged}, and {@code removed}/{@code Closing}),
 * and give exclusive modal overlays ("Kingdom Affairs" and in-place "Conversation Settings")
 * high-priority input interception while open.
 */
public interface InteractScreenChoiceHost {

    boolean mcaconversations$isKingdomsOverlayOpen();

    boolean mcaconversations$onKingdomsMouseClicked(double mouseX, double mouseY, int button);

    boolean mcaconversations$onKingdomsMouseScrolled(double mouseX, double mouseY, double delta);

    boolean mcaconversations$onKingdomsKeyPressed(int keyCode, int scanCode, int modifiers);

    boolean mcaconversations$isNativeSettingsOpen();

    boolean mcaconversations$onNativeSettingsMouseClicked(double mouseX, double mouseY, int button);

    boolean mcaconversations$onNativeSettingsMouseScrolled(double mouseX, double mouseY, double delta);

    boolean mcaconversations$onNativeSettingsKeyPressed(int keyCode, int scanCode, int modifiers);

    boolean mcaconversations$toggleSettingsUi();

    boolean mcaconversations$isTextEntryActive();

    boolean mcaconversations$onCharTyped(char codePoint, int modifiers);

    boolean mcaconversations$onKeyReleased(int keyCode, int scanCode, int modifiers);

    boolean mcaconversations$onMouseReleased(double mouseX, double mouseY, int button);

    boolean mcaconversations$onMouseDragged(double mouseX, double mouseY, int button,
                                            double dragX, double dragY);

    void mcaconversations$onScreenClosing();
}
