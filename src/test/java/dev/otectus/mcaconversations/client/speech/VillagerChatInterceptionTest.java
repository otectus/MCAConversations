package dev.otectus.mcaconversations.client.speech;

import dev.otectus.mcaconversations.conversation.UtteranceTag;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies all three client interception tiers:
 * - {@link VillagerChatParser}: colon, CJK colon, angle/square brackets, Townstead legacy formatting,
 *   translatable pairs, custom templates, ClickEvent/command/system-key rejection.
 * - {@link VillagerSpeakerMatcher}: exact matching, Townstead surname/title matching, player exclusion,
 *   duplicate-name disambiguation.
 * - {@link VillagerChatInterceptor}: UtteranceTag routing (preserving interactive options) and
 *   PendingVillagerMessage correlation (including Townstead tag-stripped literals and GUI suppression).
 */
class VillagerChatInterceptionTest {

    // --- VillagerChatParser ------------------------------------------------------------------------

    @Test
    void parsesColonAngleSquareCjkAndCustomTemplateFormats() {
        var colon = VillagerChatParser.parse(Component.literal("Ada: Good morning!"), "%1$s: %2$s").orElseThrow();
        assertEquals("Ada", colon.speakerName());
        assertEquals("Good morning!", colon.body().getString());
        assertEquals(VillagerChatParser.FormatKind.COLON, colon.kind());

        var cjk = VillagerChatParser.parse(Component.literal("Ada\uFF1A你好！"), "%1$s: %2$s").orElseThrow();
        assertEquals("Ada", cjk.speakerName());
        assertEquals("你好！", cjk.body().getString());

        var angle = VillagerChatParser.parse(Component.literal("<Ada> Watch out!"), "%1$s: %2$s").orElseThrow();
        assertEquals("Ada", angle.speakerName());
        assertEquals("Watch out!", angle.body().getString());
        assertEquals(VillagerChatParser.FormatKind.ANGLE_BRACKETS, angle.kind());

        var angleColon = VillagerChatParser.parse(Component.literal("<Ada>: Watch out!"), "%1$s: %2$s").orElseThrow();
        assertEquals("Ada", angleColon.speakerName());
        assertEquals("Watch out!", angleColon.body().getString());

        var square = VillagerChatParser.parse(Component.literal("[Ada] Ready to help."), "%1$s: %2$s").orElseThrow();
        assertEquals("Ada", square.speakerName());
        assertEquals("Ready to help.", square.body().getString());
        assertEquals(VillagerChatParser.FormatKind.SQUARE_BRACKETS, square.kind());

        var custom = VillagerChatParser.parse(
                Component.literal("Ada says -> Hello!"), "%1$s says -> %2$s").orElseThrow();
        assertEquals("Ada", custom.speakerName());
        assertEquals("Hello!", custom.body().getString());
        assertEquals(VillagerChatParser.FormatKind.CUSTOM_TEMPLATE, custom.kind());
    }

