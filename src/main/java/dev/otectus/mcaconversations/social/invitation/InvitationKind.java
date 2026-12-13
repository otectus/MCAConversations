package dev.otectus.mcaconversations.social.invitation;

import java.util.Locale;
import java.util.Optional;

/**
 * Fourteen kinds of social invitations and appointments supported by MCA: Conversations 2.0.
 */
public enum InvitationKind {
    DINNER("dinner"),
    FAMILY_VISIT("family_visit"),
    WEDDING("wedding"),
    APPRENTICESHIP_DISCUSSION("apprenticeship_discussion"),
    MERCHANT_MEETING("merchant_meeting"),
    TAVERN_EVENING("tavern_evening"),
    FISHING_TRIP("fishing_trip"),
    SUNSET_WATCH("sunset_watch"),
    CAMPFIRE_GATHERING("campfire_gathering"),
    WORKSHOP_TOUR("workshop_tour"),
    WALK("walk"),
    CEREMONY("ceremony"),
    CRAFT_COMMISSION("craft_commission"),
    PRIVATE_TALK("private_talk");

    private final String key;

    InvitationKind(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }

    public static Optional<InvitationKind> byKey(String key) {
        if (key == null) {
            return Optional.empty();
        }
        String norm = key.trim().toLowerCase(Locale.ROOT);
        for (InvitationKind kind : values()) {
            if (kind.key.equals(norm)) {
                return Optional.of(kind);
            }
        }
        return Optional.empty();
    }
}
