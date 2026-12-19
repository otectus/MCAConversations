package dev.otectus.mcaconversations.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import javax.annotation.Nullable;
import java.util.UUID;
import java.util.function.Supplier;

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
                                       long request) {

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

    static void handle(InteractionRouteQueryC2S message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer sender = context.getSender();
            if (sender != null && message.dimension != null && message.runtimeId >= 0 && message.request > 0) {
                dev.otectus.mcaconversations.compat.TownsteadSpecialActions.onQuery(sender, message.dimension,
                        message.subject, message.runtimeId, message.request);
            }
        });
        context.setPacketHandled(true);
    }
}
