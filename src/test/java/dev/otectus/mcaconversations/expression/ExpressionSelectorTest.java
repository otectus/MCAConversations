package dev.otectus.mcaconversations.expression;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static dev.otectus.mcaconversations.expression.ExpressionTestData.catalog;
import static dev.otectus.mcaconversations.expression.ExpressionTestData.reply;
import static dev.otectus.mcaconversations.expression.ExpressionTestData.rule;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Selection binds gestures to settled meaning, deterministically, and never weakens a gate. */
class ExpressionSelectorTest {

    private static final Set<ExpressionProfile.Hand> FREE = EnumSet.noneOf(ExpressionProfile.Hand.class);

    private static String pick(ExpressionCatalog catalog, ExpressionContext context, long seed) {
        return ExpressionSelector.select(catalog, context, seed, List.of(), FREE, false).selection()
                .map(selection -> selection.profile().id()).orElse("none");
    }

    @Test
    void aJokeThatLandsAndAJokeThatHurtsLookDifferent() {
        ExpressionCatalog catalog = catalog(
                rule("amused", "dialogue_delivered", "{\"semantic\":\"amused\"}", 50, "[{\"profile\":\"mcaconversations:amused\"}]"),
                rule("hurt", "dialogue_delivered", "{\"semantic\":\"hurt\"}", 50, "[{\"profile\":\"mcaconversations:hurt\"}]"));
        assertEquals("mcaconversations:amused", pick(catalog, reply("amused", false), 1L));
        assertEquals("mcaconversations:hurt", pick(catalog, reply("hurt", false), 1L),
                "the failed outcome's semantic decides; the topic being humour never plays laughter");
    }

    @Test
    void positiveWarmthWithoutRomanceIsNeverRomantic() {
        ExpressionCatalog catalog = catalog(
                rule("warm_romantic", "dialogue_delivered", "{\"semantic\":\"warm\",\"romantic\":true}", 60,
                        "[{\"profile\":\"mcaconversations:romantic_warm\"}]"),
                rule("warm", "dialogue_delivered", "{\"semantic\":\"warm\"}", 50, "[{\"profile\":\"mcaconversations:warm\"}]"));
        assertEquals("mcaconversations:warm", pick(catalog, reply("warm", false), 7L));
        assertEquals("mcaconversations:romantic_warm", pick(catalog, reply("warm", true), 7L));
    }

    @Test
    void anExplicitRomanticProfileStillNeedsAnEligibleContext() {
        ExpressionCatalog catalog = catalog();
        ExpressionContext explicit = new ExpressionContext(ExpressionTrigger.DIALOGUE_DELIVERED, Optional.empty(),
                Optional.of("mcaconversations:romantic_warm"), true, "friend", false, false, "");
        assertEquals("mcaconversations:acknowledge", pick(catalog, explicit, 3L),
                "beat metadata cannot bypass the adult and partner gate: the fallback plays instead");
    }

    @Test
    void explicitMetadataOutranksTheRulesAndAMissingSemanticPlaysNothing() {
        ExpressionCatalog catalog = catalog(rule("warm", "dialogue_delivered", "{\"semantic\":\"warm\"}", 50,
                "[{\"profile\":\"mcaconversations:warm\"}]"));
        ExpressionContext explicit = new ExpressionContext(ExpressionTrigger.DIALOGUE_DELIVERED, Optional.of("warm"),
                Optional.of("mcaconversations:grateful"), true, "friend", false, false, "");
        assertEquals("mcaconversations:grateful", pick(catalog, explicit, 3L));
        assertEquals("none", pick(catalog, reply(null, false), 3L));
        assertEquals(ExpressionSelector.Miss.NO_RULE,
                ExpressionSelector.select(catalog, reply(null, false), 3L, List.of(), FREE, false).miss());
    }

    @Test
    void anOccupiedHandFallsBackToANodNeverToAHiddenItem() {
        ExpressionCatalog catalog = catalog(rule("grateful", "dialogue_delivered", "{\"semantic\":\"grateful\"}", 50,
                "[{\"profile\":\"mcaconversations:grateful\"}]"));
        String chosen = ExpressionSelector.select(catalog, reply("grateful", false), 1L, List.of(),
                EnumSet.of(ExpressionProfile.Hand.RIGHT), false).selection().orElseThrow().profile().id();
        assertEquals("mcaconversations:acknowledge", chosen);
    }

    @Test
    void theChanceIsRolledOnceFromTheEventSeed() {
        ExpressionCatalog catalog = catalog(ExpressionRule.fromJson("mcaconversations:rare", ExpressionTestData.json(
                "{\"schema_version\":1,\"trigger\":\"dialogue_delivered\",\"chance\":0.5,"
                        + "\"choices\":[{\"profile\":\"mcaconversations:warm\"}]}")));
        int played = 0;
        for (long seed = 0; seed < 400; seed++) {
            String first = pick(catalog, reply("warm", false), seed);
            assertEquals(first, pick(catalog, reply("warm", false), seed), "the same event always decides the same way");
            if (!first.equals("none")) {
                played++;
            }
        }
        assertTrue(played > 120 && played < 280, "a 0.5 chance plays about half the time, got " + played);
    }

    @Test
    void theLastTwoVariantsAreAvoidedWhenThereIsAnAlternative() {
        ExpressionCatalog catalog = catalog(rule("wave", "greeting_delivered", null, 50,
                "[{\"profile\":\"mcaconversations:wave_a\"},{\"profile\":\"mcaconversations:wave_b\"},"
                        + "{\"profile\":\"mcaconversations:wave_c\"}]"));
        ExpressionContext greeting = new ExpressionContext(ExpressionTrigger.GREETING_DELIVERED, Optional.of("greeting"),
                Optional.empty(), true, "friend", false, false, "");
        Set<String> chosen = new HashSet<>();
        for (long seed = 0; seed < 50; seed++) {
            chosen.add(ExpressionSelector.select(catalog, greeting, seed,
                    List.of("mcaconversations:wave_a", "mcaconversations:wave_b"), FREE, false)
                    .selection().orElseThrow().profile().id());
        }
        assertEquals(Set.of("mcaconversations:wave_c"), chosen);
        String fallback = ExpressionSelector.select(catalog(rule("one", "greeting_delivered", null, 50,
                        "[{\"profile\":\"mcaconversations:wave_a\"}]")), greeting, 9L,
                List.of("mcaconversations:wave_a"), FREE, false).selection().orElseThrow().profile().id();
        assertEquals("mcaconversations:wave_a", fallback, "a pool of one still plays, deterministically");
    }

    @Test
    void onlyTheHighestPriorityMatchingRuleIsConsulted() {
        ExpressionCatalog catalog = catalog(
                rule("a_low", "dialogue_delivered", null, 10, "[{\"profile\":\"mcaconversations:warm\"}]"),
                rule("b_high", "dialogue_delivered", null, 90, "[{\"profile\":\"mcaconversations:amused\"}]"));
        assertEquals("mcaconversations:amused", pick(catalog, reply("warm", false), 1L));
    }
}
