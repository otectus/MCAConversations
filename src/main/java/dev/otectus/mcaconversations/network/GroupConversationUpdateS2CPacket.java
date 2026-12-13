package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Protocol 7 packet 18: informs clients of multi-participant conversation participants and active speaker. */
public record GroupConversationUpdateS2CPacket(
        UUID groupId,
        UUID activeSpeakerVillagerId,
        List<UUID> participantVillagerIds,
        String groupToneKey) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<GroupConversationUpdateS2CPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(
                    McaConversations.MOD_ID, "group_conversation_update"));

    public static final StreamCodec<FriendlyByteBuf, GroupConversationUpdateS2CPacket> STREAM_CODEC =
            StreamCodec.of(GroupConversationUpdateS2CPacket::encode, GroupConversationUpdateS2CPacket::decode);

    public static final int MAX_PARTICIPANTS = 8;
    private static final int MAX_STR = 64;

    public GroupConversationUpdateS2CPacket {
        participantVillagerIds = participantVillagerIds == null ? List.of() : List.copyOf(participantVillagerIds);
        groupToneKey = groupToneKey == null ? "casual" : (groupToneKey.length() <= MAX_STR ? groupToneKey : groupToneKey.substring(0, MAX_STR));
        if (participantVillagerIds.size() > MAX_PARTICIPANTS) {
            throw new IllegalArgumentException("too many group participants");
        }
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private static void encode(FriendlyByteBuf buf, GroupConversationUpdateS2CPacket m) {
        buf.writeUUID(m.groupId());
        buf.writeBoolean(m.activeSpeakerVillagerId() != null);
        if (m.activeSpeakerVillagerId() != null) {
            buf.writeUUID(m.activeSpeakerVillagerId());
        }
        buf.writeVarInt(m.participantVillagerIds().size());
        m.participantVillagerIds().forEach(buf::writeUUID);
        buf.writeUtf(m.groupToneKey(), MAX_STR);
    }

    private static GroupConversationUpdateS2CPacket decode(FriendlyByteBuf buf) {
        UUID groupId = buf.readUUID();
        UUID active = buf.readBoolean() ? buf.readUUID() : null;
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_PARTICIPANTS) {
            throw new DecoderException("invalid participant count: " + count);
        }
        List<UUID> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ids.add(buf.readUUID());
        }
        String tone = buf.readUtf(MAX_STR);
        return new GroupConversationUpdateS2CPacket(groupId, active, ids, tone);
    }
}
