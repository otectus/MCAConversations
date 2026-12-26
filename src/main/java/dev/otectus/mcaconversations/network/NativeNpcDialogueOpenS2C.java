package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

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
        List<ChoiceView> choices) implements CustomPacketPayload {

    public record ChoiceView(String choiceId, String labelKey, boolean enabled, boolean onCooldown) {
        public ChoiceView {
            DialogueLimits.check("choiceId", choiceId, DialogueLimits.ID);
            DialogueLimits.check("labelKey", labelKey, DialogueLimits.KEY);
            if (choiceId.isBlank() || labelKey.isBlank()) throw new IllegalArgumentException("Blank dialogue choice");
        }
    }

    public static final CustomPacketPayload.Type<NativeNpcDialogueOpenS2C> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(
                    McaConversations.MOD_ID, "native_npc_dialogue_open"));

    public static final StreamCodec<FriendlyByteBuf, NativeNpcDialogueOpenS2C> STREAM_CODEC =
            StreamCodec.of(NativeNpcDialogueOpenS2C::encode, NativeNpcDialogueOpenS2C::decode);

    public NativeNpcDialogueOpenS2C {
        speakerName = DialogueLimits.displayName(speakerName);
        roleBadgeKey = roleBadgeKey == null ? "" : roleBadgeKey;
        nodeId = nodeId == null ? "root" : nodeId;
        promptKey = promptKey == null ? "" : promptKey;
        replyKey = replyKey == null ? "" : replyKey;
        choices = choices == null ? List.of() : List.copyOf(choices);
        DialogueLimits.check("nodeId", nodeId, DialogueLimits.ID);
        DialogueLimits.check("promptKey", promptKey, DialogueLimits.KEY);
        DialogueLimits.check("replyKey", replyKey, DialogueLimits.KEY);
        DialogueLimits.check("roleBadgeKey", roleBadgeKey, DialogueLimits.KEY);
        if (choices.size() > DialogueLimits.CHOICES
                || choices.stream().map(ChoiceView::choiceId).distinct().count() != choices.size()) {
            throw new IllegalArgumentException("Too many or duplicate dialogue choices");
        }
    }

    public static void encode(FriendlyByteBuf buf, NativeNpcDialogueOpenS2C msg) {
        buf.writeUUID(msg.sessionId);
        buf.writeVarInt(msg.entityId);
        buf.writeUUID(msg.entityUuid);
        buf.writeUtf(msg.speakerName, DialogueLimits.KEY);
        buf.writeUtf(msg.roleBadgeKey, DialogueLimits.KEY);
        buf.writeUtf(msg.nodeId, DialogueLimits.ID);
        buf.writeVarInt(msg.revision);
        buf.writeUtf(msg.promptKey, DialogueLimits.KEY);
        buf.writeUtf(msg.replyKey, DialogueLimits.KEY);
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
        String speakerName = buf.readUtf(DialogueLimits.KEY);
        String roleBadgeKey = buf.readUtf(DialogueLimits.KEY);
        String nodeId = buf.readUtf(DialogueLimits.ID);
        int revision = buf.readVarInt();
        String promptKey = buf.readUtf(DialogueLimits.KEY);
        String replyKey = buf.readUtf(DialogueLimits.KEY);
        boolean hasBack = buf.readBoolean();
        int count = buf.readVarInt();
        if (count < 0 || count > DialogueLimits.CHOICES) {
            throw new io.netty.handler.codec.DecoderException("Invalid NativeNpcDialogueOpenS2C choice count: " + count);
        }
        List<ChoiceView> choices = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String cid = buf.readUtf(DialogueLimits.ID);
            String label = buf.readUtf(DialogueLimits.KEY);
            boolean enabled = buf.readBoolean();
            boolean onCooldown = buf.readBoolean();
            choices.add(new ChoiceView(cid, label, enabled, onCooldown));
        }
        return new NativeNpcDialogueOpenS2C(
                sessionId, entityId, entityUuid, speakerName, roleBadgeKey,
                nodeId, revision, promptKey, replyKey, hasBack, choices);
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
