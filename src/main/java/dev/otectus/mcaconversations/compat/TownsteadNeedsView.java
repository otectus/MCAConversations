package dev.otectus.mcaconversations.compat;

import java.util.Map;
import java.util.Optional;

/**
 * A villager's Townstead needs, normalised into Conversations' own vocabulary (Townstead spec 5.2).
 *
 * <p>Field-for-field Townstead's public {@code TownsteadNeedsSnapshot}, plus the three semantic
 * buckets the spec asks for. Dialogue should say "you look exhausted", never "your fatigue is 18", so
 * a line is authored against a band and stays correct if the numbers move underneath it.
 *
 * <h2>Two ways in, one view</h2>
 *
 * <p>The legacy adapter (Townstead 0.7.x) fills the nine classic fields and nothing else. The API v1
 * adapter (Townstead 0.8.0) also fills {@link #levels()}: every need Townstead registers, each with
 * its own scale, band, crisis flag and enabled flag, temperature included. Energy is published by v1
 * as energy (higher is better); it is converted to the legacy {@link #fatigue()} at the adapter
 * boundary only, so every pre-1.8.2 datapack field keeps its meaning. With levels present,
 * {@link #primaryNeed()} and {@link #inCrisis()} come from {@link TownsteadNeedPolicy}, which ignores
 * disabled needs and recognises heat and cold crises.
 *
 * <h2>Unknown is not healthy</h2>
 *
 * <p>{@link #known()} is false for {@link #EMPTY} and for any read that failed. An unknown view
 * reports {@code unknown} as its primary need and is never in crisis and never "stable": nothing is
 * claimed about a villager that could not be read. The raw {@code *Bucket()} methods still compute
 * from the numbers for diagnostics; content reads the enabled-aware {@code *State()} forms.
 *
 * <h2>The three classic scales are not the same scale</h2>
 *
 * <p>Townstead runs hunger over <b>0 to 100</b> and thirst and fatigue over <b>0 to 20</b>, so a raw
 * comparison between them is meaningless and a threshold copied from one to another is a bug.
 * {@code TownsteadBindingProbeTest} pins every constant below against the real jar.
 *
 * <p>One gap is deliberate: Townstead distinguishes {@code RESTED} from {@code ALERT}, but publishes
 * no constant for the boundary between them, so {@link #fatigueBucket()} reports {@code rested} for
 * both rather than guessing where it falls.
 */
