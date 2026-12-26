package dev.otectus.mcaconversations.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Protocol 11 (ID 30, S2C): retires the dynamic conversational governance state for one named discussion.
 */
public record DynamicAudienceClearS2C(
        ConversationRef ref,
        long pageRevision,
        String reason) {

    public static final int MAX_REASON = 64;

    public DynamicAudienceClearS2C {
        ref = ref == null ? ConversationRef.NONE : ref;
        reason = reason == null ? "" : (reason.length() <= MAX_REASON ? reason : reason.substring(0, MAX_REASON));
    }

    public static void encode(DynamicAudienceClearS2C msg, FriendlyByteBuf buf) {
        ConversationRef.write(buf, msg.ref());
        buf.writeVarLong(msg.pageRevision());
        buf.writeUtf(msg.reason(), MAX_REASON);
    }

    public static DynamicAudienceClearS2C decode(FriendlyByteBuf buf) {
        return new DynamicAudienceClearS2C(
                ConversationRef.read(buf),
                buf.readVarLong(),
                buf.readUtf(MAX_REASON));
    }

    public static void handle(DynamicAudienceClearS2C msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(
                net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> ConversationsNetwork.dynamicAudienceSink().onClear(msg)));
        context.setPacketHandled(true);
    }
}
