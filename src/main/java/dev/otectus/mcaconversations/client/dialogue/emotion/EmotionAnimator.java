package dev.otectus.mcaconversations.client.dialogue.emotion;

import dev.otectus.mcaconversations.McaConversationsConfig.MotionMode;

/**
 * Pure per-glyph animation evaluator with strict displacement clamps, motion accessibility scaling,
 * and smooth finite-duration settle-to-rest envelopes.
 */
public final class EmotionAnimator {

    public record GlyphTransform(
            float dx,
            float dy,
            float scale,
            float alphaMultiplier,
            float brightnessDelta
    ) {
        public static final GlyphTransform IDENTITY = new GlyphTransform(0.0F, 0.0F, 1.0F, 1.0F, 0.0F);
    }

    private static final float MAX_DX = 1.8F;
    private static final float MAX_DY = 2.0F;
    private static final float MIN_SCALE = 0.90F;
    private static final float MAX_SCALE = 1.08F;

    private EmotionAnimator() {
    }

    public static GlyphTransform evaluate(
            EmotionProfile profile,
            int glyphIndex,
            float timeSeconds,
            float lineElapsedSeconds,
            float glyphAgeSeconds,
            float intensity,
            MotionMode motion,
            float maxDurationSeconds) {
        if (profile == null || motion == null || motion == MotionMode.OFF
                || !profile.hasAnimation() || intensity <= 0.001F) {
            return GlyphTransform.IDENTITY;
        }
        float effectiveMaxDuration = resolveDuration(profile, maxDurationSeconds);
        float envelope = durationEnvelope(profile, lineElapsedSeconds, glyphAgeSeconds, effectiveMaxDuration);
        if (envelope <= 0.001F) {
            return GlyphTransform.IDENTITY;
        }

        float motionScale = motion == MotionMode.REDUCED ? 0.40F : 1.0F;
        float speedScale = motion == MotionMode.REDUCED ? 0.70F : 1.0F;
        float ampScale = clamp(intensity, 0.0F, 1.5F) * motionScale * envelope;
        float t = Math.max(0.0F, timeSeconds) * speedScale;
        float age = Math.max(0.0F, glyphAgeSeconds);

        float ampX = profile.amplitudeX() * ampScale;
        float ampY = profile.amplitudeY() * ampScale;
        float speed = profile.speed();
        float phase = glyphIndex * profile.phaseStep();
        float pulse = profile.pulseStrength() * Math.min(1.2F, intensity) * motionScale * envelope;

        float dx = 0.0F;
        float dy = 0.0F;
        float scale = 1.0F;
        float alphaMult = profile.alpha();
        float brightness = 0.0F;

        switch (profile.animation()) {
            case NONE -> {
                return GlyphTransform.IDENTITY;
            }
            case WAVE -> {
                dy = (float) Math.sin(t * speed + phase) * ampY;
                brightness = pulse * (float) Math.sin(t * (speed * 0.65F) + phase);
            }
            case BOUNCE -> {
                dy = -(float) Math.abs(Math.sin(t * speed + phase)) * ampY;
                scale = 1.0F + (profile.scale() - 1.0F) * ampScale;
                brightness = pulse * (float) Math.abs(Math.sin(t * (speed * 0.5F) + phase));
            }
            case SHAKE -> {
                dx = (float) (Math.sin(t * speed + phase) * Math.cos(t * 7.3F + glyphIndex * 1.9F)) * ampX;
                dy = (float) Math.cos(t * (speed * 0.83F) + glyphIndex * 2.3F) * ampY;
                scale = 1.0F + (profile.scale() - 1.0F) * ampScale;
                brightness = pulse * 0.5F * (1.0F + (float) Math.sin(t * 10.0F + glyphIndex));
            }
            case TREMBLE -> {
                float gate = 0.65F + 0.35F * (float) Math.sin(t * 2.4F + glyphIndex * 0.7F);
                dx = (float) Math.sin(t * speed + glyphIndex * 1.7F) * ampX * gate;
                dy = (float) Math.cos(t * (speed * 1.13F) + glyphIndex * 2.9F) * ampY * gate;
                brightness = pulse * (float) Math.sin(t * 6.0F + glyphIndex);
            }
            case IMPACT -> {
                float decay = (float) Math.exp(-5.2D * age);
                dx = (float) Math.sin(age * (speed * 1.25F) + phase) * ampX * decay;
                dy = -(float) Math.abs(Math.sin(age * speed)) * ampY * 1.25F * decay;
                scale = 1.0F + (profile.scale() - 1.0F) * ampScale * (0.45F + 0.75F * decay);
                brightness = pulse * decay;
            }
            case DROOP -> {
                dy = (0.5F + 0.5F * (float) Math.sin(t * speed + phase)) * ampY;
                alphaMult = lerp(1.0F, profile.alpha(), envelope);
                brightness = -pulse * 0.35F;
            }
            case SHIVER -> {
                dx = (float) Math.sin(t * speed + phase) * ampX;
                dy = (float) Math.sin(t * (speed * 0.5F) + glyphIndex * 1.1F) * ampY;
                brightness = pulse * (0.5F + 0.5F * (float) Math.sin(t * 4.2F + glyphIndex * 0.6F));
            }
            case FLICKER -> {
                dx = (float) Math.sin(t * (speed * 0.6F) + phase) * ampX;
                dy = -(float) Math.abs(Math.sin(t * speed + glyphIndex * 0.8F)) * ampY * 0.75F;
                brightness = pulse * (float) Math.sin(t * 8.5F + glyphIndex * 1.3F);
            }
            case SWAY -> {
                dx = (float) Math.sin(t * speed + phase) * ampX;
                dy = (float) Math.sin(t * (speed * 0.7F) + glyphIndex * 0.55F) * ampY;
                brightness = pulse * (float) Math.sin(t * 1.8F + phase);
            }
            case HUSH -> {
                dx = (float) Math.sin(t * speed + phase) * ampX;
                dy = (float) Math.cos(t * (speed * 0.8F) + glyphIndex * 0.4F) * ampY;
                scale = 1.0F + (profile.scale() - 1.0F) * Math.min(1.0F, motionScale * envelope);
                alphaMult = lerp(1.0F, profile.alpha(), envelope)
                        * (1.0F - pulse * (0.5F + 0.5F * (float) Math.sin(t * 2.0F + glyphIndex * 0.3F)));
            }
        }

        return new GlyphTransform(
                clamp(dx, -MAX_DX, MAX_DX),
                clamp(dy, -MAX_DY, MAX_DY),
                clamp(scale, MIN_SCALE, MAX_SCALE),
                clamp(alphaMult, 0.25F, 1.0F),
                clamp(brightness, -0.35F, 0.35F));
    }

