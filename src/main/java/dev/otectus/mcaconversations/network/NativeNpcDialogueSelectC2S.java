package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.compat.supernatural.native_dialogue.NativeNpcDialogueService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Client-to-server selection (or clean close) for a scoped native NPC dialogue session (Protocol 8).
 */
public record NativeNpcDialogueSelectC2S(
        UUID sessionId,
        int revision,
        String choiceId,
        boolean closeOnly) {

    public NativeNpcDialogueSelectC2S {
        choiceId = choiceId == null ? "" : choiceId;
        DialogueLimits.check("choiceId", choiceId, DialogueLimits.ID);
    }

    public static void encode(NativeNpcDialogueSelectC2S msg, FriendlyByteBuf buf) {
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

    static void handle(NativeNpcDialogueSelectC2S message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer sender = context.getSender();
            if (sender != null) {
                NativeNpcDialogueService.handleSelect(
                        sender, message.sessionId(), message.revision(),
                        message.choiceId(), message.closeOnly());
            }
        });
        context.setPacketHandled(true);
    }
}
