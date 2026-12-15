package dev.otectus.mcaconversations.client.dialogue.emotion;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.otectus.mcaconversations.McaConversationsConfig.MotionMode;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

/**
 * Renders pre-laid-out {@link EmotionLineLayout} lines with fast-path batching when settled and
 * per-glyph matrix-transformed batch rendering during typewriter reveal or active emotion animation.
 */
public final class EmotionTextRenderer {

    private EmotionTextRenderer() {
    }

    /**
     * Draws a slice of wrapped lines inside a GUI screen. Flushes the graphics buffer source when any
     * per-glyph batch draws occur so surrounding {@code GuiGraphics.enableScissor} bounds apply cleanly.
     */
    public static void drawLines(
            GuiGraphics graphics,
            Font font,
            EmotionLineLayout layout,
            int x,
            int y,
            int lineStep,
            int firstLine,
            int maxVisibleLines,
            int baseColorArgb,
            float surfaceAlpha,
            boolean dropShadow,
            boolean centered,
            int centerAnchorX,
            float elapsedTicks,
            float timeSeconds,
            boolean revealComplete,
            MotionMode motion) {
        if (graphics == null || font == null || layout == null || layout.lines().isEmpty()) {
            return;
        }
        int baseAlpha = (baseColorArgb >>> 24) & 0xFF;
        int scaledAlpha = Math.round(Math.max(0.0F, Math.min(1.0F, surfaceAlpha)) * baseAlpha);
        if (scaledAlpha < 4) {
            return;
        }
        int appliedBaseColor = (scaledAlpha << 24) | (baseColorArgb & 0x00FFFFFF);

        boolean animationsActive = EmotionClientSettings.animationsActive(motion);
        float intensity = EmotionClientSettings.effectiveIntensity(motion);
        float maxDuration = EmotionClientSettings.effectiveMaxDurationSeconds(motion);
        float lineElapsedSeconds = Math.max(0.0F, elapsedTicks) / 20.0F;
        EmotionTypewriter typewriter = layout.typewriter();
        int visibleCp = revealComplete || typewriter.isInstant()
                ? layout.totalCodePoints()
                : typewriter.visibleCodePoints(elapsedTicks);

        int endLine = Math.min(layout.lines().size(), Math.max(0, firstLine) + Math.max(0, maxVisibleLines));
        boolean usedBatch = false;
        int drawY = y;

        for (int i = Math.max(0, firstLine); i < endLine; i++) {
            EmotionLineLayout.Line line = layout.lines().get(i);
            int drawX = centered ? centerAnchorX - line.width() / 2 : x;

            boolean fullyVisibleLine = revealComplete || typewriter.isInstant()
                    || visibleCp >= line.endLogicalIndex();
            boolean lineHasVisible = revealComplete || typewriter.isInstant()
                    || visibleCp > line.startLogicalIndex();
            if (!lineHasVisible && !line.glyphs().isEmpty()) {
                break;
            }

            boolean canFastPath = fullyVisibleLine && (!line.hasAnimatedGlyphs() || !animationsActive
                    || isLineSettled(line, lineElapsedSeconds, motion, maxDuration));
            if (canFastPath) {
                graphics.drawString(font, line.staticSequence(), drawX, drawY, appliedBaseColor, dropShadow);
                drawY += lineStep;
                continue;
            }

            usedBatch = true;
            MultiBufferSource.BufferSource bufferSource = graphics.bufferSource();
            PoseStack pose = graphics.pose();
            for (EmotionLineLayout.Glyph glyph : line.glyphs()) {
                if (!revealComplete && !typewriter.isInstant() && glyph.logicalIndex() >= visibleCp) {
                    continue;
                }
                EmotionProfile profile = glyph.profile();
                float glyphAge = revealComplete && typewriter.isInstant()
                        ? lineElapsedSeconds
                        : typewriter.glyphAgeSeconds(glyph.logicalIndex(), elapsedTicks);
                EmotionAnimator.GlyphTransform tx = animationsActive
                        ? EmotionAnimator.evaluate(profile, glyph.logicalIndex(), timeSeconds,
                                lineElapsedSeconds, glyphAge, intensity, motion, maxDuration)
                        : EmotionAnimator.GlyphTransform.IDENTITY;

                int glyphAlpha = Math.round(scaledAlpha * tx.alphaMultiplier());
                if (glyphAlpha < 4) {
                    continue;
                }
                int shiftedBaseRgb = glyph.style().getColor() == null
                        ? (EmotionAnimator.applyBrightness(baseColorArgb, tx.brightnessDelta()) & 0x00FFFFFF)
                        : (baseColorArgb & 0x00FFFFFF);
                int glyphColor = (glyphAlpha << 24) | shiftedBaseRgb;
                FormattedCharSequence seq = modulatedSequence(glyph, tx.brightnessDelta());

                float gx = drawX + glyph.baseX() + tx.dx();
                float gy = drawY + tx.dy();

                if (Math.abs(tx.scale() - 1.0F) > 0.002F) {
                    float cx = gx + glyph.width() * 0.5F;
                    float cy = gy + font.lineHeight * 0.5F;
                    pose.pushPose();
                    pose.translate(cx, cy, 0.0F);
                    pose.scale(tx.scale(), tx.scale(), 1.0F);
                    pose.translate(-cx, -cy, 0.0F);
                    font.drawInBatch(seq, gx, gy, glyphColor, dropShadow, pose.last().pose(),
                            bufferSource, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
                    pose.popPose();
                } else {
                    font.drawInBatch(seq, gx, gy, glyphColor, dropShadow, pose.last().pose(),
                            bufferSource, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
                }
            }
            drawY += lineStep;
        }
        if (usedBatch) {
            graphics.flush();
        }
    }

    /**
     * Draws one pre-laid-out line in 3D world space (e.g. overhead spoken-line bubbles).
     */
    public static void drawLineInWorld(
            Font font,
            MultiBufferSource buffers,
            Matrix4f matrix,
            EmotionLineLayout.Line line,
            float x,
            float y,
            int baseColorRgb,
            int alpha,
            float lineElapsedSeconds,
            float timeSeconds,
            MotionMode motion) {
        if (font == null || buffers == null || matrix == null || line == null || alpha < 4) {
            return;
        }
        int baseColor = (Math.min(255, alpha) << 24) | (baseColorRgb & 0x00FFFFFF);
        // Spoken-line bubbles stay static in REDUCED/OFF and animate subtly in FULL motion.
        boolean animate = motion == MotionMode.FULL && EmotionClientSettings.animationsActive(motion);
        float intensity = animate ? EmotionClientSettings.effectiveIntensity(motion) * 0.75F : 0.0F;
        float maxDuration = EmotionClientSettings.effectiveMaxDurationSeconds(motion);

        if (!animate || !line.hasAnimatedGlyphs()
                || isLineSettled(line, lineElapsedSeconds, motion, maxDuration)) {
            font.drawInBatch(line.staticSequence(), x, y, baseColor, false,
                    matrix, buffers, Font.DisplayMode.POLYGON_OFFSET, 0, LightTexture.FULL_BRIGHT);
            return;
        }

        for (EmotionLineLayout.Glyph glyph : line.glyphs()) {
            EmotionAnimator.GlyphTransform tx = EmotionAnimator.evaluate(
                    glyph.profile(), glyph.logicalIndex(), timeSeconds,
                    lineElapsedSeconds, lineElapsedSeconds, intensity, motion, maxDuration);
            int glyphAlpha = Math.round(alpha * tx.alphaMultiplier());
            if (glyphAlpha < 4) {
                continue;
            }
            int shiftedBaseRgb = glyph.style().getColor() == null
                    ? (EmotionAnimator.applyBrightness(baseColorRgb, tx.brightnessDelta()) & 0x00FFFFFF)
                    : (baseColorRgb & 0x00FFFFFF);
            int glyphColor = (Math.min(255, glyphAlpha) << 24) | shiftedBaseRgb;
            FormattedCharSequence seq = modulatedSequence(glyph, tx.brightnessDelta());
            font.drawInBatch(seq, x + glyph.baseX() + tx.dx(), y + tx.dy(), glyphColor, false,
                    matrix, buffers, Font.DisplayMode.POLYGON_OFFSET, 0, LightTexture.FULL_BRIGHT);
        }
    }

    private static boolean isLineSettled(
            EmotionLineLayout.Line line,
            float lineElapsedSeconds,
            MotionMode motion,
            float maxDuration) {
        for (EmotionLineLayout.Glyph glyph : line.glyphs()) {
            if (!EmotionAnimator.isSettled(glyph.profile(), lineElapsedSeconds, motion, maxDuration)) {
                return false;
            }
        }
        return true;
    }

    private static FormattedCharSequence modulatedSequence(EmotionLineLayout.Glyph glyph, float brightnessDelta) {
        if (Math.abs(brightnessDelta) < 0.01F || glyph.style().getColor() == null) {
            return glyph.sequence();
        }
        int baseRgb = glyph.style().getColor().getValue();
        int shiftedRgb = EmotionAnimator.applyBrightness(baseRgb, brightnessDelta) & 0x00FFFFFF;
        Style shiftedStyle = glyph.style().withColor(shiftedRgb);
        return FormattedCharSequence.codepoint(glyph.codePoint(), shiftedStyle);
    }
}
