package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.compat.policy.InteractionPolicy;
import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * The server's interaction route for one villager incarnation, as one viewer meets it (protocol 9).
 *
 * <p>A full replacement, never a delta: it may grant (only as the reply to an
 * {@link InteractionRouteQueryC2S} with the same {@link #request()}), or invalidate (any route other
 * than generic, including the unsolicited {@code request == 0} the server sends when an interaction
 * moves to its owner). It carries no Persona flag, story id, story label or reason: the client learns
 * only what it may do, never why.
 *
 * <p>Wire, in order: {@code epoch:i64, dimension:ResourceLocation (≤256 bytes), subject:UUID,
 * runtimeId:VarInt, request:i64, revision:i64, generation:i64, ttl:VarInt (0..40), route:u8, flags:u8,
 * hasSession:bool, [session:UUID]}. Route codes are {@link InteractionPolicy.Route#wire()}, never
 * ordinals. Flag bits: {@link #FLAG_GENERIC_PROFILE}, {@link #FLAG_CAREER_LINK},
 * {@link #FLAG_NUMERIC_OVERLAY}; every bit is zero outside a generic route. A payload that breaks any
 * of these bounds decodes as {@link #malformed()} and is dropped: it can never grant.
 */
public record TownsteadSpecialActionsS2C(
        long epoch,
        ResourceLocation dimension,
        UUID subject,
        int runtimeId,
        long request,
        long revision,
        long generation,
        int ttl,
        @Nullable InteractionPolicy.Route route,
        int flags,
        @Nullable UUID session) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<TownsteadSpecialActionsS2C> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(
                    McaConversations.MOD_ID, "townstead_special_actions"));

    public static final StreamCodec<FriendlyByteBuf, TownsteadSpecialActionsS2C> STREAM_CODEC =
            StreamCodec.of((buffer, message) -> encode(message, buffer), TownsteadSpecialActionsS2C::decode);

    public static final int FLAG_GENERIC_PROFILE = 1;
    public static final int FLAG_CAREER_LINK = 1 << 1;
    public static final int FLAG_NUMERIC_OVERLAY = 1 << 2;
    public static final int KNOWN_FLAGS = FLAG_GENERIC_PROFILE | FLAG_CAREER_LINK | FLAG_NUMERIC_OVERLAY;
    public static final int MAX_TTL = 40;
    public static final int MAX_DIMENSION_BYTES = 256;

    static void encode(TownsteadSpecialActionsS2C message, FriendlyByteBuf buffer) {
        buffer.writeLong(message.epoch);
        buffer.writeUtf(message.dimension.toString(), MAX_DIMENSION_BYTES);
        buffer.writeUUID(message.subject);
        buffer.writeVarInt(message.runtimeId);
        buffer.writeLong(message.request);
        buffer.writeLong(message.revision);
        buffer.writeLong(message.generation);
        buffer.writeVarInt(message.ttl);
        buffer.writeByte(message.route == null ? 0 : message.route.wire());
        buffer.writeByte(message.route == InteractionPolicy.Route.GENERIC ? message.flags & KNOWN_FLAGS : 0);
        buffer.writeBoolean(message.session != null);
        if (message.session != null) {
            buffer.writeUUID(message.session);
        }
    }

    static TownsteadSpecialActionsS2C decode(FriendlyByteBuf buffer) {
        long epoch = buffer.readLong();
        String rawDimension = buffer.readUtf(MAX_DIMENSION_BYTES);
        UUID subject = buffer.readUUID();
        int runtimeId = buffer.readVarInt();
        long request = buffer.readLong();
        long revision = buffer.readLong();
        long generation = buffer.readLong();
        int ttl = buffer.readVarInt();
        int routeCode = buffer.readUnsignedByte();
        int flags = buffer.readUnsignedByte();
        UUID session = buffer.readBoolean() ? buffer.readUUID() : null;
        ResourceLocation dimension = ResourceLocation.tryParse(rawDimension);
        InteractionPolicy.Route route = InteractionPolicy.Route.fromWire(routeCode);
        boolean bad = dimension == null
                || rawDimension.getBytes(StandardCharsets.UTF_8).length > MAX_DIMENSION_BYTES
                || runtimeId < 0 || ttl < 0 || ttl > MAX_TTL || route == null
                || (flags & ~KNOWN_FLAGS) != 0
                || (route != InteractionPolicy.Route.GENERIC && flags != 0)
                || request < 0 || revision < 0;
        if (bad) {
            return malformedValue();
        }
        return new TownsteadSpecialActionsS2C(epoch, dimension, subject, runtimeId, request, revision, generation,
                ttl, route, flags, session);
    }


    private static TownsteadSpecialActionsS2C malformedValue() {
        return new TownsteadSpecialActionsS2C(0L, ResourceLocation.withDefaultNamespace("overworld"), new UUID(0L, 0L),
                0, 0L, 0L, 0L, 0, null, 0, null);
    }

    /** A payload that broke a wire bound: dropped on arrival, never acted on. */
    public boolean malformed() {
        return route == null;
    }

    public boolean generic() {
        return route == InteractionPolicy.Route.GENERIC;
    }

    public boolean has(int flag) {
        return generic() && (flags & flag) == flag;
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
