package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;

/**
 * The authoritative replacement of one player's attention signals (handoff §8.2): sent after login,
 * after a world change, and whenever the server decides a resync is cheaper than a delta. Everything
 * the client held before is dropped and replaced by exactly these entries.
 */
public record AttentionSnapshotS2C(long epoch, long revision, List<AttentionEntry> entries) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<AttentionSnapshotS2C> TYPE = new CustomPacketPayload.Type<>(
            ResourceLocation.fromNamespaceAndPath(McaConversations.MOD_ID, "attention_snapshot"));
    public static final StreamCodec<FriendlyByteBuf, AttentionSnapshotS2C> STREAM_CODEC =
            StreamCodec.of(AttentionSnapshotS2C::encode, AttentionSnapshotS2C::decode);

    public static final int MAX_ENTRIES = 64;

    public AttentionSnapshotS2C {
        entries = List.copyOf(entries);
        if (entries.size() > MAX_ENTRIES || revision < 0) {
            throw new IllegalArgumentException("malformed attention snapshot");
        }
    }

    static void encode(FriendlyByteBuf buffer, AttentionSnapshotS2C message) {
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

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
