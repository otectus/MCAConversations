package dev.otectus.mcaconversations.client.dialogue.emotion;

import dev.otectus.mcaconversations.client.dialogue.ConversationPalette;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Stack-based parser for inline dialogue emotion markup such as {@code <happy>...</happy>} and
 * {@code <nervous>...</nervous>}.
 *
 * <p>Preserves all underlying Minecraft {@link Style} attributes, Unicode surrogate pairs, nested
 * emotions, and malformed-markup recovery. Unknown paired tags strip cleanly without dropping text,
 * while unmatched non-markup angle brackets (such as {@code <Player> hi} or {@code a < b > c}) are
 * left intact.
 */
public final class EmotionMarkupParser {

    /** Synthetic style insertion used transiently during {@code Font.split} span recovery. */
    public static final String SPAN_INSERTION_PREFIX = "mcaemo:";

    private EmotionMarkupParser() {
    }

    private record StyleRun(String text, Style style, boolean explicitInnerColor) {
    }

    private record TagFrame(String name, boolean recognized) {
    }

    private record ParsedTag(int closeBracketIndex, String rawName, boolean closing, boolean selfClosing) {
    }

    public record StyledSpan(
            int startCodePoint,
            int endCodePoint,
            String text,
            Style baseStyle,
            boolean explicitInnerColor,
            String emotionId,
            List<String> emotionStack
    ) {
        public StyledSpan {
            text = text == null ? "" : text;
            baseStyle = baseStyle == null ? Style.EMPTY : baseStyle;
            emotionId = emotionId == null || emotionId.isBlank() ? "normal" : emotionId;
            emotionStack = emotionStack == null ? List.of() : List.copyOf(emotionStack);
        }

        public EmotionProfile profile() {
            return EmotionProfileRegistry.get(emotionId);
        }

        public Style effectiveStyle(EmotionProfile.SurfaceTone tone, boolean applyEmotionFormatting) {
            if (!applyEmotionFormatting || emotionStack.isEmpty()) {
                return baseStyle;
            }
            Style styled = baseStyle;
            boolean allowColor = !explicitInnerColor;
            for (String id : emotionStack) {
                EmotionProfile profile = EmotionProfileRegistry.get(id);
                if (!profile.isNormal()) {
                    styled = profile.applyStaticStyle(styled, tone, allowColor);
                }
            }
            return styled;
        }
    }

