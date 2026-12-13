package dev.otectus.mcaconversations.social.flow;

import java.util.Locale;
import java.util.Optional;

/**
 * Conversational stance expressed by the player's chosen response. Modulates follow-up phrasing and
 * social impact without forcing numerical grind bars.
 */
public enum PlayerAttitude {
    FRIENDLY("friendly"),
    RESERVED("reserved"),
    HUMOROUS("humorous"),
    SYMPATHETIC("sympathetic"),
    FORMAL("formal"),
    CURIOUS("curious"),
    CONFRONTATIONAL("confrontational");

    private final String key;

    PlayerAttitude(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }

    public static Optional<PlayerAttitude> byKey(String key) {
        if (key == null) {
            return Optional.empty();
        }
        String norm = key.trim().toLowerCase(Locale.ROOT);
        for (PlayerAttitude attitude : values()) {
            if (attitude.key.equals(norm)) {
                return Optional.of(attitude);
            }
        }
        return Optional.empty();
    }
}
