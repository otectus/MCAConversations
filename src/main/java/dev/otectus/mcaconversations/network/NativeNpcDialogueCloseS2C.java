package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * Server-to-client close notification for a scoped native NPC dialogue session (Protocol 8).
 */
public record NativeNpcDialogueCloseS2C(
        UUID sessionId,
        String reasonKey,
        String finalReplyKey,
        String speakerName) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<NativeNpcDialogueCloseS2C> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(
                    McaConversations.MOD_ID, "native_npc_dialogue_close"));

    public static final StreamCodec<FriendlyByteBuf, NativeNpcDialogueCloseS2C> STREAM_CODEC =
            StreamCodec.of(NativeNpcDialogueCloseS2C::encode, NativeNpcDialogueCloseS2C::decode);

    public NativeNpcDialogueCloseS2C {
        reasonKey = reasonKey == null ? "" : reasonKey;
        finalReplyKey = finalReplyKey == null ? "" : finalReplyKey;
        speakerName = speakerName == null ? "" : speakerName;
    }

    public static void encode(FriendlyByteBuf buf, NativeNpcDialogueCloseS2C msg) {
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

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
