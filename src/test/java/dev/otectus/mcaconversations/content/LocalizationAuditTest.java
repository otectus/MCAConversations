package dev.otectus.mcaconversations.content;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.otectus.mcaconversations.compat.AudienceTextSanitizer;
import dev.otectus.mcaconversations.compat.policy.AudienceNames;
import dev.otectus.mcaconversations.locale.OverlayLocales;
import dev.otectus.mcaconversations.social.activity.RecipeNote;
import dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator;
import dev.otectus.mcaconversations.social.ambition.AmbitionKind;
import dev.otectus.mcaconversations.social.relationship.RelationshipRecord;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import dev.otectus.mcaconversations.support.TestPaths;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Guards against localization regressions across dynamically constructed keys, saved-data key
 * migration, server-side Component fallbacks, and cross-mod audience text sanitization.
 */
final class LocalizationAuditTest {

    private static final Path BASE_LANG_DIR = TestPaths.of("src/main/resources/assets/mcaconversations/lang");
    private static final Gson GSON = new Gson();

    private static Map<String, String> readLang(String locale) throws IOException {
        return GSON.fromJson(
                Files.readString(BASE_LANG_DIR.resolve(locale + ".json")),
                TypeToken.getParameterized(Map.class, String.class, String.class).getType());
    }

    @Test
    void allAmbitionKindsAndRecipeNotesResolveInEveryShippedLocale() throws IOException {
        List<String> missing = new ArrayList<>();
        for (String locale : OverlayLocales.BASE_SHIPPED_LOCALES) {
            Map<String, String> table = readLang(locale);
            for (AmbitionKind kind : AmbitionKind.values()) {
                String key = "mcaconversations.ambition." + kind.key();
                if (!table.containsKey(key)) {
                    missing.add(locale + ": missing " + key);
                }
            }
            for (String recipeActivity : List.of("cooking", "share_meal")) {
                String key = "mcaconversations.activity.recipe_note." + recipeActivity;
                if (!table.containsKey(key)) {
                    missing.add(locale + ": missing " + key);
                }
            }
        }
        assertTrue(missing.isEmpty(), String.join("\n", missing));

        // Verify live orchestrator emits the canonical key and legacy saved NBT normalizes cleanly.
        RelationshipSavedData relData = RelationshipSavedData.createEmptyForTest();
        UUID host = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        var session = SocialActivityOrchestrator.startSessionPure(
                ResourceLocation.fromNamespaceAndPath("mcaconversations", "cooking"),
                host, Set.of(player), Optional.empty(), 5L, 100L, 1);
        SocialActivityOrchestrator.selectMicroChoicePure(session.sessionId(), player, "share_secret_herb", 120L);
        SocialActivityOrchestrator.completePureForTest(relData, session.sessionId(), Optional.of("Nell"), 5L, 200L)
                .orElseThrow();

        RelationshipRecord rel = relData.peek(host, player).orElseThrow();
        assertEquals(1, rel.recipeNotes().size());
        assertEquals("mcaconversations.activity.recipe_note.cooking", rel.recipeNotes().get(0).noteKey());

        CompoundTag legacyTag = new CompoundTag();
        legacyTag.putString("id", "shared_share_meal_hearth");
        legacyTag.putString("note", "mcaconversations.recipe_note.share_meal");
        legacyTag.putLong("day", 12L);
        RecipeNote migrated = RecipeNote.load(legacyTag);
        assertNotNull(migrated);
        assertEquals("mcaconversations.activity.recipe_note.share_meal", migrated.noteKey());
    }

    @Test
    void serverFallbacksAndSanitizerNeverLeakRawKeysOrBreakFreeTextPercentSigns() {
        // Dedicated server fallback for neutral protected name must not leak raw translation key.
        assertEquals("someone", AudienceNames.neutral().getString());

        // Standalone key becomes translatableWithFallback so the receiving client translates in its locale.
        Component bareKey = AudienceTextSanitizer.toServerComponent("realm.mcakingdoms.petition.refused.no_hardship");
        assertInstanceOf(TranslatableContents.class, bareKey.getContents());
        assertFalse(bareKey.getString().contains("realm.mcakingdoms."),
                "Standalone server fallback leaked raw key: " + bareKey.getString());

        // Free text with literal '%' must stay literal prose (never crash formatting or corrupt numbers).
        Component freeText = AudienceTextSanitizer.toServerComponent("50% tax is too high (v0.6.2).");
        assertEquals("50% tax is too high (v0.6.2).", freeText.getString());

        // Embedded raw key inside spoken text is sanitized cleanly even without client lang loaded.
        Component embedded = AudienceTextSanitizer.toServerComponent(
                "I'm afraid that won't work just yet\u2014realm.mcakingdoms.petition.refused.no_hardship");
        assertFalse(embedded.getString().contains("realm.mcakingdoms."),
                "Server component leaked embedded raw key: " + embedded.getString());
    }
}
