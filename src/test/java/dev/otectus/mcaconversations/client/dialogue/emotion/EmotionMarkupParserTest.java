package dev.otectus.mcaconversations.client.dialogue.emotion;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EmotionMarkupParserTest {

    private static final List<String> ALL_EMOTIONS = List.of(
            "happy", "angry", "sad", "scared", "whisper", "yell", "frozen",
            "burning", "nervous", "flirty", "mysterious", "drunk", "sleepy", "excited"
    );

    @AfterEach
    void resetRegistry() {
        EmotionProfileRegistry.resetToDefaults();
    }

    @Test
    void parsesAllBuiltInEmotionsAndRemovesAllMarkup() {
        for (String emotion : ALL_EMOTIONS) {
            String raw = "Before <" + emotion + ">inner words</" + emotion + "> after.";
            EmotionMarkupParser.ParsedDialogue parsed = EmotionMarkupParser.parse(raw);
            assertTrue(parsed.hadMarkup(), "expected markup detected for " + emotion);
            assertTrue(parsed.hadRecognizedEmotions(), "expected recognized emotion for " + emotion);
            assertEquals("Before inner words after.", parsed.plainText());
            assertFalse(parsed.toPlainComponent().getString().contains("<"));
            assertFalse(parsed.toStaticStyledComponent(EmotionProfile.SurfaceTone.DARK, true)
                    .getString().contains("<"));
            assertFalse(parsed.toStaticStyledComponent(EmotionProfile.SurfaceTone.DARK, false)
                    .getString().contains("<"));
            assertEquals(emotion, parsed.spans().get(1).emotionId());
        }
    }

    @Test
    void supportsMultipleSpansCaseInsensitiveWhitespaceAndNestedEmotions() {
        String raw = "One <  HAPPY >sunny</happy> day turned <NERVOUS>cold, then <SCARED>terrifying!</SCARED> Fast</nervous>.";
        EmotionMarkupParser.ParsedDialogue parsed = EmotionMarkupParser.parse(raw);
        assertEquals("One sunny day turned cold, then terrifying! Fast.", parsed.plainText());

        boolean sawHappy = false;
        boolean sawNervousOnly = false;
        boolean sawNestedScared = false;
        for (EmotionMarkupParser.StyledSpan span : parsed.spans()) {
            if ("sunny".equals(span.text())) {
                sawHappy = "happy".equals(span.emotionId());
            } else if ("cold, then ".equals(span.text())) {
                sawNervousOnly = "nervous".equals(span.emotionId());
            } else if ("terrifying!".equals(span.text())) {
                sawNestedScared = "scared".equals(span.emotionId())
                        && List.of("nervous", "scared").equals(span.emotionStack());
            }
        }
        assertTrue(sawHappy && sawNervousOnly && sawNestedScared, "expected nested stack resolution");
    }

    @Test
    void recoversMalformedUnknownAndUnclosedTagsWhilePreservingLiteralAngleBrackets() {
        assertEquals("calm then shaky",
                EmotionMarkupParser.stripToPlainText("calm then <nervous>shaky"));
        assertEquals("mismatched stays clean",
                EmotionMarkupParser.stripToPlainText("<happy>mismatched</sad> stays clean"));
        assertEquals("stray close clean",
                EmotionMarkupParser.stripToPlainText("stray close</happy> clean"));
        assertEquals("unknown paired tag disappears",
                EmotionMarkupParser.stripToPlainText("<totally_unknown>unknown paired</totally_unknown> tag disappears"));
        assertEquals("self closed clean",
                EmotionMarkupParser.stripToPlainText("<custom_marker/>self closed clean"));

        // Non-markup literal angle brackets (player/chat handles, math comparisons) must stay untouched.
        String nonMarkup = "<Steve> Hey! 2 < 5 and 9 > 4 <> empty.";
        EmotionMarkupParser.ParsedDialogue parsed = EmotionMarkupParser.parse(nonMarkup);
        assertFalse(parsed.hadRecognizedEmotions());
        assertEquals(nonMarkup, parsed.plainText());
    }

    @Test
    void preservesExistingComponentStylesExplicitColorsAndUnicodeSurrogates() {
        MutableComponent rich = Component.literal("Olá ")
                .append(Component.literal("<happy>você 😊</happy>").withStyle(Style.EMPTY.withUnderlined(true)))
                .append(Component.literal(" e "))
                .append(Component.literal("<excited>café ☕</excited>").withStyle(Style.EMPTY.withColor(ChatFormatting.GOLD)));

        EmotionMarkupParser.ParsedDialogue parsed = EmotionMarkupParser.parse(rich);
        assertEquals("Olá você 😊 e café ☕", parsed.plainText());
        assertEquals(Character.codePointCount(parsed.plainText(), 0, parsed.plainText().length()),
                parsed.codePointCount());

        EmotionMarkupParser.StyledSpan happySpan = parsed.spans().stream()
                .filter(s -> s.text().contains("você"))
                .findFirst()
                .orElseThrow();
        assertTrue(happySpan.effectiveStyle(EmotionProfile.SurfaceTone.DARK, true).isUnderlined());
        assertNotNull(happySpan.effectiveStyle(EmotionProfile.SurfaceTone.DARK, true).getColor());

        EmotionMarkupParser.StyledSpan goldSpan = parsed.spans().stream()
                .filter(s -> s.text().contains("café"))
                .findFirst()
                .orElseThrow();
        Style staticStyled = goldSpan.effectiveStyle(EmotionProfile.SurfaceTone.DARK, true);
        assertNotNull(staticStyled.getColor());
        assertEquals(ChatFormatting.GOLD.getColor(), staticStyled.getColor().getValue(),
                "explicit non-root inner component color must not be overwritten by outer emotion");
    }

    @Test
    void stripsAndAccentsLeadingSpeakerPrefixAcrossEmotions() {
        EmotionMarkupParser.ParsedDialogue parsed = EmotionMarkupParser.parse("Stephan: <happy>Good morning!</happy>");
        EmotionMarkupParser.ParsedDialogue accented = parsed.withLeadingSpeakerAccent(
                Component.literal("Stephan"), false, true);
        assertEquals("Stephan: Good morning!", accented.plainText());
        assertTrue(accented.spans().get(0).baseStyle().isBold());
        assertEquals("happy", accented.spans().get(accented.spans().size() - 1).emotionId());

        EmotionMarkupParser.ParsedDialogue stripped = accented.stripLeadingSpeakerPrefix(
                Component.literal("Stephan"), false);
        assertEquals("Good morning!", stripped.plainText());
        assertEquals("happy", stripped.spans().get(0).emotionId());
        assertEquals(0, stripped.spans().get(0).startCodePoint());
    }
}
