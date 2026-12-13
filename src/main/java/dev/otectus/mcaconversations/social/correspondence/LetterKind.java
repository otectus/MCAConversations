package dev.otectus.mcaconversations.social.correspondence;

import java.util.Locale;
import java.util.Optional;

/**
 * Ten authentic correspondence kinds supported by MCA: Conversations 2.0.
 */
public enum LetterKind {
    FRIENDLY_LETTER("friendly_letter"),
    FAMILY_UPDATE("family_update"),
    INVITATION_LETTER("invitation_letter"),
    THANK_YOU("thank_you"),
    PROFESSIONAL_INQUIRY("professional_inquiry"),
    DISTANT_NEWS("distant_news"),
    PERSONAL_ANNOUNCEMENT("personal_announcement"),
    RECONNECT_REQUEST("reconnect_request"),
    CONDOLENCES("condolences"),
    CONGRATULATIONS("congratulations");

    private final String key;

    LetterKind(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }

    public static Optional<LetterKind> byKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (LetterKind value : values()) {
            if (value.key.equals(norm) || value.name().equalsIgnoreCase(norm)) {
                return Optional.of(value);
            }
        }
        return Optional.empty();
    }
}
