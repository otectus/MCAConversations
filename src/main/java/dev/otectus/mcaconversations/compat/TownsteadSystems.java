package dev.otectus.mcaconversations.compat;

import java.util.List;

/**
 * The Townstead Switchboard system ids Conversations depends on (Townstead 0.8.0
 * {@code TownsteadConfig.SYSTEM_NAMES}). A world can switch any of these off; Conversations then hides
 * or neutralises only what depends on it, never the whole integration.
 *
 * <p>Townstead answers {@code true} for a system id it does not know, so a switch is only trusted
 * when the id is also in the world's published {@code systems()} list (see
 * {@link TownsteadSettingsView#knows}). NPC-to-NPC conversation is <em>not</em> a system: it is the
 * individual setting {@link #CONVERSATIONS_ENABLED_KEY}.
 */
public final class TownsteadSystems {

    public static final String CAREERS = "careers";
    public static final String WORK = "work";
    public static final String SHIFTS = "shifts";
    public static final String HANGOUTS = "hangouts";
    public static final String REACTIONS = "reactions";
    public static final String ROOTS = "roots";
    public static final String CULTURES = "cultures";
    public static final String NAMING = "naming";
    public static final String CHRONICLES = "chronicles";
    public static final String POLITICS = "politics";
    public static final String SPIRIT = "spirit";
    public static final String CALENDAR = "calendar";
    public static final String QUESTS = "quests";
    public static final String STORIES = "stories";
    public static final String PERSONAS = "personas";

    /** Every system id this build gates on, for the status command. */
    public static final List<String> CONSUMED = List.of(CAREERS, WORK, SHIFTS, HANGOUTS, REACTIONS, ROOTS,
            CULTURES, NAMING, CHRONICLES, POLITICS, SPIRIT, CALENDAR, QUESTS, STORIES, PERSONAS);

    /** Townstead's individual setting for autonomous villager conversations, hangouts included. */
    public static final String CONVERSATIONS_ENABLED_KEY = "conversations.enabled";

    private TownsteadSystems() {
    }
}
