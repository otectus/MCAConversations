package dev.otectus.mcaconversations.compat.supernatural;

import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.compat.vampirism.VampirismCompat;
import dev.otectus.mcaconversations.compat.vampirism.VampirismQuery;
import dev.otectus.mcaconversations.compat.vampirism.VampirismSnapshot;
import dev.otectus.mcaconversations.compat.werewolves.WerewolvesCompat;
import dev.otectus.mcaconversations.compat.werewolves.WerewolvesQuery;
import dev.otectus.mcaconversations.compat.werewolves.WerewolvesSnapshot;
import dev.otectus.mcaconversations.conversation.TopicEntry;
import dev.otectus.mcaconversations.conversation.TopicGate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SupernaturalAdaptersTest {

    @AfterEach
    void cleanup() {
        VampirismCompat.setTestSnapshotSupplier(null);
        WerewolvesCompat.setTestSnapshotSupplier(null);
    }

    @Test
    void absentModsDegradeGracefullyWithoutStaticLoading() {
        // Without vampirism / werewolves loaded in test JVM, capabilities stay empty & snapshots ABSENT.
        assertFalse(VampirismCompat.isLoaded());
        assertFalse(WerewolvesCompat.isLoaded());
        assertTrue(VampirismCompat.capabilities().isEmpty());
        assertTrue(WerewolvesCompat.capabilities().isEmpty());
        assertEquals(VampirismSnapshot.ABSENT, VampirismCompat.snapshot(null, null));
        assertEquals(WerewolvesSnapshot.ABSENT, WerewolvesCompat.snapshot(null, null));
    }

    @Test
    void vampirismQueryRespectsPublicFactionAndDisguisePrivacy() {
        VampirismSnapshot disguisedVampireViewer = new VampirismSnapshot(
                true, "vampire", "vampire", "mca_villager",
                true, false, false, false, false,
                "none", "vampire", 3, 0, true,
                "hunter", "none", false);

        assertFalse(VampirismQuery.fromJson(JsonParser.parseString("{\"viewer_public_faction\":\"vampire\"}"))
                .matches(disguisedVampireViewer));
        assertTrue(VampirismQuery.fromJson(JsonParser.parseString("{\"viewer_public_faction\":\"none\"}"))
                .matches(disguisedVampireViewer));
        assertFalse(disguisedVampireViewer.samePublicFaction());
        assertTrue(VampirismQuery.fromJson(JsonParser.parseString("{\"speaker_faction\":\"vampire\",\"village_faction\":\"hunter\"}"))
                .matches(disguisedVampireViewer));
        assertFalse(VampirismQuery.fromJson(JsonParser.parseString("{\"village_contested\":true}"))
                .matches(disguisedVampireViewer));
    }

    @Test
    void werewolvesQueryRequiresHumanTalkableFormAndFullMoon() {
        WerewolvesSnapshot humanFullMoon = new WerewolvesSnapshot(
                true, true, WerewolvesSnapshot.FORM_HUMAN, true, false, true,
                false, false, true, false, WerewolvesSnapshot.FORM_HUMAN, false, true);
        WerewolvesSnapshot beast = new WerewolvesSnapshot(
                true, true, WerewolvesSnapshot.FORM_BEAST, false, true, false,
                false, false, false, false, WerewolvesSnapshot.FORM_NONE, false, true);

        WerewolvesQuery talkableHuman = WerewolvesQuery.fromJson(JsonParser.parseString(
                "{\"speaker_werewolf\":true,\"speaker_human_form\":true,\"full_moon\":true}"));
        assertTrue(talkableHuman.matches(humanFullMoon));
        assertFalse(talkableHuman.matches(beast));

        WerewolvesQuery viewerHidden = WerewolvesQuery.fromJson(JsonParser.parseString(
                "{\"viewer_public_werewolf\":false}"));
        assertTrue(viewerHidden.matches(humanFullMoon),
                "Un-transformed werewolf player stays hidden unless transformed publicly");
    }

    @Test
    void topicEntryParsesSupernaturalFlagsAndTopicGateRejectsAbsentMods() {
        TopicEntry vampTopic = TopicEntry.fromJson("vampirism_night_routine", JsonParser.parseString("""
                {
                  "entry": {"question": "conversations.cat.personal", "answer": "vampirism_night_routine"},
                  "depth": "deep",
                  "return_question": "conversations.cat.personal",
                  "ages": ["teen", "adult"],
                  "required_stance_families": ["curiosity", "exit"],
                  "vampirism": true
                }
                """).getAsJsonObject());
        assertTrue(vampTopic.vampirism());
        assertFalse(vampTopic.werewolves());

        TopicEntry wolfTopic = TopicEntry.fromJson("werewolves_after_the_change", JsonParser.parseString("""
                {
                  "entry": {"question": "conversations.cat.personal", "answer": "werewolves_after_the_change"},
                  "depth": "deep",
                  "return_question": "conversations.cat.personal",
                  "ages": ["teen", "adult"],
                  "required_stance_families": ["curiosity", "exit"],
                  "werewolves": true
                }
                """).getAsJsonObject());
        assertTrue(wolfTopic.werewolves());
        assertFalse(wolfTopic.vampirism());
    }
}
