package dev.otectus.mcaconversations.history;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Realm commitments (1.8.4): judged only by MCA: Kingdoms' answer, for either party. */
class RealmCommitmentTest {
    static final UUID REF = UUID.fromString("6b1c3c62-4a0a-4b8e-9d8e-0d2f7a2f8a11");

    static CommitmentRecord record(CommitmentRecord.Party party) {
        return CommitmentRecord.made("kingdoms.petition." + REF.toString().replace('-', '_'), CommitmentResolver.KINGDOMS_COMMITMENT,
                NarrativeValue.uuid(REF), party, 10, OptionalLong.of(12), Optional.empty());
    }

    @Test
    void kingdomsAnswerSettlesEitherParty() {
        assertEquals(CommitmentRecord.State.KEPT, CommitmentObserver.outcomeOnRealm(record(CommitmentRecord.Party.VILLAGER), "KEPT", 11));
        assertEquals(CommitmentRecord.State.BROKEN, CommitmentObserver.outcomeOnRealm(record(CommitmentRecord.Party.PLAYER), "BROKEN", 30));
        assertEquals(CommitmentRecord.State.UNOBSERVABLE, CommitmentObserver.outcomeOnRealm(record(CommitmentRecord.Party.PLAYER), "VOID", 30));
    }

    @Test
    void pendingOrUnknownLeavesItOutstanding() {
        assertNull(CommitmentObserver.outcomeOnRealm(record(CommitmentRecord.Party.VILLAGER), "PENDING", 40));
        assertNull(CommitmentObserver.outcomeOnRealm(record(CommitmentRecord.Party.VILLAGER), "UNKNOWN", 40));
        assertNull(CommitmentObserver.outcomeOnRealm(record(CommitmentRecord.Party.VILLAGER), "KEPT", 5), "never before it was made");
    }

    @Test
    void referenceRoundTrips() {
        assertEquals("petition:" + REF, CommitmentObserver.realmReference(record(CommitmentRecord.Party.VILLAGER)));
        assertTrue(CommitmentTemplate.ID.matcher(record(CommitmentRecord.Party.VILLAGER).id()).matches());
        assertEquals(Optional.of(CommitmentResolver.KINGDOMS_COMMITMENT), CommitmentResolver.byKey("kingdoms_commitment"));
        assertFalse(CommitmentResolver.KINGDOMS_COMMITMENT.isAvailable(), "unavailable without MCA: Kingdoms");
    }
}
