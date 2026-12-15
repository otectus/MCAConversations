package dev.otectus.mcaconversations.api.v1.model;

import net.minecraft.network.chat.Component;

import java.util.Set;
import java.util.UUID;

/**
 * Pure snapshot of the active interaction session passed to {@code CinematicGuiExtensionSpi} providers.
 */
public record CinematicExtensionContext(
        UUID villagerId,
        Component villagerName,
        String activeLayout,
        String activeQuestionId,
        Set<String> constraints,
        boolean inDialogue,
        boolean inGroupConversation) {

    public CinematicExtensionContext {
        villagerName = villagerName == null ? Component.empty() : villagerName;
        activeLayout = activeLayout == null ? "" : activeLayout;
        activeQuestionId = activeQuestionId == null ? "" : activeQuestionId;
        constraints = constraints == null ? Set.of() : Set.copyOf(constraints);
    }
}
