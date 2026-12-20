package dev.otectus.mcaconversations.compat.mobcompat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MobCompatRootDialogueTest {

    @Test
    void emitsAllSpeciesWarmAndFeaturedSubRoleGreetingsBelowMobCompatOwnerPriority() {
        List<JsonObject> specs = MobCompatRootDialogue.buildRootResultJsons();
        // 2 surrendered + 3 redeemed + 12 featured subroles + 14 species base + 12 non-hostile warm = 43
        assertEquals(43, specs.size());

        int surrenderedCount = 0;
        int redeemedCount = 0;
        int subroleCount = 0;
        int warmCount = 0;
        int speciesCount = 0;
        for (JsonObject spec : specs) {
            boolean hasEnabledGate = false;
            boolean hasDisabledSink = false;
            boolean hasMatch = false;
            boolean hasNotMiss = false;
            int weight = 0;
            for (JsonElement el : spec.getAsJsonArray("conditions")) {
                JsonObject c = el.getAsJsonObject();
                if ("mobcompat_root".equals(c.has("conversations_enabled") ? c.get("conversations_enabled").getAsString() : "")) {
                    hasEnabledGate = true;
                    weight = c.get("chance").getAsInt();
                }
                if ("mobcompat_root".equals(c.has("conversations_disabled") ? c.get("conversations_disabled").getAsString() : "")) {
                    hasDisabledSink = c.get("chance").getAsInt() < 0;
                }
                if (c.has("conversations_mobcompat")) {
                    JsonObject q = c.getAsJsonObject("conversations_mobcompat");
                    if (q.has("not") && q.get("not").getAsBoolean()) {
                        hasNotMiss = c.get("chance").getAsInt() < 0;
                    } else {
                        hasMatch = true;
                    }
                }
            }
            assertTrue(hasEnabledGate && hasDisabledSink, "Root entry must gate on mobcompat_root");
            assertTrue(hasMatch && hasNotMiss, "Root entry must include positive and negative conversations_mobcompat gates");

            String phrase = spec.getAsJsonObject("actions").getAsJsonObject("conversations_say").get("phrase").getAsString();
            if (phrase.startsWith("conversations.mobcompat.root.surrendered.")) {
                assertTrue(weight == 10200 || weight == 10400, "Expected surrender override weight: " + weight);
                surrenderedCount++;
            } else if (phrase.startsWith("conversations.mobcompat.root.redeemed.")) {
                assertTrue(weight == 10000 || weight == 10050 || weight == 10100, "Expected redeemed override weight: " + weight);
                redeemedCount++;
            } else if (phrase.startsWith("conversations.mobcompat.root.role.")) {
                assertEquals(85, weight);
                assertTrue(weight > 0 && weight < 100, "Must yield to MCAMobCompatibility owner weight 100: " + weight);
                subroleCount++;
            } else if (phrase.endsWith(".warm")) {
                assertEquals(82, weight);
                assertTrue(weight > 0 && weight < 100, "Must yield to MCAMobCompatibility owner weight 100: " + weight);
                warmCount++;
            } else {
                assertEquals(80, weight);
                assertTrue(weight > 0 && weight < 100, "Must yield to MCAMobCompatibility owner weight 100: " + weight);
                speciesCount++;
            }
        }
        assertEquals(2, surrenderedCount);
        assertEquals(3, redeemedCount);
        assertEquals(12, subroleCount);
        assertEquals(12, warmCount);
        assertEquals(14, speciesCount);
    }
}
