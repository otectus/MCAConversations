package dev.otectus.mcaconversations.compat;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Which need a villager would speak about first, judged over Townstead's per-need readings (plan
 * "Needs and world settings"). Pure: a function of the readings and the collapse flag alone.
 *
 * <p>Townstead 0.8.0 publishes {@code NeedsSnapshot.primaryNeed()} and {@code inCrisis()}, but
 * neither filters {@code NeedLevel.enabled()}, and the primary-need helper measures only shortfall
 * below neutral, so a heat crisis (above neutral) is never selected by it. This policy replaces both
 * and is the only place the decision is made:
 *
 * <ol>
 *   <li>Collapse outranks everything.</li>
 *   <li>Any <em>enabled</em> crisis, heat and cold included, outranks ordinary discomfort; a thermal
 *       crisis is the most immediate danger, then hunger, thirst and energy by how empty they are.</li>
 *   <li>Ordinary discomfort: hunger, thirst and energy below half their scale, by normalised deficit;
 *       temperature from its published band, cold or hot counting, chilly or warm not.</li>
 *   <li>Ties break in a fixed order — hunger, thirst, energy, temperature — so one villager never
 *       flickers between two answers. Hunger first is the pre-1.8.2 rule.</li>
 * </ol>
 *
 * <p>Disabled readings are ignored entirely. A temperature band this build does not recognise is
 * unknown: it can still be outranked, but it stops the villager from being reported as fine.
 * Energy keeps the pre-1.8.2 datapack word {@code fatigue}.
 */
public final class TownsteadNeedPolicy {

    /** The half-scale line below which hunger, thirst or energy is worth mentioning (pre-1.8.2 rule). */
    static final double PRESSING_FRACTION = 0.5;

    private static final List<String> TIE_ORDER = List.of(
            TownsteadNeedLevel.HUNGER, TownsteadNeedLevel.THIRST, TownsteadNeedLevel.ENERGY,
            TownsteadNeedLevel.TEMPERATURE);

    /**
     * @param primary          {@code collapsed}, {@code temperature}, {@code hunger}, {@code thirst},
     *                         {@code fatigue}, another need's path, {@code none}, or {@code unknown}
     * @param crisis           collapsed, or any enabled need in its crisis band
     * @param thermalCrisis    the enabled temperature reading is in crisis
     * @param thermal          the enabled temperature band, when recognised
     * @param thermalUnknown   temperature is enabled but its band is not one this build knows
     */
    public record Assessment(String primary, boolean crisis, boolean thermalCrisis,
                             Optional<TownsteadThermalBand> thermal, boolean thermalUnknown) {

        public static final Assessment UNKNOWN =
                new Assessment("unknown", false, false, Optional.empty(), false);
    }

    private TownsteadNeedPolicy() {
    }

    public static Assessment assess(Map<String, TownsteadNeedLevel> levels, boolean collapsed) {
        if (levels == null) {
            return Assessment.UNKNOWN;
        }
        TownsteadNeedLevel temperature = enabled(levels.get(TownsteadNeedLevel.TEMPERATURE));
        Optional<TownsteadThermalBand> thermal = temperature == null
                ? Optional.empty() : TownsteadThermalBand.of(temperature.band());
        boolean thermalUnknown = temperature != null && thermal.isEmpty();
        boolean thermalCrisis = temperature != null && temperature.crisis();

        boolean anyCrisis = collapsed;
        for (TownsteadNeedLevel level : levels.values()) {
            if (level != null && level.enabled() && level.crisis()) {
                anyCrisis = true;
            }
        }
        if (collapsed) {
            return new Assessment("collapsed", true, thermalCrisis, thermal, thermalUnknown);
        }

        // 2. Crises: thermal first, then the most depleted of the rest, then fixed order.
        if (thermalCrisis) {
            return new Assessment("temperature", true, true, thermal, thermalUnknown);
        }
        String worstCrisis = null;
        double worstCrisisFraction = Double.MAX_VALUE;
        for (String id : ordered(levels)) {
            TownsteadNeedLevel level = enabled(levels.get(id));
            if (level == null || level.isTemperature() || !level.crisis()) {
                continue;
            }
            double fraction = level.fraction();
            if (fraction < worstCrisisFraction) {
                worstCrisisFraction = fraction;
                worstCrisis = id;
            }
        }
        if (worstCrisis != null) {
            return new Assessment(word(worstCrisis), true, false, thermal, thermalUnknown);
        }

        // 3. Ordinary discomfort by normalised severity in (0, 1].
        String worst = null;
        double worstSeverity = 0.0;
        for (String id : ordered(levels)) {
            TownsteadNeedLevel level = enabled(levels.get(id));
            if (level == null) {
                continue;
            }
            double severity;
            if (level.isTemperature()) {
                severity = thermal.map(TownsteadNeedPolicy::thermalSeverity).orElse(0.0);
            } else {
                double fraction = level.fraction();
                severity = fraction < PRESSING_FRACTION ? (PRESSING_FRACTION - fraction) / PRESSING_FRACTION : 0.0;
            }
            if (severity > worstSeverity) {
                worstSeverity = severity;
                worst = id;
            }
        }
        if (worst != null) {
            return new Assessment(word(worst), anyCrisis, false, thermal, thermalUnknown);
        }
        return new Assessment(thermalUnknown ? "unknown" : "none", anyCrisis, false, thermal, thermalUnknown);
    }

    /** Cold or hot is worth a word; freezing or sweltering without Townstead's crisis flag even more. */
    static double thermalSeverity(TownsteadThermalBand band) {
        return switch (band.severity()) {
            case 3 -> 1.0;
            case 2 -> 0.5;
            default -> 0.0;
        };
    }

    /** The pre-1.8.2 datapack vocabulary: energy is still called fatigue. */
    static String word(String needId) {
        return switch (needId) {
            case TownsteadNeedLevel.HUNGER -> "hunger";
            case TownsteadNeedLevel.THIRST -> "thirst";
            case TownsteadNeedLevel.ENERGY -> "fatigue";
            case TownsteadNeedLevel.TEMPERATURE -> "temperature";
            default -> needId.substring(needId.indexOf(':') + 1);
        };
    }

    /** Known needs in tie order, then any other need id Townstead reported, sorted. */
    private static List<String> ordered(Map<String, TownsteadNeedLevel> levels) {
        java.util.ArrayList<String> out = new java.util.ArrayList<>(TIE_ORDER);
        levels.keySet().stream().filter(id -> !TIE_ORDER.contains(id)).sorted().forEach(out::add);
        return out;
    }

    private static TownsteadNeedLevel enabled(TownsteadNeedLevel level) {
        return level != null && level.enabled() ? level : null;
    }
}
