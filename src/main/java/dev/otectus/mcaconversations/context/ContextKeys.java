package dev.otectus.mcaconversations.context;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Every context field this mod can supply, and the only vocabulary a {@code conversations_context}
 * condition may name (spec §7.1).
 *
 * <p>The list is deliberately closed and mostly coarse. Almost every value is a <b>token</b> — a
 * short lowercase string from a small band — rather than a raw number or a block position, for two
 * reasons. Bands are stable enough to author against ("night", "storm", "injured") where exact values
 * are not, and a band cannot smuggle a precise world fact into prose that never observed it
 * (spec §17.2, §4.2).
 *
 * <p>Fields are grouped by the domain that owns them. A field belongs to exactly one provider; two
 * providers writing the same key is a bug the builder rejects, which is what stops the same click
 * seeing two different answers to one question (spec §7.4).
 */
public final class ContextKeys {

    private ContextKeys() {
    }

    // --- Speaker -------------------------------------------------------------------------------
    public static final ContextKey<UUID> SPEAKER_UUID = ContextKey.of("speaker.uuid", UUID.class);
    public static final ContextKey<String> SPEAKER_NAME = ContextKey.of("speaker.name", String.class);
    /** {@code baby}, {@code child}, {@code teen}, {@code adult} — MCA's own age groups. */
    public static final ContextKey<String> SPEAKER_AGE = ContextKey.of("speaker.age", String.class);
    public static final ContextKey<String> SPEAKER_PERSONALITY = ContextKey.of("speaker.personality", String.class);
    public static final ContextKey<String> SPEAKER_VOICE_FAMILY = ContextKey.of("speaker.voice_family", String.class);
    /** {@code hale}, {@code hurt}, {@code grave} — never a hit-point number. */
    public static final ContextKey<String> SPEAKER_HEALTH_BAND = ContextKey.volatileOf("speaker.health_band", String.class);
    /** MCA's mood name, lowercased. Acute, so volatile. */
    public static final ContextKey<String> SPEAKER_MOOD = ContextKey.volatileOf("speaker.mood", String.class);
    public static final ContextKey<Boolean> SPEAKER_MARRIED = ContextKey.of("speaker.married", Boolean.class);

    // --- Work ----------------------------------------------------------------------------------
    /** The exact registry id, {@code minecraft:farmer}. The single most useful new MCA read. */
    public static final ContextKey<String> WORK_PROFESSION_ID = ContextKey.of("work.profession_id", String.class);
    public static final ContextKey<String> WORK_PROFESSION_NAME = ContextKey.of("work.profession_name", String.class);
    /** The {@code WorkArchetype} key from the shipped profile. */
    public static final ContextKey<String> WORK_ARCHETYPE = ContextKey.of("work.archetype", String.class);
    /** Coarse brain activity: {@code work}, {@code meet}, {@code rest}, {@code idle}, {@code panic}. */
    public static final ContextKey<String> WORK_ACTIVITY = ContextKey.volatileOf("work.activity", String.class);
    /** MCA's assigned chore, lowercased, or unknown when none is set. */
    public static final ContextKey<String> WORK_CHORE = ContextKey.volatileOf("work.chore", String.class);
    /** True while the villager is standing at their own workplace. */
    public static final ContextKey<Boolean> WORK_AT_WORKSITE = ContextKey.volatileOf("work.at_worksite", Boolean.class);
    /** Coarse item tags the villager is carrying, for "is that a new hammer?" — never a count. */
    public static final ContextKey<Set<String>> WORK_MATERIAL_TAGS = ContextKey.generic("work.material_tags", Set.class);
    /** The profession the villager held before this one, when a change was actually observed. */
    public static final ContextKey<String> WORK_FORMER_PROFESSION = ContextKey.of("work.former_profession", String.class);
    public static final ContextKey<Long> WORK_PROFESSION_CHANGED_DAY = ContextKey.of("work.profession_changed_day", Long.class);

    // --- Place ---------------------------------------------------------------------------------
    public static final ContextKey<String> PLACE_DIMENSION = ContextKey.of("place.dimension", String.class);
    /** A coarse biome family: {@code temperate}, {@code cold}, {@code arid}, {@code aquatic}, {@code nether}… */
    public static final ContextKey<String> PLACE_BIOME_FAMILY = ContextKey.of("place.biome_family", String.class);
    public static final ContextKey<Integer> PLACE_VILLAGE_ID = ContextKey.of("place.village_id", Integer.class);
    public static final ContextKey<String> PLACE_VILLAGE_NAME = ContextKey.of("place.village_name", String.class);
    /** The semantic location tokens of spec §17.4 — never coordinates. */
    public static final ContextKey<String> PLACE_LOCATION = ContextKey.volatileOf("place.location", String.class);
    /** Whether the speaker is under cover, which is what makes a rain line honest. */
    public static final ContextKey<Boolean> PLACE_SHELTERED = ContextKey.volatileOf("place.sheltered", Boolean.class);
    /** {@code away} when the speaker is outside their own home village. */
    public static final ContextKey<Boolean> PLACE_AWAY_FROM_HOME = ContextKey.volatileOf("place.away_from_home", Boolean.class);

    // --- Time ----------------------------------------------------------------------------------
    public static final ContextKey<Long> TIME_DAY = ContextKey.of("time.day", Long.class);
    /** {@code dawn}, {@code morning}, {@code midday}, {@code afternoon}, {@code dusk}, {@code night}. */
    public static final ContextKey<String> TIME_BAND = ContextKey.volatileOf("time.band", String.class);
    public static final ContextKey<String> TIME_SEASON = ContextKey.of("time.season", String.class);
    public static final ContextKey<String> TIME_HOLIDAY = ContextKey.of("time.holiday", String.class);
    /** Days since this pair last spoke; unknown on a first meeting rather than zero. */
    public static final ContextKey<Long> TIME_DAYS_SINCE_LAST_TALK = ContextKey.of("time.days_since_last_talk", Long.class);
    public static final ContextKey<Long> TIME_DAYS_SINCE_FIRST_MET = ContextKey.of("time.days_since_first_met", Long.class);
    /** {@code none}, {@code brief}, {@code long}, {@code very_long} — the absence band (spec §13). */
    public static final ContextKey<String> TIME_ABSENCE_BAND = ContextKey.of("time.absence_band", String.class);

