package dev.otectus.mcaconversations.client.camera;

/**
 * Pure state machine coordinating temporary first-person perspective overrides while Shoulder
 * Surfing Reloaded is active during a dialogue camera session.
 *
 * <p>Owned state stays minimal and deterministic: it captures no perspective settings, issues zero
 * per-frame perspective writes, waits for camera zoom-out blending to finish before restoring on a
 * tick boundary, and yields immediately whenever the player or another camera owner changes view.
 */
public final class DialoguePerspectiveCoordinator {

    public enum State {
        IDLE,
        UNAFFECTED,
        OBSERVING_EXTERNAL_TEMP_FP,
        OVERRIDING,
        WAITING_FOR_BLEND_OUT,
        YIELDED
    }

    public enum Phase {
        PRE_FRAME,
        TICK_START
    }

    public enum Action {
        NONE,
        SWITCH_TO_FIRST_PERSON,
        RESTORE_SHOULDER_SURFING
    }

    public record Snapshot(
            boolean contextValid,
            boolean cameraEntityIsPlayer,
            Object worldContextToken,
            boolean dialogueSessionActive,
            boolean dialogueCameraNeeded,
            boolean cameraStillBlending,
            boolean bridgeAvailable,
            boolean shoulderSurfingActive,
            boolean temporaryFirstPerson,
            boolean inFirstPerson) {
    }

    private State state = State.IDLE;
    private Object capturedWorldToken;
    private long sessionGeneration;

    public Action update(Snapshot s, Phase phase) {
        if (s == null || phase == null) {
            return Action.NONE;
        }
        boolean holdingOverride = isHoldingOverride();
        boolean worldChanged = capturedWorldToken != null
                && s.worldContextToken() != null
                && capturedWorldToken != s.worldContextToken();

        if (!s.contextValid() || worldChanged) {
            boolean shouldRestore = holdingOverride
                    && !worldChanged
                    && s.bridgeAvailable()
                    && s.inFirstPerson()
                    && !s.shoulderSurfingActive();
            state = State.IDLE;
            capturedWorldToken = null;
            return shouldRestore ? Action.RESTORE_SHOULDER_SURFING : Action.NONE;
        }

        switch (state) {
            case IDLE -> {
                if (!s.dialogueSessionActive() || !s.dialogueCameraNeeded()) {
                    return Action.NONE;
                }
                sessionGeneration++;
                capturedWorldToken = s.worldContextToken();
                if (!s.bridgeAvailable()) {
                    state = State.UNAFFECTED;
                    return Action.NONE;
                }
                if (!s.cameraEntityIsPlayer()) {
                    state = State.YIELDED;
                    return Action.NONE;
                }
                if (s.dialogueCameraNeeded() && s.shoulderSurfingActive()) {
                    state = State.OVERRIDING;
                    return Action.SWITCH_TO_FIRST_PERSON;
                }
                if (!s.shoulderSurfingActive() && s.temporaryFirstPerson()) {
                    state = State.OBSERVING_EXTERNAL_TEMP_FP;
                    return Action.NONE;
                }
                state = State.UNAFFECTED;
                return Action.NONE;
            }
            case UNAFFECTED -> {
                if (!s.dialogueSessionActive() && !s.cameraStillBlending()) {
                    state = State.IDLE;
                    capturedWorldToken = null;
                }
                return Action.NONE;
            }
            case OBSERVING_EXTERNAL_TEMP_FP -> {
                if (!s.dialogueSessionActive() && !s.cameraStillBlending()) {
                    state = State.IDLE;
                    capturedWorldToken = null;
                    return Action.NONE;
                }
                if (!s.cameraEntityIsPlayer()) {
                    state = State.YIELDED;
                    return Action.NONE;
                }
                if (s.dialogueCameraNeeded() && s.shoulderSurfingActive()) {
                    state = State.OVERRIDING;
                    return Action.SWITCH_TO_FIRST_PERSON;
                }
                if (!s.inFirstPerson() && !s.shoulderSurfingActive()) {
                    state = State.YIELDED;
                    return Action.NONE;
                }
                return Action.NONE;
            }
            case OVERRIDING -> {
                if (!s.cameraEntityIsPlayer() || !s.inFirstPerson() || s.shoulderSurfingActive()) {
                    yieldOrClear(s);
                    return Action.NONE;
                }
                if (!s.dialogueSessionActive()) {
                    if (!s.cameraStillBlending() && phase == Phase.TICK_START) {
                        state = State.IDLE;
                        capturedWorldToken = null;
                        return Action.RESTORE_SHOULDER_SURFING;
                    }
                    state = State.WAITING_FOR_BLEND_OUT;
                    return Action.NONE;
                }
                return Action.NONE;
            }
            case WAITING_FOR_BLEND_OUT -> {
                if (!s.cameraEntityIsPlayer() || !s.inFirstPerson() || s.shoulderSurfingActive()) {
                    yieldOrClear(s);
                    return Action.NONE;
                }
                if (s.dialogueSessionActive() && s.dialogueCameraNeeded()) {
                    state = State.OVERRIDING;
                    return Action.NONE;
                }
                if (!s.dialogueSessionActive() && !s.cameraStillBlending() && phase == Phase.TICK_START) {
                    state = State.IDLE;
                    capturedWorldToken = null;
                    return Action.RESTORE_SHOULDER_SURFING;
                }
                return Action.NONE;
            }
            case YIELDED -> {
                if (!s.dialogueSessionActive() && !s.cameraStillBlending()) {
                    state = State.IDLE;
                    capturedWorldToken = null;
                }
                return Action.NONE;
            }
        }
        return Action.NONE;
    }

    /**
     * Releases any pending override when tearing down a connection or player entity, returning
     * {@link Action#RESTORE_SHOULDER_SURFING} at most once if the override is still held.
     */
    public Action onTeardown(boolean bridgeAvailable, boolean inFirstPerson, boolean shoulderSurfingActive) {
        boolean shouldRestore = isHoldingOverride()
                && bridgeAvailable
                && inFirstPerson
                && !shoulderSurfingActive;
        state = State.IDLE;
        capturedWorldToken = null;
        return shouldRestore ? Action.RESTORE_SHOULDER_SURFING : Action.NONE;
    }

    private void yieldOrClear(Snapshot s) {
        if (!s.dialogueSessionActive() && !s.cameraStillBlending()) {
            state = State.IDLE;
            capturedWorldToken = null;
        } else {
            state = State.YIELDED;
        }
    }

    public State state() {
        return state;
    }

    public boolean isYielded() {
        return state == State.YIELDED;
    }

    public boolean isHoldingOverride() {
        return state == State.OVERRIDING || state == State.WAITING_FOR_BLEND_OUT;
    }

    public long sessionGeneration() {
        return sessionGeneration;
    }

    public void reset() {
        state = State.IDLE;
        capturedWorldToken = null;
        sessionGeneration = 0L;
    }
}
