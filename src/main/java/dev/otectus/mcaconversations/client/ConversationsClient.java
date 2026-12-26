package dev.otectus.mcaconversations.client;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * Physical-client setup: installs the sink that decoded choice packets are handed to.
 *
 * <p>Decoding and channel registration are common work — a dedicated server reads the same protocol
 * — but only a client can act on an offer. Installing the handler from here is what lets both S2C
 * packet classes stay free of any {@code client} import, so a dedicated server never has a client
 * class in reach of its class loader at all.
 */
@EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT,
        bus = EventBusSubscriber.Bus.MOD)
public final class ConversationsClient {

    private ConversationsClient() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        net.neoforged.fml.ModList.get().getModContainerById(dev.otectus.mcaconversations.McaConversations.MOD_ID)
                .ifPresent(container -> container.registerExtensionPoint(
                        net.neoforged.neoforge.client.gui.IConfigScreenFactory.class,
                        (mod, parent) -> new dev.otectus.mcaconversations.client.dialogue
                                .ConversationsClientSettingsScreen(parent)));
        event.enqueueWork(() -> ConversationsNetwork.installSink(ClientChoiceMessages.INSTANCE));
        // 1.8.3: villager expressions and attention signals arrive through their own sink.
        event.enqueueWork(() -> ConversationsNetwork.installPresentationSink(ClientPresentation.INSTANCE));
        // 2.0.0: social journal, invitations, correspondence, and shared-activity client sink.
        event.enqueueWork(() -> ConversationsNetwork.installSocialSink(ClientSocialSink.INSTANCE));
        // 2.1.0: protocol 11 dynamic conversational governance audience sink & CINEMATIC extension.
        event.enqueueWork(() -> ConversationsNetwork.installDynamicAudienceSink(
                dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState.INSTANCE));
        event.enqueueWork(() -> dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry.instance()
                .registerCinematicGuiExtension(
                        dev.otectus.mcaconversations.client.kingdoms.KingdomsCinematicExtension.INSTANCE));
        // Townstead 0.8.0+: Townstead draws its own choice numbers, at our display preference. Asked
        // once per client session (the request is last-caller-wins); a no-op without that API.
        event.enqueueWork(dev.otectus.mcaconversations.client.townstead.TownsteadClientV1::installNumberingPolicy);
        // 2.0.3: register Heartstead CINEMATIC UI extension SPI (safe no-op when pueblovivo is absent).
        event.enqueueWork(() -> dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry.instance()
                .registerCinematicGuiExtension(
                        dev.otectus.mcaconversations.client.heartstead.HeartsteadCinematicExtension.INSTANCE));
        event.enqueueWork(() -> dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry.instance()
                .registerCinematicGuiExtension(
                        dev.otectus.mcaconversations.client.socialexpansion.SocialExpansionCinematicExtension.INSTANCE));
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void onRegisterKeyMappings(
            net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent event) {
        dev.otectus.mcaconversations.client.dialogue.ConversationSettingsKeybind.registerMappings(event);
        dev.otectus.mcaconversations.client.journal.SocialJournalKeybind.registerMappings(event);
        dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicDialogueKeybinds.registerMappings(event);
    }
}
