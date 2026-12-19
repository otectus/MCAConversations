package dev.otectus.mcaconversations.compat;

import java.util.List;

/**
 * One answer to "may Conversations rely on this Townstead feature right now?", shared by ingestion,
 * lookup, planning, delivery and effect commit so they cannot disagree.
 *
 * <ul>
 *   <li>{@link Verdict#ALLOW}: the feature is bound and, as far as the world says, running.</li>
 *   <li>{@link Verdict#OFF}: the world switched it off, or the need is not simulated.</li>
 *   <li>{@link Verdict#UNKNOWN}: it may be running but cannot be confirmed (an unreadable
 *       Switchboard, a withdrawn capability, an unreadable need). A dependent claim is withheld.</li>
 *   <li>{@link Verdict#UNSUPPORTED}: this install cannot provide it at all.</li>
 * </ul>
 *
 * <p>Only {@code ALLOW} supports a claim. Legacy (0.7.x) installs, which have no Switchboard, keep
 * their normal defaults for the features they positively support. The reason is a fixed lowercase
 * token, safe for logs and the status command.
 */
public final class FeatureGate {

    public enum Verdict { ALLOW, OFF, UNKNOWN, UNSUPPORTED }

    public record Gate(Verdict verdict, String reason, List<String> dependencies) {

        public Gate {
            reason = reason == null ? "" : reason;
            dependencies = dependencies == null ? List.of() : List.copyOf(dependencies);
        }

        public boolean allowed() {
            return verdict == Verdict.ALLOW;
        }
    }

    private FeatureGate() {
    }

    /** A Townstead world system ({@link TownsteadSystems}). */
    public static Gate system(String system) {
        List<String> deps = List.of("system:" + system);
        if (!Townstead.active()) {
            return new Gate(Verdict.UNSUPPORTED, "townstead_inactive", deps);
        }
        return system(Townstead.settings(), Townstead.has(TownsteadCapability.READ_SETTINGS),
                TownsteadCompat.installation() == TownsteadCompat.Installation.LEGACY, system);
    }

    /** Pure: {@link #system(String)} over given facts. */
    static Gate system(TownsteadSettingsView settings, boolean settingsBound, boolean legacy, String system) {
        List<String> deps = List.of("system:" + system);
        if (!settingsBound) {
            // A legacy install has no Switchboard: everything it supports runs, as before. A modern
            // install that should have one and could not bind it cannot say.
            return legacy ? new Gate(Verdict.ALLOW, "no_switchboard", deps)
                    : new Gate(Verdict.UNKNOWN, "switchboard_unbound", deps);
        }
        if (settings == null || settings.source() == TownsteadSettingsView.Source.NONE) {
            return new Gate(Verdict.UNKNOWN, "switchboard_unread", deps);
        }
        if (settings.source() == TownsteadSettingsView.Source.FAILED) {
            return new Gate(Verdict.UNKNOWN, "switchboard_unreadable", deps);
        }
        if (!settings.knows(system)) {
            return new Gate(Verdict.ALLOW, "unpublished", deps);
        }
        return settings.disabled().contains(system)
                ? new Gate(Verdict.OFF, "disabled", deps)
                : new Gate(Verdict.ALLOW, "enabled", deps);
    }

    /** A bound capability: unsupported when never bound, unknown when withdrawn after a failure. */
    public static Gate capability(TownsteadCapability capability) {
        List<String> deps = List.of("capability:" + capability.key());
        TownsteadBridge bridge = Townstead.bridge();
        if (bridge.withdrawnCapabilities().contains(capability)) {
            return new Gate(Verdict.UNKNOWN, "capability_withdrawn", deps);
        }
        return bridge.has(capability) ? new Gate(Verdict.ALLOW, "bound", deps)
                : new Gate(Verdict.UNSUPPORTED, "capability_missing", deps);
    }

    /** One need, as this reading says. Pure. */
    public static Gate need(TownsteadNeedsView needs, String needId) {
        List<String> deps = List.of("need:" + needId);
        NeedSample sample = NeedSample.of(needs, needId, 0L, 0L);
        return switch (sample.readState()) {
            case KNOWN_ENABLED -> new Gate(Verdict.ALLOW, "simulated", deps);
            case DISABLED -> new Gate(Verdict.OFF, "need_disabled", deps);
            case MALFORMED -> new Gate(Verdict.UNKNOWN, "need_malformed", deps);
            case UNAVAILABLE -> new Gate(Verdict.UNKNOWN, "need_unreadable", deps);
        };
    }

    /** The need id behind a {@code primaryNeed()} word, or empty for one that names no single need. */
    public static String needIdFor(String primary) {
        return switch (primary == null ? "" : primary) {
            case "hunger" -> TownsteadNeedLevel.HUNGER;
            case "thirst" -> TownsteadNeedLevel.THIRST;
            case "fatigue", "energy" -> TownsteadNeedLevel.ENERGY;
            case "temperature" -> TownsteadNeedLevel.TEMPERATURE;
            default -> "";
        };
    }
}
