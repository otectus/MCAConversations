package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** Protocol 7 packet 20: lightweight activity progress update for shared social activities. */
public record SocialActivityHudS2CPacket(
        UUID sessionId,
        String activityId,
        String stateKey,
        int progressSteps,
        int targetSteps) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SocialActivityHudS2CPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(
                    McaConversations.MOD_ID, "social_activity_hud"));

    public static final StreamCodec<FriendlyByteBuf, SocialActivityHudS2CPacket> STREAM_CODEC =
            StreamCodec.of(SocialActivityHudS2CPacket::encode, SocialActivityHudS2CPacket::decode);

    private static final int MAX_STR = 128;

    public SocialActivityHudS2CPacket {
        activityId = clamp(activityId);
        stateKey = clamp(stateKey);
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private static String clamp(String s) {
        if (s == null) return "";
        return s.length() <= MAX_STR ? s : s.substring(0, MAX_STR);
    }

    private static void encode(FriendlyByteBuf buf, SocialActivityHudS2CPacket m) {
        buf.writeUUID(m.sessionId());
        buf.writeUtf(m.activityId(), MAX_STR);
        buf.writeUtf(m.stateKey(), MAX_STR);
        buf.writeVarInt(m.progressSteps());
        buf.writeVarInt(m.targetSteps());
    }

    private static SocialActivityHudS2CPacket decode(FriendlyByteBuf buf) {
        return new SocialActivityHudS2CPacket(
                buf.readUUID(),
                buf.readUtf(MAX_STR),
                buf.readUtf(MAX_STR),
                buf.readVarInt(),
                buf.readVarInt());
    }
}
