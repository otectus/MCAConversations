package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/**
 * Protocol 11 (ID 29, C2S): open/refresh, switch category, check operation receipt, or close the dynamic
 * conversational governance audience attached to an active villager conversation.
 */
public record DynamicAudienceActionC2S(
        ConversationRef ref,
        Action action,
        String arg) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<DynamicAudienceActionC2S> TYPE = new CustomPacketPayload.Type<>(
            ResourceLocation.fromNamespaceAndPath(McaConversations.MOD_ID, "dynamic_audience_action"));
    public static final StreamCodec<FriendlyByteBuf, DynamicAudienceActionC2S> STREAM_CODEC =
            StreamCodec.of((buf, msg) -> encode(msg, buf), DynamicAudienceActionC2S::decode);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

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
}
