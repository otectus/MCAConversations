package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.expression.ExpressionBone;
import dev.otectus.mcaconversations.expression.ExpressionJson;
import dev.otectus.mcaconversations.expression.ExpressionProfile;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * A villager starts one server-authorised expression (handoff §8.2). Server-issued only, targeted at
 * the recipients the server chose, and bounded on both sides: a profile is a logical id, never asset
 * bytes; durations are capped; counts and lengths are checked before anything is allocated.
 *
 * <p>Carries no reason. The reply, the semantic and the relationship that chose this gesture stay on
 * the server; a client learns only which villager plays what, from when, for how long, with which
 * parts.
 */
public record ExpressionStartS2C(long epoch, UUID actor, int entityId, long actorSeq, long eventId, String profile,
                                 List<String> fallbacks, int boneMask, long startTick, int duration) {

    public static final int MAX_FALLBACKS = 4;

    public ExpressionStartS2C {
        fallbacks = List.copyOf(fallbacks);
        if (!ExpressionJson.isId(profile) || fallbacks.size() > MAX_FALLBACKS
                || fallbacks.stream().anyMatch(id -> !ExpressionJson.isId(id))
                || duration < 1 || duration > ExpressionProfile.HARD_MAX_TICKS
                || (boneMask & ~ExpressionBone.knownMask()) != 0 || actor == null) {
            throw new IllegalArgumentException("malformed expression start");
        }
    }

    static void encode(ExpressionStartS2C message, FriendlyByteBuf buffer) {
        buffer.writeVarLong(message.epoch());
        buffer.writeUUID(message.actor());
        buffer.writeVarInt(message.entityId());
        buffer.writeVarLong(message.actorSeq());
        buffer.writeVarLong(message.eventId());
        buffer.writeUtf(message.profile(), ExpressionJson.MAX_ID_LENGTH);
        buffer.writeVarInt(message.fallbacks().size());
        message.fallbacks().forEach(id -> buffer.writeUtf(id, ExpressionJson.MAX_ID_LENGTH));
        buffer.writeVarInt(message.boneMask());
        buffer.writeVarLong(message.startTick());
        buffer.writeVarInt(message.duration());
    }

    static ExpressionStartS2C decode(FriendlyByteBuf buffer) {
        long epoch = buffer.readVarLong();
        UUID actor = buffer.readUUID();
        int entityId = buffer.readVarInt();
        long actorSeq = buffer.readVarLong();
        long eventId = buffer.readVarLong();
        String profile = buffer.readUtf(ExpressionJson.MAX_ID_LENGTH);
        int count = buffer.readVarInt();
        if (count < 0 || count > MAX_FALLBACKS) {
            throw new DecoderException("invalid expression fallback count: " + count);
        }
        List<String> fallbacks = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            fallbacks.add(buffer.readUtf(ExpressionJson.MAX_ID_LENGTH));
        }
        int mask = buffer.readVarInt();
        long start = buffer.readVarLong();
        int duration = buffer.readVarInt();
        try {
            return new ExpressionStartS2C(epoch, actor, entityId, actorSeq, eventId, profile, fallbacks, mask, start,
                    duration);
        } catch (IllegalArgumentException malformed) {
            throw new DecoderException(malformed.getMessage());
        }
    }

    static void handle(ExpressionStartS2C message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ConversationsNetwork.presentationSink().expressionStart(message)));
        context.setPacketHandled(true);
    }
}
