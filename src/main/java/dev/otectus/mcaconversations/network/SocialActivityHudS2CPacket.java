package dev.otectus.mcaconversations.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/** Protocol 7 packet 20: lightweight activity progress update for shared social activities. */
public record SocialActivityHudS2CPacket(
        UUID sessionId,
        String activityId,
        String stateKey,
        int progressSteps,
        int targetSteps) {

    private static final int MAX_STR = 128;

    public SocialActivityHudS2CPacket {
        activityId = clamp(activityId);
        stateKey = clamp(stateKey);
    }

    private static String clamp(String s) {
        if (s == null) return "";
        return s.length() <= MAX_STR ? s : s.substring(0, MAX_STR);
    }

    static void encode(SocialActivityHudS2CPacket m, FriendlyByteBuf buf) {
        buf.writeUUID(m.sessionId());
        buf.writeUtf(m.activityId(), MAX_STR);
        buf.writeUtf(m.stateKey(), MAX_STR);
        buf.writeVarInt(m.progressSteps());
        buf.writeVarInt(m.targetSteps());
    }

    static SocialActivityHudS2CPacket decode(FriendlyByteBuf buf) {
        return new SocialActivityHudS2CPacket(
                buf.readUUID(),
                buf.readUtf(MAX_STR),
                buf.readUtf(MAX_STR),
                buf.readVarInt(),
                buf.readVarInt());
    }

    static void handle(SocialActivityHudS2CPacket message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ConversationsNetwork.socialSink().socialActivityHud(message)));
        ctx.setPacketHandled(true);
    }
}
