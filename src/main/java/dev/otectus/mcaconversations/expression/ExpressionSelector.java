package dev.otectus.mcaconversations.expression;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Picks the one gesture an occurrence gets, deterministically (handoff §4.1, §4.4).
 *
 * <p>Pure. The same catalog, context, seed, recent history and hand state always give the same
 * answer, which is what lets a public gesture look the same to every recipient and lets a test hold
 * the rules to their order:
 *
 * <ol>
 *   <li>An explicit profile from content wins outright; otherwise the highest-priority matching rule
 *       (ties to the id) is the only one consulted. Lower rules never get a second chance at the same
 *       event, so two rules cannot both fire for one reply.</li>
 *   <li>Its chance is rolled once, from the event's own seed. An event that loses the roll plays
 *       nothing; nothing re-rolls it next tick.</li>
 *   <li>A weighted choice, avoiding the last two profiles this villager played when an alternative
 *       exists, and falling back to the full list when none does.</li>
 *   <li>The fallback chain, until a profile whose hands are free, which may play on a walking
 *       villager if this one is walking, and which is not romantic outside an eligible romantic context.
 *       A tool in the hand gets a nod, never a hidden tool.</li>
 * </ol>
 */
public final class ExpressionSelector {

    private ExpressionSelector() {
    }

    /** What was picked: the rule (absent for explicit content) and the profile that will play. */
    public record Selection(Optional<ExpressionRule> rule, ExpressionProfile profile) {
    }

    /** Why nothing was picked; counted by the director for diagnostics. */
    public enum Miss {
        NO_RULE, LOST_ROLL, NO_PLAYABLE_PROFILE, UNKNOWN_PROFILE
    }

    /** Either a selection or the reason there is none. */
    public record Result(Optional<Selection> selection, Miss miss) {
        static Result of(Selection selection) {
            return new Result(Optional.of(selection), null);
        }

        static Result miss(Miss miss) {
            return new Result(Optional.empty(), miss);
        }
    }

    public static Result select(ExpressionCatalog catalog, ExpressionContext context, long seed,
                                Collection<String> recentProfiles, Set<ExpressionProfile.Hand> occupiedHands,
                                boolean moving) {
        if (context.explicitProfile().isPresent()) {
            String explicit = context.explicitProfile().get();
            if (catalog.profile(explicit).isEmpty()) {
                return Result.miss(Miss.UNKNOWN_PROFILE);
            }
            return playable(catalog, explicit, occupiedHands, moving, context.romanticEligible())
                    .map(profile -> Result.of(new Selection(Optional.empty(), profile)))
                    .orElseGet(() -> Result.miss(Miss.NO_PLAYABLE_PROFILE));
        }
        ExpressionRule rule = null;
        for (ExpressionRule candidate : catalog.rules(context.trigger())) {
            if (candidate.matches(context)) {
                rule = candidate;
                break;
            }
        }
        if (rule == null) {
            return Result.miss(Miss.NO_RULE);
        }
        if (rule.chance() < 1.0D && unit(seed, rule.id().hashCode()) >= rule.chance()) {
            return Result.miss(Miss.LOST_ROLL);
        }
        List<ExpressionRule.Choice> pool = new ArrayList<>(rule.choices().size());
        for (ExpressionRule.Choice choice : rule.choices()) {
            if (recentProfiles == null || !recentProfiles.contains(choice.profile())) {
                pool.add(choice);
            }
        }
        if (pool.isEmpty()) {
            pool.addAll(rule.choices());
        }
        String chosen = weighted(pool, unit(seed, 0x5f3759df ^ rule.id().hashCode()));
        ExpressionRule matched = rule;
        return playable(catalog, chosen, occupiedHands, moving, context.romanticEligible())
                .map(profile -> Result.of(new Selection(Optional.of(matched), profile)))
                .orElseGet(() -> Result.miss(Miss.NO_PLAYABLE_PROFILE));
    }

    /**
     * The first profile on {@code id}'s chain that these hands, this gait and this relationship allow. A
     * romantic profile is skipped outside an eligible romantic context however it was named, so beat
     * metadata or a directive can never bypass the adult and partner gate.
     */
    static Optional<ExpressionProfile> playable(ExpressionCatalog catalog, String id,
                                                Set<ExpressionProfile.Hand> occupiedHands, boolean moving,
                                                boolean romanticEligible) {
        for (ExpressionProfile profile : catalog.chain(id)) {
            boolean handsFree = occupiedHands == null
                    || profile.freeHands().stream().noneMatch(occupiedHands::contains);
            if (profile.romantic() && !romanticEligible) {
                continue;
            }
            if (handsFree && (profile.allowMovement() || !moving)) {
                return Optional.of(profile);
            }
        }
        return Optional.empty();
    }

    static String weighted(List<ExpressionRule.Choice> pool, double unit) {
        int total = 0;
        for (ExpressionRule.Choice choice : pool) {
            total += Math.max(1, choice.weight());
        }
        double target = unit * total;
        int running = 0;
        for (ExpressionRule.Choice choice : pool) {
            running += Math.max(1, choice.weight());
            if (target < running) {
                return choice.profile();
            }
        }
        return pool.get(pool.size() - 1).profile();
    }

    /** A uniform double in [0, 1) from a seed and a salt: SplitMix64's finaliser, no shared state. */
    static double unit(long seed, int salt) {
        long z = seed + 0x9E3779B97F4A7C15L * (salt + 1L);
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z = z ^ (z >>> 31);
        return (z >>> 11) * 0x1.0p-53;
    }
}
