package dev.otectus.mcaconversations.compat;

import java.util.List;
import java.util.Locale;

/**
 * Normalised Heartstead villager needs (`0..100`), humor, emotion, and active moodlets (`Animo`).
 */
public record HeartsteadNeedsView(
        float hunger,
        float energy,
        float social,
        float fun,
        float comfort,
        int humor,
        String emotion,
        boolean emotionPositive,
        String lowestNeed,
        float lowestValue,
        List<Moodlet> moodlets,
        boolean townsteadNeedsActive,
        boolean known) {

    public record Moodlet(
            String id,
            String text,
            String icon,
            int value,
            boolean positive) {
        public Moodlet {
            id = id == null ? "" : id;
            text = text == null ? "" : text;
            icon = icon == null ? "" : icon;
        }
    }

    public static final HeartsteadNeedsView EMPTY = new HeartsteadNeedsView(
            80.0F, 85.0F, 70.0F, 70.0F, 80.0F,
            0, "neutral", false, "none", 100.0F,
            List.of(), false, false);

    public HeartsteadNeedsView {
        emotion = emotion == null || emotion.isBlank() ? "neutral" : emotion.toLowerCase(Locale.ROOT);
        lowestNeed = lowestNeed == null || lowestNeed.isBlank() ? "none" : lowestNeed.toLowerCase(Locale.ROOT);
        moodlets = moodlets == null ? List.of() : List.copyOf(moodlets);
    }

    public float valueOf(String need) {
        if (need == null) {
            return 100.0F;
        }
        return switch (need.trim().toLowerCase(Locale.ROOT)) {
            case "hunger", "hambre" -> hunger;
            case "energy", "energia" -> energy;
            case "social" -> social;
            case "fun", "diversion" -> fun;
            case "comfort", "comodidad" -> comfort;
            default -> 100.0F;
        };
    }

    public static String bandFor(float value) {
        if (value < 15.0F) {
            return "critical";
        }
        if (value < 30.0F) {
            return "low";
        }
        if (value < 65.0F) {
            return "moderate";
        }
        return "high";
    }

    public boolean hasCrisis() {
        return known && lowestValue < 20.0F;
    }

    public boolean hasLowNeed() {
        return known && lowestValue < 30.0F;
    }
}
