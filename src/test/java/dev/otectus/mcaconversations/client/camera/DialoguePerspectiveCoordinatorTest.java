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

        // Once in first person, neither tick start nor pre-frame re-issues perspective switches.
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

        // Dialogue ends while camera is still blending out: must stay in first person.
        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, false, false, true, true, false, false, true),
                Phase.PRE_FRAME));
        assertEquals(State.WAITING_FOR_BLEND_OUT, coordinator.state());

        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, false, false, true, true, false, false, true),
                Phase.TICK_START));
        assertEquals(State.WAITING_FOR_BLEND_OUT, coordinator.state());

        // Blend completes after ClientTick.END, so PRE_FRAME still waits for TICK_START.
        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, false, false, false, true, false, false, true),
                Phase.PRE_FRAME));
        assertEquals(State.WAITING_FOR_BLEND_OUT, coordinator.state());

        // Next TICK_START restores Shoulder Surfing exactly once.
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

        // Parked child screen (e.g. Quest/Crime detail): session stays active even while framing pauses.
        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, true, false, false, true, false, false, true),
                Phase.TICK_START));
        assertEquals(State.OVERRIDING, coordinator.state());

        // Brief close -> blend out starts -> player immediately talks to next villager.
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

        // Player presses F5 into vanilla third-person front during dialogue -> yield immediately.
        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, true, true, true, true, false, false, false),
                Phase.PRE_FRAME));
        assertTrue(coordinator.isYielded());

        // Does not fight the player on subsequent ticks or restore on close.
        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, true, true, true, true, false, false, false),
                Phase.TICK_START));
        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, false, false, false, true, false, false, false),
                Phase.TICK_START));
        assertEquals(State.IDLE, coordinator.state());
        assertFalse(coordinator.isYielded());

        // External camera entity (e.g. cutscene/spectate) mid-dialogue also yields.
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

        // Already in Shoulder Surfing's own temporary first person (e.g., player back against a wall).
        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, true, true, false, true, false, true, true),
                Phase.PRE_FRAME));
        assertEquals(State.OBSERVING_EXTERNAL_TEMP_FP, coordinator.state());

        // If still in external temporary first person on exit, do not steal restoration from Shoulder Surfing.
        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, false, false, false, true, false, true, true),
                Phase.TICK_START));
        assertEquals(State.IDLE, coordinator.state());

        // If player steps away from the wall mid-dialogue and Shoulder Surfing returns to shoulder view,
        // Conversations cleanly claims temporary first person for the rest of the dialogue.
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

        // Death in the same world restores once and clears.
        assertEquals(Action.SWITCH_TO_FIRST_PERSON, coordinator.update(
                snap(true, true, WORLD_A, true, true, false, true, true, false, false),
                Phase.PRE_FRAME));
        assertEquals(Action.RESTORE_SHOULDER_SURFING, coordinator.update(
                snap(false, false, WORLD_A, false, false, false, true, false, false, true),
                Phase.PRE_FRAME));
        assertEquals(State.IDLE, coordinator.state());

        // World change cancels pending restore rather than mutating the new world.
        assertEquals(Action.SWITCH_TO_FIRST_PERSON, coordinator.update(
                snap(true, true, WORLD_A, true, true, false, true, true, false, false),
                Phase.PRE_FRAME));
        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_B, false, false, false, true, false, false, true),
                Phase.TICK_START));
        assertEquals(State.IDLE, coordinator.state());

        // Disconnect teardown restores once and ignores repeated teardown.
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

        // Bridge absent -> UNAFFECTED, no action.
        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, true, true, false, false, false, false, false),
                Phase.PRE_FRAME));
        assertEquals(State.UNAFFECTED, coordinator.state());
        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, false, false, false, false, false, false, false),
                Phase.TICK_START));
        assertEquals(State.IDLE, coordinator.state());

        // Vanilla third-person back with Shoulder Surfing inactive -> UNAFFECTED.
        assertEquals(Action.NONE, coordinator.update(
                snap(true, true, WORLD_A, true, true, false, true, false, false, false),
                Phase.PRE_FRAME));
        assertEquals(State.UNAFFECTED, coordinator.state());

        // Vanilla first-person -> UNAFFECTED, and never restores to shoulder view on exit.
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
