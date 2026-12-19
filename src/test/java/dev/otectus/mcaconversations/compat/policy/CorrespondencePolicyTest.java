package dev.otectus.mcaconversations.compat.policy;

import dev.otectus.mcaconversations.compat.FeatureGate;
import dev.otectus.mcaconversations.compat.TownsteadProbe;
import dev.otectus.mcaconversations.compat.policy.CorrespondencePolicy.Decision;
import dev.otectus.mcaconversations.compat.policy.CorrespondencePolicy.Facts;
import dev.otectus.mcaconversations.compat.policy.CorrespondencePolicy.Reason;
import dev.otectus.mcaconversations.compat.policy.CorrespondencePolicy.Verdict;
import dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Route;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The shared correspondence and invitation decision, over gathered facts. */
class CorrespondencePolicyTest {

    /** An unloaded sender, as one recipient's facts read. */
    private static Facts unloaded(TownsteadProbe registry, boolean online, TownsteadProbe giver,
                                  FeatureGate.Verdict stories) {
        return new Facts(true, null, registry, online, giver, stories, TownsteadProbe.NO);
    }

    private static Facts loaded(Route route, InteractionPolicy.Reason reason, TownsteadProbe registry, boolean online) {
        return new Facts(true, InteractionPolicy.Decision.of(route, reason, 1L, 1L), registry, online,
                TownsteadProbe.UNKNOWN, FeatureGate.Verdict.UNKNOWN, TownsteadProbe.NO);
    }

    private static void expect(Verdict verdict, Reason reason, Facts facts) {
        Decision decision = CorrespondencePolicy.decide(facts);
        assertEquals(verdict, decision.verdict(), String.valueOf(facts));
        assertEquals(reason, decision.reason(), String.valueOf(facts));
    }

    @Test
    @DisplayName("absent and legacy installs keep ordinary correspondence, whatever else is unknown")
    void baseline() {
        expect(Verdict.ALLOW, Reason.BASELINE, new Facts(false, null, TownsteadProbe.UNKNOWN, false,
                TownsteadProbe.UNKNOWN, FeatureGate.Verdict.UNKNOWN, TownsteadProbe.UNKNOWN));
        // No server bound to the decision (pure callers, tests): not modern here, so it allows as before.
        assertEquals(Verdict.ALLOW, CorrespondencePolicy.gate(null)
                .check(UUID.randomUUID(), UUID.randomUUID()).verdict());
    }

    @Test
    @DisplayName("a registry match blocks every recipient, loaded or not, even with a clear story read")
    void personaMembershipBlocks() {
        expect(Verdict.BLOCK, Reason.PERSONA, unloaded(TownsteadProbe.YES, true, TownsteadProbe.NO,
                FeatureGate.Verdict.OFF));
        expect(Verdict.BLOCK, Reason.PERSONA, unloaded(TownsteadProbe.YES, false, TownsteadProbe.UNKNOWN,
                FeatureGate.Verdict.OFF));
        expect(Verdict.BLOCK, Reason.PERSONA, loaded(Route.GENERIC, InteractionPolicy.Reason.READY,
                TownsteadProbe.YES, true));
    }

    @Test
    @DisplayName("a negative registry read clears membership only: the story and costume checks still run")
    void negativeLookupClearsMembershipOnly() {
        expect(Verdict.BLOCK, Reason.STORY, unloaded(TownsteadProbe.NO, true, TownsteadProbe.YES,
                FeatureGate.Verdict.ALLOW));
        expect(Verdict.BLOCK, Reason.COSTUME, loaded(Route.NATIVE, InteractionPolicy.Reason.COSTUME,
                TownsteadProbe.NO, true));
        expect(Verdict.DEFER, Reason.DISCARDED_UNSEEN, new Facts(true, null, TownsteadProbe.NO, true,
                TownsteadProbe.NO, FeatureGate.Verdict.OFF, TownsteadProbe.YES));
        expect(Verdict.DEFER, Reason.DISCARDED_UNSEEN, new Facts(true, null, TownsteadProbe.NO, true,
                TownsteadProbe.NO, FeatureGate.Verdict.OFF, TownsteadProbe.UNKNOWN));
    }

