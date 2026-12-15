package dev.otectus.mcaconversations.client.dialogue.emotion;

import dev.otectus.mcaconversations.client.townstead.ConversationsEmotionTags;
import dev.otectus.mcaconversations.compat.mca.McaHandles;
import dev.otectus.mcaconversations.conversation.UtteranceTag;
import dev.otectus.mcaconversations.locale.LineVoice;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

/**
 * Resolves emotion markup from inline text OR Conversations' emotion sidecars while preserving
 * Minecraft component styles, speaker prefixes, and {@link UtteranceTag} metadata.
 */
public final class EmotionSourceResolver {

    private EmotionSourceResolver() {
    }

    /**
     * Resolves inline emotion tags first, falling back to Conversations' key/resolved-text sidecars
     * when the active lang file carries plain text.
     */
    public static EmotionMarkupParser.ParsedDialogue resolve(
            FormattedText source, Component speakerName, boolean silent) {
        if (source == null) {
            return EmotionMarkupParser.ParsedDialogue.EMPTY;
        }
        EmotionMarkupParser.ParsedDialogue parsed = EmotionMarkupParser.parse(source);
        if (parsed.hadMarkup() || parsed.plainText().isEmpty()) {
            return parsed;
        }
        String tagged = lookupSidecarForSource(source, parsed.plainText());
        if (tagged == null || tagged.isEmpty()) {
            return parsed;
        }
        String strippedSidecar = EmotionMarkupParser.stripToPlainText(tagged);
        if (!strippedSidecar.equals(parsed.plainText())) {
            return parsed;
        }
        FormattedText spliced = spliceTaggedWithSourceStyles(source, parsed.plainText(), tagged);
        EmotionMarkupParser.ParsedDialogue resolved = EmotionMarkupParser.parse(spliced);
        return resolved.plainText().equals(parsed.plainText()) ? resolved : parsed;
    }

    /** Formats any component statically for history drawers or non-animated surfaces (never leaks raw tags). */
    public static Component formatStatic(
            Component component, EmotionProfile.SurfaceTone tone, boolean applyFormatting) {
        if (component == null) {
            return Component.empty();
        }
        EmotionMarkupParser.ParsedDialogue parsed = resolve(component, null, false);
        if (!parsed.hadMarkup()) {
            return component;
        }
        Component formatted = parsed.toStaticStyledComponent(tone, applyFormatting);
        Optional<UtteranceTag.Id> id = UtteranceTag.read(component);
        return id.isPresent() ? UtteranceTag.apply(formatted, id.get()) : formatted;
    }

    /** Sanitizes a component for history storage so raw emotion tags are never stored. */
    public static Component sanitizeForStorage(
            Component component, EmotionProfile.SurfaceTone tone, boolean applyFormatting) {
        return formatStatic(component, tone, applyFormatting);
    }

    /**
     * Formats an incoming chat/system message statically when it contains emotion markup or belongs to a
     * tagged villager utterance, preserving speaker prefixes, heart feedback, options, and {@link UtteranceTag}.
     */
    public static Component formatForChat(
            Component original, boolean applyFormatting, EmotionProfile.SurfaceTone tone) {
        if (original == null) {
            return null;
        }
        String raw = original.getString();
        boolean hasAngle = EmotionMarkupParser.containsPotentialMarkup(raw);
        Optional<UtteranceTag.Located> located = UtteranceTag.locate(original);
        if (!hasAngle && located.isEmpty()) {
            return original;
        }
        if (located.isPresent() && located.get().id().kind() == UtteranceTag.Kind.NPC_LINE) {
            Component carrier = located.get().carrier();
            Component formattedCarrier = formatCarrierKeepingTag(carrier, located.get().id(), applyFormatting, tone);
            if (formattedCarrier != carrier) {
                return replaceSubtree(original, carrier, formattedCarrier);
            }
            if (!hasAngle) {
                return original;
            }
        }
        EmotionMarkupParser.ParsedDialogue parsed = resolve(original, null, false);
        if (!parsed.hadMarkup()) {
            return original;
        }
        Component formatted = parsed.toStaticStyledComponent(tone, applyFormatting);
        if (located.isPresent()) {
            formatted = UtteranceTag.apply(formatted, located.get().id());
        }
        return formatted;
    }

    /**
     * Sanitizes a component before handing it to MCA's TTS / SpeechManager so tags are never read aloud.
     * Leaves {@link TranslatableContents} untouched so MCA's {@code CommonSpeechManager} key association
     * continues to match voice packs.
     */
    public static Component sanitizeForSpeech(Component spoken) {
        if (spoken == null) {
            return null;
        }
        if (spoken.getContents() instanceof TranslatableContents) {
            return spoken;
        }
        String raw = spoken.getString();
        if (!EmotionMarkupParser.containsPotentialMarkup(raw)) {
            return spoken;
        }
        String plain = EmotionMarkupParser.stripToPlainText(raw);
        if (plain.equals(raw)) {
            return spoken;
        }
        return Component.literal(plain).withStyle(spoken.getStyle());
    }

    private static Component formatCarrierKeepingTag(
            Component carrier, UtteranceTag.Id id, boolean applyFormatting, EmotionProfile.SurfaceTone tone) {
        Component inner = UtteranceTag.speechCarrier(carrier);
        EmotionMarkupParser.ParsedDialogue parsed = resolve(inner, null, false);
        if (!parsed.hadMarkup()) {
            return carrier;
        }
        Component styled = parsed.toStaticStyledComponent(tone, applyFormatting);
        return UtteranceTag.apply(styled, id);
    }

