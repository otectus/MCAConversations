package dev.otectus.mcaconversations.content;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.conversation.ResourceOrigin;
import dev.otectus.mcaconversations.social.dialogue.SocialDialogueCatalog;
import dev.otectus.mcaconversations.support.TestPaths;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Contract tests for Heartstead ({@code pueblovivo}) authored topics, scenes, hub wiring,
 * and living-village social20 dialogues.
 */
class HeartsteadContentContractTest {

    private static final Path TOPICS = TestPaths.of("src/content/topics");
    private static final Path DATA = TestPaths.of("src/main/resources/data/mcaconversations");
    private static final List<String> HEARTSTEAD_TOPICS = List.of(
            "heartstead_needs_moods",
            "heartstead_daily_life",
            "heartstead_relationships_romance",
            "heartstead_restaurants_food",
            "heartstead_pets_zoo",
            "heartstead_settlement_village",
            "heartstead_favors_quests",
            "heartstead_rpg_military"
    );

    private static JsonObject read(Path path) throws IOException {
        return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
    }

    @Test
    @DisplayName("every Heartstead topic is flagged heartstead=true in catalog and source, wired from conversations hub")
    void heartsteadCategoryIsWiredEndToEnd() throws IOException {
        JsonObject topics = read(DATA.resolve("conversation_catalog/topics.json")).getAsJsonObject("topics");
        JsonObject page = read(DATA.resolve("dialogues/conversations.cat.heartstead.json"));
        List<String> answers = new ArrayList<>();
        page.getAsJsonArray("answers").forEach(a -> answers.add(a.getAsJsonObject().get("name").getAsString()));

        for (String topic : HEARTSTEAD_TOPICS) {
            JsonObject row = topics.getAsJsonObject(topic);
            assertTrue(row != null && row.has("heartstead") && row.get("heartstead").getAsBoolean(),
                    topic + " must be flagged heartstead=true in topics.json");
            assertEquals("conversations.cat.heartstead",
                    row.getAsJsonObject("entry").get("question").getAsString());
            assertTrue(answers.contains(topic), topic + " missing on conversations.cat.heartstead");
            assertTrue(read(TOPICS.resolve(topic + ".json")).get("heartstead").getAsBoolean(),
                    topic + " source pack must declare heartstead=true");
        }
        assertTrue(answers.contains("back"));

        boolean hub = false;
        for (JsonElement answer : read(DATA.resolve("dialogues/conversations.json")).getAsJsonArray("answers")) {
            hub |= "heartstead".equals(answer.getAsJsonObject().get("name").getAsString());
        }
        assertTrue(hub, "conversations.json must offer the heartstead category");
    }

    @Test
    @DisplayName("any scene reading heartstead.* context declares pueblovivo integration")
    void heartsteadScenesDeclarePueblovivoIntegration() throws IOException {
        List<String> problems = new ArrayList<>();
        try (Stream<Path> files = Files.list(TOPICS)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                JsonObject pack = read(file);
                if (!pack.has("scenes")) {
                    continue;
                }
                for (JsonElement element : pack.getAsJsonArray("scenes")) {
                    JsonObject scene = element.getAsJsonObject();
                    if (!scene.toString().contains("\"heartstead.")) {
                        continue;
                    }
                    boolean declared = scene.has("integrations")
                            && scene.getAsJsonArray("integrations").toString().contains("\"pueblovivo\"");
                    if (!declared) {
                        problems.add(file.getFileName() + "/" + scene.get("name").getAsString());
                    }
                }
            }
        }
        assertTrue(problems.isEmpty(),
                "scenes reading heartstead.* without integrations [pueblovivo]: " + problems);
    }

    @Test
    @DisplayName("11_heartstead_living_village social20 pack parses cleanly without schema problems")
    void livingVillageSocialPackValid() throws IOException {
        JsonObject root = read(DATA.resolve("social_dialogues/11_heartstead_living_village.json"));
        ResourceOrigin origin = ResourceOrigin.unknownPack(
                ResourceLocation.tryBuild("mcaconversations", "social_dialogues/11_heartstead_living_village.json"));
        SocialDialogueCatalog.ParseOutcome outcome = SocialDialogueCatalog.parseAndValidate(Map.of(origin, root));
        assertTrue(outcome.problems().isEmpty(), "Social dialogue problems: " + outcome.problems());
        assertEquals(0, outcome.catalog().visibleTopics(Set.of()).size(),
                "Heartstead social20 entries must remain hidden without active heartstead integration");
        assertTrue(outcome.catalog().visibleTopics(Set.of("heartstead")).size() >= 4,
                "Expected at least 4 Heartstead social20 entries when heartstead is active");
    }
}
