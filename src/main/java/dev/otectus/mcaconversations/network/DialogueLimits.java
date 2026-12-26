package dev.otectus.mcaconversations.network;

/** Shared by pack admission and the native dialogue codecs. Never shorten a wire identifier. */
public final class DialogueLimits {
    public static final int ID = 64;
    public static final int KEY = 128;
    public static final int CHOICES = 32;
    public static final String DOMAIN_PREFIX = "mcaconversations.social_dialogue.domain.";

    private DialogueLimits() {}

    public static void check(String field, String value, int max) {
        if (value == null || value.length() > max || !java.nio.charset.StandardCharsets.UTF_8.newEncoder().canEncode(value)) {
            throw new IllegalArgumentException(field + " must be valid UTF-8 of at most " + max + " UTF-16 units");
        }
    }

    public static String displayName(String name) {
        if (name == null || name.isEmpty()) return "";
        return name.length() <= KEY && java.nio.charset.StandardCharsets.UTF_8.newEncoder().canEncode(name)
                ? name : "…";
    }
}
