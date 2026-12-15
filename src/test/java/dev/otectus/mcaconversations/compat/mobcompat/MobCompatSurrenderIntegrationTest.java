package dev.otectus.mcaconversations.compat.mobcompat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.support.TestPaths;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure contract & integration regression suite for MobCompat 0.4.0 surrender/redemption support
 * when live server entities or MCA/MobCompat mods may or may not be present.
 */
class MobCompatSurrenderIntegrationTest {

    private static final List<String> LOCALES = List.of("en_us", "pt_br", "pt_pt");

    @Test
    void optionalBridgeAndObserverDegradeSafelyWithoutServerOrMod() {
        assertDoesNotThrow(() -> MobCompatEventObserver.serverStarted(false));
        assertDoesNotThrow(MobCompatEventObserver::serverStopped);
        assertDoesNotThrow(MobCompatSurrenderDirector::reset);
        assertFalse(MobCompatPersons.isTalkablePerson(null));
        assertFalse(MobCompatBridge.isCalmlySurrendered(null));
        assertFalse(MobCompatBridge.isRedeemedCharacter(null));
        assertFalse(MobCompatBridge.redeemFromDialogue(null, null).succeeded());
    }

    @Test
    void rootDialogueContainsSurrenderedAndRedeemedGatedEntriesWithoutPlayerPlaceholders() throws IOException {
        List<JsonObject> results = MobCompatRootDialogue.buildRootResultJsons();
        long surrenderedEntries = results.stream()
                .filter(obj -> hasSayPhrasePrefix(obj, "conversations.mobcompat.root.surrendered."))
                .count();
        long redeemedEntries = results.stream()
                .filter(obj -> hasSayPhrasePrefix(obj, "conversations.mobcompat.root.redeemed."))
                .count();
        assertTrue(surrenderedEntries >= 2, "expected surrendered calm + betrayed root entries");
        assertTrue(redeemedEntries >= 3, "expected redeemed default + warm + betrayed root entries");

        for (String locale : LOCALES) {
            JsonObject dlg = JsonParser.parseString(Files.readString(
                    TestPaths.of("src/main/resources/assets/mca_dialogue/lang/" + locale + ".json")))
                    .getAsJsonObject();
            for (String key : List.of(
                    "dialogue.conversations.mobcompat.root.surrendered.calm",
                    "dialogue.conversations.mobcompat.root.surrendered.betrayed",
                    "dialogue.conversations.mobcompat.root.redeemed.default",
                    "dialogue.conversations.mobcompat.root.redeemed.warm",
                    "dialogue.conversations.mobcompat.root.redeemed.betrayed")) {
                for (int i = 1; i <= 3; i++) {
                    String variant = key + "/" + i;
                    assertTrue(dlg.has(variant), locale + " missing " + variant);
                    String val = dlg.get(variant).getAsString();
                    assertFalse(val.contains("%1$s"), "Root line must stay stranger-safe: " + variant);
                    assertFalse(val.contains("%s"), "Bare %s placeholder forbidden: " + variant);
                }
            }
        }
    }

    @Test
    void eventSpeechAndWitnessLangPoolsExistAcrossAllLocales() throws IOException {
        for (String locale : LOCALES) {
            JsonObject dlg = JsonParser.parseString(Files.readString(
                    TestPaths.of("src/main/resources/assets/mca_dialogue/lang/" + locale + ".json")))
                    .getAsJsonObject();

            for (String bucket : List.of("illager", "witch", "default")) {
                for (MobCompatSurrenderStance.Posture p : MobCompatSurrenderStance.Posture.values()) {
                    assertPool(dlg, locale, "dialogue.conversations.mobcompat.surrender." + p.id() + "." + bucket);
                }
                for (MobCompatSurrenderStance.BetrayalReaction r : MobCompatSurrenderStance.BetrayalReaction.values()) {
                    assertPool(dlg, locale, "dialogue.conversations.mobcompat.betrayed." + r.id() + "." + bucket);
                }
                for (MobCompatSurrenderStance.RedemptionTone t : MobCompatSurrenderStance.RedemptionTone.values()) {
                    assertPool(dlg, locale, "dialogue.conversations.mobcompat.redeemed." + t.id() + "." + bucket);
                }
            }
            for (MobCompatSurrenderStance.WitnessStance w : MobCompatSurrenderStance.WitnessStance.values()) {
                assertPool(dlg, locale, MobCompatSurrenderStance.witnessPhraseKey(w));
            }
            assertTrue(dlg.has("dialogue.conversations.mobcompat.redeem.missing_item"), locale);
            assertTrue(dlg.get("dialogue.conversations.mobcompat.redeem.missing_item").getAsString().contains("%2$s"));
            assertTrue(dlg.has("dialogue.conversations.mobcompat.redeem.retaliating"), locale);
            assertTrue(dlg.has("dialogue.conversations.mobcompat.redeem.unavailable"), locale);
        }
    }

    @Test
    void mobCompatQuerySupportsTriggeringPlayerOnlyAndBetrayalBounds() {
        UUID hero = UUID.randomUUID();
        UUID bystander = UUID.randomUUID();
        Optional<MobCompatProfile> surrendered = Optional.of(new MobCompatProfile(
                MobCompatSpecies.ILLAGER, MobCompatSubRole.PILLAGER,
                "mcamobcompat:illagers", "minecraft:pillager",
                "hostile", "active", true, false, false,
                "surrendered", "melee_disarm", "melee_disarm", 1, false,
                "", "", Optional.of(hero), Optional.of(bystander), Optional.empty()));

        MobCompatQuery qTrigger = MobCompatQuery.fromJson(JsonParser.parseString(
                "{\"surrender_stage\":\"surrendered\",\"min_betrayals\":1,\"triggering_player_only\":true}"));
        assertTrue(qTrigger.matches(surrendered, Optional.of(hero)));
        assertFalse(qTrigger.matches(surrendered, Optional.of(bystander)));
    }

    private static void assertPool(JsonObject dlg, String locale, String baseKey) {
        for (int i = 1; i <= 3; i++) {
            String key = baseKey + "/" + i;
            assertTrue(dlg.has(key), locale + " missing " + key);
            assertFalse(dlg.get(key).getAsString().contains("%s"), "Bare %s in " + key);
        }
    }

    private static boolean hasSayPhrasePrefix(JsonObject result, String prefix) {
        if (!result.has("actions")) {
            return false;
        }
        JsonObject actions = result.getAsJsonObject("actions");
        if (!actions.has("conversations_say")) {
            return false;
        }
        JsonElement say = actions.get("conversations_say");
        return say.isJsonObject()
                && say.getAsJsonObject().has("phrase")
                && say.getAsJsonObject().get("phrase").getAsString().startsWith(prefix);
    }
}
