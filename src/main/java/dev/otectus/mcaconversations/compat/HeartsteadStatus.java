package dev.otectus.mcaconversations.compat;

/**
 * Resolution status of the optional Heartstead ({@code pueblovivo}) bridge.
 */
public enum HeartsteadStatus {

    /** Heartstead is not installed. Silent normal standalone state. */
    ABSENT,

    /** Heartstead is installed, but disabled in Conversations configuration. */
    DISABLED,

    /** All declared Heartstead server capabilities bound cleanly. */
    FULL,

    /** Core Heartstead classes bound, while one or more optional capabilities degraded. */
    PARTIAL,

    /** Heartstead is installed, but its core facade could not be bound. */
    INCOMPATIBLE
}
