package dev.otectus.mcaconversations.social;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.compat.AudienceTextSanitizer;
import dev.otectus.mcaconversations.compat.MixinTargetPlugin;
import dev.otectus.mcaconversations.context.ContextQuery;
import dev.otectus.mcaconversations.conversation.ConversationContentBundle;
import dev.otectus.mcaconversations.conversation.ContentReloadCoordinator;
import dev.otectus.mcaconversations.conversation.ConversationCatalog;
import dev.otectus.mcaconversations.conversation.ConversationCatalogLoader;
import dev.otectus.mcaconversations.conversation.ConversationGuard;
import dev.otectus.mcaconversations.conversation.TopicEntry;
import dev.otectus.mcaconversations.hub.HubDomain;
import dev.otectus.mcaconversations.interiority.Interiority;
import dev.otectus.mcaconversations.interiority.InteriorityProfile;
import dev.otectus.mcaconversations.personality.VoiceFamily;
import dev.otectus.mcaconversations.social.chronicle.ReturnSummaryService;
import dev.otectus.mcaconversations.social.correspondence.LetterKind;
import dev.otectus.mcaconversations.social.correspondence.LetterRecord;
import dev.otectus.mcaconversations.social.dialogue.SocialDialogueCatalog;
import dev.otectus.mcaconversations.social.dialogue.SocialDialogueRunner;
import dev.otectus.mcaconversations.social.invitation.InvitationKind;
import dev.otectus.mcaconversations.social.invitation.InvitationManager;
import dev.otectus.mcaconversations.social.invitation.InvitationRecord;
import dev.otectus.mcaconversations.social.invitation.InvitationState;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.personality.PersonalityDimension;
import dev.otectus.mcaconversations.social.personality.PersonalityVector;
import dev.otectus.mcaconversations.social.relationship.CourtshipStage;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipRecord;
import dev.otectus.mcaconversations.social.relationship.RelationshipRole;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import dev.otectus.mcaconversations.social.relationship.RelationshipService;
import dev.otectus.mcaconversations.support.TestPaths;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Behavioral regression tests covering the 2.1.4 audit remediations and extensibility contracts.
 */
class AuditRemediationRegressionTest {

    @Test
    void invitationAcceptIsIdempotentAndPostponeIsSingleUse() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        RelationshipSavedData rel = RelationshipSavedData.createEmptyForTest();
        UUID villager = UUID.randomUUID();
        UUID player = UUID.randomUUID();

        InvitationRecord inv = InvitationManager.issuePure(
                life, villager, Set.of(player), InvitationKind.DINNER,
                ResourceLocation.tryBuild("mcaconversations", "dinner"),
                Optional.empty(), Optional.of("Oakhold"),
                Optional.of(10_000L), Optional.of(20_000L),
                false, Optional.empty(), 1L, 3L);

        Optional<InvitationRecord> firstPostpone = InvitationManager.respondPure(
                life, player, inv.invitationId(), InvitationState.POSTPONED, rel, 1L, 1_000L);
        assertTrue(firstPostpone.isPresent(), "first postpone from PENDING must succeed");
        assertEquals(InvitationState.POSTPONED, firstPostpone.get().state());

        Optional<InvitationRecord> secondPostpone = InvitationManager.respondPure(
                life, player, inv.invitationId(), InvitationState.POSTPONED, rel, 1L, 1_100L);
        assertTrue(secondPostpone.isEmpty(), "repeated postpone must be rejected to prevent infinite deadline extension");

        Optional<InvitationRecord> firstAccept = InvitationManager.respondPure(
                life, player, inv.invitationId(), InvitationState.ACCEPTED, rel, 1L, 1_200L);
        assertTrue(firstAccept.isPresent(), "accepting a POSTPONED invitation must succeed");

