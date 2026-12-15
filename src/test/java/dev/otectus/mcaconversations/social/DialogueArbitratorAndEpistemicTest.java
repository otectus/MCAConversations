package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.api.v1.event.CorrectionEvent;
import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventView;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.api.v1.model.DialoguePriorityTier;
import dev.otectus.mcaconversations.api.v1.model.EpistemicLevel;
import dev.otectus.mcaconversations.api.v1.model.InformationView;
import dev.otectus.mcaconversations.api.v1.model.MemoryArchetype;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.api.v1.model.MemoryTier;
import dev.otectus.mcaconversations.api.v1.model.PublicRecordRef;
import dev.otectus.mcaconversations.api.v1.model.RelationshipView;
import dev.otectus.mcaconversations.api.v1.model.VisibilityScope;
import dev.otectus.mcaconversations.api.v1.spi.PublicRecordResolverSpi;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.social.budget.SocialBudgets;
import dev.otectus.mcaconversations.social.flow.DialoguePriorityArbitrator;
import dev.otectus.mcaconversations.social.flow.DialoguePriorityArbitrator.DialogueCandidate;
import dev.otectus.mcaconversations.social.information.FactMentionTracker;
import dev.otectus.mcaconversations.social.information.InformationLedger;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemoryRecord;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemoryService;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DialogueArbitratorAndEpistemicTest {

    private static final ResourceLocation MOD = ResourceLocation.tryBuild("mcaconversations", "test");

    @AfterEach
    void cleanupRegistry() {
        SocialExtensionRegistry.instance().clearAllForTesting();
    }

    @Test
    void enforcesSixTierPriorityWarmGreetingAndPerSpeakerFactCooldown() {
        UUID speaker = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        FactMentionTracker tracker = new FactMentionTracker();

        RelationshipView friend = new RelationshipView(
                speaker, player, 70, "friend", 0.60F, 0.55F, 0.50F, 0.65F,
                0.3F, 0.4F, 0.05F, 0.0F, 0.0F, 0.8F,
                Set.of("friend"), "none", 10L, 12);

        List<DialogueCandidate> candidates = List.of(
                new DialogueCandidate("ordinary", DialoguePriorityTier.ORDINARY_CONVERSATION,
                        "line.ordinary", Optional.empty(), 0, 50, false, true),
                new DialogueCandidate("public_dev", DialoguePriorityTier.KNOWN_PUBLIC_DEVELOPMENT,
                        "line.lunch_open", Optional.of("fact:lunch_open"), 1, 80, true, true),
                new DialogueCandidate("ambition", DialoguePriorityTier.RESIDENT_AMBITION,
                        "line.retirement", Optional.of("fact:retirement"), 1, 20, false, true),
                new DialogueCandidate("promise", DialoguePriorityTier.APPLICABLE_PROMISE,
                        "line.bread_promise", Optional.of("fact:bread_order"), 1, 10, true, true));

        // Promise (Tier 2) wins over Ambition (Tier 4), Public Dev (Tier 5), and Ordinary (Tier 6),
        // while preserving the warm greeting header because friend has no active argument tension.
        var firstVisit = DialoguePriorityArbitrator.arbitrate(
                candidates, friend, false, tracker, speaker, player, 10L, false).orElseThrow();
        assertEquals(DialoguePriorityTier.APPLICABLE_PROMISE, firstVisit.leadClause().tier());
        assertTrue(firstVisit.warmGreetingPreserved());
        assertEquals("chatmode.hail.friend", firstVisit.greetingClause().orElseThrow().salutationKey());

        // On immediate revisit same day, fact:bread_order is suppressed by FactMentionTracker,
        // so Tier 4 (ambition) surfaces next; revision bump or explicit inquiry unblocks Tier 2!
        var secondVisit = DialoguePriorityArbitrator.arbitrate(
                candidates, friend, false, tracker, speaker, player, 10L, false).orElseThrow();
        assertEquals(DialoguePriorityTier.RESIDENT_AMBITION, secondVisit.leadClause().tier());

        List<DialogueCandidate> amendedCandidates = List.of(
                new DialogueCandidate("promise", DialoguePriorityTier.APPLICABLE_PROMISE,
                        "line.bread_promise_v2", Optional.of("fact:bread_order"), 2, 10, true, true));
        var afterRevision = DialoguePriorityArbitrator.arbitrate(
                amendedCandidates, friend, true, tracker, speaker, player, 10L, false).orElseThrow();
        assertEquals("line.bread_promise_v2", afterRevision.leadClause().lineKey());
        // Active argument tension suppresses the warm greeting salutation
        assertFalse(afterRevision.warmGreetingPreserved());
    }

    @Test
    void enforcesFiveTierMemoryRetentionCapsZeroObligationAndLivePublicDereference() {
        UUID npc = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        SocialMemorySavedData data = SocialMemorySavedData.createEmptyForTest();

        // 1. Everyday Impression folds repeated gifts instead of growing unboundedly & decays cleanly
        for (int i = 0; i < 5; i++) {
            data.putOrConsolidate(new SocialMemoryRecord(
                    UUID.randomUUID(), npc, Optional.of(player), Optional.empty(), Optional.empty(),
                    5L + i, MemoryCategory.GIFT, MemoryTier.SHORT_TERM, 0.30F, 0.35F,
                    "gift:warm_loaf", MOD, "warm_loaf", 1, false, Optional.empty()));
        }
        assertEquals(1, data.rawMemories(npc).size());
        assertEquals(MemoryArchetype.IMPRESSION, data.rawMemories(npc).get(0).archetype());
        assertEquals(5, data.rawMemories(npc).get(0).recurrenceCount());
        data.pruneExpired(45L);
        assertTrue(data.rawMemories(npc).isEmpty(), "Decayed impressions prune once below threshold");

        // 2. Promise zero-obligation decline invariant
        assertTrue(SocialMemoryService.recordDeclinedInvitation(data, npc, player, "supper_invite", 10L).isEmpty());
        assertTrue(data.rawMemories(npc).isEmpty());
        var promise = SocialMemoryService.recordPromise(
                data, npc, player, 10L, 11L, 12L, 15L, "deliver_flour", "six_loaves", MOD);
        assertTrue(promise.isPresent());
        assertEquals(MemoryArchetype.PROMISE, promise.get().archetype());

        // 3. Turning point bounded at 16 per pair and survives memorial archival
        for (int i = 0; i < 20; i++) {
            SocialMemoryService.recordTurningPoint(
                    data, npc, player, Optional.empty(), Optional.empty(), 20L + i,
                    MemoryCategory.FAMILY_MILESTONE, "tp_" + i, "milestone_" + i, MOD, 0.90F, false);
        }
        long turningPoints = data.rawMemories(npc).stream()
                .filter(m -> m.archetype() == MemoryArchetype.TURNING_POINT).count();
        assertEquals(SocialBudgets.MAX_TURNING_POINTS_PER_PAIR, turningPoints);
        data.archiveMemorialAndRemoveVillager(npc);
        assertEquals(SocialBudgets.MAX_TURNING_POINTS_PER_PAIR, data.memorialsFor(npc).size());

        // 4. Secondhand ring buffer cap 24 + mandatory attribution
        UUID speakerB = UUID.randomUUID();
        for (int i = 0; i < 30; i++) {
            SocialMemoryService.recordSecondhand(
                    data, speakerB, Optional.of(player), "evt_" + i, npc, npc, 1, 0.80F,
                    30L + i, "story_" + i, MOD);
        }
        long secondhandCount = data.rawMemories(speakerB).stream()
                .filter(m -> m.archetype() == MemoryArchetype.SECONDHAND).count();
        assertEquals(SocialBudgets.MAX_SECONDHAND_BUFFER_PER_NPC, secondhandCount);
        SocialMemoryRecord sampleSecondhand = data.rawMemories(speakerB).stream()
                .filter(m -> m.archetype() == MemoryArchetype.SECONDHAND).findFirst().orElseThrow();
        assertTrue(SocialMemoryService.renderAttributedSecondhandLine(sampleSecondhand, id -> "Nell")
                .orElseThrow().startsWith("Nell mentioned"));

        // 5. PublicRecordRef dereferences live domain state via PublicRecordResolverSpi
        ResourceLocation kingdomsDomain = ResourceLocation.tryBuild("mcakingdoms", "granary");
        PublicRecordRef ref = new PublicRecordRef(kingdomsDomain, "order-0038", Optional.of("cinderbank"), 1);
        SocialMemoryService.recordPublicRef(data, speakerB, ref, "delivery-0142", 13L, "lantern_lunch", MOD);
        SocialExtensionRegistry.instance().registerPublicRecordResolver(new PublicRecordResolverSpi() {
            @Override
            public ResourceLocation domainOwner() {
                return kingdomsDomain;
            }

            @Override
            public Optional<ResolvedPublicRecord> resolve(ServerLevel level, PublicRecordRef r) {
                return Optional.of(new ResolvedPublicRecord(
                        r.recordId(), 2, "mcaconversations.public.lunch_restored",
                        Map.of("serviceState", "lunch_restored_on_completion"), true));
            }
        });
        SocialMemoryRecord pubRec = data.rawMemories(speakerB).stream()
                .filter(m -> m.archetype() == MemoryArchetype.PUBLIC_REF).findFirst().orElseThrow();
        var resolved = SocialMemoryService.dereferencePublicRecord(null, pubRec).orElseThrow();
        assertEquals(2, resolved.liveRevision());
        assertTrue(resolved.amended());
    }

    @Test
    void enforcesThreeVoiceAttributionSingleOriginDedupeAndRouteCorrectionTrails() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        SocialMemorySavedData memories = SocialMemorySavedData.createEmptyForTest();

        UUID player = UUID.randomUUID();
        UUID nell = UUID.randomUUID();
        UUID ivo = UUID.randomUUID();
        UUID reedwaterStranger = UUID.randomUUID();

        // Visibility-scoped event payload strips private actorId from publicSummary
        SocialEventView deliveryEvent = new SocialEventView(
                UUID.randomUUID(), SocialEventType.COMMITMENT_FULFILLED, MOD,
                Optional.of(player), Optional.of(nell), Set.of(player, nell),
                Optional.of(1), 13L, 1000L, Optional.empty(), 0,
                SocialEventVisibility.PUBLIC,
                Map.of("actorId", player.toString(), "quantityReceived", "6",
                        "uncoveredAfter", "10", "serviceState", "lunch_restored_on_completion"));
        assertFalse(deliveryEvent.publicSummary().containsKey("actorId"));
        assertEquals("6", deliveryEvent.publicSummary().get("quantityReceived"));

        // Contribute Nell's firsthand observation
        InformationView nellReceipt = new InformationView(
                UUID.randomUUID(), EpistemicLevel.PERSONALLY_WITNESSED, MOD,
                Optional.of(nell), Set.of(player), Optional.of(1), 1.0F, 13L, 40L, false,
                ResourceLocation.tryBuild("mcaconversations", "delivery_0142"),
                Map.of("actorId", player.toString(), "quantityReceived", "6", "serviceState", "lunch_restored"),
                VisibilityScope.PUBLIC_SUMMARY,
                "delivery-0142", Optional.of(nell), 0, Optional.empty(),
                deliveryEvent.publicSummary());
        assertTrue(InformationLedger.contributePure(life, nellReceipt, Set.of(nell), 13L));

        // Before Nell relays to Ivo, Ivo does NOT hold delivery-0142
        assertTrue(InformationLedger.queryPure(life, Optional.empty(), Optional.of(ivo), 13L, 10).isEmpty());
        // Stranger query gets publicSummary with zero private player UUID
        List<InformationView> strangerFeed = InformationLedger.queryPure(life, Optional.of(1), Optional.empty(), 13L, 10);
        assertEquals(1, strangerFeed.size());
        assertTrue(strangerFeed.get(0).involvedIds().isEmpty());
        assertFalse(strangerFeed.get(0).attributes().containsKey("actorId"));

        // Contact-gated relay from Nell -> Ivo preserves Nell's firsthand level & gives Ivo attributed SECONDHAND
        assertTrue(InformationLedger.relayBetweenNpcs(life, memories, nell, ivo, "delivery-0142", 14L));
        var nellView = InformationLedger.queryPure(life, Optional.empty(), Optional.of(nell), 14L, 10).get(0);
        var ivoView = InformationLedger.queryPure(life, Optional.empty(), Optional.of(ivo), 14L, 10).get(0);
        assertEquals(EpistemicLevel.PERSONALLY_WITNESSED, nellView.epistemicLevel());
        assertEquals(EpistemicLevel.SECONDHAND_ACCOUNT, ivoView.epistemicLevel());
        assertEquals(Optional.of(nell), ivoView.immediateSourceId());
        assertEquals("delivery-0142", ivoView.originEventId());

        // Single-Origin Deduplication (T05): 10 villagers repeating Nell's story == 1 distinct origin
        List<UUID> tenVillagers = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            UUID listener = UUID.randomUUID();
            tenVillagers.add(listener);
            InformationLedger.relayBetweenNpcs(life, memories, ivo, listener, "delivery-0142", 14L);
        }
        assertEquals(1, InformationLedger.countDistinctOrigins(life, tenVillagers, "delivery-0142"));

        // Route-propagated CorrectionEvent: local settlement (1) amends immediately; distant (2) waits for route arrival
        UUID distantMerchant = tenVillagers.get(0);
        Map<UUID, Integer> settlements = Map.of(nell, 1, ivo, 1, distantMerchant, 2);
        CorrectionEvent correction = new CorrectionEvent(
                UUID.randomUUID(), "delivery-0142", MOD, Optional.of(1), 15L,
                "mcaconversations.correction.receipt_cleared", Map.of("cleared", "true"), Optional.of("receipt-01"));
        InformationLedger.applyCorrection(life, memories, correction, settlements);

        // Ivo (local) is amended immediately; distantMerchant is still unamended before route arrival!
        assertTrue(InformationLedger.queryPure(life, Optional.empty(), Optional.of(ivo), 15L, 10)
                .get(0).supersededByCorrectionId().isPresent());
        assertTrue(InformationLedger.queryPure(life, Optional.empty(), Optional.of(distantMerchant), 15L, 10)
                .get(0).supersededByCorrectionId().isEmpty());

        // Carrier traverses route to settlement 2 -> distantMerchant now amends!
        InformationLedger.deliverCorrectionAlongRoute(life, memories, correction.correctionId(), List.of(distantMerchant), 16L);
        assertEquals(Optional.of(correction.correctionId()),
                InformationLedger.queryPure(life, Optional.empty(), Optional.of(distantMerchant), 16L, 10)
                        .get(0).supersededByCorrectionId());

        // Persistence round-trip preserves FactMentionTracker and CorrectionEvent trails
        life.factMentions().recordMention(nell, player, "fact:lunch", 15L, 1);
        SocialLifeSavedData reloaded = SocialLifeSavedData.load(life.save(new CompoundTag()));
        assertTrue(reloaded.correction(correction.correctionId()).isPresent());
        assertTrue(reloaded.factMentions().shouldSuppress(nell, player, "fact:lunch", 1, 15L, 2L, false));
    }
}
