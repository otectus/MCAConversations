package dev.otectus.mcaconversations.client.socialexpansion;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.api.v1.model.CinematicExtensionContext;
import dev.otectus.mcaconversations.api.v1.model.CinematicHeaderActionSpec;
import dev.otectus.mcaconversations.api.v1.spi.CinematicGuiExtensionSpi;
import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicTextures;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Exposes one validated contextual header shortcut inside CINEMATIC dialogue to open the
 * villager's native Social Expansion contact screen only when the player holds a required device.
 */
public final class SocialExpansionCinematicExtension implements CinematicGuiExtensionSpi {

    public static final SocialExpansionCinematicExtension INSTANCE = new SocialExpansionCinematicExtension();

    public static final ResourceLocation ID = ResourceLocation.tryBuild("mcaconversations", "social_expansion");
    private static final ResourceLocation HDR_OPEN_CONTACT =
            ResourceLocation.tryBuild("mcaconversations", "social_expansion_open_contact");

    private SocialExpansionCinematicExtension() {
    }

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Override
    public List<CinematicHeaderActionSpec> headerActions(CinematicExtensionContext context) {
        if (context == null || context.villagerId() == null || !context.inDialogue()
                || !SocialExpansionClientBridge.isLoaded()
                || !McaConversationsConfig.socialExpansionEnabled()
                || !McaConversationsConfig.socialExpansionContextualContactRoute()
                || !McaConversationsConfig.socialExpansionShowContextualAction()
                || SocialExpansionClientBridge.heldDeviceInterfaceId() < 0) {
            return List.of();
        }
        CinematicTextures.Icon icon = CinematicTextures.Icon.CONVERSATIONS;
        return List.of(new CinematicHeaderActionSpec(
                HDR_OPEN_CONTACT,
                Component.translatable("gui.mcaconversations.social_expansion.open_contact"),
                CinematicTextures.ICONS,
                icon.u(), icon.v(), 32, 32,
                CinematicTextures.ICON_ATLAS_SIZE, CinematicTextures.ICON_ATLAS_SIZE,
                false,
                65));
    }

    @Override
    public boolean invokeHeaderAction(ResourceLocation actionId, CinematicExtensionContext context) {
        if (!HDR_OPEN_CONTACT.equals(actionId) || context == null || context.villagerId() == null) {
            return false;
        }
        return SocialExpansionClientBridge.requestOpenNativeContact(context.villagerId());
    }
}
