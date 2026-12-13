package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.network.SocialJournalActionC2SPacket;
import dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator;
import dev.otectus.mcaconversations.social.budget.SocialBudgets;
import dev.otectus.mcaconversations.social.group.GroupConversationManager;
import dev.otectus.mcaconversations.social.initiative.SocialInitiativeEngine;
import dev.otectus.mcaconversations.social.invitation.InvitationKind;
import dev.otectus.mcaconversations.social.invitation.InvitationManager;
import dev.otectus.mcaconversations.social.invitation.InvitationRecord;
import dev.otectus.mcaconversations.social.invitation.InvitationState;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Milestone VII regression tests for multiplayer ownership validation, group privacy boundaries,
 * capped concurrent participants, and clean session teardown.
 */
class MultiplayerSecurityAndSessionTest {

    @AfterEach
    void cleanup() {
        GroupConversationManager.reset();
        SocialActivityOrchestrator.reset();
        SocialInitiativeEngine.reset();
    }

    @Test
    void rejectsSpoofedActionsWithNullSenderOrNonParticipantUuid() {
        SocialJournalActionC2SPacket packet = new SocialJournalActionC2SPacket(
                SocialJournalActionC2SPacket.Action.INVITATION_ACCEPT,
                Optional.of(UUID.randomUUID()),
                "x".repeat(256));
        assertEquals(SocialJournalActionC2SPacket.MAX_ARGUMENT_LENGTH, packet.argument().length());
        assertFalse(SocialJournalActionC2SPacket.executeServer(null, packet));

        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        UUID ownerPlayer = UUID.randomUUID();
        UUID attacker = UUID.randomUUID();
        UUID villager = UUID.randomUUID();
        InvitationRecord rec = InvitationManager.issuePure(
                life, villager, Set.of(ownerPlayer), InvitationKind.PRIVATE_TALK,
                ResourceLocation.tryBuild("mcaconversations", "private_talk"),
                Optional.empty(), Optional.of("Riverhold"), Optional.empty(), Optional.empty(),
                false, Optional.empty(), 10L, 2L);

        assertTrue(InvitationManager.respondPure(
                life, attacker, rec.invitationId(), InvitationState.ACCEPTED, null, 10L, 100L).isEmpty());
        assertEquals(InvitationState.PENDING, life.invitation(rec.invitationId()).orElseThrow().state());
    }

    @Test
    void enforcesPrivateGroupAccessNpcAndPlayerCapsAndLogoutCleanup() {
        UUID hostNpc = UUID.randomUUID();
        UUID ownerPlayer = UUID.randomUUID();
        UUID uninvitedPlayer = UUID.randomUUID();
        UUID invitedPlayer = UUID.randomUUID();

        var session = GroupConversationManager.create(hostNpc, ownerPlayer, true, 100L);
        assertFalse(GroupConversationManager.joinPlayer(session.sessionId(), uninvitedPlayer));
        assertTrue(GroupConversationManager.invitePlayer(session.sessionId(), invitedPlayer));
        assertTrue(GroupConversationManager.joinPlayer(session.sessionId(), invitedPlayer));

        for (int i = 0; i < SocialBudgets.GROUP_MAX_NPCS + 3; i++) {
            boolean joined = GroupConversationManager.joinNpc(session.sessionId(), UUID.randomUUID());
            if (i < SocialBudgets.GROUP_MAX_NPCS - 1) {
                assertTrue(joined);
            } else {
                assertFalse(joined, "Group NPC cap must prevent unlimited attraction");
            }
        }
        assertEquals(SocialBudgets.GROUP_MAX_NPCS, session.npcParticipants().size());

        GroupConversationManager.leaveOrRemove(ownerPlayer);
        GroupConversationManager.leaveOrRemove(invitedPlayer);
        assertTrue(GroupConversationManager.session(session.sessionId()).isEmpty());
    }
}
