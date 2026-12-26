package dev.otectus.mcaconversations.social.activity;

import dev.otectus.mcaconversations.api.v1.model.ActivityLifecycleState;
import dev.otectus.mcaconversations.api.v1.model.ActivitySessionView;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.*;
import java.util.*;
import static dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator.*;
import static org.junit.jupiter.api.Assertions.*;

class ActivityAuthorizationTest {
    private final UUID first = new UUID(0, 1);
    private final UUID second = new UUID(0, 2);

    @BeforeEach @AfterEach void resetSessions() { reset(); }

    private static ActivitySessionView start(String game, Set<UUID> players, int turns) {
        return startSessionPure(ResourceLocation.tryBuild("mcaconversations", game), UUID.randomUUID(), players,
                Optional.empty(), 1, 0, turns);
    }

    @Test void capacityRejectsWithoutDroppingExistingPlayers() {
        var oldest = start("dice", Set.of(first), 2);
        for (int i = 1; i < 128; i++) start("chess", Set.of(UUID.randomUUID()), 3);
        assertTrue(atCapacity());
        assertThrows(IllegalStateException.class, () -> start("dice", Set.of(second), 2));
        assertEquals(oldest, activeSessionForPlayer(first).orElseThrow());
        onPlayerLogout(first);
        assertFalse(atCapacity());
        var replacement = start("dice", Set.of(first), 2);
        assertFalse(SharedActivityService.matches(replacement, first, oldest.sessionId(), 0));
        assertFalse(SharedActivityService.matches(replacement, second, replacement.sessionId(), 0));
        assertFalse(SharedActivityService.matches(replacement, first, null, 0));
    }

    @Test void diceRequiresAnOfferedMoveOnTheActorsTurnAndOnlySettlesOnce() {
        var session = start("dice", Set.of(second, first), 2);
        UUID id = session.sessionId();
        for (String invalid : List.of("", "resign", "roll", "BOLD_GAMBIT", "bold_gambit ")) {
            assertFalse(permitsMove(session, first, invalid));
            assertTrue(selectMicroChoicePure(id, first, invalid, 10).isEmpty());
        }
        assertTrue(selectMicroChoicePure(id, second, "bold_gambit", 10).isEmpty());
        assertEquals(session, getSession(id).orElseThrow());
        assertTrue(selectMicroChoicePure(id, first, "bold_gambit", 10).isPresent());
        assertFalse(SharedActivityService.matches(getSession(id).orElseThrow(), first, id, 0));
        assertTrue(selectMicroChoicePure(id, second, "bold_gambit", 11).isEmpty());
        assertTrue(selectMicroChoicePure(id, second, "bold_gambit", 20).isPresent());
        var relationships = RelationshipSavedData.createEmptyForTest();
        assertTrue(completePureForTest(relationships, id, Optional.empty(), 1, 21).isPresent());
        assertTrue(completePureForTest(relationships, id, Optional.empty(), 1, 22).isEmpty());
        for (UUID participant : session.participantIds()) {
            assertEquals(1, relationships.peek(session.hostVillagerId(), participant).orElseThrow().playHabits().size());
        }
    }

    @Test void finalTurnResignationCancellationAndFailureCannotPay() {
        for (var reason : List.of(ActivityLifecycleState.RESIGNED, ActivityLifecycleState.CANCELLED_CLEAN, ActivityLifecycleState.FAILED)) {
            var session = start("chess", Set.of(first), 3);
            UUID id = session.sessionId();
            assertTrue(selectMicroChoicePure(id, first, "bold_gambit", 10).isPresent());
            assertTrue(selectMicroChoicePure(id, first, "bold_gambit", 20).isPresent());
            assertTrue(permitsMove(getSession(id).orElseThrow(), first, "resign"));
            var stopped = interruptSessionPure(id, reason, 30).orElseThrow();
            assertEquals(2, stopped.progressSteps());
            assertFalse(earned(stopped));
            assertTrue(getSession(id).isEmpty());
            var data = RelationshipSavedData.createEmptyForTest();
            assertTrue(completePureForTest(data, id, Optional.empty(), 1, 31).isEmpty());
            assertEquals(0, data.villagerCount());
        }
    }

    @Test void timeoutAndCleanupRevokeMoves() {
        var session = start("cooking", Set.of(first), 2);
        assertTrue(selectMicroChoicePure(session.sessionId(), first, "share_secret_herb", SESSION_IDLE_TIMEOUT_TICKS + 1).isEmpty());
        onVillagerRemoved(session.hostVillagerId());
        assertTrue(activeSessionForPlayer(first).isEmpty());
        start("cooking", Set.of(first), 2);
        reset();
        assertTrue(activeSessionForPlayer(first).isEmpty());
    }
}