    // --- Weather -------------------------------------------------------------------------------
    /** {@code clear}, {@code rain}, {@code storm}. */
    public static final ContextKey<String> WEATHER_STATE = ContextKey.volatileOf("weather.state", String.class);
    /** True when this profession's profile declares a weather affinity, so a weather line is on-topic. */
    public static final ContextKey<Boolean> WEATHER_RELEVANT = ContextKey.of("weather.relevant", Boolean.class);

    // --- Player --------------------------------------------------------------------------------
    public static final ContextKey<UUID> PLAYER_UUID = ContextKey.of("player.uuid", UUID.class);
    public static final ContextKey<String> PLAYER_NAME = ContextKey.of("player.name", String.class);
    public static final ContextKey<String> PLAYER_HEALTH_BAND = ContextKey.volatileOf("player.health_band", String.class);
    /** Coarse tags for what the player is visibly holding. Drives "Is that iron?", never a promise. */
    public static final ContextKey<Set<String>> PLAYER_HELD_TAGS = ContextKey.volatileGeneric("player.held_tags", Set.class);
    public static final ContextKey<Integer> PLAYER_HEARTS = ContextKey.of("player.hearts", Integer.class);
    /** The {@code RelationshipBand} key. */
    public static final ContextKey<String> PLAYER_RELATIONSHIP_BAND = ContextKey.of("player.relationship_band", String.class);
    public static final ContextKey<Boolean> PLAYER_IS_SPOUSE = ContextKey.of("player.is_spouse", Boolean.class);
    public static final ContextKey<Boolean> PLAYER_IS_FAMILY = ContextKey.of("player.is_family", Boolean.class);
    /** The player is one of this villager's parents, by MCA's family tree. */
    public static final ContextKey<Boolean> PLAYER_IS_PARENT = ContextKey.of("player.is_parent", Boolean.class);
    /** The player is one of this villager's children. */
    public static final ContextKey<Boolean> PLAYER_IS_CHILD = ContextKey.of("player.is_child", Boolean.class);
    /** The player is one of this villager's siblings. */
    public static final ContextKey<Boolean> PLAYER_IS_SIBLING = ContextKey.of("player.is_sibling", Boolean.class);
    /** {@code unmet} or {@code recognized}: whether this villager has actually met the player. */
    public static final ContextKey<String> SOCIAL_CONTACT = ContextKey.of("social.contact", String.class);
    /** Distinct days this pair had a meaningful exchange; unavailable without the history store. */
    public static final ContextKey<Integer> SOCIAL_CONTACT_DAYS = ContextKey.of("social.contact_days", Integer.class);
    /** {@code hostile}, {@code guarded}, {@code neutral}, {@code cordial}, {@code warm} or {@code affectionate}. */
    public static final ContextKey<String> SOCIAL_ATTITUDE = ContextKey.of("social.attitude", String.class);

    // --- Social --------------------------------------------------------------------------------
    /** Names of living family members the speaker may safely refer to, resolved from MCA's tree. */
    public static final ContextKey<List<String>> SOCIAL_FAMILY_NAMES = ContextKey.generic("social.family_names", List.class);
    /** Nearby villagers who could plausibly hear or join, capped small (spec §11.6). */
    public static final ContextKey<List<String>> SOCIAL_NEARBY = ContextKey.volatileGeneric("social.nearby", List.class);
    public static final ContextKey<Integer> SOCIAL_VILLAGE_POPULATION = ContextKey.of("social.village_population", Integer.class);

    // --- Narrative (this mod's own stores) -----------------------------------------------------
    /** Ids of episodes the speaker currently owns in a non-terminal state. */
    public static final ContextKey<List<String>> NARRATIVE_ACTIVE_EPISODES = ContextKey.generic("narrative.active_episodes", List.class);
    /** Thread template ids ready to resume for this pair. */
    public static final ContextKey<List<String>> NARRATIVE_READY_THREADS = ContextKey.generic("narrative.ready_threads", List.class);
    /** Commitment template ids whose due day has passed. */
    public static final ContextKey<List<String>> NARRATIVE_DUE_COMMITMENTS = ContextKey.generic("narrative.due_commitments", List.class);
    /** True while an unrepaired rupture stands between this pair. */
    public static final ContextKey<Boolean> NARRATIVE_RUPTURE = ContextKey.of("narrative.rupture", Boolean.class);
    /** Subjects discussed recently, newest first, for the four-level recency check (spec §9.4). */
    public static final ContextKey<List<String>> NARRATIVE_RECENT_SUBJECTS = ContextKey.generic("narrative.recent_subjects", List.class);

    // --- Identity (this mod's own stable profile) ----------------------------------------------
    public static final ContextKey<Set<String>> IDENTITY_INTERESTS = ContextKey.generic("identity.interests", Set.class);
    public static final ContextKey<Set<String>> IDENTITY_VALUES = ContextKey.generic("identity.values", Set.class);
    public static final ContextKey<String> IDENTITY_COMFORT = ContextKey.of("identity.comfort", String.class);
    public static final ContextKey<String> IDENTITY_AVERSION = ContextKey.of("identity.aversion", String.class);
    public static final ContextKey<String> IDENTITY_WORK_STYLE = ContextKey.of("identity.work_style", String.class);
    public static final ContextKey<String> IDENTITY_SOCIAL_STYLE = ContextKey.of("identity.social_style", String.class);
    public static final ContextKey<String> IDENTITY_DISCLOSURE_STYLE = ContextKey.of("identity.disclosure_style", String.class);
    public static final ContextKey<String> IDENTITY_ORIGIN_MOTIF = ContextKey.of("identity.origin_motif", String.class);
    public static final ContextKey<String> IDENTITY_FORMATIVE_EVENT = ContextKey.of("identity.formative_event", String.class);

    // --- Village -------------------------------------------------------------------------------
    /** Village culture tokens shared by residents, when a culture record exists (spec §17.3). */
    public static final ContextKey<Set<String>> VILLAGE_CULTURE = ContextKey.generic("village.culture", Set.class);
    /** The most recent untold village event type for this speaker, from the gossip log. */
    public static final ContextKey<String> VILLAGE_RECENT_EVENT = ContextKey.of("village.recent_event", String.class);

