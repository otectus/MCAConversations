package dev.otectus.mcaconversations.social;

import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.client.camera.ConversationCameraController;
import dev.otectus.mcaconversations.client.dialogue.DialogueChoiceLayout;
import dev.otectus.mcaconversations.client.dialogue.QuestionReveal;
import dev.otectus.mcaconversations.conversation.ResourceOrigin;
import dev.otectus.mcaconversations.social.chronicle.PerspectiveVoiceRenderer;
import dev.otectus.mcaconversations.social.chronicle.ReturnSummaryService;
import dev.otectus.mcaconversations.social.correspondence.CorrespondenceManager;
import dev.otectus.mcaconversations.social.correspondence.LetterKind;
import dev.otectus.mcaconversations.social.dialogue.SocialDialogueCatalog;
import dev.otectus.mcaconversations.social.institution.SiteInstitutionSavedData;
import dev.otectus.mcaconversations.social.institution.SiteInstitutionSocialRecord;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemoryService;
import dev.otectus.mcaconversations.social.migration.SocialMigrationManager;
import dev.otectus.mcaconversations.support.TestPaths;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class ChroniclesUiMigrationAndServerSafetyTest {

    @AfterEach
    void cleanupCamera() {
        ConversationCameraController.resetFallbackForTest();
    }

    @Test
    void perspectiveVoiceRendererStripsMetersRedactsSecretsAndDismissesSummaryCards() {
        String meterAttempt = "Good talks today trust=0.85 score=-12";
        String contactLine = PerspectiveVoiceRenderer.renderLine(
                PerspectiveVoiceRenderer.Voice.FIRST_PERSON_CONTACT, "Nell", "Cinderbank", meterAttempt, false);
        assertFalse(contactLine.contains("0.85"));
        assertTrue(contactLine.contains("[noted]"));
        assertTrue(contactLine.startsWith("Nell writes"));

        String chronicler = PerspectiveVoiceRenderer.renderLine(
                PerspectiveVoiceRenderer.Voice.SETTLEMENT_CHRONICLER, "Nell", "Cinderbank", "secret stash", true);
        assertFalse(chronicler.contains("secret stash"));
        assertTrue(chronicler.contains("confidential"));

        String ledger = PerspectiveVoiceRenderer.renderLine(
                PerspectiveVoiceRenderer.Voice.NEUTRAL_LEDGER, "Nell", "Cinderbank", "grain arrived", false);
        assertTrue(ledger.startsWith("[Cinderbank]"));

        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        SocialMemorySavedData memories = SocialMemorySavedData.createEmptyForTest();
        SiteInstitutionSavedData sites = SiteInstitutionSavedData.createEmptyForTest();
        UUID player = UUID.randomUUID();
        UUID nell = UUID.randomUUID();
        UUID tamsin = UUID.randomUUID();

        CorrespondenceManager.composePure(
                life, nell, "Nell", player, LetterKind.FRIENDLY_LETTER,
                "mcaconversations.letter.subject.friendly_letter",
                "mcaconversations.letter.body.friendly_letter",
                Map.of(), Optional.of("Cinderbank"), Optional.empty(),
                5L, 100L, 0L, Optional.empty());
        SocialMemoryService.recordTurningPoint(
                memories, nell, player, Optional.empty(), Optional.empty(),
                8L, MemoryCategory.CELEBRATION, "lantern_supper", "lantern_toast",
                ResourceLocation.tryBuild("mcaconversations", "test"), 0.85F, false);
        sites.putSite(new SiteInstitutionSocialRecord(
                "cinderbank:lantern_inn", Optional.of("Cinderbank"), "inn",
                Optional.of(tamsin), Optional.empty(), List.of(nell), "tamsin_spiced_cider_supper",
                Set.of(player), Map.of(), Set.of(), SiteInstitutionSocialRecord.SCHEMA_VERSION));

        var cards = ReturnSummaryService.buildSummaryCards(
                life, memories, sites, player, PerspectiveVoiceRenderer.Voice.SETTLEMENT_CHRONICLER, 12L);
        assertEquals(3, cards.size());
        for (var card : cards) {
            assertFalse(card.templateKey().isBlank(), "ReturnSummaryCard must carry structured templateKey: " + card);
        }

        assertTrue(ReturnSummaryService.dismissCard(life, player, cards.get(0).cardId()));
        SocialLifeSavedData reloaded = SocialLifeSavedData.load(life.save(new CompoundTag()));
        var afterDismiss = ReturnSummaryService.buildSummaryCards(
                reloaded, memories, sites, player, PerspectiveVoiceRenderer.Voice.SETTLEMENT_CHRONICLER, 12L);
        assertEquals(2, afterDismiss.size());
    }

    @Test
    void configDeadWiresScaleWidthAndRevealSpeedAndCameraAutoFallsBack() {
        assertTrue(DialogueChoiceLayout.panelWidth(800, 1.25D) > DialogueChoiceLayout.panelWidth(800, 1.0D));
        assertTrue(DialogueChoiceLayout.panelWidth(800, 0.75D) < DialogueChoiceLayout.panelWidth(800, 1.0D));
        assertTrue(QuestionReveal.revealTicks(60, 2.0D) < QuestionReveal.revealTicks(60, 1.0D));
        assertTrue(QuestionReveal.revealTicks(60, 0.5D) > QuestionReveal.revealTicks(60, 1.0D));

        ConversationCameraController.resetFallbackForTest();
        assertFalse(ConversationCameraController.isAutoFallbackActive());
        assertFalse(ConversationCameraController.recordCameraFailure());
        assertTrue(ConversationCameraController.recordCameraFailure());
        assertTrue(ConversationCameraController.isAutoFallbackActive());
    }

    @Test
    void runecraftV2DialogueConditionsAndAbsentProviderAutoHidingWorkCleanly() throws Exception {
        Path lanternPath = TestPaths.of("src/main/resources/data/mcaconversations/social_dialogues/07_lantern_succession.json");
        Path runecraftPath = TestPaths.of("src/main/resources/data/mcaconversations/social_dialogues/08_runecraft_stories.json");

        var outcome = SocialDialogueCatalog.parseAndValidate(Map.of(
                new ResourceOrigin(ResourceLocation.tryBuild("mcaconversations", "social_dialogues/07_lantern_succession.json"),
                        "mod", "07_lantern_succession.json"),
                JsonParser.parseString(Files.readString(lanternPath)).getAsJsonObject(),
                new ResourceOrigin(ResourceLocation.tryBuild("mcaconversations", "social_dialogues/08_runecraft_stories.json"),
                        "mod", "08_runecraft_stories.json"),
                JsonParser.parseString(Files.readString(runecraftPath)).getAsJsonObject()));

        assertTrue(outcome.problems().isEmpty(), "Validation problems: " + outcome.problems());
        SocialDialogueCatalog catalog = outcome.catalog();

        // Provider absent -> market ledger hidden automatically on reload check
        assertEquals(8, catalog.visibleTopics(Set.of()).size(),
                "4 Lantern + 4 non-commerce Runecraft topics should stay visible cleanly");
        assertEquals(9, catalog.visibleTopics(Set.of("mca_commerce")).size());

        var scholarEntry = catalog.topic("social20_runecraft_scholar_discovery").orElseThrow();
        var lackingEpistemic = new SocialDialogueCatalog.EvaluationContext(
                0.5F, 0.0F, 0.4F, 0.4F, "neutral", Set.of(), Set.of(), Set.of(),
                "librarian", "adult", "none", Set.of(), Map.of(), Set.of(),
                Optional.of("rumor"), Map.of(), Map.of("scholarship", 2), false, Set.of());
        assertTrue(catalog.rejectionReason(scholarEntry, lackingEpistemic).orElseThrow().startsWith("epistemic_mismatch"));

        var satisfiedScholar = new SocialDialogueCatalog.EvaluationContext(
                0.5F, 0.0F, 0.4F, 0.4F, "neutral", Set.of(), Set.of(), Set.of(),
                "librarian", "adult", "none", Set.of(), Map.of(), Set.of(),
                Optional.of("firsthand"), Map.of(), Map.of("scholarship", 2), false, Set.of());
        assertTrue(catalog.rejectionReason(scholarEntry, satisfiedScholar).isEmpty());

        var traditionEntry = catalog.topic("social20_runecraft_hearth_tradition").orElseThrow();
        assertTrue(traditionEntry.preserveWarmGreeting());
        var withClue = new SocialDialogueCatalog.EvaluationContext(
                0.5F, 0.0F, 0.4F, 0.4F, "neutral", Set.of(), Set.of(), Set.of(),
                "villager", "adult", "none", Set.of(), Map.of(), Set.of(),
                Optional.empty(), Map.of(), Map.of(), false, Set.of("reedwater_hearth_grace"));
        assertTrue(catalog.rejectionReason(traditionEntry, withClue).isEmpty());
    }

    @Test
    void migrationHonestyAliasRedirectsAndForeignKeyPreservation() {
        assertEquals("cinderbank:lantern_inn",
                SocialMigrationManager.AliasRedirectTable.resolveAlias("mca_conversations:lantern_inn"));
        assertEquals("mcaconversations:share_meal",
                SocialMigrationManager.AliasRedirectTable.resolveAlias("social.activity.dinner"));

        CompoundTag legacyMem = new CompoundTag();
        legacyMem.putString("tag", "conversations.topic.greeting");
        assertTrue(SocialMigrationManager.migrateLegacyMemoryTagHonesty(legacyMem));
        assertEquals(SocialMigrationManager.SOCIAL_200_SCHEMA_VERSION, legacyMem.getInt("v"));
        assertEquals(SocialMigrationManager.UNKNOWN_LEGACY, legacyMem.getString("archetype"));
        assertEquals("mcaconversations.social20.first_meeting.start", legacyMem.getString("topic"));

        CompoundTag srcWithForeignMod = new CompoundTag();
        srcWithForeignMod.putString("mcakingdoms:charter_id", "east_charter_9");
        CompoundTag dst = new CompoundTag();
        dst.putInt("v", 200);
        SocialMigrationManager.preserveForeignKeys(srcWithForeignMod, dst);
        assertEquals("east_charter_9", dst.getString("mcakingdoms:charter_id"));
    }
}
