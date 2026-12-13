package dev.otectus.mcaconversations.client.journal;

import com.mojang.blaze3d.platform.InputConstants;
import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import dev.otectus.mcaconversations.network.SocialJournalActionC2SPacket;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.Optional;

/**
 * Keybind ({@code J} by default, rebindable) opening the restrained social journal screen.
 */
@Mod.EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT)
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
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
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
