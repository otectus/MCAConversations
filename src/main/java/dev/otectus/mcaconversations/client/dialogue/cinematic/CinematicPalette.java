package dev.otectus.mcaconversations.client.dialogue.cinematic;

/**
 * Color tokens for the CINEMATIC medieval-fantasy RPG dialogue interface.
 *
 * <p>Kept pure (no OpenGL or Minecraft client imports) so unit tests can inspect and assert
 * contrast and alpha scaling directly.
 */
public final class CinematicPalette {

    private CinematicPalette() {
    }

    /** Crisp dark sepia-ink drawn on warm parchment (no drop shadow for clean readability). */
    public static final int PARCHMENT_INK = 0xFF302D29;
    public static final int PARCHMENT_INK_MUTED = 0xFF68513A;

    /** Ivory and sand for speaker nameplate and active emphasis. */
    public static final int SPEAKER_GOLD = 0xFFE3DFD4;
    public static final int GOLD_ACCENT = 0xFFD0BFA0;
    public static final int GOLD_MUTED = 0xFFD0BFA0;
    public static final int GOLD_DIVIDER = 0xAA55595C;
    public static final int GOLD_DIVIDER_FADE = 0x1855595C;

    /** Light text tones on slate panels. */
    public static final int TEXT_PRIMARY = 0xFFE3DFD4;
    public static final int TEXT_FOCUSED = 0xFFF7F4E9;
    public static final int TEXT_MUTED = 0xFFBDBAB1;
    public static final int TEXT_DISABLED = 0xFF929497;

    /** Muted brass selection and badge highlights (preserved field names for ABI parity). */
    public static final int CYAN_ACCENT = 0xFFC7B58E;
    public static final int CYAN_TEXT = 0xFFD0BFA0;
    public static final int BADGE_NEW_BG = 0xCC242629;
    public static final int BADGE_NEW_BORDER = 0xFFACBBC7;
    public static final int BADGE_ACTIVE_BG = 0xCC242629;
    public static final int BADGE_ACTIVE_BORDER = 0xFF9A896B;
    public static final int BADGE_CRIME_BG = 0xCC4A161C;
    public static final int BADGE_CRIME_BORDER = 0xFFD69D96;
    public static final int BADGE_CONTEXT_BG = 0xCC242629;
    public static final int BADGE_CONTEXT_BORDER = 0xFF9A896B;
    public static final int BADGE_LAW_BG = 0xCC18442C;
    public static final int BADGE_LAW_BORDER = 0xFF9DAB94;
    public static final int LAW_TEXT = 0xFFB2C3A9;
    public static final int CRIME_TEXT = 0xFFDFA9A2;

    public static final int CATEGORY_NOTCH = 0xFFB3A282;
    public static final int PLAQUE = 0xEE242629;

    /** Scrollbar track and subtle background accents. */
    public static final int SCROLL_TRACK_BG = 0xCC181A1C;
    public static final int SCROLL_TRACK_EDGE = 0xFF34373B;
    public static final int PARCHMENT_SCROLL_TRACK = 0x4455595C;
    public static final int PARCHMENT_SCROLL_THUMB = 0xCC55595C;

    /** Toast / group indicator pill fills. */
    public static final int TOAST_BG = 0xE6242629;
    public static final int TOAST_BORDER = 0xFF55595C;

    /** Scales an ARGB color's existing alpha by {@code alpha} in [0, 1]. */
    public static int withAlpha(int argb, float alpha) {
        int baseAlpha = (argb >>> 24) & 0xFF;
        int scaled = Math.round(Math.max(0.0F, Math.min(1.0F, alpha)) * baseAlpha);
        return (scaled << 24) | (argb & 0x00FFFFFF);
    }
}
