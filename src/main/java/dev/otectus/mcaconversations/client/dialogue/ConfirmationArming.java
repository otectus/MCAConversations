package dev.otectus.mcaconversations.client.dialogue;

import java.util.HashSet;
import java.util.Set;
import java.util.function.IntPredicate;

/**
 * Release-based arming for the controls that confirm an answer.
 *
 * <p>A conversation can offer the next question in the same frame the previous answer was sent. A
 * confirmation key that is still held from the previous node then arrives as an auto-repeat against
 * a brand new offer and picks whatever happens to be focused. Requiring a release between two
 * confirmations removes that entirely, without a timer: a control is disarmed from the moment it is
 * pressed until it is seen released, whether or not an offer exists in between.
 */
public final class ConfirmationArming {

    /** Control id for Conversations' own pointer confirmation; key codes are never negative. */
    public static final int POINTER = -1;
    /** Control id for right-click held while opening a villager interaction screen. */
    public static final int POINTER_RIGHT = -2;

    private final Set<Integer> held = new HashSet<>();
    private final Set<Integer> openingHeld = new HashSet<>();

    /**
     * Captures any opening inputs (e.g., right-click, Shift, Enter, Space) that are physically held
     * when the dialogue screen opens. No option may confirm until every captured opening input has
     * been released.
     */
    public void captureOpeningHeld(IntPredicate currentlyDown, int... controls) {
        openingHeld.clear();
        if (currentlyDown == null || controls == null) {
            return;
        }
        for (int control : controls) {
            if (currentlyDown.test(control)) {
                openingHeld.add(control);
                held.add(control);
            }
        }
    }

    public boolean hasHeldOpeningInput() {
        return !openingHeld.isEmpty();
    }

    /** Records a press. True only when the control had been released since it was last pressed and no opening input remains held. */
    public boolean press(int control) {
        if (!openingHeld.isEmpty()) {
            held.add(control);
            return false;
        }
        return held.add(control);
    }

    public void release(int control) {
        held.remove(control);
        openingHeld.remove(control);
    }

    public boolean held(int control) {
        return held.contains(control) || openingHeld.contains(control);
    }

    /**
     * Reconciles with the real device. Anything the window no longer reports as down is released,
     * which is also how a control held across a focus change or a screen swap is recovered: the
     * player does not have to press it twice because we missed the release event.
     */
    public void sync(IntPredicate stillDown) {
        held.removeIf(control -> !stillDown.test(control));
        openingHeld.removeIf(control -> !stillDown.test(control));
    }

    /** Nothing to do on a new offer: a control held across it stays disarmed until it is released. */
    public void offerChanged() {
    }

    public void reset() {
        held.clear();
        openingHeld.clear();
    }
}
