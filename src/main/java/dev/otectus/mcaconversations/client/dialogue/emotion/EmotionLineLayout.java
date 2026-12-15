package dev.otectus.mcaconversations.client.dialogue.emotion;

import dev.otectus.mcaconversations.McaConversationsConfig.QuestionReveal;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * Immutable pre-wrapped dialogue layout storing stable glyph positions, static fast-path sequences,
 * per-glyph emotion profiles, and typewriter timestamps.
 *
 * <p>Glyph {@code baseX} coordinates are computed once at wrap time using the active font and never
 * shift during animation, guaranteeing zero text reflow or wrap jitter.
 */
public final class EmotionLineLayout {

    public interface GlyphMetrics {
        float width(int codePoint, Style style);
    }

    public record Glyph(
            int codePoint,
            String glyphText,
            Style style,
            EmotionProfile profile,
            int logicalIndex,
            float baseX,
            float width,
            FormattedCharSequence sequence
    ) {
    }

    public record Line(
            FormattedCharSequence staticSequence,
            List<Glyph> glyphs,
            int width,
            int startLogicalIndex,
            int endLogicalIndex,
            boolean hasAnimatedGlyphs
    ) {
        public Line {
            glyphs = List.copyOf(glyphs);
        }
    }

    private final EmotionMarkupParser.ParsedDialogue parsed;
    private final List<Line> lines;
    private final List<FormattedCharSequence> staticSequences;
    private final int totalCodePoints;
    private final EmotionTypewriter typewriter;
    private final EmotionProfile.SurfaceTone tone;
    private final boolean formattingEnabled;

    private EmotionLineLayout(
            EmotionMarkupParser.ParsedDialogue parsed,
            List<Line> lines,
            int totalCodePoints,
            EmotionTypewriter typewriter,
            EmotionProfile.SurfaceTone tone,
            boolean formattingEnabled) {
        this.parsed = parsed;
        this.lines = List.copyOf(lines);
        this.staticSequences = lines.stream().map(Line::staticSequence).toList();
        this.totalCodePoints = totalCodePoints;
        this.typewriter = typewriter;
        this.tone = tone;
        this.formattingEnabled = formattingEnabled;
    }

    public EmotionMarkupParser.ParsedDialogue parsed() {
        return parsed;
    }

    public List<Line> lines() {
        return lines;
    }

    public List<FormattedCharSequence> staticSequences() {
        return staticSequences;
    }

    public int totalCodePoints() {
        return totalCodePoints;
    }

    public EmotionTypewriter typewriter() {
        return typewriter;
    }

    public EmotionProfile.SurfaceTone tone() {
        return tone;
    }

    public boolean formattingEnabled() {
        return formattingEnabled;
    }

    public boolean hasAnimatedGlyphs() {
        for (Line line : lines) {
            if (line.hasAnimatedGlyphs()) {
                return true;
            }
        }
        return false;
    }

    public static EmotionLineLayout empty(EmotionProfile.SurfaceTone tone) {
        return new EmotionLineLayout(
                EmotionMarkupParser.ParsedDialogue.EMPTY,
                List.of(new Line(FormattedCharSequence.EMPTY, List.of(), 0, 0, 0, false)),
                0,
                EmotionTypewriter.build(EmotionMarkupParser.ParsedDialogue.EMPTY, QuestionReveal.OFF, 1.0D, false, 0L),
                tone,
                true);
    }

    /** Builds a layout using Minecraft's active {@link Font} and {@code Font.split}. */
    public static EmotionLineLayout build(
            EmotionMarkupParser.ParsedDialogue parsed,
            Font font,
            int maxWidth,
            EmotionProfile.SurfaceTone tone,
            boolean formattingEnabled,
            QuestionReveal revealMode,
            double speedMultiplier,
            boolean emotionPacing,
            long lineSeed) {
        if (parsed == null || parsed.plainText().isEmpty()) {
            return empty(tone);
        }
        int safeWidth = Math.max(16, maxWidth);
        List<FormattedCharSequence> rawLines = font.split(
                parsed.toLayoutComponent(tone, formattingEnabled), safeWidth);
        if (rawLines.isEmpty()) {
            rawLines = List.of(FormattedCharSequence.EMPTY);
        }
        GlyphMetrics metrics = (cp, style) ->
                font.getSplitter().stringWidth(FormattedCharSequence.codepoint(cp, style));
        return fromSplitSequences(parsed, rawLines, metrics, tone, formattingEnabled,
                revealMode, speedMultiplier, emotionPacing, lineSeed);
    }

    /**
     * Pure deterministic layout builder for headless unit tests without a running Minecraft {@link Font}.
     */
    public static EmotionLineLayout buildPure(
            EmotionMarkupParser.ParsedDialogue parsed,
            int maxWidth,
            GlyphMetrics metrics,
            EmotionProfile.SurfaceTone tone,
            boolean formattingEnabled,
            QuestionReveal revealMode,
            double speedMultiplier,
            boolean emotionPacing,
            long lineSeed) {
        if (parsed == null || parsed.plainText().isEmpty()) {
            return empty(tone);
        }
        int safeWidth = Math.max(16, maxWidth);
        List<FormattedCharSequence> wrapped = wrapPure(parsed, safeWidth, metrics, tone, formattingEnabled);
        return fromSplitSequences(parsed, wrapped, metrics, tone, formattingEnabled,
                revealMode, speedMultiplier, emotionPacing, lineSeed);
    }

