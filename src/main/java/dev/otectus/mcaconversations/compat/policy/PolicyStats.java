package dev.otectus.mcaconversations.compat.policy;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLongArray;

/**
 * Aggregate refusal counts by surface and reason, for {@code /conversations compat townstead status}.
 * Counts only: no entity, player, name or id is ever recorded here.
 */
public final class PolicyStats {

    private static final AtomicLongArray COUNTS = new AtomicLongArray(
            InteractionPolicy.Surface.values().length * InteractionPolicy.Reason.values().length);

    private PolicyStats() {
    }

    static void record(InteractionPolicy.Surface surface, InteractionPolicy.Decision decision) {
        if (surface == null || decision == null || decision.generic()) {
            return;
        }
        COUNTS.incrementAndGet(surface.ordinal() * InteractionPolicy.Reason.values().length
                + decision.reason().ordinal());
    }

    /** Refusals per reason, summed over surfaces; reasons with no refusals are left out. */
    public static Map<InteractionPolicy.Reason, Long> refusalsByReason() {
        Map<InteractionPolicy.Reason, Long> out = new EnumMap<>(InteractionPolicy.Reason.class);
        int reasons = InteractionPolicy.Reason.values().length;
        for (int i = 0; i < COUNTS.length(); i++) {
            long value = COUNTS.get(i);
            if (value > 0) {
                out.merge(InteractionPolicy.Reason.values()[i % reasons], value, Long::sum);
            }
        }
        return out;
    }

    public static void reset() {
        for (int i = 0; i < COUNTS.length(); i++) {
            COUNTS.set(i, 0L);
        }
    }
}
