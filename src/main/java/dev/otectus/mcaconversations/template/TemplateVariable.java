package dev.otectus.mcaconversations.template;

import java.util.Locale;
import java.util.Optional;

/**
 * The template variables {@code conversations_say} supports in its {@code "vars"} list. Values become
 * positional args of the translatable line. <b>Convention:</b> MCA's {@code getTranslatable}
 * auto-prepends the player's (spouse-aware) name as {@code %1$s}, so vars listed in JSON fill
 * {@code %2$s}, {@code %3$s}, … in order.
 *
 * <p>Each variable carries the lang key of its fallback text (namespace {@code mcaconversations}),
 * substituted when the value cannot be resolved — a line must never abort or show a blank.
 */
public enum TemplateVariable {
    VILLAGER_NAME("mcaconversations.fallback.someone"),
    SPOUSE_NAME("mcaconversations.fallback.spouse"),
    VILLAGE_NAME("mcaconversations.fallback.village"),
    LAST_GIFT_ITEM("mcaconversations.fallback.something"),
    TIME_OF_DAY("mcaconversations.fallback.time"),
    PROFESSION_NAME("mcaconversations.fallback.profession"),
    WEATHER("mcaconversations.fallback.weather"),
    SEASON("mcaconversations.fallback.season"),
    HOLIDAY("mcaconversations.fallback.holiday"),

    // --- MCA: Reputation (spec 30.7) ---
    // Every one of these resolves to a neutral localized fallback when that mod is absent or the
    // village has no opinion yet, so a line using them never breaks and never reads as an error.
    /** The player's current standing tier with this villager's village, e.g. "Friend". */
    REPUTATION_TIER("mcaconversations.fallback.reputation_tier"),
    /** The numeric standing. Only for lines that genuinely intend to show a number. */
    REPUTATION_SCORE("mcaconversations.fallback.reputation_score"),
    /** The village the standing is with — distinct from VILLAGE_NAME, which is the villager's home. */
    REPUTATION_VILLAGE("mcaconversations.fallback.reputation_village"),
    /** A recent deed this villager actually knows about. */
    REPUTATION_RECENT_DEED("mcaconversations.fallback.reputation_recent_deed"),
    /** A title the player holds with this village. */
    REPUTATION_TITLE("mcaconversations.fallback.reputation_title"),

    // --- MCA: Capitals ---
    // A villager speaking about their court must never say a blank or a raw uuid, so every one of
    // these falls back to something a person would actually say — "the capital", "our words" — when
    // Capitals is absent, the villager is in no capital, or the office is simply vacant.
    /** The capital's name, which is the MCA village name of the village it is seated at. */
    CAPITAL_NAME("mcaconversations.fallback.capital_name"),
    /** The reigning sovereign's name. */
    SOVEREIGN_NAME("mcaconversations.fallback.sovereign_name"),
    /** {@code King} or {@code Queen}, by the sovereign's gender rather than by the speaker's. */
    SOVEREIGN_TITLE("mcaconversations.fallback.sovereign_title"),
    /** The named heir. Falls back rather than inventing one when the succession is unsettled. */
    HEIR_NAME("mcaconversations.fallback.heir_name"),
    /** The speaker's house. */
    HOUSE_NAME("mcaconversations.fallback.house_name"),
    /** The speaker's house words. */
    HOUSE_WORDS("mcaconversations.fallback.house_words"),
    /** The speaker's own court title, localized. */
    VILLAGER_TITLE("mcaconversations.fallback.villager_title"),
    /** A capital this one is at war with. */
    RIVAL_CAPITAL_NAME("mcaconversations.fallback.rival_capital_name"),
    /** A capital this one is allied with. */
    ALLY_CAPITAL_NAME("mcaconversations.fallback.ally_capital_name"),

    /** Localized public name of the civic contact's organization. */
    CIVIC_ORGANIZATION("mcaconversations.fallback.civic_organization"),

    // --- Townstead (1.8.0). Each falls back to neutral wording when Townstead is absent, switched
    // off, or has nothing to say about this villager, so a line using one never breaks.
    TOWNSTEAD_ROOT("mcaconversations.fallback.townstead_root"),
    TOWNSTEAD_SPECIES("mcaconversations.fallback.townstead_species"),
    TOWNSTEAD_ANCESTRY("mcaconversations.fallback.townstead_ancestry"),
    TOWNSTEAD_LINEAGE("mcaconversations.fallback.townstead_lineage"),
    TOWNSTEAD_LIFE_STAGE("mcaconversations.fallback.townstead_life_stage"),
    TOWNSTEAD_APPARENT_AGE("mcaconversations.fallback.townstead_apparent_age"),
    TOWNSTEAD_AGE_DESCRIPTION("mcaconversations.fallback.townstead_age_description"),
    TOWNSTEAD_PERSONALITY("mcaconversations.fallback.townstead_personality"),
    TOWNSTEAD_PROFESSION_TIER("mcaconversations.fallback.townstead_profession_tier"),
    TOWNSTEAD_PROFESSION_XP("mcaconversations.fallback.townstead_profession_xp"),
    TOWNSTEAD_NEED_STATE("mcaconversations.fallback.townstead_need_state"),
    TOWNSTEAD_SCHEDULE_ACTIVITY("mcaconversations.fallback.townstead_schedule_activity"),
    TOWNSTEAD_SCHEDULE_TEMPLATE("mcaconversations.fallback.townstead_schedule_template"),
    TOWNSTEAD_CALENDAR_DATE("mcaconversations.fallback.townstead_calendar_date"),
    TOWNSTEAD_CALENDAR_MONTH("mcaconversations.fallback.townstead_calendar_month"),
    TOWNSTEAD_CALENDAR_WEEKDAY("mcaconversations.fallback.townstead_calendar_weekday"),
    TOWNSTEAD_SEASON("mcaconversations.fallback.townstead_season"),
    TOWNSTEAD_BUILDING("mcaconversations.fallback.townstead_building"),
    TOWNSTEAD_SPIRIT_READOUT("mcaconversations.fallback.townstead_spirit_readout"),
    TOWNSTEAD_SPIRIT_TIER("mcaconversations.fallback.townstead_spirit_tier"),
    TOWNSTEAD_PRIMARY_SPIRIT("mcaconversations.fallback.townstead_primary_spirit"),
    TOWNSTEAD_SECONDARY_SPIRIT("mcaconversations.fallback.townstead_secondary_spirit"),
    TOWNSTEAD_HERITAGE_SUMMARY("mcaconversations.fallback.townstead_heritage_summary"),
    // --- Townstead API v1 (1.8.2) ---
    /** What the villager's top unpaused production order makes, by the item's own name. */
    TOWNSTEAD_WORK_PRODUCT("mcaconversations.fallback.townstead_work_product"),
    /** The hangout venue the villager is visiting, in plain words. */
    TOWNSTEAD_VENUE("mcaconversations.fallback.townstead_venue"),

