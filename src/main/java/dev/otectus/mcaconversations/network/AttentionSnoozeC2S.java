package dev.otectus.mcaconversations.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * "Remind me later", or "stop showing me this villager's signals" (handoff §5.7, §8.2).
 *
 * <p>A cosmetic preference and nothing more. The server checks that the token is one it currently
 * offers to <em>this</em> player, rate-limits the request and bounds what it may do; a snooze hides
 * one offer for the configured interval and keeps its novelty, and a mute hides one villager's signals
 * for this player until cleared. Neither touches a relationship, a quest, a grievance or another
 * player's signals, and an unknown or stale token is ignored.
 */
public record AttentionSnoozeC2S(long token, Mode mode) {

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

    static void encode(AttentionSnoozeC2S message, FriendlyByteBuf buffer) {
        buffer.writeLong(message.token());
        buffer.writeEnum(message.mode());
    }

    static AttentionSnoozeC2S decode(FriendlyByteBuf buffer) {
        long token = buffer.readLong();
        return new AttentionSnoozeC2S(token, buffer.readEnum(Mode.class));
    }

    static void handle(AttentionSnoozeC2S message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer sender = context.getSender();
            if (sender != null) {
                dev.otectus.mcaconversations.attention.AttentionService.onSnoozeRequest(sender, message.token(),
                        message.mode() == Mode.MUTE_VILLAGER);
            }
        });
        context.setPacketHandled(true);
    }
}
