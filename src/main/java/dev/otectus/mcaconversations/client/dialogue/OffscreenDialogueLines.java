package dev.otectus.mcaconversations.client.dialogue;

import dev.otectus.mcaconversations.client.speech.VillagerChatInterceptor;
import dev.otectus.mcaconversations.compat.mca.McaHandles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

import java.util.UUID;

/**
 * Keeps a villager's line from vanishing when the window it was meant for is not the one on display.
 *
 * <p>The server sends a villager's reply to the dialogue window whenever MCA says the player is
 * interacting. It cannot know that the client has put another screen on top: MCA's family tree, for
 * one, replaces the window and returns to it without telling anybody. MCA's client handler drops a
 * line that arrives then, so this says it in chat, where MCA itself would have sent it.
 */
public final class OffscreenDialogueLines {

    /** Townstead's dialogue window takes these packets itself, through its own hook. */
    private static final String TOWNSTEAD_PREFIX = "com.aetherianartificer.townstead.";

    private OffscreenDialogueLines() {
    }

    /** Whether the open screen, by class name ({@code null} for none), leaves the line unshown. */
    static boolean unshownOn(String screenClassName) {
        return screenClassName == null
                || !screenClassName.endsWith(".client.gui.InteractScreen")
                && !screenClassName.startsWith(TOWNSTEAD_PREFIX);
    }

    /** Handles one of MCA's single-line dialogue packets as it reaches the client. */
    public static void onLine(Object payload) {
        Minecraft minecraft = Minecraft.getInstance();
        Screen current = minecraft.screen;
        if (minecraft.level == null || minecraft.player == null || McaHandles.isSilentQuestion(payload)
                || !unshownOn(current == null ? null : current.getClass().getName())) {
            return;
        }
        Component line = McaHandles.questionText(payload);
        UUID villagerId = ClientChoiceMessages.lastVillagerId();
        if (line == null || line.getString().isBlank() || villagerId == null) {
            return;
        }
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (villagerId.equals(entity.getUUID())) {
                Component chat = Component.empty().append(entity.getDisplayName()).append(": ").append(line);
                VillagerChatInterceptor.armVillagerMessage(villagerId, line, chat, false);
                minecraft.getChatListener().handleSystemMessage(chat, false);
                return;
            }
        }
    }
}