    public record ParsedDialogue(
            String plainText,
            int codePointCount,
            List<StyledSpan> spans,
            boolean hadMarkup,
            boolean hadRecognizedEmotions
    ) {
        public static final ParsedDialogue EMPTY =
                new ParsedDialogue("", 0, List.of(), false, false);

        public ParsedDialogue {
            plainText = plainText == null ? "" : plainText;
            spans = spans == null ? List.of() : List.copyOf(spans);
        }

        /** Clean component carrying original Minecraft styles with zero emotion markup or colors. */
        public MutableComponent toPlainComponent() {
            return buildComponent(EmotionProfile.SurfaceTone.DARK, false, false);
        }

        /** Clean static-styled component for chat, history, or static dialogue screens. */
        public MutableComponent toStaticStyledComponent(
                EmotionProfile.SurfaceTone tone, boolean applyEmotionFormatting) {
            return buildComponent(tone, applyEmotionFormatting, false);
        }

        /** Component carrying transient span ids for exact post-wrap glyph recovery. */
        public MutableComponent toLayoutComponent(
                EmotionProfile.SurfaceTone tone, boolean applyEmotionFormatting) {
            return buildComponent(tone, applyEmotionFormatting, true);
        }

        private MutableComponent buildComponent(
                EmotionProfile.SurfaceTone tone, boolean applyEmotionFormatting, boolean includeSpanInsertion) {
            MutableComponent out = Component.empty();
            for (int i = 0; i < spans.size(); i++) {
                StyledSpan span = spans.get(i);
                if (span.text().isEmpty()) {
                    continue;
                }
                Style style = span.effectiveStyle(tone, applyEmotionFormatting);
                if (includeSpanInsertion) {
                    style = style.withInsertion(SPAN_INSERTION_PREFIX + i);
                }
                out.append(Component.literal(span.text()).withStyle(style));
            }
            return out;
        }

        /**
         * Strips a redundant leading {@code "<SpeakerName>: "} prefix cleanly across span boundaries,
         * used by CINEMATIC parchment dialogue where the speaker name sits in the nameplate above.
         */
        public ParsedDialogue stripLeadingSpeakerPrefix(Component speakerName, boolean silent) {
            if (silent || speakerName == null || speakerName.getString().isBlank() || plainText.isEmpty()) {
                return this;
            }
            String name = speakerName.getString();
            int separator = plainText.indexOf(": ");
            if (separator < 0) {
                return this;
            }
            String label = plainText.substring(0, separator);
            if (!label.endsWith(name)) {
                return this;
            }
            int nameStart = separator - name.length();
            if (nameStart > 0) {
                String prefix = label.substring(0, nameStart);
                if (!(prefix.endsWith("] ") || prefix.endsWith("> ") || prefix.endsWith("» "))) {
                    return this;
                }
            }
            int cutUtf16 = separator + 2;
            while (cutUtf16 < plainText.length() && plainText.charAt(cutUtf16) == ' ') {
                cutUtf16++;
            }
            int cutCodePoints = Character.codePointCount(plainText, 0, Math.min(cutUtf16, plainText.length()));
            return sliceFromCodePoint(cutCodePoints);
        }

        /**
         * Applies bold + speaker accent color to an unambiguous leading speaker name while preserving
         * all following emotional spans untouched.
         */
        public ParsedDialogue withLeadingSpeakerAccent(
                Component speakerName, boolean silent, boolean enabled) {
            if (!enabled || silent || speakerName == null || speakerName.getString().isBlank()
                    || plainText.isEmpty()) {
                return this;
            }
            String name = speakerName.getString();
            int separator = plainText.indexOf(": ");
            if (separator < 0) {
                return this;
            }
            String label = plainText.substring(0, separator);
            if (!label.endsWith(name)) {
                return this;
            }
            int nameStart = separator - name.length();
            if (nameStart > 0) {
                String prefix = label.substring(0, nameStart);
                if (!(prefix.endsWith("] ") || prefix.endsWith("> ") || prefix.endsWith("» "))) {
                    return this;
                }
            }
            int accentStartCp = Character.codePointCount(plainText, 0, nameStart);
            int accentEndCp = Character.codePointCount(plainText, 0, separator);
            List<StyledSpan> out = new ArrayList<>(spans.size() + 2);
            for (StyledSpan span : spans) {
                if (span.endCodePoint() <= accentStartCp || span.startCodePoint() >= accentEndCp) {
                    out.add(span);
                    continue;
                }
                int localStart = Math.max(0, accentStartCp - span.startCodePoint());
                int localEnd = Math.min(span.endCodePoint() - span.startCodePoint(), accentEndCp - span.startCodePoint());
                int utfStart = span.text().offsetByCodePoints(0, localStart);
                int utfEnd = span.text().offsetByCodePoints(0, localEnd);
                if (utfStart > 0) {
                    out.add(new StyledSpan(
                            span.startCodePoint(),
                            span.startCodePoint() + localStart,
                            span.text().substring(0, utfStart),
                            span.baseStyle(),
                            span.explicitInnerColor(),
                            span.emotionId(),
                            span.emotionStack()));
                }
                Style speakerStyle = span.baseStyle()
                        .withColor(ConversationPalette.SPEAKER_NAME & 0x00FFFFFF)
                        .withBold(true);
                out.add(new StyledSpan(
                        span.startCodePoint() + localStart,
                        span.startCodePoint() + localEnd,
                        span.text().substring(utfStart, utfEnd),
                        speakerStyle,
                        true,
                        "normal",
                        List.of()));
                if (utfEnd < span.text().length()) {
                    out.add(new StyledSpan(
                            span.startCodePoint() + localEnd,
                            span.endCodePoint(),
                            span.text().substring(utfEnd),
                            span.baseStyle(),
                            span.explicitInnerColor(),
                            span.emotionId(),
                            span.emotionStack()));
                }
            }
            return new ParsedDialogue(plainText, codePointCount, out, hadMarkup, hadRecognizedEmotions);
        }

        private ParsedDialogue sliceFromCodePoint(int startCp) {
            if (startCp <= 0) {
                return this;
            }
            if (startCp >= codePointCount) {
                return new ParsedDialogue("", 0, List.of(), hadMarkup, hadRecognizedEmotions);
            }
            int utfStart = plainText.offsetByCodePoints(0, startCp);
            String slicedText = plainText.substring(utfStart);
            int newCpCount = Character.codePointCount(slicedText, 0, slicedText.length());
            List<StyledSpan> out = new ArrayList<>();
            boolean anyRecognized = false;
            for (StyledSpan span : spans) {
                if (span.endCodePoint() <= startCp) {
                    continue;
                }
                if (span.startCodePoint() >= startCp) {
                    StyledSpan shifted = new StyledSpan(
                            span.startCodePoint() - startCp,
                            span.endCodePoint() - startCp,
                            span.text(),
                            span.baseStyle(),
                            span.explicitInnerColor(),
                            span.emotionId(),
                            span.emotionStack());
                    out.add(shifted);
                    if (!shifted.emotionStack().isEmpty()) {
                        anyRecognized = true;
                    }
                } else {
                    int skipCp = startCp - span.startCodePoint();
                    int skipUtf = span.text().offsetByCodePoints(0, skipCp);
                    String tail = span.text().substring(skipUtf);
                    if (!tail.isEmpty()) {
                        StyledSpan trimmed = new StyledSpan(
                                0,
                                span.endCodePoint() - startCp,
                                tail,
                                span.baseStyle(),
                                span.explicitInnerColor(),
                                span.emotionId(),
                                span.emotionStack());
                        out.add(trimmed);
                        if (!trimmed.emotionStack().isEmpty()) {
                            anyRecognized = true;
                        }
                    }
                }
            }
            return new ParsedDialogue(slicedText, newCpCount, out, hadMarkup, anyRecognized);
        }
    }

