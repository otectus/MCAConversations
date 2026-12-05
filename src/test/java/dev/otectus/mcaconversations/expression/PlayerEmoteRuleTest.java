package dev.otectus.mcaconversations.expression;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static dev.otectus.mcaconversations.expression.ExpressionTestData.catalog;
import static dev.otectus.mcaconversations.expression.ExpressionTestData.rule;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Villagers answering a player's own emote (handoff §9.4): a rule is an explicit mapping of named emote
 * UUIDs and nothing else, strangers and quarrels never answer, and one player's emotes are considered at
 * most once per cooldown.
 */
class PlayerEmoteRuleTest {

    static final UUID WAVING = UUID.fromString("33b912f8-0aa0-45e6-a2d4-9b5677e6f35c");
    static final UUID CLAP = UUID.fromString("96506a5e-a69c-4a18-9add-d43dfd272fa6");

    @AfterEach
    void reset() {
        PlayerEmoteResponses.reset();
    }

    private static ExpressionContext observed(UUID emote, String band) {
        return new ExpressionContext(ExpressionTrigger.PLAYER_EMOTE_OBSERVED, Optional.empty(), Optional.empty(), true,
                band, false, false, "", Optional.ofNullable(emote));
    }

    private static ExpressionRule waveRule() {
        return rule("player_wave", "player_emote_observed", "{\"player_emote\":[\"" + WAVING + "\"]}", 40,
                "[{\"profile\":\"mcaconversations:wave_a\"}]");
    }

    @Test
    void aRuleNamesTheEmotesItAnswersByUuid() {
        ExpressionRule rule = waveRule();
        assertEquals(ExpressionTrigger.PLAYER_EMOTE_OBSERVED, rule.trigger());
        assertEquals(Set.of(WAVING), rule.when().playerEmotes());
        assertEquals(ExpressionTrigger.Group.AMBIENT, rule.cooldownGroup(), "an answer to an emote is ambient");
        assertTrue(rule.matches(observed(WAVING, "friend")));
        assertFalse(rule.matches(observed(CLAP, "friend")), "another emote is not this rule's");
        assertFalse(rule.matches(observed(null, "friend")), "no emote, no answer");
    }

