package dev.otectus.mcaconversations.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Server-validated Townstead special actions (Persona identity, active Townstead story offer,
 * on-duty Scribe career tree eligibility) available for the current MCA villager interaction.
 */
public record TownsteadSpecialActionsS2C(
        UUID villagerId,
        int entityId,
        boolean persona,
        String storyId,
        String storyLabel,
        boolean canOpenCareerTree) {

    public TownsteadSpecialActionsS2C {
        storyId = storyId == null ? "" : storyId;
        storyLabel = storyLabel == null ? "" : storyLabel;
    }

    static void encode(TownsteadSpecialActionsS2C message, FriendlyByteBuf buffer) {
        buffer.writeUUID(message.villagerId);
        buffer.writeVarInt(message.entityId);
        buffer.writeBoolean(message.persona);
        buffer.writeUtf(message.storyId, 128);
        buffer.writeUtf(message.storyLabel, 256);
        buffer.writeBoolean(message.canOpenCareerTree);
    }

    static TownsteadSpecialActionsS2C decode(FriendlyByteBuf buffer) {
        UUID villagerId = buffer.readUUID();
        int entityId = buffer.readVarInt();
        boolean persona = buffer.readBoolean();
        String storyId = buffer.readUtf(128);
        String storyLabel = buffer.readUtf(256);
        boolean career = buffer.readBoolean();
        return new TownsteadSpecialActionsS2C(villagerId, entityId, persona, storyId, storyLabel, career);
    }

    static void handle(TownsteadSpecialActionsS2C message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ConversationsNetwork.sink().townsteadActions(message)));
        context.setPacketHandled(true);
    }

    public boolean hasStory() {
        return !storyId.isBlank() || !storyLabel.isBlank();
    }
}
