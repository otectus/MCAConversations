package dev.otectus.mcaconversations.social;

import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.conversation.ContentSeverity;
import dev.otectus.mcaconversations.conversation.ResourceOrigin;
import dev.otectus.mcaconversations.social.dialogue.SocialDialogueCatalog;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SocialDialogueCatalogTest {

    private static final ResourceOrigin ORIGIN =
            new ResourceOrigin(ResourceLocation.tryBuild("test", "social_dialogues/sample.json"), "test_pack", "sample.json");

    @Test
    void validatesMissingNodeReferencesAndRefusesCyclicDialogueGraphs() {
        String cyclic = """
                {
                  "topics": {
                    "looped": {
                      "domain": "everyday",
                      "entry_node": "a",
                      "nodes": {
                        "a": {"phrase": "t.a", "responses": [{"id": "go_b", "label": "l.b", "next": "b"}]},
                        "b": {"phrase": "t.b", "responses": [{"id": "go_a", "label": "l.a", "next": "a"}]}
                      }
                    }
                  }
                }""";
        var outcome = SocialDialogueCatalog.parseAndValidate(Map.of(ORIGIN, JsonParser.parseString(cyclic).getAsJsonObject()));
        assertTrue(outcome.problems().stream().anyMatch(p ->
                p.reason().equals("cyclic_node_reference") && p.severity() == ContentSeverity.REFUSED));
        assertTrue(outcome.catalog().isEmpty());

        String dangling = """
                {
                  "topics": {
                    "broken_ref": {
                      "domain": "work",
                      "entry_node": "start",
                      "nodes": {
                        "start": {"phrase": "t.s", "responses": [{"id": "missing", "label": "l.m", "next": "ghost"}]}
                      }
                    }
                  }
                }""";
        var outcome2 = SocialDialogueCatalog.parseAndValidate(Map.of(ORIGIN, JsonParser.parseString(dangling).getAsJsonObject()));
        assertTrue(outcome2.problems().stream().anyMatch(p ->
                p.reason().equals("missing_node_reference") && p.severity() == ContentSeverity.REFUSED));
    }

    @Test
    void selectsDeterministicallyWithRepetitionSuppressionAndExplainsRejections() {
        String valid = """
                {
                  "topics": {
                    "fishing_morning": {
                      "domain": "everyday",
                      "weight": 10,
                      "conditions": {
                        "min_trust": 0.2,
                        "hobbies": ["fishing"]
                      },
                      "entry_node": "start",
                      "nodes": {
                        "start": {
                          "phrase": "t.fish.1",
                          "responses": [
                            {"id": "yes", "label": "r.yes", "attitude": "friendly", "next": "end"},
                            {"id": "bye", "label": "r.bye", "attitude": "reserved", "end": true}
                          ]
                        },
                        "end": {"phrase": "t.fish.2"}
                      }
                    },
                    "daily_weather": {
                      "domain": "everyday",
                      "weight": 5,
                      "entry_node": "start",
                      "nodes": {
                        "start": {"phrase": "t.weather"}
                      }
                    }
                  }
                }""";
        var outcome = SocialDialogueCatalog.parseAndValidate(Map.of(ORIGIN, JsonParser.parseString(valid).getAsJsonObject()));
        assertFalse(outcome.problems().stream().anyMatch(p -> p.severity().fatal()));
        SocialDialogueCatalog catalog = outcome.catalog();
        assertEquals(2, catalog.size());

        SocialDialogueCatalog.EvaluationContext stranger = new SocialDialogueCatalog.EvaluationContext(
                0.0F, 0.0F, 0.0F, 0.0F, "contentment",
                Set.of("stranger"), Set.of(), Set.of(), "minecraft:farmer", "adult", "",
                Set.of(), Map.of(), Set.of());
        assertEquals(Optional.of("trust_below_min:0.2"),
                catalog.rejectionReason(catalog.topic("fishing_morning").orElseThrow(), stranger));
        assertEquals("daily_weather", catalog.selectBest(stranger, 42L).orElseThrow().id());

        SocialDialogueCatalog.EvaluationContext angler = new SocialDialogueCatalog.EvaluationContext(
                0.5F, 0.0F, 0.4F, 0.3F, "contentment",
                Set.of("friend"), Set.of("fishing"), Set.of(), "minecraft:farmer", "adult", "",
                Set.of(), Map.of(), Set.of("daily_weather"));
        assertEquals("fishing_morning", catalog.selectBest(angler, 42L).orElseThrow().id());
    }
}
