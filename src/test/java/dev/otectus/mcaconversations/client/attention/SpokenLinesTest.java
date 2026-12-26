package dev.otectus.mcaconversations.client.attention;

import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionProfile;
import dev.otectus.mcaconversations.conversation.UtteranceTag;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Spoken-line bubbles (handoff §6.4): a villager's own tagged line, keyed by its identity, one per
 * villager, never a feedback block, never a line whose speaker this client does not have.
 */
class SpokenLinesTest {

    private static final UUID CONVERSATION = UUID.randomUUID();

    @AfterEach
    void reset() {
        SpokenLines.clear();
    }

    private static UtteranceTag.Id line(long seq, UUID speaker) {
        return new UtteranceTag.Id(CONVERSATION, seq, UtteranceTag.Kind.NPC_LINE, speaker);
    }

    @Test
    void onlyAVillagersOwnLineNamingItsSpeakerIsEligible() {
        UUID speaker = UUID.randomUUID();
        assertTrue(SpokenLines.eligible(line(1, speaker)));
        assertFalse(SpokenLines.eligible(new UtteranceTag.Id(CONVERSATION, 2, UtteranceTag.Kind.FEEDBACK, speaker)),
                "heart feedback and options are never a bubble");
        assertFalse(SpokenLines.eligible(new UtteranceTag.Id(CONVERSATION, 3, UtteranceTag.Kind.SILENT_PROMPT, speaker)));
        assertFalse(SpokenLines.eligible(line(4, null)), "a graphical line names no speaker and is on the card");
        assertFalse(SpokenLines.eligible(null));
    }

    @Test
    void aLineShowsForItsTimeAndThenGoes() {
        UUID speaker = UUID.randomUUID();
        assertTrue(SpokenLines.offer(line(1, speaker), Component.literal("Good morning."), 7, 100L, 120));
        SpokenLines.Line shown = SpokenLines.line(speaker).orElseThrow();
        assertEquals(7, shown.entityId());
        assertEquals(220L, shown.expiresTick());
        SpokenLines.tick(219L);
        assertTrue(SpokenLines.line(speaker).isPresent());
        SpokenLines.tick(220L);
        assertTrue(SpokenLines.line(speaker).isEmpty());
        assertEquals(220L, SpokenLines.endedAt(speaker), "the icon makes its entrance from here");
    }

    @Test
    void theSameLineArrivingTwiceRestartsNothing() {
        UUID speaker = UUID.randomUUID();
        assertTrue(SpokenLines.offer(line(1, speaker), Component.literal("Hello."), 7, 100L, 120));
        assertFalse(SpokenLines.offer(line(1, speaker), Component.literal("Hello."), 7, 150L, 120));
        assertEquals(100L, SpokenLines.line(speaker).orElseThrow().receivedTick());
        assertTrue(SpokenLines.offer(line(2, speaker), Component.literal("Hello."), 7, 160L, 120),
                "the same sentence said again is another line");
    }

    @Test
    void oneBubblePerVillagerTheNewestLine() {
        UUID speaker = UUID.randomUUID();
        SpokenLines.offer(line(1, speaker), Component.literal("First."), 7, 100L, 120);
        SpokenLines.offer(line(2, speaker), Component.literal("Second."), 7, 110L, 120);
        assertEquals(1, SpokenLines.size());
        assertEquals("Second.", SpokenLines.line(speaker).orElseThrow().text().getString());
    }

    @Test
    void aSpeakerThisClientDoesNotHaveGetsNoBubble() {
        assertFalse(SpokenLines.offer(line(1, UUID.randomUUID()), Component.literal("Hm."), -1, 100L, 120));
        assertEquals(0, SpokenLines.size());
    }

    @Test
    void theNumberOfSpeakersIsBounded() {
        for (int i = 0; i < SpokenLines.MAX_SPEAKERS + 5; i++) {
            SpokenLines.offer(line(i + 1, UUID.randomUUID()), Component.literal("Line " + i), i, 100L + i, 120);
        }
        assertEquals(SpokenLines.MAX_SPEAKERS, SpokenLines.size());
    }

    @Test
    void aVillagerLeavingTakesItsLineWithIt() {
        UUID speaker = UUID.randomUUID();
        SpokenLines.offer(line(1, speaker), Component.literal("Bye."), 7, 100L, 120);
        SpokenLines.forget(speaker);
        assertTrue(SpokenLines.line(speaker).isEmpty());
        assertEquals(Long.MIN_VALUE, SpokenLines.endedAt(speaker));
    }