    // --- Capital (MCA Capitals; written only by CapitalContextSource) ---------------------------
    // Every field here reads UNAVAILABLE when Capitals is absent or the capital layer is switched
    // off, which is what lets a capital-gated scene self-hide rather than mis-fire on a false.
    /** True when this villager belongs to a capital at all. The gate every capital scene opens with. */
    public static final ContextKey<Boolean> CAPITAL_PRESENT = ContextKey.of("capital.present", Boolean.class);
    /** The capital's name, which is the MCA village name of the village it is seated at. */
    public static final ContextKey<String> CAPITAL_NAME = ContextKey.of("capital.name", String.class);
    /** {@code pending}, {@code founded}, {@code active}, {@code unknown} — Capitals' own vocabulary. */
    public static final ContextKey<String> CAPITAL_STATE = ContextKey.of("capital.state", String.class);
    /** Public court facts; absence must never be inferred from a failed COURT binding. */
    public static final ContextKey<Boolean> CAPITAL_SOVEREIGN_NAMED = ContextKey.of("capital.sovereign_named", Boolean.class);
    public static final ContextKey<Boolean> CAPITAL_SOVEREIGN_FEMALE = ContextKey.of("capital.sovereign_female", Boolean.class);
    public static final ContextKey<Boolean> CAPITAL_CONSORT_NAMED = ContextKey.of("capital.consort_named", Boolean.class);
    public static final ContextKey<Boolean> CAPITAL_HOUSE_PRESENT = ContextKey.of("capital.house_present", Boolean.class);
    public static final ContextKey<Boolean> CAPITAL_HOUSE_WORDS_PRESENT = ContextKey.of("capital.house_words_present", Boolean.class);
    /** The speaker's resolved title id, {@code none} when they hold none. */
    public static final ContextKey<String> CAPITAL_TITLE = ContextKey.of("capital.title", String.class);
    /** Capitals' own rank value for that title, so content can gate on "knight or above". */
    public static final ContextKey<Integer> CAPITAL_TITLE_RANK = ContextKey.of("capital.title_rank", Integer.class);
    /** {@code none}, {@code master_of_laws}, {@code ambassador}. */
    public static final ContextKey<String> CAPITAL_OFFICE = ContextKey.of("capital.office", String.class);
    /** {@code friend}, {@code enemy}, {@code neutral}, or {@code unknown} when the service is unbound. */
    public static final ContextKey<String> CAPITAL_CROWN_STANDING = ContextKey.of("capital.crown_standing", String.class);
    public static final ContextKey<Boolean> CAPITAL_ROYAL_HOUSEHOLD = ContextKey.of("capital.royal_household", Boolean.class);
    public static final ContextKey<Boolean> CAPITAL_ROYAL_GUARD = ContextKey.of("capital.royal_guard", Boolean.class);
    public static final ContextKey<Boolean> CAPITAL_DISGRACED = ContextKey.of("capital.disgraced", Boolean.class);
    /** The speaker's house name, empty-string-free: unknown rather than blank when they have none. */
    public static final ContextKey<String> CAPITAL_HOUSE = ContextKey.of("capital.house", String.class);
    /** {@code noble}, {@code great}, {@code royal}. */
    public static final ContextKey<String> CAPITAL_HOUSE_TIER = ContextKey.of("capital.house_tier", String.class);
    /** True when this capital is at war with any other. Unavailable when diplomacy talk is off. */
    public static final ContextKey<Boolean> CAPITAL_AT_WAR = ContextKey.of("capital.at_war", Boolean.class);
    /** True when this capital holds any alliance. Unavailable when diplomacy talk is off. */
    public static final ContextKey<Boolean> CAPITAL_ALLIED = ContextKey.of("capital.allied", Boolean.class);
    public static final ContextKey<Boolean> CAPITAL_MOURNING = ContextKey.of("capital.mourning", Boolean.class);
    /** True when <em>some</em> player holds the throne — not necessarily the one being spoken to. */
    public static final ContextKey<Boolean> CAPITAL_SOVEREIGN_IS_PLAYER = ContextKey.of("capital.sovereign_is_player", Boolean.class);
    /** True when the player in this conversation is the sovereign. */
    public static final ContextKey<Boolean> CAPITAL_PLAYER_IS_SOVEREIGN = ContextKey.of("capital.player_is_sovereign", Boolean.class);
    /** {@code same}, {@code foreign}, {@code none} — where the player has declared their allegiance. */
    public static final ContextKey<String> CAPITAL_PLAYER_ALLEGIANCE = ContextKey.of("capital.player_allegiance", String.class);
    public static final ContextKey<Boolean> CAPITAL_HEIR_NAMED = ContextKey.of("capital.heir_named", Boolean.class);
    /** True while this villager's title change is recent and unremarked (see {@code CourtRoleMemory}). */
    public static final ContextKey<Boolean> CAPITAL_TITLE_CHANGED = ContextKey.of("capital.title_changed", Boolean.class);
    /** The title held before the recent change; unknown when there has not been one. */
    public static final ContextKey<String> CAPITAL_PREVIOUS_TITLE = ContextKey.of("capital.previous_title", String.class);

    // --- Standing (MCA: Reputation public profiles; written only by ReputationContextSource) ---
    // Every field here reads UNAVAILABLE without MCA: Reputation, without its profile layer, or for a
    // villager whose community cannot be named, so a profile-gated scene self-hides rather than
    // misfiring on a false. None of them is warmth: recognition says how widely a player is known,
    // not how well they are liked, and no line may turn one into the other.
    /** Whether this villager knows any public deed of the player's at all. The gate to open with. */
    public static final ContextKey<Boolean> STANDING_SPEAKER_KNOWS_PLAYER =
            ContextKey.of("standing.speaker_knows_player", Boolean.class);
    /** The recognition tier this villager's own knowledge puts the player in, e.g. {@code noticed}. */
    public static final ContextKey<String> STANDING_SPEAKER_RECOGNITION_TIER =
            ContextKey.of("standing.speaker_recognition_tier", String.class);
    /** At most three facet ids this villager would describe the player by, strongest first. */
    public static final ContextKey<Set<String>> STANDING_SPEAKER_KNOWN_FOR =
            ContextKey.generic("standing.speaker_known_for", Set.class);

