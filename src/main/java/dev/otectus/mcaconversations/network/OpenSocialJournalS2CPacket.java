package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Protocol 7 packet 15: requests the client to open its restrained social journal screen. */
public record OpenSocialJournalS2CPacket(int initialTab) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<OpenSocialJournalS2CPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(
                    McaConversations.MOD_ID, "open_social_journal"));

    public static final StreamCodec<FriendlyByteBuf, OpenSocialJournalS2CPacket> STREAM_CODEC =
            StreamCodec.of(OpenSocialJournalS2CPacket::encode, OpenSocialJournalS2CPacket::decode);

    public static final int MAX_TAB_INDEX = 4;

    public OpenSocialJournalS2CPacket {
        initialTab = Math.max(0, Math.min(MAX_TAB_INDEX, initialTab));
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private static void encode(FriendlyByteBuf buf, OpenSocialJournalS2CPacket message) {
        buf.writeVarInt(message.initialTab());
    }

    private static OpenSocialJournalS2CPacket decode(FriendlyByteBuf buf) {
        return new OpenSocialJournalS2CPacket(buf.readVarInt());
    }
}