    @Test
    void theTaggedComponentIsTheExcerptNotTheNameOrTheFeedback() {
        UUID speaker = UUID.randomUUID();
        UtteranceTag.Id id = line(1, speaker);
        Component spoken = UtteranceTag.apply(Component.literal("Nice weather."), id);
        Component feedback = UtteranceTag.apply(Component.literal(" (+2 ♥)"),
                new UtteranceTag.Id(CONVERSATION, 2, UtteranceTag.Kind.FEEDBACK, speaker));
        Component chat = Component.empty().append(Component.literal("Ada")).append(": ").append(spoken).append(feedback);
        UtteranceTag.Located located = UtteranceTag.locate(chat).orElseThrow();
        assertEquals(id, located.id());
        assertEquals("Nice weather.", located.carrier().getString(),
                "what ChatModeSpeech hands over: the line alone, without the name or the heart suffix");
    }

    @Test
    void externalLinesMintMonotonicIdsAllowRepeatsAndScaleDuration() {
        UUID speaker = UUID.randomUUID();
        assertTrue(SpokenLines.offerExternal(speaker, Component.literal("Watch out!"), 12, 100L, 120));
        assertTrue(SpokenLines.offerExternal(speaker, Component.literal("Watch out!"), 12, 110L, 120),
                "repeated external callouts must refresh rather than dedupe by text");
        assertEquals(110L, SpokenLines.line(speaker).orElseThrow().receivedTick());

        assertFalse(SpokenLines.offerExternal(speaker, Component.literal("   "), 12, 120L, 120));

        assertEquals(240, SpokenLines.durationTicks(240, Component.literal("Short greeting.")));
        assertEquals(280, SpokenLines.durationTicks(240, Component.literal("A".repeat(80))),
                "80-character lines extend beyond base duration");
        int longTicks = SpokenLines.durationTicks(240, Component.literal(
                "<happy>" + "A".repeat(200) + "</happy>"));
        assertEquals(400, longTicks, "markup tags must be stripped before measuring reading length");
        int cappedTicks = SpokenLines.durationTicks(240, Component.literal("B".repeat(1000)));
        assertEquals(600, cappedTicks, "extra reading time must cap cleanly at base + 360 ticks");
        assertEquals(280, SpokenLines.durationTicks(120, Component.literal("C".repeat(200))),
                "custom base duration still scales proportionally with message length");
    }

    @Test
    void locateFeedbackFindsFeedbackEvenWhenNpcLineIsPresent() {
        UUID speaker = UUID.randomUUID();
        UtteranceTag.Id npcId = line(1, speaker);
        UtteranceTag.Id feedbackId = new UtteranceTag.Id(CONVERSATION, 2, UtteranceTag.Kind.FEEDBACK, speaker);
        Component chat = Component.empty()
                .append(Component.literal("Ada"))
                .append(": ")
                .append(UtteranceTag.apply(Component.literal("Good morning!"), npcId))
                .append(UtteranceTag.apply(Component.literal(" (+2 ♥)"), feedbackId));
        assertEquals(npcId, UtteranceTag.locate(chat).orElseThrow().id());
        assertEquals(feedbackId, UtteranceTag.locateFeedback(chat).orElseThrow().id());
    }

    @Test
    void normalizeForLightBubbleClearsDarkChatDefaultsAndPreservesTranslatablesAndContrast() {
        Component darkLine = Component.translatable("dialogue.test.line")
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC);
        Component normalized = AttentionRenderer.normalizeForLightBubble(darkLine);
        assertTrue(normalized.getContents() instanceof TranslatableContents);
        assertNull(normalized.getStyle().getColor(), "GRAY must clear to inherit dark bubble ink");
        assertTrue(normalized.getStyle().isItalic());

        Component legacyTownstead = Component.literal("§7§oOver here!");
        Component normalizedLegacy = AttentionRenderer.normalizeForLightBubble(legacyTownstead);
        assertEquals("Over here!", normalizedLegacy.getString());
        assertNull(normalizedLegacy.getSiblings().get(0).getStyle().getColor());
        assertTrue(normalizedLegacy.getSiblings().get(0).getStyle().isItalic());

