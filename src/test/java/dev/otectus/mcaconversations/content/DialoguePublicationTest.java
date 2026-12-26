package dev.otectus.mcaconversations.content;

import dev.otectus.mcaconversations.conversation.ContentReloadCoordinator;
import dev.otectus.mcaconversations.social.dialogue.SocialDialogueCatalog;
import dev.otectus.mcaconversations.social.dialogue.SocialDialogueRunner;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class DialoguePublicationTest {
    private static final String DOC = """
            {"topics":{"talk":{"nodes":{"start":{"phrase":"hi","responses":[
                {"id":"yes","label":"yes.label","deltas":{"trust":0.03}}]}}}}}
            """;

    private static ReloadFixture fixture(String doc) {
        return new ReloadFixture().withChitchat().with("social_dialogues", "mcaconversations", "test", doc);
    }

    @Test
    void onlySuccessfulPublicationRevokesOldOffersEvenWhenIdsAreUnchanged() throws Exception {
        var before = ContentReloadCoordinator.committed();
        try {
            assertTrue(fixture(DOC).run().committedNow());
            var live = ContentReloadCoordinator.committed();
            var session = new SocialDialogueRunner.ActiveSession(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                    1, null, "talk", "start", List.of(), 1, Set.of("yes"), "Ada", "", 0);
            for (String bad : List.of(DOC.replace("topics", "dialogues"),
                    DOC.replace("\"topics\"", "\"extra\": 1, \"topics\""),
                    DOC.replace("\"trust\":0.03", "\"trust\":0.03,\"trust\":0.4"),
                    DOC.replace("\"id\":\"yes\"", "\"id\":\"__back__\""),
                    DOC.replace("yes.label", "a".repeat(129)),
                    DOC.replace("\"yes\"", "\"" + "a".repeat(65) + "\""),
                    DOC.replace("start", "x".repeat(65)),
                    DOC.replace("trust", "warmth"),
                    DOC.replace("\"deltas\"", "\"emotion\":\"joy\",\"deltas\""),
                    DOC.replace("\"deltas\"", "\"memory\":\"invented\",\"deltas\""),
                    DOC.replace("0.03", "1e500"),
                    DOC.replace("\"nodes\"", "\"schema_version\":3,\"nodes\""),
                    DOC.replace("[\n", "[{\"id\":\"yes\",\"label\":\"duplicate\"},"))) {
                assertFalse(fixture(bad).run().committedNow(), bad);
                assertSame(live, ContentReloadCoordinator.committed());
            }
            assertFalse(fixture(DOC).with("social_dialogues", "other", "duplicate", DOC).run().committedNow());
            assertFalse(fixture(DOC).with("supernatural_dialogues", "mcaconversations", "broken",
                    "{\"npc_type\":\"hunter\",\"nodes\":{}}").run().committedNow());
            assertEquals(SocialDialogueRunner.StepStatus.COMPLETED, SocialDialogueRunner.stepPure(session, 1, "yes",
                    SocialDialogueCatalog.active().topic("talk").orElseThrow()).status());
            assertTrue(fixture(DOC.replace("0.03", "-0.05")).run().committedNow());
            var newTopic = SocialDialogueCatalog.active().topic("talk").orElseThrow();
            assertEquals(SocialDialogueRunner.StepStatus.REJECTED_STALE,
                    SocialDialogueRunner.stepPure(session, 1, "yes", newTopic).status());
        } finally {
            ContentReloadCoordinator.setCommittedForTesting(before);
        }
    }
}