    @Test
    void preservesTownsteadLegacyItalicAndAddonTranslatableBodies() {
        // Townstead StoryCalls format: "§7Name: §oLine"
        var storyCall = VillagerChatParser.parse(
                Component.literal("§7Ada Vance: §oOver here!"), "%1$s: %2$s").orElseThrow();
        assertEquals("Ada Vance", storyCall.speakerName());
        assertEquals("Over here!", storyCall.body().getString());
        assertTrue(storyCall.body().getStyle().isItalic());

        // MCA: Quests formatSpokenChatLine: empty().append(name).append(": ").append(translatable)
        Component questLine = Component.empty()
                .append(Component.literal("Ada").withStyle(ChatFormatting.WHITE))
                .append(Component.literal(": ").withStyle(ChatFormatting.GRAY))
                .append(Component.translatableWithFallback("quest.test.accept", "Bring me wheat.")
                        .withStyle(ChatFormatting.GRAY));
        var parsedQuest = VillagerChatParser.parse(questLine, "%1$s: %2$s").orElseThrow();
        assertEquals("Ada", parsedQuest.speakerName());
        assertTrue(parsedQuest.body().getContents() instanceof TranslatableContents tc
                && "quest.test.accept".equals(tc.getKey()),
                "sibling extraction must preserve TranslatableContents for sidecar emotion lookup");

        // MCA: Activities format: "<" + name + "> " + body
        Component activityLine = Component.literal("<")
                .append(Component.literal("Ada"))
                .append("> ")
                .append(Component.translatableWithFallback("activity.test.say", "Let's fish!"));
        var parsedAct = VillagerChatParser.parse(activityLine, "%1$s: %2$s").orElseThrow();
        assertEquals("Ada", parsedAct.speakerName());
        assertTrue(parsedAct.body().getContents() instanceof TranslatableContents tc
                && "activity.test.say".equals(tc.getKey()));

        // MCA: Crime / MCA: Quests 2-arg translatable templates
        Component crimeLine = Component.translatableWithFallback(
                "mcacrime.dialogue.line", "%s: %s",
                Component.literal("Guard"),
                Component.translatableWithFallback("dialogue.mcacrime.guard_challenge.generic", "Halt!"));
        var parsedCrime = VillagerChatParser.parse(crimeLine, "%1$s: %2$s").orElseThrow();
        assertEquals("Guard", parsedCrime.speakerName());
        assertEquals(VillagerChatParser.FormatKind.TRANSLATABLE_PAIR, parsedCrime.kind());
        assertTrue(parsedCrime.body().getContents() instanceof TranslatableContents tc
                && "dialogue.mcacrime.guard_challenge.generic".equals(tc.getKey()));

        Component hintLine = Component.translatableWithFallback(
                "mcaquests.hint.says", "%1$s: \u201C%2$s\u201D",
                Component.literal("Ada"),
                Component.translatableWithFallback("mcaquests.hint.answer", "Check the river."));
        var parsedHint = VillagerChatParser.parse(hintLine, "%1$s: %2$s").orElseThrow();
        assertEquals("Ada", parsedHint.speakerName());
        assertEquals(VillagerChatParser.FormatKind.TRANSLATABLE_PAIR, parsedHint.kind());
        assertTrue(parsedHint.body().getContents() instanceof TranslatableContents tc
                && "mcaquests.hint.answer".equals(tc.getKey()));
    }

    @Test
    void rejectsInteractiveIndentedInlineEmotionTagsAndSystemKeys() {
        Component clickable = Component.literal("Ada: Click ").append(
                Component.literal("[here]").withStyle(s -> s.withClickEvent(
                        new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "1"))));
        assertTrue(VillagerChatParser.parse(clickable, "%1$s: %2$s").isEmpty());

        assertTrue(VillagerChatParser.parse(Component.literal("  Ada: debug status"), "%1$s: %2$s").isEmpty());
        assertTrue(VillagerChatParser.parse(Component.literal("<happy>Hello!</happy>"), "%1$s: %2$s").isEmpty());
        assertTrue(VillagerChatParser.parse(Component.literal("Time:12:00"), "%1$s: %2$s").isEmpty());

