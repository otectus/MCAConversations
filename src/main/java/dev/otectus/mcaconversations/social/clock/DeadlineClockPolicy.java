package dev.otectus.mcaconversations.social.clock;

/**
 * Distinguishes server-wide civic/economic deadlines from player-centered personal grace windows
 * (Runecraft Ch. 17: Choose which clock owns each promise).
 */
public enum DeadlineClockPolicy {
    /** Advances on monotonic server business days regardless of an individual player's attendance. */
    WORLD_DEADLINE,
    /** Advances against the player's own active presence and personal grace allowance. */
    PERSONAL_GRACE
}
