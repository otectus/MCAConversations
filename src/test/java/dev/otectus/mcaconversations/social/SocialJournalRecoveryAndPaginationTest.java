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

    @Test
    void j02PaginatesAllThreeCollectionsWithinRealByteBudgetAndCorrelatesRequests() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        UUID player = UUID.randomUUID();

        // 1. putInvitation and putLetter MUST bump journalRevision (J02).
        long rev0 = life.journalRevision(player);
        for (int i = 0; i < 80; i++) {
            InvitationState state = i >= 70 ? InvitationState.PENDING : InvitationState.COMPLETED;
            life.putInvitation(new InvitationRecord(
                    new UUID(20L, i + 1L), new UUID(30L, i + 1L), Set.of(player),
                    InvitationKind.DINNER, state,
                    ResourceLocation.fromNamespaceAndPath("mcaconversations", "dinner"),
                    Optional.empty(), Optional.of("港町桜🌟-" + "長い町名".repeat(12) + i), i,
                    Optional.empty(), Optional.empty(), false, Optional.of("note.key." + "x".repeat(40) + i), i + 5L));
        }
        long revAfterInvites = life.journalRevision(player);
        assertTrue(revAfterInvites >= rev0 + 80, "putInvitation must bump journalRevision");

        for (int i = 0; i < 80; i++) {
            boolean read = i < 70;
            life.putLetter(new dev.otectus.mcaconversations.social.correspondence.LetterRecord(
                    new UUID(40L, i + 1L), new UUID(50L, i + 1L),
                    "差出人🌟" + "手紙".repeat(15) + i, player,
                    dev.otectus.mcaconversations.social.correspondence.LetterKind.FRIENDLY_LETTER,
                    "subject.key." + i, "body.key." + i,
                    java.util.Map.of(),
                    Optional.of("村落名🌟-" + "日本語".repeat(12) + i),
                    Optional.empty(),
                    i, i, true, read, Optional.empty(), Optional.empty()));
        }
        long revAfterLetters = life.journalRevision(player);
        assertTrue(revAfterLetters >= revAfterInvites + 80, "putLetter must bump journalRevision");

        // Add notes including one single oversized note with 16 max-length emoji tags across all 4 lists!
        List<String> maxTags = new ArrayList<>();
        for (int t = 0; t < 16; t++) {
            maxTags.add("🌟".repeat(60) + t);
        }
        UUID giantNpc = new UUID(99L, 1L);
        life.putNote(player, new DisclosedNpcNote(
                giantNpc, "巨人🌟".repeat(20), "smith", Optional.of("首都🌟".repeat(20)),
                Set.copyOf(maxTags), Optional.of("野望🌟".repeat(20)), Set.copyOf(maxTags),
                "spouse", maxTags, maxTags, 1L, 999L, false), 999L);
        for (int i = 0; i < 60; i++) {
            SocialJournalService.recordDisclosurePure(
                    life, player, new UUID(60L, i + 1L),
                    "住民🌟-" + "名前".repeat(10) + i, "farmer", Optional.of("里🌟-" + i),
                    Optional.of("gardening"), Optional.of("ambition"), Optional.empty(),
                    Optional.of("mem." + i), Optional.of("ms." + i), "friend", i);
        }

        // Verify ALL THREE collections paginate cleanly, total wire bytes NEVER exceed 24,576, and every entry is reachable.
        SocialJournalSyncS2CPacket first = SocialJournalService.buildSyncPacketPure(life, player, 42L, 0, 0, 0);
        assertEquals(42L, first.requestId());
        assertTrue(first.pageCount() >= 2, "Heavy notes must paginate");
        assertTrue(first.invitesPageCount() >= 2, "80 invitations must paginate instead of silently truncating at 64");
        assertTrue(first.lettersPageCount() >= 2, "80 letters must paginate instead of silently truncating at 64");

        int totalInvitesSeen = 0;
        for (int ip = 0; ip < first.invitesPageCount(); ip++) {
            SocialJournalSyncS2CPacket pkt = SocialJournalService.buildSyncPacketPure(life, player, 42L, 0, ip, 0);
            int wireBytes = SocialJournalSyncS2CPacket.measureEncodedBytes(pkt);
            assertTrue(wireBytes <= SocialJournalSyncS2CPacket.MAX_ENCODED_BYTES,
                    "Invites page " + ip + " exceeded 24,576 wire bytes: " + wireBytes);
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            SocialJournalSyncS2CPacket.encode(buf, pkt);
            SocialJournalSyncS2CPacket decoded = SocialJournalSyncS2CPacket.decode(buf);
            buf.release();
            assertEquals(ip, decoded.invitesPageIndex());
            assertEquals(first.invitesPageCount(), decoded.invitesPageCount());
            totalInvitesSeen += decoded.invitations().size();
        }
        assertEquals(80, totalInvitesSeen, "All 80 invitations must be reachable across pages");

        int totalLettersSeen = 0;
        for (int lp = 0; lp < first.lettersPageCount(); lp++) {
            SocialJournalSyncS2CPacket pkt = SocialJournalService.buildSyncPacketPure(life, player, 42L, 0, 0, lp);
            int wireBytes = SocialJournalSyncS2CPacket.measureEncodedBytes(pkt);
            assertTrue(wireBytes <= SocialJournalSyncS2CPacket.MAX_ENCODED_BYTES,
                    "Letters page " + lp + " exceeded 24,576 wire bytes: " + wireBytes);
            totalLettersSeen += pkt.letters().size();
        }
        assertEquals(80, totalLettersSeen, "All 80 letters must be reachable across pages");

        int totalNotesSeen = 0;
        boolean sawGiant = false;
        for (int np = 0; np < first.pageCount(); np++) {
            SocialJournalSyncS2CPacket pkt = SocialJournalService.buildSyncPacketPure(life, player, 42L, np, 0, 0);
            int wireBytes = SocialJournalSyncS2CPacket.measureEncodedBytes(pkt);
            assertTrue(wireBytes <= SocialJournalSyncS2CPacket.MAX_ENCODED_BYTES,
                    "Notes page " + np + " exceeded 24,576 wire bytes: " + wireBytes);
            for (var n : pkt.notes()) {
                if (giantNpc.equals(n.villagerId())) {
                    sawGiant = true;
                    assertEquals("spouse", n.relationshipLabelKey(),
                            "Oversize trimming must never corrupt villagerId or relationshipLabelKey");
                }
            }
            totalNotesSeen += pkt.notes().size();
        }
        assertTrue(sawGiant, "Oversized individual note must remain present and valid");
        assertEquals(61, totalNotesSeen, "Oversized entry must not drop the rest of the player's contacts");

        // 2. Request-sync argument formatting & parsing (including legacy page=N).
        String formatted = dev.otectus.mcaconversations.network.SocialJournalActionC2SPacket
                .formatSyncArgument(99L, 2, 1, 3);
        var parsed = dev.otectus.mcaconversations.network.SocialJournalActionC2SPacket.parseSyncRequest(formatted);
        assertEquals(99L, parsed.requestId());
        assertEquals(2, parsed.notesPage());
        assertEquals(1, parsed.invitesPage());
        assertEquals(3, parsed.lettersPage());
        var legacyParsed = dev.otectus.mcaconversations.network.SocialJournalActionC2SPacket.parseSyncRequest("page=4");
        assertEquals(0L, legacyParsed.requestId());
        assertEquals(4, legacyParsed.notesPage());

        // 3. ClientSocialSink request correlation: rejects superseded requestId and conflicting unsolicited pushes.
        ClientSocialSink.clearAll();
        SocialJournalSyncS2CPacket cur = new SocialJournalSyncS2CPacket(
                10L, 1L, 0, 3, 0, 2, 0, 2, 10, 0, 0, 0, 0, 0, 1L, List.of(), List.of(), List.of());
        SocialJournalSyncS2CPacket superseded = new SocialJournalSyncS2CPacket(
                10L, 1L, 0, 3, 0, 2, 0, 2, 10, 0, 0, 0, 0, 0, 1L, List.of(), List.of(), List.of());
        SocialJournalSyncS2CPacket unsolicitedWrongPage = new SocialJournalSyncS2CPacket(
                11L, 0L, 0, 3, 0, 2, 0, 2, 10, 0, 0, 0, 0, 0, 1L, List.of(), List.of(), List.of());
        SocialJournalSyncS2CPacket matchingSolicited = new SocialJournalSyncS2CPacket(
                10L, 2L, 2, 3, 1, 2, 0, 2, 10, 0, 0, 0, 0, 0, 1L, List.of(), List.of(), List.of());

        assertFalse(ClientSocialSink.shouldAcceptSync(cur, superseded, true, 2L, 2, 1, 0),
                "Superseded requestId 1 must be rejected while awaiting requestId 2");
        assertFalse(ClientSocialSink.shouldAcceptSync(cur, unsolicitedWrongPage, true, 2L, 2, 1, 0),
                "Conflicting unsolicited page-0 push must not clobber pending page switch");
        assertTrue(ClientSocialSink.shouldAcceptSync(cur, matchingSolicited, true, 2L, 2, 1, 0));

        // 4. Decoder accepts aligned MAX_PAGES (256) cleanly.
        SocialJournalSyncS2CPacket highPage = new SocialJournalSyncS2CPacket(
                1L, 1L, 200, 256, 100, 200, 50, 150, 0, 0, 0, 0, 0, 0, 0L, List.of(), List.of(), List.of());
        FriendlyByteBuf highBuf = new FriendlyByteBuf(Unpooled.buffer());
        SocialJournalSyncS2CPacket.encode(highBuf, highPage);
        SocialJournalSyncS2CPacket decodedHigh = SocialJournalSyncS2CPacket.decode(highBuf);
        highBuf.release();
        assertEquals(200, decodedHigh.pageIndex());
        assertEquals(256, decodedHigh.pageCount());
        assertEquals(100, decodedHigh.invitesPageIndex());
        assertEquals(50, decodedHigh.lettersPageIndex());
    }

    @Test
    void protocol13PersistsRevisionsHandlesNullNbtFiltersAndRepaginatesContiguously() {
        SocialLifeSavedData fromNull = SocialLifeSavedData.load(null);
        assertEquals(0, fromNull.journalForPlayer(UUID.randomUUID()).size());
        assertTrue(SocialLifeSavedData.CURRENT_JOURNAL_RECOVERY_VERSION >= 2);

        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        UUID player = UUID.randomUUID();
        UUID alice = new UUID(100L, 1L);
        UUID bob = new UUID(100L, 2L);
        UUID carol = new UUID(100L, 3L);

        SocialJournalService.recordDisclosurePure(
                life, player, alice, "Alice", "farmer", Optional.of("Oakvale"),
                Optional.of("baking"), Optional.empty(), Optional.empty(),
                Optional.of("mem.prefix.1"), Optional.of("ms.prefix.1"), "friend", 10L);
        SocialJournalService.recordDisclosurePure(
                life, player, bob, "Bob", "smith", Optional.of("Ironridge"),
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), "spouse", 5L);
        SocialJournalService.recordDisclosurePure(
                life, player, carol, "Carol", "cleric", Optional.of("Oakvale"),
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), "acquaintance", 2L);
        life.onVillagerRemoved(carol);

        long revBeforeReload = life.journalRevision(player);
        assertTrue(revBeforeReload > 0L);

        SocialLifeSavedData reloaded = SocialLifeSavedData.load(life.save(new CompoundTag()));
        assertEquals(revBeforeReload, reloaded.journalRevision(player));

        boolean stripped = reloaded.stripNoteKeysByPrefix(player, alice, "mem.prefix.", "ms.prefix.");
        assertTrue(stripped);
        assertTrue(reloaded.journalRevision(player) > revBeforeReload);
        assertTrue(reloaded.note(player, alice).orElseThrow().sharedMemoryKeys().isEmpty());
        assertTrue(reloaded.note(player, alice).orElseThrow().milestoneKeys().isEmpty());

        reloaded.reconcilePlayerDeceasedFlags(player, id -> false);
        assertFalse(reloaded.note(player, carol).orElseThrow().deceased());
        reloaded.reconcilePlayerDeceasedFlags(player, id -> id.equals(carol));
        assertTrue(reloaded.note(player, carol).orElseThrow().deceased());

        var friendsOnly = SocialJournalService.buildSyncPacketPure(
                reloaded, player, 1L, 0, 0, 0, "",
                SocialJournalService.FILTER_FRIENDS, SocialJournalService.SORT_NAME,
                SocialJournalService.NotePresentation::passthrough,
                l -> new LetterSenders.Presentation(true, l.senderName(), l.subjectKey(), l.bodyKey(), l.settlementName().orElse("")),
                inv -> Optional.of(inv.settlementName().orElse("")),
                id -> "");
        assertEquals(1, friendsOnly.notes().size());
        assertEquals("Alice", friendsOnly.notes().get(0).displayName());

        var familyOnly = SocialJournalService.buildSyncPacketPure(
                reloaded, player, 2L, 0, 0, 0, "",
                SocialJournalService.FILTER_FAMILY, SocialJournalService.SORT_NAME,
                SocialJournalService.NotePresentation::passthrough,
                l -> new LetterSenders.Presentation(true, l.senderName(), l.subjectKey(), l.bodyKey(), l.settlementName().orElse("")),
                inv -> Optional.of(inv.settlementName().orElse("")),
                id -> "");
        assertEquals(1, familyOnly.notes().size());
        assertEquals("Bob", familyOnly.notes().get(0).displayName());

        var memoryOnly = SocialJournalService.buildSyncPacketPure(
                reloaded, player, 3L, 0, 0, 0, "",
                SocialJournalService.FILTER_IN_MEMORY, SocialJournalService.SORT_NAME,
                SocialJournalService.NotePresentation::passthrough,
                l -> new LetterSenders.Presentation(true, l.senderName(), l.subjectKey(), l.bodyKey(), l.settlementName().orElse("")),
                inv -> Optional.of(inv.settlementName().orElse("")),
                id -> "");
        assertEquals(1, memoryOnly.notes().size());
        assertEquals("Carol", memoryOnly.notes().get(0).displayName());

        var searchOakvale = SocialJournalService.buildSyncPacketPure(
                reloaded, player, 4L, 0, 0, 0, "oakvale",
                SocialJournalService.FILTER_ALL, SocialJournalService.SORT_NAME,
                SocialJournalService.NotePresentation::passthrough,
                l -> new LetterSenders.Presentation(true, l.senderName(), l.subjectKey(), l.bodyKey(), l.settlementName().orElse("")),
                inv -> Optional.of(inv.settlementName().orElse("")),
                id -> "");
        assertEquals(List.of("Alice", "Carol"),
                searchOakvale.notes().stream().map(SocialJournalSyncS2CPacket.NoteEntry::displayName).toList());

        String arg = dev.otectus.mcaconversations.network.SocialJournalActionC2SPacket
                .formatSyncArgument(77L, 1, 2, 3, "oak vale", SocialJournalService.FILTER_FRIENDS, SocialJournalService.SORT_NAME);
        var parsed = dev.otectus.mcaconversations.network.SocialJournalActionC2SPacket.parseSyncRequest(arg);
        assertEquals(77L, parsed.requestId());
        assertEquals(1, parsed.notesPage());
        assertEquals(2, parsed.invitesPage());
        assertEquals(3, parsed.lettersPage());
        assertEquals("oak vale", parsed.searchQuery());
        assertEquals(SocialJournalService.FILTER_FRIENDS, parsed.filterMode());
        assertEquals(SocialJournalService.SORT_NAME, parsed.sortMode());
    }

    @Test
    void reconcilesArchivedDeceasedFlagsAtRecoveryV2AndScopesRevivedAffectedPlayers() {
        // MC-007: spill player0 (already at recovery v2, empty pending refs) into archived storage.
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        UUID player0 = new UUID(0L, 1000L);
        UUID villagerV = new UUID(1L, 1000L);
        SocialJournalService.recordDisclosurePure(
                life, player0, villagerV, "Hannah", "farmer", Optional.of("Riverhold"),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                "friend", 1L);
        life.setJournalRecoveryVersion(player0, SocialLifeSavedData.CURRENT_JOURNAL_RECOVERY_VERSION);

        for (int p = 1; p <= SocialLifeSavedData.MAX_PLAYERS_JOURNAL + 2; p++) {
            UUID pid = new UUID(0L, 2000L + p);
            UUID nid = new UUID(1L, 2000L + p);
            SocialJournalService.recordDisclosurePure(
                    life, pid, nid, "Other" + p, "smith", Optional.empty(),
                    Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                    "acquaintance", p);
        }
        assertTrue(life.isPlayerArchived(player0), "player0 should be archived after 256-player overflow");

        // Reconcile archived deceased flags BEFORE hot restore clears archived status.
        int updated = SocialJournalService.reconcileArchivedDeceasedIfNeededPure(
                life, player0, id -> villagerV.equals(id));
        assertEquals(1, updated);
        assertFalse(life.isPlayerArchived(player0));
        assertTrue(life.note(player0, villagerV).orElseThrow().deceased(),
                "Archived recovery-v2 player must reflect deceased status on return");

        // MC-011: onVillagerRevivedAffected returns ONLY players whose deceased flag actually flipped.
        UUID unaffectedPlayer = new UUID(0L, 2001L);
        assertEquals(Set.of(player0), life.onVillagerRevivedAffected(villagerV));
        assertFalse(life.note(player0, villagerV).orElseThrow().deceased());
        assertEquals(Set.of(), life.onVillagerRevivedAffected(villagerV),
                "Second load of already-alive villager must affect zero players");
        assertFalse(life.onVillagerRevivedAffected(villagerV).contains(unaffectedPlayer));
    }

    @Test
    void upgradeCoalescesMobCompatProxyAndCanonicalIdsAndDistinguishesDisabledJournalFromNoContacts() {
        // 1. MobCompat visible mob UUID and hidden proxy villager UUID resolving to the same canonical character
        //    must merge into ONE journal contact during 2.0.2/2.0.3 -> 2.1.4 save reconciliation.
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        ConversationHistoryStore store = new ConversationHistoryStore();
        UUID player = UUID.randomUUID();
        UUID visibleMobUuid = UUID.randomUUID();
        UUID proxyVillagerUuid = UUID.randomUUID();
        UUID canonicalCharacterUuid = visibleMobUuid;

        store.getOrCreate(visibleMobUuid).pair(player).touch(2L);
        store.getOrCreate(proxyVillagerUuid).pair(player).touch(6L);

        int created = SocialJournalService.reconcileFromHistoryStorePure(life, store, player, 10L, id -> {
            if (id.equals(visibleMobUuid) || id.equals(proxyVillagerUuid)) {
                return new SocialJournalService.RecoveryMetadata(
                        canonicalCharacterUuid, "Kira", "guard", Optional.of("Ironwatch"),
                        "friend", true, false);
            }
            return null;
        });
        assertEquals(1, created, "MobCompat visible mob and hidden proxy villager must not create duplicate notes");
        assertEquals(1, life.journalForPlayer(player).size());
        DisclosedNpcNote merged = life.note(player, canonicalCharacterUuid).orElseThrow();
        assertEquals(2L, merged.firstMetDay(), "earliest firstMetDay must be preserved across merged proxy history");
        assertEquals(6L, merged.lastSpokenDay(), "latest lastSpokenDay must be preserved across merged proxy history");

        // 2. SocialJournalScreen empty-state resolver never pretends player has met no one when disabled/unavailable.
        assertEquals("mcaconversations.journal.disabled_server",
                dev.otectus.mcaconversations.client.journal.SocialJournalScreen.resolveEmptyMessageKey(
                        0, false, true, true, false, false, false));
        assertEquals("mcaconversations.journal.disabled_client",
                dev.otectus.mcaconversations.client.journal.SocialJournalScreen.resolveEmptyMessageKey(
                        0, true, false, true, false, false, false));
        assertEquals("mcaconversations.journal.unavailable",
                dev.otectus.mcaconversations.client.journal.SocialJournalScreen.resolveEmptyMessageKey(
                        0, true, true, false, true, true, false));
        assertEquals("mcaconversations.journal.no_people",
                dev.otectus.mcaconversations.client.journal.SocialJournalScreen.resolveEmptyMessageKey(
                        0, true, true, true, false, false, false));
        assertEquals("mcaconversations.journal.no_matches",
                dev.otectus.mcaconversations.client.journal.SocialJournalScreen.resolveEmptyMessageKey(
                        0, true, true, true, false, false, true));
    }
}
