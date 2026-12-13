package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.api.v1.model.RelationshipView;
import dev.otectus.mcaconversations.api.v1.model.SocialJournalSummaryView;
import dev.otectus.mcaconversations.network.SocialJournalSyncS2CPacket;
import dev.otectus.mcaconversations.social.journal.DisclosedNpcNote;
import dev.otectus.mcaconversations.social.journal.SocialJournalService;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SocialJournalPrivacyTest {

    @Test
    void journalRecordsOnlyDisclosedFieldsAndDescribesRelationshipsInProse() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        UUID player = UUID.randomUUID();
        UUID villager = UUID.randomUUID();

        // Ambition not yet disclosed remains empty
        DisclosedNpcNote initial = SocialJournalService.recordDisclosurePure(
                life, player, villager, "Clara", "baker", Optional.of("Oakvale"),
                Optional.of("herbal_tea"), Optional.empty(), Optional.empty(),
                Optional.of("shared_bread"), Optional.empty(), "friend", 5L);
        assertTrue(initial.disclosedAmbition().isEmpty());
        assertEquals("friend", initial.relationshipLabelKey());
        assertEquals(Set.of("herbal_tea"), initial.disclosedInterests());

        SocialJournalSummaryView summary = SocialJournalService.summarizePure(life, player);
        assertEquals(1, summary.knownIndividuals());
        assertEquals(1, summary.friendsCount());
        assertEquals(1, summary.disclosedMemoriesCount());

        SocialJournalSyncS2CPacket sync = SocialJournalService.buildSyncPacketPure(life, player);
        assertEquals(1, sync.notes().size());
        assertEquals("", sync.notes().get(0).disclosedAmbition());

        // Deceased villager retains historical note marked deceased while cancelling open invites
        life.onVillagerRemoved(villager);
        SocialLifeSavedData reloaded = SocialLifeSavedData.load(life.save(new CompoundTag()));
        assertTrue(reloaded.note(player, villager).orElseThrow().deceased());

        RelationshipView rel = new RelationshipView(
                villager, player, 60, "single", 0.7F, 0.8F, 0.6F, 0.7F, 0.2F, 0.5F, 0F, 0F, 0F, 0.9F,
                Set.of("confidant", "friend"), "none", 5L, 8);
        assertEquals("confidant", SocialJournalService.describeRelationship(rel));
    }
}
