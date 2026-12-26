package dev.otectus.mcaconversations.client.dialogue;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Client-side {@link ScreenEvent} router for MCA's {@code InteractScreen}.
 *
 * <p>Forwards inherited {@code Screen} callbacks ({@code CharacterTyped}, {@code KeyReleased},
 * {@code MouseButtonReleased}, {@code MouseDragged}, and {@code Closing}) reliably across MCA
 * versions, and intercepts pointer/scroll/keyboard input at {@link EventPriority#HIGH} while
 * exclusive modals ("Kingdom Affairs" or in-place "Conversation Settings") are open so no
 * underlying MCA button, dialogue choice, shortcut, or third-party screen listener can execute
 * behind the modal.
 */
@Mod.EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT)
public final class InteractScreenChoiceEvents {

    private InteractScreenChoiceEvents() {
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onMouseButtonPressed(ScreenEvent.MouseButtonPressed.Pre event) {
        if (event.getScreen() instanceof InteractScreenChoiceHost host) {
            if (host.mcaconversations$isNativeSettingsOpen()
                    && host.mcaconversations$onNativeSettingsMouseClicked(
                            event.getMouseX(), event.getMouseY(), event.getButton())) {
                event.setCanceled(true);
                return;
            }
            if (host.mcaconversations$isKingdomsOverlayOpen()
                    && host.mcaconversations$onKingdomsMouseClicked(
                            event.getMouseX(), event.getMouseY(), event.getButton())) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onMouseScrolled(ScreenEvent.MouseScrolled.Pre event) {
        if (event.getScreen() instanceof InteractScreenChoiceHost host) {
            if (host.mcaconversations$isNativeSettingsOpen()
                    && host.mcaconversations$onNativeSettingsMouseScrolled(
                            event.getMouseX(), event.getMouseY(), event.getScrollDelta())) {
                event.setCanceled(true);
                return;
            }
            if (host.mcaconversations$isKingdomsOverlayOpen()
                    && host.mcaconversations$onKingdomsMouseScrolled(
                            event.getMouseX(), event.getMouseY(), event.getScrollDelta())) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onKeyPressed(ScreenEvent.KeyPressed.Pre event) {
        if (event.getScreen() instanceof InteractScreenChoiceHost host) {
            if (host.mcaconversations$isNativeSettingsOpen()
                    && host.mcaconversations$onNativeSettingsKeyPressed(
                            event.getKeyCode(), event.getScanCode(), event.getModifiers())) {
                event.setCanceled(true);
                return;
            }
            if (host.mcaconversations$isKingdomsOverlayOpen()
                    && host.mcaconversations$onKingdomsKeyPressed(
                            event.getKeyCode(), event.getScanCode(), event.getModifiers())) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onCharacterTyped(ScreenEvent.CharacterTyped.Pre event) {
        if (event.getScreen() instanceof InteractScreenChoiceHost host
                && host.mcaconversations$onCharTyped(event.getCodePoint(), event.getModifiers())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onKeyReleased(ScreenEvent.KeyReleased.Pre event) {
        if (event.getScreen() instanceof InteractScreenChoiceHost host
                && host.mcaconversations$onKeyReleased(
                        event.getKeyCode(), event.getScanCode(), event.getModifiers())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onMouseButtonReleased(ScreenEvent.MouseButtonReleased.Pre event) {
        if (event.getScreen() instanceof InteractScreenChoiceHost host
                && host.mcaconversations$onMouseReleased(event.getMouseX(), event.getMouseY(), event.getButton())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onMouseDragged(ScreenEvent.MouseDragged.Pre event) {
        if (event.getScreen() instanceof InteractScreenChoiceHost host
                && host.mcaconversations$onMouseDragged(
                        event.getMouseX(), event.getMouseY(), event.getMouseButton(),
                        event.getDragX(), event.getDragY())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onScreenClosing(ScreenEvent.Closing event) {
        if (event.getScreen() instanceof InteractScreenChoiceHost host) {
            host.mcaconversations$onScreenClosing();
        }
    }
}
