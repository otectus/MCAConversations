package dev.otectus.mcaconversations.compat;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Independently-bindable capabilities of the optional Heartstead ({@code pueblovivo}) integration.
 *
 * <p>A missing member disables only the capability that declared it, leaving every other
 * capability and the rest of Conversations intact.
 */
public enum HeartsteadCapability {

    READ_NEEDS,
    READ_SCHEDULE,
    READ_IDENTITY,
    READ_RELATIONSHIPS,
    READ_MEMORIES,
    READ_SETTINGS,
    READ_BUSINESSES,
    READ_PETS_ZOO,
    READ_SETTLEMENTS,
    READ_QUESTS,
    READ_RPG,

    WRITE_MOOD_AND_REACTIONS,
    WRITE_SOCIAL_ACTIONS,
    WRITE_QUESTS,
    WRITE_ACTIVITY_CONTROL,

    CLIENT_UI_COORDINATION,
    CLIENT_EXPRESSION_SYNC,
    CLIENT_SPEECH_BUBBLES;

    private static final Map<String, HeartsteadCapability> BY_NAME = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(HeartsteadCapability::key, Function.identity()));

    public static Set<HeartsteadCapability> serverSide() {
        EnumSet<HeartsteadCapability> set = EnumSet.allOf(HeartsteadCapability.class);
        set.remove(CLIENT_UI_COORDINATION);
        set.remove(CLIENT_EXPRESSION_SYNC);
        set.remove(CLIENT_SPEECH_BUBBLES);
        return Collections.unmodifiableSet(set);
    }

    public boolean clientOnly() {
        return this == CLIENT_UI_COORDINATION
                || this == CLIENT_EXPRESSION_SYNC
                || this == CLIENT_SPEECH_BUBBLES;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<HeartsteadCapability> byKey(String raw) {
        return raw == null ? Optional.empty()
                : Optional.ofNullable(BY_NAME.get(raw.trim().toLowerCase(Locale.ROOT)));
    }
}
