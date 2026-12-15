package dev.otectus.mcaconversations.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Protocol 7 packet 21: client sync carrying 6-audience prose standing summaries, non-nagging
 * return-summary cards, player quiet/DND state, and active shared-activity micro-choice IDs.
 */
public record SocialRunecraftSyncS2CPacket(
        List<StandingSummaryEntry> standingEntries,
        List<ReturnCardEntry> returnCards,
        boolean doNotDisturb,
        boolean quietHoursOnly,
        List<String> mutedSettlements,
        List<String> activeMicroChoiceIds) {

    public static final int MAX_LIST_ITEMS = 64;

    public record StandingSummaryEntry(
            String audienceKey,
            String bandKey,
            String reasonKey) {
    }

    public record ReturnCardEntry(
            String cardId,
            String proseLine,
            long recordedDay) {
    }

    public SocialRunecraftSyncS2CPacket {
        standingEntries = standingEntries == null ? List.of() : List.copyOf(standingEntries);
        returnCards = returnCards == null ? List.of() : List.copyOf(returnCards);
        mutedSettlements = mutedSettlements == null ? List.of() : List.copyOf(mutedSettlements);
        activeMicroChoiceIds = activeMicroChoiceIds == null ? List.of() : List.copyOf(activeMicroChoiceIds);
    }

    static void encode(SocialRunecraftSyncS2CPacket m, FriendlyByteBuf buf) {
        buf.writeVarInt(Math.min(MAX_LIST_ITEMS, m.standingEntries().size()));
        int sCount = 0;
        for (StandingSummaryEntry s : m.standingEntries()) {
            if (sCount++ >= MAX_LIST_ITEMS) break;
            buf.writeUtf(s.audienceKey(), 64);
            buf.writeUtf(s.bandKey(), 64);
            buf.writeUtf(s.reasonKey(), 128);
        }
        buf.writeVarInt(Math.min(MAX_LIST_ITEMS, m.returnCards().size()));
        int rCount = 0;
        for (ReturnCardEntry c : m.returnCards()) {
            if (rCount++ >= MAX_LIST_ITEMS) break;
            buf.writeUtf(c.cardId(), 128);
            buf.writeUtf(c.proseLine(), 256);
            buf.writeVarLong(c.recordedDay());
        }
        buf.writeBoolean(m.doNotDisturb());
        buf.writeBoolean(m.quietHoursOnly());
        buf.writeVarInt(Math.min(MAX_LIST_ITEMS, m.mutedSettlements().size()));
        int mCount = 0;
        for (String settlement : m.mutedSettlements()) {
            if (mCount++ >= MAX_LIST_ITEMS) break;
            buf.writeUtf(settlement, 64);
        }
        buf.writeVarInt(Math.min(MAX_LIST_ITEMS, m.activeMicroChoiceIds().size()));
        int aCount = 0;
        for (String choiceId : m.activeMicroChoiceIds()) {
            if (aCount++ >= MAX_LIST_ITEMS) break;
            buf.writeUtf(choiceId, 64);
        }
    }

    static SocialRunecraftSyncS2CPacket decode(FriendlyByteBuf buf) {
        int sSize = Math.min(MAX_LIST_ITEMS, Math.max(0, buf.readVarInt()));
        List<StandingSummaryEntry> standing = new ArrayList<>(sSize);
        for (int i = 0; i < sSize; i++) {
            standing.add(new StandingSummaryEntry(buf.readUtf(64), buf.readUtf(64), buf.readUtf(128)));
        }
        int rSize = Math.min(MAX_LIST_ITEMS, Math.max(0, buf.readVarInt()));
        List<ReturnCardEntry> cards = new ArrayList<>(rSize);
        for (int i = 0; i < rSize; i++) {
            cards.add(new ReturnCardEntry(buf.readUtf(128), buf.readUtf(256), buf.readVarLong()));
        }
        boolean dnd = buf.readBoolean();
        boolean quietHours = buf.readBoolean();
        int mSize = Math.min(MAX_LIST_ITEMS, Math.max(0, buf.readVarInt()));
        List<String> muted = new ArrayList<>(mSize);
        for (int i = 0; i < mSize; i++) {
            muted.add(buf.readUtf(64));
        }
        int aSize = Math.min(MAX_LIST_ITEMS, Math.max(0, buf.readVarInt()));
        List<String> choices = new ArrayList<>(aSize);
        for (int i = 0; i < aSize; i++) {
            choices.add(buf.readUtf(64));
        }
        return new SocialRunecraftSyncS2CPacket(standing, cards, dnd, quietHours, muted, choices);
    }

    static void handle(SocialRunecraftSyncS2CPacket message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ctx.enqueueWork(() -> ConversationsNetwork.socialSink().syncRunecraftSocial(message));
        ctx.setPacketHandled(true);
    }
}
