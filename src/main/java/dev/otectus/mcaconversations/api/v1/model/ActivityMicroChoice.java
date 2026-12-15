package dev.otectus.mcaconversations.api.v1.model;

/**
 * Lightweight conversational beat or tactical option presented inside an active shared activity.
 */
public record ActivityMicroChoice(
        String choiceId,
        String labelKey,
        String outcomeTag,
        float warmthDelta) {

    public ActivityMicroChoice {
        choiceId = choiceId == null ? "" : choiceId.trim();
        labelKey = labelKey == null ? "" : labelKey.trim();
        outcomeTag = outcomeTag == null ? "" : outcomeTag.trim();
        warmthDelta = Float.isFinite(warmthDelta)
                ? Math.max(-0.5F, Math.min(0.5F, warmthDelta))
                : 0.0F;
    }
}