    /**
     * Truncates this layout to at most {@code maxRows}, ending the last kept row with {@code ellipsis}
     * within {@code maxWidth}. Used by overhead spoken-line bubbles.
     */
    public EmotionLineLayout truncateWithEllipsis(int maxRows, int maxWidth, Font font, String ellipsis) {
        if (maxRows <= 0 || lines.size() <= maxRows) {
            return this;
        }
        String suffix = ellipsis == null || ellipsis.isEmpty() ? "\u2026" : ellipsis;
        float suffixWidth = font.getSplitter().stringWidth(suffix);
        float limit = Math.max(8.0F, maxWidth - suffixWidth);

        List<Line> kept = new ArrayList<>(maxRows);
        for (int i = 0; i < maxRows - 1; i++) {
            kept.add(lines.get(i));
        }
        Line last = lines.get(maxRows - 1);
        List<Glyph> trimmedGlyphs = new ArrayList<>();
        float x = 0.0F;
        Style tailStyle = Style.EMPTY;
        EmotionProfile tailProfile = EmotionProfile.NORMAL;
        int nextLogical = last.startLogicalIndex();
        for (Glyph g : last.glyphs()) {
            if (x + g.width() > limit && !trimmedGlyphs.isEmpty()) {
                break;
            }
            trimmedGlyphs.add(g);
            x += g.width();
            tailStyle = g.style();
            tailProfile = g.profile();
            nextLogical = g.logicalIndex() + 1;
        }
        int utfIdx = 0;
        while (utfIdx < suffix.length()) {
            int cp = suffix.codePointAt(utfIdx);
            int cc = Character.charCount(cp);
            String txt = suffix.substring(utfIdx, utfIdx + cc);
            FormattedCharSequence seq = FormattedCharSequence.codepoint(cp, tailStyle);
            float adv = font.getSplitter().stringWidth(seq);
            trimmedGlyphs.add(new Glyph(cp, txt, tailStyle, tailProfile, nextLogical++, x, adv, seq));
            x += adv;
            utfIdx += cc;
        }
        Line rebuilt = buildLineRecord(trimmedGlyphs, Math.round((float) Math.ceil(x)),
                last.startLogicalIndex(), nextLogical);
        kept.add(rebuilt);
        return new EmotionLineLayout(parsed, kept, totalCodePoints, typewriter, tone, formattingEnabled);
    }

    private static EmotionLineLayout fromSplitSequences(
            EmotionMarkupParser.ParsedDialogue parsed,
            List<FormattedCharSequence> rawLines,
            GlyphMetrics metrics,
            EmotionProfile.SurfaceTone tone,
            boolean formattingEnabled,
            QuestionReveal revealMode,
            double speedMultiplier,
            boolean emotionPacing,
            long lineSeed) {
        String plain = parsed.plainText();
        int[] plainCodePoints = plain.codePoints().toArray();
        int logicalCursor = 0;

        List<Line> builtLines = new ArrayList<>(rawLines.size());
        for (FormattedCharSequence rawLine : rawLines) {
            List<Glyph> glyphs = new ArrayList<>();
            float[] xCursor = {0.0F};
            int[] logicalRef = {logicalCursor};
            int lineStartLogical = logicalCursor;

            rawLine.accept((index, style, codePoint) -> {
                SpanResolution spanRes = resolveSpan(parsed, style, tone, formattingEnabled);
                Style cleanStyle = spanRes.cleanStyle();
                EmotionProfile profile = spanRes.profile();

                int lCursor = logicalRef[0];
                if (lCursor < plainCodePoints.length && plainCodePoints[lCursor] != codePoint) {
                    int scan = lCursor;
                    while (scan < plainCodePoints.length && scan < lCursor + 8
                            && Character.isWhitespace(plainCodePoints[scan])
                            && plainCodePoints[scan] != codePoint) {
                        scan++;
                    }
                    if (scan < plainCodePoints.length && plainCodePoints[scan] == codePoint) {
                        lCursor = scan;
                    }
                }
                int assignedLogical = lCursor;
                if (lCursor < plainCodePoints.length && plainCodePoints[lCursor] == codePoint) {
                    logicalRef[0] = lCursor + 1;
                } else {
                    logicalRef[0] = Math.min(plainCodePoints.length, lCursor + 1);
                }

                String glyphText = new String(Character.toChars(codePoint));
                float advance = metrics.width(codePoint, cleanStyle);
                FormattedCharSequence glyphSeq = FormattedCharSequence.codepoint(codePoint, cleanStyle);
                glyphs.add(new Glyph(codePoint, glyphText, cleanStyle, profile, assignedLogical,
                        xCursor[0], advance, glyphSeq));
                xCursor[0] += advance;
                return true;
            });

            logicalCursor = logicalRef[0];
            int lineWidth = Math.round((float) Math.ceil(xCursor[0]));
            builtLines.add(buildLineRecord(glyphs, lineWidth, lineStartLogical, logicalCursor));
        }

        EmotionTypewriter tw = EmotionTypewriter.build(
                parsed, revealMode, speedMultiplier, emotionPacing, lineSeed);
        return new EmotionLineLayout(parsed, builtLines, parsed.codePointCount(), tw, tone, formattingEnabled);
    }

