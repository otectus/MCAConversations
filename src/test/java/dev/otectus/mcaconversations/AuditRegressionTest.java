package dev.otectus.mcaconversations;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.api.v1.model.LetterLifecycleState;
import dev.otectus.mcaconversations.history.CommitmentRecord;
import dev.otectus.mcaconversations.history.CommitmentResolver;
import dev.otectus.mcaconversations.history.ConversationHistoryStore;
import dev.otectus.mcaconversations.history.EpisodeRecord;
import dev.otectus.mcaconversations.history.EpisodeState;
import dev.otectus.mcaconversations.history.NarrativeValue;
import dev.otectus.mcaconversations.history.PrivacyLevel;
import dev.otectus.mcaconversations.history.VillagerHistory;
import dev.otectus.mcaconversations.network.SocialJournalSyncS2CPacket;
import dev.otectus.mcaconversations.social.correspondence.LetterAttachment;
import dev.otectus.mcaconversations.social.correspondence.LetterKind;
import dev.otectus.mcaconversations.social.correspondence.LetterRecord;
import dev.otectus.mcaconversations.social.flow.ConversationPhase;
import dev.otectus.mcaconversations.social.flow.ConversationTurnContext;
import dev.otectus.mcaconversations.social.flow.InterruptedConversationCache;
import dev.otectus.mcaconversations.social.flow.PlayerAttitude;
import dev.otectus.mcaconversations.social.invitation.InvitationKind;
import dev.otectus.mcaconversations.social.invitation.InvitationRecord;
import dev.otectus.mcaconversations.social.invitation.InvitationState;
import dev.otectus.mcaconversations.social.journal.SocialJournalService;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.support.TestPaths;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Targeted regression suite covering the Runecraft RPG audit fixes for MCA: Conversations:
 * interrupted-conversation tick TTL, Social Journal prioritization & attachment/late flags,
 * linked episode/commitment state transitions, and flagship archer/butcher authoring coherence.
 */
class AuditRegressionTest {

    @AfterEach
    void cleanup() {
        InterruptedConversationCache.reset();
    }

    @Test
    void interruptedConversationCacheUsesGameTicksAndHonorsNegativeAndExpiredBounds() {
        UUID player = UUID.randomUUID();
        UUID villager = UUID.randomUUID();
        ConversationTurnContext ctx = new ConversationTurnContext(UUID.randomUUID(), villager, player, 1_000L);
        ctx.advanceTurn(ConversationPhase.EXPLORATION, "work.archer.arrow_shortage", "blocked",
                PlayerAttitude.CURIOUS, 1_200L);

        InterruptedConversationCache.storeInterrupted(ctx, 1_500L);

        // Within game-tick TTL: peek does not consume, resume pops and transitions out of INTERRUPTED.
        assertTrue(InterruptedConversationCache.peekResumable(player, villager, 1_500L + 2_000L).isPresent());
        // Negative elapsed (clock reset/dimension quirk) expires cleanly instead of staying alive forever.
        assertTrue(InterruptedConversationCache.peekResumable(player, villager, 1_400L).isEmpty());

        // Re-store and verify expiry past RESUME_TTL_TICKS.
        InterruptedConversationCache.storeInterrupted(ctx, 2_000L);
        assertTrue(InterruptedConversationCache.peekResumable(player, villager,
                2_000L + InterruptedConversationCache.RESUME_TTL_TICKS).isPresent());
        assertTrue(InterruptedConversationCache.popResumable(player, villager,
                2_000L + InterruptedConversationCache.RESUME_TTL_TICKS + 1L).isEmpty());
    }

