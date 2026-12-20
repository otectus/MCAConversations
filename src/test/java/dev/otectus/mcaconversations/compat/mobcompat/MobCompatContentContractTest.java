package dev.otectus.mcaconversations.compat.mobcompat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.hub.HubDomain;
import dev.otectus.mcaconversations.support.TestPaths;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Contract tests pinning localization completeness, topic catalog registration, hub domains,
 * 2.0.0 cultural social dialogues, and stranger-safety across all {@code MCA: Mob Compatibility}
 * species and sub-roles.
 */
class MobCompatContentContractTest {

    private static final List<String> LOCALES = List.of("en_us", "pt_br", "pt_pt");
    private static final List<String> MOBCOMPAT_TOPICS = List.of(
            "illager_ways", "witch_craft", "ribbit_ways", "dwarf_ways", "goblin_ways",
            "kobold_ways", "sea_dweller_ways", "wanderer_ways", "arcane_ways", "service_ways",
            "fantasy_factions_ways", "millager_watch",
            "surrender_parley", "redeemed_life");

    private static final List<String> CHATMODE_STRANGER_SUFFIXES = List.of(
            "hail.stranger", "hail.guarded", "hail_cold",
            "farewell.stranger", "farewell.guarded", "farewell.hostile",
            "attentive", "confused", "shrug", "busy", "dropped", "muted", "insult", "clarify", "hint");

    private static final List<String> CHATMODE_ALL_SUFFIXES = List.of(
            "hail.stranger", "hail.acquaintance", "hail.friend", "hail.guarded", "hail_cold",
            "farewell.stranger", "farewell", "farewell.guarded", "farewell.hostile",
            "attentive", "confused", "shrug", "busy", "dropped", "muted", "insult", "clarify", "hint");

    private static final List<MobCompatSubRole> FEATURED_CHATMODE_ROLES = List.of(
            MobCompatSubRole.DWARF_KING, MobCompatSubRole.GOBLIN_DRUNK, MobCompatSubRole.GOBLIN_BARD,
            MobCompatSubRole.RIBBIT_GUARD, MobCompatSubRole.KOBOLD_PIRATE, MobCompatSubRole.KOBOLD_RASCAL,
            MobCompatSubRole.WANDERING_WINEMAKER, MobCompatSubRole.PILLAGER,
            MobCompatSubRole.ILLAGER_CONJURER, MobCompatSubRole.RECRUIT_NOBLE, MobCompatSubRole.WORKER_COOK,
            MobCompatSubRole.FACTION_KNIGHT_LEADER, MobCompatSubRole.MILLAGER_LANCER, MobCompatSubRole.MILLAGER_DOCTOR);

    private static JsonObject readJson(String relative) throws IOException {
        return JsonParser.parseString(Files.readString(TestPaths.of(relative))).getAsJsonObject();
    }

