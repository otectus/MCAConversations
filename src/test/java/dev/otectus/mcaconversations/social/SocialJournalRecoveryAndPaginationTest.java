package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.client.ClientSocialSink;
import dev.otectus.mcaconversations.history.ConversationHistoryStore;
import dev.otectus.mcaconversations.network.SocialJournalSyncS2CPacket;
import dev.otectus.mcaconversations.social.correspondence.LetterSenders;
import dev.otectus.mcaconversations.social.invitation.InvitationKind;
import dev.otectus.mcaconversations.social.invitation.InvitationRecord;
import dev.otectus.mcaconversations.social.invitation.InvitationState;
import dev.otectus.mcaconversations.social.journal.DisclosedNpcNote;
import dev.otectus.mcaconversations.social.journal.SocialJournalService;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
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

/**
 * Regression suite for MCA: Conversations 2.0.4 P0·J and P1·R:
 * day-0 preservation, UNKNOWN_DAY non-spoken updates, relationship non-downgrade, existing-save
 * reconciliation, pruned-note suppression, AudienceNames projection masking, post-filter totals,
 * 0/1/127/128/129/255/256/257 note boundaries, 257th-player overflow durability, deterministic
 * ordering across restarts, UTF-8 byte-bounded pagination & codec round-trips, and monotonic client
 * revision acceptance.
 */
class SocialJournalRecoveryAndPaginationTest {

    @Test
    void preservesDayZeroAndUnknownDayAndNeverDowngradesRelationshipToStranger() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        UUID player = UUID.randomUUID();
        UUID npc = UUID.randomUUID();

        // Day 0 spoken exchange must preserve firstMetDay == 0 and lastSpokenDay == 0.
        DisclosedNpcNote day0 = SocialJournalService.recordDisclosurePure(
                life, player, npc, "Mina", "farmer", Optional.of("Greenfield"),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                "engaged", 0L, true, 0L, 0L, false);
        assertEquals(0L, day0.firstMetDay());
        assertEquals(0L, day0.lastSpokenDay());
        assertEquals("engaged", day0.relationshipLabelKey());

        // Non-spoken accepted gift on day 5 must NOT overwrite lastSpokenDay and must NOT downgrade "engaged" to "stranger".
        DisclosedNpcNote afterGift = SocialJournalService.recordDisclosurePure(
                life, player, npc, "Mina", "villager", Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                "", 5L, false, 5L, DisclosedNpcNote.UNKNOWN_DAY, false);
        assertEquals(0L, afterGift.firstMetDay(), "day 0 must survive subsequent updates");
        assertEquals(0L, afterGift.lastSpokenDay(), "non-spoken gift must not fabricate lastSpokenDay=5");
        assertEquals("engaged", afterGift.relationshipLabelKey(), "missing/blank label must never downgrade engaged");
        assertEquals("farmer", afterGift.knownProfession(), "generic villager must not erase known profession");

        // Survives NBT save/load intact including day 0 and UNKNOWN_DAY.
        UUID giftOnlyNpc = UUID.randomUUID();
        SocialJournalService.recordDisclosurePure(
                life, player, giftOnlyNpc, "Toby", "smith", Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                "acquaintance", 4L, false, 4L, DisclosedNpcNote.UNKNOWN_DAY, false);

        SocialLifeSavedData reloaded = SocialLifeSavedData.load(life.save(new CompoundTag()));
        assertEquals(0L, reloaded.note(player, npc).orElseThrow().firstMetDay());
        assertEquals(DisclosedNpcNote.UNKNOWN_DAY, reloaded.note(player, giftOnlyNpc).orElseThrow().lastSpokenDay());

