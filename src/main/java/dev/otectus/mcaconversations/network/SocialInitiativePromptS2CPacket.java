package dev.otectus.mcaconversations.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/** Protocol 7 packet 19: subtle HUD/chat initiative prompt when a villager initiates a gentle approach. */
public record SocialInitiativePromptS2CPacket(
        UUID villagerId,
        int entityId,
        String initiativeKindKey,
        String promptTranslationKey) {

    private static final int MAX_STR = 128;

    public SocialInitiativePromptS2CPacket {
        initiativeKindKey = clamp(initiativeKindKey);
        promptTranslationKey = clamp(promptTranslationKey);
    }

    private static String clamp(String s) {
        if (s == null) return "";
        return s.length() <= MAX_STR ? s : s.substring(0, MAX_STR);
    }

    static void encode(SocialInitiativePromptS2CPacket m, FriendlyByteBuf buf) {
        buf.writeUUID(m.villagerId());
        buf.writeVarInt(m.entityId());
        buf.writeUtf(m.initiativeKindKey(), MAX_STR);
        buf.writeUtf(m.promptTranslationKey(), MAX_STR);
    }

    static SocialInitiativePromptS2CPacket decode(FriendlyByteBuf buf) {
        return new SocialInitiativePromptS2CPacket(
                buf.readUUID(),
                buf.readVarInt(),
                buf.readUtf(MAX_STR),
                buf.readUtf(MAX_STR));
    }

    static void handle(SocialInitiativePromptS2CPacket message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ConversationsNetwork.socialSink().socialInitiativePrompt(message)));
        ctx.setPacketHandled(true);
    }
}
