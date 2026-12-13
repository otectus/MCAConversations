package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** Protocol 7 packet 19: subtle HUD/chat initiative prompt when a villager initiates a gentle approach. */
public record SocialInitiativePromptS2CPacket(
        UUID villagerId,
        int entityId,
        String initiativeKindKey,
        String promptTranslationKey) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SocialInitiativePromptS2CPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(
                    McaConversations.MOD_ID, "social_initiative_prompt"));

    public static final StreamCodec<FriendlyByteBuf, SocialInitiativePromptS2CPacket> STREAM_CODEC =
            StreamCodec.of(SocialInitiativePromptS2CPacket::encode, SocialInitiativePromptS2CPacket::decode);

    private static final int MAX_STR = 128;

    public SocialInitiativePromptS2CPacket {
        initiativeKindKey = clamp(initiativeKindKey);
        promptTranslationKey = clamp(promptTranslationKey);
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private static String clamp(String s) {
        if (s == null) return "";
        return s.length() <= MAX_STR ? s : s.substring(0, MAX_STR);
    }

    private static void encode(FriendlyByteBuf buf, SocialInitiativePromptS2CPacket m) {
        buf.writeUUID(m.villagerId());
        buf.writeVarInt(m.entityId());
        buf.writeUtf(m.initiativeKindKey(), MAX_STR);
        buf.writeUtf(m.promptTranslationKey(), MAX_STR);
    }

    private static SocialInitiativePromptS2CPacket decode(FriendlyByteBuf buf) {
        return new SocialInitiativePromptS2CPacket(
                buf.readUUID(),
                buf.readVarInt(),
                buf.readUtf(MAX_STR),
                buf.readUtf(MAX_STR));
    }
}
