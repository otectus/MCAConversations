package dev.otectus.mcaconversations.expression;

import dev.otectus.mcaconversations.attention.AttentionCatalog;
import dev.otectus.mcaconversations.attention.AttentionCategory;
import dev.otectus.mcaconversations.attention.AttentionRule;
import dev.otectus.mcaconversations.conversation.ContentProblem;
import dev.otectus.mcaconversations.conversation.ContentSeverity;
import dev.otectus.mcaconversations.conversation.ContentStaging;
import dev.otectus.mcaconversations.conversation.StagedResource;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Sample 11 is built by the release's own parsers, layered over the shipped content the way packs layer. */
class SamplePackTest {

    private static final Path SAMPLE = dev.otectus.mcaconversations.support.TestPaths.of("datapack_samples/11-gestures-and-signals/datapack/data/mcaconversations");
    private static final Path SHIPPED = dev.otectus.mcaconversations.support.TestPaths.of("src/main/resources/data/mcaconversations");

    /** The shipped documents with the sample's files replacing any of the same name, as a higher pack does. */
    private static List<StagedResource> layered(String directory) throws Exception {
        Map<String, StagedResource> byName = new TreeMap<>();
        for (StagedResource doc : BundledExpressionContentTest.docs(SHIPPED.resolve(directory))) {
            byName.put(doc.origin().resource().toString(), doc);
        }
        for (StagedResource doc : BundledExpressionContentTest.docs(SAMPLE.resolve(directory))) {
            byName.put(doc.origin().resource().toString(), doc);
        }
        return new ArrayList<>(byName.values());
    }

    @Test
    void theSamplesThreeChangesTakeEffectAndNothingIsSkipped() throws Exception {
        var expressions = ContentStaging.expressions(layered("conversation_expressions"),
                layered("conversation_expression_profiles"));
        List<ContentProblem> notInfo = expressions.problems().stream()
                .filter(problem -> problem.severity() != ContentSeverity.INFO).toList();
        assertTrue(notInfo.isEmpty(), notInfo.toString());
        ExpressionCatalog catalog = expressions.value();
        assertTrue(catalog.rules(ExpressionTrigger.GREETING_DELIVERED).stream()
                .noneMatch(rule -> rule.id().equals("mcaconversations:greeting_familiar")), "the tombstone removed it");
        ExpressionRule news = catalog.rules(ExpressionTrigger.DIALOGUE_DELIVERED).stream()
                .filter(rule -> rule.id().equals("mcaconversations:reply_news")).findFirst().orElseThrow();
        assertEquals("mcaconversations:explain_point", news.choices().get(0).profile());

        var attention = ContentStaging.attention(layered("conversation_attention"), catalog);
        assertTrue(attention.problems().stream().allMatch(problem -> problem.severity() == ContentSeverity.INFO));
        AttentionCatalog signals = attention.value();
        assertEquals(AttentionCategory.CONCERN,
                signals.ruleFor(AttentionRule.Provider.KNOWN_SITUATION, "village").orElseThrow().category());
    }
}
