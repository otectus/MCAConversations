package dev.otectus.mcaconversations.compat;

/**
 * Resolution status of the optional MCA: Romantic Expansion ({@code mcaromanticexpansion}) bridge.
 */
public enum RomanticExpansionStatus {
    /** Mod is not installed. */
    ABSENT,
    /** Mod is installed, but disabled in Conversations configuration. */
    DISABLED,
    /** Mod API and listeners bound cleanly. */
    BOUND,
    /** Core API bound while one or more optional helpers degraded. */
    PARTIAL,
    /** Mod is installed, but core API bindings failed. */
    INCOMPATIBLE
}
