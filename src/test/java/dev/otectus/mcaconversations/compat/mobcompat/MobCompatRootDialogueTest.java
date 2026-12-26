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

    /**
     * MCA adds the chances of every condition that holds and rolls what is left above zero. A greeting
     * written for somebody else must end at zero or below: the smaller sink these had let the outlaw
     * greetings take almost every opening line in every install, with or without MCA: Mob Compatibility.
     */
    @Test
    void greetingsNeverWinOnACharacterTheyWereNotWrittenFor() {
        for (int hearts : new int[] {-100, 0, 24, 25, 100}) {
            for (boolean surrendered : new boolean[] {false, true}) {
                for (boolean redeemed : new boolean[] {false, true}) {
                    for (int betrayals : new int[] {0, 3}) {
                        for (JsonObject spec : MobCompatRootDialogue.buildRootResultJsons()) {
                            Character who = new Character("", "", surrendered, redeemed, betrayals, hearts);
                            boolean meant = isMeantFor(spec, who);
                            int weight = weight(spec, who);
                            if (!meant) {
                                assertTrue(weight <= 0, phrase(spec) + " weighs " + weight + " for " + who);
                            } else {
                                assertTrue(weight > 0, phrase(spec) + " can never be said to " + who);
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    void aCharacterOfAKnownKindStillGetsTheirOwnGreeting() {
        for (MobCompatSpecies species : MobCompatSpecies.values()) {
            Character who = new Character(species.id(), "", false, false, 0, 0);
            List<String> said = MobCompatRootDialogue.buildRootResultJsons().stream()
                    .filter(spec -> weight(spec, who) > 0).map(MobCompatRootDialogueTest::phrase).toList();
            assertEquals(List.of("conversations.mobcompat.root." + species.id()), said);
        }
    }

    private record Character(String species, String subrole, boolean surrendered, boolean redeemed,
                             int betrayals, int hearts) {
    }

    private static String phrase(JsonObject spec) {
        return spec.getAsJsonObject("actions").getAsJsonObject("conversations_say").get("phrase").getAsString();
    }

    private static boolean isMeantFor(JsonObject spec, Character who) {
        String phrase = phrase(spec);
        if (phrase.endsWith("surrendered.calm")) return who.surrendered();
        if (phrase.endsWith("surrendered.betrayed")) return who.surrendered() && who.betrayals() >= 1;
        if (phrase.endsWith("redeemed.betrayed")) return who.redeemed() && who.betrayals() >= 1;
        if (phrase.endsWith("redeemed.warm")) return who.redeemed() && who.hearts() >= 25;
        if (phrase.endsWith("redeemed.default")) return who.redeemed() && who.hearts() < 25;
        return false;
    }

    private static int weight(JsonObject spec, Character who) {
        int total = spec.get("baseChance").getAsInt();
        for (JsonElement element : spec.getAsJsonArray("conditions")) {
            JsonObject condition = element.getAsJsonObject();
            boolean holds = !condition.has("conversations_disabled");
            if (condition.has("hearts_min")) holds &= who.hearts() >= condition.get("hearts_min").getAsInt();
            if (condition.has("hearts_max")) holds &= who.hearts() <= condition.get("hearts_max").getAsInt();
            if (condition.has("conversations_mobcompat")) {
                JsonObject query = condition.getAsJsonObject("conversations_mobcompat");
                boolean match = true;
                if (query.has("species")) match &= query.get("species").getAsString().equals(who.species());
                if (query.has("subrole")) match &= query.get("subrole").getAsString().equals(who.subrole());
                if (query.has("surrender_stage")) match &= who.surrendered();
                if (query.has("redeemed")) match &= who.redeemed();
                if (query.has("min_betrayals")) match &= who.betrayals() >= query.get("min_betrayals").getAsInt();
                holds &= query.has("not") && query.get("not").getAsBoolean() != match || !query.has("not") && match;
            }
            if (holds) total += condition.get("chance").getAsInt();
        }
        return total;
    }
}
