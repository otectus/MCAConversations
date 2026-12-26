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
        SocialJournalActionC2SPacket.reset();
        dev.otectus.mcaconversations.event.ConversationsEvents.resetInteractObservation();
    }

    @Test
    void rejectsSpoofedActionsWithNullSenderOrNonParticipantUuid() {
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () ->
                new SocialJournalActionC2SPacket(SocialJournalActionC2SPacket.Action.INVITATION_ACCEPT,
                        Optional.of(UUID.randomUUID()), "x".repeat(129)));
        SocialJournalActionC2SPacket packet = new SocialJournalActionC2SPacket(
                SocialJournalActionC2SPacket.Action.INVITATION_ACCEPT,
                Optional.of(UUID.randomUUID()),
                "x".repeat(128));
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

    @Test
    void enforcesSyncRateLimitAndVouchValidation() {
        UUID player = UUID.randomUUID();
        var page0Req1 = new SocialJournalActionC2SPacket.SyncRequest(1L, 0, 0, 0, "", 0, 0);
        var page0Req2 = new SocialJournalActionC2SPacket.SyncRequest(2L, 0, 0, 0, "", 0, 0);

        // Identical page/filter/search within 10 ticks is throttled even when requestId increments.
        assertTrue(SocialJournalActionC2SPacket.allowSyncRequest(player, page0Req1, 100L));
        assertFalse(SocialJournalActionC2SPacket.allowSyncRequest(player, page0Req2, 105L));
        assertTrue(SocialJournalActionC2SPacket.allowSyncRequest(player, page0Req2, 110L));

        // Rapid distinct filter/page switches are allowed up to SYNC_BURST_MAX in 20 ticks, then throttled.
        SocialJournalActionC2SPacket.clearPlayer(player);
        for (int i = 0; i < SocialJournalActionC2SPacket.SYNC_BURST_MAX; i++) {
            var distinct = new SocialJournalActionC2SPacket.SyncRequest(i + 1L, i, 0, 0, "", 0, 0);
            assertTrue(SocialJournalActionC2SPacket.allowSyncRequest(player, distinct, 200L + i));
        }
        var seventh = new SocialJournalActionC2SPacket.SyncRequest(99L, 99, 0, 0, "", 0, 0);
        assertFalse(SocialJournalActionC2SPacket.allowSyncRequest(player, seventh, 210L));
        assertTrue(SocialJournalActionC2SPacket.allowSyncRequest(player, seventh, 220L));

        // Vouch rate limiting and obligation key validation.
        assertTrue(SocialJournalActionC2SPacket.allowVouchRequest(player, 300L));
        assertFalse(SocialJournalActionC2SPacket.allowVouchRequest(player, 310L));
        assertTrue(SocialJournalActionC2SPacket.allowVouchRequest(player, 320L));

        assertEquals(Optional.of("general_vouch"), SocialJournalActionC2SPacket.sanitizeObligationKey("   "));
        assertEquals(Optional.of("guild.loan:42-a"), SocialJournalActionC2SPacket.sanitizeObligationKey(" guild.loan:42-a "));
        assertTrue(SocialJournalActionC2SPacket.sanitizeObligationKey("bad key with spaces").isEmpty());
        assertTrue(SocialJournalActionC2SPacket.sanitizeObligationKey("x".repeat(65)).isEmpty());
    }

    @Test
    void villagerInteractObservationDeduplicatesSameTickAndResetsOnClear() {
        // XM-002: EntityInteractSpecific + EntityInteract in the same tick observe once; next tick observes again.
        UUID player = UUID.randomUUID();
        net.minecraft.world.InteractionHand main = net.minecraft.world.InteractionHand.MAIN_HAND;
        net.minecraft.world.InteractionHand off = net.minecraft.world.InteractionHand.OFF_HAND;

        assertTrue(dev.otectus.mcaconversations.event.ConversationsEvents
                .shouldProcessVillagerInteract(player, 42, main, 500L));
        assertFalse(dev.otectus.mcaconversations.event.ConversationsEvents
                .shouldProcessVillagerInteract(player, 42, main, 500L));
        // Different entity, different hand, or next tick must pass cleanly.
        assertTrue(dev.otectus.mcaconversations.event.ConversationsEvents
                .shouldProcessVillagerInteract(player, 43, main, 500L));
        assertTrue(dev.otectus.mcaconversations.event.ConversationsEvents
                .shouldProcessVillagerInteract(player, 42, off, 500L));
        assertTrue(dev.otectus.mcaconversations.event.ConversationsEvents
                .shouldProcessVillagerInteract(player, 42, main, 501L));

        // Logout cleanup clears player's dedup state immediately.
        dev.otectus.mcaconversations.event.ConversationsEvents.clearInteractObservationPlayer(player);
        assertTrue(dev.otectus.mcaconversations.event.ConversationsEvents
                .shouldProcessVillagerInteract(player, 42, main, 501L));
    }
}
