package dev.otectus.mcaconversations.compat;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * One independently-bindable Townstead feature (Townstead spec §5.3).
 *
 * <p>The unit of failure for the whole integration: a binding miss disables exactly the capability
 * that needed it, makes the content declaring it score {@code 0}, and produces one actionable
 * diagnostic — it never disables the bridge and never throws.
 *
 * <p>Datapacks gate on these ids through {@code conversations_townstead_available}, so the lowercase
 * names are part of the public pack contract and must not be renamed without a migration note.
 */
public enum TownsteadCapability {

    /** The villager snapshot: identity, life stage, age, personality id, heritage. */
    READ_VILLAGER,
    /** Hunger, thirst, fatigue, collapse and the gated flag. */
    READ_NEEDS,
    /** Shift mode, template, current and planned activity. */
    READ_SCHEDULE,
    /** World day, season, weekday and the active calendar profile. */
    READ_CALENDAR,
    /** The registered building at a position: type, size, bounds, owning village. */
    READ_BUILDING,
    /** A root (species/ancestry/lineage) definition and its life cycle. */
    READ_ROOT,
    /** A custom personality definition and the MCA voice it is based on. */
    READ_PERSONALITY,
    /** The set of profession skills a villager has learned. Read-only, always. */
    READ_SKILLS,
    /** Village spirit totals, tier and classification. */
    READ_SPIRIT,
    /** Townstead's full resolved context-tag vocabulary for a villager. */
    READ_CONTEXT_TAGS,

    /**
     * Playing an authored, heart-neutral reaction on a conversation outcome.
     *
     * <p>Binding this is necessary but not sufficient. Townstead can only play a reaction through a
     * registered backend, and it ships exactly one, for Emotecraft; without that mod the registry is
     * empty and every reaction is inert however well the dispatcher bound. Backends register at
     * runtime, after this probe runs, so the count is checked at the moment of firing instead and
     * reported by the status command. An empty registry means "no reaction", never an error.
     */
    FIRE_REACTION,
    /** Telling Townstead the measured MCA heart delta after Conversations applies affection. */
    MARK_HEART_CHANGE,
    /** Marking a typed-chat conversation open and closed so Townstead emits dialogue context tags. */
    TRACK_DIALOGUE,
    /** Reading Townstead's reaction lock, so chat attention never fights a playing animation. */
    REACTION_LOCK,
    /** Supplying Conversations-owned emotion tags inside Townstead's RPG typewriter. Client only. */
    RPG_EMOTION_TAGS,

    // --- Townstead API v1 (0.8.0 and later). The legacy adapter never declares these. ------------

    /** Every need reading with its own scale, band, crisis and enabled flag, temperature included. */
    READ_DYNAMIC_NEEDS,
    /** The world's effective Townstead Switchboard: which systems run here, and NPC conversations. */
    READ_SETTINGS,
    /** Context tags computed for one viewing player rather than for everyone nearby. */
    VIEWER_CONTEXT_TAGS,
    /** Profession definitions, real tier limits, careers held and acquired, skill choices. */
    READ_CAREER,
    /** Worksites and their production orders. Read-only, always. */
    READ_WORK,
    /** A villager's current hangout visit: venue, phase and posture. */
    READ_HANGOUTS,
    /** Village identity by dimension and id, with its settlement culture and the culture registry. */
    READ_VILLAGE,
    /** Factions, governance and legitimacy. */
    READ_POLITICS,
    /** The Chronicles archive: counters, truth pages and the belief side. Narrative only. */
    READ_CHRONICLES,
    /** Recording a committed Conversations milestone as a Chronicle moment. */
    PUBLISH_CHRONICLE,
    /** Townstead's event feed, for immediate invalidation and milestone ingestion. */
    EVENTS,
    /**
     * Recognising a Persona ({@code PersonaVoice.of}). Townstead publishes no story policy in API v1,
     * so this binds an isolated, exact-signature fallback to an accessible Townstead method.
     *
     * <p>Until 2.0.3 this one capability also covered both name masks; it is now recognition only, and
     * the masks are {@link #PERSONA_NAME_MASK} and {@link #PERSONA_PUBLIC_MASK}, so a missing mask can
     * never hide a successful recognition. The id {@code story_policy} is kept as the pack-facing
     * alias for "Persona recognition works".
     */
    STORY_POLICY,
    /** Townstead's public dialogue-screen choice API (rows, native selection, numbering). Client only. */
    CLIENT_CHOICE_API,
    /** {@code PersonaNameMask.forPlayer}: a told-only family name hidden from one viewer. */
    PERSONA_NAME_MASK,
    /** {@code PersonaNameMask.forAnyone}: every told-only family name hidden, for text anyone can read. */
    PERSONA_PUBLIC_MASK,
    /**
     * {@code StoryService.storyOf} and {@code activeGivers}: whether a story is offered by, or running
     * with, this villager for one player. Presence only; no story id or label is ever read.
     */
    STORY_CANDIDATE,
    /** {@code StoryService.inScene}: whether a villager is in a running story scene (0.8.1 and later). */
    STORY_SCENE,
    /** {@code WildCostume.has}: whether an entity is a costume host Townstead dresses as a person. */
    COSTUME_HOST,
    /** {@code CareerTreeOpener.isScribe/isOnDuty}: whether an ordinary villager can open the Career Tree. */
    CAREER_TREE_LINK,
    /**
     * {@code PersonaInstances.get(server).isPersona(uuid)}: whether a villager known only by UUID (one
     * that is not loaded) is one of Townstead's Personas. Global membership only: it says nothing about
     * a story with any player, a costume, or what a player has been told.
     */
    PERSONA_REGISTRY;

    private static final Map<String, TownsteadCapability> BY_NAME = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(TownsteadCapability::key, Function.identity()));

    /**
     * Every capability a server-side bridge can bind: all except the client-only
     * {@link #RPG_EMOTION_TAGS} and {@link #CLIENT_CHOICE_API}, which never appear in a server
     * bridge's bound set. What one adapter actually declares is {@code TownsteadBridge#declaredCapabilities}.
     */
    public static java.util.Set<TownsteadCapability> serverSide() {
        java.util.EnumSet<TownsteadCapability> set = java.util.EnumSet.allOf(TownsteadCapability.class);
        set.remove(RPG_EMOTION_TAGS);
        set.remove(CLIENT_CHOICE_API);
        return java.util.Collections.unmodifiableSet(set);
    }

    /** The fourteen capabilities the legacy (0.7.x) adapter declares, in declaration order. */
    public static java.util.Set<TownsteadCapability> legacy() {
        return java.util.Collections.unmodifiableSet(java.util.EnumSet.range(READ_VILLAGER, REACTION_LOCK));
    }

    public boolean clientOnly() {
        return this == RPG_EMOTION_TAGS || this == CLIENT_CHOICE_API;
    }

    /** The lowercase id a datapack writes. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * Accepts the constant name in either case, so a pack may write {@code READ_NEEDS} or
     * {@code read_needs}. An unknown id yields empty, which the parser turns into a definition that
     * never matches — a capability gate that quietly matched everything would be worse than absent.
     */
    public static Optional<TownsteadCapability> byKey(String raw) {
        return raw == null ? Optional.empty()
                : Optional.ofNullable(BY_NAME.get(raw.trim().toLowerCase(Locale.ROOT)));
    }
}
