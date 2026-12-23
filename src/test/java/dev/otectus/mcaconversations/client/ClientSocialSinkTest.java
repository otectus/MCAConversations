package dev.otectus.mcaconversations.client;

import dev.otectus.mcaconversations.network.SocialJournalSyncS2CPacket;
import dev.otectus.mcaconversations.network.SocialRunecraftSyncS2CPacket;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression tests for J02 client social sink correlation, monotonic timeout, and connection isolation. */
class ClientSocialSinkTest {

    @BeforeEach
    @AfterEach
    void resetSink() {
        ClientSocialSink.clearAll();
    }

    @Test
    void connectionChangeClearsStandardAndRunecraftCaches() {
        Object connA = new Object();
        Object connB = new Object();

        SocialJournalSyncS2CPacket syncA = emptySync(1L, 0L, 0, 2, 0, 2, 0, 2);
        SocialRunecraftSyncS2CPacket rcA = new SocialRunecraftSyncS2CPacket(
                List.of(), List.of(), false, true, List.of(), List.of());

        assertTrue(ClientSocialSink.applySyncForTest(connA, syncA));
        ClientSocialSink.applyRunecraftSyncForTest(connA, rcA);
        assertTrue(ClientSocialSink.latestSync().isPresent());
        assertTrue(ClientSocialSink.latestRunecraftSync().isPresent());

        // Switching to a different connection clears both standard and Runecraft caches immediately.
        SocialJournalSyncS2CPacket syncB = emptySync(1L, 0L, 0, 1, 0, 1, 0, 1);
        assertTrue(ClientSocialSink.applySyncForTest(connB, syncB));
        assertTrue(ClientSocialSink.latestSync().isPresent());
        assertEquals(1, ClientSocialSink.latestSync().get().pageCount());
        assertTrue(ClientSocialSink.latestRunecraftSync().isEmpty(),
                "Stale Runecraft sync from previous connection must be cleared on connection switch");
    }

    @Test
    void solicitedRequestRejectsStaleRequestAndMismatchedUnsolicitedPush() {
        Object conn = new Object();
        assertTrue(ClientSocialSink.applySyncForTest(conn, emptySync(5L, 0L, 0, 3, 0, 3, 0, 3)));

        long req1 = ClientSocialSink.beginSyncRequestForTest(conn, 1, 0, 0);
        long req2 = ClientSocialSink.beginSyncRequestForTest(conn, 2, 1, 1);
        assertTrue(req2 > req1);
        assertTrue(ClientSocialSink.isAwaitingSync());

        // Superseded request 1 response must be rejected.
        assertFalse(ClientSocialSink.applySyncForTest(conn, emptySync(6L, req1, 1, 3, 0, 3, 0, 3)));
        assertTrue(ClientSocialSink.isAwaitingSync());

        // Unsolicited background push for page (0,0,0) while awaiting (2,1,1) must be rejected.
        assertFalse(ClientSocialSink.applySyncForTest(conn, emptySync(7L, 0L, 0, 3, 0, 3, 0, 3)));
        assertTrue(ClientSocialSink.isAwaitingSync());

        // Matching request 2 response is accepted and completes awaiting state.
        assertTrue(ClientSocialSink.applySyncForTest(conn, emptySync(7L, req2, 2, 3, 1, 3, 1, 3)));
        assertFalse(ClientSocialSink.isAwaitingSync());
        assertEquals(2, ClientSocialSink.latestSync().orElseThrow().pageIndex());
        assertEquals(1, ClientSocialSink.latestSync().orElseThrow().invitesPageIndex());
        assertEquals(1, ClientSocialSink.latestSync().orElseThrow().lettersPageIndex());
    }

    @Test
    void olderRevisionIsRejectedAndMonotonicTimeoutBehavesCleanly() {
        Object conn = new Object();
        assertTrue(ClientSocialSink.applySyncForTest(conn, emptySync(10L, 0L, 0, 1, 0, 1, 0, 1)));
        assertFalse(ClientSocialSink.applySyncForTest(conn, emptySync(9L, 0L, 0, 1, 0, 1, 0, 1)));

        ClientSocialSink.beginSyncRequestForTest(conn, 0, 0, 0);
        assertFalse(ClientSocialSink.isSyncTimedOut(60_000_000_000L));
        assertTrue(ClientSocialSink.isSyncTimedOut(0L));
    }

    @Test
    void unsolicitedMatchingPushClearsAwaitingRunecraftTracksTimeoutAndNoteCacheSurvivesPaging() {
        Object conn = new Object();
        java.util.UUID villagerA = java.util.UUID.randomUUID();
        var noteA = new SocialJournalSyncS2CPacket.NoteEntry(
                villagerA, "Rowan", "smith", "Oakvale", "friend",
                "", List.of("forging"), List.of(), List.of(), List.of(), 1L, 5L, false);
        var page0WithNote = new SocialJournalSyncS2CPacket(
                2L, 0L, 0, 2, 0, 1, 0, 1,
                2, 1, 0, 0, 0, 0, 5L,
                List.of(noteA), List.of(), List.of());

        ClientSocialSink.beginSyncRequestForTest(conn, 0, 0, 0);
        assertTrue(ClientSocialSink.isAwaitingSync());
        assertTrue(ClientSocialSink.isAwaitingRunecraftSync());
        assertTrue(ClientSocialSink.isRunecraftSyncTimedOut(0L));

        // SJ-025: unsolicited push matching requested pages must clear awaitingRequest
        assertTrue(ClientSocialSink.applySyncForTest(conn, page0WithNote));
        assertFalse(ClientSocialSink.isAwaitingSync(),
                "Accepted matching unsolicited push must clear awaiting state instead of staying stuck");
        // SJ-026: cached note stays available after switching to page 1
        assertTrue(ClientSocialSink.applySyncForTest(conn, emptySync(2L, 0L, 1, 2, 0, 1, 0, 1)));
        assertEquals("Rowan", ClientSocialSink.findCachedNote(villagerA).orElseThrow().displayName());

        // SJ-030: applying Runecraft sync clears awaitingRunecraftSync
        ClientSocialSink.applyRunecraftSyncForTest(conn, new SocialRunecraftSyncS2CPacket(
                List.of(), List.of(), false, false, List.of(), List.of(), "Oakvale"));
        assertFalse(ClientSocialSink.isAwaitingRunecraftSync());
        assertFalse(ClientSocialSink.isRunecraftSyncTimedOut(0L));
    }

    private static SocialJournalSyncS2CPacket emptySync(
            long revision, long requestId,
            int notesPage, int notesPages,
            int invitesPage, int invitesPages,
            int lettersPage, int lettersPages) {
        return new SocialJournalSyncS2CPacket(
                revision,
                requestId,
                notesPage, notesPages,
                invitesPage, invitesPages,
                lettersPage, lettersPages,
                0, 0, 0, 0, 0, 0, 0L,
                List.of(),
                List.of(),
                List.of());
    }
}
