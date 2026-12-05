package dev.otectus.mcaconversations.attention;

import java.util.Locale;
import java.util.Optional;

/**
 * What an attention bubble may say about the conversation behind it (handoff §5.2). Fifteen symbols, all
 * resource-packable pixel art with a localized label and a recognisable shape, so the icon never depends
 * on colour or on a font's emoji.
 *
 * <p>The symbol itself discloses something, so a category is only ever shown under the disclosure its
 * source allows ({@link PreviewDisclosure}). An undisclosed concern is drawn as {@link #GENERAL} even for
 * the player it is meant for.
 *
 * <p>{@link #rankClass()} orders candidates the way handoff §5.6 does: urgent and actionable first, then
 * follow-ups, authored relationship milestones, known concerns and needs, news, and general openings.
 */
public enum AttentionCategory {

    WARNING("warning", 0),
    FOLLOW_UP("follow_up", 1),
    ROMANCE("romance", 2),
    FRIENDSHIP("friendship", 2),
    FAMILY("family", 2),
    GRATITUDE("gratitude", 2),
    CONCERN("concern", 3),
    FOOD("food", 3),
    DRINK("drink", 3),
    REST("rest", 3),
    TEMPERATURE("temperature", 3),
    QUEST("quest", 3),
    WORK("work", 3),
    NEWS("news", 4),
    GENERAL("general", 5);

    public static final String NAMESPACE = "mcaconversations";

    private final String key;
    private final int rankClass;

    AttentionCategory(String key, int rankClass) {
        this.key = key;
        this.rankClass = rankClass;
    }

    /** The wire and file key, also the icon's file name. */
    public String key() {
        return key;
    }

    /** {@code mcaconversations:<key>}, the id data files name. */
    public String id() {
        return NAMESPACE + ":" + key;
    }

    /** Lower is more important. */
    public int rankClass() {
        return rankClass;
    }

    /** The label this category shows when its source allows a category preview. */
    public String labelKey() {
        return "gui.mcaconversations.signal." + key;
    }

    /** The label any generic preview shows, whatever the category behind it. */
    public static String genericLabelKey() {
        return "gui.mcaconversations.signal.generic";
    }

    /** {@code textures/gui/conversation_signals/<key>.png} in this mod's namespace. */
    public String iconPath() {
        return "textures/gui/conversation_signals/" + key + ".png";
    }

    public static Optional<AttentionCategory> byId(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if (value.startsWith(NAMESPACE + ":")) {
            value = value.substring(NAMESPACE.length() + 1);
        }
        for (AttentionCategory category : values()) {
            if (category.key.equals(value)) {
                return Optional.of(category);
            }
        }
        return Optional.empty();
    }
}
