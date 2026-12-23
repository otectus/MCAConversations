package dev.otectus.mcaconversations.client.townstead;

import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Coordinates {@code Minecraft.options.hideGui} snapshot and restoration across Townstead
 * {@code RpgDialogueScreen} lifecycles, window resizes ({@code init()} re-entry), and nested
 * Crime/Conversations screen transitions (XM-015).
 *
 * <p>Records the player's pre-dialogue HUD baseline at most once per contiguous dialogue session:
 * nested/replacement dialogue screens inherit the existing baseline so {@code hideGui = true} set
 * by an active dialogue or sibling screen is never captured as the baseline, and restoration runs
 * only when the final tracked dialogue screen closes and no sibling RPG dialogue screen remains
 * active.
 */
public final class RpgDialogueHudCoordinator {

    private static final Object LOCK = new Object();
    private static final Set<Object> ACTIVE_SCREENS =
            Collections.newSetFromMap(new WeakHashMap<>());
    private static Boolean sessionBaselineHideGui;

    private RpgDialogueHudCoordinator() {
    }

    /**
     * Registers {@code screen} in the active dialogue session and snapshots {@code currentHideGui}
     * only if no baseline has been recorded for the current session yet.
     *
     * <p>Idempotent on repeated calls for the same screen (e.g., window resizes re-running
     * {@code init()}).
     */
    public static void onOpened(Object screen, boolean currentHideGui) {
        if (screen == null) {
            return;
        }
        synchronized (LOCK) {
            boolean firstInSession = ACTIVE_SCREENS.isEmpty() && sessionBaselineHideGui == null;
            ACTIVE_SCREENS.add(screen);
            if (firstInSession) {
                sessionBaselineHideGui = currentHideGui;
            }
        }
    }

    /**
     * Releases {@code screen} from the active dialogue session. Returns the pre-dialogue baseline
     * to restore if and only if this was the last active dialogue screen and no replacement
     * dialogue screen is currently open.
     */
    public static Optional<Boolean> onClosed(Object screen, boolean anotherDialogueScreenActive) {
        if (screen == null) {
            return Optional.empty();
        }
        synchronized (LOCK) {
            boolean removed = ACTIVE_SCREENS.remove(screen);
            if (!removed && sessionBaselineHideGui == null) {
                return Optional.empty();
            }
            if (!ACTIVE_SCREENS.isEmpty() || anotherDialogueScreenActive) {
                return Optional.empty();
            }
            Boolean baseline = sessionBaselineHideGui;
            sessionBaselineHideGui = null;
            return Optional.ofNullable(baseline);
        }
    }

    /** Drops all tracked dialogue screens on disconnect, respawn, or test cleanup. */
    public static void reset() {
        synchronized (LOCK) {
            ACTIVE_SCREENS.clear();
            sessionBaselineHideGui = null;
        }
    }
}