    @Test
    void everySpeciesRoleMannerismRootAndVoicePoolExistsAcrossAllLocales() throws IOException {
        for (String locale : LOCALES) {
            JsonObject modLang = readJson("src/main/resources/assets/mcaconversations/lang/" + locale + ".json");
            JsonObject dlgLang = readJson("src/main/resources/assets/mca_dialogue/lang/" + locale + ".json");

            assertTrue(dlgLang.has("dialogue.conversations.mobcompat"), locale);
            assertTrue(dlgLang.has("dialogue.conversations.cat.mobcompat"), locale);
            assertTrue(dlgLang.has("dialogue.conversations.cat.mobcompat.back"), locale);
            assertTrue(dlgLang.has("dialogue.chatmode.topic.mobcompat"), locale);
            assertTrue(modLang.has("mcaconversations.fallback.mobcompat_species"), locale);
            assertTrue(modLang.has("mcaconversations.fallback.mobcompat_role"), locale);
            assertTrue(modLang.has("mcaconversations.fallback.mobcompat_homeland"), locale);

            for (MobCompatSpecies sp : MobCompatSpecies.values()) {
                assertTrue(modLang.has(sp.speciesNameKey()), locale + ": " + sp.speciesNameKey());
                assertTrue(modLang.has(sp.homelandKey()), locale + ": " + sp.homelandKey());
                for (String reg : List.of("casual", "guarded")) {
                    for (int i = 1; i <= 4; i++) {
                        String key = "mcaconversations.mannerism." + sp.id() + "." + reg + "/" + i;
                        assertTrue(modLang.has(key), locale + ": " + key);
                        String val = modLang.get(key).getAsString();
                        assertTrue(val.contains("%1$s"), "Missing %1$s in " + key);
                        assertFalse(val.contains("%s"), "Bare %s in " + key);
                    }
                }
                for (int i = 1; i <= 3; i++) {
                    String rootKey = "dialogue.conversations.mobcompat.root." + sp.id() + "/" + i;
                    assertTrue(dlgLang.has(rootKey), locale + ": " + rootKey);
                    assertFalse(dlgLang.get(rootKey).getAsString().contains("%1$s"), rootKey);
                    if (!sp.defaultHostile()) {
                        String warmKey = "dialogue.conversations.mobcompat.root." + sp.id() + ".warm/" + i;
                        assertTrue(dlgLang.has(warmKey), locale + ": " + warmKey);
                        assertFalse(dlgLang.get(warmKey).getAsString().contains("%1$s"), warmKey);
                    }
                }
                for (String suffix : CHATMODE_ALL_SUFFIXES) {
                    for (int i = 1; i <= 3; i++) {
                        String key = "dialogue.chatmode.mobcompat." + sp.id() + "." + suffix + "/" + i;
                        assertTrue(dlgLang.has(key), locale + ": " + key);
                        String val = dlgLang.get(key).getAsString();
                        if (CHATMODE_STRANGER_SUFFIXES.contains(suffix)) {
                            assertFalse(val.contains("%1$s"), "Stranger-unsafe %1$s in " + key);
                        }
                        if ("clarify".equals(suffix)) {
                            assertTrue(val.contains("%2$s") && val.contains("%3$s"), key);
                        } else if ("hint".equals(suffix)) {
                            assertTrue(val.contains("%2$s"), key);
                        }
                    }
                }
            }

            for (MobCompatSubRole role : MobCompatSubRole.values()) {
                assertTrue(modLang.has(role.roleTitleKey()), locale + ": " + role.roleTitleKey());
            }

            for (MobCompatSubRole role : FEATURED_CHATMODE_ROLES) {
                for (String suffix : List.of("hail.stranger", "hail.acquaintance", "hail.friend", "farewell")) {
                    for (int i = 1; i <= 3; i++) {
                        String key = "dialogue.chatmode.mobcompat.role." + role.id() + "." + suffix + "/" + i;
                        assertTrue(dlgLang.has(key), locale + ": " + key);
                    }
                }
            }
        }
    }

    @Test
    void allTenMobCompatTopicsAreCatalogedHubMappedAndSocial20Linked() throws IOException {
        JsonObject topics = readJson("src/main/resources/data/mcaconversations/conversation_catalog/topics.json")
                .getAsJsonObject("topics");
        JsonObject cat = readJson("src/main/resources/data/mcaconversations/dialogues/conversations.cat.mobcompat.json");
        Set<String> catAnswers = new HashSet<>();
        for (JsonElement a : cat.getAsJsonArray("answers")) {
            catAnswers.add(a.getAsJsonObject().get("name").getAsString());
        }

        for (String tid : MOBCOMPAT_TOPICS) {
            JsonObject entry = topics.getAsJsonObject(tid);
            assertNotNull(entry, "Missing catalog entry for " + tid);
            assertTrue(entry.has("mobcompat_species") || entry.has("mobcompat_surrender_state"),
                    tid + " must be gated by mobcompat_species or mobcompat_surrender_state");
            assertTrue(HubDomain.ofTopic(tid).isPresent(), tid + " must resolve in HubDomain");
            assertTrue(catAnswers.contains(tid), tid + " missing in conversations.cat.mobcompat.json");
        }
        assertTrue(catAnswers.contains("offer_redemption"),
                "offer_redemption missing in conversations.cat.mobcompat.json");

        JsonObject social20Species = readJson("src/main/resources/data/mcaconversations/social_dialogues/09_mobcompat_species.json")
                .getAsJsonObject("topics");
        assertEquals(12, social20Species.size());

        JsonObject social20Surrender = readJson("src/main/resources/data/mcaconversations/social_dialogues/10_mobcompat_surrender_redemption.json")
                .getAsJsonObject("topics");
        assertEquals(2, social20Surrender.size());
    }
}
