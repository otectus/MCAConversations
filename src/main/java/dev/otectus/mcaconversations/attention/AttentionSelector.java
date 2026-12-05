package dev.otectus.mcaconversations.attention;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Picks the one signal a villager shows a player, deterministically, and keeps it steady (handoff
 * §5.2, §5.6). Pure.
 *
 * <p>Order: category class (urgent, follow-up, relationship milestone, concern or need, news, general),
 * then the rule's priority, then salience, then the older opportunity (so a permanent low-value topic
 * cannot starve an older one behind it), then the source id. One category per villager; the hub lists
 * the rest. Nothing cycles on a timer.
 *
 * <p>Hysteresis: a shown signal stays at least {@link #HOLD_TICKS} unless it stopped being valid or a
 * strictly more urgent class appeared. Recomputing the same candidates never flickers the icon.
 */
public final class AttentionSelector {

    public static final long HOLD_TICKS = 100L;

    private AttentionSelector() {
    }

    /** A candidate that passed its rule, the ledger and the probe: everything ranking needs. */
    public record Ranked(AttentionCandidate candidate, AttentionRule rule, AttentionCategory shown) {
        int rankClass() {
            return rule.category().rankClass();
        }
    }

    /** What is on screen now: its source, revision and class, and when it was first shown. */
    public record Shown(String source, long revision, int rankClass, long since) {
    }

    static final Comparator<Ranked> ORDER = Comparator.comparingInt(Ranked::rankClass)
            .thenComparing(Comparator.comparingInt((Ranked ranked) -> ranked.rule().priority()).reversed())
            .thenComparing(Comparator.comparingInt((Ranked ranked) -> ranked.candidate().salience()).reversed())
            .thenComparingLong(ranked -> ranked.candidate().ageDay())
            .thenComparing(ranked -> ranked.candidate().source());

    public static Optional<Ranked> choose(List<Ranked> eligible, Optional<Shown> current, long now) {
        if (eligible.isEmpty()) {
            return Optional.empty();
        }
        Ranked best = eligible.stream().min(ORDER).orElseThrow();
        if (current.isPresent() && now - current.get().since() < HOLD_TICKS) {
            Shown shown = current.get();
            Optional<Ranked> still = eligible.stream()
                    .filter(ranked -> ranked.candidate().source().equals(shown.source())
                            && ranked.candidate().revision() == shown.revision())
                    .findFirst();
            if (still.isPresent() && best.rankClass() >= shown.rankClass()) {
                return still;
            }
        }
        return Optional.of(best);
    }
}
