package dev.otectus.mcaconversations.client.attention;

import dev.otectus.mcaconversations.conversation.UtteranceTag;
import net.minecraft.network.chat.Component;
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
}