        Component brightYellow = Component.literal("Alert!").withStyle(ChatFormatting.YELLOW);
        Component adapted = AttentionRenderer.normalizeForLightBubble(brightYellow);
        int adaptedRgb = adapted.getStyle().getColor().getValue();
        assertTrue(EmotionProfile.contrastRatio(adaptedRgb, 0xF2EFE6) >= 4.5D,
                "low-contrast colors must be adapted to >= 4.5:1 against parchment bubble interior");
    }

    @Test
    void balloonQuadsAreStrictlyDisjointAndCoverFullSilhouette() {
        int[] widths = {6, 40, AttentionRenderer.TEXT_WIDTH};
        int[] rowCounts = {1, 3, AttentionRenderer.MAX_ROWS};
        int lineHeight = 9;
        for (int width : widths) {
            for (int rows : rowCounts) {
                for (boolean contrast : new boolean[]{false, true}) {
                    var quads = AttentionRenderer.balloonQuads(width, rows, lineHeight, contrast);
                    assertFalse(quads.isEmpty());
                    double totalArea = 0.0D;
                    for (int i = 0; i < quads.size(); i++) {
                        AttentionRenderer.BalloonQuad a = quads.get(i);
                        assertTrue(a.x1() > a.x0(), "positive quad width");
                        assertTrue(a.y1() > a.y0(), "positive quad height");
                        totalArea += (a.x1() - a.x0()) * (a.y1() - a.y0());
                        for (int j = i + 1; j < quads.size(); j++) {
                            AttentionRenderer.BalloonQuad b = quads.get(j);
                            boolean disjoint = Math.min(a.x1(), b.x1()) <= Math.max(a.x0(), b.x0())
                                    || Math.min(a.y1(), b.y1()) <= Math.max(a.y0(), b.y0());
                            assertTrue(disjoint, "quads " + a + " and " + b + " must not overlap");
                        }
                    }
                    int textH = Math.max(1, rows * lineHeight - 1);
                    double expectedBoxArea = (width + 2.0D * AttentionRenderer.PAD_X + 2.0D)
                            * (textH + 2.0D * AttentionRenderer.PAD_Y + 2.0D);
                    assertEquals(expectedBoxArea + 6.0D, totalArea, 1.0E-4D,
                            "disjoint quads must tile exact outer box + 6-pixel tail without gaps or double-blend");

                    float bottom = -AttentionRenderer.TAIL;
                    float top = bottom - textH - 2 * AttentionRenderer.PAD_Y;
                    float left = -width / 2.0F - AttentionRenderer.PAD_X;
                    int outline = contrast ? 0x000000 : 0x2B2B33;
                    int interior = contrast ? 0xFFFFFF : 0xF2EFE6;
                    assertEquals(outline, colorAt(quads, 0.0F, top - 0.5F), "top outline");
                    assertEquals(interior, colorAt(quads, 0.0F, top + 1.0F), "interior");
                    assertEquals(contrast ? interior : 0xD6D0C2, colorAt(quads, 0.0F, bottom - 0.5F),
                            "lower shade strip");
                    assertEquals(outline, colorAt(quads, left - 0.5F, bottom + 0.5F), "bottom-left outline");
                    assertEquals(interior, colorAt(quads, 0.0F, bottom + 0.5F), "tail opening");
                    assertEquals(interior, colorAt(quads, 0.0F, bottom + 1.5F), "tail middle interior");
                    assertEquals(outline, colorAt(quads, 0.0F, bottom + 2.5F), "tail tip outline");
                }
            }
        }
    }

    @Test
    void sideBalloonQuadsAreDisjointWithSideTailsAndHorizontalBottomShade() {
        int lineHeight = 9;
        BubblePlacement.Side[] sides = {BubblePlacement.Side.SIDE_RIGHT, BubblePlacement.Side.SIDE_LEFT};
        float[] shifts = {0.0F, 12.0F, 200.0F};
        for (BubblePlacement.Side side : sides) {
            for (boolean contrast : new boolean[]{false, true}) {
                for (float shift : shifts) {
                    var quads = AttentionRenderer.balloonQuads(120, 4, lineHeight, contrast, side, shift);
                    assertDisjointBalloonQuads(quads, 120 + 2 * AttentionRenderer.PAD_X,
                            (4 * lineHeight - 1) + 2 * AttentionRenderer.PAD_Y);

                    int outline = contrast ? 0x000000 : 0x2B2B33;
                    int interior = contrast ? 0xFFFFFF : 0xF2EFE6;
                    int shade = contrast ? interior : 0xD6D0C2;
                    float boxW = 120 + 2 * AttentionRenderer.PAD_X;
                    float boxH = (4 * lineHeight - 1) + 2 * AttentionRenderer.PAD_Y;
                    float clampedShift = BubblePlacement.clampSideShift(shift, boxH);
                    float top = clampedShift - boxH * 0.5F;
                    float bottom = clampedShift + boxH * 0.5F;

                    if (side == BubblePlacement.Side.SIDE_RIGHT) {
                        assertEquals(outline, colorAt(quads, 0.5F, 0.0F), "right-bubble left-pointing tail tip");
                        assertEquals(interior, colorAt(quads, 1.5F, 0.0F), "right-bubble tail interior");
                        assertEquals(interior, colorAt(quads, 2.5F, 0.0F), "right-bubble tail opening");
                        assertEquals(outline, colorAt(quads, AttentionRenderer.TAIL + boxW + 0.5F, clampedShift),
                                "right-bubble outer right outline");
                        assertEquals(shade, colorAt(quads, AttentionRenderer.TAIL + boxW * 0.5F, bottom - 0.5F),
                                "bottom shade stays horizontal at bottom edge");
                        assertEquals(outline, colorAt(quads, AttentionRenderer.TAIL + boxW * 0.5F, top - 0.5F),
                                "top outline");
                    } else {
                        assertEquals(outline, colorAt(quads, -0.5F, 0.0F), "left-bubble right-pointing tail tip");
                        assertEquals(interior, colorAt(quads, -1.5F, 0.0F), "left-bubble tail interior");
                        assertEquals(interior, colorAt(quads, -2.5F, 0.0F), "left-bubble tail opening");
                        assertEquals(outline, colorAt(quads, -AttentionRenderer.TAIL - boxW - 0.5F, clampedShift),
                                "left-bubble outer left outline");
                        assertEquals(shade, colorAt(quads, -AttentionRenderer.TAIL - boxW * 0.5F, bottom - 0.5F),
                                "bottom shade stays horizontal at bottom edge");
                        assertEquals(outline, colorAt(quads, -AttentionRenderer.TAIL - boxW * 0.5F, top - 0.5F),
                                "top outline");
                    }
                }

                var iconQuads = AttentionRenderer.iconSideBalloonQuads(contrast, side, 0.0F);
                assertDisjointBalloonQuads(iconQuads,
                        AttentionRenderer.ICON + 2 * AttentionRenderer.ICON_SIDE_PAD_X,
                        AttentionRenderer.ICON + 2 * AttentionRenderer.ICON_SIDE_PAD_Y);
            }
        }
    }

    private static void assertDisjointBalloonQuads(java.util.List<AttentionRenderer.BalloonQuad> quads,
                                                   int boxW, int boxH) {
        assertFalse(quads.isEmpty());
        double totalArea = 0.0D;
        for (int i = 0; i < quads.size(); i++) {
            AttentionRenderer.BalloonQuad a = quads.get(i);
            assertTrue(a.x1() > a.x0(), "positive quad width");
            assertTrue(a.y1() > a.y0(), "positive quad height");
            totalArea += (a.x1() - a.x0()) * (a.y1() - a.y0());
            for (int j = i + 1; j < quads.size(); j++) {
                AttentionRenderer.BalloonQuad b = quads.get(j);
                boolean disjoint = Math.min(a.x1(), b.x1()) <= Math.max(a.x0(), b.x0())
                        || Math.min(a.y1(), b.y1()) <= Math.max(a.y0(), b.y0());
                assertTrue(disjoint, "quads " + a + " and " + b + " must not overlap");
            }
        }
        double expectedBoxArea = (boxW + 2.0D) * (boxH + 2.0D);
        assertEquals(expectedBoxArea + 6.0D, totalArea, 1.0E-4D,
                "disjoint quads must tile exact outer box + 6-pixel tail without gaps or double-blend");
    }

    @Test
    void backgroundDepthOffsetScalesSafelyWithDistance() {
        float near = AttentionRenderer.backgroundDepthOffset(0.5D);
        float mid = AttentionRenderer.backgroundDepthOffset(10.0D);
        float far = AttentionRenderer.backgroundDepthOffset(24.0D);
        assertEquals(0.008F, near, 1.0E-6F);
        assertEquals(0.025F, mid, 1.0E-6F);
        assertEquals(0.045F, far, 1.0E-6F);
        assertTrue(near >= 0.008F && far <= 0.045F);
        assertTrue(near < mid && mid <= far);
        // Exceeds BakedGlyph.Effect +0.01 * max world glyph scale (0.00032 blocks) comfortably.
        assertTrue(near > 0.005F);
    }

    @Test
    void shaderRenderGuardDefaultsFalseWithoutIris() {
        assertFalse(ShaderRenderGuard.isRenderingShadowPass());
    }

    private static int colorAt(java.util.List<AttentionRenderer.BalloonQuad> quads, float x, float y) {
        AttentionRenderer.BalloonQuad match = null;
        for (AttentionRenderer.BalloonQuad q : quads) {
            if (x > q.x0() && x < q.x1() && y > q.y0() && y < q.y1()) {
                assertNull(match, "overlapping quads at (" + x + ", " + y + ")");
                match = q;
            }
        }
        assertNotNull(match, "missing coverage at (" + x + ", " + y + ")");
        return match.rgb();
    }
}
