package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.FriendlyByteBuf;

/**
 * What a client is able and willing to show (handoff §8.2–§8.3): its presentation revision, a digest
 * of its expression manifest, and whether its player turned gestures or signals off. Sent at login and
 * after a client resource reload.
 *
 * <p>Hints, never trusted. The server uses them only to avoid sending a gesture or a signal to a
 * client that has said it will not draw it; they never decide eligibility, never reveal anything and
 * never change what another player is sent. A client that never sends one is treated as showing both.
 */
public record PresentationCapabilitiesC2S(int presentationRevision, long manifestDigest, boolean gestures,
                                          boolean signals) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<PresentationCapabilitiesC2S> TYPE = new CustomPacketPayload.Type<>(
            ResourceLocation.fromNamespaceAndPath(McaConversations.MOD_ID, "presentation_capabilities"));
    public static final StreamCodec<FriendlyByteBuf, PresentationCapabilitiesC2S> STREAM_CODEC =
            StreamCodec.of(PresentationCapabilitiesC2S::encode, PresentationCapabilitiesC2S::decode);

    /** The presentation revision this build speaks. */
    public static final int REVISION = 1;

    static void encode(FriendlyByteBuf buffer, PresentationCapabilitiesC2S message) {
        buffer.writeVarInt(message.presentationRevision());
        buffer.writeLong(message.manifestDigest());
        buffer.writeBoolean(message.gestures());
        buffer.writeBoolean(message.signals());
    }

    static PresentationCapabilitiesC2S decode(FriendlyByteBuf buffer) {
        return new PresentationCapabilitiesC2S(buffer.readVarInt(), buffer.readLong(), buffer.readBoolean(),
                buffer.readBoolean());
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
