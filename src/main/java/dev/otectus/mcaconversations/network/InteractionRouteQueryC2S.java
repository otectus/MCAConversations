package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * "Which route does this villager take for me?", asked once when an MCA interaction screen opens
 * (and refreshed while it stays open) where Townstead is installed (protocol 9).
 *
 * <p>Never starts a story, never claims a session and never names anything: the server validates the
 * sender, level, both ids, distance and that MCA is interacting with this pair, rate-limits it, and
 * answers with a {@link TownsteadSpecialActionsS2C} carrying the same {@link #request()}. A query the
 * server will not answer (forged, stale, out of range, too frequent) gets no reply at all, so it cannot
 * be used to learn whether an entity exists.
 *
 * <p>Wire: {@code dimension:ResourceLocation (≤256 bytes), subject:UUID, runtimeId:VarInt,
 * request:i64}.
 */
public record InteractionRouteQueryC2S(@Nullable ResourceLocation dimension, UUID subject, int runtimeId,
                                       long request) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<InteractionRouteQueryC2S> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(
                    McaConversations.MOD_ID, "interaction_route_query"));

    public static final StreamCodec<FriendlyByteBuf, InteractionRouteQueryC2S> STREAM_CODEC =
            StreamCodec.of((buffer, message) -> encode(message, buffer), InteractionRouteQueryC2S::decode);

    static void encode(InteractionRouteQueryC2S message, FriendlyByteBuf buffer) {
        buffer.writeUtf(message.dimension == null ? "" : message.dimension.toString(),
                TownsteadSpecialActionsS2C.MAX_DIMENSION_BYTES);
        buffer.writeUUID(message.subject);
        buffer.writeVarInt(message.runtimeId);
        buffer.writeLong(message.request);
    }

    static InteractionRouteQueryC2S decode(FriendlyByteBuf buffer) {
        ResourceLocation dimension = ResourceLocation.tryParse(
                buffer.readUtf(TownsteadSpecialActionsS2C.MAX_DIMENSION_BYTES));
        UUID subject = buffer.readUUID();
        int runtimeId = buffer.readVarInt();
        long request = buffer.readLong();
        return new InteractionRouteQueryC2S(dimension, subject, runtimeId, request);
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
