package dev.otectus.mcaconversations.client.dialogue.emotion;

import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Immutable presentation profile for one dialogue emotion (color, typography, animation, cadence).
 *
 * <p>Kept pure (no OpenGL or Minecraft client rendering dependencies) so unit tests can verify
 * contrast ratios, defaults, resource-pack overrides, and layout stability directly.
 */
public record EmotionProfile(
        String id,
        int darkColorRgb,
        int lightColorRgb,
        Boolean bold,
        Boolean italic,
        Boolean underlined,
        float alpha,
        float scale,
        AnimationKind animation,
        float amplitudeX,
        float amplitudeY,
        float speed,
        float phaseStep,
        float pulseStrength,
        float durationSeconds,
        float typewriterSpeed,
        float jitterVariance,
        float punctuationPause
) {

    /** Sentinel RGB value meaning "inherit the active surface's default ink/text color". */
    public static final int INHERIT_COLOR = -1;

    /** Canonical dark panel background used for WCAG contrast adaptation. */
    public static final int DARK_SURFACE_RGB = 0x242629;

    /** Canonical light parchment background used for WCAG contrast adaptation. */
    public static final int LIGHT_SURFACE_RGB = 0xE6D6BC;

    /** Surface luminance context, used to choose legible dark-mode vs light-parchment colors. */
    public enum SurfaceTone {
        DARK,
        LIGHT
    }

    /** Supported restrained glyph motion styles. */
    public enum AnimationKind {
        NONE,
        WAVE,
        BOUNCE,
        SHAKE,
        TREMBLE,
        IMPACT,
        DROOP,
        SHIVER,
        FLICKER,
        SWAY,
        HUSH;

        public static AnimationKind parse(String raw) {
            if (raw == null || raw.isBlank()) {
                return NONE;
            }
            String normalized = raw.trim().toUpperCase(java.util.Locale.ROOT);
            for (AnimationKind kind : values()) {
                if (kind.name().equals(normalized)) {
                    return kind;
                }
            }
            return NONE;
        }
    }

    public static final EmotionProfile NORMAL = new EmotionProfile(
            "normal",
            INHERIT_COLOR,
            INHERIT_COLOR,
            Boolean.FALSE,
            Boolean.FALSE,
            Boolean.FALSE,
            1.0F,
            1.0F,
            AnimationKind.NONE,
            0.0F,
            0.0F,
            1.0F,
            0.0F,
            0.0F,
            0.0F,
            1.0F,
            0.05F,
            1.0F
    );

    public EmotionProfile {
        id = id == null || id.isBlank() ? "normal" : id.trim().toLowerCase(java.util.Locale.ROOT);
        darkColorRgb = darkColorRgb < 0 ? INHERIT_COLOR : (darkColorRgb & 0x00FFFFFF);
        lightColorRgb = lightColorRgb < 0 ? INHERIT_COLOR : (lightColorRgb & 0x00FFFFFF);
        alpha = clamp(alpha, 0.25F, 1.0F);
        scale = clamp(scale, 0.85F, 1.12F);
        animation = animation == null ? AnimationKind.NONE : animation;
        amplitudeX = clamp(amplitudeX, 0.0F, 1.8F);
        amplitudeY = clamp(amplitudeY, 0.0F, 1.8F);
        speed = clamp(speed, 0.0F, 40.0F);
        phaseStep = clamp(phaseStep, 0.0F, 6.28F);
        pulseStrength = clamp(pulseStrength, 0.0F, 0.45F);
        durationSeconds = clamp(durationSeconds, 0.0F, 60.0F);
        typewriterSpeed = clamp(typewriterSpeed, 0.40F, 2.20F);
        jitterVariance = clamp(jitterVariance, 0.0F, 0.50F);
        punctuationPause = clamp(punctuationPause, 0.50F, 2.0F);
    }

    public boolean isNormal() {
        return "normal".equals(id);
    }

    public boolean hasAnimation() {
        return animation != AnimationKind.NONE
                && (amplitudeX > 0.001F || amplitudeY > 0.001F || pulseStrength > 0.001F
                || Math.abs(scale - 1.0F) > 0.001F);
    }

    /** Returns the surface-adapted RGB color, or {@link #INHERIT_COLOR} when inheriting. */
    public int colorFor(SurfaceTone tone) {
        return tone == SurfaceTone.LIGHT ? lightColorRgb : darkColorRgb;
    }

    /** Applies static color and typography (bold/italic/underline) while preserving all existing Style metadata. */
    public Style applyStaticStyle(Style base, SurfaceTone tone, boolean allowColorOverride) {
        Style out = base == null ? Style.EMPTY : base;
        if (allowColorOverride) {
            int rgb = colorFor(tone);
            if (rgb >= 0) {
                out = out.withColor(TextColor.fromRgb(rgb));
            }
        }
        if (Boolean.TRUE.equals(bold)) {
            out = out.withBold(true);
        }
        if (Boolean.TRUE.equals(italic)) {
            out = out.withItalic(true);
        }
        if (Boolean.TRUE.equals(underlined)) {
            out = out.withUnderlined(true);
        }
        return out;
    }

    /** Built-in default profiles covering normal + all 14 Townstead/Conversations emotions. */
    public static Map<String, EmotionProfile> defaults() {
        Map<String, EmotionProfile> map = new LinkedHashMap<>();
        put(map, NORMAL);
        put(map, new EmotionProfile("happy", 0xE8C97A, 0x7D5210, false, false, false,
                1.0F, 1.0F, AnimationKind.WAVE, 0.0F, 0.75F, 3.4F, 0.45F, 0.04F, 0.0F, 1.10F, 0.08F, 0.95F));
        put(map, new EmotionProfile("excited", 0xF4D06F, 0x8C4A08, true, false, false,
                1.0F, 1.03F, AnimationKind.BOUNCE, 0.0F, 1.10F, 6.2F, 0.55F, 0.06F, 0.0F, 1.45F, 0.12F, 0.75F));
        put(map, new EmotionProfile("angry", 0xE07A6B, 0x8B231A, true, false, false,
                1.0F, 1.02F, AnimationKind.SHAKE, 0.70F, 0.55F, 22.0F, 1.30F, 0.05F, 0.0F, 1.25F, 0.10F, 0.80F));
        put(map, new EmotionProfile("yell", 0xF08A66, 0x7F1912, true, false, false,
                1.0F, 1.08F, AnimationKind.IMPACT, 0.55F, 0.75F, 18.0F, 0.90F, 0.14F, 0.85F, 1.60F, 0.08F, 0.65F));
        put(map, new EmotionProfile("sad", 0x92ADC8, 0x2F4C6E, false, true, false,
                1.0F, 1.0F, AnimationKind.DROOP, 0.0F, 0.65F, 1.5F, 0.30F, 0.0F, 0.0F, 0.70F, 0.12F, 1.35F));
        put(map, new EmotionProfile("scared", 0xC7BEE0, 0x4B3E6D, false, true, false,
                1.0F, 1.0F, AnimationKind.TREMBLE, 0.65F, 0.65F, 26.0F, 1.70F, 0.04F, 0.0F, 1.15F, 0.30F, 1.10F));
        put(map, new EmotionProfile("nervous", 0xD7C496, 0x695322, false, true, false,
                1.0F, 1.0F, AnimationKind.TREMBLE, 0.55F, 0.35F, 19.0F, 1.40F, 0.02F, 0.0F, 0.88F, 0.35F, 1.25F));
        put(map, new EmotionProfile("whisper", 0xA7A8AD, 0x5F564B, false, true, false,
                0.78F, 0.94F, AnimationKind.HUSH, 0.25F, 0.25F, 1.6F, 0.35F, 0.05F, 0.0F, 0.72F, 0.14F, 1.30F));
        put(map, new EmotionProfile("sleepy", 0xA9AFC4, 0x494D61, false, true, false,
                0.85F, 1.0F, AnimationKind.DROOP, 0.0F, 0.80F, 1.1F, 0.25F, 0.04F, 0.0F, 0.58F, 0.25F, 1.50F));
        put(map, new EmotionProfile("flirty", 0xE5A4B4, 0x842E4C, false, true, false,
                1.0F, 1.0F, AnimationKind.WAVE, 0.0F, 0.70F, 2.8F, 0.50F, 0.05F, 0.0F, 0.95F, 0.10F, 1.10F));
        put(map, new EmotionProfile("mysterious", 0xB29AD6, 0x4F2E75, false, true, false,
                1.0F, 1.0F, AnimationKind.WAVE, 0.0F, 0.55F, 2.0F, 0.40F, 0.15F, 0.0F, 0.75F, 0.16F, 1.35F));
        put(map, new EmotionProfile("frozen", 0x9CD4E8, 0x1B5E78, false, false, false,
                1.0F, 1.0F, AnimationKind.SHIVER, 0.60F, 0.20F, 28.0F, 0.90F, 0.12F, 0.0F, 0.78F, 0.22F, 1.15F));
        put(map, new EmotionProfile("burning", 0xF29F5C, 0x993B0C, true, false, false,
                1.0F, 1.0F, AnimationKind.FLICKER, 0.30F, 0.70F, 9.5F, 0.65F, 0.16F, 0.0F, 1.20F, 0.15F, 0.85F));
        put(map, new EmotionProfile("drunk", 0xC6B47B, 0x685219, false, true, false,
                1.0F, 1.0F, AnimationKind.SWAY, 0.85F, 0.65F, 2.2F, 0.75F, 0.04F, 0.0F, 0.68F, 0.40F, 1.30F));
        return Collections.unmodifiableMap(map);
    }

    private static void put(Map<String, EmotionProfile> map, EmotionProfile profile) {
        map.put(profile.id(), profile);
    }

    /** WCAG 2.1 relative luminance for 24-bit RGB. */
    public static double relativeLuminance(int rgb) {
        double r = linearize(((rgb >> 16) & 0xFF) / 255.0D);
        double g = linearize(((rgb >> 8) & 0xFF) / 255.0D);
        double b = linearize((rgb & 0xFF) / 255.0D);
        return 0.2126D * r + 0.7152D * g + 0.0722D * b;
    }

    /** WCAG 2.1 contrast ratio between two 24-bit RGB colors (1.0 .. 21.0). */
    public static double contrastRatio(int rgbA, int rgbB) {
        double la = relativeLuminance(rgbA);
        double lb = relativeLuminance(rgbB);
        double lighter = Math.max(la, lb);
        double darker = Math.min(la, lb);
        return (lighter + 0.05D) / (darker + 0.05D);
    }

    /**
     * Adapts a single author-supplied RGB color to reach at least 4.5:1 contrast against the given
     * surface while preserving hue as faithfully as possible.
     */
    public static int adaptForSurface(int rgb, SurfaceTone tone) {
        if (rgb < 0) {
            return INHERIT_COLOR;
        }
        int baseRgb = rgb & 0x00FFFFFF;
        int bg = tone == SurfaceTone.LIGHT ? LIGHT_SURFACE_RGB : DARK_SURFACE_RGB;
        if (contrastRatio(baseRgb, bg) >= 4.5D) {
            return baseRgb;
        }
        int target = tone == SurfaceTone.LIGHT ? 0x1E1A16 : 0xF4EFE6;
        int r0 = (baseRgb >> 16) & 0xFF;
        int g0 = (baseRgb >> 8) & 0xFF;
        int b0 = baseRgb & 0xFF;
        int rt = (target >> 16) & 0xFF;
        int gt = (target >> 8) & 0xFF;
        int bt = target & 0xFF;
        for (int step = 1; step <= 24; step++) {
            float t = step / 24.0F;
            int candidate = (Math.round(r0 + (rt - r0) * t) << 16)
                    | (Math.round(g0 + (gt - g0) * t) << 8)
                    | Math.round(b0 + (bt - b0) * t);
            if (contrastRatio(candidate, bg) >= 4.5D) {
                return candidate;
            }
        }
        return target;
    }

    private static double linearize(double channel) {
        return channel <= 0.03928D ? channel / 12.92D : Math.pow((channel + 0.055D) / 1.055D, 2.4D);
    }

    private static float clamp(float value, float min, float max) {
        if (!Float.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
