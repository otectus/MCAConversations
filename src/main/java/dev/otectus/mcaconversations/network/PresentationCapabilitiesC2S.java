package dev.otectus.mcaconversations.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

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
                                          boolean signals) {

    /** The presentation revision this build speaks. */
    public static final int REVISION = 1;

    static void encode(PresentationCapabilitiesC2S message, FriendlyByteBuf buffer) {
        buffer.writeVarInt(message.presentationRevision());
        buffer.writeLong(message.manifestDigest());
        buffer.writeBoolean(message.gestures());
        buffer.writeBoolean(message.signals());
    }

    static PresentationCapabilitiesC2S decode(FriendlyByteBuf buffer) {
        return new PresentationCapabilitiesC2S(buffer.readVarInt(), buffer.readLong(), buffer.readBoolean(),
                buffer.readBoolean());
    }

    static void handle(PresentationCapabilitiesC2S message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer sender = context.getSender();
            if (sender != null) {
                PresentationPreferences.record(sender.getUUID(), message);
            }
        });
        context.setPacketHandled(true);
    }
}
