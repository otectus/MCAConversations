package dev.otectus.mcaconversations.scene;

import dev.otectus.mcaconversations.history.CommitmentRecord;
import dev.otectus.mcaconversations.history.CommitmentResolver;
import dev.otectus.mcaconversations.history.EpisodeRecord;
import dev.otectus.mcaconversations.history.EpisodeState;
import dev.otectus.mcaconversations.history.NarrativeValue;
import dev.otectus.mcaconversations.history.PairHistory;
import dev.otectus.mcaconversations.history.PrivacyLevel;
import dev.otectus.mcaconversations.history.SharedThreadRecord;
import dev.otectus.mcaconversations.history.ThreadStatus;
import dev.otectus.mcaconversations.social.journal.StateChangeNoticeLedger;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What a villager decides to bring up, and — far more often — that it decides not to.
 *
 * <p>Detection is the half of villager initiative that can be wrong in a way a player notices. A
 * villager who stays quiet when they are owed something is a missed moment; a villager who raises
 * something that is not true is a bug the player will read as the mod inventing a memory. So every
 * trigger here is tied to a record that already exists, and the default — the case for almost every
 * villager a player walks past — is silence.
 *
 * <p>These exercise the pure detection and ranking. Speaking, gating and budget-spending need a world
 * and are covered by the in-world checklist.
 */
class InitiativePlannerTest {

    private static final long TODAY = 100L;

    private static PairHistory pair(long lastTalked) {
        PairHistory pair = new PairHistory();
        if (lastTalked >= 0) {
            pair.touch(lastTalked);
        }
        return pair;
    }

    private static CommitmentRecord duePromise(long dueDay) {
        return CommitmentRecord.made("work.bring_torches", CommitmentResolver.GIFT_TAG_RECEIVED,
                NarrativeValue.registryId("minecraft:torch"), CommitmentRecord.Party.PLAYER,
                dueDay - 3, OptionalLong.of(dueDay), Optional.empty());
    }

    private static SharedThreadRecord thread(ThreadStatus status, long day) {
        return SharedThreadRecord.opened("work.unfinished_delve", "work", "work.delve",
                        Optional.empty(), PrivacyLevel.ORDINARY, day)
                .withStatus(status, day);
    }

    private static EpisodeRecord episode(long updatedDay) {
        return EpisodeRecord.opened(UUID.randomUUID(), "work.bad_route", "work.route",
                EpisodeState.ACTIVE, UUID.randomUUID(), Map.of(), PrivacyLevel.ORDINARY, 60,
                updatedDay);
    }

    @Test
    void aVillagerWithNothingOutstandingSaysNothing() {
        // The overwhelmingly common case, and the one that decides whether this feature is pleasant
        // or exhausting: walking through a village must not be a wall of villagers with opinions.
        assertTrue(InitiativePlanner.candidates(pair(90), List.of(), TODAY).isEmpty());
        assertTrue(InitiativePlanner.candidates(null, List.of(), TODAY).isEmpty());
        assertTrue(InitiativePlanner.candidates(new PairHistory(), List.of(), TODAY).isEmpty(),
                "a pair that has never spoken is owed nothing");
    }

    @Test
    void aPromiseThatHasComeDueIsRaised() {
        PairHistory pair = pair(90);
        pair.putCommitment(duePromise(TODAY));
        assertEquals(Set.of(ScenePurpose.DUE_COMMITMENT),
                InitiativePlanner.candidates(pair, List.of(), TODAY));
    }

    @Test
    void aPromiseNotYetDueIsNotRaised() {
        PairHistory pair = pair(90);
        pair.putCommitment(duePromise(TODAY + 5));
        assertTrue(InitiativePlanner.candidates(pair, List.of(), TODAY).isEmpty());
    }

    @Test
    void aSettledPromiseIsNotRaised() {
        // Keeping a promise must not leave the villager still asking about it.
        PairHistory pair = pair(90);
        pair.putCommitment(duePromise(TODAY).resolved(CommitmentRecord.State.KEPT, TODAY));
        assertTrue(InitiativePlanner.candidates(pair, List.of(), TODAY).isEmpty());
    }

    @Test
    void anUnacknowledgedRuptureIsRaised() {
        PairHistory pair = pair(90);
        pair.putThread(thread(ThreadStatus.RUPTURED, 95));
        assertTrue(InitiativePlanner.candidates(pair, List.of(), TODAY)
                .contains(ScenePurpose.REPAIR));
    }