        Optional<InvitationRecord> secondAccept = InvitationManager.respondPure(
                life, player, inv.invitationId(), InvitationState.ACCEPTED, rel, 1L, 1_300L);
        assertTrue(secondAccept.isEmpty(), "re-accepting an already ACCEPTED invitation must be rejected");
    }

    @Test
    void returnSummaryDismissalRejectsUnknownOrForeignEntryId() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        UUID owner = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        UUID villager = UUID.randomUUID();
        UUID letterId = UUID.randomUUID();

        LetterRecord delivered = new LetterRecord(
                letterId, villager, "Clara", owner, LetterKind.FRIENDLY_LETTER,
                "mcaconversations.letter.check_in.subject",
                "mcaconversations.letter.check_in.body",
                Map.of(), Optional.of("Oakhold"), Optional.empty(),
                2L, 1_000L, true, false, Optional.empty(), Optional.empty());
        life.putLetter(delivered);

        String realCardId = "letter:" + letterId;
        assertTrue(ReturnSummaryService.isDismissibleForPlayer(life, null, null, owner, realCardId),
                "owner may dismiss their own delivered letter");
        assertFalse(ReturnSummaryService.isDismissibleForPlayer(life, null, null, stranger, realCardId),
                "foreign player must not dismiss another player's letter");
        assertFalse(ReturnSummaryService.isDismissibleForPlayer(life, null, null, owner, "letter:" + UUID.randomUUID()),
                "spoofed unknown letter id must be rejected");
        assertFalse(ReturnSummaryService.isDismissibleForPlayer(life, null, null, owner, "invite:" + UUID.randomUUID()),
                "spoofed unknown invite id must be rejected");
    }

    @Test
    void mixinTargetPluginRejectsDriftedSignatureContract() {
        String mixinName = "dev.otectus.mcaconversations.mixin.client.TownsteadRpgDialogueScreenMixin";

        // Matching contract: villagerUUID + userInitiatedClose fields, closeByUser()V, single-arg <init>.
        byte[] valid = buildSyntheticClass(
                "com/example/FakeRpgScreen",
                List.of("villagerUUID", "userInitiatedClose"),
                List.of(new SyntheticMethod("<init>", "(Ljava/lang/Object;)V", false),
                        new SyntheticMethod("closeByUser", "()V", false)));
        assertTrue(MixinTargetPlugin.verifyMixinContract(mixinName, valid),
                "valid TownsteadRpgDialogueScreen contract must pass");

        // Missing @Shadow field userInitiatedClose.
        byte[] missingShadow = buildSyntheticClass(
                "com/example/FakeRpgScreen",
                List.of("villagerUUID"),
                List.of(new SyntheticMethod("<init>", "(Ljava/lang/Object;)V", false),
                        new SyntheticMethod("closeByUser", "()V", false)));
        assertFalse(MixinTargetPlugin.verifyMixinContract(mixinName, missingShadow),
                "missing @Shadow field must cause mixin contract verification to fail");

        // Reshaped constructor arity (2 args instead of 1).
        byte[] wrongArity = buildSyntheticClass(
                "com/example/FakeRpgScreen",
                List.of("villagerUUID", "userInitiatedClose"),
                List.of(new SyntheticMethod("<init>", "(Ljava/lang/Object;I)V", false),
                        new SyntheticMethod("closeByUser", "()V", false)));
        assertFalse(MixinTargetPlugin.verifyMixinContract(mixinName, wrongArity),
                "drifted constructor arity must cause mixin contract verification to fail");
    }

    @Test
    void mixinTargetPluginMatchesRealBreedableRelationshipGiftArities() {
        String mixinName = "dev.otectus.mcaconversations.mixin.BreedableRelationshipMixin";

        // Matches MCA's BreedableRelationship: giveGift(ServerPlayer, Memories)V and
        // acceptGift(ItemStack, GiftType, ServerPlayer, Memories)V.
        byte[] valid = buildSyntheticClass(
                "com/example/FakeBreedableRelationship",
                List.of(),
                List.of(new SyntheticMethod("giveGift", "(Ljava/lang/Object;Ljava/lang/Object;)V", false),
                        new SyntheticMethod("acceptGift",
                                "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V", false)));
        assertTrue(MixinTargetPlugin.verifyMixinContract(mixinName, valid),
                "real 2-arg giveGift and 4-arg acceptGift contract must pass");

        byte[] driftedGiveGift = buildSyntheticClass(
                "com/example/FakeBreedableRelationship",
                List.of(),
                List.of(new SyntheticMethod("giveGift", "(Ljava/lang/Object;Ljava/lang/Object;I)V", false),
                        new SyntheticMethod("acceptGift",
                                "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V", false)));
        assertFalse(MixinTargetPlugin.verifyMixinContract(mixinName, driftedGiveGift),
                "drifted 3-arg giveGift must be rejected");

        byte[] driftedAcceptGift = buildSyntheticClass(
                "com/example/FakeBreedableRelationship",
                List.of(),
                List.of(new SyntheticMethod("giveGift", "(Ljava/lang/Object;Ljava/lang/Object;)V", false),
                        new SyntheticMethod("acceptGift", "(Ljava/lang/Object;Ljava/lang/Object;)V", false)));
        assertFalse(MixinTargetPlugin.verifyMixinContract(mixinName, driftedAcceptGift),
                "drifted 2-arg acceptGift must be rejected");
    }

    private record SyntheticMethod(String name, String desc, boolean isStatic) {
    }

    private static byte[] buildSyntheticClass(
            String internalName, List<String> fields, List<SyntheticMethod> methods) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        for (String f : fields) {
            cw.visitField(Opcodes.ACC_PRIVATE, f, "Ljava/lang/Object;", null, null).visitEnd();
        }
        for (SyntheticMethod m : methods) {
            int access = Opcodes.ACC_PUBLIC | (m.isStatic() ? Opcodes.ACC_STATIC : 0);
            cw.visitMethod(access, m.name(), m.desc(), null, null).visitEnd();
        }
        cw.visitEnd();
        return cw.toByteArray();
    }

    @Test
    void episodeTemplateSlotOptionsExistInAllShippedBaseLocales() throws IOException {
        Path resources = TestPaths.of("src/main/resources");
        Map<String, JsonObject> locales = Map.of(
                "en_us", JsonParser.parseString(Files.readString(resources.resolve("assets/mcaconversations/lang/en_us.json"))).getAsJsonObject(),
                "pt_br", JsonParser.parseString(Files.readString(resources.resolve("assets/mcaconversations/lang/pt_br.json"))).getAsJsonObject(),
                "pt_pt", JsonParser.parseString(Files.readString(resources.resolve("assets/mcaconversations/lang/pt_pt.json"))).getAsJsonObject());

        Path templateDir = resources.resolve("data/mcaconversations/episode_templates");
        List<String> missing = new ArrayList<>();
        try (Stream<Path> files = Files.list(templateDir)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                if (!root.has("slot_options") || !root.get("slot_options").isJsonObject()) {
                    continue;
                }
                for (Map.Entry<String, JsonElement> slot : root.getAsJsonObject("slot_options").entrySet()) {
                    if (!slot.getValue().isJsonArray()) continue;
                    for (JsonElement keyEl : slot.getValue().getAsJsonArray()) {
                        String key = keyEl.getAsString();
                        for (Map.Entry<String, JsonObject> loc : locales.entrySet()) {
                            if (!loc.getValue().has(key)) {
                                missing.add(file.getFileName() + " [" + loc.getKey() + "] missing " + key);
                            }
                        }
                    }
                }
            }
        }
        assertTrue(missing.isEmpty(), "Missing episode_templates slot_options lang keys:\n" + String.join("\n", missing));
    }

    @Test
    void contextQueryParsesPreRegisteredEcosystemCustomKeys() {
        for (String field : List.of(
                "mcaconversations:eco_quests_eligible",
                "mcaconversations:eco_runic_race",
                "mcaconversations:eco_warfare_status",
                "mcaconversations:eco_council_debate")) {
            JsonObject q = new JsonObject();
            q.addProperty("field", field);
            ContextQuery parsed = ContextQuery.fromJson(q);
            assertTrue(parsed.isValid(), "Pre-registered ecosystem context key must parse cleanly: " + field);
            assertEquals(field, parsed.field().id());
        }
    }

    @Test
    void relationshipV2ConditionsFailClosedOnMalformedInputs() {
        assertThrows(IllegalArgumentException.class,
                () -> RelationshipService.DimensionCondition.fromJson(new JsonObject()),
                "empty conversations_relationship_v2 must fail closed");
        assertThrows(IllegalArgumentException.class,
                () -> RelationshipService.DimensionCondition.fromJson(
                        JsonParser.parseString("{\"min\":{\"bogus_dim\":0.5}}")),
                "unknown dimension in conversations_relationship_v2 must fail closed");
        assertThrows(IllegalArgumentException.class,
                () -> RelationshipService.RoleCondition.fromJson(new JsonObject()),
                "empty conversations_role_v2 must fail closed");
        assertThrows(IllegalArgumentException.class,
                () -> RelationshipService.RoleCondition.fromJson(
                        JsonParser.parseString("{\"any_of\":[\"not_a_real_role\"]}")),
                "unknown role in conversations_role_v2 must fail closed");
    }

    @Test
    void relationshipSyncDemotesOnNegativeHeartsAndPreservesUnloadedRoles() {
        RelationshipRecord rec = new RelationshipRecord();
        rec.set(RelationshipDimension.FAMILIARITY, 0.50F);
        rec.set(RelationshipDimension.AFFECTION, 0.40F);
        RelationshipService.syncAuthoritativeRoles(rec, 60, true, false, true, false, false);
        assertTrue(rec.hasRole(RelationshipRole.FRIEND));
        assertEquals(CourtshipStage.ENGAGED, rec.courtshipStage());

        // Unloaded entity check (heartsAuthoritative=false, mcaHearts=0) must preserve FRIEND.
        RelationshipService.syncAuthoritativeRoles(rec, 0, false, false, true, false, false);
        assertTrue(rec.hasRole(RelationshipRole.FRIEND), "unloaded check must not strip heart-earned FRIEND");

        // Authoritative hostility (-60 hearts) and broken engagement must demote FRIEND -> ADVERSARY and clear ENGAGED.
        RelationshipService.syncAuthoritativeRoles(rec, -60, true, false, false, false, false);
        assertTrue(rec.hasRole(RelationshipRole.ADVERSARY), "-60 hearts must assign ADVERSARY");
        assertFalse(rec.hasRole(RelationshipRole.FRIEND), "-60 hearts must demote FRIEND");
        assertNotEquals(CourtshipStage.ENGAGED, rec.courtshipStage(), "stale ENGAGED stage must reset when no longer engaged");
    }

    @Test
    void personalityVectorSeparatesPeacefulGloomySensitiveGreedySerious() {
        long seed = 424242L;
        PersonalityVector peaceful = PersonalityVector.derive("peaceful", seed, null);
        PersonalityVector neutral = PersonalityVector.derive("unknown_baseline", seed, null);
        PersonalityVector gloomy = PersonalityVector.derive("gloomy", seed, null);
        PersonalityVector sensitive = PersonalityVector.derive("sensitive", seed, null);
        PersonalityVector greedy = PersonalityVector.derive("greedy", seed, null);
        PersonalityVector serious = PersonalityVector.derive("serious", seed, null);

        assertTrue(peaceful.get(PersonalityDimension.PATIENCE) > neutral.get(PersonalityDimension.PATIENCE),
                "peaceful must have distinct elevated patience baseline");
        assertNotEquals(gloomy.asMap(), sensitive.asMap(), "gloomy and sensitive must not share an identical baseline");
        assertNotEquals(greedy.asMap(), serious.asMap(), "greedy and serious must not share an identical baseline");
    }

    @Test
    void interiorityProfileCustomVoiceFamilyAndVectorModulateRuntime() {
        ConversationContentBundle previous = ContentReloadCoordinator.committed();
        try {
            JsonObject json = JsonParser.parseString(
                    "{\"voice_family\":\"quiet\",\"personality_vector\":{\"formality\":0.45,\"suspicion\":0.40}}")
                    .getAsJsonObject();
            InteriorityProfile profile = InteriorityProfile.fromJson("pack:stoic_scholar", json);
            Interiority.setProfilesForTesting(Map.of("pack:stoic_scholar", profile));

            assertEquals(VoiceFamily.QUIET, VoiceFamily.of("pack:stoic_scholar"),
                    "custom interiority profile voice_family must override default VoiceFamily");
            PersonalityVector custom = PersonalityVector.derive("pack:stoic_scholar", 777L, null);
            PersonalityVector plain = PersonalityVector.derive("pack:unauthored_peer", 777L, null);
            assertTrue(custom.get(PersonalityDimension.FORMALITY) > plain.get(PersonalityDimension.FORMALITY) + 0.30F,
                    "custom interiority personality_vector must modulate PersonalityVector.derive");
        } finally {
            ContentReloadCoordinator.setCommittedForTesting(previous);
        }
    }

    @Test
    void topicEntryParsesHubDomainAndSubGateAndConversationGuardOwnsCustomQuestions() {
        ConversationContentBundle previous = ContentReloadCoordinator.committed();
        try {
            JsonObject json = JsonParser.parseString(
                    "{\"entry\":{\"question\":\"pack.custom_hub\",\"answer\":\"pack.custom_open\"},"
                            + "\"depth\":\"quick\",\"return_question\":\"main\","
                            + "\"ages\":[\"adult\"],\"required_stance_families\":[\"exit\"],"
                            + "\"hub_domain\":\"work\",\"sub_gate\":\"heartstead:dating\"}")
                    .getAsJsonObject();
            TopicEntry entry = TopicEntry.fromJson("pack_custom_topic", json);
            assertEquals(Optional.of(HubDomain.WORK), entry.hubDomain());
            assertEquals(Optional.of("heartstead:dating"), entry.subGate());

            ConversationCatalogLoader.setActiveForTesting(ConversationCatalog.build(List.of(entry)));
            assertEquals(Optional.of(HubDomain.WORK), HubDomain.ofTopic("pack_custom_topic"));
            assertTrue(ConversationGuard.isOurQuestion("pack.custom_hub"),
                    "custom catalog entry question must be guarded by ConversationGuard");
            assertFalse(ConversationGuard.isOurQuestion("main"),
                    "native MCA 'main' question must never be captured by ConversationGuard even when referenced as return_question");
        } finally {
            ContentReloadCoordinator.setCommittedForTesting(previous);
        }
    }

    @Test
    void socialDialogueRunnerAdvancesCompletesAndRejectsStaleOrForgedChoices() {
        SocialDialogueCatalog.ResponseSpec toSecond = new SocialDialogueCatalog.ResponseSpec(
                "continue", "label.continue", "warm", "second", Map.of(), Optional.empty(), Optional.empty(), false);
        SocialDialogueCatalog.ResponseSpec finish = new SocialDialogueCatalog.ResponseSpec(
                "done", "label.done", "warm", "", Map.of(), Optional.empty(), Optional.empty(), true);
        SocialDialogueCatalog.NodeSpec firstNode = new SocialDialogueCatalog.NodeSpec(
                "entry", "phrase.entry", List.of(toSecond), List.of());
        SocialDialogueCatalog.NodeSpec secondNode = new SocialDialogueCatalog.NodeSpec(
                "second", "phrase.second", List.of(finish), List.of());
        SocialDialogueCatalog.TopicEntry topic = new SocialDialogueCatalog.TopicEntry(
                "test_two_step", "work", 1, 10, 2, SocialDialogueCatalog.PredicateSpec.ALWAYS,
                "entry", Map.of("entry", firstNode, "second", secondNode));

        SocialDialogueRunner.ActiveSession session1 = new SocialDialogueRunner.ActiveSession(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 10, null,
                topic.id(), "entry", List.of(), 1, Set.of("continue"), "Ada", "badge", 100L);

        assertEquals(SocialDialogueRunner.StepStatus.REJECTED_STALE,
                SocialDialogueRunner.stepPure(session1, 0, "continue", topic).status(),
                "stale revision must be rejected");
        assertEquals(SocialDialogueRunner.StepStatus.REJECTED_FORGED,
                SocialDialogueRunner.stepPure(session1, 1, "forged_choice", topic).status(),
                "unoffered choice must be rejected");

        SocialDialogueRunner.StepOutcome step1 = SocialDialogueRunner.stepPure(session1, 1, "continue", topic);
        assertEquals(SocialDialogueRunner.StepStatus.NEXT_NODE, step1.status());
        assertEquals("second", step1.nextNodeId());

        SocialDialogueRunner.ActiveSession session2 = new SocialDialogueRunner.ActiveSession(
                session1.sessionId(), session1.playerId(), session1.villagerId(), 10, null,
                topic.id(), "second", List.of("entry"), 2, Set.of("done"), "Ada", "badge", 100L);
        SocialDialogueRunner.StepOutcome step2 = SocialDialogueRunner.stepPure(session2, 2, "done", topic);
        assertEquals(SocialDialogueRunner.StepStatus.COMPLETED, step2.status());
    }

    @Test
    void audienceTextSanitizerEmitsTranslatableFallbackForCompanionNamespaces() {
        for (String raw : List.of(
                "Notice — mcareputation.standing.tier.trusted",
                "Order — mcaquests.contract.expired",
                "Warning — mcacrime.bounty.unpaid_fine",
                "Note — pueblovivo.activity.dinner_ready")) {
            Component comp = AudienceTextSanitizer.toServerComponent(raw);
            boolean hasTranslatable = comp.getContents() instanceof TranslatableContents
                    || comp.getSiblings().stream().anyMatch(s -> s.getContents() instanceof TranslatableContents);
            assertTrue(hasTranslatable, "embedded companion key must emit a TranslatableContents component: " + raw);
            String rendered = comp.getString();
            assertFalse(AudienceTextSanitizer.containsTranslationKey(rendered),
                    "fallback text must not leak raw translation key: " + rendered);
        }
    }
}
