package dev.otectus.mcaconversations.social.correspondence;

import dev.otectus.mcaconversations.api.v1.spi.CorrespondenceDeliveryAdapter;
import dev.otectus.mcaconversations.compat.policy.CorrespondencePolicy;
import dev.otectus.mcaconversations.compat.policy.CorrespondencePolicy.Decision;
import dev.otectus.mcaconversations.compat.policy.CorrespondencePolicy.Reason;
import dev.otectus.mcaconversations.compat.policy.CorrespondencePolicy.Verdict;
import dev.otectus.mcaconversations.network.SocialJournalSyncS2CPacket;
import dev.otectus.mcaconversations.social.invitation.InvitationKind;
import dev.otectus.mcaconversations.social.invitation.InvitationManager;
import dev.otectus.mcaconversations.social.invitation.InvitationState;
import dev.otectus.mcaconversations.social.journal.SocialJournalService;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipRecord;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Letters and invitations from villagers that may not be loaded: every state change asks the one
 * shared decision for the actual recipient, deferral is free and idempotent, and saved letters are kept
 * while what is sent about them is redacted.
 */
class UnloadedCorrespondenceTest {

    private static final Decision ALLOW = new Decision(Verdict.ALLOW, Reason.READY);
    private static final Decision BLOCK = new Decision(Verdict.BLOCK, Reason.PERSONA);
    private static final Decision DEFER = new Decision(Verdict.DEFER, Reason.REGISTRY_UNKNOWN);

    /** A carrier mod that counts what it is handed. */
    private static final class Carrier implements CorrespondenceDeliveryAdapter {
        final List<UUID> dispatched = new ArrayList<>();
        final List<String> subjects = new ArrayList<>();

        @Override
        public ResourceLocation id() {
            return ResourceLocation.tryBuild("test", "carrier");
        }

        @Override
        public DeliveryReceipt dispatchLetter(ServerLevel level, UUID sender, UUID recipient, String kind,
                                              Component subject, Optional<BlockPos> origin) {
            dispatched.add(sender);
            subjects.add(subject.getContents().toString());
            return new DeliveryReceipt(true, Optional.of("parcel-" + dispatched.size()), 600L);
        }
    }

    private static Optional<LetterRecord> queue(SocialLifeSavedData life, CorrespondencePolicy.Gate gate,
                                                Carrier carrier, UUID sender, UUID recipient, String name,
                                                long day, long tick) {
        return CorrespondenceManager.queuePure(life, gate, List.of(carrier), null, sender, name, recipient,
                LetterKind.FRIENDLY_LETTER, "mcaconversations.letter.subject.friendly_letter",
                "mcaconversations.letter.body.friendly_letter", Map.of("absence_days", "6"),
                Optional.of("Reedwater"), Optional.empty(), day, tick);
    }

