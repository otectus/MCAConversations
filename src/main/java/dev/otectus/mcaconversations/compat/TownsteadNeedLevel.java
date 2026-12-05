package dev.otectus.mcaconversations.compat;

import java.util.Locale;

/**
 * One Townstead need reading on its own scale, copied field for field from Townstead's public
 * {@code NeedLevel} (API v1) so nothing Townstead-owned crosses into the rest of the mod.
 *
 * <p>{@link #band()} is Townstead's own word for where the reading sits ({@code hungry},
 * {@code chilly}, {@code drowsy}), {@link #crisis()} is true when that band is the one Townstead
 * treats as an emergency, and {@link #enabled()} is false when the need is switched off or not
 * simulated. Townstead 0.8.0 computes {@code enabled} from its world switches and, for temperature,
 * from whether the body carries a temperature at all; a Root or life stage that suppresses a need
 * is <em>not</em> reflected here (the plan's "effective need semantics" upstream request), so content
 * never claims knowledge of that suppression.
 *
 * <p>Energy is published as energy, higher being better. Temperature is not a "higher is
 * healthier" meter: read it through {@link TownsteadThermalBand}, never through {@link #fraction()}.
 */
public record TownsteadNeedLevel(String needId, int value, int min, int max, int neutral, String band,
                                 boolean crisis, boolean enabled) {

    public static final String HUNGER = "townstead:hunger";
    public static final String THIRST = "townstead:thirst";
    public static final String ENERGY = "townstead:energy";
    public static final String TEMPERATURE = "townstead:temperature";

    public TownsteadNeedLevel {
        needId = needId == null ? "" : needId;
        band = band == null ? "" : band.trim().toLowerCase(Locale.ROOT);
    }

    /** The reading as a share of its scale, 0 at {@link #min()} and 1 at {@link #max()}. */
    public double fraction() {
        int range = max - min;
        if (range <= 0) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, (value - min) / (double) range));
    }

    /** How far the reading sits below neutral, as a share of the scale; zero at or above it. */
    public double shortfall() {
        int range = max - min;
        if (range <= 0) {
            return 0.0;
        }
        return Math.max(0.0, (neutral - value) / (double) range);
    }

    public boolean isTemperature() {
        return TEMPERATURE.equals(needId);
    }
}
