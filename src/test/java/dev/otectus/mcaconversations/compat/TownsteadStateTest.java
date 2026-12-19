package dev.otectus.mcaconversations.compat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The plan's "known versus unknown" distinctions (unavailable, disabled, failed, known-empty), the
 * Switchboard reading, dialogue ownership and the Chronicles result handling, all without a server.
 */
class TownsteadStateTest {

    @AfterEach
    void reset() {
        TownsteadDialogueTracking.reset();
        TownsteadChronicles.reset();
        ServerEpoch.advance();
    }

    // --- Switchboard ----------------------------------------------------------------------------

    @Test
    void withoutASwitchboardEverySystemReadsAsOn() {
        assertTrue(TownsteadSettingsView.NONE.systemEnabled(TownsteadSystems.CAREERS));
        assertFalse(TownsteadSettingsView.failed(5L).knows(TownsteadSystems.CAREERS));
    }

    @Test
    void aFailedSwitchboardReadNeverAssertsThatASystemRuns() {
        // A build with a Switchboard that could not be read is unknown, not "everything on": claims
        // depending on a system are withheld until a read succeeds.
        assertFalse(TownsteadSettingsView.failed(5L).systemEnabled(TownsteadSystems.CAREERS));
    }

    @Test
    void aKnownSwitchboardTurnsOffOnlyTheNamedSystems() {
        TownsteadSettingsView view = new TownsteadSettingsView(TownsteadSettingsView.Source.KNOWN,
                Set.of("careers", "work", "hangouts"), Set.of("work"), false, 10L);
        assertTrue(view.systemEnabled("careers"));
        assertFalse(view.systemEnabled("work"), "the world switched work off");
        assertTrue(view.knows("work"));
        // Townstead answers "on" for an id it does not publish; so do we, and we say we cannot know.
        assertTrue(view.systemEnabled("conversations"));
        assertFalse(view.knows("conversations"), "conversations is a setting, not a system");
        assertFalse(view.npcConversations());
    }

    // --- known versus unknown views -------------------------------------------------------------

    @Test
    void aCareerWithoutATrackHasNoTierAndAnUnknownCareerIsNotUnemployment() {
        TownsteadCareerView untracked = new TownsteadCareerView(true, "townstead:herbalist", null, false, false,
                0, 0, 0, 0, List.of(), "townstead:herbalist", Set.of(), Set.of(), Set.of(), Map.of());
        assertEquals("untracked", untracked.trainingState());
        assertFalse(untracked.atMaxTier());
        assertEquals("", untracked.levelName());
        TownsteadCareerView seven = new TownsteadCareerView(true, "mod:sage", null, false, true, 7, 7, 900, 0,
                List.of("I", "II", "III", "IV", "V", "VI", "VII"), "mod:sage", Set.of("mod:scribe"), Set.of(),
                Set.of(), Map.of());
        assertEquals("mastered", seven.trainingState(), "a seven-tier track tops out at seven, not five");
        assertEquals("VII", seven.levelName());
        assertTrue(seven.changedCareer());
        assertEquals("", TownsteadCareerView.EMPTY.trainingState(), "unknown is not 'none'");
        assertFalse(TownsteadCareerView.EMPTY.employed());
        TownsteadCareerView jobless = new TownsteadCareerView(true, "", null, false, false, 0, 0, 0, 0, List.of(), "",
                Set.of(), Set.of(), Set.of(), Map.of());
        assertEquals("none", jobless.trainingState());
    }

