package dev.otectus.mcaconversations.client.dialogue.emotion;

import dev.otectus.mcaconversations.McaConversationsConfig.MotionMode;
import dev.otectus.mcaconversations.McaConversationsConfig.QuestionReveal;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EmotionLayoutAndTypewriterTest {

    private static final EmotionLineLayout.GlyphMetrics FIXED_METRICS =
            (cp, style) -> Character.isWhitespace(cp) ? 4.0F : 6.0F;

    @Test
    void pureLayoutWrapsLongMultiEmotionTextWithoutReflowAndWithBoundedGlyphOffsets() {
        String raw = "<happy>Good morning, traveler!</happy> <nervous>Wait—did you hear someone near the creek?</nervous> "
                + "<yell>STAND BACK!</yell> <whisper>Just testing long multi-emotion wrapping across lines.</whisper>";
        EmotionMarkupParser.ParsedDialogue parsed = EmotionMarkupParser.parse(raw);

        EmotionLineLayout layout = EmotionLineLayout.buildPure(
                parsed, 96, FIXED_METRICS, EmotionProfile.SurfaceTone.DARK,
                true, QuestionReveal.NORMAL, 1.0D, true, 42L);

        assertTrue(layout.lines().size() >= 3, "expected multi-line wrap at width 96");
        List<Float> initialBaseX = layout.lines().stream()
                .flatMap(line -> line.glyphs().stream())
                .map(EmotionLineLayout.Glyph::baseX)
                .toList();
        assertFalse(initialBaseX.isEmpty());

        for (EmotionLineLayout.Line line : layout.lines()) {
            float prevX = -1.0F;
            for (EmotionLineLayout.Glyph g : line.glyphs()) {
                assertTrue(g.baseX() >= prevX, "glyph layout order regressed");
                prevX = g.baseX();
                EmotionAnimator.GlyphTransform full = EmotionAnimator.evaluate(
                        g.profile(), g.logicalIndex(), 1.25F, 0.8F, 0.35F, 1.0F, MotionMode.FULL, 6.0F);
                EmotionAnimator.GlyphTransform reduced = EmotionAnimator.evaluate(
                        g.profile(), g.logicalIndex(), 1.25F, 0.8F, 0.35F, 1.0F, MotionMode.REDUCED, 6.0F);
                EmotionAnimator.GlyphTransform off = EmotionAnimator.evaluate(
                        g.profile(), g.logicalIndex(), 1.25F, 0.8F, 0.35F, 1.0F, MotionMode.OFF, 6.0F);

                assertTrue(Math.abs(full.dx()) <= 1.801F && Math.abs(full.dy()) <= 2.001F);
                assertTrue(full.scale() >= 0.899F && full.scale() <= 1.081F);
                assertTrue(Math.abs(reduced.dx()) <= 1.8F * 0.40F + 0.001F);
                assertTrue(Math.abs(reduced.dy()) <= 2.0F * 0.40F + 0.001F);
                assertEquals(EmotionAnimator.GlyphTransform.IDENTITY, off);
            }
        }
        // Verify REDUCED peak amplitude stays dampened compared to FULL peak across a time cycle.
        EmotionProfile angry = EmotionProfileRegistry.get("angry");
        float fullPeakY = 0.0F;
        float reducedPeakY = 0.0F;
        for (int step = 0; step < 40; step++) {
            float t = step * 0.05F;
            fullPeakY = Math.max(fullPeakY, Math.abs(EmotionAnimator.evaluate(
                    angry, 2, t, t, t, 1.0F, MotionMode.FULL, 6.0F).dy()));
            reducedPeakY = Math.max(reducedPeakY, Math.abs(EmotionAnimator.evaluate(
                    angry, 2, t, t, t, 1.0F, MotionMode.REDUCED, 6.0F).dy()));
        }
        assertTrue(reducedPeakY <= fullPeakY * 0.45F && fullPeakY > 0.1F,
                "reduced peak (" + reducedPeakY + ") should stay below 45% of full peak (" + fullPeakY + ")");
        assertEquals(parsed.plainText().replace(" ", "").length(),
                layout.lines().stream().mapToInt(l -> l.glyphs().stream()
                        .filter(g -> !Character.isWhitespace(g.codePoint())).mapToInt(g -> 1).sum()).sum());
    }

    @Test
    void animationsSettleCleanlyAfterConfiguredMaxDuration() {
        EmotionProfile bounce = EmotionProfileRegistry.get("happy");
        EmotionAnimator.GlyphTransform active = EmotionAnimator.evaluate(
                bounce, 3, 2.0F, 2.0F, 1.0F, 1.0F, MotionMode.FULL, 6.0F);
        assertNotEquals(EmotionAnimator.GlyphTransform.IDENTITY, active);
        assertFalse(EmotionAnimator.isSettled(bounce, 2.0F, MotionMode.FULL, 6.0F));

        EmotionAnimator.GlyphTransform settled = EmotionAnimator.evaluate(
                bounce, 3, 7.0F, 6.5F, 5.5F, 1.0F, MotionMode.FULL, 6.0F);
        assertEquals(EmotionAnimator.GlyphTransform.IDENTITY, settled);
        assertTrue(EmotionAnimator.isSettled(bounce, 6.5F, MotionMode.FULL, 6.0F));

        // Continuous mode (maxDuration == 0) never auto-settles persistent emotions.
        assertFalse(EmotionAnimator.isSettled(bounce, 25.0F, MotionMode.FULL, 0.0F));
    }

    @Test
    void typewriterPacingIsDeterministicRespectsEmotionsPunctuationAndSkip() {
        EmotionMarkupParser.ParsedDialogue fastParsed = EmotionMarkupParser.parse("<excited>Go go go!</excited>");
        EmotionMarkupParser.ParsedDialogue slowParsed = EmotionMarkupParser.parse("<sleepy>So... tired.</sleepy>");

        EmotionTypewriter fastA = EmotionTypewriter.build(fastParsed, QuestionReveal.NORMAL, 1.0D, true, 99L);
        EmotionTypewriter fastB = EmotionTypewriter.build(fastParsed, QuestionReveal.NORMAL, 1.0D, true, 99L);
        EmotionTypewriter slow = EmotionTypewriter.build(slowParsed, QuestionReveal.NORMAL, 1.0D, true, 99L);

        assertEquals(fastA.totalDurationTicks(), fastB.totalDurationTicks(), 0.0001F);
        assertTrue(slow.totalDurationTicks() > fastA.totalDurationTicks(),
                "sleepy dialogue with ellipsis should take longer per line than excited dialogue");

        // Ellipsis must pause on the final dot, not equally on all three dots.
        float dot1Step = slow.revealTickFor(3) - slow.revealTickFor(2);
        float dot3Step = slow.revealTickFor(5) - slow.revealTickFor(4);
        assertTrue(dot3Step > dot1Step, "expected final ellipsis pause after dot 3");

        // OFF reveal mode shows all code points immediately.
        EmotionTypewriter instant = EmotionTypewriter.build(slowParsed, QuestionReveal.OFF, 1.0D, true, 99L);
        assertTrue(instant.isInstant());
        assertTrue(instant.isComplete(0.0F));
        assertEquals(slowParsed.codePointCount(), instant.visibleCodePoints(0.0F));
    }
}
