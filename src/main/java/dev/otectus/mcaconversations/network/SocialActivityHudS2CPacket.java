package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;
import java.util.UUID;

/** Protocol 7 packet 20: lightweight activity progress update for shared social activities. */
public record SocialActivityHudS2CPacket(
        UUID sessionId,
        String activityId,
        String stateKey,
        int progressSteps,
        int targetSteps) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SocialActivityHudS2CPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(
                    McaConversations.MOD_ID, "social_activity_hud"));

    public static final StreamCodec<FriendlyByteBuf, SocialActivityHudS2CPacket> STREAM_CODEC =
            StreamCodec.of(SocialActivityHudS2CPacket::encode, SocialActivityHudS2CPacket::decode);

    private static final int MAX_STR = dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry.MAX_ACTIVITY_ID_LENGTH;

    public SocialActivityHudS2CPacket {
        DialogueLimits.check("activityId", activityId, MAX_STR);
        DialogueLimits.check("stateKey", stateKey, MAX_STR);
    }

    /** Packs {@code state} and optional {@code hostVillagerId} into {@link #stateKey} without changing Protocol 13 wire shape. */
    public static String encodeStateKey(String state, UUID hostVillagerId) {
        String base = state == null ? "" : state;
        return hostVillagerId == null ? base : base + "|" + hostVillagerId;
    }

    /** Lifecycle state without any host villager suffix ({@code active}, {@code completed}, {@code cancelled}, etc.). */
    public String lifecycleKey() {
        int sep = stateKey.indexOf('|');
        return sep >= 0 ? stateKey.substring(0, sep) : stateKey;
    }

    /** Canonical host villager UUID when encoded in {@link #stateKey}. */
    public Optional<UUID> hostVillagerId() {
        int sep = stateKey.indexOf('|');
        if (sep < 0 || sep + 1 >= stateKey.length()) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(stateKey.substring(sep + 1)));
        } catch (IllegalArgumentException ignored) {
            return Optional.empty();
        }
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private static void encode(FriendlyByteBuf buf, SocialActivityHudS2CPacket m) {
        buf.writeUUID(m.sessionId());
        buf.writeUtf(m.activityId(), MAX_STR);
        buf.writeUtf(m.stateKey(), MAX_STR);
        buf.writeVarInt(m.progressSteps());
        buf.writeVarInt(m.targetSteps());
    }

    private static SocialActivityHudS2CPacket decode(FriendlyByteBuf buf) {
        return new SocialActivityHudS2CPacket(
                buf.readUUID(),
                buf.readUtf(MAX_STR),
                buf.readUtf(MAX_STR),
                buf.readVarInt(),
                buf.readVarInt());
    }
}