    private static Component replaceSubtree(Component node, Component target, Component replacement) {
        if (node == target) {
            return replacement;
        }
        boolean argsChanged = false;
        Object[] mappedArgs = null;
        if (node.getContents() instanceof TranslatableContents tc) {
            Object[] origArgs = tc.getArgs();
            for (int i = 0; i < origArgs.length; i++) {
                if (origArgs[i] instanceof Component argComp) {
                    Component next = replaceSubtree(argComp, target, replacement);
                    if (next != argComp) {
                        if (!argsChanged) {
                            mappedArgs = origArgs.clone();
                            argsChanged = true;
                        }
                        mappedArgs[i] = next;
                    }
                }
            }
        }
        List<Component> siblings = node.getSiblings();
        boolean siblingsChanged = false;
        List<Component> mappedSiblings = siblings.isEmpty() ? List.of() : new ArrayList<>(siblings.size());
        for (Component child : siblings) {
            Component next = replaceSubtree(child, target, replacement);
            if (next != child) {
                siblingsChanged = true;
            }
            mappedSiblings.add(next);
        }
        if (!argsChanged && !siblingsChanged) {
            return node;
        }
        MutableComponent copy;
        if (argsChanged && node.getContents() instanceof TranslatableContents tc) {
            copy = tc.getFallback() == null
                    ? Component.translatable(tc.getKey(), mappedArgs)
                    : Component.translatableWithFallback(tc.getKey(), tc.getFallback(), mappedArgs);
            copy.setStyle(node.getStyle());
        } else {
            copy = node.plainCopy().setStyle(node.getStyle());
        }
        for (Component child : mappedSiblings) {
            copy.append(child);
        }
        return copy;
    }

    private static String lookupSidecarForSource(FormattedText source, String fullPlain) {
        if (source instanceof Component root) {
            String byKey = lookupSidecarByComponentKey(root, fullPlain);
            if (byKey != null) {
                return byKey;
            }
        }
        return ConversationsEmotionTags.lookupByResolvedText(fullPlain);
    }

    private static String lookupSidecarByComponentKey(Component root, String fullPlain) {
        Deque<Component> queue = new ArrayDeque<>();
        queue.add(root);
        int visited = 0;
        while (!queue.isEmpty() && visited++ < 64) {
            Component node = queue.removeFirst();
            if (node.getContents() instanceof TranslatableContents tc) {
                String rawKey = tc.getKey();
                if (rawKey != null && !rawKey.isEmpty() && !"%s".equals(rawKey)) {
                    String candidate = lookupKeyVariants(rawKey);
                    if (candidate != null) {
                        String stripped = EmotionMarkupParser.stripToPlainText(candidate);
                        if (stripped.equals(fullPlain)) {
                            return candidate;
                        }
                        if (fullPlain.endsWith(stripped) && fullPlain.length() > stripped.length()) {
                            String prefix = fullPlain.substring(0, fullPlain.length() - stripped.length());
                            if (prefix.endsWith(": ")) {
                                return prefix + candidate;
                            }
                        }
                    }
                }
                for (Object arg : tc.getArgs()) {
                    if (arg instanceof Component nested) {
                        queue.addLast(nested);
                    }
                }
            }
            queue.addAll(node.getSiblings());
        }
        return null;
    }

    private static String lookupKeyVariants(String rawKey) {
        String strippedKey = LineVoice.stripMarkers(rawKey);
        try {
            String resolved = McaHandles.Speech.applyFallback(rawKey);
            if (resolved != null && !resolved.isEmpty()) {
                String hit = ConversationsEmotionTags.lookupByKey(resolved);
                if (hit != null) {
                    return hit;
                }
            }
        } catch (Throwable ignored) {
        }
        String hit = ConversationsEmotionTags.lookupByKey(strippedKey);
        if (hit != null) {
            return hit;
        }
        return rawKey.equals(strippedKey) ? null : ConversationsEmotionTags.lookupByKey(rawKey);
    }

    /**
     * Preserves leading prefix styling (e.g. speaker name color/bold) and base run style when splicing
     * a sidecar-tagged string onto an existing {@link FormattedText}.
     */
    private static FormattedText spliceTaggedWithSourceStyles(
            FormattedText source, String plain, String tagged) {
        int sep = plain.indexOf(": ");
        if (sep > 0 && tagged.startsWith(plain.substring(0, sep + 2))) {
            Style prefixStyle = styleAtOffset(source, 0);
            Style bodyStyle = styleAtOffset(source, sep + 2);
            MutableComponent out = Component.empty();
            out.append(Component.literal(plain.substring(0, sep + 2)).setStyle(prefixStyle));
            out.append(Component.literal(tagged.substring(sep + 2)).setStyle(bodyStyle));
            return out;
        }
        return Component.literal(tagged).setStyle(styleAtOffset(source, 0));
    }

    private static Style styleAtOffset(FormattedText source, int targetUtf16Offset) {
        int[] cursor = {0};
        Style[] found = {source instanceof Component c ? c.getStyle() : Style.EMPTY};
        source.visit((style, text) -> {
            if (text == null || text.isEmpty()) {
                return Optional.empty();
            }
            int end = cursor[0] + text.length();
            if (targetUtf16Offset >= cursor[0] && targetUtf16Offset < end) {
                found[0] = style;
                return Optional.of(Boolean.TRUE);
            }
            cursor[0] = end;
            return Optional.empty();
        }, Style.EMPTY);
        return found[0];
    }
}
