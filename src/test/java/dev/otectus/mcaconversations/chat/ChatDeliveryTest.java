package dev.otectus.mcaconversations.chat;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.conversation.UtteranceTag;
import dev.otectus.mcaconversations.locale.LineVoice;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraftforge.common.ForgeConfigSpec;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The chat line template substitution must keep the villager-line {@link Component} intact (never
 * flatten it to a string) so client-side lang/personality styling survives. These tests assert the
 * rendered plain text; the point is that {@code %2$s} is spliced as a live component, not formatted.
 */
class ChatDeliveryTest {

    @Test
    void defaultTemplate_usesMcaColonStyle() {
        UnmodifiableConfig spec = McaConversationsConfig.COMMON_SPEC.getSpec();
        ForgeConfigSpec.ValueSpec formatSpec = assertInstanceOf(
                ForgeConfigSpec.ValueSpec.class, spec.get("chat.chatModeMessageFormat"));
        assertEquals("%1$s: %2$s", formatSpec.getDefault());

        MutableComponent out = ChatDelivery.applyFormat("%1$s: %2$s",
                Component.literal("Ilsa"), Component.literal("Hm."));
        assertEquals("Ilsa: Hm.", out.getString());
    }

    @Test
    void angleBracketTemplate_isSupported() {
        MutableComponent out = ChatDelivery.applyFormat("<%1$s> %2$s",
                Component.literal("Agnes"), Component.literal("Good morning."));
        assertEquals("<Agnes> Good morning.", out.getString());
    }

    @Test
    void reversedPlaceholders_areHonored() {
        MutableComponent out = ChatDelivery.applyFormat("%2$s — %1$s",
                Component.literal("Agnes"), Component.literal("Leave me be"));
        assertEquals("Leave me be — Agnes", out.getString());
    }

    @Test
    void templateWithoutPlaceholders_isLiteral() {
        MutableComponent out = ChatDelivery.applyFormat("static text",
                Component.literal("Agnes"), Component.literal("hi"));
        assertEquals("static text", out.getString());
    }

    @Test
    void lineComponentIsPreserved_notFlattened() {
        Component line = Component.literal("styled");
        MutableComponent out = ChatDelivery.applyFormat("%1$s: %2$s", Component.literal("Agnes"), line);
        // The exact line component instance is appended as a sibling, not stringified.
        assertEquals(line, out.getSiblings().get(out.getSiblings().size() - 1));
    }

    @Test
    void villagerNameComponent_isPlainUnstyledWhite() {
        MutableComponent name = ChatDelivery.nameComponent("Agnes");
        assertEquals("Agnes", name.getString());
        assertEquals(null, name.getStyle().getColor());
        assertFalse(name.getStyle().isBold());

        MutableComponent rendered = ChatDelivery.applyFormat("%1$s: %2$s",
                name, Component.literal("Good morning."));
        Component nameSibling = rendered.getSiblings().stream()
                .filter(c -> "Agnes".equals(c.getString()))
                .findFirst()
                .orElseThrow();
        assertEquals(null, nameSibling.getStyle().getColor());
        assertFalse(nameSibling.getStyle().isBold());
    }

