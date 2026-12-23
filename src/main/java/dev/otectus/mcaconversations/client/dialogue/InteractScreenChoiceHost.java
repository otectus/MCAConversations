package dev.otectus.mcaconversations.client.dialogue;

/**
 * Client-only dispatch contract implemented by {@code InteractScreenChoiceMixin} so NeoForge
 * {@code ScreenEvent} listeners can forward inherited {@code Screen} callbacks that MCA's
 * {@code InteractScreen} does not override consistently across versions ({@code charTyped},
 * {@code keyReleased}, {@code mouseReleased}, {@code mouseDragged}, and {@code removed}/{@code Closing}).
 */
public interface InteractScreenChoiceHost {

    boolean mcaconversations$onCharTyped(char codePoint, int modifiers);

    void mcaconversations$onKeyReleased(int keyCode, int scanCode, int modifiers);

    boolean mcaconversations$onMouseReleased(double mouseX, double mouseY, int button);

    boolean mcaconversations$onMouseDragged(double mouseX, double mouseY, int button,
                                            double dragX, double dragY);

    void mcaconversations$onScreenClosing();
}