    public static boolean containsPotentialMarkup(String text) {
        return text != null && text.indexOf('<') >= 0 && text.indexOf('>') >= 0;
    }

    /** Fast plain-text sanitizer that strips emotion markup without allocating components. */
    public static String stripToPlainText(String text) {
        if (text == null || text.isEmpty() || !containsPotentialMarkup(text)) {
            return text == null ? "" : text;
        }
        return parse(text).plainText();
    }

    /** Returns a clean copy of {@code component} with all emotion markup stripped and no emotion styling applied. */
    public static Component stripToPlainComponent(Component component) {
        if (component == null) {
            return Component.empty();
        }
        String raw = component.getString();
        if (!containsPotentialMarkup(raw)) {
            return component;
        }
        return parse(component).toPlainComponent();
    }

    public static ParsedDialogue parse(String raw) {
        if (raw == null || raw.isEmpty()) {
            return ParsedDialogue.EMPTY;
        }
        if (!containsPotentialMarkup(raw)) {
            int cp = Character.codePointCount(raw, 0, raw.length());
            StyledSpan single = new StyledSpan(0, cp, raw, Style.EMPTY, false, "normal", List.of());
            return new ParsedDialogue(raw, cp, List.of(single), false, false);
        }
        return parseRuns(List.of(new StyleRun(raw, Style.EMPTY, false)));
    }

    public static ParsedDialogue parse(FormattedText source) {
        if (source == null) {
            return ParsedDialogue.EMPTY;
        }
        TextColor rootColor = source instanceof Component c ? c.getStyle().getColor() : null;
        List<StyleRun> runs = new ArrayList<>();
        source.visit((style, text) -> {
            if (text != null && !text.isEmpty()) {
                boolean explicitInner = style.getColor() != null && !Objects.equals(style.getColor(), rootColor);
                runs.add(new StyleRun(text, style, explicitInner));
            }
            return Optional.empty();
        }, Style.EMPTY);
        if (runs.isEmpty()) {
            return ParsedDialogue.EMPTY;
        }
        boolean anyPotentialMarkup = false;
        for (StyleRun run : runs) {
            if (run.text().indexOf('<') >= 0) {
                anyPotentialMarkup = true;
                break;
            }
        }
        if (!anyPotentialMarkup) {
            StringBuilder plain = new StringBuilder();
            List<StyledSpan> spans = new ArrayList<>(runs.size());
            int cpCursor = 0;
            for (StyleRun run : runs) {
                int cp = Character.codePointCount(run.text(), 0, run.text().length());
                plain.append(run.text());
                spans.add(new StyledSpan(cpCursor, cpCursor + cp, run.text(), run.style(),
                        run.explicitInnerColor(), "normal", List.of()));
                cpCursor += cp;
            }
            return new ParsedDialogue(plain.toString(), cpCursor, spans, false, false);
        }
        return parseRuns(runs);
    }

