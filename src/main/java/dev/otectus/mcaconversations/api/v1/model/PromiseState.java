package dev.otectus.mcaconversations.api.v1.model;

/**
 * Lifecycle state of a structured {@link MemoryArchetype#PROMISE} record.
 */
public enum PromiseState {
    ACTIVE,
    FULFILLED,
    EXCUSED,
    MISSED_PENDING_FOLLOWUP,
    EXPIRED_CONDENSED
}
