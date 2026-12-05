package dev.otectus.mcaconversations.content;

import dev.otectus.mcaconversations.conversation.ContentProblem;
import dev.otectus.mcaconversations.conversation.ContentReloadCoordinator;
import dev.otectus.mcaconversations.conversation.ContentSeverity;
import dev.otectus.mcaconversations.conversation.ConversationContentBundle;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 1.8.3 presentation sections publish with the rest of a bundle, but a broken gesture or signal rule
 * is skipped and reported, never a refused reload (handoff §7.5): dialogue never depends on them.
 */
class PresentationStagingTest {

    private final ConversationContentBundle before = ContentReloadCoordinator.committed();

    @AfterEach
    void restore() {
        ContentReloadCoordinator.setCommittedForTesting(before);
    }

    @Test
    void theShippedCatalogsPublishInOneGeneration() throws Exception {
        ReloadFixture.Outcome outcome = ReloadFixture.shipped().reload(ReloadFixture.shipped().manager(), Map.of(), Set.of());
        assertTrue(outcome.committedNow(), "the shipped pack publishes");
        ConversationContentBundle bundle = ContentReloadCoordinator.committed();
        assertTrue(bundle.expressions().profiles().size() >= 27, "every shipped profile is in the bundle");
        assertTrue(bundle.expressions().ruleCount() >= 20);
        assertFalse(bundle.attention().isEmpty());
    }

    @Test
    void aBrokenRuleProfileOrSignalIsSkippedAndTheDialogueStillPublishes() throws Exception {
        ReloadFixture fixture = ReloadFixture.shipped()
                .with("conversation_expressions", "brokenpack", "unparseable", "{\"schema_version\": 1, ")
                .with("conversation_expressions", "brokenpack", "bad_trigger",
                        "{\"schema_version\":1,\"trigger\":\"every_tick\",\"choices\":[{\"profile\":\"mcaconversations:warm\"}]}")
                .with("conversation_expression_profiles", "brokenpack", "root_mover",
                        "{\"schema_version\":1,\"clip\":\"brokenpack:x\",\"bones\":[\"body\"],\"max_duration_ticks\":20}")
                .with("conversation_attention", "brokenpack", "fabricated",
                        "{\"schema_version\":1,\"provider\":\"brokenpack:anything\",\"category\":\"mcaconversations:news\"}");
        ReloadFixture.Outcome outcome = fixture.reload(fixture.manager(), Map.of(), Set.of());
        assertTrue(outcome.committedNow(), "a broken cosmetic entry never refuses the dialogue bundle");
        List<ContentProblem> skipped = outcome.attempt().problems().stream()
                .filter(problem -> problem.severity() == ContentSeverity.SKIPPED).toList();
        assertEquals(4, skipped.stream().filter(p -> p.origin() != null && p.origin().resource() != null
                && "brokenpack".equals(p.origin().resource().getNamespace())).count(), skipped.toString());
        assertTrue(outcome.attempt().problems().stream().noneMatch(p -> p.severity().fatal()));
    }

    @Test
    void anEnabledFalseFileIsATombstoneThatReplacesTheShippedEntry() throws Exception {
        ReloadFixture fixture = ReloadFixture.shipped();
        fixture.with("conversation_expressions", "mcaconversations", "greeting_familiar",
                "{\"schema_version\":1,\"enabled\":false}", "overriding-pack");
        ReloadFixture.Outcome outcome = fixture.reload(fixture.manager(), Map.of(), Set.of());
        assertTrue(outcome.committedNow());
        assertTrue(ContentReloadCoordinator.committed().expressions().rules(
                dev.otectus.mcaconversations.expression.ExpressionTrigger.GREETING_DELIVERED).stream()
                .noneMatch(rule -> rule.id().equals("mcaconversations:greeting_familiar")),
                "the higher-priority file replaced the entry by path, and disabled it");
    }
}
