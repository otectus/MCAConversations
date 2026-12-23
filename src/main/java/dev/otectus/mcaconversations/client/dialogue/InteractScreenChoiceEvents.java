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
 * <p>Sponge Mixin {@code @Inject} only matches methods declared directly on the target class, never
 * inherited {@code Screen} methods. Forwarding {@code CharacterTyped}, {@code KeyReleased},
 * {@code MouseButtonReleased}, {@code MouseDragged}, and {@code Closing} through Forge screen
 * events ensures typing into Kingdoms dynamic audience inputs, scrollbar dragging/releasing, key
 * release tracking, and screen-replacement teardown fire reliably across every MCA version.
 */
@Mod.EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT)
public final class InteractScreenChoiceEvents {

    private InteractScreenChoiceEvents() {
    }

    @SubscribeEvent
    public static void onCharacterTyped(ScreenEvent.CharacterTyped.Pre event) {
        if (event.getScreen() instanceof InteractScreenChoiceHost host
                && host.mcaconversations$onCharTyped(event.getCodePoint(), event.getModifiers())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onKeyReleased(ScreenEvent.KeyReleased.Pre event) {
        if (event.getScreen() instanceof InteractScreenChoiceHost host) {
            host.mcaconversations$onKeyReleased(event.getKeyCode(), event.getScanCode(), event.getModifiers());
        }
    }

    @SubscribeEvent
    public static void onMouseButtonReleased(ScreenEvent.MouseButtonReleased.Pre event) {
        if (event.getScreen() instanceof InteractScreenChoiceHost host
                && host.mcaconversations$onMouseReleased(event.getMouseX(), event.getMouseY(), event.getButton())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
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
