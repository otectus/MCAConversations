package dev.otectus.mcaconversations.hub;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The five things a dynamic hub entry is allowed to be about (spec §14.2, §14.3).
 *
 * <p>A dynamic label may not expose a secret, diagnose an emotion, or name a person the player has
 * not heard about. The simplest way to guarantee all three is to never let a label carry anything
 * more specific than a domain: "your work" cannot leak a confidence, and "the village" cannot name
 * anybody. Everything specific stays inside the scene, where it is gated by the scene's own
 * conditions and by the privacy the fact was recorded under.
 *
 * <p>{@link #PERSONAL} is deliberately the vaguest of the five. It covers the topics where a
 * specific label would be exactly the leak the plan forbids — fears, regrets, a secret — so its
 * wording says only that there is something, never what.
 */
public enum HubDomain {

    /** The trade, and everything that happens because of it. */
    WORK("work"),

    /** The place and the people in it. */
    VILLAGE("village"),

    /** The villager's inner life. Labelled without ever saying which part. */
    PERSONAL("personal"),

    /** The weather, the food, the day. Nothing at stake. */
    EVERYDAY("everyday"),

    /** The people they are related to, or married to. */
    FAMILY("family");

    private final String key;

    HubDomain(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }

    /**
     * Which domain a topic belongs to.
     *
     * <p>An explicit table rather than a rule derived from the category page, because the two answer
     * different questions: a category is where a player goes looking for something, and a domain is
     * how little a label may say about it. {@code origin} sits in the Personal category and is a
     * village-domain subject; {@code standing} is the reverse.
     */
    public static Optional<HubDomain> ofTopic(String topic) {
        if (topic == null) {
            return Optional.empty();
        }
        String normalized = topic.trim().toLowerCase(Locale.ROOT);
        Optional<HubDomain> declared = dev.otectus.mcaconversations.conversation.ConversationCatalogLoader.active()
                .topic(normalized)
                .flatMap(dev.otectus.mcaconversations.conversation.TopicEntry::hubDomain);
        if (declared.isPresent()) {
            return declared;
        }
        HubDomain builtIn = BY_TOPIC.get(normalized);
        if (builtIn != null) {
            return Optional.of(builtIn);
        }
        return dev.otectus.mcaconversations.social.dialogue.SocialDialogueCatalog.active()
                .topic(normalized)
                .map(entry -> byKey(entry.domain()).orElse(EVERYDAY));
    }

    public static Optional<HubDomain> byKey(String key) {
        if (key == null) {
            return Optional.empty();
        }
        String normalized = key.trim().toLowerCase(Locale.ROOT);
        for (HubDomain domain : values()) {
            if (domain.key.equals(normalized)) {
                return Optional.of(domain);
            }
        }
        return Optional.empty();
    }

    private static final Map<String, HubDomain> BY_TOPIC = Map.ofEntries(
            Map.entry("work", WORK),
            Map.entry("work_offer", WORK),

            Map.entry("village", VILLAGE),
            Map.entry("people", VILLAGE),
            Map.entry("neighbour", VILLAGE),
            Map.entry("rumors", VILLAGE),
            Map.entry("standing", VILLAGE),
            Map.entry("guild_contact", VILLAGE),
            Map.entry("realm_court", VILLAGE),
            Map.entry("kingdom_local_affairs", VILLAGE),
            Map.entry("kingdom_politics_staffing", VILLAGE),
            Map.entry("kingdom_public_concerns", VILLAGE),
            Map.entry("kingdom_diplomacy", VILLAGE),
            Map.entry("kingdom_treasury", VILLAGE),
            Map.entry("kingdom_justice", VILLAGE),
            Map.entry("kingdom_defence", VILLAGE),
            // Townstead's "Life here" (1.8.0): filed by what a label may reveal, not by the page.
            Map.entry("home_and_place", VILLAGE),
            Map.entry("roots", VILLAGE),
            Map.entry("community", VILLAGE),
            Map.entry("wellbeing", PERSONAL),
            Map.entry("age_and_life", PERSONAL),
            Map.entry("mastery", WORK),
            Map.entry("daily_rhythm", EVERYDAY),
            Map.entry("calendar", EVERYDAY),
            Map.entry("place", VILLAGE),
            Map.entry("origin", VILLAGE),

            // Only ever live with MCA Capitals installed; the scenes behind them gate on capital.present.
            Map.entry("crown", VILLAGE),
            Map.entry("court", VILLAGE),
            Map.entry("house", VILLAGE),
            Map.entry("realm", VILLAGE),

            Map.entry("life", PERSONAL),
            Map.entry("dreams", PERSONAL),
            Map.entry("fears", PERSONAL),
            Map.entry("hopes", PERSONAL),
            Map.entry("regrets", PERSONAL),
            Map.entry("feelings", PERSONAL),
            Map.entry("secret", PERSONAL),
            Map.entry("worries", PERSONAL),
            Map.entry("interests", PERSONAL),
            Map.entry("values", PERSONAL),
            Map.entry("memories", PERSONAL),
            Map.entry("firstmet", PERSONAL),
            Map.entry("future", PERSONAL),
            Map.entry("happy", PERSONAL),
            Map.entry("player", PERSONAL),
            Map.entry("shared_history", PERSONAL),

            Map.entry("day", EVERYDAY),
            Map.entry("food", EVERYDAY),
            Map.entry("weather", EVERYDAY),
            Map.entry("season", EVERYDAY),
            Map.entry("routine", EVERYDAY),
            Map.entry("news", EVERYDAY),
            Map.entry("noticed", EVERYDAY),
            Map.entry("checkin", EVERYDAY),

            Map.entry("us", FAMILY),
            Map.entry("family", FAMILY),
            Map.entry("ask_parent", FAMILY),
            Map.entry("checkin_child", FAMILY),
            Map.entry("their_children", FAMILY),

            // MCA: Mob Compatibility species & surrender/redemption topics ("Kindred & Outsiders").
            Map.entry("illager_ways", VILLAGE),
            Map.entry("witch_craft", VILLAGE),
            Map.entry("ribbit_ways", VILLAGE),
            Map.entry("dwarf_ways", VILLAGE),
            Map.entry("goblin_ways", VILLAGE),
            Map.entry("kobold_ways", VILLAGE),
            Map.entry("sea_dweller_ways", VILLAGE),
            Map.entry("wanderer_ways", VILLAGE),
            Map.entry("arcane_ways", WORK),
            Map.entry("service_ways", WORK),
            Map.entry("fantasy_factions_ways", VILLAGE),
            Map.entry("millager_watch", WORK),
            Map.entry("surrender_parley", PERSONAL),
            Map.entry("redeemed_life", PERSONAL),
            // Heartstead (2.0.3): "Village Life & Bonds"
            Map.entry("heartstead_needs_moods", PERSONAL),
            Map.entry("heartstead_daily_life", EVERYDAY),
            Map.entry("heartstead_relationships_romance", PERSONAL),
            Map.entry("heartstead_restaurants_food", EVERYDAY),
            Map.entry("heartstead_pets_zoo", EVERYDAY),
            Map.entry("heartstead_settlement_village", VILLAGE),
            Map.entry("heartstead_favors_quests", VILLAGE),
            Map.entry("heartstead_rpg_military", WORK),
            // Vampirism & Werewolves (2.0.3)
            Map.entry("vampirism_night_routine", PERSONAL),
            Map.entry("vampirism_hunter_watch", VILLAGE),
            Map.entry("vampirism_village_shadow", VILLAGE),
            Map.entry("werewolves_after_the_change", PERSONAL),
            // MCA: Romantic Expansion & Social Expansion (2.0.3)
            Map.entry("romantic_engagement_and_vows", PERSONAL),
            Map.entry("romantic_shared_umbrella", PERSONAL),
            Map.entry("social_expansion_correspondence", PERSONAL),
            Map.entry("social_expansion_repair", PERSONAL));
}
