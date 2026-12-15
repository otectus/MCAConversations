package dev.otectus.mcaconversations.client.dialogue;

/** Shared response card colors. Surface textures still follow the active pack. */
public final class ConversationPalette {

    private ConversationPalette() {
    }

    public static final int TEXT = 0xFFE3DFD4;
    public static final int TEXT_MUTED = 0xFFBDBAB1;
    public static final int SPEAKER_NAME = 0xFFE3DFD4;

    public static final int SELECTION_FOCUSED = 0xFF797C7B;
    public static final int SELECTION_LOCKED = 0xFFC7B58E;
    public static final int SELECTION_INNER = 0xFF41454A;
    public static final int PANEL_EDGE = 0xFF181A1C;
    public static final int SHADE = 0xFF000000;
    public static final int SHADE_CLEAR = 0x00000000;

    public static final int SCROLL_TRACK = 0xFF181A1C;
    public static final int SCROLL_THUMB = 0xFF55595C;
    public static final int SCROLL_THUMB_FACE = 0xFF797C7B;
    public static final int WELL = 0xFF181A1C;
    public static final int WELL_EDGE = 0xFF55595C;

    /**
     * Flat backing for the responsive card body. 1.20.1 has no equivalent of the 1.21 menu texture
     * the NeoForge build tints, so the body is a translucent dark fill that lands on the same
     * darkness the tinted texture averages to, and the world stays visible through it.
     */
    public static final int PANEL_BACKING = 0xEE242629;

    /** Darker recess behind the answer list, the same step down the list tint gives the texture. */
    public static final int LIST_BACKING = 0xEE181A1C;

    /** Scales an ARGB colour's existing alpha by {@code alpha}, never brightening it. */
    public static int withAlpha(int color, float alpha) {
        int original = color >>> 24;
        int scaled = Math.round(Math.max(0.0F, Math.min(1.0F, alpha)) * original);
        return (scaled << 24) | (color & 0x00FFFFFF);
    }
}
