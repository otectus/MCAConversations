package dev.otectus.mcaconversations.api.v1.spi;

import dev.otectus.mcaconversations.api.v1.model.CinematicCategorySpec;
import dev.otectus.mcaconversations.api.v1.model.CinematicExtensionContext;
import dev.otectus.mcaconversations.api.v1.model.CinematicHeaderActionSpec;
import dev.otectus.mcaconversations.api.v1.model.CinematicNotificationSpec;
import dev.otectus.mcaconversations.api.v1.model.CinematicOptionSpec;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;

/**
 * Public client-extension SPI for contributing categories, contextual options, header actions,
 * supplemental drawers, and notifications to the CINEMATIC dialogue interface without importing
 * any internal or client-specific engine class.
 */
public interface CinematicGuiExtensionSpi {

    ResourceLocation id();

    default List<CinematicCategorySpec> categories(CinematicExtensionContext context) {
        return List.of();
    }

    default List<CinematicOptionSpec> options(CinematicExtensionContext context) {
        return List.of();
    }

    default boolean invokeOption(ResourceLocation optionId, CinematicExtensionContext context) {
        return false;
    }

    default List<CinematicHeaderActionSpec> headerActions(CinematicExtensionContext context) {
        return List.of();
    }

    default boolean invokeHeaderAction(ResourceLocation actionId, CinematicExtensionContext context) {
        return false;
    }

    default Optional<List<Component>> supplementalPanelLines(
            ResourceLocation panelId, CinematicExtensionContext context) {
        return Optional.empty();
    }

    default List<CinematicNotificationSpec> notifications(CinematicExtensionContext context) {
        return List.of();
    }
}
