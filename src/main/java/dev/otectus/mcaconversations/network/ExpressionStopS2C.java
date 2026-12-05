package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import dev.otectus.mcaconversations.expression.ExpressionBackend;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/**
 * Stops one expression early (handoff §8.2). Names the event it stops by id and by the villager's own
 * sequence, so a stop delayed behind a newer start cannot cancel the newer one.
 */
public record ExpressionStopS2C(long epoch, UUID actor, int entityId, long actorSeq, long eventId,
                                ExpressionBackend.StopReason reason) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<ExpressionStopS2C> TYPE = new CustomPacketPayload.Type<>(
            ResourceLocation.fromNamespaceAndPath(McaConversations.MOD_ID, "expression_stop"));
    public static final StreamCodec<FriendlyByteBuf, ExpressionStopS2C> STREAM_CODEC =
            StreamCodec.of(ExpressionStopS2C::encode, ExpressionStopS2C::decode);

    public ExpressionStopS2C {
        if (actor == null || reason == null) {
            throw new IllegalArgumentException("malformed expression stop");
        }
    }

    static void encode(FriendlyByteBuf buffer, ExpressionStopS2C message) {
        buffer.writeVarLong(message.epoch());
        buffer.writeUUID(message.actor());
        buffer.writeVarInt(message.entityId());
        buffer.writeVarLong(message.actorSeq());
        buffer.writeVarLong(message.eventId());
        buffer.writeEnum(message.reason());
    }

    static ExpressionStopS2C decode(FriendlyByteBuf buffer) {
        long epoch = buffer.readVarLong();
        UUID actor = buffer.readUUID();
        int entityId = buffer.readVarInt();
        long actorSeq = buffer.readVarLong();
        long eventId = buffer.readVarLong();
        int reason = buffer.readVarInt();
        ExpressionBackend.StopReason[] reasons = ExpressionBackend.StopReason.values();
        if (reason < 0 || reason >= reasons.length) {
            throw new DecoderException("invalid expression stop reason: " + reason);
        }
        return new ExpressionStopS2C(epoch, actor, entityId, actorSeq, eventId, reasons[reason]);
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
