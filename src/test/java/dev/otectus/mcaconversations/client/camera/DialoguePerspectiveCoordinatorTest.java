package dev.otectus.mcaconversations.client.camera;

import dev.otectus.mcaconversations.client.camera.DialoguePerspectiveCoordinator.Action;
import dev.otectus.mcaconversations.client.camera.DialoguePerspectiveCoordinator.Phase;
import dev.otectus.mcaconversations.client.camera.DialoguePerspectiveCoordinator.Snapshot;
import dev.otectus.mcaconversations.client.camera.DialoguePerspectiveCoordinator.State;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DialoguePerspectiveCoordinatorTest {

    private static final Object WORLD_A = new Object();
    private static final Object WORLD_B = new Object();

    private static Snapshot snap(
            boolean contextValid,
            boolean cameraEntityIsPlayer,
            Object world,
            boolean sessionActive,
            boolean cameraNeeded,
            boolean blending,
            boolean bridgeAvailable,
            boolean shoulderSurfing,
            boolean tempFp,
            boolean inFirstPerson) {
        return new Snapshot(contextValid, cameraEntityIsPlayer, world, sessionActive,
                cameraNeeded, blending, bridgeAvailable, shoulderSurfing, tempFp, inFirstPerson);
    }

    @Test
    void engagesFirstPersonOnceBeforeFirstFrameAndNeverWritesPerFrame() {
        DialoguePerspectiveCoordinator coordinator = new DialoguePerspectiveCoordinator();

        assertEquals(Action.SWITCH_TO_FIRST_PERSON, coordinator.update(
                snap(true, true, WORLD_A, true, true, false, true, true, false, false),
                Phase.PRE_FRAME));
        assertEquals(State.OVERRIDING, coordinator.state());
        assertEquals(1L, coordinator.sessionGeneration());

        for (int i = 0; i < 10; i++) {
            assertEquals(Action.NONE, coordinator.update(
                    snap(true, true, WORLD_A, true, true, true, true, false, false, true),
                    Phase.TICK_START));
            assertEquals(Action.NONE, coordinator.update(
                    snap(true, true, WORLD_A, true, true, true, true, false, false, true),
                    Phase.PRE_FRAME));
        }
        assertEquals(State.OVERRIDING, coordinator.state());
    }

    @Test
    void waitsForZoomOutBlendBeforeRestoringOnTickStart() {
        DialoguePerspectiveCoordinator coordinator = new DialoguePerspectiveCoordinator();
        assertEquals(Action.SWITCH_TO_FIRST_PERSON, coordinator.update(
                snap(true, true, WORLD_A, true, true, false, true, true, false, false),
                Phase.PRE_FRAME));

        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, false, false, true, true, false, false, true),
                Phase.PRE_FRAME));
        assertEquals(State.WAITING_FOR_BLEND_OUT, coordinator.state());

        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, false, false, true, true, false, false, true),
                Phase.TICK_START));
        assertEquals(State.WAITING_FOR_BLEND_OUT, coordinator.state());

        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, false, false, false, true, false, false, true),
                Phase.PRE_FRAME));
        assertEquals(State.WAITING_FOR_BLEND_OUT, coordinator.state());

        assertEquals(Action.RESTORE_SHOULDER_SURFING, coordinator.update(
                snap(true, true, WORLD_A, false, false, false, true, false, false, true),
                Phase.TICK_START));
        assertEquals(State.IDLE, coordinator.state());

        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, false, false, false, true, true, false, false),
                Phase.TICK_START));
    }

    @Test
    void staysContinuousAcrossChildScreensAndRapidNpcSwitches() {
        DialoguePerspectiveCoordinator coordinator = new DialoguePerspectiveCoordinator();
        assertEquals(Action.SWITCH_TO_FIRST_PERSON, coordinator.update(
                snap(true, true, WORLD_A, true, true, false, true, true, false, false),
                Phase.PRE_FRAME));

        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, true, false, false, true, false, false, true),
                Phase.TICK_START));
        assertEquals(State.OVERRIDING, coordinator.state());

        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, false, false, true, true, false, false, true),
                Phase.PRE_FRAME));
        assertEquals(State.WAITING_FOR_BLEND_OUT, coordinator.state());

        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, true, true, true, true, false, false, true),
                Phase.PRE_FRAME));
        assertEquals(State.OVERRIDING, coordinator.state());
        assertEquals(1L, coordinator.sessionGeneration());
    }

    @Test
    void yieldsToManualPerspectiveChangeOrExternalCameraEntityAndResetsAfterSession() {
        DialoguePerspectiveCoordinator coordinator = new DialoguePerspectiveCoordinator();
        assertEquals(Action.SWITCH_TO_FIRST_PERSON, coordinator.update(
                snap(true, true, WORLD_A, true, true, false, true, true, false, false),
                Phase.PRE_FRAME));

        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, true, true, true, true, false, false, false),
                Phase.PRE_FRAME));
        assertTrue(coordinator.isYielded());

        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, true, true, true, true, false, false, false),
                Phase.TICK_START));
        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, false, false, false, true, false, false, false),
                Phase.TICK_START));
        assertEquals(State.IDLE, coordinator.state());
        assertFalse(coordinator.isYielded());

        assertEquals(Action.SWITCH_TO_FIRST_PERSON, coordinator.update(
                snap(true, true, WORLD_A, true, true, false, true, true, false, false),
                Phase.PRE_FRAME));
        assertEquals(Action.NONE, coordinator.update(
                snap(true, false, WORLD_A, true, true, true, true, false, false, true),
                Phase.PRE_FRAME));
        assertTrue(coordinator.isYielded());
    }

    @Test
    void respectsShoulderSurfingOwnTemporaryFirstPersonNearWall() {
        DialoguePerspectiveCoordinator coordinator = new DialoguePerspectiveCoordinator();

        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, true, true, false, true, false, true, true),
                Phase.PRE_FRAME));
        assertEquals(State.OBSERVING_EXTERNAL_TEMP_FP, coordinator.state());

        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, false, false, false, true, false, true, true),
                Phase.TICK_START));
        assertEquals(State.IDLE, coordinator.state());

        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, true, true, false, true, false, true, true),
                Phase.PRE_FRAME));
        assertEquals(Action.SWITCH_TO_FIRST_PERSON, coordinator.update(
                snap(true, true, WORLD_A, true, true, true, true, true, false, false),
                Phase.PRE_FRAME));
        assertEquals(State.OVERRIDING, coordinator.state());
        assertEquals(Action.RESTORE_SHOULDER_SURFING, coordinator.update(
                snap(true, true, WORLD_A, false, false, false, true, false, false, true),
                Phase.TICK_START));
        assertEquals(State.IDLE, coordinator.state());
    }

    @Test
    void handlesDeathDisconnectAndWorldChangesWithoutLeakingState() {
        DialoguePerspectiveCoordinator coordinator = new DialoguePerspectiveCoordinator();

        assertEquals(Action.SWITCH_TO_FIRST_PERSON, coordinator.update(
                snap(true, true, WORLD_A, true, true, false, true, true, false, false),
                Phase.PRE_FRAME));
        assertEquals(Action.RESTORE_SHOULDER_SURFING, coordinator.update(
                snap(false, false, WORLD_A, false, false, false, true, false, false, true),
                Phase.PRE_FRAME));
        assertEquals(State.IDLE, coordinator.state());

        assertEquals(Action.SWITCH_TO_FIRST_PERSON, coordinator.update(
                snap(true, true, WORLD_A, true, true, false, true, true, false, false),
                Phase.PRE_FRAME));
        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_B, false, false, false, true, false, false, true),
                Phase.TICK_START));
        assertEquals(State.IDLE, coordinator.state());

        assertEquals(Action.SWITCH_TO_FIRST_PERSON, coordinator.update(
                snap(true, true, WORLD_B, true, true, false, true, true, false, false),
                Phase.PRE_FRAME));
        assertEquals(Action.RESTORE_SHOULDER_SURFING, coordinator.onTeardown(true, true, false));
        assertEquals(State.IDLE, coordinator.state());
        assertEquals(Action.NONE, coordinator.onTeardown(true, true, false));
    }

    @Test
    void leavesVanillaPerspectivesAbsentBridgeAndNoCameraSessionsUntouched() {
        DialoguePerspectiveCoordinator coordinator = new DialoguePerspectiveCoordinator();

        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, true, true, false, false, false, false, false),
                Phase.PRE_FRAME));
        assertEquals(State.UNAFFECTED, coordinator.state());
        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, false, false, false, false, false, false, false),
                Phase.TICK_START));
        assertEquals(State.IDLE, coordinator.state());

        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, true, true, false, true, false, false, false),
                Phase.PRE_FRAME));
        assertEquals(State.UNAFFECTED, coordinator.state());

        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, false, false, false, true, false, false, false),
                Phase.TICK_START));
        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, true, true, false, true, false, false, true),
                Phase.PRE_FRAME));
        assertEquals(State.UNAFFECTED, coordinator.state());
        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, false, false, false, true, false, false, true),
                Phase.TICK_START));
        assertEquals(State.IDLE, coordinator.state());
    }

    @Test
    void yieldedSessionStaysYieldedAfterBlendOutUntilSessionEnds() {
        DialoguePerspectiveCoordinator coordinator = new DialoguePerspectiveCoordinator();
        assertEquals(Action.SWITCH_TO_FIRST_PERSON, coordinator.update(
                snap(true, true, WORLD_A, true, true, false, true, true, false, false),
                Phase.PRE_FRAME));

        // Player manually switches back to Shoulder Surfing mid-dialogue.
        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, true, true, true, true, true, false, false),
                Phase.PRE_FRAME));
        assertTrue(coordinator.isYielded());

        // Even once cameraStillBlending clears while dialogueSessionActive stays true, do not re-override.
        for (int i = 0; i < 4; i++) {
            assertEquals(Action.NONE, coordinator.update(
                    snap(true, true, WORLD_A, true, true, false, true, true, false, false),
                    Phase.PRE_FRAME));
            assertEquals(Action.NONE, coordinator.update(
                    snap(true, true, WORLD_A, true, true, false, true, true, false, false),
                    Phase.TICK_START));
            assertTrue(coordinator.isYielded());
        }

        // Only after dialogueSessionActive clears does the coordinator return to IDLE.
        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, false, false, false, true, true, false, false),
                Phase.TICK_START));
        assertEquals(State.IDLE, coordinator.state());
    }

    @Test
    void midDialogueCameraPauseAndDeferredOpeningRespectSessionContinuity() {
        DialoguePerspectiveCoordinator coordinator = new DialoguePerspectiveCoordinator();

        // Opening with session active but framing momentarily deferred (e.g. hurtTime > 0) stays IDLE.
        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, true, false, false, true, true, false, false),
                Phase.PRE_FRAME));
        assertEquals(State.IDLE, coordinator.state());

        // Once camera need becomes true while in shoulder view, engages first person cleanly.
        assertEquals(Action.SWITCH_TO_FIRST_PERSON, coordinator.update(
                snap(true, true, WORLD_A, true, true, false, true, true, false, false),
                Phase.PRE_FRAME));
        assertEquals(State.OVERRIDING, coordinator.state());

        // Brief hurtTime dip keeps dialogueSessionActive true -> hold override without restoring early.
        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, true, false, true, true, false, false, true),
                Phase.TICK_START));
        assertEquals(State.OVERRIDING, coordinator.state());
    }
}