    @Test
    void socialJournalPrioritizesOpenInvitesAndUnreadLettersAndRoundTripsLetterActionFlags() {
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        UUID player = UUID.randomUUID();

        // Populate 70 old declined invitations + 1 fresh pending invitation; pending must survive the 64 cap.
        for (int i = 0; i < 70; i++) {
            life.putInvitation(new InvitationRecord(
                    UUID.randomUUID(), UUID.randomUUID(), Set.of(player),
                    InvitationKind.WALK, InvitationState.DECLINED,
                    ResourceLocation.tryBuild("mcaconversations", "walk"),
                    Optional.empty(), Optional.of("OldTown"), 1L,
                    Optional.empty(), Optional.empty(), false, Optional.empty(), 2L));
        }
        UUID openInviteId = UUID.randomUUID();
        life.putInvitation(new InvitationRecord(
                openInviteId, UUID.randomUUID(), Set.of(player),
                InvitationKind.DINNER, InvitationState.PENDING,
                ResourceLocation.tryBuild("mcaconversations", "dinner"),
                Optional.empty(), Optional.of("Oakvale"), 5L,
                Optional.empty(), Optional.empty(), false, Optional.empty(), 9L));

        // Populate 70 old read letters + 1 unread letter with an unclaimed attachment and late-pivot eligibility.
        for (int i = 0; i < 70; i++) {
            life.putLetter(new LetterRecord(
                    UUID.randomUUID(), UUID.randomUUID(), "OldSender" + i, player,
                    LetterKind.FRIENDLY_LETTER, "sub.old", "body.old", Map.of(),
                    Optional.empty(), Optional.empty(), 1L, 0L, true, true,
                    Optional.of("reply.done"), Optional.empty(),
                    LetterLifecycleState.REPLIED, List.of(), true, 0L, Optional.empty()));
        }
        UUID freshLetterId = UUID.randomUUID();
        life.putLetter(new LetterRecord(
                freshLetterId, UUID.randomUUID(), "Mara", player,
                LetterKind.FRIENDLY_LETTER, "sub.fresh", "body.fresh", Map.of(),
                Optional.of("Oakvale"), Optional.empty(), 10L, 0L, true, false,
                Optional.empty(), Optional.empty(),
                LetterLifecycleState.LATE_PIVOTED_FOLLOWUP,
                List.of(new LetterAttachment("minecraft:bread", 2, Optional.empty(), Optional.empty())),
                false, 0L, Optional.of("late.pivot")));

        SocialJournalSyncS2CPacket packet = SocialJournalService.buildSyncPacketPure(life, player, 0);
        assertEquals(64, packet.invitations().size());
        assertEquals(openInviteId, packet.invitations().get(0).invitationId(),
                "Open invitations must sort ahead of closed invitations before the 64 cap");
        assertEquals(64, packet.letters().size());
        SocialJournalSyncS2CPacket.LetterEntry firstLetter = packet.letters().get(0);
        assertEquals(freshLetterId, firstLetter.letterId(),
                "Unread/unclaimed letters must sort ahead of old read letters before the 64 cap");
        assertTrue(firstLetter.hasAttachment());
        assertFalse(firstLetter.attachmentClaimed());
        assertTrue(firstLetter.lateEligible());

        // Codec round-trip preserves all three action flags faithfully.
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        SocialJournalSyncS2CPacket.encode(buf, packet);
        SocialJournalSyncS2CPacket decoded = SocialJournalSyncS2CPacket.decode(buf);
        SocialJournalSyncS2CPacket.LetterEntry decodedFirst = decoded.letters().get(0);
        assertTrue(decodedFirst.hasAttachment());
        assertFalse(decodedFirst.attachmentClaimed());
        assertTrue(decodedFirst.lateEligible());
    }