    // --- MCA: Mob Compatibility ---
    MOBCOMPAT_SPECIES_NAME("mcaconversations.fallback.mobcompat_species"),
    MOBCOMPAT_ROLE_TITLE("mcaconversations.fallback.mobcompat_role"),
    MOBCOMPAT_HOMELAND("mcaconversations.fallback.mobcompat_homeland"),
    MOBCOMPAT_REDEMPTION_ITEM("mcaconversations.fallback.mobcompat_redemption_item"),
    MOBCOMPAT_FORMER_ROLE("mcaconversations.fallback.mobcompat_former_role"),

    // --- Heartstead (2.0.3). Every variable degrades safely to its fallback when pueblovivo is
    // absent or disabled, or when the villager has no matching state yet. ---
    HEARTSTEAD_MOOD("mcaconversations.fallback.heartstead_mood"),
    HEARTSTEAD_MOODLET("mcaconversations.fallback.heartstead_moodlet"),
    HEARTSTEAD_LOWEST_NEED("mcaconversations.fallback.heartstead_lowest_need"),
    HEARTSTEAD_ACTIVITY("mcaconversations.fallback.heartstead_activity"),
    HEARTSTEAD_FAVORITE_FOOD("mcaconversations.fallback.heartstead_favorite_food"),
    HEARTSTEAD_HOBBY("mcaconversations.fallback.heartstead_hobby"),
    HEARTSTEAD_TOP_SKILL("mcaconversations.fallback.heartstead_top_skill"),
    HEARTSTEAD_FRIEND("mcaconversations.fallback.heartstead_friend"),
    HEARTSTEAD_RIVAL("mcaconversations.fallback.heartstead_rival"),
    HEARTSTEAD_VENUE("mcaconversations.fallback.heartstead_venue"),
    HEARTSTEAD_PET("mcaconversations.fallback.heartstead_pet"),
    HEARTSTEAD_VILLAGE_RANK("mcaconversations.fallback.heartstead_village_rank"),
    HEARTSTEAD_QUEST_TITLE("mcaconversations.fallback.heartstead_quest_title"),
    HEARTSTEAD_RPG_CLASS("mcaconversations.fallback.heartstead_rpg_class"),
    HEARTSTEAD_RPG_LEVEL("mcaconversations.fallback.heartstead_rpg_level"),
    ROMANTIC_PARTNER_NAME("mcaconversations.fallback.romantic_partner"),
    ROMANTIC_GESTURE_KIND("mcaconversations.fallback.romantic_gesture"),
    SOCIAL_EXP_CHANNEL("mcaconversations.fallback.social_exp_channel"),
    SOCIAL_EXP_DISCOVERED_FAVORITE("mcaconversations.fallback.social_exp_favorite"),

    // --- Runecraft / Ecosystem Bridges (2.1.4+). Safe neutral fallbacks when optional mods are absent. ---
    ECO_RUNIC_DEITY("mcaconversations.fallback.eco_runic_deity"),
    ECO_RUNIC_RACE("mcaconversations.fallback.eco_runic_race"),
    ECO_CRAFT_RECOGNITION("mcaconversations.fallback.eco_craft_recognition"),
    ECO_SKILL_VERBS("mcaconversations.fallback.eco_skill_verbs"),
    ECO_MARKET_CAUSE("mcaconversations.fallback.eco_market_cause"),
    ECO_WARFARE_STATUS("mcaconversations.fallback.eco_warfare_status"),
    ECO_COUNCIL_DEBATE("mcaconversations.fallback.eco_council_debate");

    private final String fallbackKey;

    TemplateVariable(String fallbackKey) {
        this.fallbackKey = fallbackKey;
    }

    public String fallbackKey() {
        return fallbackKey;
    }

    /** JSON name, e.g. {@code villager_name}. */
    public String jsonName() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<TemplateVariable> byJsonName(String name) {
        for (TemplateVariable v : values()) {
            if (v.jsonName().equals(name)) {
                return Optional.of(v);
            }
        }
        return Optional.empty();
    }
}
