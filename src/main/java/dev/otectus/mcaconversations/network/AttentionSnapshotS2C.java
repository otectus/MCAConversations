package dev.otectus.mcaconversations.network;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * The authoritative replacement of one player's attention signals (handoff §8.2): sent after login,
 * after a world change, and whenever the server decides a resync is cheaper than a delta. Everything
 * the client held before is dropped and replaced by exactly these entries.
 */
public record AttentionSnapshotS2C(long epoch, long revision, List<AttentionEntry> entries) {

    public static final int MAX_ENTRIES = 64;

    public AttentionSnapshotS2C {
        entries = List.copyOf(entries);
        if (entries.size() > MAX_ENTRIES || revision < 0) {
            throw new IllegalArgumentException("malformed attention snapshot");
        }
    }

    static void encode(AttentionSnapshotS2C message, FriendlyByteBuf buffer) {
        buffer.writeVarLong(message.epoch());
        buffer.writeVarLong(message.revision());
        buffer.writeVarInt(message.entries().size());
        message.entries().forEach(entry -> entry.write(buffer));
    }

    static AttentionSnapshotS2C decode(FriendlyByteBuf buffer) {
        long epoch = buffer.readVarLong();
        long revision = buffer.readVarLong();
        int count = buffer.readVarInt();
        if (count < 0 || count > MAX_ENTRIES) {
            throw new DecoderException("invalid attention snapshot size: " + count);
        }
        List<AttentionEntry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            entries.add(AttentionEntry.read(buffer));
        }
        return new AttentionSnapshotS2C(epoch, revision, entries);
    }

    static void handle(AttentionSnapshotS2C message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ConversationsNetwork.presentationSink().attentionSnapshot(message)));
        context.setPacketHandled(true);
    }
}
