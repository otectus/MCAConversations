package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Changes to one player's attention signals since the revision before this one (handoff §8.2). A
 * client that sees a revision gap or another epoch discards it and waits for the snapshot the server
 * sends on its next refresh; it never guesses.
 *
 * @param upserts  new or changed entries, replacing any entry for the same villager
 * @param removals villagers whose entry is gone
 */
public record AttentionDeltaS2C(long epoch, long revision, List<AttentionEntry> upserts, List<UUID> removals) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<AttentionDeltaS2C> TYPE = new CustomPacketPayload.Type<>(
            ResourceLocation.fromNamespaceAndPath(McaConversations.MOD_ID, "attention_delta"));
    public static final StreamCodec<FriendlyByteBuf, AttentionDeltaS2C> STREAM_CODEC =
            StreamCodec.of(AttentionDeltaS2C::encode, AttentionDeltaS2C::decode);

    public static final int MAX_CHANGES = 64;

    public AttentionDeltaS2C {
        upserts = List.copyOf(upserts);
        removals = List.copyOf(removals);
        if (upserts.size() > MAX_CHANGES || removals.size() > MAX_CHANGES || revision < 1) {
            throw new IllegalArgumentException("malformed attention delta");
        }
    }

    static void encode(FriendlyByteBuf buffer, AttentionDeltaS2C message) {
        buffer.writeVarLong(message.epoch());
        buffer.writeVarLong(message.revision());
        buffer.writeVarInt(message.upserts().size());
        message.upserts().forEach(entry -> entry.write(buffer));
        buffer.writeVarInt(message.removals().size());
        message.removals().forEach(buffer::writeUUID);
    }

    static AttentionDeltaS2C decode(FriendlyByteBuf buffer) {
        long epoch = buffer.readVarLong();
        long revision = buffer.readVarLong();
        int count = buffer.readVarInt();
        if (count < 0 || count > MAX_CHANGES) {
            throw new DecoderException("invalid attention delta size: " + count);
        }
        List<AttentionEntry> upserts = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            upserts.add(AttentionEntry.read(buffer));
        }
        int removed = buffer.readVarInt();
        if (removed < 0 || removed > MAX_CHANGES) {
            throw new DecoderException("invalid attention removal count: " + removed);
        }
        List<UUID> removals = new ArrayList<>(removed);
        for (int i = 0; i < removed; i++) {
            removals.add(buffer.readUUID());
        }
        if (revision < 1) {
            throw new DecoderException("invalid attention delta revision: " + revision);
        }
        return new AttentionDeltaS2C(epoch, revision, upserts, removals);
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
