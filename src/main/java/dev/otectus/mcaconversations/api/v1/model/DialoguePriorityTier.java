package dev.otectus.mcaconversations.api.v1.model;

/**
 * Mandatory six-tier dialogue resolution order whenever multiple conversational lines apply to an
 * NPC (Runecraft Ch. 06). Lower ordinal means higher priority.
 */
public enum DialoguePriorityTier {
    /** Tier 1: emergency, guard intervention, active activity prompt, or immediate hand-in interception. */
    URGENT_INTERACTION,
    /** Tier 2: due, approaching-expiry, or ready-to-settle personal promises and appointments. */
    APPLICABLE_PROMISE,
    /** Tier 3: first post-event acknowledgment of a shared meal, rescue, expedition, wedding, or commission. */
    RECENT_SHARED_EVENT,
    /** Tier 4: newly unlocked stage or practical obstacle in the speaker's own resident ambition. */
    RESIDENT_AMBITION,
    /** Tier 5: attributed settlement or route developments recorded in the speaker's epistemic ledger. */
    KNOWN_PUBLIC_DEVELOPMENT,
    /** Tier 6: routine check-ins, profession flavor, hobbies, weather, and small talk. */
    ORDINARY_CONVERSATION
}
