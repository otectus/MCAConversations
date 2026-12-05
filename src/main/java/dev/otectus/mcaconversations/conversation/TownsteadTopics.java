package dev.otectus.mcaconversations.conversation;

import dev.otectus.mcaconversations.compat.Townstead;
import dev.otectus.mcaconversations.compat.TownsteadSystems;

import java.util.List;
import java.util.Map;

/**
 * Which Townstead system each bundled "Life here" topic is about (plan "Respect the effective
 * Switchboard"). A world that switches a system off loses the topic that exists only to discuss it,
 * and nothing else: Conversations is never switched off as a whole because one Townstead system is.
 *
 * <p>Topics not listed here (wellbeing, age and life, home and place) speak about state that has no
 * Switchboard system of its own, and each of their conditional scenes already falls back to its
 * funnel opener when a field is unavailable.
 */
public final class TownsteadTopics {

    static final Map<String, List<String>> SYSTEMS = Map.of(
            "daily_rhythm", List.of(TownsteadSystems.SHIFTS),
            "mastery", List.of(TownsteadSystems.CAREERS),
            "roots", List.of(TownsteadSystems.ROOTS),
            "community", List.of(TownsteadSystems.SPIRIT),
            "calendar", List.of(TownsteadSystems.CALENDAR));

    private TownsteadTopics() {
    }

    /** True when every Townstead system this topic depends on runs in this world. */
    public static boolean systemsOn(String topicId) {
        return systemsOn(topicId, Townstead::system);
    }

    /** Pure seam for tests. */
    static boolean systemsOn(String topicId, java.util.function.Predicate<String> systemOn) {
        List<String> systems = topicId == null ? null : SYSTEMS.get(topicId);
        return systems == null || systems.stream().allMatch(systemOn);
    }
}