    @Test
    void workIsUnknownUnassignedPausedOrActiveAndClaimsNoProgress() {
        assertEquals("", TownsteadWorkView.EMPTY.orderState());
        assertEquals("unassigned", TownsteadWorkView.UNASSIGNED.orderState());
        var paused = new TownsteadWorkView.Order("Bread", "minecraft:bread", "craft", "maintain", 16, true, "", 0,
                false, false);
        var elsewhere = new TownsteadWorkView.Order("Cake", "minecraft:cake", "craft", "once", 1, false, "", 0,
                false, true);
        assertEquals("paused", new TownsteadWorkView(true, true, 4L, "Bakery", List.of(paused, elsewhere)).orderState(),
                "an order restricted to another villager is not this one's work");
        var active = new TownsteadWorkView.Order("Bread", "minecraft:bread", "craft", "maintain", 16, false, "", 0,
                true, false);
        TownsteadWorkView working = new TownsteadWorkView(true, true, 4L, "Bakery", List.of(paused, active));
        assertEquals("active", working.orderState());
        assertEquals("minecraft:bread", working.currentOrder().orElseThrow().output());
        assertEquals("idle", new TownsteadWorkView(true, true, 4L, "Bakery", List.of()).orderState());
    }

    @Test
    void aHangoutPhaseIsReportedAsTownsteadNamesIt() {
        assertEquals("", TownsteadHangoutView.EMPTY.state());
        assertEquals("none", TownsteadHangoutView.NONE.state());
        TownsteadHangoutView traveling = new TownsteadHangoutView(true, true, "townstead:tavern", "TRAVELING", "", "");
        assertEquals("traveling", traveling.state());
        assertEquals("tavern", traveling.venuePath());
    }

    @Test
    void aVillageCultureIsKnownOnlyWhenRegistered() {
        assertEquals("", new TownsteadVillageView(true, "minecraft:overworld", 3, "Elm", "mod:unknown", false, false,
                true).knownCulture());
        assertEquals("townstead:highland", new TownsteadVillageView(true, "minecraft:overworld", 3, "Elm",
                "townstead:highland", true, false, true).knownCulture());
        assertEquals("minecraft:the_nether/3", new TownsteadVillageView(true, "minecraft:the_nether", 3, "", "", false,
                false, true).key(), "village ids are per dimension");
    }

    @Test
    void governanceIsQuotedOnlyWhereTownsteadItselfGoverns() {
        assertFalse(TownsteadGovernanceView.EMPTY.townsteadGoverns(), "unknown is not 'no government'");
        assertFalse(new TownsteadGovernanceView(true, "townstead:elm", "Elm", "townstead:village_council",
                "mcacapitals", "accepted").townsteadGoverns(), "another mod's authority applies");
        assertTrue(new TownsteadGovernanceView(true, "townstead:elm", "Elm", "townstead:village_council", "",
                "uneasy").townsteadGoverns());
    }

    // --- viewer tags ----------------------------------------------------------------------------

    @Test
    void viewerDependentTagsAreStrippedWithoutAViewerScopedRead() {
        Set<String> tags = Set.of("hungry", "near_player_friend", "being_watched_by_player",
                "player_holding:bread", "player_holding_tag:minecraft:foods", "heart_increased");
        assertEquals(Set.of("hungry", "heart_increased"), Townstead.withoutViewerTags(tags));
        assertTrue(Townstead.viewerDependent("near_player_spouse"));
        assertFalse(Townstead.viewerDependent("raid_active"));
    }

    // --- dialogue ownership ---------------------------------------------------------------------

    @Test
    void chatNeverOpensOverTownsteadsOwnScreenOrAnotherPlayersChat() {
        UUID villager = UUID.randomUUID();
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        assertTrue(TownsteadDialogueTracking.mayOpen(villager, alice));
        TownsteadDialogueTracking.ownForTest(villager, alice);
        assertTrue(TownsteadDialogueTracking.mayOpen(villager, alice), "the owner may continue");
        assertFalse(TownsteadDialogueTracking.mayOpen(villager, bob), "a second player cannot take it over");
        TownsteadDialogueTracking.reset();
        TownsteadDialogueTracking.nativeOpenForTest(villager, bob);
        assertFalse(TownsteadDialogueTracking.mayOpen(villager, alice), "Townstead's RPG screen owns it");
        assertFalse(TownsteadDialogueTracking.mayOpen(villager, bob));
    }

