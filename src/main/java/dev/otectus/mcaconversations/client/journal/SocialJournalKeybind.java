package dev.otectus.mcaconversations.client.journal;

import com.mojang.blaze3d.platform.InputConstants;
import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import dev.otectus.mcaconversations.network.SocialJournalActionC2SPacket;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

import java.util.Optional;

/**
 * Keybind ({@code J} by default, rebindable) opening the restrained social journal screen.
 */
@EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT)
public final class SocialJournalKeybind {

    public static final KeyMapping OPEN_JOURNAL = new KeyMapping(
            "key.mcaconversations.open_journal",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_J,
            "key.categories.mcaconversations");

    private SocialJournalKeybind() {
    }

    public static void registerMappings(RegisterKeyMappingsEvent event) {
        event.register(OPEN_JOURNAL);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null || mc.screen != null
                || !McaConversationsConfig.socialJournalEnabled()) {
            return;
        }
        while (OPEN_JOURNAL.consumeClick()) {
            ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                    SocialJournalActionC2SPacket.Action.REQUEST_SYNC,
                    Optional.empty(),
                    ""));
            mc.setScreen(new SocialJournalScreen(0));
        }
    }
}
