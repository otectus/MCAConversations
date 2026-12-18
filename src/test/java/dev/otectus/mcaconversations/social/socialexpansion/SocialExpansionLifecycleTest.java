package dev.otectus.mcaconversations.social.socialexpansion;

import dev.otectus.mcaconversations.api.v1.model.MemoryArchetype;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.api.v1.model.MemoryTier;
import dev.otectus.mcaconversations.api.v1.model.VisibilityScope;
import dev.otectus.mcaconversations.compat.SocialExpansionSnapshot;
import dev.otectus.mcaconversations.social.journal.DisclosedNpcNote;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemoryRecord;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SocialExpansionLifecycleTest {

    @Test
    void seedingCompletedExchangesAndReconciliationWorkWithoutRetroactiveReplay() {
        SocialExpansionBridgeSavedData data = SocialExpansionBridgeSavedData.createEmptyForTest();
        UUID player = UUID.randomUUID();
        UUID villager = UUID.randomUUID();
        UUID oldMsg = UUID.randomUUID();

        // Pre-existing completed message in a populated save seeds silently without re-triggering
        SocialExpansionSnapshot existingSnap = snapshot(player, villager, true, false,
                Optional.of(oldMsg), "letter", 0, false, 0L);
        var seed = SocialExpansionEventIngest.ingestContactSnapshotPure(data, player, villager, existingSnap);
        assertFalse(seed.newCompletedExchange());
        assertFalse(seed.newReconciliation());
        assertEquals(oldMsg, data.peekPair(player, villager).orElseThrow().continuedMessageId);

        // New truly finished exchange arrives later -> triggers exchange ingestion once
        UUID newMsg = UUID.randomUUID();
        SocialExpansionSnapshot newExchangeSnap = snapshot(player, villager, true, false,
                Optional.of(newMsg), "crystal", 0, false, 0L);
        var next = SocialExpansionEventIngest.ingestContactSnapshotPure(data, player, villager, newExchangeSnap);
        assertTrue(next.newCompletedExchange());
        assertFalse(next.newReconciliation());

        // Same completed exchange polled again -> idempotent (no duplicate trigger)
        var repeat = SocialExpansionEventIngest.ingestContactSnapshotPure(data, player, villager, newExchangeSnap);
        assertFalse(repeat.newCompletedExchange());

        // Genuine reconciliation moment (tension == 0, newer timestamp) -> triggers check-in readiness
        SocialExpansionSnapshot recSnap = snapshot(player, villager, true, false,
                Optional.of(newMsg), "crystal", 0, true, 5000L);
        var rec = SocialExpansionEventIngest.ingestContactSnapshotPure(data, player, villager, recSnap);
        assertTrue(rec.newReconciliation());
        assertTrue(data.peekPair(player, villager).orElseThrow().reconciledCheckinPending);
    }

    @Test
    void forgetAndDeleteContactPurgeOnlySocialExpStateWhilePreservingOtherPlayersAndMemories() {
        SocialExpansionBridgeSavedData data = SocialExpansionBridgeSavedData.createEmptyForTest();
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        SocialMemorySavedData mem = SocialMemorySavedData.createEmptyForTest();

        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        UUID villager = UUID.randomUUID();
        UUID msgId = UUID.randomUUID();

        // Populate Player A & Player B for the same villager
        SocialExpansionEventIngest.ingestContactSnapshotPure(
                data, playerA, villager, snapshot(playerA, villager, true, false, Optional.of(msgId), "phone", 0, false, 0L));
        SocialExpansionEventIngest.ingestContactSnapshotPure(
                data, playerB, villager, snapshot(playerB, villager, true, false, Optional.of(msgId), "letter", 0, false, 0L));

        // Add mixed journal notes and memories for (playerA, villager)
        life.putNote(playerA, new DisclosedNpcNote(
                villager, "Elena", "librarian", Optional.of("Oakvale"),
                Set.of("books"), Optional.empty(), Set.of(), "friend",
                List.of("mcaconversations.journal.heartstead.chat",
                        SocialExpansionBridgeSavedData.JOURNAL_MEM_PREFIX + "exchange_continued"),
                List.of("mcaconversations.milestone.friend",
                        SocialExpansionBridgeSavedData.JOURNAL_MILESTONE_PREFIX + "reconciled"),
                1L, 5L, false), 5L);

        ResourceLocation otherSource = ResourceLocation.fromNamespaceAndPath("mcaconversations", "dialogue");
        mem.putOrConsolidate(new SocialMemoryRecord(
                UUID.randomUUID(), villager, Optional.of(playerA), Optional.empty(), Optional.empty(),
                5L, MemoryCategory.APOLOGY, MemoryTier.RECURRING, 0.7F, 0.5F,
                "socialexp:reconcile:1", SocialExpansionBridgeSavedData.MEMORY_SOURCE,
                "socialexp_reconciled", 1, true, Optional.empty(),
                2, MemoryArchetype.TURNING_POINT, VisibilityScope.PARTICIPANTS_ONLY,
                5L, Optional.empty(), Optional.empty(), Optional.empty(), 0, 1.0F,
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), 0.7F));
        mem.putOrConsolidate(new SocialMemoryRecord(
                UUID.randomUUID(), villager, Optional.of(playerA), Optional.empty(), Optional.empty(),
                4L, MemoryCategory.MEANINGFUL_CONVERSATION, MemoryTier.LONG_TERM, 0.8F, 0.7F,
                "conversations:books", otherSource,
                "shared_books", 1, true, Optional.empty(),
                2, MemoryArchetype.TURNING_POINT, VisibilityScope.PARTICIPANTS_ONLY,
                4L, Optional.empty(), Optional.empty(), Optional.empty(), 0, 1.0F,
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), 0.8F));

        // Purge ONLY Player A <-> villager
        assertTrue(data.purgePair(playerA, villager, life, mem));

        // Player A's Social Expansion state, journal keys, and memories are wiped...
        assertTrue(data.peekPair(playerA, villager).isEmpty());
        DisclosedNpcNote cleanNote = life.note(playerA, villager).orElseThrow();
        assertEquals(List.of("mcaconversations.journal.heartstead.chat"), cleanNote.sharedMemoryKeys());
        assertEquals(List.of("mcaconversations.milestone.friend"), cleanNote.milestoneKeys());
        List<SocialMemoryRecord> remainingMem = mem.rawMemories(villager);
        assertEquals(1, remainingMem.size());
        assertEquals(otherSource, remainingMem.get(0).sourceMod());

        // ...while Player B's contact state stays completely untouched
        assertTrue(data.peekPair(playerB, villager).isPresent());
        assertTrue(data.peekPair(playerB, villager).get().knownContact);

        // Delayed reply arriving after forget does NOT re-register the contact
        SocialExpansionSnapshot forgottenSnap = snapshot(playerA, villager, false, false,
                Optional.of(UUID.randomUUID()), "phone", 0, false, 0L);
        SocialExpansionEventIngest.ingestContactSnapshotPure(data, playerA, villager, forgottenSnap);
        assertTrue(data.peekPair(playerA, villager).isEmpty());

        // Deceased contact also stays blocked until explicitly revived & re-added
        SocialExpansionSnapshot deceasedSnap = snapshot(playerA, villager, true, true,
                Optional.of(UUID.randomUUID()), "phone", 0, false, 0L);
        SocialExpansionEventIngest.ingestContactSnapshotPure(data, playerA, villager, deceasedSnap);
        assertTrue(data.peekPair(playerA, villager).isEmpty());

        // SavedData NBT round-trip preserves remaining player state
        CompoundTag saved = data.save(new CompoundTag(), null);
        SocialExpansionBridgeSavedData reloaded = SocialExpansionBridgeSavedData.load(saved);
        assertTrue(reloaded.peekPair(playerA, villager).isEmpty());
        assertTrue(reloaded.peekPair(playerB, villager).isPresent());
    }

    private static SocialExpansionSnapshot snapshot(
            UUID player,
            UUID villager,
            boolean hasContact,
            boolean deceased,
            Optional<UUID> completedMsgId,
            String channel,
            int tension,
            boolean hasReconcileMoment,
            long reconcileTime) {
        return new SocialExpansionSnapshot(
                1L, player, villager, true, hasContact, deceased,
                0, 0, channel, 20, 15, 0, 10, 1, 0, false,
                tension, false, false, false, 0L, 0L, 0L,
                "", "", "", completedMsgId.isPresent(), completedMsgId, channel, false,
                hasReconcileMoment, reconcileTime, false, false, hasReconcileMoment, false);
    }
}
