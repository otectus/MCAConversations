package dev.otectus.mcaconversations.network;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class Protocol7PacketCodecTest {

    @Test
    void allSixProtocol7PacketsRoundTripCleanly() throws Exception {
        roundTrip(OpenSocialJournalS2CPacket.class, new OpenSocialJournalS2CPacket(4));
        roundTrip(SocialJournalSyncS2CPacket.class, new SocialJournalSyncS2CPacket(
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
                        "Ironridge", 11L, false, ""))));
        roundTrip(SocialJournalActionC2SPacket.class, new SocialJournalActionC2SPacket(
                SocialJournalActionC2SPacket.Action.INVITATION_ACCEPT, Optional.of(UUID.randomUUID()), "ok"));
        roundTrip(GroupConversationUpdateS2CPacket.class, new GroupConversationUpdateS2CPacket(
                UUID.randomUUID(), UUID.randomUUID(), List.of(UUID.randomUUID(), UUID.randomUUID()), "friendly"));
        roundTrip(SocialInitiativePromptS2CPacket.class, new SocialInitiativePromptS2CPacket(
                UUID.randomUUID(), 42, "greeting", "mcaconversations.initiative.greeting"));
        roundTrip(SocialActivityHudS2CPacket.class, new SocialActivityHudS2CPacket(
                UUID.randomUUID(), "mcaconversations:chess", "active", 2, 3));
        roundTrip(SocialJournalActionC2SPacket.class, new SocialJournalActionC2SPacket(
                SocialJournalActionC2SPacket.Action.LETTER_CLAIM_ATTACHMENT, Optional.of(UUID.randomUUID()), "click-1"));
        roundTrip(SocialRunecraftSyncS2CPacket.class, new SocialRunecraftSyncS2CPacket(
                List.of(new SocialRunecraftSyncS2CPacket.StandingSummaryEntry(
                        "settlement_commons", "trusted", "fair_trade", true)),
                List.of(new SocialRunecraftSyncS2CPacket.ReturnCardEntry(
                        "letter:1", "Nell wrote from Cinderbank.", 14L,
                        "mcaconversations.return.card.letter.settlement", "Nell", "Cinderbank",
                        "mcaconversations.letter.subject.friendly_letter")),
                true, false, List.of("reedwater"), List.of("share_secret_herb"), "Cinderbank"));
    }

    private static <T> void roundTrip(Class<T> type, T instance) throws Exception {
        Method encode = type.getDeclaredMethod("encode", type, FriendlyByteBuf.class);
        Method decode = type.getDeclaredMethod("decode", FriendlyByteBuf.class);
        encode.setAccessible(true);
        decode.setAccessible(true);

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        encode.invoke(null, instance, buf);
        Object decoded = decode.invoke(null, buf);
        assertEquals(instance, decoded);
        assertEquals(0, buf.readableBytes());
    }
}
