package dev.otectus.mcaconversations.attention;

import java.util.Optional;

/**
 * How much a bubble may reveal before the conversation is opened (handoff §5.2). The icon is itself
 * information, so the safe default is {@link #GENERIC}: two dialogue marks and "Something new", whatever
 * the category behind it.
 */
public enum PreviewDisclosure {

    /** The generic symbol and label only. The default, and the only choice for an undisclosed source. */
    GENERIC("generic"),
    /** The category's symbol and label ("A family matter"); never the subject. */
    CATEGORY("category"),
    /** The player already knows the subject, so the category may show; the wire still carries no subject. */
    KNOWN_SUBJECT("known_subject");

    private final String key;

    PreviewDisclosure(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }

    public boolean showsCategory() {
        return this != GENERIC;
    }

    /** The stricter of two disclosures: a rule may narrow what its provider allows, never widen it. */
    public PreviewDisclosure narrowest(PreviewDisclosure other) {
        return other == null || ordinal() <= other.ordinal() ? this : other;
    }

    public static Optional<PreviewDisclosure> byKey(String raw) {
        for (PreviewDisclosure disclosure : values()) {
            if (disclosure.key.equals(raw)) {
                return Optional.of(disclosure);
            }
        }
        return Optional.empty();
    }
}
