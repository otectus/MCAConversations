package dev.otectus.mcaconversations.api.v1.event;

/**
 * Audience visibility rules distinguishing public announcements from private interactions.
 */
public enum SocialEventVisibility {
    PUBLIC,
    LOCAL_SETTLEMENT,
    PARTICIPANTS_ONLY,
    PRIVATE
}
