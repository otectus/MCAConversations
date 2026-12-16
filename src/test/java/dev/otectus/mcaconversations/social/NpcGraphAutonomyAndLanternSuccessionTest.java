package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.api.v1.model.NpcBondBaseline;
import dev.otectus.mcaconversations.api.v1.model.SubjectStanceConflict;
import dev.otectus.mcaconversations.social.ambition.AmbitionKind;
import dev.otectus.mcaconversations.social.ambition.AmbitionManager;
import dev.otectus.mcaconversations.social.ambition.AmbitionRecord;
import dev.otectus.mcaconversations.social.ambition.AmbitionSavedData;
import dev.otectus.mcaconversations.social.group.GroupConversationManager;
import dev.otectus.mcaconversations.social.institution.SiteInstitutionSavedData;
import dev.otectus.mcaconversations.social.institution.SiteInstitutionSocialRecord;
import dev.otectus.mcaconversations.social.institution.SuccessionService;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemoryService;
import dev.otectus.mcaconversations.social.network.NpcRelationEdge;
import dev.otectus.mcaconversations.social.network.SocialNetworkSavedData;
import dev.otectus.mcaconversations.social.relationship.FavorLedger;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipRecord;
import dev.otectus.mcaconversations.social.relationship.RelationshipRole;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import dev.otectus.mcaconversations.social.relationship.SocialIntroductionRecord;
import dev.otectus.mcaconversations.social.relationship.SocialIntroductionService;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class NpcGraphAutonomyAndLanternSuccessionTest {

    @Test
    void losslessV1EdgePromotionAndSubjectScopedDebateVsWarmFriend() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        CompoundTag v1 = new CompoundTag();
        v1.putUUID("a", a);
        v1.putUUID("b", b);
        v1.putFloat("fam", 0.72F);
        v1.putFloat("trust", 0.55F);
        v1.putFloat("resp", 0.60F);
        v1.putFloat("riv", 0.05F);
        v1.putFloat("grat", 0.40F);
        v1.putLong("day", 12L);

        NpcRelationEdge promoted = NpcRelationEdge.load(v1);
        assertNotNull(promoted);
        assertEquals(NpcBondBaseline.WARM_FRIEND, promoted.baselineTone());
        assertEquals(0, promoted.epistemicTrust());

        ResourceLocation roadTolls = ResourceLocation.tryBuild("mcaconversations", "road_tolls");
        promoted.addOrUpdateConflict(new SubjectStanceConflict(
                roadTolls, "pro_toll_maintenance", "anti_toll_burden", 65, 14L, false));
        promoted.setEpistemicTrust(75);

        CompoundTag roundTrip = promoted.save();
        NpcRelationEdge reloaded = NpcRelationEdge.load(roundTrip);
        assertNotNull(reloaded);
        assertEquals(75, reloaded.epistemicTrust());
        assertEquals(NpcBondBaseline.WARM_FRIEND, reloaded.baselineTone());
        assertEquals("warm_friend", reloaded.resolveToneForSubject(Optional.empty()));
        assertEquals("subject_debate:road_tolls", reloaded.resolveToneForSubject(Optional.of(roadTolls)));

        SocialNetworkSavedData network = SocialNetworkSavedData.createEmptyForTest();
        NpcRelationEdge stored = network.getOrCreateEdge(a, b, 14L);
        stored.setBaselineTone(NpcBondBaseline.WARM_FRIEND);
        stored.addOrUpdateConflict(new SubjectStanceConflict(
                roadTolls, "pro_toll_maintenance", "anti_toll_burden", 60, 14L, false));
        GroupConversationManager.GroupSession group = GroupConversationManager.create(a, UUID.randomUUID(), false, 1000L);
        try {
            assertTrue(GroupConversationManager.joinNpc(group.sessionId(), b));
            var ordinary = GroupConversationManager.recordTurnPure(
                    network, group.sessionId(), a, Optional.of(b), Optional.empty(), "chat.hearth", 1010L, 14L);
            assertTrue(ordinary.isPresent());
            assertEquals("warm_friend", ordinary.get().toneTag());

            var debate = GroupConversationManager.recordTurnPure(
                    network, group.sessionId(), a, Optional.of(b), Optional.of(roadTolls), "chat.tolls", 1020L, 14L);
            assertTrue(debate.isPresent());
            assertEquals("subject_debate:road_tolls", debate.get().toneTag());
        } finally {
            GroupConversationManager.close(group.sessionId());
        }
    }

    @Test
    void mediationMealResolvesAndSoftensDisagreementsCleanly() {
        SocialNetworkSavedData network = SocialNetworkSavedData.createEmptyForTest();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        ResourceLocation waterRights = ResourceLocation.tryBuild("mcaconversations", "water_rights");
        NpcRelationEdge edge = network.getOrCreateEdge(a, b, 20L);
        edge.addOrUpdateConflict(new SubjectStanceConflict(
                waterRights, "upstream_sluice", "mill_wheel_priority", 70, 20L, false));

        GroupConversationManager.GroupSession meal = GroupConversationManager.startMediationMeal(
                a, b, player, waterRights, 24000L);
        try {
            var softened = GroupConversationManager.resolveMediationMealPure(
                    network, meal.sessionId(), a, b, waterRights, false, true, 21L);
            assertEquals(GroupConversationManager.MediationResolution.GIVEN_SPACE_SOFTENED, softened);
            assertEquals(45, edge.activeConflictFor(waterRights).orElseThrow().frictionIntensity());

            var settled = GroupConversationManager.resolveMediationMealPure(
                    network, meal.sessionId(), a, b, waterRights, true, false, 22L);
            assertEquals(GroupConversationManager.MediationResolution.COMPROMISE_REACHED, settled);
            assertTrue(edge.activeConflictFor(waterRights).isEmpty());
            assertEquals("polite_neutral", edge.resolveToneForSubject(Optional.of(waterRights)));
        } finally {
            GroupConversationManager.close(meal.sessionId());
        }
    }

    @Test
    void eventDrivenAmbitionsAndCommitmentConflictRefusals() {
        AmbitionSavedData ambitions = AmbitionSavedData.createEmptyForTest();
        UUID tamsin = UUID.randomUUID();
        ambitions.put(tamsin, new AmbitionRecord(
                AmbitionKind.TRAVEL_SETTLEMENT, AmbitionRecord.Stage.ASPIRING, 5L, 5L, Optional.empty())
                .withCommitment("seasonal_carrier_with_ivo", 6L));

        Optional<AmbitionRecord> progressed = AmbitionManager.evaluateAutonomousStep(
                ambitions, tamsin, true, "packing_winter_wagons", 7L);
        assertTrue(progressed.isPresent());
        assertEquals(AmbitionRecord.Stage.PURSUING, progressed.get().stage());
        assertTrue(progressed.get().activeCommitments().contains("seasonal_carrier_with_ivo"));

        AmbitionManager.CommitmentConflictResult conflict = AmbitionManager.checkCommitmentConflict(
                progressed.get(), "inn_lease_cinderbank");
        assertTrue(conflict.refused());
        assertEquals(Optional.of("seasonal_carrier_with_ivo"), conflict.conflictingCommitment());
        assertEquals("mcaconversations.ambition.decline_conflict", conflict.politeDeclineKey());

        AmbitionManager.CommitmentConflictResult noConflict = AmbitionManager.checkCommitmentConflict(
                progressed.get(), "repair_wagon_axle");
        assertFalse(noConflict.refused());
    }

    @Test
    void socialIntroductionBypassesStrangerGateAndWeightsBySponsorEdge() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        SocialNetworkSavedData network = SocialNetworkSavedData.createEmptyForTest();
        RelationshipSavedData relationships = RelationshipSavedData.createEmptyForTest();

        UUID player = UUID.randomUUID();
        UUID sponsorWarm = UUID.randomUUID();
        UUID targetSmith = UUID.randomUUID();
        UUID rivalSponsor = UUID.randomUUID();
        UUID scholarTarget = UUID.randomUUID();

        NpcRelationEdge warmEdge = network.getOrCreateEdge(sponsorWarm, targetSmith, 10L);
        warmEdge.setBaselineTone(NpcBondBaseline.WARM_FRIEND);
        warmEdge.setEpistemicTrust(60);

        NpcRelationEdge rivalEdge = network.getOrCreateEdge(rivalSponsor, scholarTarget, 10L);
        rivalEdge.setBaselineTone(NpcBondBaseline.TENSE_RIVAL);
        rivalEdge.setEpistemicTrust(0);

        Optional<SocialIntroductionRecord> intro1 = SocialIntroductionService.issueIntroduction(
                life, player, sponsorWarm, targetSmith.toString(), Optional.of("cinderbank"),
                "letter_of_craft_vouch", 10L);
        assertTrue(intro1.isPresent());
        assertFalse(SocialIntroductionService.redeemIntroduction(
                life, network, relationships, player, targetSmith, "blacksmith", Optional.empty(), 11L).redeemed());
        assertFalse(SocialIntroductionService.redeemIntroduction(
                life, network, relationships, player, targetSmith, "blacksmith", Optional.of("elsewhere"), 11L).redeemed());

        var res1 = SocialIntroductionService.redeemIntroduction(
                life, network, relationships, player, targetSmith, "blacksmith", Optional.of("cinderbank"), 11L);
        assertTrue(res1.redeemed());
        assertTrue(res1.bypassesStrangerGate());
        assertEquals(0.24F, res1.openingTrustBonus(), 0.001F);

        RelationshipRecord rel = relationships.peek(targetSmith, player).orElseThrow();
        assertFalse(rel.hasRole(RelationshipRole.STRANGER));
        assertTrue(rel.hasRole(RelationshipRole.ACQUAINTANCE));

        // Re-redeeming same consumed intro fails
        assertFalse(SocialIntroductionService.redeemIntroduction(
                life, network, relationships, player, targetSmith, "blacksmith", Optional.of("cinderbank"), 12L).redeemed());

        // Rival sponsor confers smaller opening bonus than warm friend sponsor
        SocialIntroductionService.issueIntroduction(
                life, player, rivalSponsor, "librarian", Optional.empty(), "fellowship_note", 12L);
        var res2 = SocialIntroductionService.redeemIntroduction(
                life, network, relationships, player, scholarTarget, "librarian", Optional.empty(), 13L);
        assertTrue(res2.redeemed());
        assertTrue(res2.openingTrustBonus() < res1.openingTrustBonus());
    }

    @Test
    void favorLedgerIsBoundedAndRoundTripsOnRelationshipRecord() {
        RelationshipSavedData data = RelationshipSavedData.createEmptyForTest();
        UUID npc = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        RelationshipRecord rec = data.getOrCreate(npc, player);

        rec.favorLedger().recordFavorEarned("covered_lantern_shift", 2, 10L);
        assertEquals(2, rec.favorLedger().favorBalance());
        assertTrue(rec.favorLedger().canRedeemForGuarantorOrService());
        rec.favorLedger().recordFavorEarned("spare_coat_loaned", 5, 11L);
        assertEquals(FavorLedger.MAX_BALANCE, rec.favorLedger().favorBalance());

        assertTrue(rec.favorLedger().redeemOrReciprocate("guarantor_voucher", 2, 12L));
        assertEquals(1, rec.favorLedger().favorBalance());

        CompoundTag saved = rec.save();
        RelationshipRecord reloaded = RelationshipRecord.load(saved);
        assertEquals(1, reloaded.favorLedger().favorBalance());
        assertEquals(Optional.of("guarantor_voucher"), reloaded.favorLedger().lastFavorContextKey());
        assertEquals(12L, reloaded.favorLedger().lastFavorDay());
    }

    @Test
    void lastShiftAtTheLanternAllThreeOutcomesPreserveIsolation() {
        ResourceLocation src = ResourceLocation.tryBuild("mcaconversations", "test");
        for (SuccessionService.LanternSuccessionOutcome outcome : SuccessionService.LanternSuccessionOutcome.values()) {
            SiteInstitutionSavedData sites = SiteInstitutionSavedData.createEmptyForTest();
            RelationshipSavedData relationships = RelationshipSavedData.createEmptyForTest();
            SocialMemorySavedData memories = SocialMemorySavedData.createEmptyForTest();
            AmbitionSavedData ambitions = AmbitionSavedData.createEmptyForTest();

            UUID nell = UUID.randomUUID();
            UUID tamsin = UUID.randomUUID();
            UUID maren = UUID.randomUUID();
            UUID regularPlayer = UUID.randomUUID();
            String siteId = "cinderbank:lantern_inn";

            // Regular has deep personal history with Nell, NEVER met successor yet
            RelationshipRecord nellRel = relationships.getOrCreate(nell, regularPlayer);
            nellRel.add(RelationshipDimension.TRUST, 0.85F);
            nellRel.addRole(RelationshipRole.CLOSE_FRIEND);
            SocialMemoryService.recordTurningPoint(
                    memories, nell, regularPlayer, Optional.empty(), Optional.empty(),
                    5L, MemoryCategory.MEANINGFUL_CONVERSATION, "hearth_secret_with_nell",
                    "kept_lantern_books_private", src, 0.9F, false);

            sites.putSite(new SiteInstitutionSocialRecord(
                    siteId, Optional.of("cinderbank"), "inn", Optional.of(nell), Optional.of(tamsin),
                    List.of(), "nell_rye_loaf_stew", Set.of(regularPlayer), java.util.Map.of(),
                    Set.of("cinderbank_daily_bread_supply"), SiteInstitutionSocialRecord.SCHEMA_VERSION));

            SiteInstitutionSocialRecord updated = SuccessionService.applyLanternOutcome(
                    sites, relationships, memories, ambitions, siteId,
                    nell, tamsin, maren, outcome, 30L);

            UUID expectedSuccessor = outcome == SuccessionService.LanternSuccessionOutcome.TAMSIN_ACCEPTS_LEASE
                    ? tamsin : maren;
            assertEquals(Optional.of(expectedSuccessor), updated.activeProprietorUuid());
            assertTrue(updated.formerProprietors().contains(nell));
            assertEquals(AmbitionRecord.Stage.WORLD_CONFIRMED_REALIZED,
                    ambitions.peek(nell).orElseThrow().stage());

            // Successor does NOT inherit Nell's personal friendship or private memories (II-04 / T04)
            assertTrue(relationships.peek(expectedSuccessor, regularPlayer).isEmpty(),
                    "Successor must never inherit prior proprietor private friendship for " + outcome);
            assertTrue(memories.rawMemories(expectedSuccessor).stream()
                            .noneMatch(m -> m.topicOrTag().contains("hearth_secret_with_nell")),
                    "Successor must never copy retired proprietor's private memories");

            // Retired Nell keeps her private bond & records retirement turning point
            assertTrue(relationships.peek(nell, regularPlayer).orElseThrow().hasRole(RelationshipRole.CLOSE_FRIEND));
            assertTrue(memories.rawMemories(nell).stream()
                    .anyMatch(m -> m.topicOrTag().contains("retired_from_" + siteId)));

            // Counter greeting recognizes regular from Nell's handover ledger while staying honest about being strangers
            SuccessionService.SuccessorGreetingResult greeting = SuccessionService.resolveCounterGreeting(
                    updated, relationships, regularPlayer);
            assertEquals("mcaconversations.social20.lantern.counter.handover_regular", greeting.greetingKey());
            assertTrue(greeting.citedHandoverLetter());
            assertTrue(greeting.strangerToPlayer());

            // Outcome-specific menu & commitments
            switch (outcome) {
                case TAMSIN_ACCEPTS_LEASE -> assertEquals("tamsin_spiced_cider_supper", updated.signatureMenuVariant());
                case TAMSIN_SEASONAL_CARRIER_WITH_IVO -> {
                    assertEquals("caravan_rye_potage", updated.signatureMenuVariant());
                    assertTrue(ambitions.peek(tamsin).orElseThrow().activeCommitments().contains("seasonal_carrier_with_ivo"));
                }
                case TAMSIN_DECLINES_REGULAR_RECOMMENDS_TENANT -> {
                    assertEquals("barley_herb_roast", updated.signatureMenuVariant());
                    assertTrue(ambitions.peek(tamsin).orElseThrow().activeCommitments().contains("exclusive:declined_inn_lease"));
                }
            }
        }
    }
}
