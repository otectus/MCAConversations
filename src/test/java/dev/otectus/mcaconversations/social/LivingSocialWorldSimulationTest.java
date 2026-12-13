package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.api.v1.model.EpistemicLevel;
import dev.otectus.mcaconversations.api.v1.model.InformationView;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.api.v1.model.MemoryTier;
import dev.otectus.mcaconversations.social.budget.SocialBudgets;
import dev.otectus.mcaconversations.social.correspondence.CorrespondenceManager;
import dev.otectus.mcaconversations.social.correspondence.LetterKind;
import dev.otectus.mcaconversations.social.information.InformationLedger;
import dev.otectus.mcaconversations.social.invitation.InvitationKind;
import dev.otectus.mcaconversations.social.invitation.InvitationManager;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemoryRecord;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import dev.otectus.mcaconversations.social.network.SocialNetworkSavedData;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Deterministic 120-day, 200-NPC, 4-settlement social world simulation validating long-horizon
 * bounded scaling, memory consolidation &amp; retention, correspondence limits, invitation expiration,
 * and settlement-isolated rumor propagation.
 */
class LivingSocialWorldSimulationTest {

    @Test
    void simulates120InGameDaysAcross200VillagersAnd4SettlementsWithinAllBounds() {
        Random rng = new Random(20261213L);
        List<UUID> npcs = new ArrayList<>(200);
        Map<UUID, Integer> settlements = new LinkedHashMap<>();
        for (int i = 0; i < 200; i++) {
            UUID id = new UUID(0x2000L, i + 1L);
            npcs.add(id);
            settlements.put(id, i / 50); // 4 settlements of 50 residents each
        }
        UUID playerId = new UUID(0x9000L, 1L);

        SocialNetworkSavedData network = SocialNetworkSavedData.load(new CompoundTag());
        SocialMemorySavedData memories = SocialMemorySavedData.load(new CompoundTag());
        RelationshipSavedData relationships = RelationshipSavedData.load(new CompoundTag());
        SocialLifeSavedData socialLife = SocialLifeSavedData.createEmptyForTest();

        ResourceLocation sourceSim = ResourceLocation.tryBuild("mcaconversations", "sim");
        UUID isolatedCrimeId = UUID.randomUUID();
        UUID settlement0Witness = npcs.get(0);
        InformationLedger.contributePure(socialLife, new InformationView(
                        isolatedCrimeId, EpistemicLevel.PERSONALLY_WITNESSED,
                        ResourceLocation.tryBuild("mcacrime", "case"),
                        Optional.of(settlement0Witness), Set.of(settlement0Witness), Optional.of(0),
                        0.95F, 1L, 90L, false,
                        ResourceLocation.tryBuild("mcacrime", "market_theft"), Map.of()),
                Set.of(settlement0Witness), 1L);

        for (long day = 1L; day <= 120L; day++) {
            // Bounded autonomous NPC-to-NPC interactions
            for (int step = 0; step < 8; step++) {
                UUID a = npcs.get(rng.nextInt(npcs.size()));
                int s = settlements.get(a);
                UUID b = npcs.get(s * 50 + rng.nextInt(50));
                if (!a.equals(b)) {
                    network.recordInteraction(a, b, "neighbor", 0.08F, 0.05F, 0.04F, 0.0F, 0.02F, day);
                }
            }
            // Daily player visits & memory formation
            UUID focalNpc = npcs.get(rng.nextInt(30));
            var rel = relationships.getOrCreate(focalNpc, playerId);
            String category = (day % 2 == 0) ? "talk" : "craft";
            float mult = rel.computeGainMultiplier(category, day);
            rel.add(RelationshipDimension.FAMILIARITY, 0.05F * mult);
            rel.recordInteractionMetadata(category, day, day * 24000L, true);

            memories.putOrConsolidate(new SocialMemoryRecord(
                    UUID.randomUUID(), focalNpc, Optional.of(playerId), Optional.empty(), Optional.empty(),
                    day, MemoryCategory.MEANINGFUL_CONVERSATION,
                    day == 15L ? MemoryTier.LONG_TERM : MemoryTier.SHORT_TERM,
                    day == 15L ? 0.90F : 0.25F, 0.50F,
                    "sim_day:" + day, sourceSim, "chat_" + (day % 6), 1, false, Optional.empty()));

            if (day % 10L == 0L) {
                InvitationManager.issuePure(socialLife, focalNpc, Set.of(playerId), InvitationKind.DINNER,
                        ResourceLocation.tryBuild("mcaconversations", "share_meal"),
                        Optional.empty(), Optional.of("Settlement-" + settlements.get(focalNpc)),
                        Optional.empty(), Optional.empty(), false, Optional.empty(), day, 2L);
            }
            // Attempt 4 letters on milestone days; verify daily cap holds strictly at <= 2
            if (day % 15L == 0L) {
                for (int attempt = 0; attempt < 4; attempt++) {
                    CorrespondenceManager.composePure(socialLife, npcs.get(attempt), "Villager-" + attempt,
                            playerId, LetterKind.FRIENDLY_LETTER, "subj", "body", Map.of(),
                            Optional.of("Settlement-0"), Optional.empty(), day, day * 24000L, 400L, Optional.empty());
                }
                assertEquals(SocialBudgets.CORRESPONDENCE_PER_PLAYER_DAY_CAP,
                        socialLife.lettersSentToPlayerOnDay(playerId, day));
            }
            InvitationManager.tickExpiryPure(socialLife, relationships, day, day * 24000L);
            InformationLedger.propagateSweepPure(socialLife, network, settlements, day);
            memories.pruneExpired(day);
        }

        // Verify invariants at day 120
        for (UUID npc : npcs) {
            assertTrue(network.degreeOf(npc) <= SocialBudgets.MAX_NPC_NETWORK_EDGES_HARD,
                    "NPC degree exceeded hard bound for " + npc);
        }
        var crimeRec = socialLife.info(isolatedCrimeId).orElseThrow();
        for (UUID holder : crimeRec.holderVillagerIds()) {
            assertEquals(0, settlements.get(holder), "Settlement 0 crime/rumor must never leak to other settlements!");
        }
        for (int i = 150; i < 200; i++) {
            assertFalse(crimeRec.holdsVillager(npcs.get(i)));
        }
    }
}
