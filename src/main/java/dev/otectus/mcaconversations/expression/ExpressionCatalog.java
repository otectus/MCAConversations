package dev.otectus.mcaconversations.expression;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * The expression profiles and rules in force, published with the rest of a content bundle (handoff
 * §7.5): one coherent generation, swapped in one reference assignment, never half of each.
 *
 * <p>Building it is where cross-references are checked. A rule that names a profile nobody shipped,
 * a fallback that leads nowhere, a fallback chain that loops or runs deeper than {@link #MAX_FALLBACK_DEPTH}
 * — each is dropped and reported, and the rest of the catalog stands. Expressions are presentation:
 * a broken one costs that gesture, never the conversation it would have decorated.
 */
public final class ExpressionCatalog {

    public static final int MAX_FALLBACK_DEPTH = 4;

    public static final ExpressionCatalog EMPTY = new ExpressionCatalog(Map.of(), Map.of());

    private final Map<String, ExpressionProfile> profiles;
    private final Map<ExpressionTrigger, List<ExpressionRule>> rules;
    private final int ruleCount;

    private ExpressionCatalog(Map<String, ExpressionProfile> profiles, Map<ExpressionTrigger, List<ExpressionRule>> rules) {
        this.profiles = Map.copyOf(profiles);
        Map<ExpressionTrigger, List<ExpressionRule>> copy = new EnumMap<>(ExpressionTrigger.class);
        int count = 0;
        for (Map.Entry<ExpressionTrigger, List<ExpressionRule>> entry : rules.entrySet()) {
            copy.put(entry.getKey(), List.copyOf(entry.getValue()));
            count += entry.getValue().size();
        }
        this.rules = copy;
        this.ruleCount = count;
    }

    /**
     * Validates and indexes. {@code problems} receives one line per dropped entry.
     *
     * @param profiles enabled profiles by id
     * @param rules    enabled rules by id (tombstones already removed)
     */
    public static ExpressionCatalog build(Map<String, ExpressionProfile> profiles, Map<String, ExpressionRule> rules,
                                          List<String> problems) {
        Map<String, ExpressionProfile> kept = new TreeMap<>(profiles);
        // Every member of a loop is found against the original set before any is removed, so dropping one
        // member cannot leave the others looking merely dangling.
        Map<String, String> looping = new TreeMap<>();
        for (String id : kept.keySet()) {
            chainProblem(id, profiles).ifPresent(problem -> looping.put(id, problem));
        }
        looping.forEach((id, problem) -> {
            problems.add("profile " + id + ": " + problem + "; the profile is dropped");
            kept.remove(id);
        });
        // A fallback that names nothing (or a dropped profile) is the profile's problem, not the chain's:
        // drop the link and keep the profile.
        for (Map.Entry<String, ExpressionProfile> entry : new ArrayList<>(kept.entrySet())) {
            ExpressionProfile profile = entry.getValue();
            if (profile.fallback().isPresent() && !kept.containsKey(profile.fallback().get())) {
                problems.add("profile " + profile.id() + ": fallback_profile " + profile.fallback().get()
                        + " does not exist; the profile is kept without a fallback");
                kept.put(entry.getKey(), new ExpressionProfile(profile.id(), profile.clip(), Optional.empty(),
                        profile.bones(), profile.allowMovement(), profile.maxDurationTicks(), profile.blendInTicks(),
                        profile.blendOutTicks(), profile.freeHands(), profile.expressive(), profile.romantic()));
            }
        }
        Map<ExpressionTrigger, List<ExpressionRule>> byTrigger = new EnumMap<>(ExpressionTrigger.class);
        for (ExpressionRule rule : new TreeMap<>(rules).values()) {
            Optional<String> missing = rule.choices().stream().map(ExpressionRule.Choice::profile)
                    .filter(profile -> !kept.containsKey(profile)).findFirst();
            if (missing.isPresent()) {
                problems.add("rule " + rule.id() + ": choice names unknown profile " + missing.get()
                        + "; the rule is dropped");
                continue;
            }
            byTrigger.computeIfAbsent(rule.trigger(), ignored -> new ArrayList<>()).add(rule);
        }
        Comparator<ExpressionRule> order = Comparator.comparingInt(ExpressionRule::priority).reversed()
                .thenComparing(ExpressionRule::id);
        byTrigger.values().forEach(list -> list.sort(order));
        return new ExpressionCatalog(kept, byTrigger);
    }

    private static Optional<String> chainProblem(String start, Map<String, ExpressionProfile> profiles) {
        Set<String> seen = new HashSet<>();
        String current = start;
        int depth = 0;
        while (current != null) {
            if (!seen.add(current)) {
                return Optional.of("its fallback chain loops through " + current);
            }
            if (depth > MAX_FALLBACK_DEPTH) {
                return Optional.of("its fallback chain is deeper than " + MAX_FALLBACK_DEPTH);
            }
            ExpressionProfile profile = profiles.get(current);
            current = profile == null ? null : profile.fallback().orElse(null);
            depth++;
        }
        return Optional.empty();
    }

    public Optional<ExpressionProfile> profile(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(profiles.get(id));
    }

    public Map<String, ExpressionProfile> profiles() {
        return profiles;
    }

    public List<ExpressionRule> rules(ExpressionTrigger trigger) {
        return rules.getOrDefault(trigger, List.of());
    }

    public int ruleCount() {
        return ruleCount;
    }

    /** {@code id}, then its fallbacks, in order; never longer than the depth limit plus one. */
    public List<ExpressionProfile> chain(String id) {
        List<ExpressionProfile> out = new ArrayList<>(MAX_FALLBACK_DEPTH + 1);
        Set<String> seen = new HashSet<>();
        String current = id;
        while (current != null && out.size() <= MAX_FALLBACK_DEPTH && seen.add(current)) {
            ExpressionProfile profile = profiles.get(current);
            if (profile == null) {
                break;
            }
            out.add(profile);
            current = profile.fallback().orElse(null);
        }
        return out;
    }

    /** Per-trigger rule counts, for {@code /conversations expressions status}. */
    public Map<String, Integer> ruleCounts() {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (ExpressionTrigger trigger : ExpressionTrigger.values()) {
            out.put(trigger.key(), rules(trigger).size());
        }
        return out;
    }
}
