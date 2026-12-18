package dev.otectus.mcaconversations.client.speech;

import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionMarkupParser;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Pure parser for untagged system-chat villager speech emitted by MCA Reborn, Townstead, sibling
 * MCA add-ons, and third-party MCA add-ons.
 *
 * <p>Rejects interactive chat ({@code ClickEvent}), indented command output, and known non-speech
 * system/status translation keys while preserving rich {@link Component} bodies ({@link
 * TranslatableContents}, styles, and inline emotion markup) whenever the structure allows.
 */
public final class VillagerChatParser {

    public enum FormatKind {
        CUSTOM_TEMPLATE,
        ANGLE_BRACKETS,
        SQUARE_BRACKETS,
        COLON,
        TRANSLATABLE_PAIR
    }

    public record ParsedLine(String speakerName, Component body, FormatKind kind) {
    }

    private record StyledRun(Style style, String text) {
    }

    private static final int MAX_NODES = 128;
    private static final int MAX_SPEAKER_LEN = 48;

    private static final List<String> DENIED_KEY_PREFIXES = List.of(
            "commands.",
            "death.",
            "chat.type.",
            "multiplayer.",
            "advancement.",
            "gui.",
            "options.",
            "telemetry.",
            "argument.",
            "parsing.",
            "permissions.",
            "disconnect.",
            "connect.",
            "selectWorld.",
            "stat.",
            "item.",
            "block.",
            "entity.",
            "effect.",
            "enchantment.",
            "biome.",
            "mcareputation.",
            "mcaquests.command.",
            "mcaquests.rule.",
            "mcaquests.work.",
            "mcaquests.guide.",
            "mcaquests.atlas.",
            "mcaquests.reward.",
            "mcaquests.hud.",
            "mcaquests.marker.",
            "mcaquests.lens.",
            "mcaquests.condition.",
            "mcaquests.message.project_",
            "mcaquests.message.offer_gone",
            "mcaquests.message.completion_",
            "mcaquests.commission.",
            "mcaquests.ftbq.",
            "mcacrime.command.",
            "mcacrime.capital.",
            "mcacrime.bail.",
            "mcacrime.guard.",
            "mcacrime.evidence.",
            "mcacrime.device.",
            "mcacrime.ransom.",
            "mcacrime.kidnap.",
            "mcacrime.npccrime.",
            "mcacrime.execution.",
            "mcaconversations.command.",
            "mcaconversations.availability.",
            "gui.mcaconversations.",
            "chat.mcaconversations.",
            "realm.mcakingdoms.",
            "reload.mcakingdoms.",
            "interaction.mcakingdoms.",
            "facts.mcakingdoms.",
            "heraldry.mcakingdoms.",
            "politics.mcakingdoms.",
            "msg.mcaactivities.",
            "gui.mcaactivities.",
            "message.mcamobcompat.",
            "townstead.rebirth.",
            "townstead.command.",
            "townstead.building.",
            "townstead.recognition.",
            "chat.mcasocial.",
            "gui.mcasocial.",
            "mcasocial.",
            "message.mcaromanticexpansion.",
            "mcaromanticexpansion.",
            "tooltip.mcaromanticexpansion.",
            "event.mcaromanticexpansion.",
            "command.mcaromanticexpansion.",
            "hud.mcaromanticexpansion."
    );

    private static final Set<Character> QUOTE_OPENERS = Set.of('"', '\u201C', '\u300C', '\u300E', '\'');
    private static final Set<Character> QUOTE_CLOSERS = Set.of('"', '\u201D', '\u300D', '\u300F', '\'');

    private VillagerChatParser() {
    }

    /** True if {@code component} or any nested arg/sibling carries a clickable {@code ClickEvent}. */
    public static boolean containsClickEvent(@Nullable Component component) {
        if (component == null) {
            return false;
        }
        Deque<Component> pending = new ArrayDeque<>();
        pending.add(component);
        int visited = 0;
        while (!pending.isEmpty() && visited++ < MAX_NODES) {
            Component node = pending.removeFirst();
            if (node.getStyle().getClickEvent() != null) {
                return true;
            }
            if (node.getContents() instanceof TranslatableContents tc) {
                for (Object arg : tc.getArgs()) {
                    if (arg instanceof Component nested) {
                        pending.addLast(nested);
                    }
                }
            }
            pending.addAll(node.getSiblings());
        }
        return false;
    }

