package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class Protocol7PacketCodecTest {

    @Test
    void allSixProtocol7PacketsRoundTripCleanly() {
        roundTrip(
                OpenSocialJournalS2CPacket.TYPE,
                OpenSocialJournalS2CPacket.STREAM_CODEC,
                new OpenSocialJournalS2CPacket(4),
                "open_social_journal");
        roundTrip(
                SocialJournalSyncS2CPacket.TYPE,
                SocialJournalSyncS2CPacket.STREAM_CODEC,
                new SocialJournalSyncS2CPacket(
                        1, 1, 0, 1, 1, 1, 12L,
                        List.of(new SocialJournalSyncS2CPacket.NoteEntry(
                                UUID.randomUUID(), "Rowan", "smith", "Ironridge", "mentor",
                                "masterwork_anvil", List.of("metalwork"), List.of(),
                                List.of("forged_blade"), List.of("guild_welcome"), 2L, 12L, false)),
                        List.of(new SocialJournalSyncS2CPacket.InviteEntry(
                                UUID.randomUUID(), UUID.randomUUID(), "Rowan", "workshop_tour", "pending",
                                "Ironridge", "12, 64, -8", 11L, 14L, false, "bring_ingots")),
                        List.of(new SocialJournalSyncS2CPacket.LetterEntry(
                                UUID.randomUUID(), UUID.randomUUID(), "Rowan", "friendly_letter",
                                "mcaconversations.letter.subject.friendly_letter",
                                "mcaconversations.letter.body.friendly_letter",
                                "Ironridge", 11L, false, ""))),
                "social_journal_sync");
        roundTrip(
                SocialJournalActionC2SPacket.TYPE,
                SocialJournalActionC2SPacket.STREAM_CODEC,
                new SocialJournalActionC2SPacket(
                        SocialJournalActionC2SPacket.Action.INVITATION_ACCEPT,
                        Optional.of(UUID.randomUUID()),
                        "ok"),
                "social_journal_action");
        roundTrip(
                GroupConversationUpdateS2CPacket.TYPE,
                GroupConversationUpdateS2CPacket.STREAM_CODEC,
                new GroupConversationUpdateS2CPacket(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        List.of(UUID.randomUUID(), UUID.randomUUID()),
                        "friendly"),
                "group_conversation_update");
        roundTrip(
                SocialInitiativePromptS2CPacket.TYPE,
                SocialInitiativePromptS2CPacket.STREAM_CODEC,
                new SocialInitiativePromptS2CPacket(
                        UUID.randomUUID(), 42, "greeting", "mcaconversations.initiative.greeting"),
                "social_initiative_prompt");
        roundTrip(
                SocialActivityHudS2CPacket.TYPE,
                SocialActivityHudS2CPacket.STREAM_CODEC,
                new SocialActivityHudS2CPacket(
                        UUID.randomUUID(), "mcaconversations:chess", "active", 2, 3),
                "social_activity_hud");
        roundTrip(
                SocialJournalActionC2SPacket.TYPE,
                SocialJournalActionC2SPacket.STREAM_CODEC,
                new SocialJournalActionC2SPacket(
                        SocialJournalActionC2SPacket.Action.LETTER_CLAIM_ATTACHMENT,
                        Optional.of(UUID.randomUUID()),
                        "click-1"),
                "social_journal_action");
        roundTrip(
                SocialRunecraftSyncS2CPacket.TYPE,
                SocialRunecraftSyncS2CPacket.STREAM_CODEC,
                new SocialRunecraftSyncS2CPacket(
                        List.of(new SocialRunecraftSyncS2CPacket.StandingSummaryEntry(
                                "settlement_commons", "trusted", "fair_trade", true)),
                        List.of(new SocialRunecraftSyncS2CPacket.ReturnCardEntry(
                                "letter:1", "Nell wrote from Cinderbank.", 14L,
                                "mcaconversations.return.card.letter.settlement", "Nell", "Cinderbank",
                                "mcaconversations.letter.subject.friendly_letter")),
                        true, false, List.of("reedwater"), List.of("share_secret_herb"), "Cinderbank"),
                "social_runecraft_sync");
    }

    @Test
    void oversizedCountsAndPayloadsAreRejected() {
        FriendlyByteBuf badGroup = new FriendlyByteBuf(Unpooled.buffer());
        badGroup.writeUUID(UUID.randomUUID());
        badGroup.writeBoolean(false);
        badGroup.writeVarInt(GroupConversationUpdateS2CPacket.MAX_PARTICIPANTS + 1);
        assertThrows(DecoderException.class, () -> GroupConversationUpdateS2CPacket.STREAM_CODEC.decode(badGroup));

        FriendlyByteBuf badSync = new FriendlyByteBuf(Unpooled.buffer());
        for (int i = 0; i < 6; i++) badSync.writeVarInt(0);
        badSync.writeVarLong(0L);
        badSync.writeVarInt(SocialJournalSyncS2CPacket.MAX_NOTES + 1);
        assertThrows(DecoderException.class, () -> SocialJournalSyncS2CPacket.STREAM_CODEC.decode(badSync));

        assertThrows(IllegalArgumentException.class, () -> new GroupConversationUpdateS2CPacket(
                UUID.randomUUID(),
                null,
                java.util.Collections.nCopies(GroupConversationUpdateS2CPacket.MAX_PARTICIPANTS + 1, UUID.randomUUID()),
                "casual"));
    }

    private static <T extends CustomPacketPayload> void roundTrip(
            CustomPacketPayload.Type<T> expectedType,
            StreamCodec<FriendlyByteBuf, T> codec,
            T instance,
            String idPath) {
        assertEquals(ResourceLocation.fromNamespaceAndPath(McaConversations.MOD_ID, idPath), expectedType.id());
        assertEquals(expectedType, instance.type());
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        codec.encode(buf, instance);
        T decoded = codec.decode(buf);
        assertEquals(instance, decoded);
        assertEquals(0, buf.readableBytes());
    }
}
