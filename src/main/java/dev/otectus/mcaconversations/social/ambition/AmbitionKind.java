package dev.otectus.mcaconversations.social.ambition;

import java.util.Locale;
import java.util.Optional;

/**
 * Thirteen personal ambitions an NPC may hold conversationally across life stages.
 */
public enum AmbitionKind {
    LEARN_PROFESSION("learn_profession"),
    ESTABLISH_BUSINESS("establish_business"),
    SEEK_APPRENTICE("seek_apprentice"),
    SAVE_FOR_HOME("save_for_home"),
    IMPROVE_WORKSHOP("improve_workshop"),
    FORM_FRIENDSHIPS("form_friendships"),
    TRAVEL_SETTLEMENT("travel_settlement"),
    PURSUE_RELIGION("pursue_religion"),
    LEARN_MAGIC("learn_magic"),
    RAISE_FAMILY("raise_family"),
    RETIRE("retire"),
    FIND_SUCCESSOR("find_successor"),
    RECONNECT_RELATIVES("reconnect_relatives");

    private final String key;

    AmbitionKind(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }

    public static Optional<AmbitionKind> byKey(String key) {
        if (key == null) {
            return Optional.empty();
        }
        String norm = key.trim().toLowerCase(Locale.ROOT);
        for (AmbitionKind kind : values()) {
            if (kind.key.equals(norm)) {
                return Optional.of(kind);
            }
        }
        return Optional.empty();
    }
}
