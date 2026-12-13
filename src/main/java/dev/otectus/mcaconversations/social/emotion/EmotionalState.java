package dev.otectus.mcaconversations.social.emotion;

import java.util.Locale;
import java.util.Optional;

/**
 * Fourteen bounded temporary emotional states supporting cause-backed intensity and half-life decay.
 */
public enum EmotionalState {
    HAPPINESS("happiness", Valence.POSITIVE, 1.5D),
    EXCITEMENT("excitement", Valence.POSITIVE, 0.75D),
    CONTENTMENT("contentment", Valence.POSITIVE, 2.0D),
    FATIGUE("fatigue", Valence.NEGATIVE, 0.75D),
    STRESS("stress", Valence.NEGATIVE, 1.25D),
    FRUSTRATION("frustration", Valence.NEGATIVE, 1.0D),
    CONCERN("concern", Valence.NEGATIVE, 1.5D),
    GRIEF("grief", Valence.NEGATIVE, 5.0D),
    EMBARRASSMENT("embarrassment", Valence.NEGATIVE, 0.5D),
    LONELINESS("loneliness", Valence.NEGATIVE, 2.5D),
    FEAR("fear", Valence.NEGATIVE, 0.5D),
    PRIDE("pride", Valence.POSITIVE, 2.0D),
    RELIEF("relief", Valence.POSITIVE, 1.0D),
    ANTICIPATION("anticipation", Valence.NEUTRAL, 1.5D);

    public enum Valence {
        POSITIVE,
        NEGATIVE,
        NEUTRAL
    }

    private final String key;
    private final Valence valence;
    private final double halfLifeDays;

    EmotionalState(String key, Valence valence, double halfLifeDays) {
        this.key = key;
        this.valence = valence;
        this.halfLifeDays = halfLifeDays;
    }

    public String key() {
        return key;
    }

    public Valence valence() {
        return valence;
    }

    public double halfLifeDays() {
        return halfLifeDays;
    }

    public double halfLifeTicks() {
        return halfLifeDays * 24_000.0D;
    }

    public static Optional<EmotionalState> byKey(String key) {
        if (key == null) {
            return Optional.empty();
        }
        String norm = key.trim().toLowerCase(Locale.ROOT);
        for (EmotionalState state : values()) {
            if (state.key.equals(norm)) {
                return Optional.of(state);
            }
        }
        return Optional.empty();
    }
}
