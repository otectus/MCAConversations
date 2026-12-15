package dev.otectus.mcaconversations.client.dialogue.emotion;

import dev.otectus.mcaconversations.McaConversationsConfig.QuestionReveal;

/**
 * Pure deterministic typewriter schedule supporting emotion-specific pacing, punctuation pauses,
 * deterministic variance, and soft duration caps.
 */
public final class EmotionTypewriter {

    private static final float BASE_NORMAL_CHARS_PER_TICK = 2.0F;
    private static final float BASE_FAST_CHARS_PER_TICK = 4.0F;
    private static final float NORMAL_SOFT_CAP_TICKS = 90.0F;
    private static final float FAST_SOFT_CAP_TICKS = 35.0F;

    private final int totalCodePoints;
    private final float[] revealTickAt;
    private final float totalDurationTicks;

    private EmotionTypewriter(int totalCodePoints, float[] revealTickAt, float totalDurationTicks) {
        this.totalCodePoints = Math.max(0, totalCodePoints);
        this.revealTickAt = revealTickAt;
        this.totalDurationTicks = totalDurationTicks;
    }

    public static EmotionTypewriter build(
            EmotionMarkupParser.ParsedDialogue parsed,
            QuestionReveal mode,
            double speedMultiplier,
            boolean emotionPacingEnabled,
            long lineSeed) {
        int total = parsed == null ? 0 : Math.max(0, parsed.codePointCount());
        if (total <= 0 || mode == null || mode == QuestionReveal.OFF) {
            return new EmotionTypewriter(total, new float[0], 0.0F);
        }
        double safeMult = Double.isFinite(speedMultiplier)
                ? Math.max(0.5D, Math.min(3.0D, speedMultiplier))
                : 1.0D;
        float baseCharsPerTick = (mode == QuestionReveal.NORMAL
                ? BASE_NORMAL_CHARS_PER_TICK : BASE_FAST_CHARS_PER_TICK) * (float) safeMult;
        float baseTickPerChar = 1.0F / baseCharsPerTick;

        String plain = parsed.plainText();
        EmotionProfile[] profilesByCp = mapProfilesByCodePoint(parsed, total);

        float[] times = new float[total];
        float cursor = 0.0F;
        int utfIdx = 0;
        int prevCp = 0;
        for (int cpIdx = 0; cpIdx < total; cpIdx++) {
            int cp = plain.codePointAt(utfIdx);
            int nextUtfIdx = utfIdx + Character.charCount(cp);
            int nextCp = nextUtfIdx < plain.length() ? plain.codePointAt(nextUtfIdx) : 0;

            times[cpIdx] = cursor;

            EmotionProfile profile = emotionPacingEnabled ? profilesByCp[cpIdx] : EmotionProfile.NORMAL;
            float speedFactor = profile.typewriterSpeed();
            float step = baseTickPerChar / speedFactor;

            if (emotionPacingEnabled && profile.jitterVariance() > 0.0F) {
                float hashUnit = deterministicSignedUnit(lineSeed, cpIdx);
                step *= Math.max(0.45F, 1.0F + hashUnit * profile.jitterVariance());
            }

            if (Character.isWhitespace(cp)) {
                step *= 0.45F;
            } else if (emotionPacingEnabled) {
                step += punctuationPause(cp, prevCp, nextCp, profile, baseTickPerChar);
            }

            cursor += Math.max(0.05F, step);
            prevCp = cp;
            utfIdx = nextUtfIdx;
        }

        float softCap = (mode == QuestionReveal.NORMAL ? NORMAL_SOFT_CAP_TICKS : FAST_SOFT_CAP_TICKS)
                / (float) safeMult;
        if (cursor > softCap && cursor > 1.0F) {
            float scale = softCap / cursor;
            for (int i = 0; i < total; i++) {
                times[i] *= scale;
            }
            cursor = softCap;
        }
        return new EmotionTypewriter(total, times, Math.max(1.0F, cursor));
    }

    public int totalCodePoints() {
        return totalCodePoints;
    }

    public float totalDurationTicks() {
        return totalDurationTicks;
    }

    public boolean isInstant() {
        return totalDurationTicks <= 0.0F || revealTickAt.length == 0;
    }

    public boolean isComplete(float elapsedTicks) {
        return isInstant() || elapsedTicks >= totalDurationTicks;
    }

    /** Number of code points visible at {@code elapsedTicks}, in {@code [0, totalCodePoints()]}. */
    public int visibleCodePoints(float elapsedTicks) {
        if (isInstant() || elapsedTicks >= totalDurationTicks) {
            return totalCodePoints;
        }
        if (elapsedTicks < 0.0F) {
            return 0;
        }
        int lo = 0;
        int hi = revealTickAt.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (revealTickAt[mid] <= elapsedTicks) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    /** Seconds elapsed since glyph {@code logicalIndex} became visible (0 when instant). */
    public float glyphAgeSeconds(int logicalIndex, float elapsedTicks) {
        if (logicalIndex < 0 || logicalIndex >= revealTickAt.length) {
            return 0.0F;
        }
        if (isInstant()) {
            return Math.max(0.0F, elapsedTicks) / 20.0F;
        }
        return Math.max(0.0F, (elapsedTicks - revealTickAt[logicalIndex]) / 20.0F);
    }

    public float revealTickFor(int logicalIndex) {
        if (logicalIndex < 0 || logicalIndex >= revealTickAt.length) {
            return 0.0F;
        }
        return revealTickAt[logicalIndex];
    }

    private static EmotionProfile[] mapProfilesByCodePoint(
            EmotionMarkupParser.ParsedDialogue parsed, int total) {
        EmotionProfile[] result = new EmotionProfile[total];
        java.util.Arrays.fill(result, EmotionProfile.NORMAL);
        for (EmotionMarkupParser.StyledSpan span : parsed.spans()) {
            EmotionProfile profile = span.profile();
            int start = Math.max(0, span.startCodePoint());
            int end = Math.min(total, span.endCodePoint());
            for (int i = start; i < end; i++) {
                result[i] = profile;
            }
        }
        return result;
    }

    private static float punctuationPause(
            int cp, int prevCp, int nextCp, EmotionProfile profile, float baseTickPerChar) {
        // Avoid triple-pausing across "..." ellipses; pause only on the final dot.
        if (cp == '.' && nextCp == '.') {
            return 0.0F;
        }
        float pauseWeight = 0.0F;
        if (cp == '.' || cp == '!' || cp == '?' || cp == '\u3002' || cp == '\uFF01'
                || cp == '\uFF1F' || cp == '\u2026') {
            pauseWeight = 3.2F;
            if (cp == '.' && prevCp == '.') {
                pauseWeight = 3.8F;
            }
        } else if (cp == ',' || cp == ';' || cp == ':' || cp == '\u2014' || cp == '\u2013'
                || cp == '\u3001' || cp == '\uFF1B' || cp == '\uFF1A') {
            pauseWeight = 1.6F;
        }
        if (pauseWeight <= 0.0F) {
            return 0.0F;
        }
        return baseTickPerChar * pauseWeight * profile.punctuationPause();
    }

    /** SplitMix64 deterministic hash in [-1, 1] keyed by line seed and glyph index. */
    static float deterministicSignedUnit(long seed, int index) {
        long z = seed ^ (index * 0x9E3779B97F4A7C15L);
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z = z ^ (z >>> 31);
        long bits = (z >>> 40) & 0xFFFFFFL;
        return (bits / (float) 0x7FFFFF) - 1.0F;
    }
}
