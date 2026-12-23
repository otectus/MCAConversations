package dev.otectus.mcaconversations.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Protocol 7+ packet 15: requests the client to open its restrained social journal screen. */
public record OpenSocialJournalS2CPacket(int initialTab) {

    public static final int MAX_TAB_INDEX = 4;

    public OpenSocialJournalS2CPacket {
        initialTab = Math.max(0, Math.min(MAX_TAB_INDEX, initialTab));
    }

    static void encode(OpenSocialJournalS2CPacket message, FriendlyByteBuf buf) {
        buf.writeVarInt(message.initialTab());
    }

    static OpenSocialJournalS2CPacket decode(FriendlyByteBuf buf) {
        return new OpenSocialJournalS2CPacket(buf.readVarInt());
    }

    static void handle(OpenSocialJournalS2CPacket message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ConversationsNetwork.socialSink().openSocialJournal(message)));
        ctx.setPacketHandled(true);
    }
}