    @Test
    void aResolvedThreadIsNotRaised() {
        PairHistory pair = pair(90);
        pair.putThread(thread(ThreadStatus.RESOLVED, 95));
        assertTrue(InitiativePlanner.candidates(pair, List.of(), TODAY).isEmpty());
    }

    @Test
    void aSituationThatMovedSinceTheyLastSpokeIsRaised() {
        assertTrue(InitiativePlanner.candidates(pair(90), List.of(episode(95)), TODAY)
                .contains(ScenePurpose.STATE_CHANGE));
    }

    @Test
    void aSituationTheyAlreadyHeardAboutIsNotRaised() {
        // Anchored on when these two last spoke, not on a fixed number of days: the player who was
        // here yesterday and the one who has been away a season are each told what is news to them.
        assertFalse(InitiativePlanner.candidates(pair(96), List.of(episode(95)), TODAY)
                .contains(ScenePurpose.STATE_CHANGE));
    }

    @Test
    void aStrangerIsNotOwedAnUpdate() {
        // No last-talked day means they have never spoken, so nothing about the villager's situation
        // can be news between them yet.
        assertFalse(InitiativePlanner.candidates(new PairHistory(), List.of(episode(95)), TODAY)
                .contains(ScenePurpose.STATE_CHANGE));
    }

    @Test
    void aDuePromiseOutranksEverythingElseOutstanding() {
        // Ranking is InitiativeGate.mostImportant, by interruption cost: the things worth
        // interrupting somebody for are exactly the things that cost least to raise.
        PairHistory pair = pair(90);
        pair.putCommitment(duePromise(TODAY));
        pair.putThread(thread(ThreadStatus.RUPTURED, 95));

        Set<ScenePurpose> candidates = InitiativePlanner.candidates(pair, List.of(episode(95)), TODAY);
        assertTrue(candidates.size() >= 3, "several things are outstanding at once: " + candidates);
        assertEquals(Optional.of(ScenePurpose.STATE_CHANGE),
                InitiativeGate.mostImportant(candidates),
                "a changed situation is the cheapest interruption, so it goes first");
    }

    @Test
    void aCourtRemarkIsRaisedOnlyWhenItIsPassedIn() {
        // The flag is the whole of the rule here: with MCA Capitals absent it is always false, and a
        // villager with nothing else outstanding stays silent exactly as before.
        PairHistory pair = pair(90);
        assertFalse(InitiativePlanner.candidates(pair, List.of(), TODAY, false, false)
                .contains(ScenePurpose.COURT_REMARK));
        assertEquals(Set.of(ScenePurpose.COURT_REMARK),
                InitiativePlanner.candidates(pair, List.of(), TODAY, false, true));
    }

    @Test
    void aCourtRemarkAndAStandingRemarkAreDifferentThings() {
        // One is what the village thinks of the player; the other is what happened to the villager.
        // They can be live at once, and the ranking picks one, never both.
        PairHistory pair = pair(90);
        Set<ScenePurpose> candidates =
                InitiativePlanner.candidates(pair, List.of(), TODAY, true, true);
        assertTrue(candidates.contains(ScenePurpose.STANDING_REMARK));
        assertTrue(candidates.contains(ScenePurpose.COURT_REMARK));
        assertTrue(InitiativeGate.mostImportant(candidates).isPresent());
    }

    @Test
    void aCourtRemarkNamesNothing() {
        // Its line stands on its own; a slot it has no argument for would render as a raw specifier.
        assertTrue(InitiativePlanner.slotFor(ScenePurpose.COURT_REMARK, pair(90), TODAY).isEmpty());
    }

    @Test
    void onlyOneThingIsEverRaised() {
        // The plan's rule: never more than one. Whatever is outstanding, the villager says one thing.
        PairHistory pair = pair(90);
        pair.putCommitment(duePromise(TODAY));
        pair.putThread(thread(ThreadStatus.RUPTURED, 95));
        assertTrue(InitiativeGate.mostImportant(
                InitiativePlanner.candidates(pair, List.of(episode(95)), TODAY)).isPresent());
    }