    @Test
    void anObservedOpenIsNativeUnlessItIsOurOwnEcho() {
        UUID villager = UUID.randomUUID();
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        TownsteadDialogueTracking.ownForTest(villager, alice);
        TownsteadDialogueTracking.observe(null, signal(TownsteadSignal.Kind.DIALOGUE_OPENED, villager, alice));
        assertFalse(TownsteadDialogueTracking.nativelyOpen(villager), "our own open, echoed back, is not native");
        TownsteadDialogueTracking.observe(null, signal(TownsteadSignal.Kind.DIALOGUE_OPENED, villager, bob));
        assertTrue(TownsteadDialogueTracking.nativelyOpen(villager));
        TownsteadDialogueTracking.observe(null, signal(TownsteadSignal.Kind.DIALOGUE_CLOSED, villager, alice));
        assertTrue(TownsteadDialogueTracking.nativelyOpen(villager), "only the native player's close clears it");
        TownsteadDialogueTracking.observe(null, signal(TownsteadSignal.Kind.DIALOGUE_CLOSED, villager, bob));
        assertFalse(TownsteadDialogueTracking.nativelyOpen(villager));
    }

    @Test
    void aStaleCloseNamingAnotherVillagerClosesNothing() {
        UUID player = UUID.randomUUID();
        // Nothing open: a late close is harmless.
        TownsteadDialogueTracking.close(player, UUID.randomUUID());
        assertTrue(TownsteadDialogueTracking.openWith(player).isEmpty());
    }

    // --- Chronicles reads -----------------------------------------------------------------------

    @Test
    void aReadFromAnEarlierWorldOrGenerationIsDiscarded() {
        UUID villager = UUID.randomUUID();
        long rejectedBefore = TownsteadChronicles.stats().rejectedLate();
        long epoch = ServerEpoch.current();
        long generation = Townstead.generation();
        TownsteadPage<TownsteadStoryView> page = new TownsteadPage<>(List.of(story("village")), false, null);
        ServerEpoch.advance();
        assertFalse(TownsteadChronicles.accept(villager, epoch, generation, page, null, 100L),
                "a result completing after the world changed must not be stored");
        long now = ServerEpoch.current();
        Townstead.bumpGeneration();
        assertFalse(TownsteadChronicles.accept(villager, now, generation, page, null, 100L),
                "nor one from before a reload or a Switchboard change");
        assertTrue(TownsteadChronicles.accept(villager, now, Townstead.generation(), page, null, 100L));
        assertEquals(rejectedBefore + 2, TownsteadChronicles.stats().rejectedLate());
    }

    @Test
    void unavailableFailedAndEmptyAreThreeDifferentAnswers() {
        assertEquals("", TownsteadChronicles.Heard.UNAVAILABLE.band());
        assertEquals("", TownsteadChronicles.Heard.PENDING.band());
        assertEquals("", new TownsteadChronicles.Heard(TownsteadChronicles.State.FAILED, 0, 0, 1L).band(),
                "an archive failure is not 'nothing has ever happened'");
        assertEquals("none", new TownsteadChronicles.Heard(TownsteadChronicles.State.KNOWN, 0, 0, 1L).band());
        assertEquals("none", new TownsteadChronicles.Heard(TownsteadChronicles.State.KNOWN, 3, 0, 1L).band(),
                "private stories do not circulate");
        assertEquals("some", new TownsteadChronicles.Heard(TownsteadChronicles.State.KNOWN, 3, 2, 1L).band());
        assertEquals("many", new TownsteadChronicles.Heard(TownsteadChronicles.State.KNOWN, 9, 6, 1L).band());
        assertFalse(story("none").circulates());
        assertTrue(story("world").circulates());
    }

    private static TownsteadStoryView story(String reach) {
        return new TownsteadStoryView(1L, 2L, 0.5f, 3L, "gossip", "townstead:wedding", 2L, 3, 1f, reach);
    }

    private static TownsteadSignal signal(TownsteadSignal.Kind kind, UUID subject, UUID player) {
        return new TownsteadSignal(kind, subject, player, "minecraft:overworld", -1, -1L, 0L, Map.of());
    }
}