    private static ParsedDialogue parseRuns(List<StyleRun> runs) {
        StringBuilder combined = new StringBuilder();
        for (StyleRun run : runs) {
            combined.append(run.text());
        }
        String input = combined.toString();
        if (input.isEmpty()) {
            return ParsedDialogue.EMPTY;
        }
        int[] runForChar = new int[input.length()];
        int charOffset = 0;
        for (int r = 0; r < runs.size(); r++) {
            int len = runs.get(r).text().length();
            for (int k = 0; k < len; k++) {
                runForChar[charOffset++] = r;
            }
        }

        Deque<TagFrame> stack = new ArrayDeque<>();
        StringBuilder plain = new StringBuilder(input.length());
        List<StyledSpan> spans = new ArrayList<>();
        boolean hadMarkup = false;
        boolean hadRecognized = false;

        int cpCursor = 0;
        StringBuilder currentSegment = new StringBuilder();
        int activeRunIndex = -1;
        List<String> activeStackIds = List.of();

        int i = 0;
        int len = input.length();
        while (i < len) {
            char ch = input.charAt(i);
            if (ch == '<') {
                ParsedTag tag = tryParseTag(input, i);
                if (tag != null) {
                    Optional<String> recognizedId = EmotionProfileRegistry.resolveId(tag.rawName());
                    String lowerName = tag.rawName().toLowerCase(Locale.ROOT);
                    boolean consumeTag = false;
                    boolean recognized = recognizedId.isPresent();
                    if (recognized) {
                        consumeTag = true;
                        hadMarkup = true;
                        hadRecognized = true;
                        String canonical = recognizedId.get();
                        if (tag.closing()) {
                            popMatching(stack, canonical, true);
                        } else if (!tag.selfClosing()) {
                            stack.push(new TagFrame(canonical, true));
                        }
                    } else if (tag.closing()) {
                        if (hasFrame(stack, lowerName, false)) {
                            popMatching(stack, lowerName, false);
                            consumeTag = true;
                            hadMarkup = true;
                        } else if (looksLikeMarkupTag(tag.rawName())) {
                            consumeTag = true;
                            hadMarkup = true;
                        }
                    } else if (tag.selfClosing()) {
                        if (looksLikeMarkupTag(tag.rawName())) {
                            consumeTag = true;
                            hadMarkup = true;
                        }
                    } else {
                        if (hasClosingTagAhead(input, tag.closeBracketIndex() + 1, tag.rawName())) {
                            stack.push(new TagFrame(lowerName, false));
                            consumeTag = true;
                            hadMarkup = true;
                        }
                    }
                    if (consumeTag) {
                        i = tag.closeBracketIndex() + 1;
                        continue;
                    }
                }
            }

            int codePoint = Character.codePointAt(input, i);
            int charCount = Character.charCount(codePoint);
            int runIdx = runForChar[i];
            List<String> stackIds = activeRecognizedStack(stack);
            if (currentSegment.length() > 0 && (runIdx != activeRunIndex || !stackIds.equals(activeStackIds))) {
                cpCursor = flushSpan(runs.get(activeRunIndex), activeStackIds, currentSegment, cpCursor, spans);
                activeRunIndex = runIdx;
                activeStackIds = stackIds;
            } else if (currentSegment.length() == 0) {
                activeRunIndex = runIdx;
                activeStackIds = stackIds;
            }
            for (int k = 0; k < charCount; k++) {
                char outChar = input.charAt(i + k);
                currentSegment.append(outChar);
                plain.append(outChar);
            }
            i += charCount;
        }
        if (currentSegment.length() > 0 && activeRunIndex >= 0) {
            cpCursor = flushSpan(runs.get(activeRunIndex), activeStackIds, currentSegment, cpCursor, spans);
        }
        return new ParsedDialogue(plain.toString(), cpCursor, spans, hadMarkup, hadRecognized);
    }

