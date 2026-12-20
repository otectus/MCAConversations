package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;
import java.util.UUID;

/**
 * Protocol 11 (ID 28, C2S): submits one opaque server-minted choice handle for the named active discussion.
 * Never carries executable authority, raw commands, or freeform SQL/target overrides.
 */
public record DynamicAudienceSelectC2S(
        ConversationRef ref,
        long pageRevision,
        UUID choiceHandle,
        String optionalInput) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<DynamicAudienceSelectC2S> TYPE = new CustomPacketPayload.Type<>(
            ResourceLocation.fromNamespaceAndPath(McaConversations.MOD_ID, "dynamic_audience_select"));
    public static final StreamCodec<FriendlyByteBuf, DynamicAudienceSelectC2S> STREAM_CODEC =
            StreamCodec.of((buf, msg) -> encode(msg, buf), DynamicAudienceSelectC2S::decode);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static final int MAX_INPUT = 256;

    public DynamicAudienceSelectC2S {
        ref = ref == null ? ConversationRef.NONE : ref;
        Objects.requireNonNull(choiceHandle, "choiceHandle");
        optionalInput = optionalInput == null ? ""
                : (optionalInput.length() <= MAX_INPUT ? optionalInput : optionalInput.substring(0, MAX_INPUT));
    }

    public static void encode(DynamicAudienceSelectC2S msg, FriendlyByteBuf buf) {
        ConversationRef.write(buf, msg.ref());
        buf.writeVarLong(msg.pageRevision());
        buf.writeUUID(msg.choiceHandle());
        buf.writeUtf(msg.optionalInput(), MAX_INPUT);
    }

    public static DynamicAudienceSelectC2S decode(FriendlyByteBuf buf) {
        ConversationRef ref = ConversationRef.read(buf);
        long rev = buf.readVarLong();
        UUID choice = buf.readUUID();
        String input = buf.readUtf(MAX_INPUT);
        return new DynamicAudienceSelectC2S(ref, rev, choice, input);
    }
}
