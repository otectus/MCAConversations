package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.api.v1.model.AudienceStandingView;
import dev.otectus.mcaconversations.api.v1.model.StandingAudience;
import dev.otectus.mcaconversations.compat.ecosystem.CrimeJusticeBridge;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipRecord;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import dev.otectus.mcaconversations.social.standing.GuarantorVouchInteraction;
import dev.otectus.mcaconversations.social.standing.SixAudienceStandingResolver;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class SixAudienceStandingAndJusticeTest {

    @Test
    void sixAudiencesStayIndependentAndPreservePrivateInterpersonalTrust() {
        RelationshipRecord closeFriend = new RelationshipRecord();
        closeFriend.add(RelationshipDimension.TRUST, 0.80F);

        Map<StandingAudience, AudienceStandingView> overrides = new EnumMap<>(StandingAudience.class);
        overrides.put(StandingAudience.GUILD_CRAFTERS, new AudienceStandingView(
                StandingAudience.GUILD_CRAFTERS, "esteemed", 68, false, Optional.of("guild.masterwork_supply")));
        overrides.put(StandingAudience.MERCHANT_EXCHANGE, new AudienceStandingView(
                StandingAudience.MERCHANT_EXCHANGE, "trusted_partner", 42, false, Optional.empty()));
        overrides.put(StandingAudience.SETTLEMENT_COMMONS, new AudienceStandingView(
                StandingAudience.SETTLEMENT_COMMONS, "controversial", -15, false, Optional.of("debate.tolls")));

        Map<StandingAudience, AudienceStandingView> resolved = SixAudienceStandingResolver.resolvePure(
                overrides, closeFriend, "wanted_minor", 4L);

        assertEquals(6, resolved.size());
        assertEquals("esteemed", resolved.get(StandingAudience.GUILD_CRAFTERS).standingBandKey());
        assertEquals("trusted_partner", resolved.get(StandingAudience.MERCHANT_EXCHANGE).standingBandKey());
        assertEquals("controversial", resolved.get(StandingAudience.SETTLEMENT_COMMONS).standingBandKey());
        assertEquals("wanted_minor", resolved.get(StandingAudience.GUARD_JUSTICE).standingBandKey());
        assertEquals(-40, resolved.get(StandingAudience.GUARD_JUSTICE).numericScore());
        assertEquals("neutral", resolved.get(StandingAudience.FAITH_TRADITION).standingBandKey());

        // Confidential personal trust remains separated even on flagged public/legal audiences (T06)
        assertTrue(resolved.get(StandingAudience.GUARD_JUSTICE).confidentialPersonalTrustSeparated());
        assertTrue(resolved.get(StandingAudience.SETTLEMENT_COMMONS).confidentialPersonalTrustSeparated());
    }

    @Test
    void guarantorVouchConsumesFavorOrTrustAndPenalizesDefault() {
        RelationshipSavedData data = RelationshipSavedData.createEmptyForTest();
        UUID npc = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();

        // Stranger rejected
        assertFalse(GuarantorVouchInteraction.requestGuarantorVouch(data, npc, stranger, "booth_lease", 5L).approved());

        // Favor reciprocity allows guarantor vouch and consumes 1 favor
        RelationshipRecord rel = data.getOrCreate(npc, player);
        rel.favorLedger().recordFavorEarned("covered_shift", 1, 5L);
        var approved = GuarantorVouchInteraction.requestGuarantorVouch(data, npc, player, "booth_lease", 6L);
        assertTrue(approved.approved());
        assertTrue(approved.redeemedFavor());
        assertEquals(0, rel.favorLedger().favorBalance());

        // Defaulting damages personal trust and reliability
        float trustBefore = rel.get(RelationshipDimension.TRUST);
        GuarantorVouchInteraction.recordDefaultOnVouch(data, npc, player, 10L);
        assertTrue(rel.get(RelationshipDimension.TRUST) < trustBefore);
        assertTrue(rel.get(RelationshipDimension.RELIABILITY) < 0.5F);
    }

    @Test
    void crimeJusticeBridgeRefusesUnverifiedAccusationsAndNeverClearsWantedState() {
        var refused = CrimeJusticeBridge.assessWitnessKnowledgePure(
                true, false, Optional.of("clear"), 0L, true);
        assertTrue(refused.refusedUnverifiedAccusation());
        assertFalse(refused.witnessHasDirectKnowledge());
        assertFalse(refused.officialRecordCleared());

        var witnessedWithRestitution = CrimeJusticeBridge.assessWitnessKnowledgePure(
                true, true, Optional.of("warrant_petty"), 3L, true);
        assertFalse(witnessedWithRestitution.refusedUnverifiedAccusation());
        assertTrue(witnessedWithRestitution.witnessHasDirectKnowledge());
        assertTrue(witnessedWithRestitution.eligibleForRestitutionDialogue());
        assertFalse(witnessedWithRestitution.officialRecordCleared(), "Bridge must never clear wanted records");
    }

    @Test
    void standaloneMcaSignalsProduceNonNeutralStandingAcrossAllSixAudiencesWithoutSpi() {
        RelationshipRecord trusted = new RelationshipRecord();
        trusted.add(RelationshipDimension.TRUST, 0.70F);

        var signals = new SixAudienceStandingResolver.DefaultStandingSignals(
                java.util.OptionalInt.of(48),
                java.util.OptionalInt.empty(),
                8, 62,
                3, 66,
                2, 74,
                2, 55,
                2, 58,
                1, 45,
                1,
                false);

        Map<StandingAudience, AudienceStandingView> resolved = SixAudienceStandingResolver.resolveWithSignalsPure(
                Map.of(), trusted, "", 0L, signals);

        assertEquals(6, resolved.size());
        for (StandingAudience audience : StandingAudience.values()) {
            AudienceStandingView view = resolved.get(audience);
            assertNotNull(view);
            assertNotEquals("neutral", view.standingBandKey(),
                    "Standalone signals must move " + audience + " away from hardcoded neutral");
            assertTrue(view.numericScore() > 0, "Expected positive score for " + audience);
            assertTrue(view.primaryReasonKey().isPresent(), "Expected reason key for " + audience);
        }
    }

    @Test
    void cleanCrimeBandsNeverEmitFalseActiveWarrantWhileOutlawFlagsGuardOnly() {
        RelationshipRecord trusted = new RelationshipRecord();
        trusted.add(RelationshipDimension.TRUST, 0.75F);
        var signals = new SixAudienceStandingResolver.DefaultStandingSignals(
                java.util.OptionalInt.of(25), java.util.OptionalInt.empty(),
                4, 50, 1, 50, 1, 50, 1, 50, 1, 50, 0, 0, 0, false);

        for (String cleanBand : new String[]{"", "clear", "neutral", "lawful", "none", "citizen"}) {
            Map<StandingAudience, AudienceStandingView> res = SixAudienceStandingResolver.resolveWithSignalsPure(
                    Map.of(), trusted, cleanBand, 0L, signals);
            AudienceStandingView guard = res.get(StandingAudience.GUARD_JUSTICE);
            assertNotEquals("mcaconversations.standing.guard.active_warrant", guard.primaryReasonKey().orElse(""),
                    "Clean band '" + cleanBand + "' with 0 heat must never emit active_warrant");
            assertTrue(guard.numericScore() >= 0,
                    "Clean band '" + cleanBand + "' with 0 heat must not force negative guard standing");
        }

        Map<StandingAudience, AudienceStandingView> outlaw = SixAudienceStandingResolver.resolveWithSignalsPure(
                Map.of(), trusted, "outlaw", 0L, signals);
        AudienceStandingView outlawGuard = outlaw.get(StandingAudience.GUARD_JUSTICE);
        assertEquals("outlaw", outlawGuard.standingBandKey());
        assertEquals("mcaconversations.standing.guard.active_warrant", outlawGuard.primaryReasonKey().orElse(""));
        assertTrue(outlawGuard.numericScore() < 0);
        assertTrue(outlawGuard.confidentialPersonalTrustSeparated(),
                "Legal heat must keep private interpersonal trust separated (T06)");
    }

    @Test
    void activeStandingHidesAudiencesWhoseOptionalCompanionModsAreAbsent() {
        RelationshipRecord trusted = new RelationshipRecord();
        trusted.add(RelationshipDimension.TRUST, 0.70F);
        var signals = new SixAudienceStandingResolver.DefaultStandingSignals(
                java.util.OptionalInt.of(40), java.util.OptionalInt.empty(),
                5, 55, 2, 60, 2, 65, 1, 50, 1, 50, 1, 50, 1, false);

        // Standalone MCA Reborn + MCA: Conversations: only Settlement Commons is active.
        Map<StandingAudience, AudienceStandingView> standalone = SixAudienceStandingResolver.resolveActivePure(
                Map.of(), trusted, "", 0L, signals, SixAudienceStandingResolver.AudienceAvailability.STANDALONE);
        assertEquals(java.util.Set.of(StandingAudience.SETTLEMENT_COMMONS), standalone.keySet(),
                "Absent optional mods must not emit Watch, Civic Council, Guild, Merchant, or Tradition standing");

        // Crime + Kingdoms installed -> only Commons + Guard + Civic Council appear.
        var crimeAndKingdoms = new SixAudienceStandingResolver.AudienceAvailability(true, true, false, false, false);
        Map<StandingAudience, AudienceStandingView> partial = SixAudienceStandingResolver.resolveActivePure(
                Map.of(), trusted, "lawful", 0L, signals, crimeAndKingdoms);
        assertEquals(java.util.Set.of(
                StandingAudience.SETTLEMENT_COMMONS,
                StandingAudience.GUARD_JUSTICE,
                StandingAudience.CIVIC_COUNCIL), partial.keySet());

        // External AudienceStandingSpi override promotes its audience even without static mod flag.
        Map<StandingAudience, AudienceStandingView> withSpi = SixAudienceStandingResolver.resolveActivePure(
                Map.of(StandingAudience.GUILD_CRAFTERS, new AudienceStandingView(
                        StandingAudience.GUILD_CRAFTERS, "esteemed", 72, false, Optional.of("guild.override"))),
                trusted, "", 0L, signals, SixAudienceStandingResolver.AudienceAvailability.STANDALONE);
        assertEquals(java.util.Set.of(StandingAudience.SETTLEMENT_COMMONS, StandingAudience.GUILD_CRAFTERS),
                withSpi.keySet());

        // Adverse standing band helper separates positive bands from rumors/warrants.
        assertFalse(SixAudienceStandingResolver.isAdverseStandingBand("warm"));
        assertFalse(SixAudienceStandingResolver.isAdverseStandingBand("trusted"));
        assertFalse(SixAudienceStandingResolver.isAdverseStandingBand("neutral"));
        assertTrue(SixAudienceStandingResolver.isAdverseStandingBand("wary"));
        assertTrue(SixAudienceStandingResolver.isAdverseStandingBand("controversial"));
        assertTrue(SixAudienceStandingResolver.isAdverseStandingBand("outlaw"));
    }
}
