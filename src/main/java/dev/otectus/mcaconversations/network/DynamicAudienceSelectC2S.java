package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.conversation.DynamicAudienceService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Protocol 11 (ID 28, C2S): submits one opaque server-minted choice handle for the named active discussion.
 * Never carries executable authority, raw commands, or freeform SQL/target overrides.
 */
public record DynamicAudienceSelectC2S(
        ConversationRef ref,
        long pageRevision,
        UUID choiceHandle,
        String optionalInput) {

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

    public static void handle(DynamicAudienceSelectC2S msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> {
            ServerPlayer sender = context.getSender();
            if (sender != null) {
                DynamicAudienceService.handleSelect(sender, msg);
            }
        });
        context.setPacketHandled(true);
    }
}
