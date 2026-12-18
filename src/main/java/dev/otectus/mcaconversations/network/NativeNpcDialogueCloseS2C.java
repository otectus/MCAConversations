package dev.otectus.mcaconversations.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Server-to-client close notification for a scoped native NPC dialogue session (Protocol 8).
 */
public record NativeNpcDialogueCloseS2C(
        UUID sessionId,
        String reasonKey,
        String finalReplyKey,
        String speakerName) {

    public NativeNpcDialogueCloseS2C {
        reasonKey = reasonKey == null ? "" : reasonKey;
        finalReplyKey = finalReplyKey == null ? "" : finalReplyKey;
        speakerName = speakerName == null ? "" : speakerName;
    }

    public static void encode(NativeNpcDialogueCloseS2C msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.sessionId);
        buf.writeUtf(msg.reasonKey, 128);
        buf.writeUtf(msg.finalReplyKey, 128);
        buf.writeUtf(msg.speakerName, 128);
    }

    public static NativeNpcDialogueCloseS2C decode(FriendlyByteBuf buf) {
        UUID sessionId = buf.readUUID();
        String reasonKey = buf.readUtf(128);
        String finalReplyKey = buf.readUtf(128);
        String speakerName = buf.readUtf(128);
        return new NativeNpcDialogueCloseS2C(sessionId, reasonKey, finalReplyKey, speakerName);
    }

    static void handle(NativeNpcDialogueCloseS2C message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ConversationsNetwork.sink().nativeDialogueClose(message)));
        context.setPacketHandled(true);
    }
}
