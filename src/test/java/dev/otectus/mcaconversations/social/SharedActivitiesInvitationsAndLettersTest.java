package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.api.v1.model.ActivityLifecycleState;
import dev.otectus.mcaconversations.api.v1.model.ActivityOutcomeArtifact;
import dev.otectus.mcaconversations.api.v1.model.ActivitySessionView;
import dev.otectus.mcaconversations.api.v1.model.LetterLifecycleState;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.compat.ecosystem.EffectiveInstrumentsBridge;
import dev.otectus.mcaconversations.compat.ecosystem.FutureSocialContracts;
import dev.otectus.mcaconversations.compat.ecosystem.IntegrationStatus;
import dev.otectus.mcaconversations.debug.PerfCounters;
import dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator;
import dev.otectus.mcaconversations.social.correspondence.CorrespondenceManager;
import dev.otectus.mcaconversations.social.correspondence.LetterAttachment;
import dev.otectus.mcaconversations.social.correspondence.LetterKind;
import dev.otectus.mcaconversations.social.correspondence.LetterRecord;
import dev.otectus.mcaconversations.social.initiative.SocialInitiativeEngine;
import dev.otectus.mcaconversations.social.invitation.InvitationCandidateScorer;
import dev.otectus.mcaconversations.social.invitation.InvitationKind;
import dev.otectus.mcaconversations.social.invitation.InvitationManager;
import dev.otectus.mcaconversations.social.invitation.InvitationState;
import dev.otectus.mcaconversations.social.invitation.PlayerQuietPreferences;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipRecord;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class SharedActivitiesInvitationsAndLettersTest {

    @BeforeEach
    @AfterEach
    void cleanState() {
        SocialExtensionRegistry.instance().clearAllForTesting();
        SocialActivityOrchestrator.reset();
        SocialInitiativeEngine.reset();
    }

    @Test
    void registersFourteenBuiltinAdaptersAndKeepsFutureContractsHonest() {
        SocialActivityOrchestrator.registerBuiltInAdapters();
        assertEquals(12, SocialActivityOrchestrator.BuiltInActivityKind.values().length);
        assertEquals(14, SocialExtensionRegistry.instance().activityAdapters().size());

        for (String name : List.of("fishing", "hunting_tracking", "cooking", "tavern_drinks", "chess", "dice")) {
            assertTrue(SocialExtensionRegistry.instance()
                    .activityAdapter(ResourceLocation.tryBuild("mcaconversations", name)).isPresent(),
                    "Missing builtin adapter: " + name);
        }

        var contracts = FutureSocialContracts.probeAll();
        var mcaActivities = contracts.stream()
                .filter(e -> "mca_activities".equals(e.id()))
                .findFirst()
                .orElseThrow();
        assertEquals(IntegrationStatus.CONTRACT_ONLY, mcaActivities.status());
    }

    @Test
    void microChoicesProduceRecipeNotesAndPlayHabitsRoundTrippingOnRelationshipRecord() {
        RelationshipSavedData relData = RelationshipSavedData.createEmptyForTest();
        UUID host = UUID.randomUUID();
        UUID player = UUID.randomUUID();

        // Cooking produces RecipeNote
        ActivitySessionView cook = SocialActivityOrchestrator.startSessionPure(
                ResourceLocation.tryBuild("mcaconversations", "cooking"),
                host, Set.of(player), Optional.empty(), 10L, 100L, 1);
        assertTrue(SocialActivityOrchestrator.selectMicroChoicePure(
                cook.sessionId(), player, "share_secret_herb", 120L).isPresent());
        List<ActivityOutcomeArtifact> cookArtifacts = SocialActivityOrchestrator
                .completePureForTest(relData, cook.sessionId(), Optional.of("Nell"), 10L, 200L)
                .orElseThrow();
        assertEquals("recipe_note", cookArtifacts.get(0).artifactKind());

        // Chess produces PlayHabitTag
        ActivitySessionView chess = SocialActivityOrchestrator.startSessionPure(
                ResourceLocation.tryBuild("mcaconversations", "chess"),
                host, Set.of(player), Optional.empty(), 11L, 300L, 1);
        assertTrue(SocialActivityOrchestrator.selectMicroChoicePure(
                chess.sessionId(), player, "bold_gambit", 320L).isPresent());
        SocialActivityOrchestrator.completePureForTest(relData, chess.sessionId(), Optional.of("Nell"), 11L, 400L)
                .orElseThrow();

        // Fishing, hunting_tracking, and tavern_drinks generate contextual artifacts
        ActivitySessionView fish = SocialActivityOrchestrator.startSessionPure(
                ResourceLocation.tryBuild("mcaconversations", "fishing"),
                host, Set.of(player), Optional.empty(), 12L, 500L, 1);
        SocialActivityOrchestrator.selectMicroChoicePure(fish.sessionId(), player, "mend_line_together", 510L);
        assertEquals("shared_catch", SocialActivityOrchestrator
                .completePureForTest(relData, fish.sessionId(), Optional.of("Nell"), 12L, 600L)
                .orElseThrow().get(0).artifactKind());

        ActivitySessionView track = SocialActivityOrchestrator.startSessionPure(
                ResourceLocation.tryBuild("mcaconversations", "hunting_tracking"),
                host, Set.of(player), Optional.empty(), 12L, 700L, 1);
        SocialActivityOrchestrator.selectMicroChoicePure(track.sessionId(), player, "read_mud_tracks", 710L);
        assertEquals("trail_note", SocialActivityOrchestrator
                .completePureForTest(relData, track.sessionId(), Optional.of("Nell"), 12L, 800L)
                .orElseThrow().get(0).artifactKind());

        ActivitySessionView toast = SocialActivityOrchestrator.startSessionPure(
                ResourceLocation.tryBuild("mcaconversations", "tavern_drinks"),
                host, Set.of(player), Optional.empty(), 12L, 900L, 1);
        SocialActivityOrchestrator.selectMicroChoicePure(toast.sessionId(), player, "raise_lantern_toast", 910L);
        assertEquals("hearth_toast", SocialActivityOrchestrator
                .completePureForTest(relData, toast.sessionId(), Optional.of("Nell"), 12L, 1000L)
                .orElseThrow().get(0).artifactKind());

        RelationshipRecord rel = relData.peek(host, player).orElseThrow();
        assertEquals(1, rel.recipeNotes().size());
        assertEquals(1, rel.playHabits().size());

        RelationshipRecord reloaded = RelationshipRecord.load(rel.save());
        assertEquals(1, reloaded.recipeNotes().size());
        assertEquals("shared_cooking_share_secret_herb", reloaded.recipeNotes().get(0).recipeId());
        assertEquals("bold_gambit", reloaded.playHabits().get(0).habitKey());
    }

    @Test
    void supportsSevenInterruptionStatesPathingWatchdogAndZeroPenaltyResume() {
        UUID host = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        ActivitySessionView session = SocialActivityOrchestrator.startSessionPure(
                ResourceLocation.tryBuild("mcaconversations", "short_walk"),
                host, Set.of(player), Optional.of(new BlockPos(10, 64, 10)), 14L, 1000L, 4);

        SocialActivityOrchestrator.selectMicroChoicePure(session.sessionId(), player, "share_anecdote", 1020L);

        for (ActivityLifecycleState pauseState : List.of(
                ActivityLifecycleState.PAUSED_DANGER,
                ActivityLifecycleState.PAUSED_CURFEW,
                ActivityLifecycleState.INTERRUPTED_DISCONNECTED,
                ActivityLifecycleState.INTERRUPTED_UNLOADED)) {
            var paused = SocialActivityOrchestrator.interruptSessionPure(session.sessionId(), pauseState, 1100L).orElseThrow();
            assertEquals(pauseState.stateKey(), paused.state());
            assertTrue(SocialActivityOrchestrator.activeSessionForPlayer(player).isEmpty());
            assertEquals(pauseState, SocialActivityOrchestrator.getLifecycleState(session.sessionId()).orElseThrow());

            var resumed = SocialActivityOrchestrator.resumeSessionPure(session.sessionId(), 1200L).orElseThrow();
            assertEquals("active", resumed.state());
            assertEquals(1, resumed.progressSteps(), "Progress must survive graceful pause/resume");
        }

        // 200-tick pathing-block watchdog
        assertEquals(ActivityLifecycleState.ACTIVE,
                SocialActivityOrchestrator.recordPathingTickPure(session.sessionId(), true, 120L, 1320L).orElseThrow());
        assertEquals(ActivityLifecycleState.INTERRUPTED_PATHING_BLOCKED,
                SocialActivityOrchestrator.recordPathingTickPure(session.sessionId(), true, 90L, 1410L).orElseThrow());
        assertTrue(SocialActivityOrchestrator.resumeSessionPure(session.sessionId(), 1500L).isPresent());

        var cancelled = SocialActivityOrchestrator.interruptSessionPure(
                session.sessionId(), ActivityLifecycleState.CANCELLED_CLEAN, 1600L).orElseThrow();
        assertEquals("cancelled", cancelled.state());
        assertTrue(SocialActivityOrchestrator.getSession(session.sessionId()).isEmpty());
    }

    @Test
    void effectiveInstrumentsBridgeTracksFavoriteAndCampfireTunes() {
        SocialMemorySavedData memories = SocialMemorySavedData.createEmptyForTest();
        UUID villager = UUID.randomUUID();
        UUID player = UUID.randomUUID();

        EffectiveInstrumentsBridge.recordPerformanceMemoryPure(
                memories, villager, Optional.of(player), "cinderbank_reel", 10L, false);
        EffectiveInstrumentsBridge.recordPerformanceMemoryPure(
                memories, villager, Optional.of(player), "lantern_lullaby", 11L, true);
        EffectiveInstrumentsBridge.recordPerformanceMemoryPure(
                memories, villager, Optional.of(player), "lantern_lullaby", 12L, true);

        assertTrue(EffectiveInstrumentsBridge.isTuneRecognized(memories, villager, "cinderbank_reel"));
        assertTrue(EffectiveInstrumentsBridge.isTuneRecognized(memories, villager, "lantern_lullaby"));
        assertEquals(Optional.of("lantern_lullaby"),
                EffectiveInstrumentsBridge.favoriteTuneForVillager(memories, villager));
    }

    @Test
    void antiMonopolyScorerDistantLettersAndQuietPreferencesRoundTrip() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        UUID player = UUID.randomUUID();
        UUID loadedNeighbor = UUID.randomUUID();
        UUID distantFriend = UUID.randomUUID();

        RelationshipRecord relNeighbor = new RelationshipRecord();
        relNeighbor.add(RelationshipDimension.FAMILIARITY, 0.70F);
        relNeighbor.add(RelationshipDimension.TRUST, 0.65F);

        RelationshipRecord relDistant = new RelationshipRecord();
        relDistant.add(RelationshipDimension.FAMILIARITY, 0.70F);
        relDistant.add(RelationshipDimension.TRUST, 0.65F);

        life.recordLoadedExposureTicks(loadedNeighbor, 20_000L, 15L); // 20 recentLoadedHours
        life.recordInvitationSent(loadedNeighbor, 15L);
        life.recordInvitationSent(loadedNeighbor, 15L);

        var neighborScore = InvitationCandidateScorer.scoreCandidate(
                relNeighbor, true, 16.0D,
                life.recentLoadedHours(loadedNeighbor),
                life.invitationsSent14d(loadedNeighbor, 15L),
                life.quietPreferences().get(player),
                loadedNeighbor, Optional.of("cinderbank"), false, false);
        var distantScore = InvitationCandidateScorer.scoreCandidate(
                relDistant, false, 450.0D,
                life.recentLoadedHours(distantFriend),
                life.invitationsSent14d(distantFriend, 15L),
                life.quietPreferences().get(player),
                distantFriend, Optional.of("reedwater"), false, false);

        assertTrue(distantScore.score() > neighborScore.score(),
                "Loaded neighbor with heavy exposure must be damped below fresh distant friend");
        assertEquals(InvitationCandidateScorer.RouteDecision.DISTANT_LETTER, distantScore.decision());
        assertTrue(distantScore.distantLetterOnly());

        // Distant unloaded friend sends a letter instead of forcing chunk loads
        var distantIssue = InvitationManager.issueIfPermittedPure(
                life, relDistant, distantFriend, "Ivo", player, InvitationKind.DINNER,
                ResourceLocation.tryBuild("mcaconversations", "share_meal"),
                Optional.of("reedwater"), false, 450.0D, false, 4, 15L, 5000L);
        assertTrue(distantIssue.invitation().isEmpty());
        assertTrue(distantIssue.distantLetter().isPresent());

        // Quiet preferences suppress both invitations and voluntary initiatives cleanly
        life.setQuietPreferences(player, new PlayerQuietPreferences.Entry(
                false, Set.of("cinderbank"), Set.of(), true));
        assertTrue(SocialInitiativeEngine.evaluateWithQuietPrefsPure(
                life.quietPreferences().get(player), loadedNeighbor, player,
                Optional.of("cinderbank"), false, 0.90F, "happiness", false, false, 0.0F, 0L, true, 6000L, 15L)
                .isEmpty());
        assertEquals(InvitationCandidateScorer.RouteDecision.SUPPRESSED_QUIET,
                InvitationManager.issueIfPermittedPure(
                        life, relNeighbor, loadedNeighbor, "Bram", player, InvitationKind.DINNER,
                        ResourceLocation.tryBuild("mcaconversations", "short_walk"),
                        Optional.of("cinderbank"), true, 12.0D, false, 4, 15L, 6000L).routeDecision());

        // NBT save/load preserves quiet prefs, idempotency ring buffer, and exposure telemetry
        assertFalse(life.markActionProcessedOrDuplicate(player, "test:action:1"));
        assertTrue(life.markActionProcessedOrDuplicate(player, "test:action:1"));

        SocialLifeSavedData reloaded = SocialLifeSavedData.load(life.save(new CompoundTag()));
        assertTrue(reloaded.quietPreferences().get(player).mutedSettlements().contains("cinderbank"));
        assertTrue(reloaded.idempotencyBuffer().contains(player, "test:action:1"));
        assertEquals(20L, reloaded.recentLoadedHours(loadedNeighbor));
    }

    @Test
    void lettersEnforceAttachmentsIdempotencyAndLateReturnPivots() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        RelationshipSavedData relData = RelationshipSavedData.createEmptyForTest();
        UUID sender = UUID.randomUUID();
        UUID player = UUID.randomUUID();

        long delayCrossDim = CorrespondenceManager.computeRouteDelayTicks(
                Optional.of(new BlockPos(0, 64, 0)), Optional.of(new BlockPos(500, 64, 0)), true);
        assertEquals(CorrespondenceManager.MAX_ROUTE_DELAY_TICKS, delayCrossDim);

        List<LetterAttachment> atts = List.of(
                new LetterAttachment("minecraft:bread", 2, Optional.of("item.hearth_loaf"), Optional.of("Baked by Nell")));
        LetterRecord letter1 = CorrespondenceManager.composeWithAttachmentsPure(
                life, sender, "Nell", player, LetterKind.FRIENDLY_LETTER,
                "mcaconversations.letter.subject.friendly", "mcaconversations.letter.body.friendly",
                Map.of(), Optional.of("cinderbank"), Optional.empty(),
                5L, 1000L, 0L, Optional.empty(), atts).orElseThrow();
        assertTrue(CorrespondenceManager.composeWithAttachmentsPure(
                life, sender, "Nell", player, LetterKind.FRIENDLY_LETTER,
                "sub2", "body2", Map.of(), Optional.empty(), Optional.empty(),
                5L, 1100L, 0L, Optional.empty(), List.of()).isPresent());
        // Daily correspondence cap default 2 enforced
        assertTrue(CorrespondenceManager.composeWithAttachmentsPure(
                life, sender, "Nell", player, LetterKind.FRIENDLY_LETTER,
                "sub3", "body3", Map.of(), Optional.empty(), Optional.empty(),
                5L, 1200L, 0L, Optional.empty(), List.of()).isEmpty());

        // Single-claim attachment idempotency
        long beforeBlocked = PerfCounters.SERVER.count(PerfCounters.Count.DUPLICATE_SETTLEMENT_BLOCKED);
        var firstClaim = CorrespondenceManager.claimAttachmentsPure(life, player, letter1.letterId(), "click-1");
        assertTrue(firstClaim.isPresent());
        assertEquals(1, firstClaim.get().size());
        var secondClaim = CorrespondenceManager.claimAttachmentsPure(life, player, letter1.letterId(), "click-2");
        assertTrue(secondClaim.isEmpty());
        assertTrue(PerfCounters.SERVER.count(PerfCounters.Count.DUPLICATE_SETTLEMENT_BLOCKED) > beforeBlocked);

        // Late-return pivot + graceful action
        int pivoted = CorrespondenceManager.pivotLateUnreadLettersPure(life, 10L, 3);
        assertEquals(2, pivoted);
        LetterRecord afterPivot = life.letter(letter1.letterId()).orElseThrow();
        assertEquals(LetterLifecycleState.LATE_PIVOTED_FOLLOWUP, afterPivot.lifecycleState());

        assertTrue(CorrespondenceManager.respondToLateLetterPure(
                life, relData, player, letter1.letterId(), "acknowledge_warmly", 10L, 2000L));
        assertEquals(LetterLifecycleState.REPLIED, life.letter(letter1.letterId()).orElseThrow().lifecycleState());
        assertFalse(CorrespondenceManager.respondToLateLetterPure(
                life, relData, player, letter1.letterId(), "acknowledge_warmly", 10L, 2010L));
    }
}
