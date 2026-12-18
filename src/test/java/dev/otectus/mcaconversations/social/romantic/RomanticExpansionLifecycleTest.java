package dev.otectus.mcaconversations.social.romantic;

import dev.otectus.mcaconversations.client.speech.VillagerChatParser;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.RomanticExpansionSnapshot;
import dev.otectus.mcaconversations.gift.PrivateItemGuard;
import dev.otectus.mcaconversations.social.invitation.InvitationKind;
import dev.otectus.mcaconversations.social.invitation.InvitationManager;
import dev.otectus.mcaconversations.social.invitation.InvitationRecord;
import dev.otectus.mcaconversations.social.invitation.InvitationState;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RomanticExpansionLifecycleTest {

    @Test
    void populatedSaveSeedsSilentlyAndSuppressesDuplicateWeddingCallbacks() {
        RomanticExpansionBridgeSavedData data = RomanticExpansionBridgeSavedData.createEmptyForTest();
        UUID player = UUID.randomUUID();
        UUID partner = UUID.randomUUID();

        // Already married in pre-2.0.3 save -> silent seed, NO retroactive celebration
        RomanticExpansionReconciler.ReconcileOutcome seed = RomanticExpansionReconciler.reconcilePure(
                data, player, partner, "married_to_player", true, false, 10L, false);
        assertFalse(seed.marriedTransition());
        assertFalse(seed.separated());
        assertEquals(1, seed.occurrence());

        // Single player getting newly engaged -> confirmed engagement -> wedding -> duplicate suppressed
        UUID p2 = UUID.randomUUID();
        UUID b2 = UUID.randomUUID();
        RomanticExpansionReconciler.reconcilePure(data, p2, null, "single", false, false, 1L, false);
        RomanticExpansionReconciler.recordEngagementPairPure(data, p2, b2);
        assertEquals(1, data.getOrCreatePlayer(p2).engagementOccurrence);

        RomanticExpansionReconciler.ReconcileOutcome wed1 = RomanticExpansionReconciler.reconcilePure(
                data, p2, b2, "married_to_player", true, false, 5L, true);
        assertTrue(wed1.marriedTransition());
        assertEquals(1, wed1.occurrence());

        RomanticExpansionReconciler.ReconcileOutcome wedDup = RomanticExpansionReconciler.reconcilePure(
                data, p2, b2, "married_to_player", true, false, 5L, false);
        assertFalse(wedDup.marriedTransition());
        assertEquals(1, wedDup.occurrence());
    }

    @Test
    void separationClearsActiveEngagementFollowupsInvitationsAndAllowsGenuineRemarriageToSamePartner() {
        RomanticExpansionBridgeSavedData data = RomanticExpansionBridgeSavedData.createEmptyForTest();
        UUID player = UUID.randomUUID();
        UUID partner = UUID.randomUUID();
        UUID confidantA = UUID.randomUUID();
        UUID strangerB = UUID.randomUUID();

        // Initial seed as single -> engage -> confide in Villager A -> marry
        RomanticExpansionReconciler.reconcilePure(data, player, null, "single", false, false, 1L, false);
        RomanticExpansionReconciler.recordEngagementPairPure(data, player, partner);
        var ps = data.getOrCreatePlayer(player);
        var csA = ps.confidant(confidantA, true);
        csA.confidedEngagementOccurrence = ps.engagementOccurrence;
        csA.listeningPreference = RomanticExpansionBridgeSavedData.ListeningPreference.LISTEN;

        assertNullOrZeroForStranger(ps.confidant(strangerB, false));

        RomanticExpansionReconciler.ReconcileOutcome wed1 = RomanticExpansionReconciler.reconcilePure(
                data, player, partner, "married_to_player", true, false, 4L, true);
        assertTrue(wed1.marriedTransition());
        assertEquals(1, wed1.occurrence());

        // Separate -> active engagement followup cleared cleanly, separation occurrence recorded
        RomanticExpansionReconciler.ReconcileOutcome sep = RomanticExpansionReconciler.reconcilePure(
                data, player, null, "single", false, false, 8L, true);
        assertTrue(sep.separated());
        assertEquals(partner, sep.previousPartnerUuid());
        assertEquals(1, ps.separationOccurrence);
        assertEquals(0, csA.confidedEngagementOccurrence,
                "Separation must clear stale active-engagement follow-up state on confidants");

        // Invitations: romantic date & wedding cancelled cleanly while casual meetup remains intact
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        UUID weddingInvId = UUID.randomUUID();
        UUID casualInvId = UUID.randomUUID();
        life.putInvitation(new InvitationRecord(
                weddingInvId, confidantA, Set.of(player), InvitationKind.WEDDING, InvitationState.PENDING,
                ResourceLocation.fromNamespaceAndPath("mcaconversations", "romantic_date"),
                Optional.empty(), Optional.empty(), 7L, Optional.empty(), Optional.empty(),
                false, Optional.of("wedding_prep"), 12L));
        life.putInvitation(new InvitationRecord(
                casualInvId, confidantA, Set.of(player), InvitationKind.DINNER, InvitationState.PENDING,
                ResourceLocation.fromNamespaceAndPath("mcaconversations", "coffee"),
                Optional.empty(), Optional.empty(), 7L, Optional.empty(), Optional.empty(),
                false, Optional.empty(), 12L));

        int cancelled = InvitationManager.cancelRomanticInvitationsPure(life, player, "separation");
        assertEquals(1, cancelled);
        assertEquals(InvitationState.CANCELLED, life.invitation(weddingInvId).orElseThrow().state());
        assertEquals(InvitationState.PENDING, life.invitation(casualInvId).orElseThrow().state());

        // Genuine remarriage to the SAME partner increments marriageOccurrence to 2!
        RomanticExpansionReconciler.ReconcileOutcome wed2 = RomanticExpansionReconciler.reconcilePure(
                data, player, partner, "married_to_player", true, false, 20L, true);
        assertTrue(wed2.marriedTransition());
        assertEquals(2, wed2.occurrence());
        assertEquals(2, ps.marriageOccurrence);

        // NBT serialization round-trip preserves occurrences and confidant scoping
        CompoundTag saved = data.save(new CompoundTag(), null);
        RomanticExpansionBridgeSavedData reloaded = RomanticExpansionBridgeSavedData.load(saved);
        assertEquals(2, reloaded.peekPlayer(player).orElseThrow().marriageOccurrence);
        assertEquals(RomanticExpansionBridgeSavedData.ListeningPreference.LISTEN,
                reloaded.peekPlayer(player).orElseThrow().confidant(confidantA, false).listeningPreference);
        assertTrue(reloaded.peekPlayer(player).orElseThrow().confidant(strangerB, false) == null);
    }

    @Test
    void umbrellaCoalescesPerDayAndKeepsDirectedAffectionDistinct() {
        RomanticExpansionBridgeSavedData data = RomanticExpansionBridgeSavedData.createEmptyForTest();
        UUID player = UUID.randomUUID();
        UUID partner = UUID.randomUUID();

        // Coalesce repeated shared-umbrella ticks on the same day into 1 episode
        assertTrue(RomanticExpansionReconciler.recordUmbrellaEpisodePure(data, player, partner, 12L));
        assertFalse(RomanticExpansionReconciler.recordUmbrellaEpisodePure(data, player, partner, 12L));
        assertEquals(1, data.getOrCreatePlayer(player).umbrellaEpisodeCount);

        // Later rainy day with new episode unlocks a second episode cleanly
        assertTrue(RomanticExpansionReconciler.recordUmbrellaEpisodePure(data, player, partner, 15L));
        assertEquals(2, data.getOrCreatePlayer(player).umbrellaEpisodeCount);

        // Snapshot keeps directed affection (A->B vs B->A) and unavailable (-1) distinct
        RomanticExpansionSnapshot directed = new RomanticExpansionSnapshot(
                1L, player, true, Optional.of(partner), Optional.of("Partner"), true,
                true, false, false, false,
                72, 18, false, Optional.empty(), 0, false, false, true, false);
        assertEquals(72, directed.affectionToPartner());
        assertEquals(18, directed.affectionFromPartner());
        assertEquals(-1, RomanticExpansionSnapshot.EMPTY.affectionToPartner());
    }

    @Test
    void guardsBlockPrivatePayloadsDeniedSystemKeysAndIneligibleRomanceTargets() {
        // Love letter & gift box tags detected; ordinary items with unrelated Written flag alone ignored
        CompoundTag letter = new CompoundTag();
        letter.putString("ConcealedLoveLetter", "private note");
        assertTrue(PrivateItemGuard.hasLoveLetterTag(letter));

        CompoundTag directLetter = new CompoundTag();
        directLetter.putBoolean("Written", true);
        directLetter.putString("Message", "Between us");
        assertTrue(PrivateItemGuard.hasLoveLetterTag(directLetter));

        CompoundTag replyLetter = new CompoundTag();
        replyLetter.putString("ReplyMessage", "I will meet you at dusk");
        assertTrue(PrivateItemGuard.hasLoveLetterTag(replyLetter));

        CompoundTag ordinaryWrittenBook = new CompoundTag();
        ordinaryWrittenBook.putBoolean("Written", true);
        ordinaryWrittenBook.putString("Title", "Harvest Ledger");
        assertFalse(PrivateItemGuard.hasLoveLetterTag(ordinaryWrittenBook));

        CompoundTag giftBox = new CompoundTag();
        giftBox.putBoolean("HasGift", true);
        giftBox.putString("GiftMessage", "Surprise!");
        assertTrue(PrivateItemGuard.hasGiftBoxTag(giftBox));
        assertFalse(PrivateItemGuard.hasGiftBoxTag(ordinaryWrittenBook));

        // Denied chat interception keys prevent leaks into villager bubbles/history
        assertTrue(VillagerChatParser.isDeniedSystemKey(Component.translatable("message.mcaromanticexpansion.letter")));
        assertTrue(VillagerChatParser.isDeniedSystemKey(Component.translatable("chat.mcasocial.spontaneous")));
        assertFalse(VillagerChatParser.isDeniedSystemKey(Component.translatable("dialogue.mca.greeting")));

        // Romance eligibility rejects minors & prohibited kinship
        assertFalse(McaCompat.isRomanceEligiblePure(false, false, false, false, false));
        assertFalse(McaCompat.isRomanceEligiblePure(true, false, false, false, true));
        assertFalse(McaCompat.isRomanceEligiblePure(true, false, true, false, false));
        assertFalse(McaCompat.isRomanceEligiblePure(true, false, false, true, false));
        assertTrue(McaCompat.isRomanceEligiblePure(true, false, false, false, false));
        assertTrue(McaCompat.isRomanceEligiblePure(true, true, false, false, false));
    }

    private static void assertNullOrZeroForStranger(RomanticExpansionBridgeSavedData.ConfidantState cs) {
        assertTrue(cs == null || cs.confidedEngagementOccurrence == 0);
    }
}