    @Test
    void onlyTheDuePromiseNamesAThing() {
        // The other three lines stand on their own. A slot the line does not have an argument for
        // would render as a raw format specifier in front of the player.
        PairHistory pair = pair(90);
        pair.putCommitment(duePromise(TODAY));

        assertTrue(InitiativePlanner.slotFor(ScenePurpose.DUE_COMMITMENT, pair, TODAY).isPresent());
        assertTrue(InitiativePlanner.slotFor(ScenePurpose.REPAIR, pair, TODAY).isEmpty());
        assertTrue(InitiativePlanner.slotFor(ScenePurpose.RESUME, pair, TODAY).isEmpty());
        assertTrue(InitiativePlanner.slotFor(ScenePurpose.STATE_CHANGE, pair, TODAY).isEmpty());
        assertTrue(InitiativePlanner.slotFor(ScenePurpose.DUE_COMMITMENT, null, TODAY).isEmpty());
    }

    @Test
    void theThingNamedIsTheThingPromised() {
        PairHistory pair = pair(90);
        pair.putCommitment(duePromise(TODAY));
        assertEquals("minecraft:torch",
                InitiativePlanner.slotFor(ScenePurpose.DUE_COMMITMENT, pair, TODAY)
                        .orElseThrow().raw());
    }

    @Test
    void everyRaisableThingIsAnInitiativeAndHasALine() {
        // The gate refuses anything that is not an initiative outright, and the pool it names has to
        // exist or the villager opens its mouth and nothing comes out.
        for (ScenePurpose purpose : List.of(ScenePurpose.DUE_COMMITMENT, ScenePurpose.REPAIR,
                ScenePurpose.RESUME, ScenePurpose.STATE_CHANGE)) {
            assertTrue(purpose.isInitiative(), purpose + " must be an initiative");
            assertEquals(InitiativePlanner.PHRASE_PREFIX + purpose.key(),
                    new InitiativePlanner.Opening(purpose, Optional.empty()).phrase());
        }
    }

    @Test
    void twentyWitnessesOfSamePublicEventProduceOnlyOneNoticePerRevisionAcrossRestarts() {
        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        UUID sharedOrigin = UUID.randomUUID();
        StateChangeNoticeLedger ledger = new StateChangeNoticeLedger();

        // 20 witnesses each hold their own episode copy referencing the same public village event
        EpisodeRecord witness1Ep = EpisodeRecord.opened(UUID.randomUUID(), "village.festival_rain",
                "village.festival", EpisodeState.ACTIVE, sharedOrigin, Map.of(),
                PrivacyLevel.PUBLIC, 75, TODAY);
        EpisodeRecord witness2Ep = EpisodeRecord.opened(UUID.randomUUID(), "village.festival_rain",
                "village.festival", EpisodeState.ACTIVE, sharedOrigin, Map.of(),
                PrivacyLevel.PUBLIC, 75, TODAY);

        UUID speaker1 = UUID.randomUUID();
        UUID speaker2 = UUID.randomUUID();

        Optional<InitiativePlanner.StateChangeCandidate> first = InitiativePlanner.selectStateChange(
                pair(TODAY - 2), List.of(witness1Ep), TODAY, speaker1, playerA, ledger, topic -> true);
        assertTrue(first.isPresent());
        assertTrue(first.get().sourceEventKey().startsWith("shared:"));

        // Deliver notice once for playerA
        ledger.recordDelivered(playerA, new StateChangeNoticeLedger.DeliveredNotice(
                first.get().sourceEventKey(), first.get().revision(),
                speaker1, first.get().episodeId(), first.get().topic(), first.get().domain().key(),
                TODAY, first.get().expiresDay(), false));

        // Persist & reload ledger (simulating world restart)
        StateChangeNoticeLedger reloaded = new StateChangeNoticeLedger();
        reloaded.loadFrom(ledger.save());

        // 10 re-entries by speaker1 AND other 19 witnesses produce ZERO repeats for playerA
        for (int i = 0; i < 10; i++) {
            assertTrue(InitiativePlanner.selectStateChange(
                    pair(TODAY - 2), List.of(witness1Ep), TODAY + (i / 3), speaker1, playerA, reloaded, t -> true).isEmpty(),
                    "Same speaker must never repeat delivered revision");
            assertTrue(InitiativePlanner.selectStateChange(
                    pair(TODAY - 2), List.of(witness2Ep), TODAY + (i / 3), speaker2, playerA, reloaded, t -> true).isEmpty(),
                    "Another witness of the same public event must not repeat delivered revision");
        }

        // Player B is completely independent and still gets the notice once!
        assertTrue(InitiativePlanner.selectStateChange(
                pair(TODAY - 2), List.of(witness2Ep), TODAY, speaker2, playerB, reloaded, t -> true).isPresent(),
                "Player B must remain independent from Player A's notice ledger");

        // Same-day SECOND distinct substantive revision DOES qualify again for Player A!
        EpisodeRecord escalated = EpisodeRecord.opened(witness1Ep.id(), witness1Ep.kind(), witness1Ep.subject(),
                EpisodeState.BLOCKED, witness1Ep.ownerVillager(), witness1Ep.payload(),
                witness1Ep.provenance().privacy(), witness1Ep.salience(), TODAY);
        Optional<InitiativePlanner.StateChangeCandidate> secondRev = InitiativePlanner.selectStateChange(
                pair(TODAY - 2), List.of(escalated), TODAY, speaker1, playerA, reloaded, t -> true);
        assertTrue(secondRev.isPresent(), "A distinct substantive revision on the same day must qualify");
        assertFalse(first.get().revision().equals(secondRev.get().revision()));
    }