    @Test
    @DisplayName("an ordinary eligible unloaded friend still writes, a carrier delivers, and the letter arrives once")
    void ordinaryFriendStillWrites() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        Carrier carrier = new Carrier();
        UUID friend = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        LetterRecord letter = queue(life, (s, r) -> ALLOW, carrier, friend, player, "Ivo", 5L, 1000L).orElseThrow();
        assertEquals(List.of(friend), carrier.dispatched);
        assertEquals(Optional.of("parcel-1"), letter.trackingId());
        assertEquals(1600L, letter.deliverAtTick());
        assertEquals(0, CorrespondenceManager.tickDeliveriesPure(life, 1599L, 5L, (s, r) -> ALLOW));
        assertEquals(1, CorrespondenceManager.tickDeliveriesPure(life, 1600L, 5L, (s, r) -> ALLOW));
        assertEquals(0, CorrespondenceManager.tickDeliveriesPure(life, 1700L, 5L, (s, r) -> ALLOW));
        assertTrue(life.letter(letter.letterId()).orElseThrow().delivered());
    }

    @Test
    @DisplayName("a refused or deferred letter reaches no carrier, stores nothing and spends no daily slot")
    void refusedLetterIsFree() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        Carrier carrier = new Carrier();
        UUID sender = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        for (int retry = 0; retry < 5; retry++) {
            Decision answer = retry % 2 == 0 ? DEFER : BLOCK;
            assertTrue(queue(life, (s, r) -> answer, carrier, sender, player, "Nell",
                    5L, 1000L + retry).isEmpty());
        }
        assertTrue(carrier.dispatched.isEmpty());
        assertEquals(0, life.allLetters().size());
        assertEquals(0, life.lettersSentToPlayerOnDay(player, 5L));
        // The two slots are still there for a sender that may write.
        assertTrue(queue(life, (s, r) -> ALLOW, carrier, UUID.randomUUID(), player, "Bram", 5L, 2000L).isPresent());
        assertTrue(queue(life, (s, r) -> ALLOW, carrier, UUID.randomUUID(), player, "Bram", 5L, 2001L).isPresent());
        assertTrue(queue(life, (s, r) -> ALLOW, carrier, UUID.randomUUID(), player, "Bram", 5L, 2002L).isEmpty(),
                "the daily cap still holds");
        assertEquals(2, carrier.dispatched.size(), "a capped letter reaches no carrier either");
    }

    @Test
    @DisplayName("a carrier is told only this mod's subject key, never free text")
    void carrierGetsNoFreeText() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        Carrier carrier = new Carrier();
        CorrespondenceManager.queuePure(life, (s, r) -> ALLOW, List.of(carrier), null, UUID.randomUUID(), "Nell",
                UUID.randomUUID(), LetterKind.FRIENDLY_LETTER, "Greetings from Lady Ashgrove",
                "mcaconversations.letter.body.friendly_letter", Map.of(), Optional.empty(), Optional.empty(), 1L, 1L);
        assertEquals(1, carrier.subjects.size());
        assertTrue(carrier.subjects.get(0).contains(LetterSenders.WITHHELD_SUBJECT), carrier.subjects.get(0));
        assertFalse(carrier.subjects.get(0).contains("Ashgrove"));
    }

    @Test
    @DisplayName("Persona assignment during the delivery delay holds the letter, through repeated retries, without duplicates")
    void personaDuringDelay() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        Carrier carrier = new Carrier();
        UUID sender = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        LetterRecord letter = queue(life, (s, r) -> ALLOW, carrier, sender, player, "Ivo", 5L, 1000L).orElseThrow();
        AtomicReference<Decision> now = new AtomicReference<>(BLOCK);
        for (long tick = 1600L; tick < 1700L; tick += 20L) {
            assertEquals(0, CorrespondenceManager.tickDeliveriesPure(life, tick, 5L, (s, r) -> now.get()));
        }
        LetterRecord held = life.letter(letter.letterId()).orElseThrow();
        assertFalse(held.delivered());
        assertEquals(letter, held, "a held letter is not rewritten");
        assertEquals(1, life.allLetters().size());
        assertEquals(1, life.lettersSentToPlayerOnDay(player, 5L), "retries spend no new slot");
        // A lookup that fails, then recovers to an ordinary sender, delivers it exactly once.
        now.set(DEFER);
        assertEquals(0, CorrespondenceManager.tickDeliveriesPure(life, 1720L, 5L, (s, r) -> now.get()));
        now.set(ALLOW);
        assertEquals(1, CorrespondenceManager.tickDeliveriesPure(life, 1740L, 5L, (s, r) -> now.get()));
        assertEquals(0, CorrespondenceManager.tickDeliveriesPure(life, 1760L, 5L, (s, r) -> now.get()));
    }

    @Test
    @DisplayName("one sender, two recipients with different stories: each is decided for its own reader")
    void twoPlayersDifferentStories() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        Carrier carrier = new Carrier();
        UUID sender = UUID.randomUUID();
        UUID inStory = UUID.randomUUID();
        UUID ordinary = UUID.randomUUID();
        LetterRecord a = queue(life, (s, r) -> ALLOW, carrier, sender, inStory, "Ivo", 5L, 1000L).orElseThrow();
        LetterRecord b = queue(life, (s, r) -> ALLOW, carrier, sender, ordinary, "Ivo", 5L, 1000L).orElseThrow();
        CorrespondencePolicy.Gate gate = (s, r) -> r.equals(inStory)
                ? new Decision(Verdict.BLOCK, Reason.STORY) : ALLOW;
        assertEquals(1, CorrespondenceManager.tickDeliveriesPure(life, 2000L, 5L, gate));
        assertFalse(life.letter(a.letterId()).orElseThrow().delivered());
        assertTrue(life.letter(b.letterId()).orElseThrow().delivered());
        // A new letter to the player in the story is refused; the other still gets theirs.
        assertTrue(queue(life, gate, carrier, sender, inStory, "Ivo", 6L, 30000L).isEmpty());
        assertTrue(queue(life, gate, carrier, sender, ordinary, "Ivo", 6L, 30000L).isPresent());
    }

    @Test
    @DisplayName("an offline recipient's letter waits in transit and arrives after login")
    void offlineLogin() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        UUID sender = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        LetterRecord letter = queue(life, (s, r) -> ALLOW, new Carrier(), sender, player, "Ivo", 5L, 0L).orElseThrow();
        AtomicReference<Boolean> online = new AtomicReference<>(false);
        CorrespondencePolicy.Gate gate = (s, r) -> online.get() ? ALLOW
                : new Decision(Verdict.DEFER, Reason.RECIPIENT_OFFLINE);
        assertEquals(0, CorrespondenceManager.tickDeliveriesPure(life, 5000L, 5L, gate));
        assertEquals(0, CorrespondenceManager.tickDeliveriesPure(life, 9000L, 6L, gate));
        online.set(true);
        assertEquals(1, CorrespondenceManager.tickDeliveriesPure(life, 9020L, 6L, gate));
        assertTrue(life.letter(letter.letterId()).orElseThrow().delivered());
    }

    @Test
    @DisplayName("an existing letter from a sender now hidden is kept, sent redacted, and its attachment claimed once")
    void existingLetterRedaction() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        UUID sender = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        LetterRecord saved = CorrespondenceManager.composeWithAttachmentsPure(life, sender, "Ivo Ashgrove", player,
                LetterKind.FRIENDLY_LETTER, "A word from Ivo Ashgrove", "Ivo Ashgrove misses the market",
                Map.of("memory_topic", "Ashgrove"), Optional.of("Ashgrove Hall"), Optional.empty(), 5L, 0L, 0L,
                Optional.empty(), List.of(new LetterAttachment("minecraft:bread", 1, Optional.empty(), Optional.empty())))
                .orElseThrow();

        SocialJournalSyncS2CPacket sync = SocialJournalService.buildSyncPacketPure(life, player,
                letter -> new LetterSenders.Presentation(false, LetterSenders.NEUTRAL_KEY,
                        LetterSenders.text(null, null, letter.subjectKey(), false, LetterSenders.WITHHELD_SUBJECT),
                        LetterSenders.text(null, null, letter.bodyKey(), false, LetterSenders.WITHHELD_BODY),
                        ""),
                invitation -> Optional.of(""));
        SocialJournalSyncS2CPacket.LetterEntry entry = sync.letters().get(0);
        assertEquals(LetterSenders.NEUTRAL_KEY, entry.senderName());
        assertEquals(LetterSenders.WITHHELD_SUBJECT, entry.subjectKey());
        assertEquals(LetterSenders.WITHHELD_BODY, entry.bodyKey());
        assertEquals("", entry.settlementName());
        assertFalse(entry.toString().contains("Ashgrove"), entry.toString());

        // The record itself is untouched on the server.
        assertEquals(saved, life.letter(saved.letterId()).orElseThrow());
        assertEquals("Ivo Ashgrove", life.letter(saved.letterId()).orElseThrow().senderName());
        // Claimable exactly once, by its recipient only.
        assertTrue(CorrespondenceManager.claimAttachmentsPure(life, UUID.randomUUID(), saved.letterId(), "x").isEmpty());
        assertTrue(CorrespondenceManager.claimAttachmentsPure(life, player, saved.letterId(), "a").isPresent());
        assertTrue(CorrespondenceManager.claimAttachmentsPure(life, player, saved.letterId(), "b").isEmpty());
    }

    @Test
    @DisplayName("this mod's own keys pass unredacted; free text is withheld when the sender is hidden")
    void textRedaction() {
        assertEquals("mcaconversations.letter.subject.friendly_letter", LetterSenders.text(null, null,
                "mcaconversations.letter.subject.friendly_letter", false, LetterSenders.WITHHELD_SUBJECT));
        assertEquals(LetterSenders.WITHHELD_SUBJECT,
                LetterSenders.text(null, null, "Lady Ashgrove writes", false, LetterSenders.WITHHELD_SUBJECT));
        assertEquals(LetterSenders.WITHHELD_BODY,
                LetterSenders.text(null, null, "", true, LetterSenders.WITHHELD_BODY));
    }

    @Test
    @DisplayName("a reply to a hidden sender is kept uncredited; an undecided one changes nothing")
    void lateReplyRechecks() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        RelationshipSavedData rels = RelationshipSavedData.createEmptyForTest();
        UUID sender = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        LetterRecord letter = CorrespondenceManager.composePure(life, sender, "Ivo", player,
                LetterKind.FRIENDLY_LETTER, null, null, Map.of(), Optional.empty(), Optional.empty(),
                1L, 0L, 0L, Optional.empty()).orElseThrow();
        assertFalse(CorrespondenceManager.respondToLateLetterPure(life, rels, player, letter.letterId(),
                "acknowledge_warmly", 9L, 9L, (s, r) -> DEFER));
        assertTrue(life.letter(letter.letterId()).orElseThrow().playerReplyKey().isEmpty());
        assertTrue(CorrespondenceManager.respondToLateLetterPure(life, rels, player, letter.letterId(),
                "acknowledge_warmly", 9L, 9L, (s, r) -> BLOCK));
        assertEquals(Optional.of("acknowledge_warmly"), life.letter(letter.letterId()).orElseThrow().playerReplyKey());
        assertTrue(rels.peek(sender, player).isEmpty(), "nothing credited to a protected sender");
    }

    @Test
    @DisplayName("invitations ask for the actual target, and a protected issuer's strict expiry penalises nobody")
    void invitationsRecheck() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        RelationshipSavedData rels = RelationshipSavedData.createEmptyForTest();
        UUID issuer = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        RelationshipRecord rel = rels.getOrCreate(issuer, player);
        rel.add(RelationshipDimension.FAMILIARITY, 0.6F);
        var refused = InvitationManager.issueIfPermittedPure(life, rel, issuer, "Ivo", player, InvitationKind.DINNER,
                ResourceLocation.tryBuild("mcaconversations", "share_meal"), Optional.empty(), false, 450.0D,
                false, 4, 15L, 5000L, (s, r) -> DEFER);
        assertTrue(refused.invitation().isEmpty());
        assertTrue(refused.distantLetter().isEmpty());
        assertEquals(0, life.allLetters().size());
        assertEquals(0, life.allInvitations().size());

        var accepted = InvitationManager.issuePure(life, issuer, Set.of(player), InvitationKind.DINNER,
                ResourceLocation.tryBuild("mcaconversations", "share_meal"), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), true, Optional.empty(), 1L, 1L);
        life.putInvitation(accepted.withState(InvitationState.ACCEPTED));
        float before = rels.getOrCreate(issuer, player).get(RelationshipDimension.RELIABILITY);
        assertEquals(1, InvitationManager.tickExpiryPure(life, rels, 10L, 0L, (s, r) -> BLOCK));
        assertEquals(InvitationState.EXPIRED, life.invitation(accepted.invitationId()).orElseThrow().state());
        assertEquals(before, rels.getOrCreate(issuer, player).get(RelationshipDimension.RELIABILITY));
    }
}
