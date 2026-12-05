package dev.otectus.mcaconversations.compat;

import java.util.Locale;
import java.util.Optional;

/**
 * Townstead's seven published body-temperature bands, coldest first (Townstead 0.8.0
 * {@code TemperatureData.Tier}, lowercased into {@code NeedLevel.band}).
 *
 * <p>Temperature is the one need where "more" is not "better", so a band is the only safe reading:
 * the scale's neutral point is a human body temperature and Townstead's own thresholds differ per
 * Root. An unrecognised band name is <em>unknown</em> ({@link #of} answers empty), never comfortable.
 */
public enum TownsteadThermalBand {
    FREEZING(-3),
    COLD(-2),
    CHILLY(-1),
    COMFORTABLE(0),
    WARM(1),
    HOT(2),
    SWELTERING(3);

    private final int offset;

    TownsteadThermalBand(int offset) {
        this.offset = offset;
    }

    /** The band Townstead named, or empty for a name this build does not know. */
    public static Optional<TownsteadThermalBand> of(String band) {
        if (band == null || band.isBlank()) {
            return Optional.empty();
        }
        String id = band.trim().toLowerCase(Locale.ROOT);
        for (TownsteadThermalBand value : values()) {
            if (value.id().equals(id)) {
                return Optional.of(value);
            }
        }
        return Optional.empty();
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** 0 comfortable, 1 chilly or warm, 2 cold or hot, 3 freezing or sweltering. */
    public int severity() {
        return Math.abs(offset);
    }

    /** {@code cold}, {@code hot} or {@code comfortable}. */
    public String side() {
        return offset < 0 ? "cold" : offset > 0 ? "hot" : "comfortable";
    }
}