    // --- Crime (1.8.0; MCA: Crime; written only by CrimeContextSource) ---------------------------
    // Every field reads UNAVAILABLE without MCA: Crime. Coarse on purpose: what a villager could know.
    /** Whether MCA: Crime currently holds a warrant on the player — the posters are up. */
    public static final ContextKey<Boolean> CRIME_WANTED = ContextKey.volatileOf("crime.wanted", Boolean.class);
    /** {@code lawful}, {@code neutral} or {@code outlaw}: how the village's law currently classes the player. */
    public static final ContextKey<String> CRIME_BAND = ContextKey.volatileOf("crime.band", String.class);
    /** Whether the player is serving a jail sentence right now. */
    public static final ContextKey<Boolean> CRIME_JAILED = ContextKey.volatileOf("crime.jailed", Boolean.class);
    /** Whether the speaker is the law — a guard or an archer — whose lines about a warrant differ from a farmer's. */
    public static final ContextKey<Boolean> CRIME_SPEAKER_IS_LAW = ContextKey.of("crime.speaker_is_law", Boolean.class);

    // --- Townstead (1.8.0; written only by TownsteadContextSource) -------------------------------
    /** True when Townstead is live and has a snapshot of this villager. */
    public static final ContextKey<Boolean> TOWNSTEAD_PRESENT = ContextKey.of("townstead.present", Boolean.class);
    /** {@code work}, {@code meet}, {@code rest} or {@code idle}: what the villager's shift has them doing. */
    public static final ContextKey<String> TOWNSTEAD_ACTIVITY = ContextKey.volatileOf("townstead.activity", String.class);
    /** {@code none}, {@code hunger}, {@code thirst}, {@code fatigue} or {@code collapsed}. */
    public static final ContextKey<String> TOWNSTEAD_NEED = ContextKey.volatileOf("townstead.need", String.class);
    public static final ContextKey<Boolean> TOWNSTEAD_NEED_CRISIS = ContextKey.volatileOf("townstead.need_crisis", Boolean.class);
    public static final ContextKey<String> TOWNSTEAD_HUNGER = ContextKey.volatileOf("townstead.hunger", String.class);
    public static final ContextKey<String> TOWNSTEAD_THIRST = ContextKey.volatileOf("townstead.thirst", String.class);
    public static final ContextKey<String> TOWNSTEAD_FATIGUE = ContextKey.volatileOf("townstead.fatigue", String.class);
    public static final ContextKey<String> TOWNSTEAD_LIFE_STAGE = ContextKey.of("townstead.life_stage", String.class);
    /** {@code child}, {@code young}, {@code adult}, {@code senior} or {@code ageless}. */
    public static final ContextKey<String> TOWNSTEAD_AGE = ContextKey.of("townstead.age", String.class);
    public static final ContextKey<Integer> TOWNSTEAD_PROFESSION_LEVEL =
            ContextKey.of("townstead.profession_level", Integer.class);
    public static final ContextKey<Set<String>> TOWNSTEAD_SKILLS = ContextKey.generic("townstead.skills", Set.class);
    /** The building family the villager is standing in, or empty outside one. */
    public static final ContextKey<String> TOWNSTEAD_BUILDING = ContextKey.volatileOf("townstead.building", String.class);
    public static final ContextKey<String> TOWNSTEAD_SPECIES = ContextKey.of("townstead.species", String.class);
    public static final ContextKey<Integer> TOWNSTEAD_SPIRIT_TIER = ContextKey.of("townstead.spirit_tier", Integer.class);
    public static final ContextKey<String> TOWNSTEAD_SPIRIT = ContextKey.of("townstead.spirit", String.class);
    /** {@code settlement}, {@code single}, {@code blend} or {@code mixed}. */
    public static final ContextKey<String> TOWNSTEAD_SPIRIT_KIND = ContextKey.of("townstead.spirit_kind", String.class);
    public static final ContextKey<Integer> TOWNSTEAD_MONTH = ContextKey.of("townstead.month", Integer.class);
    public static final ContextKey<Integer> TOWNSTEAD_WEEKDAY = ContextKey.of("townstead.weekday", Integer.class);

    // --- Townstead API v1 (1.8.2; written only by TownsteadContextSource) -------------------------
    // Each is UNAVAILABLE without Townstead 0.8.0's public API or with the feature switched off, and
    // UNKNOWN when Townstead could not say. A need switched off for this villager reads "disabled".
    /** Body-temperature band: {@code freezing} … {@code sweltering}, or {@code disabled}. Never a degree. */
    public static final ContextKey<String> TOWNSTEAD_TEMPERATURE = ContextKey.volatileOf("townstead.temperature", String.class);
    /** {@code cold}, {@code hot} or {@code comfortable}: which way the temperature band leans. */
    public static final ContextKey<String> TOWNSTEAD_THERMAL = ContextKey.volatileOf("townstead.thermal", String.class);
    /** Townstead's own tier in the current trade, one-based; the clear name for {@code profession_level}. */
    public static final ContextKey<Integer> TOWNSTEAD_PROFESSION_TIER = ContextKey.of("townstead.profession_tier", Integer.class);
    /** The trade's own top tier, never an assumed five. */
    public static final ContextKey<Integer> TOWNSTEAD_MAX_TIER = ContextKey.of("townstead.max_tier", Integer.class);
    /** {@code training}, {@code mastered}, {@code untracked} (a trade with no progression) or {@code none}. */
    public static final ContextKey<String> TOWNSTEAD_TRAINING = ContextKey.of("townstead.training", String.class);
    /** {@code active}, {@code paused}, {@code idle} or {@code unassigned}: the worksite this villager runs. */
    public static final ContextKey<String> TOWNSTEAD_WORK = ContextKey.volatileOf("townstead.work", String.class);
    /** {@code none}, {@code traveling}, {@code present}, {@code complete} or {@code interrupted}. */
    public static final ContextKey<String> TOWNSTEAD_HANGOUT = ContextKey.volatileOf("townstead.hangout", String.class);
    /** The hangout venue's path ({@code tavern}) while visiting one. */
    public static final ContextKey<String> TOWNSTEAD_VENUE = ContextKey.volatileOf("townstead.venue", String.class);
    /** The settlement's registered Townstead culture id; the settlement's, never the villager's upbringing. */
    public static final ContextKey<String> TOWNSTEAD_CULTURE = ContextKey.of("townstead.culture", String.class);
    /** {@code resented} … {@code beloved}: how firmly Townstead's own government holds, where it governs. */
    public static final ContextKey<String> TOWNSTEAD_LEGITIMACY = ContextKey.of("townstead.legitimacy", String.class);
    /**
     * {@code none}, {@code some} or {@code many}: how much this villager has heard, from Townstead's
     * belief side. Wording only — never a gate on anything mechanical.
     */
    public static final ContextKey<String> TOWNSTEAD_HEARD = ContextKey.volatileOf("townstead.heard", String.class);

