package dev.otectus.mcaconversations.social.activity;

import dev.otectus.mcaconversations.compat.policy.CorrespondencePolicy;
import dev.otectus.mcaconversations.social.activity.SharedActivityService.Outcome;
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

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SharedActivityServiceTest {

    private static final UUID PLAYER = UUID.randomUUID();
    private static final UUID VILLAGER = UUID.randomUUID();
    private static final CorrespondencePolicy.Gate ALLOW = (sender, recipient) ->
            new CorrespondencePolicy.Decision(CorrespondencePolicy.Verdict.ALLOW, CorrespondencePolicy.Reason.BASELINE);

    private static InvitationRecord invitation(InvitationState state, Optional<Long> start, Optional<Long> end) {
        return new InvitationRecord(UUID.randomUUID(), VILLAGER, Set.of(PLAYER), InvitationKind.DINNER, state,
                id("dinner"), Optional.empty(), Optional.empty(), 5L, start, end, false, Optional.empty(), 8L);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.tryBuild("mcaconversations", path);
    }

    @Test
    void onlyAnAcceptedInvitationBeginsAndOnlyInItsWindow() {
        InvitationRecord accepted = invitation(InvitationState.ACCEPTED, Optional.of(100L), Optional.of(200L));
        assertEquals(Outcome.STARTED, SharedActivityService.readiness(accepted, PLAYER, 8L, 100L));
        assertEquals(Outcome.STARTED, SharedActivityService.readiness(accepted, PLAYER, 8L, 200L));
        assertEquals(Outcome.TOO_EARLY, SharedActivityService.readiness(accepted, PLAYER, 8L, 99L));
        assertEquals(Outcome.NOT_ACCEPTED, SharedActivityService.readiness(accepted, PLAYER, 8L, 201L));
        assertEquals(Outcome.NOT_ACCEPTED, SharedActivityService.readiness(accepted, PLAYER, 9L, 150L));
        assertEquals(Outcome.NOT_ACCEPTED, SharedActivityService.readiness(accepted, UUID.randomUUID(), 8L, 150L));
        for (InvitationState state : InvitationState.values()) {
            if (state != InvitationState.ACCEPTED) {
                assertEquals(Outcome.NOT_ACCEPTED, SharedActivityService.readiness(
                        invitation(state, Optional.empty(), Optional.empty()), PLAYER, 5L, 0L), state.name());
            }
        }
    }

    @Test
    void everyInvitationKindLeadsToABuiltInActivityUnlessItNamesAnotherOne() {
        Set<ResourceLocation> builtIn = new HashSet<>();
        for (var kind : SocialActivityOrchestrator.BuiltInActivityKind.values()) {
            builtIn.add(id(kind.name().toLowerCase(java.util.Locale.ROOT)));
        }
        for (InvitationKind kind : InvitationKind.values()) {
            ResourceLocation activity = SharedActivityService.activityFor(kind, id(kind.key()), builtIn::contains);
            assertTrue(builtIn.contains(activity), kind + " -> " + activity);
        }
        assertEquals(id("cooking"),
                SharedActivityService.activityFor(InvitationKind.DINNER, id("cooking"), builtIn::contains));
    }

    @Test
    void anAcceptedInvitationCompletesExactlyOnce() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        RelationshipSavedData relationships = RelationshipSavedData.createEmptyForTest();
        InvitationRecord pending = invitation(InvitationState.PENDING, Optional.empty(), Optional.empty());
        life.putInvitation(pending);
        assertTrue(InvitationManager.completePure(
                life, relationships, pending.invitationId(), PLAYER, ALLOW).isEmpty(), "never accepted");

        life.putInvitation(pending.withState(InvitationState.ACCEPTED));
        assertTrue(InvitationManager.completePure(
                life, relationships, pending.invitationId(), UUID.randomUUID(), ALLOW).isEmpty(), "someone else");
        assertEquals(InvitationState.COMPLETED, InvitationManager.completePure(
                life, relationships, pending.invitationId(), PLAYER, ALLOW).orElseThrow().state());
        float reliability = relationships.getOrCreate(VILLAGER, PLAYER).get(RelationshipDimension.RELIABILITY);

        assertTrue(InvitationManager.completePure(
                life, relationships, pending.invitationId(), PLAYER, ALLOW).isEmpty());
        assertEquals(reliability,
                relationships.getOrCreate(VILLAGER, PLAYER).get(RelationshipDimension.RELIABILITY));
    }

    @Test
    void eachGameCountsOncePerVillagerAndDay() {
        RelationshipRecord relationship = new RelationshipRecord();
        assertFalse(SharedActivityService.playedOn(null, SharedActivityService.CHESS, 5L));
        relationship.recordPlayHabit(SharedActivityService.CHESS, "habit", Optional.empty(), 5L);
        assertTrue(SharedActivityService.playedOn(relationship, SharedActivityService.CHESS, 5L));
        assertFalse(SharedActivityService.playedOn(relationship, SharedActivityService.CHESS, 6L));
        assertFalse(SharedActivityService.playedOn(relationship, SharedActivityService.DICE, 5L));
    }
}
