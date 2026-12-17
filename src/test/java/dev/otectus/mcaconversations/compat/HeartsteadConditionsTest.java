package dev.otectus.mcaconversations.compat;

import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.conversation.AgeGroup;
import dev.otectus.mcaconversations.conversation.DepthClass;
import dev.otectus.mcaconversations.conversation.StanceFamily;
import dev.otectus.mcaconversations.conversation.TopicEntry;
import dev.otectus.mcaconversations.conversation.TopicGate;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeartsteadConditionsTest {

    @Test
    void needAndMoodAndScheduleQueriesEvaluateDeterministically() {
        HeartsteadSnapshot s = sampleSnapshot(false);

        var hungerQuery = HeartsteadConditions.parse(
                HeartsteadConditions.NEED, JsonParser.parseString("{\"need\":\"hunger\",\"max\":40}"));
        // heartsteadOnly when Townstead is absent; snapshot has hunger=22
        assertTrue(HeartsteadConditions.testSnapshot(hungerQuery, s, null, null));

        var socialQuery = HeartsteadConditions.parse(
                HeartsteadConditions.NEED, JsonParser.parseString("{\"need\":\"social\",\"band\":\"low\"}"));
        assertTrue(HeartsteadConditions.testSnapshot(socialQuery, s, null, null));

        var moodQuery = HeartsteadConditions.parse(
                HeartsteadConditions.MOOD, JsonParser.parseString("{\"mood\":\"sad\",\"positive\":false,\"has_moodlet\":\"hungry\"}"));
        assertTrue(HeartsteadConditions.testSnapshot(moodQuery, s, null, null));

        var bizQuery = HeartsteadConditions.parse(
                HeartsteadConditions.BUSINESS, JsonParser.parseString("{\"is_chef\":true,\"venue_type\":\"bakery\"}"));
        assertTrue(HeartsteadConditions.testSnapshot(bizQuery, s, null, null));

        var petQuery = HeartsteadConditions.parse(
                HeartsteadConditions.PET_ZOO, JsonParser.parseString("{\"has_pet\":true,\"has_zoo\":true,\"min_animals\":2}"));
        assertTrue(HeartsteadConditions.testSnapshot(petQuery, s, null, null));

        var settleQuery = HeartsteadConditions.parse(
                HeartsteadConditions.SETTLEMENT, JsonParser.parseString("{\"min_rank\":3,\"min_prosperity\":4}"));
        assertTrue(HeartsteadConditions.testSnapshot(settleQuery, s, null, null));

        var questQuery = HeartsteadConditions.parse(
                HeartsteadConditions.QUEST, JsonParser.parseString("{\"available\":true}"));
        assertTrue(HeartsteadConditions.testSnapshot(questQuery, s, null, null));

        var rpgQuery = HeartsteadConditions.parse(
                HeartsteadConditions.RPG, JsonParser.parseString("{\"combatant\":true,\"min_level\":3,\"has_order\":true}"));
        assertTrue(HeartsteadConditions.testSnapshot(rpgQuery, s, null, null));
    }

    @Test
    void townsteadDeferralDisablesHeartsteadHungerWhenTownsteadActive() {
        HeartsteadSnapshot deferred = sampleSnapshot(true);
        var hungerQuery = HeartsteadConditions.parse(
                HeartsteadConditions.NEED, JsonParser.parseString("{\"need\":\"hunger\",\"max\":40}"));
        assertFalse(HeartsteadConditions.testSnapshot(hungerQuery, deferred, null, null));

        // Social remains owned by Heartstead even when Townstead owns physiological needs.
        var socialQuery = HeartsteadConditions.parse(
                HeartsteadConditions.NEED, JsonParser.parseString("{\"need\":\"social\",\"band\":\"low\"}"));
        assertTrue(HeartsteadConditions.testSnapshot(socialQuery, deferred, null, null));
    }

    @Test
    void topicEntryParsesHeartsteadFlagSafelyAndTopicGateAllowsNullFallbackFalse() {
        var json = JsonParser.parseString("""
                {
                  "entry": {"question": "conversations.cat.heartstead", "answer": "hs_needs"},
                  "depth": "standard",
                  "return_question": "conversations.cat.heartstead",
                  "ages": ["adult"],
                  "required_stance_families": ["exit"],
                  "heartstead": true
                }
                """).getAsJsonObject();
        TopicEntry entry = TopicEntry.fromJson("heartstead_needs_moods", json);
        assertTrue(entry.heartstead());
        assertFalse(TopicGate.allows(entry, null, null));
        assertFalse(TopicGate.allowsHeartsteadSubFeature("heartstead_needs_moods"));
        assertEquals("mcaconversations", entry.entryQuestion().contains("heartstead") ? "mcaconversations" : "");
    }

    private static HeartsteadSnapshot sampleSnapshot(boolean townsteadNeedsActive) {
        return new HeartsteadSnapshot(
                UUID.randomUUID(),
                "Eleanor",
                new HeartsteadNeedsView(
                        22.0F, 68.0F, 24.0F, 50.0F, 72.0F,
                        -12, "sad", false, "hunger", 22.0F,
                        List.of(new HeartsteadNeedsView.Moodlet("hungry", "Hungry", "bread", -2, false)),
                        townsteadNeedsActive,
                        true),
                new HeartsteadScheduleView("wwwwwwwwmmmmrrrr", 12, "meal", "meal",
                        "Eating at bakery", "eating", false, true, "", false, townsteadNeedsActive, true),
                new HeartsteadIdentityView("bread", "music", "dirt", "cocina", 4,
                        Map.of("cocina", 4, "carisma", 3), Map.of("cocina", 350), "early", true),
                new HeartsteadSocialView("", "", false, 0L, false,
                        List.of("Shared lunch with Martha"),
                        List.of(new HeartsteadSocialView.NpcTie(
                                UUID.randomUUID(), "Martha", "amigo", "Friend",
                                75.0F, 50.0F, 0x77FF77, 0, -1L, false, true, false)),
                        false, false, false, "Martha", "", "", "", 0, true),
                new HeartsteadBusinessView(true, "hearth_bakery", "bakery", 4, true,
                        true, "hearth_bakery", "bakery", 4, true, 10, 64, 12, 5, 2,
                        List.of("Fresh loaves!"), true),
                new HeartsteadPetZooView(true, "Pebbles", "fox", "playful", 80, "fetch", 2,
                        true, 3, 4, 2, 18, 64, 20, true),
                new HeartsteadSettlementView(true, 3, "homestead", 80, 90, 6, "", "",
                        1, "pueblo", "Town", 4, 0, 0, true, true, true),
                new HeartsteadQuestView("offer", "q1", 1, "fetch", "Fresh Wheat", "Bring wheat",
                        0, 8, 2, 5, "", 0, 20, 2, "Eleanor", "", 2, 0, 1, true),
                new HeartsteadRpgView(true, "vanguard", 4, 120, 1, true, "seguir",
                        List.of("shield_wall"), true),
                true);
    }
}
