package dev.otectus.mcaconversations.conversation;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.compat.mca.McaHandles.DispatchResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every way a Talk request can end has an answer for the player. */
class TalkOpeningTest {

    @AfterEach
    void reset() {
        TalkOpening.reset();
        TalkInitDispatch.reset();
    }

    @Test
    void silenceIsNeverReportedAsAnAnswer() {
        assertEquals(TalkOpening.Outcome.ANSWERED, TalkOpening.outcomeOf(DispatchResult.COMPLETED, true));
        assertEquals(TalkOpening.Outcome.NOTHING_SAID, TalkOpening.outcomeOf(DispatchResult.COMPLETED, false));
        assertEquals(TalkOpening.Outcome.FAILED, TalkOpening.outcomeOf(DispatchResult.FAILED_AFTER_ENTRY, false));
        assertEquals(TalkOpening.Outcome.ANSWERED, TalkOpening.outcomeOf(DispatchResult.FAILED_AFTER_ENTRY, true),
                "what the player already saw is not talked over");
        assertEquals(TalkOpening.Outcome.NATIVE, TalkOpening.outcomeOf(DispatchResult.NOT_DISPATCHED, false));
        assertEquals(TalkOpening.Outcome.NATIVE, TalkOpening.outcomeOf(null, false));
    }

    @Test
    void everyUnansweredOutcomeIsExplainedInEveryLanguage() throws Exception {
        for (String locale : List.of("en_us", "pt_br", "pt_pt")) {
            JsonObject lang;
            try (Reader in = new InputStreamReader(Objects.requireNonNull(TalkOpeningTest.class.getResourceAsStream(
                    "/assets/mcaconversations/lang/" + locale + ".json")), StandardCharsets.UTF_8)) {
                lang = JsonParser.parseReader(in).getAsJsonObject();
            }
            for (TalkOpening.Outcome outcome : TalkOpening.Outcome.values()) {
                if (outcome == TalkOpening.Outcome.ANSWERED || outcome == TalkOpening.Outcome.NATIVE) {
                    assertNull(outcome.messageKey());
                    continue;
                }
                assertNotNull(outcome.messageKey(), outcome.name());
                assertTrue(lang.has(outcome.messageKey()), locale + " " + outcome.messageKey());
            }
        }
    }

    @Test
    void warningsAreLimitedPerKind() {
        assertTrue(TalkOpening.mayWarn(TalkOpening.Outcome.FAILED, 1_000L));
        assertFalse(TalkOpening.mayWarn(TalkOpening.Outcome.FAILED, 30_000L));
        assertTrue(TalkOpening.mayWarn(TalkOpening.Outcome.NO_CONTENT, 30_000L));
        assertTrue(TalkOpening.mayWarn(TalkOpening.Outcome.FAILED, 61_000L));
    }

    @Test
    void aRefusalOrADepartureIsNotAFault() {
        assertFalse(TalkOpening.Outcome.REFUSED.isFault());
        assertFalse(TalkOpening.Outcome.GONE.isFault());
        assertFalse(TalkOpening.Outcome.NOT_TALKATIVE.isFault());
        assertTrue(TalkOpening.Outcome.NO_CONTENT.isFault());
    }

    @Test
    void onlyTalkRequestsAreCounted() {
        final class InteractionDialogueInitMessage {
        }
        assertFalse(TalkInitDispatch.observed());
        TalkInitDispatch.onSendToServer(new Object());
        TalkInitDispatch.onSendToServer(null);
        assertTrue(TalkInitDispatch.observed());
        assertEquals(0, TalkInitDispatch.sent());
        TalkInitDispatch.onSendToServer(new InteractionDialogueInitMessage());
        assertEquals(1, TalkInitDispatch.sent());
    }
}