        assertTrue(VillagerChatParser.parse(
                Component.translatableWithFallback("mcareputation.feedback.change", "%s: %s — %s",
                        "Ada", "trusted", "helped"),
                "%1$s: %2$s").isEmpty());
        assertTrue(VillagerChatParser.parse(
                Component.translatableWithFallback("mcacrime.command.bounty.quote", "Bounty on %s: %s.",
                        "Ada", "10"),
                "%1$s: %2$s").isEmpty());
        assertTrue(VillagerChatParser.parse(
                Component.translatableWithFallback("mcaquests.work.paused", "%s: paused", "Ada"),
                "%1$s: %2$s").isEmpty());
        assertTrue(VillagerChatParser.parse(
                Component.translatableWithFallback("commands.message.display.incoming", "%s whispers to you: %s",
                        "Ada", "hi"),
                "%1$s: %2$s").isEmpty());
    }

    // --- VillagerSpeakerMatcher --------------------------------------------------------------------

    @Test
    void matchesExactAndTownsteadNamesExcludesPlayersAndDisambiguatesDuplicates() {
        UUID nearId = UUID.randomUUID();
        UUID farLookedId = UUID.randomUUID();
        var near = new VillagerSpeakerMatcher.Candidate(nearId, 1, List.of("Ada"), 16.0D, false);
        var farLooked = new VillagerSpeakerMatcher.Candidate(farLookedId, 2, List.of("Ada"), 64.0D, true);

        // Looked-at villager wins over closer unlooked duplicate
        assertEquals(farLookedId,
                VillagerSpeakerMatcher.match("Ada", List.of("Otectus"), List.of(near, farLooked))
                        .orElseThrow().uuid());

        // Townstead surname / titled formats
        assertEquals(nearId,
                VillagerSpeakerMatcher.match("Ada Vance", List.of(), List.of(near)).orElseThrow().uuid());
        assertEquals(nearId,
                VillagerSpeakerMatcher.match("Vance Ada", List.of(), List.of(near)).orElseThrow().uuid());
        assertEquals(nearId,
                VillagerSpeakerMatcher.match("Ada (Guard)", List.of(), List.of(near)).orElseThrow().uuid());
        assertEquals(nearId,
                VillagerSpeakerMatcher.match("Guard Ada", List.of(), List.of(near)).orElseThrow().uuid());

        // Player name collision must never hijack player chat
        assertTrue(VillagerSpeakerMatcher.match("Otectus", List.of("Otectus"),
                List.of(new VillagerSpeakerMatcher.Candidate(UUID.randomUUID(), 9, List.of("Otectus"), 4.0D, true)))
                .isEmpty());

        // Unknown system speaker never matches
        assertTrue(VillagerSpeakerMatcher.match("System", List.of("Otectus"), List.of(near)).isEmpty());
    }

    // --- VillagerChatInterceptor -------------------------------------------------------------------

    @Test
    void taggedDecisionsSuppressNpcLineAndPreserveInteractiveOptions() {
        UUID conv = UUID.randomUUID();
        UUID speaker = UUID.randomUUID();
        UtteranceTag.Id npcId = new UtteranceTag.Id(conv, 1L, UtteranceTag.Kind.NPC_LINE, speaker);
        UtteranceTag.Id feedbackId = new UtteranceTag.Id(conv, 2L, UtteranceTag.Kind.FEEDBACK, speaker);

        Component line = UtteranceTag.apply(Component.literal("Have a moment?"), npcId);
        Component options = Component.empty()
                .append(Component.literal("\n"))
                .append(Component.literal("1. Sure!").withStyle(s -> s.withClickEvent(
                        new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "1"))))
                .append(Component.literal("\n"))
                .append(Component.translatableWithFallback("chat.mcaconversations.responses.hint",
                        "Click or type a number."));
        Component feedbackWithOptions = UtteranceTag.apply(options, feedbackId);
        Component fullWithOptions = Component.empty().append("Ada: ").append(line).append(feedbackWithOptions);

        // Feature disabled -> passes through untouched
        assertEquals(VillagerChatInterceptor.Result.PASS,
                VillagerChatInterceptor.decideTagged(false,
                        UtteranceTag.locate(fullWithOptions).orElseThrow(),
                        UtteranceTag.locateFeedback(fullWithOptions).orElse(null)));

        // Feature enabled with interactive options -> keeps options in chat, drops villager's line
        var withOptions = VillagerChatInterceptor.decideTagged(true,
                UtteranceTag.locate(fullWithOptions).orElseThrow(),
                UtteranceTag.locateFeedback(fullWithOptions).orElse(null));
        assertFalse(withOptions.suppressChat());
        assertNotNull(withOptions.replacementChat());
        assertFalse(withOptions.replacementChat().getString().startsWith("\n"));
        assertTrue(withOptions.replacementChat().getString().contains("1. Sure!"));
        assertFalse(withOptions.replacementChat().getString().contains("Have a moment?"));
        assertTrue(VillagerChatParser.containsClickEvent(withOptions.replacementChat()));
        assertEquals(feedbackId, UtteranceTag.read(withOptions.replacementChat()).orElseThrow());

        // Feature enabled with heart-only feedback -> suppresses chat completely
        Component heartOnly = UtteranceTag.apply(Component.literal(" (+2 ♥)"), feedbackId);
        Component fullWithHearts = Component.empty().append("Ada: ").append(line).append(heartOnly);
        var suppressedHearts = VillagerChatInterceptor.decideTagged(true,
                UtteranceTag.locate(fullWithHearts).orElseThrow(),
                UtteranceTag.locateFeedback(fullWithHearts).orElse(null));
        assertTrue(suppressedHearts.suppressChat());
        assertNull(suppressedHearts.replacementChat());

        // Standalone FEEDBACK message (e.g., scheduleOptionsOnly) -> passes untouched
        assertEquals(VillagerChatInterceptor.Result.PASS,
                VillagerChatInterceptor.decideTagged(true,
                        UtteranceTag.locate(feedbackWithOptions).orElseThrow(),
                        UtteranceTag.locateFeedback(feedbackWithOptions).orElse(null)));

        // Townstead RpgDialogueScreen open in any state -> always PASS so typewriter keeps raw tags & no duplicate bubbles
        Component emotionTaggedLine = Component.literal("<happy>Watch the gate tonight.</happy>");
        Component taggedRaw = UtteranceTag.apply(emotionTaggedLine, npcId);
        assertEquals(VillagerChatInterceptor.Result.PASS,
                VillagerChatInterceptor.decideTagged(true, true,
                        UtteranceTag.locate(taggedRaw).orElseThrow(), null),
                "When Townstead RpgDialogueScreen is open, tagged lines must pass raw without suppression");
    }

    @Test
    void pendingVillagerMessageMatchesBothExactReferenceAndTownsteadStrippedLiteral() {
        UUID speaker = UUID.randomUUID();
        Component original = Component.literal("<happy>Good morning!</happy>");
        Component rendered = Component.literal("Ada: Good morning!");
        long now = 1_000_000_000L;
        var pending = new VillagerChatInterceptor.PendingVillagerMessage(
                speaker, original, rendered,
                VillagerChatParser.stripLegacyAndMarkup(rendered.getString()),
                false, now);

        assertTrue(VillagerChatInterceptor.matchesPending(pending, rendered, now + 1_000_000L));
        assertTrue(VillagerChatInterceptor.matchesPending(
                pending, Component.literal("Ada: Good morning!"), now + 10_000_000L),
                "Townstead's literal re-dispatch must still match pending VillagerMessage");
        assertFalse(VillagerChatInterceptor.matchesPending(
                pending, Component.literal("Someone else: Hey"), now + 1_000_000L));
        assertFalse(VillagerChatInterceptor.matchesPending(
                pending, rendered, now + VillagerChatInterceptor.PENDING_TTL_NANOS + 1L));
    }

    @Test
    void clearPendingResetsLeakedDialogueGuiPhraseDepth() {
        try {
            VillagerChatInterceptor.enterDialogueGuiPhrase();
            assertTrue(VillagerChatInterceptor.inDialogueGuiPhrase());
            VillagerChatInterceptor.clearPending();
            assertFalse(VillagerChatInterceptor.inDialogueGuiPhrase());
        } finally {
            VillagerChatInterceptor.clearPending();
        }
    }
}
