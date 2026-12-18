package dev.otectus.mcaconversations.client.dialogue.cinematic;

import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicTextures.Icon;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CinematicOptionArtTest {

    @Test
    void everyAtlasIconHasUniqueValidCoordinatesWithin256x256Sheet() {
        Set<String> coords = new HashSet<>();
        for (Icon icon : Icon.values()) {
            assertTrue(icon.u() >= 0 && icon.u() + CinematicTextures.ICON_SIZE <= CinematicTextures.ICON_ATLAS_SIZE,
                    icon + " u out of bounds: " + icon.u());
            assertTrue(icon.v() >= 0 && icon.v() + CinematicTextures.ICON_SIZE <= CinematicTextures.ICON_ATLAS_SIZE,
                    icon + " v out of bounds: " + icon.v());
            String coord = icon.u() + "," + icon.v();
            assertTrue(coords.add(coord), "duplicate atlas slot " + coord + " on " + icon);
        }
    }

    @Test
    void everyStatIconHasUniqueValidCoordinatesWithin128x16Sheet() {
        Set<String> coords = new HashSet<>();
        for (CinematicTextures.StatIcon icon : CinematicTextures.StatIcon.values()) {
            assertTrue(icon.u() >= 0 && icon.u() + CinematicTextures.STAT_ICON_CELL <= CinematicTextures.STAT_ICON_ATLAS_W,
                    icon + " u out of bounds: " + icon.u());
            assertTrue(icon.v() >= 0 && icon.v() + CinematicTextures.STAT_ICON_CELL <= CinematicTextures.STAT_ICON_ATLAS_H,
                    icon + " v out of bounds: " + icon.v());
            assertTrue(icon.tightU() >= icon.u()
                            && icon.tightU() + CinematicTextures.STAT_ICON_DRAW_SIZE <= icon.u() + CinematicTextures.STAT_ICON_CELL,
                    icon + " tightU out of bounds: " + icon.tightU());
            assertTrue(icon.tightV() >= icon.v()
                            && icon.tightV() + CinematicTextures.STAT_ICON_DRAW_SIZE <= icon.v() + CinematicTextures.STAT_ICON_CELL,
                    icon + " tightV out of bounds: " + icon.tightV());
            String coord = icon.u() + "," + icon.v();
            assertTrue(coords.add(coord), "duplicate stat icon slot " + coord + " on " + icon);
        }
    }

    @Test
    void mcaNativeMainOptionsHaveDistinctIcons() {
        assertAllUnique(CinematicMenuModel.CAT_CONVERSATIONS, "main", List.of(
                "rock_paper_scissor", "hire", "stay", "apologize", "rumors", "chat", "joke", "story",
                "hug", "flirt", "kiss", "procreate", "divorcepapers", "divorceinitiate", "adopt", "kind"
        ));
    }

    @Test
    void conversationsRootAndSubcategoryHubsHaveDistinctIcons() {
        assertAllUnique(CinematicMenuModel.CAT_CONVERSATIONS, "conversations", List.of(
                "attention", "chitchat", "profession", "village", "events",
                "personal", "relationships", "townstead", "heartstead", "mobcompat", "babble", "back"
        ));
        assertAllUnique(CinematicMenuModel.CAT_CONVERSATIONS, "conversations.cat.heartstead", List.of(
                "heartstead_needs_moods", "heartstead_daily_life", "heartstead_relationships_romance",
                "heartstead_restaurants_food", "heartstead_pets_zoo", "heartstead_settlement_village",
                "heartstead_favors_quests", "heartstead_rpg_military", "back"
        ));
        assertAllUnique(CinematicMenuModel.CAT_CONVERSATIONS, "conversations.cat.chitchat", List.of(
                "day", "food", "weather", "season", "routine", "back"
        ));
        assertAllUnique(CinematicMenuModel.CAT_CONVERSATIONS, "conversations.cat.personal", List.of(
                "life", "dreams", "fears", "hopes", "feelings", "regrets", "secret", "interests", "values", "origin",
                "romantic_engagement_and_vows", "romantic_shared_umbrella",
                "social_expansion_correspondence", "social_expansion_repair", "back"
        ));
        assertAllUnique(CinematicMenuModel.CAT_CONVERSATIONS, "conversations.cat.village", List.of(
                "people", "standing", "neighbour", "place", "court", "house", "realm", "guild_contact", "realm_court", "back"
        ));
        assertAllUnique(CinematicMenuModel.CAT_CONVERSATIONS, "conversations.cat.townstead", List.of(
                "wellbeing", "daily_rhythm", "mastery", "age_and_life", "roots", "home_and_place", "community", "calendar", "back"
        ));
        assertAllUnique(CinematicMenuModel.CAT_CONVERSATIONS, "conversations.cat.events", List.of(
                "news", "noticed", "shared_history", "rumors", "story", "back"
        ));
        assertAllUnique(CinematicMenuModel.CAT_CONVERSATIONS, "conversations.cat.relationships", List.of(
                "us", "family", "their_children", "happy", "firstmet", "future", "worries", "ask_parent", "memories", "back"
        ));
        assertAllUnique(CinematicMenuModel.CAT_CONVERSATIONS, "conversations.cat.mobcompat", List.of(
                "illager_ways", "witch_craft", "ribbit_ways", "dwarf_ways", "goblin_ways",
                "kobold_ways", "sea_dweller_ways", "wanderer_ways", "arcane_ways", "service_ways",
                "surrender_parley", "redeemed_life", "offer_redemption", "back"
        ));
    }

    @Test
    void mcaActionsAndWorkButtonsHaveDistinctIcons() {
        assertAllUniqueButtons(CinematicMenuModel.CAT_ACTIONS, List.of(
                "gui.button.trade", "gui.button.inventory", "gui.button.gift", "gui.button.pick_up",
                "gui.button.follow", "gui.button.stay", "gui.button.move", "gui.button.ridehorse",
                "gui.button.armor", "gui.button.execute", "gui.button.pardon", "gui.button.sethome",
                "gui.button.setworkplace", "gui.button.gohome", "gui.button.professions", "gui.button.social_journal"
        ));
        assertAllUniqueButtons(CinematicMenuModel.CAT_WORK, List.of(
                "gui.button.fishing", "gui.button.harvesting", "gui.button.hunting",
                "gui.button.chopping", "gui.button.stopworking"
        ));
    }

    @Test
    void multiAskSceneTurnHasDistinctIcons() {
        assertAllUnique(CinematicMenuModel.CAT_CONVERSATIONS, "scene.custom_turn", List.of(
                "ask_details", "ask_why", "ask_who", "ask_outcome", "encourage", "comfort", "leave"
        ));
    }

    @Test
    void allCrimeActionsInOneMenuReceiveUniqueIcons() {
        List<String> crimeActions = List.of(
                "mug", "restrain", "escape", "call_for_help", "ransom", "pay_ransom",
                "settle_case", "surrender", "apologize", "release_captive", "rescue", "bail",
                "fence_trade", "ask_lookout", "ask_distraction", "ask_escape_help", "pay_bail",
                "civic_service", "report_crime", "frisk", "royal_decree", "guard_enlist",
                "guard_handover", "guard_interview", "inspect_cases"
        );
        CinematicOptionArt.UniqueResolver resolver = new CinematicOptionArt.UniqueResolver();
        Set<Icon> claimed = new HashSet<>();
        for (String action : crimeActions) {
            Icon preferred = CinematicOptionArt.resolveCrimeIcon(action, "COERCE");
            Icon unique = resolver.claim(action, preferred, CinematicMenuModel.CAT_CRIME);
            claimed.add(unique);
        }
        assertEquals(crimeActions.size(), claimed.size(), "every Crime action must resolve to a distinct icon");
    }

    @Test
    void settingsDrawerRowsReceiveUniqueIcons() {
        List<String> keys = List.of(
                "style", "motion", "reveal", "text_speed", "cinematic_camera", "cinematic_hide_hud",
                "cinematic_auto_dialogue", "volume", "hints", "gestures", "signals", "spoken_lines",
                "remind_later", "mute_villager", "mute_category", "reset"
        );
        CinematicOptionArt.UniqueResolver resolver = new CinematicOptionArt.UniqueResolver();
        Set<String> sprites = new HashSet<>();
        for (String k : keys) {
            CinematicOptionArt.Sprite s = CinematicOptionArt.forDrawerKey(k, resolver);
            sprites.add(s.u() + "," + s.v());
        }
        assertEquals(keys.size(), sprites.size(), "every Settings row must receive a unique icon");
    }

    private static void assertAllUnique(String categoryId, String questionId, List<String> answerIds) {
        CinematicOptionArt.UniqueResolver resolver = new CinematicOptionArt.UniqueResolver();
        Set<Icon> claimed = new HashSet<>();
        for (String ans : answerIds) {
            Icon preferred = CinematicTextures.resolveForDialogueAnswer(questionId, ans);
            Icon unique = resolver.claim(ans, preferred, categoryId);
            claimed.add(unique);
        }
        assertEquals(answerIds.size(), claimed.size(),
                "expected unique icons for " + questionId + " (" + answerIds.size() + ")");
    }

    private static void assertAllUniqueButtons(String categoryId, List<String> buttonIds) {
        CinematicOptionArt.UniqueResolver resolver = new CinematicOptionArt.UniqueResolver();
        Set<Icon> claimed = new HashSet<>();
        for (String btn : buttonIds) {
            Icon preferred = CinematicTextures.resolveForButtonId(btn);
            Icon unique = resolver.claim(btn, preferred, categoryId);
            claimed.add(unique);
        }
        assertEquals(buttonIds.size(), claimed.size(),
                "expected unique icons for buttons in " + categoryId);
    }
}
