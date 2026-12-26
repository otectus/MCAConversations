package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * Client-to-server selection (or clean close) for a scoped native NPC dialogue session (Protocol 8).
 */
public record NativeNpcDialogueSelectC2S(
        UUID sessionId,
        int revision,
        String choiceId,
        boolean closeOnly) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<NativeNpcDialogueSelectC2S> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(
                    McaConversations.MOD_ID, "native_npc_dialogue_select"));

    public static final StreamCodec<FriendlyByteBuf, NativeNpcDialogueSelectC2S> STREAM_CODEC =
            StreamCodec.of(NativeNpcDialogueSelectC2S::encode, NativeNpcDialogueSelectC2S::decode);

    public NativeNpcDialogueSelectC2S {
        choiceId = choiceId == null ? "" : choiceId;
        DialogueLimits.check("choiceId", choiceId, DialogueLimits.ID);
    }

    public static void encode(FriendlyByteBuf buf, NativeNpcDialogueSelectC2S msg) {
        buf.writeUUID(msg.sessionId);
        buf.writeVarInt(msg.revision);
        buf.writeUtf(msg.choiceId, DialogueLimits.ID);
        buf.writeBoolean(msg.closeOnly);
    }

    public static NativeNpcDialogueSelectC2S decode(FriendlyByteBuf buf) {
        UUID sessionId = buf.readUUID();
        int revision = buf.readVarInt();
        String choiceId = buf.readUtf(DialogueLimits.ID);
        boolean closeOnly = buf.readBoolean();
        return new NativeNpcDialogueSelectC2S(sessionId, revision, choiceId, closeOnly);
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
