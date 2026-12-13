package dev.otectus.mcaconversations.api.v1.model;

/**
 * Epistemic reliability tier distinguishing first-hand witness facts from hearsay.
 */
public enum EpistemicLevel {
    PERSONALLY_WITNESSED,
    DIRECTLY_COMMUNICATED,
    OFFICIAL_ANNOUNCEMENT,
    RELIABLE_REPORT,
    SECONDHAND_ACCOUNT,
    RUMOR,
    PERSONAL_OPINION,
    UNCONFIRMED_SUSPICION
}
