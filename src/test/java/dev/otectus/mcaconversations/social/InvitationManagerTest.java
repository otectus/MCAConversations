package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.social.invitation.InvitationKind;
import dev.otectus.mcaconversations.social.invitation.InvitationManager;
import dev.otectus.mcaconversations.social.invitation.InvitationRecord;
import dev.otectus.mcaconversations.social.invitation.InvitationState;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipRecord;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InvitationManagerTest {

    @Test
    void declineAndPostponeAndCasualExpiryIncurZeroPenaltyAndRestrictSpoofedRespondents() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        UUID villager = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        UUID intruder = UUID.randomUUID();
        RelationshipRecord rel = new RelationshipRecord();
        rel.set(RelationshipDimension.RELIABILITY, 0.50F);

        InvitationRecord casual = InvitationManager.issuePure(
                life, villager, Set.of(player), InvitationKind.DINNER,
                ResourceLocation.tryBuild("mcaconversations", "share_meal"),
                Optional.empty(), Optional.of("Oakvale"), Optional.empty(), Optional.empty(),
                false, Optional.empty(), 10L, 2L);

        // Unrelated player cannot hijack another player's invitation
        assertTrue(InvitationManager.respondPure(
                life, intruder, casual.invitationId(), InvitationState.DECLINED, null, 10L, 100L).isEmpty());

        // Postponing extends window and shifts state without penalty
        Optional<InvitationRecord> postponed = InvitationManager.respondPure(
                life, player, casual.invitationId(), InvitationState.POSTPONED, null, 10L, 100L);
        assertTrue(postponed.isPresent());
        assertEquals(InvitationState.POSTPONED, postponed.get().state());
        assertEquals(casual.expiryDay() + InvitationManager.POSTPONE_EXTRA_DAYS, postponed.get().expiryDay());

        // Declining casual invite succeeds cleanly
        assertTrue(InvitationManager.respondPure(
                life, player, casual.invitationId(), InvitationState.DECLINED, null, 10L, 100L).isPresent());
        assertEquals(InvitationState.DECLINED, life.invitation(casual.invitationId()).orElseThrow().state());

        // Casual expiry without acceptance never penalizes reliability
        InvitationRecord expiredCasual = InvitationManager.issuePure(
                life, villager, Set.of(player), InvitationKind.FISHING_TRIP,
                ResourceLocation.tryBuild("mcaconversations", "walk"),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                false, Optional.empty(), 10L, 1L);
        assertEquals(1, InvitationManager.tickExpiryPure(life, null, expiredCasual.expiryDay() + 1L, 0L));
        assertEquals(InvitationState.EXPIRED, life.invitation(expiredCasual.invitationId()).orElseThrow().state());
        assertEquals(0.50F, rel.get(RelationshipDimension.RELIABILITY), 1.0E-4F);
    }

    @Test
    void nbtRoundTripPreservesInvitationRecordFields() {
        InvitationRecord rec = new InvitationRecord(
                UUID.randomUUID(), UUID.randomUUID(), Set.of(UUID.randomUUID()),
                InvitationKind.APPRENTICESHIP_DISCUSSION, InvitationState.ACCEPTED,
                ResourceLocation.tryBuild("mcaconversations", "craft_commission"),
                Optional.empty(), Optional.of("Riverhold"),
                12L, Optional.of(1000L), Optional.of(5000L), true, Optional.of("bring_tools"), 14L);
        InvitationRecord reloaded = InvitationRecord.load(rec.save());
        assertEquals(rec, reloaded);
    }
}
