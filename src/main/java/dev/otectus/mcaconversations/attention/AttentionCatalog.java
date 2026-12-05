package dev.otectus.mcaconversations.attention;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The attention rules in force, indexed by provider and published with the rest of a content bundle
 * (handoff §7.5). Rules are already de-duplicated by file path (a pack replaces an entry by shipping the
 * same path) and tombstones removed; here they are ordered by priority, then id, so the first matching
 * rule for a provider's candidate is the one that draws it.
 */
public final class AttentionCatalog {

    public static final AttentionCatalog EMPTY = new AttentionCatalog(Map.of());

    private final Map<AttentionRule.Provider, List<AttentionRule>> byProvider;
    private final int size;

    private AttentionCatalog(Map<AttentionRule.Provider, List<AttentionRule>> byProvider) {
        Map<AttentionRule.Provider, List<AttentionRule>> copy = new EnumMap<>(AttentionRule.Provider.class);
        int count = 0;
        for (Map.Entry<AttentionRule.Provider, List<AttentionRule>> entry : byProvider.entrySet()) {
            copy.put(entry.getKey(), List.copyOf(entry.getValue()));
            count += entry.getValue().size();
        }
        this.byProvider = copy;
        this.size = count;
    }

    public static AttentionCatalog build(Map<String, AttentionRule> rules) {
        Map<AttentionRule.Provider, List<AttentionRule>> byProvider = new EnumMap<>(AttentionRule.Provider.class);
        for (AttentionRule rule : new TreeMap<>(rules).values()) {
            byProvider.computeIfAbsent(rule.provider(), ignored -> new ArrayList<>()).add(rule);
        }
        Comparator<AttentionRule> order = Comparator.comparingInt(AttentionRule::priority).reversed()
                .thenComparing(AttentionRule::id);
        byProvider.values().forEach(list -> list.sort(order));
        return new AttentionCatalog(byProvider);
    }

    public List<AttentionRule> rules(AttentionRule.Provider provider) {
        return byProvider.getOrDefault(provider, List.of());
    }

    /** The first rule for {@code provider} that wants {@code opportunity}, if any. */
    public java.util.Optional<AttentionRule> ruleFor(AttentionRule.Provider provider, String opportunity) {
        for (AttentionRule rule : rules(provider)) {
            if (rule.wants(opportunity)) {
                return java.util.Optional.of(rule);
            }
        }
        return java.util.Optional.empty();
    }

    public boolean isEmpty() {
        return size == 0;
    }

    public int size() {
        return size;
    }
}