    // --- Civic network (MCA: Kingdoms; written only by CivicContextSource) ---------------------
    /** True only when the actual speaker is an authored civic contact visible to this requester. */
    public static final ContextKey<Boolean> CIVIC_CONTACT = ContextKey.of("civic.contact", Boolean.class);
    public static final ContextKey<String> CIVIC_ORGANIZATION = ContextKey.of("civic.organization", String.class);
    /** Translation key supplied by the civic provider; never a hidden settlement name. */
    public static final ContextKey<String> CIVIC_ORGANIZATION_NAME_KEY =
            ContextKey.of("civic.organization_name_key", String.class);
    public static final ContextKey<String> CIVIC_ROLE = ContextKey.of("civic.role", String.class);
    public static final ContextKey<Boolean> CIVIC_SERVICES_AVAILABLE =
            ContextKey.of("civic.services_available", Boolean.class);
    public static final ContextKey<Boolean> CIVIC_INTRODUCTION_QUALIFIED =
            ContextKey.of("civic.introduction_qualified", Boolean.class);
    public static final ContextKey<Boolean> CIVIC_COMMISSION_QUALIFIED =
            ContextKey.of("civic.commission_qualified", Boolean.class);
    public static final ContextKey<List<String>> CIVIC_INTRODUCTION_REASONS =
            ContextKey.generic("civic.introduction_reasons", List.class);
    public static final ContextKey<List<String>> CIVIC_COMMISSION_REASONS =
            ContextKey.generic("civic.commission_reasons", List.class);
    public static final ContextKey<Long> CIVIC_STATE_REVISION = ContextKey.of("civic.state_revision", Long.class);
    public static final ContextKey<Long> CIVIC_POLICY_REVISION = ContextKey.of("civic.policy_revision", Long.class);

    // --- MCA: Kingdoms realms (1.8.4), from Kingdoms' political conversation contract, filtered by viewer. ---
    /** True only when the speaker serves an MCA: Kingdoms realm that hears this viewer (the viewer is no outlaw there). */
    public static final ContextKey<Boolean> REALM_CONTACT = ContextKey.of("realm.contact", Boolean.class);
    public static final ContextKey<String> REALM_NAME = ContextKey.of("realm.name", String.class);
    /** {@code ruler}, {@code regent}, {@code official:<role>} or {@code resident}. */
    public static final ContextKey<String> REALM_ROLE = ContextKey.of("realm.role", String.class);
    public static final ContextKey<Boolean> REALM_RESIDENT = ContextKey.of("realm.resident", Boolean.class);
    public static final ContextKey<Boolean> REALM_CAN_PETITION = ContextKey.of("realm.can_petition", Boolean.class);
    public static final ContextKey<Boolean> REALM_CAN_AUDIENCE = ContextKey.of("realm.can_audience", Boolean.class);
    public static final ContextKey<Boolean> REALM_CAN_FAVOUR = ContextKey.of("realm.can_favour", Boolean.class);
    public static final ContextKey<Boolean> REALM_CAN_WORK = ContextKey.of("realm.can_work", Boolean.class);

    // --- 2.0.0 Social Identity v2 (owned by SocialIdentityContextSource) -----------------------
    public static final ContextKey<Set<String>> SOCIAL_IDENTITY_HOBBIES =
            ContextKey.generic("social_identity.hobbies", Set.class);
    public static final ContextKey<String> SOCIAL_IDENTITY_CULTURAL_BACKGROUND =
            ContextKey.of("social_identity.cultural_background", String.class);
    public static final ContextKey<String> SOCIAL_IDENTITY_RELIGIOUS_INTEREST =
            ContextKey.of("social_identity.religious_interest", String.class);
    public static final ContextKey<Set<String>> SOCIAL_IDENTITY_FAMILIAR_LOCATIONS =
            ContextKey.generic("social_identity.familiar_locations", Set.class);
    public static final ContextKey<String> SOCIAL_IDENTITY_PERSONALITY_SUMMARY =
            ContextKey.of("social_identity.personality_summary", String.class);

    // --- 2.0.0 Emotional Context (owned by EmotionalContextSource) -----------------------------
    public static final ContextKey<String> EMOTION_DOMINANT =
            ContextKey.volatileOf("emotion.dominant", String.class);
    public static final ContextKey<String> EMOTION_INTENSITY_BAND =
            ContextKey.volatileOf("emotion.intensity_band", String.class);
    public static final ContextKey<String> EMOTION_VALENCE =
            ContextKey.volatileOf("emotion.valence", String.class);
    public static final ContextKey<String> EMOTION_CAUSE =
            ContextKey.volatileOf("emotion.cause", String.class);

    // --- 2.0.0 Personal Memory Context (owned by MemoryContextSource) --------------------------
    public static final ContextKey<Boolean> MEMORY_HAS_SHARED_PAST =
            ContextKey.of("memory.has_shared_past", Boolean.class);
    public static final ContextKey<Integer> MEMORY_COUNT =
            ContextKey.of("memory.count", Integer.class);
    public static final ContextKey<Set<String>> MEMORY_RECENT_CATEGORIES =
            ContextKey.generic("memory.recent_categories", Set.class);
    public static final ContextKey<Boolean> MEMORY_HAS_LONG_ABSENCE =
            ContextKey.of("memory.has_long_absence", Boolean.class);

    // --- 2.0.0 Multidimensional Relationship (owned by RelationshipContextSource) --------------
    public static final ContextKey<String> REL_V2_TRUST_BAND =
            ContextKey.of("rel.trust_band", String.class);
    public static final ContextKey<String> REL_V2_RESPECT_BAND =
            ContextKey.of("rel.respect_band", String.class);
    public static final ContextKey<String> REL_V2_FAMILIARITY_BAND =
            ContextKey.of("rel.familiarity_band", String.class);
    public static final ContextKey<String> REL_V2_AFFECTION_BAND =
            ContextKey.of("rel.affection_band", String.class);
    public static final ContextKey<Set<String>> REL_V2_ROLES =
            ContextKey.generic("rel.roles", Set.class);
    public static final ContextKey<Boolean> REL_V2_HAS_CONFLICT =
            ContextKey.volatileOf("rel.has_conflict", Boolean.class);

