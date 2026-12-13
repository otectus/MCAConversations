package dev.otectus.mcaconversations.api.v1.model;

import java.util.Map;
import java.util.UUID;

/**
 * Immutable snapshot of an NPC's lazily evaluated emotional context.
 */
public record EmotionalStateView(
        UUID villagerId,
        String dominantEmotion,
        float intensity,
        Map<String, Float> activeEmotions,
        String primaryCauseKey,
        long updatedGameDay,
        boolean panicking,
        boolean grieving) {

    public EmotionalStateView {
        dominantEmotion = dominantEmotion == null ? "contentment" : dominantEmotion;
        activeEmotions = activeEmotions == null ? Map.of() : Map.copyOf(activeEmotions);
        primaryCauseKey = primaryCauseKey == null ? "" : primaryCauseKey;
    }
}