    @Test
    void spokenLineComponent_isGrayAndPreservesContentsAndCustomColor() {
        MutableComponent plain = ChatDelivery.lineComponent(Component.literal("Good morning."));
        assertEquals("Good morning.", plain.getString());
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.GRAY), plain.getStyle().getColor());

        MutableComponent translatable = ChatDelivery.lineComponent(Component.translatable("dialogue.greeting"));
        assertInstanceOf(TranslatableContents.class, translatable.getContents());
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.GRAY), translatable.getStyle().getColor());

        MutableComponent colored = ChatDelivery.lineComponent(
                Component.literal("Golden").withStyle(ChatFormatting.GOLD));
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.GOLD), colored.getStyle().getColor());

        MutableComponent rendered = ChatDelivery.applyFormat("%1$s: %2$s",
                ChatDelivery.nameComponent("Agnes"), ChatDelivery.lineComponent(Component.literal("Good morning.")));
        assertEquals("Agnes: Good morning.", rendered.getString());
        assertEquals(3, rendered.getSiblings().size());
        assertEquals(null, rendered.getSiblings().get(0).getStyle().getColor());
        assertEquals(null, rendered.getSiblings().get(1).getStyle().getColor());
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.GRAY),
                rendered.getSiblings().get(2).getStyle().getColor());

        UtteranceTag.Id id = new UtteranceTag.Id(UUID.randomUUID(), 1L, UtteranceTag.Kind.NPC_LINE, UUID.randomUUID());
        Component tagged = UtteranceTag.apply(Component.translatable("dialogue.test"), id);
        MutableComponent taggedRendered = ChatDelivery.applyFormat("%1$s: %2$s",
                ChatDelivery.nameComponent("Agnes"), ChatDelivery.lineComponent(tagged));
        assertEquals(id, UtteranceTag.locate(taggedRendered).orElseThrow().id());
    }

    // --- Heart-change feedback suffix (Phase 4, chatModeShowHeartChanges) ---------

    @Test
    void zeroHeartsDeltaIsSilent() {
        assertEquals("", ChatDelivery.heartsSuffix(0));
    }

    @Test
    void positiveHeartsDeltaGetsPlusHeart() {
        assertEquals(" (+2 ♥)", ChatDelivery.heartsSuffix(2));
        assertEquals(" (+1 ♥)", ChatDelivery.heartsSuffix(1));
    }

    @Test
    void negativeHeartsDeltaGetsMinusHeart() {
        assertEquals(" (−3 ♥)", ChatDelivery.heartsSuffix(-3));
    }

    // --- Marker stripping (server-side variant pinning) --------------------------

    @Test
    void allFourMarkersAreStripped() {
        assertEquals("dialogue.conversations.work_offer.ask_terms",
                LineVoice.stripMarkers(
                        "#Gmale.#Ecrabby.#Pfarmer.#Tadult.dialogue.conversations.work_offer.ask_terms"));
    }

    @Test
    void aPartialMarkerSetIsStripped() {
        // gender, profession and personality are all optional in MCA's getTranslatable.
        assertEquals("dialogue.chatmode.confused",
                LineVoice.stripMarkers("#Tadult.dialogue.chatmode.confused"));
    }

    @Test
    void anUnmarkedKeyIsUnchanged() {
        // ChatModeDispatcher's fallback builds a bare translatable when MCA has no line.
        assertEquals("dialogue.chatmode.hint", LineVoice.stripMarkers("dialogue.chatmode.hint"));
    }

    @Test
    void aMalformedMarkerLeavesTheKeyAlone() {
        assertEquals("#Tadult", LineVoice.stripMarkers("#Tadult"));
    }

    @Test
    void keyBodyKeepsItsOwnDots() {
        assertEquals("dialogue.a.b.c", LineVoice.stripMarkers("#Eodd.dialogue.a.b.c"));
    }

    // --- Reply-delay length ------------------------------------------------------

    @Test
    void aResolvedSentenceIsMeasuredAsItself() {
        assertEquals(16, ChatDelivery.typedLength("Good morning, %s"));
    }

    @Test
    void anUnresolvedLangKeyFallsBackToTheNominalLength() {
        // A dedicated server never mounts assets/, so getString() hands back the key itself; scaling
        // the delay by key length would make it track spelling rather than typing time.
        assertEquals(ChatDelivery.NOMINAL_LINE_LENGTH,
                ChatDelivery.typedLength("dialogue.conversations.work_offer.ask_terms"));
        assertEquals(ChatDelivery.NOMINAL_LINE_LENGTH,
                ChatDelivery.typedLength("#Gmale.#Tadult.dialogue.conversations.greet"));
        assertEquals(ChatDelivery.NOMINAL_LINE_LENGTH, ChatDelivery.typedLength(""));
        assertEquals(ChatDelivery.NOMINAL_LINE_LENGTH, ChatDelivery.typedLength(null));
    }

    @Test
    void publicRepliesDoNotAnnounceConfidencesOrPersonalDisclosures() {
        for (var privacy : dev.otectus.mcaconversations.history.PrivacyLevel.values()) {
            assertEquals(privacy == dev.otectus.mcaconversations.history.PrivacyLevel.PUBLIC,
                    ChatDelivery.mayBroadcast(privacy, dev.otectus.mcaconversations.conversation.NpcSpeechAct.REPORT));
        }
        assertEquals(false, ChatDelivery.mayBroadcast(null,
                dev.otectus.mcaconversations.conversation.NpcSpeechAct.DISCLOSE));
        assertEquals(false, ChatDelivery.mayBroadcast(null,
                dev.otectus.mcaconversations.conversation.NpcSpeechAct.DISCLOSE_PROBLEM));
    }

    @Test
    void anUnclassifiedLineIsNotAPublicOne() {
        // Missing episode privacy used to read as permission to broadcast, which made "we never
        // recorded how private this was" and "this is safe to shout" the same answer. A line nobody
        // classified now goes to the person it was said to, and to nobody else.
        assertEquals(false, ChatDelivery.mayBroadcast(null,
                dev.otectus.mcaconversations.conversation.NpcSpeechAct.REPORT));
        assertEquals(false, ChatDelivery.mayBroadcast(null, null));
    }

    @Test
    void sensitiveStaticLinesStayBetweenTheTwoOfThem() {
        // These have no episode behind them at all, so they can only be judged by what they are.
        assertEquals(false, UtteranceAudience.ofStaticLine("chatmode.insult").bystandersMayHear());
        assertEquals(false,
                UtteranceAudience.ofStaticLine("conversations.family.confide").bystandersMayHear());
        assertEquals(false, UtteranceAudience.ofStaticLine("").bystandersMayHear());
    }

    @Test
    void classifiedPublicStaticLinesMayBeOverheard() {
        assertEquals(true, UtteranceAudience.ofStaticLine("chatmode.hail").bystandersMayHear());
        assertEquals(true, UtteranceAudience.ofStaticLine("chatmode.busy").bystandersMayHear());
    }


    @Test
    void clarificationUsesTheActualContextualAnswerLabel() {
        var choice = new IntentMatcher.Scored("q.ask", 0.9, "conversations.q", "ask", null, "topics", true);
        assertEquals("dialogue.conversations.q.ask", ChatModeDispatcher.topicName(choice).getString());
    }

    // --- Delivery-boundary hook -----------------------------------------------
    //
    // deliver() itself needs live entities, so what is covered here is the plumbing either side of
    // it: a hook parked on the open scope runs exactly once when a delivered line fires it, and
    // never when the scope closes with a line that was scheduled but dropped.

    @Test
    void deliveryHook_firesOnceOnTheFirstDeliveredLine() {
        int[] fired = {0};
        try (ChatModeSession.Scope scope = ChatModeSession.open(null, null, 0)) {
            assertTrue(ChatModeSession.deferUntilDelivered(null, () -> fired[0]++));
            scope.linesScheduled = 2;
            scope.fireDelivered();
            scope.fireDelivered();  // the turn's second line finds the bookkeeping already done
        }
        assertEquals(1, fired[0]);
    }

    @Test
    void deliveryHook_doesNotFireWhenTheScheduledLineIsDropped() {
        int[] fired = {0};
        try (ChatModeSession.Scope scope = ChatModeSession.open(null, null, 0)) {
            assertTrue(ChatModeSession.deferUntilDelivered(null, () -> fired[0]++));
            scope.linesScheduled = 1;  // scheduled, then dropped before delivery: never fired
        }
        assertEquals(0, fired[0]);
    }

    @Test
    void deliveryHook_fallsBackToTurnTimeWhenTheTurnSaysNothing() {
        int[] fired = {0};
        try (ChatModeSession.Scope scope = ChatModeSession.open(null, null, 0)) {
            assertTrue(ChatModeSession.deferUntilDelivered(null, () -> fired[0]++));
        }
        assertEquals(1, fired[0], "no line was ever scheduled, so there is no delivery to wait for");
    }

    @Test
    void deliveryHook_isRefusedWhenNoScopeIsOpen() {
        assertFalse(ChatModeSession.deferUntilDelivered(null, () -> { }));
    }
}
