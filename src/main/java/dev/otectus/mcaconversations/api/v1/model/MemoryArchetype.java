package dev.otectus.mcaconversations.api.v1.model;

/**
 * Five-tier memory retention and conversational resolution archetypes (Runecraft Ch. 06 & Ch. 16).
 */
public enum MemoryArchetype {
    /** Folded counter keyed by (subjectTag, valence), decaying exponentially over contact days. */
    IMPRESSION,
    /** Structured agreement with due window, grace window, and zero-obligation decline guarantee. */
    PROMISE,
    /** Bounded high-salience archive (cap 16 per pair), permanent across world lifetime and memorials. */
    TURNING_POINT,
    /** Attributed epistemic account (cap 24 ring buffer per NPC) carrying origin and hop metadata. */
    SECONDHAND,
    /** Lightweight pointer (domainOwner, recordId, settlementId, revision) dereferencing live state. */
    PUBLIC_REF;

    public MemoryTier defaultTier() {
        return switch (this) {
            case IMPRESSION -> MemoryTier.SHORT_TERM;
            case PROMISE, SECONDHAND, PUBLIC_REF -> MemoryTier.RECURRING;
            case TURNING_POINT -> MemoryTier.LONG_TERM;
        };
    }

    public static MemoryArchetype fromLegacy(MemoryTier tier, MemoryCategory category) {
        if (category == MemoryCategory.PROMISE || category == MemoryCategory.AGREEMENT) {
            return PROMISE;
        }
        if (tier == MemoryTier.LONG_TERM
                || category == MemoryCategory.FAMILY_MILESTONE
                || category == MemoryCategory.BETRAYAL
                || category == MemoryCategory.APOLOGY
                || category == MemoryCategory.PERSONAL_ACHIEVEMENT
                || category == MemoryCategory.FIRST_MEETING
                || category == MemoryCategory.DANGER
                || category == MemoryCategory.CELEBRATION) {
            return TURNING_POINT;
        }
        if (category == MemoryCategory.DISCOVERY || category == MemoryCategory.QUEST_OUTCOME) {
            return PUBLIC_REF;
        }
        return IMPRESSION;
    }
}
