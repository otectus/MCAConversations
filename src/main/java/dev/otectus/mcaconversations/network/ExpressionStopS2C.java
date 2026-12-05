package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.expression.ExpressionBackend;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Stops one expression early (handoff §8.2). Names the event it stops by id and by the villager's own
 * sequence, so a stop delayed behind a newer start cannot cancel the newer one.
 */
public record ExpressionStopS2C(long epoch, UUID actor, int entityId, long actorSeq, long eventId,
                                ExpressionBackend.StopReason reason) {

    public ExpressionStopS2C {
        if (actor == null || reason == null) {
            throw new IllegalArgumentException("malformed expression stop");
        }
    }

    static void encode(ExpressionStopS2C message, FriendlyByteBuf buffer) {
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

    static void handle(ExpressionStopS2C message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ConversationsNetwork.presentationSink().expressionStop(message)));
        context.setPacketHandled(true);
    }
}
