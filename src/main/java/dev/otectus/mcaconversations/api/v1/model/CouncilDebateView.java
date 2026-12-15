package dev.otectus.mcaconversations.api.v1.model;

import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;

/**
 * Read-only view of an active civic council debate supplied by political/kingdom companion mods.
 */
public record CouncilDebateView(
        String debateId,
        Optional<String> settlementId,
        ResourceLocation subjectTag,
        String motionKey,
        List<String> activeFactions,
        long openedBusinessDay,
        boolean activeSession) {

    public CouncilDebateView {
        debateId = debateId == null ? "" : debateId.trim();
        settlementId = settlementId == null ? Optional.empty() : settlementId;
        motionKey = motionKey == null ? "" : motionKey.trim();
        activeFactions = activeFactions == null ? List.of() : List.copyOf(activeFactions);
        openedBusinessDay = Math.max(0L, openedBusinessDay);
    }
}