    /** True when the root message is a known non-speech system, command, or status translation key. */
    public static boolean isDeniedSystemKey(@Nullable Component component) {
        if (component == null || !(component.getContents() instanceof TranslatableContents tc)) {
            return false;
        }
        String key = tc.getKey();
        if (key == null || key.isEmpty()) {
            return false;
        }
        for (String prefix : DENIED_KEY_PREFIXES) {
            if (key.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /** Strips Minecraft {@code §x} formatting codes, inline emotion tags, and outer whitespace. */
    public static String stripLegacyAndMarkup(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String noLegacy = stripLegacyCodes(raw);
        return EmotionMarkupParser.stripToPlainText(noLegacy).trim();
    }

    /** Strips only Minecraft {@code §x} formatting codes without trimming or touching emotion tags. */
    public static String stripLegacyCodes(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        if (raw.indexOf('\u00A7') < 0) {
            return raw;
        }
        StringBuilder out = new StringBuilder(raw.length());
        int len = raw.length();
        for (int i = 0; i < len; i++) {
            char ch = raw.charAt(i);
            if (ch == '\u00A7' && i + 1 < len) {
                i++;
                continue;
            }
            out.append(ch);
        }
        return out.toString();
    }

    /**
     * Parses an incoming system chat message as {@code (speakerName, body, formatKind)}.
     *
     * @param customFormat configured {@code chatModeMessageFormat} (or null/default {@code "%1$s: %2$s"})
     */
    public static Optional<ParsedLine> parse(@Nullable Component message, @Nullable String customFormat) {
        if (message == null || containsClickEvent(message) || isDeniedSystemKey(message)) {
            return Optional.empty();
        }
        List<StyledRun> runs = expandRuns(message);
        if (runs.isEmpty()) {
            return Optional.empty();
        }
        StringBuilder plainBuilder = new StringBuilder();
        for (StyledRun run : runs) {
            plainBuilder.append(run.text());
        }
        String plain = plainBuilder.toString();
        if (plain.isEmpty() || Character.isWhitespace(plain.charAt(0))) {
            return Optional.empty();
        }

        Match match = matchDelimiters(plain, customFormat);
        if (match == null) {
            return Optional.empty();
        }

        String speaker = EmotionMarkupParser.stripToPlainText(match.speaker()).trim();
        if (speaker.isEmpty() || speaker.length() > MAX_SPEAKER_LEN || containsLineBreak(speaker)) {
            return Optional.empty();
        }

        int bodyStart = skipHorizontalSpace(plain, match.bodyStart());
        if (bodyStart >= plain.length()) {
            return Optional.empty();
        }

        String rawBodyPlain = plain.substring(bodyStart);
        if (EmotionMarkupParser.stripToPlainText(rawBodyPlain).trim().isEmpty()) {
            return Optional.empty();
        }

        Optional<Component> pairBody = extractTranslatablePairBody(message, speaker, rawBodyPlain);
        if (pairBody.isPresent()) {
            return Optional.of(new ParsedLine(speaker, pairBody.get(), FormatKind.TRANSLATABLE_PAIR));
        }

        Component body = extractRichBody(message, runs, bodyStart);
        if (body == null || stripLegacyAndMarkup(body.getString()).isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new ParsedLine(speaker, body, match.kind()));
    }

    /**
     * Trims leading newlines/carriage returns/spaces from a {@link dev.otectus.mcaconversations.conversation.UtteranceTag.Kind#FEEDBACK}
     * subtree before leaving options in chat without the preceding villager line.
     */
    public static Component trimLeadingBreaks(Component component) {
        if (component == null) {
            return Component.empty();
        }
        var tag = dev.otectus.mcaconversations.conversation.UtteranceTag.read(component).orElse(null);
        Component inner = dev.otectus.mcaconversations.conversation.UtteranceTag.speechCarrier(component);
        boolean[] done = {false};
        Component trimmed = trimLeadingWhitespaceNode(inner, done);
        if (trimmed == inner) {
            return component;
        }
        if (tag != null && dev.otectus.mcaconversations.conversation.UtteranceTag.read(trimmed).isEmpty()) {
            return dev.otectus.mcaconversations.conversation.UtteranceTag.apply(trimmed, tag);
        }
        return trimmed;
    }

    private static Component trimLeadingWhitespaceNode(Component node, boolean[] done) {
        if (done[0] || node == null) {
            return node;
        }
        Component base = node;
        ComponentContents contents = node.getContents();
        if (contents == PlainTextContents.EMPTY) {
            if (node.getSiblings().isEmpty()) {
                return node;
            }
        } else if (contents instanceof PlainTextContents lc) {
            String text = lc.text();
            int idx = 0;
            while (idx < text.length() && (text.charAt(idx) == '\n' || text.charAt(idx) == '\r' || text.charAt(idx) == ' ')) {
                idx++;
            }
            if (idx < text.length()) {
                done[0] = true;
                if (idx == 0) {
                    return node;
                }
                MutableComponent rebuilt = Component.literal(text.substring(idx)).setStyle(node.getStyle());
                node.getSiblings().forEach(rebuilt::append);
                return rebuilt;
            }
            if (node.getSiblings().isEmpty()) {
                return Component.empty().setStyle(node.getStyle());
            }
            base = Component.empty().setStyle(node.getStyle());
        } else {
            done[0] = true;
            return node;
        }

        List<Component> origSiblings = node.getSiblings();
        if (origSiblings.isEmpty()) {
            return base;
        }
        List<Component> mappedSiblings = new ArrayList<>(origSiblings.size());
        for (Component sib : origSiblings) {
            if (done[0]) {
                mappedSiblings.add(sib);
                continue;
            }
            Component next = trimLeadingWhitespaceNode(sib, done);
            if (!done[0] && next.getString().isEmpty() && next.getSiblings().isEmpty()
                    && next.getStyle().getClickEvent() == null) {
                continue;
            }
            mappedSiblings.add(next);
        }
        MutableComponent rebuilt = base == node ? node.plainCopy().setStyle(node.getStyle())
                : base.copy();
        for (Component sib : mappedSiblings) {
            rebuilt.append(sib);
        }
        return rebuilt;
    }

    private record Match(String speaker, int bodyStart, FormatKind kind) {
    }

    @Nullable
    private static Match matchDelimiters(String plain, @Nullable String customFormat) {
        Match custom = matchCustomFormat(plain, customFormat);
        if (custom != null) {
            return custom;
        }
        Match angle = matchBracketed(plain, '<', '>', FormatKind.ANGLE_BRACKETS);
        if (angle != null) {
            return angle;
        }
        Match square = matchBracketed(plain, '[', ']', FormatKind.SQUARE_BRACKETS);
        if (square != null) {
            return square;
        }
        return matchColon(plain);
    }

    @Nullable
    private static Match matchCustomFormat(String plain, @Nullable String customFormat) {
        if (customFormat == null || customFormat.isEmpty() || "%1$s: %2$s".equals(customFormat)) {
            return null;
        }
        int p1 = customFormat.indexOf("%1$s");
        int p2 = customFormat.indexOf("%2$s");
        if (p1 < 0 || p2 <= p1 + 4) {
            return null;
        }
        String prefix = stripLegacyCodes(customFormat.substring(0, p1));
        String sep = stripLegacyCodes(customFormat.substring(p1 + 4, p2));
        String suffix = stripLegacyCodes(customFormat.substring(p2 + 4));
        if (sep.isEmpty() || !plain.startsWith(prefix)) {
            return null;
        }
        int sepIndex = plain.indexOf(sep, prefix.length());
        if (sepIndex <= prefix.length()) {
            return null;
        }
        String speaker = plain.substring(prefix.length(), sepIndex);
        if (containsLineBreak(speaker) || speaker.length() > MAX_SPEAKER_LEN) {
            return null;
        }
        if (!suffix.isEmpty() && !plain.endsWith(suffix)) {
            return null;
        }
        int bodyStart = sepIndex + sep.length();
        return new Match(speaker, bodyStart, FormatKind.CUSTOM_TEMPLATE);
    }

    @Nullable
    private static Match matchBracketed(String plain, char open, char close, FormatKind kind) {
        if (plain.isEmpty() || plain.charAt(0) != open) {
            return null;
        }
        int end = plain.indexOf(close, 1);
        if (end <= 1 || end - 1 > MAX_SPEAKER_LEN) {
            return null;
        }
        String speaker = plain.substring(1, end);
        if (speaker.indexOf(open) >= 0 || containsLineBreak(speaker)) {
            return null;
        }
        int after = end + 1;
        if (after < plain.length() && (plain.charAt(after) == ':' || plain.charAt(after) == '\uFF1A')) {
            after++;
        }
        if (after >= plain.length() || (plain.charAt(after) != ' ' && plain.charAt(after) != '\t')) {
            return null;
        }
        return new Match(speaker, after + 1, kind);
    }

    @Nullable
    private static Match matchColon(String plain) {
        int limit = Math.min(plain.length(), MAX_SPEAKER_LEN + 1);
        for (int i = 1; i < limit; i++) {
            char ch = plain.charAt(i);
            if (ch == '\n' || ch == '\r') {
                return null;
            }
            if (ch == ':') {
                if (i + 1 < plain.length() && (plain.charAt(i + 1) == ' ' || plain.charAt(i + 1) == '\t')) {
                    return new Match(plain.substring(0, i), i + 2, FormatKind.COLON);
                }
            } else if (ch == '\uFF1A') {
                if (i + 1 < plain.length()) {
                    return new Match(plain.substring(0, i), i + 1, FormatKind.COLON);
                }
            }
        }
        return null;
    }

    private static Optional<Component> extractTranslatablePairBody(
            Component message, String parsedSpeaker, String rawBodyPlain) {
        if (!(message.getContents() instanceof TranslatableContents tc) || !message.getSiblings().isEmpty()) {
            return Optional.empty();
        }
        Object[] args = tc.getArgs();
        if (args.length != 2 || !(args[1] instanceof Component argBody)) {
            return Optional.empty();
        }
        String arg0 = stripLegacyAndMarkup(argToString(args[0]));
        if (!arg0.equals(stripLegacyAndMarkup(parsedSpeaker))) {
            return Optional.empty();
        }
        String arg1Plain = stripLegacyAndMarkup(argBody.getString());
        if (arg1Plain.isEmpty()) {
            return Optional.empty();
        }
        String bodyNorm = stripOuterQuotes(stripLegacyAndMarkup(rawBodyPlain));
        if (!arg1Plain.equals(bodyNorm) && !arg1Plain.equals(stripLegacyAndMarkup(rawBodyPlain))) {
            return Optional.empty();
        }
        return Optional.of(argBody);
    }

    private static String argToString(Object arg) {
        return arg instanceof Component c ? c.getString() : String.valueOf(arg);
    }

    private static String stripOuterQuotes(String text) {
        if (text.length() >= 2 && QUOTE_OPENERS.contains(text.charAt(0))
                && QUOTE_CLOSERS.contains(text.charAt(text.length() - 1))) {
            return text.substring(1, text.length() - 1).trim();
        }
        return text;
    }

    @Nullable
    private static Component extractRichBody(Component message, List<StyledRun> runs, int bodyStart) {
        if (!(message.getContents() instanceof TranslatableContents) && !message.getSiblings().isEmpty()) {
            Optional<Component> fromSiblings = sliceSiblingsAt(message, bodyStart);
            if (fromSiblings.isPresent()) {
                return fromSiblings.get();
            }
        }
        return sliceRuns(runs, bodyStart);
    }

    private static Optional<Component> sliceSiblingsAt(Component root, int bodyStart) {
        Style rootStyle = root.getStyle();
        List<Component> pieces = new ArrayList<>();
        String ownText = ownLiteralText(root);
        if (!ownText.isEmpty()) {
            pieces.add(Component.literal(ownText).setStyle(rootStyle));
        }
        for (Component sib : root.getSiblings()) {
            pieces.add(inheritParentStyle(sib, rootStyle));
        }

        int pos = 0;
        List<Component> kept = new ArrayList<>();
        for (int i = 0; i < pieces.size(); i++) {
            Component piece = pieces.get(i);
            String cleanPiece = stripLegacyCodes(piece.getString());
            int len = cleanPiece.length();
            if (kept.isEmpty()) {
                if (pos + len <= bodyStart) {
                    pos += len;
                    continue;
                }
                if (pos == bodyStart) {
                    kept.add(piece);
                } else {
                    int localOffset = bodyStart - pos;
                    if (piece.getContents() instanceof PlainTextContents && piece.getSiblings().isEmpty()) {
                        Component tail = sliceSingleLiteral(piece, localOffset);
                        if (tail != null && !stripLegacyCodes(tail.getString()).isEmpty()) {
                            kept.add(tail);
                        }
                    } else {
                        return Optional.empty();
                    }
                }
            } else {
                kept.add(piece);
            }
            pos += len;
        }
        if (kept.isEmpty()) {
            return Optional.empty();
        }
        if (kept.size() == 1) {
            return Optional.of(kept.get(0));
        }
        MutableComponent out = Component.empty();
        for (Component part : kept) {
            out.append(part);
        }
        return Optional.of(out);
    }

    private static String ownLiteralText(Component component) {
        return component.getContents() instanceof PlainTextContents lc ? lc.text() : "";
    }

    private static Component inheritParentStyle(Component child, Style parent) {
        if (parent == null || parent.isEmpty()) {
            return child;
        }
        MutableComponent copy = child.plainCopy();
        copy.setStyle(child.getStyle().applyTo(parent));
        for (Component sib : child.getSiblings()) {
            copy.append(sib);
        }
        return copy;
    }

    @Nullable
    private static Component sliceSingleLiteral(Component piece, int cleanOffset) {
        List<StyledRun> runs = expandRuns(piece);
        return sliceRuns(runs, cleanOffset);
    }

    @Nullable
    private static Component sliceRuns(List<StyledRun> runs, int offset) {
        int pos = 0;
        MutableComponent out = Component.empty();
        List<StyledRun> kept = new ArrayList<>();
        for (StyledRun run : runs) {
            int len = run.text().length();
            if (pos + len <= offset) {
                pos += len;
                continue;
            }
            int localStart = Math.max(0, offset - pos);
            String slice = run.text().substring(localStart);
            if (!slice.isEmpty()) {
                kept.add(new StyledRun(run.style(), slice));
            }
            pos += len;
        }
        if (kept.isEmpty()) {
            return null;
        }
        if (kept.size() == 1) {
            StyledRun only = kept.get(0);
            return Component.literal(only.text()).setStyle(only.style());
        }
        for (StyledRun run : kept) {
            out.append(Component.literal(run.text()).setStyle(run.style()));
        }
        return out;
    }

    private static List<StyledRun> expandRuns(Component root) {
        List<StyledRun> out = new ArrayList<>();
        root.visit((style, text) -> {
            if (text != null && !text.isEmpty()) {
                appendExpandedLegacy(out, style, text);
            }
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    private static void appendExpandedLegacy(List<StyledRun> out, Style baseStyle, String text) {
        if (text.indexOf('\u00A7') < 0) {
            out.add(new StyledRun(baseStyle, text));
            return;
        }
        Style current = baseStyle;
        StringBuilder buf = new StringBuilder();
        int len = text.length();
        for (int i = 0; i < len; i++) {
            char ch = text.charAt(i);
            if (ch == '\u00A7' && i + 1 < len) {
                char code = text.charAt(i + 1);
                ChatFormatting fmt = ChatFormatting.getByCode(code);
                if (buf.length() > 0) {
                    out.add(new StyledRun(current, buf.toString()));
                    buf.setLength(0);
                }
                if (fmt != null) {
                    current = current.applyLegacyFormat(fmt);
                }
                i++;
                continue;
            }
            buf.append(ch);
        }
        if (buf.length() > 0) {
            out.add(new StyledRun(current, buf.toString()));
        }
    }

    private static int skipHorizontalSpace(String text, int start) {
        int i = start;
        while (i < text.length() && (text.charAt(i) == ' ' || text.charAt(i) == '\t')) {
            i++;
        }
        return i;
    }

    private static boolean containsLineBreak(String text) {
        return text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0;
    }

    /** Normalized token helper exposed for tests and matcher parity. */
    static String normalizeToken(String text) {
        return stripLegacyAndMarkup(text).toLowerCase(Locale.ROOT);
    }
}
