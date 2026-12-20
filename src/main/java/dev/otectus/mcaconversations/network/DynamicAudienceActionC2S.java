package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.conversation.DynamicAudienceService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * Protocol 11 (ID 29, C2S): open/refresh, switch category, check operation receipt, or close the dynamic
 * conversational governance audience attached to an active villager conversation.
 */
public record DynamicAudienceActionC2S(
        ConversationRef ref,
        Action action,
        String arg) {

    public static final int MAX_ARG = 128;

    public enum Action {
        OPEN,
        CATEGORY,
        CHECK,
        CLOSE
    }

    public DynamicAudienceActionC2S {
        ref = ref == null ? ConversationRef.NONE : ref;
        Objects.requireNonNull(action, "action");
        arg = arg == null ? "" : (arg.length() <= MAX_ARG ? arg : arg.substring(0, MAX_ARG));
    }

    public static void encode(DynamicAudienceActionC2S msg, FriendlyByteBuf buf) {
        ConversationRef.write(buf, msg.ref());
        buf.writeEnum(msg.action());
        buf.writeUtf(msg.arg(), MAX_ARG);
    }

    public static DynamicAudienceActionC2S decode(FriendlyByteBuf buf) {
        ConversationRef ref = ConversationRef.read(buf);
        Action action = buf.readEnum(Action.class);
        String arg = buf.readUtf(MAX_ARG);
        return new DynamicAudienceActionC2S(ref, action, arg);
    }

    public static void handle(DynamicAudienceActionC2S msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> {
            ServerPlayer sender = context.getSender();
            if (sender != null) {
                DynamicAudienceService.handleAction(sender, msg);
            }
        });
        context.setPacketHandled(true);
    }
}