    @Test
    @DisplayName("two players with different stories with one sender get different, unshared answers")
    void storiesArePerRecipient() {
        expect(Verdict.BLOCK, Reason.STORY, unloaded(TownsteadProbe.NO, true, TownsteadProbe.YES,
                FeatureGate.Verdict.OFF));
        expect(Verdict.ALLOW, Reason.READY, unloaded(TownsteadProbe.NO, true, TownsteadProbe.NO,
                FeatureGate.Verdict.OFF));
    }

    @Test
    @DisplayName("an empty activeGivers set is not proof of no story offer while stories run")
    void emptyGiversIsNotConsent() {
        expect(Verdict.DEFER, Reason.STORY_UNRESOLVED, unloaded(TownsteadProbe.NO, true, TownsteadProbe.NO,
                FeatureGate.Verdict.ALLOW));
        expect(Verdict.DEFER, Reason.STORY_UNRESOLVED, unloaded(TownsteadProbe.NO, true, TownsteadProbe.NO,
                FeatureGate.Verdict.UNKNOWN));
        // Only a verifiably disabled stories system clears the offer veto for an unloaded sender.
        expect(Verdict.ALLOW, Reason.READY, unloaded(TownsteadProbe.NO, true, TownsteadProbe.NO,
                FeatureGate.Verdict.OFF));
    }

    @Test
    @DisplayName("lookup failure defers and recovery decides afresh; nothing is remembered between reads")
    void lookupFailureAndRecovery() {
        expect(Verdict.DEFER, Reason.REGISTRY_UNKNOWN, unloaded(TownsteadProbe.UNKNOWN, true, TownsteadProbe.NO,
                FeatureGate.Verdict.OFF));
        expect(Verdict.DEFER, Reason.STORY_UNKNOWN, unloaded(TownsteadProbe.NO, true, TownsteadProbe.UNKNOWN,
                FeatureGate.Verdict.OFF));
        expect(Verdict.ALLOW, Reason.READY, unloaded(TownsteadProbe.NO, true, TownsteadProbe.NO,
                FeatureGate.Verdict.OFF));
    }

    @Test
    @DisplayName("a Persona dismissed while unloaded is decided by the fresh registry read, not an old hint")
    void dismissalWhileUnloaded() {
        expect(Verdict.BLOCK, Reason.PERSONA, unloaded(TownsteadProbe.YES, true, TownsteadProbe.NO,
                FeatureGate.Verdict.OFF));
        // Townstead removed the instance: membership is now a confirmed no, and nothing overrides it.
        expect(Verdict.ALLOW, Reason.READY, unloaded(TownsteadProbe.NO, true, TownsteadProbe.NO,
                FeatureGate.Verdict.OFF));
    }

    @Test
    @DisplayName("an offline recipient's story check waits for login, loaded sender or not")
    void offlineRecipientDefers() {
        expect(Verdict.DEFER, Reason.RECIPIENT_OFFLINE, unloaded(TownsteadProbe.NO, false, TownsteadProbe.UNKNOWN,
                FeatureGate.Verdict.OFF));
        expect(Verdict.DEFER, Reason.RECIPIENT_OFFLINE, loaded(Route.GENERIC, InteractionPolicy.Reason.READY,
                TownsteadProbe.NO, false));
        expect(Verdict.ALLOW, Reason.READY, loaded(Route.GENERIC, InteractionPolicy.Reason.READY,
                TownsteadProbe.NO, true));
    }

    @Test
    @DisplayName("a loaded sender follows the interaction policy: native blocks, silent and loading wait")
    void loadedSenderFollowsInteractionPolicy() {
        expect(Verdict.BLOCK, Reason.PERSONA, loaded(Route.NATIVE, InteractionPolicy.Reason.AUTHOR_OWNS,
                TownsteadProbe.UNKNOWN, true));
        expect(Verdict.BLOCK, Reason.STORY, loaded(Route.NATIVE, InteractionPolicy.Reason.STORY_OWNS,
                TownsteadProbe.NO, true));
        expect(Verdict.DEFER, Reason.FORM, loaded(Route.SILENT, InteractionPolicy.Reason.FORM_BLOCKED,
                TownsteadProbe.NO, true));
        expect(Verdict.DEFER, Reason.LOADING, loaded(Route.DEFER, InteractionPolicy.Reason.LOADING,
                TownsteadProbe.NO, true));
    }
}
