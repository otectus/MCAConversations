package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Protocol 11 (ID 30, S2C): retires the dynamic conversational governance state for one named discussion.
 */
public record DynamicAudienceClearS2C(
        ConversationRef ref,
        long pageRevision,
        String reason) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<DynamicAudienceClearS2C> TYPE = new CustomPacketPayload.Type<>(
            ResourceLocation.fromNamespaceAndPath(McaConversations.MOD_ID, "dynamic_audience_clear"));
    public static final StreamCodec<FriendlyByteBuf, DynamicAudienceClearS2C> STREAM_CODEC =
            StreamCodec.of((buf, msg) -> encode(msg, buf), DynamicAudienceClearS2C::decode);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static final int MAX_REASON = 64;

    public DynamicAudienceClearS2C {
        ref = ref == null ? ConversationRef.NONE : ref;
        reason = reason == null ? "" : (reason.length() <= MAX_REASON ? reason : reason.substring(0, MAX_REASON));
    }

    public static void encode(DynamicAudienceClearS2C msg, FriendlyByteBuf buf) {
        ConversationRef.write(buf, msg.ref());
        buf.writeVarLong(msg.pageRevision());
        buf.writeUtf(msg.reason(), MAX_REASON);
    }

    public static DynamicAudienceClearS2C decode(FriendlyByteBuf buf) {
        return new DynamicAudienceClearS2C(
                ConversationRef.read(buf),
                buf.readVarLong(),
                buf.readUtf(MAX_REASON));
    }
}
