package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.FriendlyByteBuf;

/**
 * "Remind me later", or "stop showing me this villager's signals" (handoff §5.7, §8.2).
 *
 * <p>A cosmetic preference and nothing more. The server checks that the token is one it currently
 * offers to <em>this</em> player, rate-limits the request and bounds what it may do; a snooze hides
 * one offer for the configured interval and keeps its novelty, and a mute hides one villager's signals
 * for this player until cleared. Neither touches a relationship, a quest, a grievance or another
 * player's signals, and an unknown or stale token is ignored.
 */
public record AttentionSnoozeC2S(long token, Mode mode) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<AttentionSnoozeC2S> TYPE = new CustomPacketPayload.Type<>(
            ResourceLocation.fromNamespaceAndPath(McaConversations.MOD_ID, "attention_snooze"));
    public static final StreamCodec<FriendlyByteBuf, AttentionSnoozeC2S> STREAM_CODEC =
            StreamCodec.of(AttentionSnoozeC2S::encode, AttentionSnoozeC2S::decode);

    public enum Mode {
        /** Hide this offer for the configured snooze interval; it stays new. */
        SNOOZE,
        /** Hide every signal from this villager for this player until cleared. */
        MUTE_VILLAGER
    }

    public AttentionSnoozeC2S {
        if (mode == null) {
            throw new IllegalArgumentException("snooze mode required");
        }
    }

    static void encode(FriendlyByteBuf buffer, AttentionSnoozeC2S message) {
        buffer.writeLong(message.token());
        buffer.writeEnum(message.mode());
    }

    static AttentionSnoozeC2S decode(FriendlyByteBuf buffer) {
        long token = buffer.readLong();
        return new AttentionSnoozeC2S(token, buffer.readEnum(Mode.class));
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