    /** True when all glyph animations for this profile have settled cleanly to rest. */
    public static boolean isSettled(
            EmotionProfile profile,
            float lineElapsedSeconds,
            MotionMode motion,
            float maxDurationSeconds) {
        if (profile == null || motion == null || motion == MotionMode.OFF || !profile.hasAnimation()) {
            return true;
        }
        float effectiveMax = resolveDuration(profile, maxDurationSeconds);
        if (effectiveMax <= 0.0F) {
            return false;
        }
        // Impact glyphs start animating as revealed; allow an extra 1.5s grace beyond max for trailing glyphs.
        float limit = profile.animation() == EmotionProfile.AnimationKind.IMPACT
                ? effectiveMax + 1.5F
                : effectiveMax;
        return lineElapsedSeconds >= limit;
    }

    /** Applies a subtle brightness shift to an ARGB color without altering alpha or blowing out channels. */
    public static int applyBrightness(int argb, float delta) {
        if (Math.abs(delta) < 0.005F) {
            return argb;
        }
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        if (delta > 0.0F) {
            r = Math.round(r + (255 - r) * delta);
            g = Math.round(g + (255 - g) * delta);
            b = Math.round(b + (255 - b) * delta);
        } else {
            float k = 1.0F + delta;
            r = Math.round(r * k);
            g = Math.round(g * k);
            b = Math.round(b * k);
        }
        return (a << 24)
                | (clampInt(r, 0, 255) << 16)
                | (clampInt(g, 0, 255) << 8)
                | clampInt(b, 0, 255);
    }

    private static float resolveDuration(EmotionProfile profile, float maxDurationSeconds) {
        float profileDuration = profile.durationSeconds();
        if (profile.animation() == EmotionProfile.AnimationKind.IMPACT) {
            float impactDur = profileDuration > 0.0F ? profileDuration : 0.85F;
            return maxDurationSeconds > 0.0F ? Math.min(impactDur, maxDurationSeconds) : impactDur;
        }
        if (profileDuration > 0.0F && maxDurationSeconds > 0.0F) {
            return Math.min(profileDuration, maxDurationSeconds);
        }
        return profileDuration > 0.0F ? profileDuration : maxDurationSeconds;
    }

    private static float durationEnvelope(
            EmotionProfile profile, float lineElapsedSeconds, float glyphAgeSeconds, float effectiveMax) {
        if (profile.animation() == EmotionProfile.AnimationKind.IMPACT) {
            if (glyphAgeSeconds < 0.0F || glyphAgeSeconds >= effectiveMax) {
                return 0.0F;
            }
            return 1.0F;
        }
        if (effectiveMax <= 0.0F) {
            return 1.0F;
        }
        if (lineElapsedSeconds >= effectiveMax) {
            return 0.0F;
        }
        float fade = Math.min(0.45F, effectiveMax * 0.25F);
        if (fade <= 0.001F || lineElapsedSeconds <= effectiveMax - fade) {
            return 1.0F;
        }
        float progress = clamp((lineElapsedSeconds - (effectiveMax - fade)) / fade, 0.0F, 1.0F);
        return 0.5F * (1.0F + (float) Math.cos(Math.PI * progress));
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp(float value, float min, float max) {
        if (!Float.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
