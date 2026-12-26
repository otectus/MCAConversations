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
        speakerName = DialogueLimits.displayName(speakerName);
        DialogueLimits.check("reasonKey", reasonKey, DialogueLimits.KEY);
        DialogueLimits.check("finalReplyKey", finalReplyKey, DialogueLimits.KEY);
    }

    public static void encode(NativeNpcDialogueCloseS2C msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.sessionId);
        buf.writeUtf(msg.reasonKey, DialogueLimits.KEY);
        buf.writeUtf(msg.finalReplyKey, DialogueLimits.KEY);
        buf.writeUtf(msg.speakerName, DialogueLimits.KEY);
    }

    public static NativeNpcDialogueCloseS2C decode(FriendlyByteBuf buf) {
        UUID sessionId = buf.readUUID();
        String reasonKey = buf.readUtf(DialogueLimits.KEY);
        String finalReplyKey = buf.readUtf(DialogueLimits.KEY);
        String speakerName = buf.readUtf(DialogueLimits.KEY);
        return new NativeNpcDialogueCloseS2C(sessionId, reasonKey, finalReplyKey, speakerName);
    }

    static void handle(NativeNpcDialogueCloseS2C message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ConversationsNetwork.sink().nativeDialogueClose(message)));
        context.setPacketHandled(true);
    }
}