    private static Line buildLineRecord(List<Glyph> glyphs, int lineWidth, int startLogical, int endLogical) {
        if (glyphs.isEmpty()) {
            return new Line(FormattedCharSequence.EMPTY, List.of(), 0, startLogical, endLogical, false);
        }
        boolean animated = false;
        for (Glyph g : glyphs) {
            if (g.profile().hasAnimation()) {
                animated = true;
                break;
            }
        }
        List<Glyph> immutableGlyphs = List.copyOf(glyphs);
        FormattedCharSequence staticSeq = sink -> {
            for (int i = 0; i < immutableGlyphs.size(); i++) {
                Glyph g = immutableGlyphs.get(i);
                if (!sink.accept(i, g.style(), g.codePoint())) {
                    return false;
                }
            }
            return true;
        };
        return new Line(staticSeq, immutableGlyphs, lineWidth, startLogical, endLogical, animated);
    }

    private record SpanResolution(Style cleanStyle, EmotionProfile profile) {
    }

    private static SpanResolution resolveSpan(
            EmotionMarkupParser.ParsedDialogue parsed,
            Style style,
            EmotionProfile.SurfaceTone tone,
            boolean formattingEnabled) {
        String insertion = style.getInsertion();
        if (insertion != null && insertion.startsWith(EmotionMarkupParser.SPAN_INSERTION_PREFIX)) {
            try {
                int spanIdx = Integer.parseInt(insertion.substring(
                        EmotionMarkupParser.SPAN_INSERTION_PREFIX.length()));
                if (spanIdx >= 0 && spanIdx < parsed.spans().size()) {
                    EmotionMarkupParser.StyledSpan span = parsed.spans().get(spanIdx);
                    Style clean = span.effectiveStyle(tone, formattingEnabled);
                    return new SpanResolution(clean, span.profile());
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return new SpanResolution(style, EmotionProfile.NORMAL);
    }

    private static List<FormattedCharSequence> wrapPure(
            EmotionMarkupParser.ParsedDialogue parsed,
            int maxWidth,
            GlyphMetrics metrics,
            EmotionProfile.SurfaceTone tone,
            boolean formattingEnabled) {
        List<Integer> cps = new ArrayList<>();
        List<Style> styles = new ArrayList<>();
        List<EmotionMarkupParser.StyledSpan> spans = parsed.spans();
        for (int spanIdx = 0; spanIdx < spans.size(); spanIdx++) {
            EmotionMarkupParser.StyledSpan span = spans.get(spanIdx);
            Style tagged = span.effectiveStyle(tone, formattingEnabled)
                    .withInsertion(EmotionMarkupParser.SPAN_INSERTION_PREFIX + spanIdx);
            String txt = span.text();
            int i = 0;
            while (i < txt.length()) {
                int cp = txt.codePointAt(i);
                cps.add(cp);
                styles.add(tagged);
                i += Character.charCount(cp);
            }
        }
        if (cps.isEmpty()) {
            return List.of(FormattedCharSequence.EMPTY);
        }

        List<FormattedCharSequence> lines = new ArrayList<>();
        int start = 0;
        while (start < cps.size()) {
            float w = 0.0F;
            int end = start;
            int lastSpace = -1;
            while (end < cps.size()) {
                int cp = cps.get(end);
                if (cp == '\n') {
                    break;
                }
                float adv = metrics.width(cp, styles.get(end));
                if (end > start && w + adv > maxWidth) {
                    break;
                }
                w += adv;
                if (Character.isWhitespace(cp)) {
                    lastSpace = end;
                }
                end++;
            }
            int nextStart;
            int emitEnd;
            if (end < cps.size() && cps.get(end) == '\n') {
                emitEnd = end;
                nextStart = end + 1;
            } else if (end < cps.size() && lastSpace >= start) {
                emitEnd = lastSpace;
                nextStart = lastSpace + 1;
            } else {
                emitEnd = Math.max(start + 1, end);
                nextStart = emitEnd;
            }
            lines.add(sliceSequence(cps, styles, start, emitEnd));
            start = nextStart;
        }
        return lines;
    }

    private static FormattedCharSequence sliceSequence(
            List<Integer> cps, List<Style> styles, int from, int to) {
        int[] sliceCps = new int[Math.max(0, to - from)];
        Style[] sliceStyles = new Style[sliceCps.length];
        for (int i = 0; i < sliceCps.length; i++) {
            sliceCps[i] = cps.get(from + i);
            sliceStyles[i] = styles.get(from + i);
        }
        return sink -> {
            for (int i = 0; i < sliceCps.length; i++) {
                if (!sink.accept(i, sliceStyles[i], sliceCps[i])) {
                    return false;
                }
            }
            return true;
        };
    }
}