    @Test
    void archerAndButcherProfessionPacksHaveCoherentSlotsAndCompleteLifecycleStates() throws Exception {
        JsonObject archer = JsonParser.parseString(
                Files.readString(TestPaths.of("src/content/professions/mca_archer.json"), StandardCharsets.UTF_8))
                .getAsJsonObject();
        JsonArray archerEpisodes = archer.getAsJsonArray("episodes");
        assertTrue(archerEpisodes.size() >= 4, "mca_archer must include arrow_shortage and separate arrow_faults");

        JsonObject shortage = archerEpisodes.get(0).getAsJsonObject();
        assertEquals("work.arrow_shortage", shortage.get("kind").getAsString());
        assertEquals("registry_id:minecraft:feather",
                shortage.getAsJsonObject("commitment").get("target").getAsString());
        Set<String> shortageStates = stateNames(shortage);
        assertTrue(shortageStates.containsAll(Set.of("blocked", "active", "succeeded", "failed")),
                "arrow_shortage must define blocked, active, succeeded, and failed states");
        for (JsonElement slotKey : shortage.getAsJsonObject("slots").getAsJsonArray("lack")) {
            String k = slotKey.getAsString();
            assertFalse(k.contains("warped") || k.contains("soft_point") || k.contains("split_nock"),
                    "arrow_shortage lack slots must stay fletching-coherent, not shaft/point defects: " + k);
        }

        boolean foundFaults = false;
        for (JsonElement el : archerEpisodes) {
            if ("work.arrow_faults".equals(el.getAsJsonObject().get("kind").getAsString())) {
                foundFaults = true;
            }
        }
        assertTrue(foundFaults, "mca_archer must preserve shaft/point/nock faults in dedicated work.arrow_faults");

        JsonObject butcher = JsonParser.parseString(
                Files.readString(TestPaths.of("src/content/professions/minecraft_butcher.json"), StandardCharsets.UTF_8))
                .getAsJsonObject();
        JsonObject spoiling = null;
        for (JsonElement el : butcher.getAsJsonArray("episodes")) {
            if ("work.spoiling_store".equals(el.getAsJsonObject().get("kind").getAsString())) {
                spoiling = el.getAsJsonObject();
                break;
            }
        }
        assertTrue(spoiling != null, "minecraft_butcher must define work.spoiling_store");
        assertEquals("registry_id:minecraft:coals",
                spoiling.getAsJsonObject("commitment").get("target").getAsString(),
                "butcher spoiling_store must ask for honest smokehouse fuel (minecraft:coals), never sugar as salt");
        Set<String> butcherStates = stateNames(spoiling);
        assertTrue(butcherStates.containsAll(Set.of("blocked", "active", "succeeded", "failed")),
                "butcher spoiling_store must define blocked, active, succeeded, and failed states");
    }

    @Test
    void historyStoreRetainsEpisodeAndCommitmentLinkageAcrossTransitions() {
        ConversationHistoryStore store = new ConversationHistoryStore();
        UUID villagerId = UUID.randomUUID();
        UUID playerId = UUID.randomUUID();
        VillagerHistory vh = store.getOrCreate(villagerId);
        EpisodeRecord ep = EpisodeRecord.opened(
                UUID.randomUUID(), "work.arrow_shortage", "work.archer.arrows", EpisodeState.BLOCKED,
                villagerId, Map.of("lack", NarrativeValue.token("arc_no_feathers")),
                PrivacyLevel.PUBLIC, 60, 1L);
        vh.putEpisode(ep, 1L);
        CommitmentRecord comm = CommitmentRecord.made(
                "work.archer.bring_feathers", CommitmentResolver.GIFT_TAG_RECEIVED,
                NarrativeValue.registryId("minecraft:feather"), CommitmentRecord.Party.PLAYER,
                1L, OptionalLong.of(4L), Optional.of(ep.id()));
        vh.pair(playerId).putCommitment(comm);

        assertEquals(Optional.of(ep.id()), vh.pair(playerId).commitment("work.archer.bring_feathers")
                .orElseThrow().episodeId());
        EpisodeRecord succeeded = ep.transitioned(EpisodeState.SUCCEEDED, 2L).witnessedBy(playerId);
        vh.putEpisode(succeeded, 2L);
        assertEquals(EpisodeState.SUCCEEDED, vh.episode(ep.id()).orElseThrow().state());
        assertTrue(vh.episode(ep.id()).orElseThrow().witnessedBy().contains(playerId.toString()));
    }

    private static Set<String> stateNames(JsonObject episode) {
        java.util.Set<String> names = new java.util.LinkedHashSet<>();
        for (JsonElement st : episode.getAsJsonArray("states")) {
            names.add(st.getAsJsonObject().get("state").getAsString());
        }
        return names;
    }
}
