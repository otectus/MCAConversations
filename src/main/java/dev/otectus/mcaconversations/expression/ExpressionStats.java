package dev.otectus.mcaconversations.expression;

import java.util.Map;
import java.util.TreeMap;

/**
 * Aggregate counters for {@code /conversations expressions status} (handoff §10): how many events were
 * started, by which backend, and why the rest were not. Counts only — no villager, no player, no line
 * — so the diagnostic can be pasted into a bug report without disclosing anything.
 */
public final class ExpressionStats {

    private final Map<String, Long> counters = new TreeMap<>();

    public synchronized void count(String key) {
        counters.merge(key, 1L, Long::sum);
    }

    public synchronized Map<String, Long> snapshot() {
        return Map.copyOf(counters);
    }

    public synchronized void reset() {
        counters.clear();
    }
}