    private static int flushSpan(
            StyleRun run,
            List<String> emotionStack,
            StringBuilder segment,
            int cpStart,
            List<StyledSpan> spans) {
        String text = segment.toString();
        segment.setLength(0);
        int cpLen = Character.codePointCount(text, 0, text.length());
        String emotionId = emotionStack.isEmpty() ? "normal" : emotionStack.get(emotionStack.size() - 1);
        spans.add(new StyledSpan(cpStart, cpStart + cpLen, text, run.style(),
                run.explicitInnerColor(), emotionId, emotionStack));
        return cpStart + cpLen;
    }

    private static List<String> activeRecognizedStack(Deque<TagFrame> stack) {
        if (stack.isEmpty()) {
            return List.of();
        }
        List<String> ordered = new ArrayList<>();
        var it = stack.descendingIterator();
        while (it.hasNext()) {
            TagFrame frame = it.next();
            if (frame.recognized()) {
                ordered.add(frame.name());
            }
        }
        return ordered.isEmpty() ? List.of() : List.copyOf(ordered);
    }

    private static boolean hasFrame(Deque<TagFrame> stack, String name, boolean recognized) {
        for (TagFrame frame : stack) {
            if (frame.recognized() == recognized && frame.name().equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static void popMatching(Deque<TagFrame> stack, String name, boolean recognized) {
        if (!hasFrame(stack, name, recognized)) {
            return;
        }
        while (!stack.isEmpty()) {
            TagFrame top = stack.pop();
            if (top.recognized() == recognized && top.name().equals(name)) {
                break;
            }
        }
    }

    private static boolean looksLikeMarkupTag(String rawName) {
        if (rawName.length() < 2) {
            return false;
        }
        for (int i = 0; i < rawName.length(); i++) {
            char c = rawName.charAt(i);
            if (!((c >= 'a' && c <= 'z') || c == '_' || c == '-' || (c >= '0' && c <= '9'))) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasClosingTagAhead(String input, int fromIndex, String openName) {
        int len = input.length();
        int idx = input.indexOf('<', fromIndex);
        while (idx >= 0 && idx < len) {
            ParsedTag candidate = tryParseTag(input, idx);
            if (candidate != null && candidate.closing()
                    && candidate.rawName().equalsIgnoreCase(openName)) {
                return true;
            }
            idx = input.indexOf('<', idx + 1);
        }
        return false;
    }

    private static ParsedTag tryParseTag(String input, int openIdx) {
        int len = input.length();
        int i = openIdx + 1;
        while (i < len && input.charAt(i) == ' ') {
            i++;
        }
        boolean closing = false;
        if (i < len && input.charAt(i) == '/') {
            closing = true;
            i++;
            while (i < len && input.charAt(i) == ' ') {
                i++;
            }
        }
        if (i >= len || !isNameStart(input.charAt(i))) {
            return null;
        }
        int nameStart = i;
        i++;
        while (i < len && isNamePart(input.charAt(i)) && (i - nameStart) < 32) {
            i++;
        }
        String rawName = input.substring(nameStart, i);
        while (i < len && input.charAt(i) == ' ') {
            i++;
        }
        boolean selfClosing = false;
        if (!closing && i < len && input.charAt(i) == '/') {
            selfClosing = true;
            i++;
            while (i < len && input.charAt(i) == ' ') {
                i++;
            }
        }
        if (i < len && input.charAt(i) == '>') {
            return new ParsedTag(i, rawName, closing, selfClosing);
        }
        return null;
    }

    private static boolean isNameStart(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z');
    }

    private static boolean isNamePart(char c) {
        return isNameStart(c) || (c >= '0' && c <= '9') || c == '_' || c == '-';
    }
}
