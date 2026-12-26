package dev.otectus.mcaconversations.client.kingdoms;

import dev.otectus.mcaconversations.network.ConversationRef;
import dev.otectus.mcaconversations.network.DynamicAudienceClearS2C;
import dev.otectus.mcaconversations.network.DynamicAudiencePageS2C;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression suite for C07 (MCA: Kingdoms dynamic audience session binding & specialist handoffs). */
class ClientDynamicAudienceStateTest {

    @AfterEach
    void cleanup() {
        ClientDynamicAudienceState.resetForTest();
    }

    @Test
    void sessionBindingEqualRevisionIdempotencyDeferredPromotionAndSafeHandoff() {
        Object conn1 = new Object();
        Object conn2 = new Object();
        UUID sessionA = UUID.randomUUID();
        UUID sessionB = UUID.randomUUID();
        UUID villager = UUID.randomUUID();
        ConversationRef refA = new ConversationRef(sessionA, villager);
        ConversationRef refB = new ConversationRef(sessionB, villager);
        var opt = new DynamicAudiencePageS2C.OptionPayload(
                UUID.randomUUID(), "Open War Room", "", "", "", true, false, false, false, "war_room", "", Map.of());
        var cat = new DynamicAudiencePageS2C.CategoryPayload("mcakingdoms:warfare", "t", "", 84, List.of(opt));
        var handoffPage = new DynamicAudiencePageS2C(
                refA, 1L, "mcakingdoms:warfare", "root", "To the map table.", "",
                false, null, true, "Note", List.of(cat), "", null, "war_room", "task.war", Map.of());

        List<ClientDynamicAudienceState.HandoffKey> launched = new ArrayList<>();
        long t0 = 10_000_000_000L;

        // 1. Orphan page with no open host and no live session is dropped and never launches specialist screen.
        assertFalse(ClientDynamicAudienceState.onPageForTest(
                conn1, ConversationRef.NONE, false, false, t0, handoffPage, launched::add));
        assertTrue(launched.isEmpty());
        assertFalse(ClientDynamicAudienceState.hasDeferredPageForTest());

        // 2. Late page for a retired/closed session is dropped even if host were open.
        assertFalse(ClientDynamicAudienceState.onPageForTest(
                conn1, ConversationRef.NONE, true, true, t0, handoffPage, launched::add));
        assertTrue(launched.isEmpty());

        // 3. Early page arriving while authorized host IS open but before session confirmation is deferred,
        //    then promoted when onSessionOpened confirms the matching session.
        assertFalse(ClientDynamicAudienceState.onPageForTest(
                conn1, ConversationRef.NONE, true, false, t0, handoffPage, launched::add));
        assertTrue(ClientDynamicAudienceState.hasDeferredPageForTest());
        assertTrue(launched.isEmpty(), "Must not open specialist screen until session confirms");

        assertTrue(ClientDynamicAudienceState.onSessionOpenedForTest(
                conn1, refA, true, t0 + 500_000_000L, launched::add));
        assertEquals(1, launched.size(), "Deferred page should promote and launch specialist once");

        // 4. Equal-revision duplicate MUST NOT clear typed inputBuffer or reopen specialist screen!
        ClientDynamicAudienceState.appendInputChar('H');
        ClientDynamicAudienceState.appendInputChar('i');
        assertEquals("Hi", ClientDynamicAudienceState.inputBuffer());
        assertFalse(ClientDynamicAudienceState.onPageForTest(
                conn1, refA, true, false, t0 + 600_000_000L, handoffPage, launched::add));
        assertEquals("Hi", ClientDynamicAudienceState.inputBuffer(),
                "Equal-revision duplicate must preserve player's typed inputBuffer");
        assertEquals(1, launched.size(), "Equal-revision duplicate must not re-open specialist screen");

        // 5. Clear for a different/old session must NOT wipe the live session's page.
        ClientDynamicAudienceState.onClearForTest(conn1, new DynamicAudienceClearS2C(refB, 1L, "old"));
        assertNotNull(ClientDynamicAudienceState.currentPageForTest());

        // 6. Expired deferred page drops cleanly without promoting.
        ClientDynamicAudienceState.resetForTest();
        assertFalse(ClientDynamicAudienceState.onPageForTest(
                conn1, ConversationRef.NONE, true, false, t0, handoffPage, launched::add));
        assertFalse(ClientDynamicAudienceState.onSessionOpenedForTest(
                conn1, refA, true, t0 + ClientDynamicAudienceState.DEFERRED_TTL_NANOS + 1L, launched::add));
        assertFalse(ClientDynamicAudienceState.hasDeferredPageForTest());
        assertNull(ClientDynamicAudienceState.currentPageForTest());

        // 7. Connection change wipes live state cleanly.
        assertTrue(ClientDynamicAudienceState.onPageForTest(
                conn1, refA, true, false, t0, handoffPage, launched::add));
        assertNotNull(ClientDynamicAudienceState.currentPageForTest());
        ClientDynamicAudienceState.onPageForTest(
                conn2, ConversationRef.NONE, false, false, t0 + 100L, null, launched::add);
        assertNull(ClientDynamicAudienceState.currentPageForTest());
        assertEquals("", ClientDynamicAudienceState.inputBuffer());
    }

