package dev.otectus.mcaconversations.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/** Protocol 7 packet 20: lightweight activity progress update for shared social activities. */
public record SocialActivityHudS2CPacket(
        UUID sessionId,
        String activityId,
        String stateKey,
        int progressSteps,
        int targetSteps) {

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

    static void encode(SocialActivityHudS2CPacket m, FriendlyByteBuf buf) {
        buf.writeUUID(m.sessionId());
        buf.writeUtf(m.activityId(), MAX_STR);
        buf.writeUtf(m.stateKey(), MAX_STR);
        buf.writeVarInt(m.progressSteps());
        buf.writeVarInt(m.targetSteps());
    }

    static SocialActivityHudS2CPacket decode(FriendlyByteBuf buf) {
        return new SocialActivityHudS2CPacket(
                buf.readUUID(),
                buf.readUtf(MAX_STR),
                buf.readUtf(MAX_STR),
                buf.readVarInt(),
                buf.readVarInt());
    }

    static void handle(SocialActivityHudS2CPacket message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ConversationsNetwork.socialSink().socialActivityHud(message)));
        ctx.setPacketHandled(true);
    }
}
