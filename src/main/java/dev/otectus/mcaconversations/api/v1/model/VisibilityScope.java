package dev.otectus.mcaconversations.api.v1.model;

import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;

/**
 * Source-bounded visibility scopes enforcing epistemic privacy across events, memories, and news.
 */
public enum VisibilityScope {
    PRIVATE_CONFIDANT,
    PARTICIPANTS_ONLY,
    LOCAL_WITNESSES,
    JURISDICTION_OFFICIAL,
    PUBLIC_SUMMARY;

    public boolean allowsPublicBroadcast() {
        return this == JURISDICTION_OFFICIAL || this == PUBLIC_SUMMARY;
    }

    public boolean stripsPrivateActorIds() {
        return this == PUBLIC_SUMMARY;
    }

    public SocialEventVisibility toEventVisibility() {
        return switch (this) {
            case PRIVATE_CONFIDANT -> SocialEventVisibility.PRIVATE;
            case PARTICIPANTS_ONLY -> SocialEventVisibility.PARTICIPANTS_ONLY;
            case LOCAL_WITNESSES, JURISDICTION_OFFICIAL -> SocialEventVisibility.LOCAL_SETTLEMENT;
            case PUBLIC_SUMMARY -> SocialEventVisibility.PUBLIC;
        };
    }

    public static VisibilityScope fromEventVisibility(SocialEventVisibility visibility) {
        if (visibility == null) {
            return PARTICIPANTS_ONLY;
        }
        return switch (visibility) {
            case PRIVATE -> PRIVATE_CONFIDANT;
            case PARTICIPANTS_ONLY -> PARTICIPANTS_ONLY;
            case LOCAL_SETTLEMENT -> LOCAL_WITNESSES;
            case PUBLIC -> PUBLIC_SUMMARY;
        };
    }
}