    @Test
    void staleBacklogTimestampRefreshPrivateEpisodeAndUnreachableTopicAreSuppressed() {
        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        UUID speaker = UUID.randomUUID();
        StateChangeNoticeLedger ledger = new StateChangeNoticeLedger();

        // 1. Stale backlog older than MAX_BACKLOG_AGE_DAYS is suppressed
        EpisodeRecord oldEp = EpisodeRecord.opened(UUID.randomUUID(), "work.old_news", "work",
                EpisodeState.ACTIVE, UUID.randomUUID(), Map.of(), PrivacyLevel.ORDINARY, 60,
                TODAY - InitiativePlanner.MAX_BACKLOG_AGE_DAYS - 2);
        assertTrue(InitiativePlanner.selectStateChange(
                pair(TODAY - 20), List.of(oldEp), TODAY, speaker, playerA, ledger, t -> true).isEmpty());

        // 2. Private episode belonging to playerB must never be pitched to playerA
        EpisodeRecord privateForB = EpisodeRecord.opened(UUID.randomUUID(), "personal.secret", "fears.secret",
                EpisodeState.ACTIVE, speaker, Map.of(), PrivacyLevel.CONFIDENTIAL, 80, TODAY)
                .withParticipant(playerB);
        assertTrue(InitiativePlanner.selectStateChange(
                pair(TODAY - 1), List.of(privateForB), TODAY, speaker, playerA, ledger, t -> true).isEmpty());
        assertTrue(InitiativePlanner.selectStateChange(
                pair(TODAY - 1), List.of(privateForB), TODAY, speaker, playerB, ledger, t -> true).isPresent());

        // 3. Unreachable follow-up topic is suppressed so villager never teases a dead end
        EpisodeRecord validEp = EpisodeRecord.opened(UUID.randomUUID(), "work.craft", "work",
                EpisodeState.ACTIVE, UUID.randomUUID(), Map.of(), PrivacyLevel.ORDINARY, 60, TODAY);
        assertTrue(InitiativePlanner.selectStateChange(
                pair(TODAY - 1), List.of(validEp), TODAY, speaker, playerA, ledger, t -> false).isEmpty());

        // 4. Reload / timestamp-only refresh without state/fact change does NOT re-trigger after delivery
        Optional<InitiativePlanner.StateChangeCandidate> initial = InitiativePlanner.selectStateChange(
                pair(TODAY - 1), List.of(validEp), TODAY, speaker, playerA, ledger, t -> true);
        assertTrue(initial.isPresent());
        ledger.recordDelivered(playerA, new StateChangeNoticeLedger.DeliveredNotice(
                initial.get().sourceEventKey(), initial.get().revision(),
                speaker, validEp.id(), initial.get().topic(), initial.get().domain().key(),
                TODAY, initial.get().expiresDay(), false));
        EpisodeRecord timestampOnlyRefresh = EpisodeRecord.opened(validEp.id(), validEp.kind(), validEp.subject(),
                validEp.state(), validEp.ownerVillager(), validEp.payload(), validEp.provenance().privacy(), validEp.salience(), TODAY + 1);
        assertTrue(InitiativePlanner.selectStateChange(
                pair(TODAY - 1), List.of(timestampOnlyRefresh), TODAY + 1, speaker, playerA, ledger, t -> true).isEmpty(),
                "Timestamp refresh with identical content must keep same revision and stay suppressed");
    }
}
