package dev.otectus.mcaconversations.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Opens or updates the scoped native NPC dialogue UI (Protocol 8) for eligible non-MCA
 * Vampirism Hunters/Vampires and human-form Werewolves.
 */
public record NativeNpcDialogueOpenS2C(
        UUID sessionId,
        int entityId,
        UUID entityUuid,
        String speakerName,
        String roleBadgeKey,
        String nodeId,
        int revision,
        String promptKey,
        String replyKey,
        boolean hasBack,
        List<ChoiceView> choices) {

    public record ChoiceView(String choiceId, String labelKey, boolean enabled, boolean onCooldown) {
    }

    public NativeNpcDialogueOpenS2C {
        speakerName = speakerName == null ? "" : speakerName;
        roleBadgeKey = roleBadgeKey == null ? "" : roleBadgeKey;
        nodeId = nodeId == null ? "root" : nodeId;
        promptKey = promptKey == null ? "" : promptKey;
        replyKey = replyKey == null ? "" : replyKey;
        choices = choices == null ? List.of() : List.copyOf(choices);
    }

    public static void encode(NativeNpcDialogueOpenS2C msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.sessionId);
        buf.writeVarInt(msg.entityId);
        buf.writeUUID(msg.entityUuid);
        buf.writeUtf(msg.speakerName, 128);
        buf.writeUtf(msg.roleBadgeKey, 128);
        buf.writeUtf(msg.nodeId, 64);
        buf.writeVarInt(msg.revision);
        buf.writeUtf(msg.promptKey, 128);
        buf.writeUtf(msg.replyKey, 128);
        buf.writeBoolean(msg.hasBack);
        buf.writeVarInt(msg.choices.size());
        for (ChoiceView choice : msg.choices) {
            buf.writeUtf(choice.choiceId(), 64);
            buf.writeUtf(choice.labelKey(), 128);
            buf.writeBoolean(choice.enabled());
            buf.writeBoolean(choice.onCooldown());
        }
    }

    public static NativeNpcDialogueOpenS2C decode(FriendlyByteBuf buf) {
        UUID sessionId = buf.readUUID();
        int entityId = buf.readVarInt();
        UUID entityUuid = buf.readUUID();
        String speakerName = buf.readUtf(128);
        String roleBadgeKey = buf.readUtf(128);
        String nodeId = buf.readUtf(64);
        int revision = buf.readVarInt();
        String promptKey = buf.readUtf(128);
        String replyKey = buf.readUtf(128);
        boolean hasBack = buf.readBoolean();
        int count = Math.min(buf.readVarInt(), 32);
        List<ChoiceView> choices = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String cid = buf.readUtf(64);
            String label = buf.readUtf(128);
            boolean enabled = buf.readBoolean();
            boolean onCooldown = buf.readBoolean();
            choices.add(new ChoiceView(cid, label, enabled, onCooldown));
        }
        return new NativeNpcDialogueOpenS2C(
                sessionId, entityId, entityUuid, speakerName, roleBadgeKey,
                nodeId, revision, promptKey, replyKey, hasBack, choices);
    }

    static void handle(NativeNpcDialogueOpenS2C message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ConversationsNetwork.sink().nativeDialogueOpen(message)));
        context.setPacketHandled(true);
    }
}