    // --- 2.0.0 Information & Epistemic Tier (owned by InformationContextSource) ----------------
    public static final ContextKey<Boolean> INFO_HAS_LOCAL_NEWS =
            ContextKey.volatileOf("info.has_local_news", Boolean.class);
    public static final ContextKey<String> INFO_TOP_CLAIM =
            ContextKey.volatileOf("info.top_claim", String.class);
    public static final ContextKey<String> INFO_EPISTEMIC_TIER =
            ContextKey.volatileOf("info.epistemic_tier", String.class);

    // --- 2.0.0 Shared Life & Invitations (owned by SocialLifeContextSource) --------------------
    public static final ContextKey<Integer> SOCIAL_LIFE_PENDING_INVITATIONS =
            ContextKey.volatileOf("social_life.pending_invitations", Integer.class);
    public static final ContextKey<String> SOCIAL_LIFE_ACTIVE_AMBITION =
            ContextKey.of("social_life.active_ambition", String.class);
    public static final ContextKey<Boolean> SOCIAL_LIFE_IN_ACTIVITY =
            ContextKey.volatileOf("social_life.in_activity", Boolean.class);
    public static final ContextKey<Integer> SOCIAL_LIFE_UNREAD_LETTERS =
            ContextKey.volatileOf("social_life.unread_letters", Integer.class);

    // --- 2.0.0 Ecosystem Integrations (owned by EcosystemContextSource) ------------------------
    public static final ContextKey<Set<String>> ECO_ACTIVE_INTEGRATIONS =
            ContextKey.generic("eco.active_integrations", Set.class);
    public static final ContextKey<String> ECO_PLAYER_GUILD_ROLE =
            ContextKey.of("eco.player_guild_role", String.class);
    public static final ContextKey<String> ECO_COMMERCE_LOYALTY =
            ContextKey.of("eco.commerce_loyalty", String.class);
    public static final ContextKey<String> ECO_CRAFT_RECOGNITION =
            ContextKey.of("eco.craft_recognition", String.class);

    // --- MCA: Mob Compatibility (owned by MobCompatContextSource) -------------------------------
    public static final ContextKey<Boolean> MOBCOMPAT_PRESENT =
            ContextKey.of("mobcompat.present", Boolean.class);
    public static final ContextKey<String> MOBCOMPAT_SPECIES =
            ContextKey.of("mobcompat.species", String.class);
    public static final ContextKey<String> MOBCOMPAT_SUBROLE =
            ContextKey.of("mobcompat.subrole", String.class);
    public static final ContextKey<String> MOBCOMPAT_STANDING =
            ContextKey.volatileOf("mobcompat.standing", String.class);
    public static final ContextKey<Boolean> MOBCOMPAT_HOSTILE_ROLE =
            ContextKey.of("mobcompat.hostile_role", Boolean.class);
    public static final ContextKey<Boolean> MOBCOMPAT_NATIVE_TRADER =
            ContextKey.of("mobcompat.native_trader", Boolean.class);
    public static final ContextKey<Boolean> MOBCOMPAT_AQUATIC =
            ContextKey.of("mobcompat.aquatic", Boolean.class);
    public static final ContextKey<Boolean> MOBCOMPAT_SUBTERRANEAN =
            ContextKey.of("mobcompat.subterranean", Boolean.class);
    public static final ContextKey<String> MOBCOMPAT_ADAPTER =
            ContextKey.of("mobcompat.adapter", String.class);
    public static final ContextKey<String> MOBCOMPAT_SURRENDER_STAGE =
            ContextKey.volatileOf("mobcompat.surrender_stage", String.class);
    public static final ContextKey<String> MOBCOMPAT_SURRENDER_CAUSE =
            ContextKey.of("mobcompat.surrender_cause", String.class);
    public static final ContextKey<Boolean> MOBCOMPAT_EVER_SURRENDERED =
            ContextKey.of("mobcompat.ever_surrendered", Boolean.class);
    public static final ContextKey<Integer> MOBCOMPAT_BETRAYAL_COUNT =
            ContextKey.volatileOf("mobcompat.betrayal_count", Integer.class);
    public static final ContextKey<Boolean> MOBCOMPAT_REDEEMED =
            ContextKey.volatileOf("mobcompat.redeemed", Boolean.class);
    public static final ContextKey<Boolean> MOBCOMPAT_TRIGGER_PLAYER =
            ContextKey.volatileOf("mobcompat.trigger_player", Boolean.class);
    public static final ContextKey<String> MOBCOMPAT_LIFECYCLE =
            ContextKey.volatileOf("mobcompat.lifecycle", String.class);
    public static final ContextKey<String> MOBCOMPAT_ACTOR_TYPE =
            ContextKey.of("mobcompat.actor_type", String.class);
    public static final ContextKey<Boolean> MOBCOMPAT_CIVILIAN =
            ContextKey.volatileOf("mobcompat.civilian", Boolean.class);
    public static final ContextKey<Boolean> MOBCOMPAT_QUEST_GIVER =
            ContextKey.volatileOf("mobcompat.quest_giver", Boolean.class);
    public static final ContextKey<Boolean> MOBCOMPAT_TEMPORARY =
            ContextKey.of("mobcompat.temporary", Boolean.class);
    public static final ContextKey<String> MOBCOMPAT_FACTION_ALIGNMENT =
            ContextKey.volatileOf("mobcompat.faction_alignment", String.class);