        // Deceased mark clears cleanly on verified revival.
        reloaded.onVillagerRemoved(npc);
        assertTrue(reloaded.note(player, npc).orElseThrow().deceased());
        reloaded.onVillagerRevived(npc);
        assertFalse(reloaded.note(player, npc).orElseThrow().deceased());
    }

    @Test
    void reconcilesExistingSaveHistoryIdempotentlyAndRespectsPrunedAndUnloadedRefs() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        ConversationHistoryStore store = new ConversationHistoryStore();
        UUID player = UUID.randomUUID();
        UUID spokenNpc = UUID.randomUUID();
        UUID unloadedNpc = UUID.randomUUID();
        UUID emptyPairNpc = UUID.randomUUID();
        UUID prunedNpc = UUID.randomUUID();

        // spokenNpc has real day-0 contact
        store.getOrCreate(spokenNpc).pair(player).touch(0L);
        // unloadedNpc has real contact but no authoritative name available yet
        store.getOrCreate(unloadedNpc).pair(player).touch(3L);
        // emptyPairNpc has only a bare PairHistory with zero contact evidence
        store.getOrCreate(emptyPairNpc).pair(player);
        // prunedNpc has real contact, but player's journal previously pruned it
        store.getOrCreate(prunedNpc).pair(player).touch(2L);
        life.markNotePruned(player, prunedNpc);

        java.util.function.Function<UUID, SocialJournalService.RecoveryMetadata> resolver = id -> {
            if (id.equals(spokenNpc)) {
                return new SocialJournalService.RecoveryMetadata(
                        spokenNpc, "Elena", "librarian", Optional.of("Oakvale"), "engaged", true, false);
            }
            if (id.equals(unloadedNpc)) {
                return new SocialJournalService.RecoveryMetadata(
                        unloadedNpc, "", "villager", Optional.empty(), "acquaintance", false, false);
            }
            return new SocialJournalService.RecoveryMetadata(
                    id, "Ghost", "villager", Optional.empty(), "acquaintance", true, false);
        };
        int firstPass = SocialJournalService.reconcileFromHistoryStorePure(life, store, player, 10L, resolver);
        assertEquals(1, firstPass, "Only spokenNpc with authoritative name should be created");
        assertTrue(life.note(player, spokenNpc).isPresent());
        assertEquals(0L, life.note(player, spokenNpc).orElseThrow().firstMetDay());
        assertEquals("engaged", life.note(player, spokenNpc).orElseThrow().relationshipLabelKey());
        assertTrue(life.note(player, emptyPairNpc).isEmpty(), "Bare empty PairHistory must be ignored");
        assertTrue(life.note(player, prunedNpc).isEmpty(), "Previously pruned note must not resurrect");
        assertTrue(life.note(player, unloadedNpc).isEmpty(), "Unloaded NPC without name must not get fake Villager row");
        assertTrue(life.pendingRecoveryRefs(player).contains(unloadedNpc), "Unloaded NPC must be queued for lazy retry");

        // Second pass with same unresolved unloadedNpc is completely idempotent (0 newly recovered).
        int secondPass = SocialJournalService.reconcileFromHistoryStorePure(life, store, player, 10L, resolver);
        assertEquals(0, secondPass);
    }

    @Test
    void masksAudienceNamesOnProjectionAndComputesPostFilterInvitationTotals() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        UUID player = UUID.randomUUID();
        UUID npc = UUID.randomUUID();
        UUID blockedIssuer = UUID.randomUUID();
        UUID allowedIssuer = UUID.randomUUID();

        SocialJournalService.recordDisclosurePure(
                life, player, npc, "SecretName", "baker", Optional.of("SecretTown"),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                "friend", 3L);

        // Two open invitations: one from blocked issuer, one from allowed issuer
        InvitationRecord blockedInv = new InvitationRecord(
                UUID.randomUUID(), blockedIssuer, Set.of(player),
                InvitationKind.DINNER, InvitationState.PENDING,
                ResourceLocation.fromNamespaceAndPath("mcaconversations", "dinner"),
                Optional.empty(), Optional.of("SecretTown"), 3L,
                Optional.empty(), Optional.empty(), false, Optional.of("note.a"), 8L);
        InvitationRecord allowedInv = new InvitationRecord(
                UUID.randomUUID(), allowedIssuer, Set.of(player),
                InvitationKind.WALK, InvitationState.PENDING,
                ResourceLocation.fromNamespaceAndPath("mcaconversations", "walk"),
                Optional.empty(), Optional.of("Oakvale"), 3L,
                Optional.empty(), Optional.empty(), false, Optional.of("note.b"), 8L);
        life.putInvitation(blockedInv);
        life.putInvitation(allowedInv);

        SocialJournalSyncS2CPacket packet = SocialJournalService.buildSyncPacketPure(
                life, player, 0,
                note -> new SocialJournalService.NotePresentation(true, LetterSenders.NEUTRAL_KEY, ""),
                letter -> new LetterSenders.Presentation(true, LetterSenders.NEUTRAL_KEY,
                        letter.subjectKey(), letter.bodyKey(), ""),
                inv -> inv.issuerVillagerId().equals(blockedIssuer)
                        ? Optional.empty()
                        : Optional.of(inv.settlementName().orElse("")));

        assertEquals(1, packet.notes().size());
        assertEquals(LetterSenders.NEUTRAL_KEY, packet.notes().get(0).displayName(),
                "AudienceNames projection must mask note displayName");
        assertEquals("", packet.notes().get(0).settlementName());
        assertEquals(1, packet.invitations().size(), "Blocked issuer invitation must be excluded");
        assertEquals(1, packet.pendingInvitations(), "pendingInvitations must be computed post-filter");
    }

    @Test
    void handlesNoteBoundariesOverflow257PlayersDeterministicOrderAndUtf8ByteBoundedPagination() {
        // 1. 257th player durability across save/load (archive preserves earlier players instead of destroying them)
        SocialLifeSavedData multi = SocialLifeSavedData.createEmptyForTest();
        UUID firstPlayer = new UUID(0L, 1L);
        UUID firstNpc = new UUID(1L, 1L);
        SocialJournalService.recordDisclosurePure(
                multi, firstPlayer, firstNpc, "Pioneer", "guard", Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                "friend", 1L);
        for (int p = 2; p <= SocialLifeSavedData.MAX_PLAYERS_JOURNAL + 1; p++) {
            UUID pid = new UUID(0L, p);
            UUID nid = new UUID(1L, p);
            SocialJournalService.recordDisclosurePure(
                    multi, pid, nid, "Npc" + p, "farmer", Optional.empty(),
                    Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                    "acquaintance", p);
        }
        // Save & reload — firstPlayer must still exist via offline archive fallback!
        SocialLifeSavedData reloadedMulti = SocialLifeSavedData.load(multi.save(new CompoundTag()));
        assertTrue(reloadedMulti.note(firstPlayer, firstNpc).isPresent(),
                "Player #1 must survive 257th player creation via overflow archive");
        assertEquals("Pioneer", reloadedMulti.note(firstPlayer, firstNpc).orElseThrow().displayName());

        // 2. Boundary note counts: 0, 1, 127, 128, 129, 255, 256, 257 + UTF-8 surrogate-pair safety + packet round-trip
        SocialLifeSavedData big = SocialLifeSavedData.createEmptyForTest();
        UUID player = UUID.randomUUID();
        assertEquals(0, SocialJournalService.buildSyncPacketPure(big, player, 0).knownCount());

        int[] checkpoints = {1, 127, 128, 129, 255, 256, 257};
        int added = 0;
        for (int target : checkpoints) {
            while (added < target) {
                added++;
                UUID npcId = new UUID(10L, added);
                // Mix multilingual UTF-8 & surrogate pairs (emoji) to stress byte-bounded pagination & clampStr
                String name = "Villager-" + added + "-🌟-çãõ";
                SocialJournalService.recordDisclosurePure(
                        big, player, npcId, name, "merchant", Optional.of("Aldeia-São-João-" + added),
                        Optional.of("music"), Optional.of("ambition.travel"), Optional.empty(),
                        Optional.of("mem.key." + added), Optional.of("ms.key." + added),
                        "friend", added % 50L);
            }
            SocialJournalSyncS2CPacket page0 = SocialJournalService.buildSyncPacketPure(big, player, 0);
            int expectedTotal = Math.min(target, SocialLifeSavedData.MAX_NOTES_PER_PLAYER);
            assertEquals(expectedTotal, page0.knownCount(), "checkpoint=" + target);
            assertTrue(page0.pageCount() >= 1);

            // Verify every page encodes & decodes cleanly through FriendlyByteBuf under byte cap without surrogate corruption!
            int summedNotes = 0;
            for (int pg = 0; pg < page0.pageCount(); pg++) {
                SocialJournalSyncS2CPacket pkt = SocialJournalService.buildSyncPacketPure(big, player, pg);
                assertEquals(pg, pkt.pageIndex());
                FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
                SocialJournalSyncS2CPacket.encode(buf, pkt);
                assertTrue(buf.readableBytes() <= SocialJournalSyncS2CPacket.MAX_ENCODED_BYTES,
                        "Packet exceeded byte cap at checkpoint=" + target + " page=" + pg + ": " + buf.readableBytes());
                SocialJournalSyncS2CPacket decoded = SocialJournalSyncS2CPacket.decode(buf);
                assertEquals(pkt.syncRevision(), decoded.syncRevision());
                assertEquals(pkt.pageIndex(), decoded.pageIndex());
                assertEquals(pkt.pageCount(), decoded.pageCount());
                assertEquals(pkt.notes().size(), decoded.notes().size());
                summedNotes += decoded.notes().size();
            }
            assertEquals(expectedTotal, summedNotes, "All pages combined must cover every note at checkpoint=" + target);
        }

        // 3. Deterministic order across two consecutive save/load restarts
        List<UUID> orderBefore = SocialJournalService.buildSyncPacketPure(big, player, 0)
                .notes().stream().map(SocialJournalSyncS2CPacket.NoteEntry::villagerId).toList();
        SocialLifeSavedData r1 = SocialLifeSavedData.load(big.save(new CompoundTag()));
        SocialLifeSavedData r2 = SocialLifeSavedData.load(r1.save(new CompoundTag()));
        List<UUID> orderAfter = SocialJournalService.buildSyncPacketPure(r2, player, 0)
                .notes().stream().map(SocialJournalSyncS2CPacket.NoteEntry::villagerId).toList();
        assertEquals(orderBefore, orderAfter, "Journal note order must remain deterministic across restarts");
    }

    @Test
    void clientSinkRejectsStrictlyOlderSyncRevisionsAndAcceptsPageSwitchesAtSameRevision() {
        SocialJournalSyncS2CPacket rev5Page0 = new SocialJournalSyncS2CPacket(
                5L, 0, 2, 10, 2, 0, 0, 0, 0, 1L, List.of(), List.of(), List.of());
        SocialJournalSyncS2CPacket rev5Page1 = new SocialJournalSyncS2CPacket(
                5L, 1, 2, 10, 2, 0, 0, 0, 0, 1L, List.of(), List.of(), List.of());
        SocialJournalSyncS2CPacket rev4Stale = new SocialJournalSyncS2CPacket(
                4L, 0, 2, 10, 2, 0, 0, 0, 0, 1L, List.of(), List.of(), List.of());
        SocialJournalSyncS2CPacket rev6Newer = new SocialJournalSyncS2CPacket(
                6L, 0, 2, 11, 2, 0, 0, 0, 0, 2L, List.of(), List.of(), List.of());

        assertTrue(ClientSocialSink.shouldAcceptSync(null, rev5Page0));
        assertTrue(ClientSocialSink.shouldAcceptSync(rev5Page0, rev5Page1), "Same revision page switch must be accepted");
        assertFalse(ClientSocialSink.shouldAcceptSync(rev5Page0, rev4Stale), "Strictly older revision must be rejected");
        assertTrue(ClientSocialSink.shouldAcceptSync(rev5Page0, rev6Newer), "Newer revision must be accepted");
    }
}