    @Test
    void reportedRawKingdomsPetitionKeyIsResolvedIntoNaturalSpokenDialogue() {
        Map<String, String> enLang = Map.of(
                "realm.mcakingdoms.petition.refused.no_hardship",
                "Refused: the records show no hardship that would justify lower taxes.",
                "realm.mcakingdoms.petition.granted.lower_tax",
                "Granted: the ruler adopts a relief budget from tomorrow.");
        String rawScreenshotLine = "I'm afraid that won't work just yet\u2014realm.mcakingdoms.petition.refused.no_hardship";
        String resolvedEn = dev.otectus.mcaconversations.compat.AudienceTextSanitizer.sanitize(
                rawScreenshotLine, enLang::containsKey, enLang::get);
        assertEquals(
                "I'm afraid that won't work just yet\u2014the records show no hardship that would justify lower taxes.",
                resolvedEn);

        Map<String, String> ptLang = Map.of(
                "realm.mcakingdoms.petition.refused.no_hardship",
                "Recusada: os registros n\u00e3o mostram dificuldade que justifique impostos menores.");
        String resolvedPt = dev.otectus.mcaconversations.compat.AudienceTextSanitizer.sanitize(
                rawScreenshotLine, ptLang::containsKey, ptLang::get);
        assertEquals(
                "I'm afraid that won't work just yet\u2014os registros n\u00e3o mostram dificuldade que justifique impostos menores.",
                resolvedPt);

        // Even without any loaded translation table (e.g. headless client / older Kingdoms jar),
        // ClientDynamicAudienceState.spokenPromptFor must never surface a raw dotted translation key.
        Object conn = new Object();
        UUID session = UUID.randomUUID();
        UUID villager = UUID.randomUUID();
        ConversationRef ref = new ConversationRef(session, villager);
        var cat = new DynamicAudiencePageS2C.CategoryPayload("mcakingdoms:politics", "t", "", 82, List.of());
        var rawKeyPage = new DynamicAudiencePageS2C(
                ref, 1L, "mcakingdoms:politics", "root", rawScreenshotLine, "",
                false, null, false, "", List.of(cat), "REFUSED", null, "", "", Map.of());
        assertTrue(ClientDynamicAudienceState.onPageForTest(
                conn, ref, true, false, 1_000L, rawKeyPage, null));
        String displayed = ClientDynamicAudienceState.spokenPromptFor(villager, "mcakingdoms:politics").orElseThrow();
        assertFalse(displayed.contains("realm.mcakingdoms."),
                "Client dynamic audience prompt leaked raw key: " + displayed);
    }
}
