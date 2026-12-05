package dev.otectus.mcaconversations.conversation;

import java.util.function.Predicate;

/** Test bridge to the package-private pure seam of {@link TownsteadTopics}. */
public final class TownsteadTopicsAccess {

    private TownsteadTopicsAccess() {
    }

    public static boolean systemsOn(String topicId, Predicate<String> systemOn) {
        return TownsteadTopics.systemsOn(topicId, systemOn);
    }
}