    @Test
    void anEmoteRuleWithoutNamedEmotesIsRefused() {
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> rule("any_emote", "player_emote_observed", null, 40, "[{\"profile\":\"mcaconversations:wave_a\"}]"));
        assertTrue(refused.getMessage().contains("player_emote"), refused.getMessage());
    }

    @Test
    void anEmoteIsNeverNamedByItsName() {
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> rule("by_name", "player_emote_observed", "{\"player_emote\":[\"Waving\"]}", 40,
                        "[{\"profile\":\"mcaconversations:wave_a\"}]"));
        assertTrue(refused.getMessage().contains("UUID"), refused.getMessage());
    }

    @Test
    void playerEmoteBelongsToItsOwnTriggerOnly() {
        assertThrows(IllegalArgumentException.class, () -> rule("greeting_with_emote", "greeting_delivered",
                "{\"player_emote\":[\"" + WAVING + "\"]}", 40, "[{\"profile\":\"mcaconversations:wave_a\"}]"));
        assertThrows(IllegalArgumentException.class, () -> rule("emote_with_semantic", "player_emote_observed",
                "{\"player_emote\":[\"" + WAVING + "\"],\"semantic\":\"greeting\"}", 40,
                "[{\"profile\":\"mcaconversations:wave_a\"}]"));
    }

    @Test
    void otherTriggersNeverMatchAnEmoteRuleAndEmoteRulesNeverMatchReplies() {
        ExpressionCatalog catalog = catalog(waveRule());
        ExpressionSelector.Result reply = ExpressionSelector.select(catalog, ExpressionTestData.reply("greeting", false),
                1L, List.of(), Set.of(), false);
        assertEquals(ExpressionSelector.Miss.NO_RULE, reply.miss(), "a reply is not an observed emote");
        ExpressionSelector.Result wave = ExpressionSelector.select(catalog, observed(WAVING, "friend"), 1L, List.of(),
                Set.of(), false);
        assertEquals("mcaconversations:wave_a", wave.selection().orElseThrow().profile().id());
        ExpressionSelector.Result clap = ExpressionSelector.select(catalog, observed(CLAP, "friend"), 1L, List.of(),
                Set.of(), false);
        assertEquals(ExpressionSelector.Miss.NO_RULE, clap.miss(), "an emote no rule names is not answered");
    }

    @Test
    void theBandAndPersonalityConditionsStillApply() {
        ExpressionRule familiar = rule("player_wave_familiar", "player_emote_observed",
                "{\"player_emote\":[\"" + WAVING + "\"],\"band\":[\"friend\"]}", 60,
                "[{\"profile\":\"mcaconversations:wave_b\"}]");
        ExpressionCatalog catalog = catalog(familiar, waveRule());
        assertEquals("mcaconversations:wave_b", ExpressionSelector.select(catalog, observed(WAVING, "friend"), 1L,
                List.of(), Set.of(), false).selection().orElseThrow().profile().id());
        assertEquals("mcaconversations:wave_a", ExpressionSelector.select(catalog, observed(WAVING, "acquaintance"),
                1L, List.of(), Set.of(), false).selection().orElseThrow().profile().id(),
                "the lower rule answers a band the higher one does not name");
    }

    @Test
    void onlyVillagersWhoKnowThePlayerMayAnswer() {
        for (String band : List.of("acquaintance", "friend", "confidant", "partner", "family")) {
            assertTrue(PlayerEmoteResponses.familiar(band), band);
        }
        for (String band : List.of("stranger", "tense", "hostile")) {
            assertFalse(PlayerEmoteResponses.familiar(band), band + " never answers a wave");
        }
        assertFalse(PlayerEmoteResponses.familiar(null));
    }

    @Test
    void onePlayersEmotesAreConsideredAtMostOncePerCooldown() {
        UUID player = UUID.randomUUID();
        assertTrue(PlayerEmoteResponses.coolDown(player, 1000L, 100));
        assertFalse(PlayerEmoteResponses.coolDown(player, 1050L, 100), "spam inside the cooldown is not looked at");
        assertTrue(PlayerEmoteResponses.coolDown(UUID.randomUUID(), 1050L, 100), "another player has their own");
        assertTrue(PlayerEmoteResponses.coolDown(player, 1100L, 100));
        PlayerEmoteResponses.forget(player);
        assertTrue(PlayerEmoteResponses.coolDown(player, 1101L, 100), "a player who left starts afresh");
    }

    @Test
    void anUnmappedEmoteIsRecognisedBeforeAnyVillagerIsLookedAt() {
        ExpressionCatalog catalog = catalog(waveRule());
        assertTrue(PlayerEmoteResponses.mapped(catalog, WAVING));
        assertFalse(PlayerEmoteResponses.mapped(catalog, CLAP));
        assertFalse(PlayerEmoteResponses.mapped(catalog, null));
        assertFalse(PlayerEmoteResponses.mapped(ExpressionCatalog.EMPTY, WAVING));
    }

    @Test
    void theVillagerBeingFacedComesFirst() {
        Vec3 eye = new Vec3(0, 1.6, 0);
        Vec3 look = new Vec3(0, 0, 1);
        assertTrue(PlayerEmoteResponses.facing(eye, look, new Vec3(0.5, 1.6, 4)));
        assertFalse(PlayerEmoteResponses.facing(eye, look, new Vec3(4, 1.6, 0.5)), "beside the player");
        assertFalse(PlayerEmoteResponses.facing(eye, look, new Vec3(0, 1.6, -4)), "behind the player");
        assertFalse(PlayerEmoteResponses.facing(eye, look, eye), "no direction at zero distance");
    }

    @Test
    void theShippedRulesNameEmotecraftsOwnWaveAndClap() throws Exception {
        java.nio.file.Path dir = dev.otectus.mcaconversations.support.TestPaths.of("src/main/resources/data/mcaconversations/conversation_expressions");
        java.util.Set<UUID> named = new java.util.HashSet<>();
        for (String name : List.of("player_wave", "player_wave_familiar", "player_clap", "player_clap_reserved")) {
            ExpressionRule shipped = ExpressionRule.fromJson("mcaconversations:" + name, ExpressionTestData.json(
                    java.nio.file.Files.readString(dir.resolve(name + ".json"))));
            assertEquals(ExpressionTrigger.PLAYER_EMOTE_OBSERVED, shipped.trigger(), name);
            assertFalse(shipped.participantOnly(), name + " answers a public emote in public");
            named.addAll(shipped.when().playerEmotes());
        }
        assertEquals(Set.of(WAVING, CLAP), named, "Emotecraft's built-in Waving and Clap, by their UUIDs");
    }
}