    // --- Heartstead (pueblovivo, owned by HeartsteadContextSource) -----------------------------
    public static final ContextKey<Boolean> HEARTSTEAD_PRESENT =
            ContextKey.of("heartstead.present", Boolean.class);
    public static final ContextKey<String> HEARTSTEAD_NEEDS_OWNER =
            ContextKey.of("heartstead.needs_owner", String.class);
    public static final ContextKey<String> HEARTSTEAD_SCHEDULE_OWNER =
            ContextKey.of("heartstead.schedule_owner", String.class);
    public static final ContextKey<String> HEARTSTEAD_HUNGER =
            ContextKey.volatileOf("heartstead.hunger", String.class);
    public static final ContextKey<String> HEARTSTEAD_ENERGY =
            ContextKey.volatileOf("heartstead.energy", String.class);
    public static final ContextKey<String> HEARTSTEAD_SOCIAL =
            ContextKey.volatileOf("heartstead.social", String.class);
    public static final ContextKey<String> HEARTSTEAD_FUN =
            ContextKey.volatileOf("heartstead.fun", String.class);
    public static final ContextKey<String> HEARTSTEAD_COMFORT =
            ContextKey.volatileOf("heartstead.comfort", String.class);
    public static final ContextKey<String> HEARTSTEAD_LOWEST_NEED =
            ContextKey.volatileOf("heartstead.lowest_need", String.class);
    public static final ContextKey<String> HEARTSTEAD_MOOD =
            ContextKey.volatileOf("heartstead.mood", String.class);
    public static final ContextKey<String> HEARTSTEAD_TOP_MOODLET =
            ContextKey.volatileOf("heartstead.top_moodlet", String.class);
    public static final ContextKey<String> HEARTSTEAD_ACTIVITY =
            ContextKey.volatileOf("heartstead.activity", String.class);
    public static final ContextKey<String> HEARTSTEAD_ROUTINE_SLOT =
            ContextKey.volatileOf("heartstead.routine_slot", String.class);
    public static final ContextKey<Boolean> HEARTSTEAD_URGENT =
            ContextKey.volatileOf("heartstead.urgent", Boolean.class);
    public static final ContextKey<String> HEARTSTEAD_TEMPERAMENT =
            ContextKey.of("heartstead.temperament", String.class);
    public static final ContextKey<String> HEARTSTEAD_HOBBY =
            ContextKey.of("heartstead.hobby", String.class);
    public static final ContextKey<String> HEARTSTEAD_FAVORITE_FOOD =
            ContextKey.of("heartstead.favorite_food", String.class);
    public static final ContextKey<String> HEARTSTEAD_TOP_SKILL =
            ContextKey.of("heartstead.top_skill", String.class);
    public static final ContextKey<String> HEARTSTEAD_BEST_FRIEND =
            ContextKey.of("heartstead.best_friend", String.class);
    public static final ContextKey<String> HEARTSTEAD_RIVAL =
            ContextKey.of("heartstead.rival", String.class);
    public static final ContextKey<Integer> HEARTSTEAD_BOND_COUNT =
            ContextKey.of("heartstead.bond_count", Integer.class);
    public static final ContextKey<String> HEARTSTEAD_RECENT_GOSSIP =
            ContextKey.volatileOf("heartstead.recent_gossip", String.class);
    public static final ContextKey<Boolean> HEARTSTEAD_IS_CHEF =
            ContextKey.of("heartstead.is_chef", Boolean.class);
    public static final ContextKey<String> HEARTSTEAD_VENUE_NAME =
            ContextKey.of("heartstead.venue_name", String.class);
    public static final ContextKey<String> HEARTSTEAD_VENUE_TYPE =
            ContextKey.of("heartstead.venue_type", String.class);
    public static final ContextKey<Integer> HEARTSTEAD_VENUE_COUNT =
            ContextKey.of("heartstead.venue_count", Integer.class);
    public static final ContextKey<Boolean> HEARTSTEAD_HAS_PET =
            ContextKey.of("heartstead.has_pet", Boolean.class);
    public static final ContextKey<String> HEARTSTEAD_PET_NAME =
            ContextKey.of("heartstead.pet_name", String.class);
    public static final ContextKey<Integer> HEARTSTEAD_ZOO_COUNT =
            ContextKey.of("heartstead.zoo_count", Integer.class);
    public static final ContextKey<String> HEARTSTEAD_FAVORITE_ANIMAL =
            ContextKey.of("heartstead.favorite_animal", String.class);
    public static final ContextKey<String> HEARTSTEAD_VILLAGE_RANK =
            ContextKey.of("heartstead.village_rank", String.class);
    public static final ContextKey<Integer> HEARTSTEAD_PROSPERITY =
            ContextKey.of("heartstead.prosperity", Integer.class);
    public static final ContextKey<String> HEARTSTEAD_HOUSE_QUALITY =
            ContextKey.of("heartstead.house_quality", String.class);
    public static final ContextKey<Integer> HEARTSTEAD_BUILDING_COUNT =
            ContextKey.of("heartstead.building_count", Integer.class);
    public static final ContextKey<Boolean> HEARTSTEAD_HAS_QUEST =
            ContextKey.volatileOf("heartstead.has_quest", Boolean.class);
    public static final ContextKey<String> HEARTSTEAD_QUEST_STATE =
            ContextKey.volatileOf("heartstead.quest_state", String.class);
    public static final ContextKey<String> HEARTSTEAD_QUEST_TITLE =
            ContextKey.volatileOf("heartstead.quest_title", String.class);
    public static final ContextKey<Boolean> HEARTSTEAD_IS_COMBATANT =
            ContextKey.of("heartstead.is_combatant", Boolean.class);
    public static final ContextKey<String> HEARTSTEAD_RPG_CLASS =
            ContextKey.of("heartstead.rpg_class", String.class);
    public static final ContextKey<Integer> HEARTSTEAD_RPG_LEVEL =
            ContextKey.of("heartstead.rpg_level", Integer.class);
    public static final ContextKey<String> HEARTSTEAD_TROOP_ORDER =
            ContextKey.volatileOf("heartstead.troop_order", String.class);

    // --- Vampirism / Werewolves ---------------------------------------------------------------
    public static final ContextKey<Boolean> SUPERNATURAL_VAMPIRISM_LOADED =
            ContextKey.of("supernatural.vampirism_loaded", Boolean.class);
    public static final ContextKey<Boolean> SUPERNATURAL_WEREWOLVES_LOADED =
            ContextKey.of("supernatural.werewolves_loaded", Boolean.class);
    public static final ContextKey<String> SUPERNATURAL_SPEAKER_FACTION =
            ContextKey.volatileOf("supernatural.speaker_faction", String.class);
    public static final ContextKey<String> SUPERNATURAL_SPEAKER_FORM =
            ContextKey.volatileOf("supernatural.speaker_form", String.class);
    public static final ContextKey<Boolean> SUPERNATURAL_SPEAKER_CAN_TALK =
            ContextKey.volatileOf("supernatural.speaker_can_talk", Boolean.class);
    public static final ContextKey<String> SUPERNATURAL_VIEWER_PUBLIC_FACTION =
            ContextKey.volatileOf("supernatural.viewer_public_faction", String.class);
    public static final ContextKey<Boolean> SUPERNATURAL_VIEWER_DISGUISED =
            ContextKey.volatileOf("supernatural.viewer_disguised", Boolean.class);
    public static final ContextKey<String> SUPERNATURAL_VILLAGE_FACTION =
            ContextKey.volatileOf("supernatural.village_faction", String.class);
    public static final ContextKey<Boolean> SUPERNATURAL_VILLAGE_CONTESTED =
            ContextKey.volatileOf("supernatural.village_contested", Boolean.class);

