package dev.otectus.mcaconversations.compat;

import javax.annotation.Nullable;

/**
 * One need as read at one moment, with its provenance.
 *
 * <p>A need reading can be in four states, and only one of them supports a claim about the villager.
 * {@link ReadState#KNOWN_ENABLED} is the only one that carries a usable value. A disabled need's stored
 * number is a sentinel, an unavailable one was never read, and a malformed one (an empty or
 * inconsistent scale) is not trusted. None of the other three may be read as comfort, recovery or
 * distress. Two samples may be compared only when both are known and enabled, came from the same
 * source and were read in the same Townstead generation ({@link #comparableTo}). Any other change of
 * source silently rebaselines.
 */
public record NeedSample(String needId, Source source, ReadState readState, int value, int min, int max,
                         int neutral, String band, boolean crisis, long observedTick, long generation) {

    /** Where the reading came from: API v1 per-need levels, or the classic fixed-scale fields. */
    public enum Source { DYNAMIC, CLASSIC, NONE }

    public enum ReadState { KNOWN_ENABLED, DISABLED, UNAVAILABLE, MALFORMED }

    public NeedSample {
        needId = needId == null ? "" : needId;
        band = band == null ? "" : band;
    }

    public static NeedSample unavailable(String needId, long tick, long generation) {
        return new NeedSample(needId, Source.NONE, ReadState.UNAVAILABLE, 0, 0, 0, 0, "", false, tick, generation);
    }

    /** True only for a reading that may support a claim. */
    public boolean usable() {
        return readState == ReadState.KNOWN_ENABLED;
    }

    /** Whether a change from {@code earlier} to this sample means anything. */
    public boolean comparableTo(@Nullable NeedSample earlier) {
        return earlier != null && usable() && earlier.usable() && source == earlier.source
                && generation == earlier.generation && needId.equals(earlier.needId)
                && min == earlier.min && max == earlier.max;
    }

    /**
     * The reading as a share of its scale, higher meaning better off (fed, watered, rested). Only
     * meaningful for {@link #usable()} samples.
     */
    public double wellbeing() {
        int range = max - min;
        if (range <= 0) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, (value - min) / (double) range));
    }

    /** Pure: one need from a needs view, as read at {@code tick} in {@code generation}. */
    public static NeedSample of(TownsteadNeedsView needs, String needId, long tick, long generation) {
        if (needs == null || !needs.known()) {
            return unavailable(needId, tick, generation);
        }
        if (needs.dynamic()) {
            TownsteadNeedLevel level = needs.levels().get(needId);
            if (level == null) {
                return unavailable(needId, tick, generation);
            }
            if (!level.enabled()) {
                return new NeedSample(needId, Source.DYNAMIC, ReadState.DISABLED, 0, level.min(), level.max(),
                        level.neutral(), level.band(), false, tick, generation);
            }
            boolean malformed = level.max() <= level.min() || level.value() < level.min() || level.value() > level.max();
            return new NeedSample(needId, Source.DYNAMIC, malformed ? ReadState.MALFORMED : ReadState.KNOWN_ENABLED,
                    level.value(), level.min(), level.max(), level.neutral(), level.band(), level.crisis(), tick,
                    generation);
        }
        if (!needs.needEnabled(needId)) {
            return new NeedSample(needId, Source.CLASSIC, ReadState.DISABLED, 0, 0, 0, 0, "", false, tick, generation);
        }
        return switch (needId) {
            case TownsteadNeedLevel.HUNGER -> classic(needId, needs.hunger(), TownsteadNeedsView.MAX_HUNGER,
                    needs.hungerBucket(), needs.hunger() <= TownsteadNeedsView.HUNGER_EMERGENCY, tick, generation);
            case TownsteadNeedLevel.THIRST -> classic(needId, needs.thirst(), TownsteadNeedsView.MAX_THIRST,
                    needs.thirstBucket(), needs.thirst() <= TownsteadNeedsView.THIRST_EMERGENCY, tick, generation);
            case TownsteadNeedLevel.ENERGY -> classic(needId, needs.energy(), TownsteadNeedsView.MAX_FATIGUE,
                    needs.fatigueBucket(), needs.fatigue() >= TownsteadNeedsView.FATIGUE_EXHAUSTED, tick, generation);
            default -> unavailable(needId, tick, generation);
        };
    }

    private static NeedSample classic(String needId, int value, int max, String band, boolean crisis,
                                      long tick, long generation) {
        boolean malformed = value < 0 || value > max;
        return new NeedSample(needId, Source.CLASSIC, malformed ? ReadState.MALFORMED : ReadState.KNOWN_ENABLED,
                value, 0, max, max, band, crisis, tick, generation);
    }
}
