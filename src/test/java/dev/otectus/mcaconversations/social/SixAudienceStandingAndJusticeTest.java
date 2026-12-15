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
}