    // --- MCA: Romantic Expansion (per-player & strictly confidant-scoped) ---------------------
    public static final ContextKey<Boolean> ROMANTIC_PRESENT =
            ContextKey.of("romantic.present", Boolean.class);
    public static final ContextKey<Boolean> ROMANTIC_ENGAGED_TO_PLAYER =
            ContextKey.volatileOf("romantic.engaged_to_player", Boolean.class);
    public static final ContextKey<Boolean> ROMANTIC_MARRIED_TO_PLAYER =
            ContextKey.volatileOf("romantic.married_to_player", Boolean.class);
    public static final ContextKey<Boolean> ROMANTIC_SEPARATED_RECENTLY =
            ContextKey.volatileOf("romantic.separated_recently", Boolean.class);
    public static final ContextKey<Boolean> ROMANTIC_PARTNER_IS_PLAYER =
            ContextKey.volatileOf("romantic.partner_is_player", Boolean.class);
    public static final ContextKey<Boolean> ROMANTIC_IN_SHARED_UMBRELLA =
            ContextKey.volatileOf("romantic.in_shared_umbrella", Boolean.class);
    public static final ContextKey<Boolean> ROMANTIC_CARRYING =
            ContextKey.volatileOf("romantic.carrying", Boolean.class);
    public static final ContextKey<Boolean> ROMANTIC_PREGNANT =
            ContextKey.volatileOf("romantic.pregnant", Boolean.class);
    public static final ContextKey<Boolean> ROMANTIC_CONFIDANT_KNOWS_ENGAGEMENT =
            ContextKey.volatileOf("romantic.confidant_knows_engagement", Boolean.class);
    public static final ContextKey<Boolean> ROMANTIC_CONFIDANT_KNOWS_UMBRELLA =
            ContextKey.volatileOf("romantic.confidant_knows_umbrella", Boolean.class);
    public static final ContextKey<Boolean> ROMANTIC_HAD_BOUQUET =
            ContextKey.volatileOf("romantic.had_bouquet", Boolean.class);
    public static final ContextKey<Boolean> ROMANTIC_HAD_SHARED_UMBRELLA =
            ContextKey.volatileOf("romantic.had_shared_umbrella", Boolean.class);
    public static final ContextKey<Boolean> ROMANTIC_CONFIDANT_PREFERS_LISTEN =
            ContextKey.volatileOf("romantic.confidant_prefers_listen", Boolean.class);
    public static final ContextKey<Boolean> ROMANTIC_CONFIDANT_CAN_FOLLOW_UP_WEDDING =
            ContextKey.volatileOf("romantic.confidant_can_follow_up_wedding", Boolean.class);
    public static final ContextKey<Boolean> ROMANTIC_CONFIDANT_UMBRELLA_FOND =
            ContextKey.volatileOf("romantic.confidant_umbrella_fond", Boolean.class);
    public static final ContextKey<Boolean> ROMANTIC_CONFIDANT_UMBRELLA_MISHAP =
            ContextKey.volatileOf("romantic.confidant_umbrella_mishap", Boolean.class);
    public static final ContextKey<Boolean> ROMANTIC_CONFIDANT_CAN_RECALL_RAINY_UMBRELLA =
            ContextKey.volatileOf("romantic.confidant_can_recall_rainy_umbrella", Boolean.class);

    // --- MCA Social Expansion (strictly read-only per (player, villager) contact) --------------
    public static final ContextKey<Boolean> SOCIAL_EXP_IS_CONTACT =
            ContextKey.volatileOf("social_expansion.is_contact", Boolean.class);
    public static final ContextKey<String> SOCIAL_EXP_CHANNEL =
            ContextKey.volatileOf("social_expansion.channel", String.class);
    public static final ContextKey<Boolean> SOCIAL_EXP_COMPLETED_EXCHANGE =
            ContextKey.volatileOf("social_expansion.completed_exchange", Boolean.class);
    public static final ContextKey<Integer> SOCIAL_EXP_TENSION =
            ContextKey.volatileOf("social_expansion.tension", Integer.class);
    public static final ContextKey<Boolean> SOCIAL_EXP_CAN_APOLOGIZE =
            ContextKey.volatileOf("social_expansion.can_apologize", Boolean.class);
    public static final ContextKey<Boolean> SOCIAL_EXP_CAN_RECONCILE =
            ContextKey.volatileOf("social_expansion.can_reconcile", Boolean.class);
    public static final ContextKey<Boolean> SOCIAL_EXP_APOLOGY_ACCEPTED =
            ContextKey.volatileOf("social_expansion.apology_accepted", Boolean.class);
    public static final ContextKey<Boolean> SOCIAL_EXP_RECONCILED_CHECKIN_READY =
            ContextKey.volatileOf("social_expansion.reconciled_checkin_ready", Boolean.class);
    public static final ContextKey<Boolean> SOCIAL_EXP_HAS_REUNION =
            ContextKey.volatileOf("social_expansion.has_reunion", Boolean.class);
    public static final ContextKey<String> SOCIAL_EXP_DISCOVERED_FAVORITE =
            ContextKey.volatileOf("social_expansion.discovered_favorite", String.class);

    /**
     * Forces this class to initialise.
     *
     * <p>{@link ContextKey#byId} and {@link ContextKey#all} both call it, because a lookup that ran
     * before any key constant had been touched would consult an empty registry and report a perfectly
     * valid field name as unknown.
     */
    static void touch() {
        // Body intentionally empty: invoking any static method of a class initialises it (JLS 12.4.1),
        // so the call itself is the whole mechanism.
    }
}