public record TownsteadNeedsView(
        int hunger,
        float saturation,
        float hungerExhaustion,
        int thirst,
        int quenched,
        float thirstExhaustion,
        int fatigue,
        boolean collapsed,
        boolean gated,
        Map<String, TownsteadNeedLevel> levels,
        boolean known) {

    /** Townstead {@code HungerData.MAX_HUNGER}. */
    public static final int MAX_HUNGER = 100;
    /** Townstead {@code ThirstData.MAX_THIRST}. */
    public static final int MAX_THIRST = 20;
    /** Townstead {@code FatigueData.MAX_FATIGUE}, and so the zero point for {@link #energy()}. */
    public static final int MAX_FATIGUE = 20;

    /** Townstead {@code HungerData.EMERGENCY_THRESHOLD}. */
    public static final int HUNGER_EMERGENCY = 25;
    /** Townstead {@code HungerData.ADEQUATE_THRESHOLD}. */
    public static final int HUNGER_ADEQUATE = 50;
    /** Townstead {@code HungerData.DINNER_THRESHOLD}. */
    public static final int HUNGER_DINNER = 60;
    /** Townstead {@code HungerData.BREAKFAST_THRESHOLD}. */
    public static final int HUNGER_BREAKFAST = 80;

    /** Townstead {@code ThirstData.EMERGENCY_THRESHOLD}. */
    public static final int THIRST_EMERGENCY = 4;
    /** Townstead {@code ThirstData.ADEQUATE_THRESHOLD}. */
    public static final int THIRST_ADEQUATE = 12;
    /** Townstead {@code ThirstData.BREAKFAST_THRESHOLD}. */
    public static final int THIRST_BREAKFAST = 16;
    /** Townstead {@code ThirstData.SATIETY_THRESHOLD}. */
    public static final int THIRST_SATIETY = 18;

    /** Townstead {@code FatigueData.TIRED_THRESHOLD}. */
    public static final int FATIGUE_TIRED = 8;
    /** Townstead {@code FatigueData.DROWSY_THRESHOLD}. */
    public static final int FATIGUE_DROWSY = 12;
    /** Townstead {@code FatigueData.EXHAUSTED_THRESHOLD}. */
    public static final int FATIGUE_EXHAUSTED = 16;

    /** The word a disabled need answers in context and datapack fields. */
    public static final String DISABLED = "disabled";

    /**
     * Nothing known: Townstead absent, switched off, or the read failed. The numbers are the neutral
     * ones so a raw bucket reads calmly in diagnostics, but {@link #known()} is false and every
     * decision method treats the villager as unknown, never as healthy.
     */
    public static final TownsteadNeedsView EMPTY = new TownsteadNeedsView(
            MAX_HUNGER, 0f, 0f, MAX_THIRST, MAX_THIRST, 0f, 0, false, true, Map.of(), false);

    public TownsteadNeedsView {
        levels = levels == null ? Map.of() : Map.copyOf(levels);
    }

    /** The pre-1.8.2 shape, as the legacy adapter reads it: classic fields, known, no per-need levels. */
    public TownsteadNeedsView(int hunger, float saturation, float hungerExhaustion, int thirst, int quenched,
                              float thirstExhaustion, int fatigue, boolean collapsed, boolean gated) {
        this(hunger, saturation, hungerExhaustion, thirst, quenched, thirstExhaustion, fatigue, collapsed, gated,
                Map.of(), true);
    }

    /** True when Townstead published per-need readings (API v1). */
    public boolean dynamic() {
        return !levels.isEmpty();
    }

    public Optional<TownsteadNeedLevel> level(String needId) {
        return Optional.ofNullable(levels.get(needId));
    }

    /**
     * Whether a need is simulated for this villager, as far as Townstead says. Legacy readings know
     * only the thirst gate, and nothing about temperature, which is reported as not simulated.
     */
    public boolean needEnabled(String needId) {
        if (!known) {
            return false;
        }
        if (dynamic()) {
            TownsteadNeedLevel level = levels.get(needId);
            return level != null && level.enabled();
        }
        return switch (needId) {
            case TownsteadNeedLevel.THIRST -> !gated;
            case TownsteadNeedLevel.TEMPERATURE -> false;
            default -> true;
        };
    }

    /** Rested-ness on a rising scale: {@link #MAX_FATIGUE} when fully rested, {@code 0} when spent. */
    public int energy() {
        return MAX_FATIGUE - fatigue;
    }

    /**
     * The compatibility boundary for API v1: Townstead publishes energy (higher is more rested) where
     * every pre-1.8.2 field and datapack path speaks fatigue, which runs the other way. Clamped to the
     * classic scale, so a reading out of range never becomes an impossible fatigue.
     */
    public static int fatigueFromEnergy(int energy) {
        return Math.max(0, Math.min(MAX_FATIGUE, MAX_FATIGUE - energy));
    }

    /** True when thirst is actually being simulated: Townstead gates it behind a thirst mod or a switch. */
    public boolean thirstActive() {
        return dynamic() ? needEnabled(TownsteadNeedLevel.THIRST) : !gated;
    }

    /** {@code starving} / {@code famished} / {@code hungry} / {@code adequate} / {@code well_fed}. Raw. */
    public String hungerBucket() {
        if (hunger <= HUNGER_EMERGENCY) {
            return "starving";
        }
        if (hunger < HUNGER_ADEQUATE) {
            return "famished";
        }
        if (hunger < HUNGER_DINNER) {
            return "hungry";
        }
        return hunger < HUNGER_BREAKFAST ? "adequate" : "well_fed";
    }

    /**
     * {@code dehydrated} / {@code parched} / {@code thirsty} / {@code hydrated} / {@code quenched},
     * and always {@code quenched} when Townstead is not simulating thirst at all. Raw.
     */
    public String thirstBucket() {
        if (!thirstActive()) {
            return "quenched";
        }
        if (thirst <= THIRST_EMERGENCY) {
            return "dehydrated";
        }
        if (thirst < THIRST_ADEQUATE) {
            return "parched";
        }
        if (thirst < THIRST_BREAKFAST) {
            return "thirsty";
        }
        return thirst < THIRST_SATIETY ? "hydrated" : "quenched";
    }

    /** {@code exhausted} / {@code drowsy} / {@code tired} / {@code rested}. Raw. */
    public String fatigueBucket() {
        if (fatigue >= FATIGUE_EXHAUSTED) {
            return "exhausted";
        }
        if (fatigue >= FATIGUE_DROWSY) {
            return "drowsy";
        }
        return fatigue >= FATIGUE_TIRED ? "tired" : "rested";
    }

    /** The hunger bucket for content: empty when unknown, {@link #DISABLED} when switched off. */
    public String hungerState() {
        return state(TownsteadNeedLevel.HUNGER, hungerBucket());
    }

    /**
     * The thirst bucket for content. A legacy reading keeps the pre-1.8.2 meaning (an unsimulated
     * thirst reads {@code quenched}); a v1 reading tells a disabled thirst apart as {@link #DISABLED}.
     */
    public String thirstState() {
        if (known && !dynamic()) {
            return thirstBucket();
        }
        return state(TownsteadNeedLevel.THIRST, thirstBucket());
    }

    /** The fatigue bucket for content: empty when unknown, {@link #DISABLED} when switched off. */
    public String fatigueState() {
        return state(TownsteadNeedLevel.ENERGY, fatigueBucket());
    }

    /**
     * The body-temperature band ({@code freezing} … {@code sweltering}), {@link #DISABLED} when
     * temperature is not simulated for this villager, and empty when unknown or when the band is one
     * this build does not recognise.
     */
    public String temperatureState() {
        if (!known) {
            return "";
        }
        if (!needEnabled(TownsteadNeedLevel.TEMPERATURE)) {
            return dynamic() ? DISABLED : "";
        }
        return assess().thermal().map(TownsteadThermalBand::id).orElse("");
    }

    /** {@code cold}, {@code hot}, {@code comfortable}, or empty when not known. */
    public String thermalSide() {
        return known && needEnabled(TownsteadNeedLevel.TEMPERATURE)
                ? assess().thermal().map(TownsteadThermalBand::side).orElse("") : "";
    }

    /**
     * The one need worth speaking about first: {@code collapsed}, {@code temperature}, {@code hunger},
     * {@code thirst}, {@code fatigue}, {@code none}, or {@code unknown} when nothing can be claimed.
     *
     * <p>Legacy readings compare the three classic needs as fractions of their own ceilings, because
     * the scales differ; collapse outranks everything and hunger breaks ties.
     */
    public String primaryNeed() {
        if (!known) {
            return "unknown";
        }
        if (dynamic()) {
            return assess().primary();
        }
        if (collapsed) {
            return "collapsed";
        }
        float hungerShare = (float) hunger / MAX_HUNGER;
        float thirstShare = thirstActive() ? (float) thirst / MAX_THIRST : 1f;
        float energyShare = (float) energy() / MAX_FATIGUE;
        float lowest = Math.min(hungerShare, Math.min(thirstShare, energyShare));
        if (lowest >= 0.5f) {
            return "none";
        }
        if (hungerShare == lowest) {
            return "hunger";
        }
        return thirstShare == lowest ? "thirst" : "fatigue";
    }

    /** True when any enabled need has reached a band content should treat as an emergency. */
    public boolean inCrisis() {
        if (!known) {
            return false;
        }
        if (dynamic()) {
            return assess().crisis();
        }
        return collapsed
                || hunger <= HUNGER_EMERGENCY
                || fatigue >= FATIGUE_EXHAUSTED
                || (thirstActive() && thirst <= THIRST_EMERGENCY);
    }

    /** Known, not collapsed, and nothing pressing: the only way out of a reported crisis. */
    public boolean stable() {
        return known && !collapsed && "none".equals(primaryNeed());
    }

    /** True when the enabled body temperature is in Townstead's crisis band. */
    public boolean thermalCrisis() {
        return known && dynamic() && assess().thermalCrisis();
    }

    /** True for drowsy or exhausted, read only when energy is simulated. */
    public boolean worn() {
        String state = fatigueState();
        return "drowsy".equals(state) || "exhausted".equals(state);
    }

    /** The policy's full verdict over the per-need readings; {@link TownsteadNeedPolicy.Assessment#UNKNOWN} otherwise. */
    public TownsteadNeedPolicy.Assessment assess() {
        return known && dynamic() ? TownsteadNeedPolicy.assess(levels, collapsed)
                : TownsteadNeedPolicy.Assessment.UNKNOWN;
    }

    private String state(String needId, String bucket) {
        if (!known) {
            return "";
        }
        return needEnabled(needId) ? bucket : DISABLED;
    }
}
