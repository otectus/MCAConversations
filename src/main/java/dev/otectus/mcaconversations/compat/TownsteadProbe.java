package dev.otectus.mcaconversations.compat;

/**
 * The answer to one optional, read-only Townstead ownership probe (a story candidate, a running
 * scene, a costume host).
 *
 * <p>{@link #UNKNOWN} is never a "no": it is what a probe that is not bound, threw, or could not be
 * asked about this entity returns, and every caller treats it as a reason to yield to Townstead rather
 * than as permission to talk.
 */
public enum TownsteadProbe {
    YES,
    NO,
    UNKNOWN;

    public static TownsteadProbe of(boolean value) {
        return value ? YES : NO;
    }
}
