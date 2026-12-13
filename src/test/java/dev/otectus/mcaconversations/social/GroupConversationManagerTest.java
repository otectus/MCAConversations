package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.social.group.GroupConversationManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroupConversationManagerTest {

    @AfterEach
    void cleanup() {
        GroupConversationManager.reset();
    }

    @Test
    void enforcesParticipantCapsPrivateAccessAndNpcToNpcTurns() {
        UUID host = UUID.randomUUID();
        UUID npc2 = UUID.randomUUID();
        UUID npc3 = UUID.randomUUID();
        UUID npc4 = UUID.randomUUID();
        UUID npc5 = UUID.randomUUID();
        UUID ownerPlayer = UUID.randomUUID();
        UUID strangerPlayer = UUID.randomUUID();

        var session = GroupConversationManager.create(host, ownerPlayer, true, 100L);
        assertTrue(GroupConversationManager.joinNpc(session.sessionId(), npc2));
        assertTrue(GroupConversationManager.joinNpc(session.sessionId(), npc3));
        assertTrue(GroupConversationManager.joinNpc(session.sessionId(), npc4));
        assertFalse(GroupConversationManager.joinNpc(session.sessionId(), npc5), "Max 4 NPCs allowed");

        assertFalse(GroupConversationManager.joinPlayer(session.sessionId(), strangerPlayer),
                "Uninvited player must be blocked from private group conversations");
        assertTrue(GroupConversationManager.invitePlayer(session.sessionId(), strangerPlayer));
        assertTrue(GroupConversationManager.joinPlayer(session.sessionId(), strangerPlayer));

        var turn = GroupConversationManager.recordTurn(
                null, session.sessionId(), host, Optional.of(npc2), "dialogue.group.greet", 120L);
        assertTrue(turn.isPresent());
        assertEquals(host, turn.get().speakerId());
        assertEquals(Optional.of(npc2), turn.get().audienceId());

        // Leaving host reassigns speaker; removing remaining players closes session automatically
        GroupConversationManager.leaveOrRemove(host);
        assertEquals(3, session.npcParticipants().size());
        GroupConversationManager.leaveOrRemove(ownerPlayer);
        GroupConversationManager.leaveOrRemove(strangerPlayer);
        assertTrue(GroupConversationManager.session(session.sessionId()).isEmpty());
    }
}
