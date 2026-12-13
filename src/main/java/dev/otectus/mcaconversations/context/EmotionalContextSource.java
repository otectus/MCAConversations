package dev.otectus.mcaconversations.context;

import dev.otectus.mcaconversations.api.v1.model.EmotionalStateView;
import dev.otectus.mcaconversations.social.emotion.EmotionEngine;
import dev.otectus.mcaconversations.social.emotion.EmotionalState;

import java.util.List;

/**
 * Exposes lazy, cause-backed emotional context for conversational evaluation.
 */
public final class EmotionalContextSource implements ConversationContextSource {

    public static final String ID = "emotion";

    private static final List<ContextKey<?>> DECLARES = List.of(
            ContextKeys.EMOTION_DOMINANT,
            ContextKeys.EMOTION_INTENSITY_BAND,
            ContextKeys.EMOTION_VALENCE,
            ContextKeys.EMOTION_CAUSE);

    @Override
    public String id() {
        return ID;
    }

    @Override
    public List<ContextKey<?>> declares() {
        return DECLARES;
    }

    @Override
    public boolean isAvailable(ContextRequest request) {
        return request.villager() != null;
    }

    @Override
    public void contribute(ContextSnapshotBuilder builder, ContextRequest request) {
        if (request.villager() == null) {
            builder.allUnavailable(DECLARES);
            builder.reportCapability(ContextCapabilities.Status.ABSENT, "no villager");
            return;
        }
        EmotionalStateView view = EmotionEngine.evaluate(request.villager().getServer(), request.villager());
        builder.put(ContextKeys.EMOTION_DOMINANT, view.dominantEmotion());
        String band = view.intensity() >= 0.65F ? "strong"
                : view.intensity() >= 0.35F ? "moderate" : "mild";
        builder.put(ContextKeys.EMOTION_INTENSITY_BAND, band);
        String valence = EmotionalState.byKey(view.dominantEmotion())
                .map(s -> s.valence().name().toLowerCase(java.util.Locale.ROOT))
                .orElse("neutral");
        builder.put(ContextKeys.EMOTION_VALENCE, valence);
        if (view.primaryCauseKey().isBlank()) {
            builder.unknown(ContextKeys.EMOTION_CAUSE);
        } else {
            builder.put(ContextKeys.EMOTION_CAUSE, view.primaryCauseKey());
        }
        builder.reportCapability(ContextCapabilities.Status.READY, "");
    }
}
