package dev.otectus.mcaconversations.social.relationship;

import java.util.Locale;
import java.util.Optional;

/**
 * Seventeen coexisting contextual social roles supported between villagers and players.
 */
public enum RelationshipRole {
    STRANGER("stranger"),
    ACQUAINTANCE("acquaintance"),
    NEIGHBOR("neighbor"),
    FRIEND("friend"),
    CLOSE_FRIEND("close_friend"),
    CONFIDANT("confidant"),
    RIVAL("rival"),
    MENTOR("mentor"),
    APPRENTICE("apprentice"),
    COLLEAGUE("colleague"),
    BUSINESS_ASSOCIATE("business_associate"),
    EMPLOYER("employer"),
    EMPLOYEE("employee"),
    FAMILY_MEMBER("family_member"),
    ROMANTIC_PARTNER("romantic_partner"),
    FORMER_PARTNER("former_partner"),
    ADVERSARY("adversary");

    private final String key;

    RelationshipRole(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }

    public static Optional<RelationshipRole> byKey(String key) {
        if (key == null) {
            return Optional.empty();
        }
        String norm = key.trim().toLowerCase(Locale.ROOT);
        for (RelationshipRole r : values()) {
            if (r.key.equals(norm)) {
                return Optional.of(r);
            }
        }
        return Optional.empty();
    }
}
