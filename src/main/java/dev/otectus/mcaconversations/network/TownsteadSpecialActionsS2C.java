package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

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
        boolean canOpenCareerTree) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<TownsteadSpecialActionsS2C> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(
                    McaConversations.MOD_ID, "townstead_special_actions"));

    public static final StreamCodec<FriendlyByteBuf, TownsteadSpecialActionsS2C> STREAM_CODEC =
            StreamCodec.of(TownsteadSpecialActionsS2C::encode, TownsteadSpecialActionsS2C::decode);

    public TownsteadSpecialActionsS2C {
        storyId = storyId == null ? "" : storyId;
        storyLabel = storyLabel == null ? "" : storyLabel;
    }

    static void encode(FriendlyByteBuf buffer, TownsteadSpecialActionsS2C message) {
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

    public boolean hasStory() {
        return !storyId.isBlank() || !storyLabel.isBlank();
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
