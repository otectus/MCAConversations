package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Protocol 13 packet 21: client sync carrying 6-audience prose standing summaries (with settlement
 * context and personal-trust separation flag), structured localized return-summary cards, player
 * quiet/DND state, and active shared-activity micro-choice IDs.
 */
public record SocialRunecraftSyncS2CPacket(
        List<StandingSummaryEntry> standingEntries,
        List<ReturnCardEntry> returnCards,
        boolean doNotDisturb,
        boolean quietHoursOnly,
        List<String> mutedSettlements,
        List<String> activeMicroChoiceIds,
        String activeSettlementName) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SocialRunecraftSyncS2CPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(
                    McaConversations.MOD_ID, "social_runecraft_sync"));

    public static final StreamCodec<FriendlyByteBuf, SocialRunecraftSyncS2CPacket> STREAM_CODEC =
            StreamCodec.of(SocialRunecraftSyncS2CPacket::encode, SocialRunecraftSyncS2CPacket::decode);

    public static final int MAX_LIST_ITEMS = 64;

    /** Backwards-compatible 6-arg constructor (Protocol 12 shape without activeSettlementName). */
    public SocialRunecraftSyncS2CPacket(
            List<StandingSummaryEntry> standingEntries,
            List<ReturnCardEntry> returnCards,
            boolean doNotDisturb,
            boolean quietHoursOnly,
            List<String> mutedSettlements,
            List<String> activeMicroChoiceIds) {
        this(standingEntries, returnCards, doNotDisturb, quietHoursOnly,
                mutedSettlements, activeMicroChoiceIds, "");
    }

    public record StandingSummaryEntry(
            String audienceKey,
            String bandKey,
            String reasonKey,
            boolean confidentialTrustSeparated) {

        /** Backwards-compatible 3-arg constructor. */
        public StandingSummaryEntry(String audienceKey, String bandKey, String reasonKey) {
            this(audienceKey, bandKey, reasonKey, false);
        }

        public StandingSummaryEntry {
            audienceKey = safeStr(audienceKey, 64);
            bandKey = safeStr(bandKey, 64);
            reasonKey = safeStr(reasonKey, 128);
        }
    }

    public record ReturnCardEntry(
            String cardId,
            String proseLine,
            long recordedDay,
            String templateKey,
            String actorLabel,
            String settlementLabel,
            String detailKey) {

        /** Backwards-compatible 3-arg constructor. */
        public ReturnCardEntry(String cardId, String proseLine, long recordedDay) {
            this(cardId, proseLine, recordedDay, "", "", "", "");
        }

        public ReturnCardEntry {
            cardId = safeStr(cardId, 128);
            proseLine = safeStr(proseLine, 256);
            templateKey = safeStr(templateKey, 128);
            actorLabel = safeStr(actorLabel, 96);
            settlementLabel = safeStr(settlementLabel, 96);
            detailKey = safeStr(detailKey, 128);
        }
    }

    public SocialRunecraftSyncS2CPacket {
        standingEntries = standingEntries == null ? List.of() : List.copyOf(standingEntries);
        returnCards = returnCards == null ? List.of() : List.copyOf(returnCards);
        mutedSettlements = mutedSettlements == null ? List.of() : List.copyOf(mutedSettlements);
        activeMicroChoiceIds = activeMicroChoiceIds == null ? List.of() : List.copyOf(activeMicroChoiceIds);
        activeSettlementName = safeStr(activeSettlementName, 96);
    }

    private static String safeStr(String raw, int max) {
        if (raw == null) {
            return "";
        }
        return raw.length() <= max ? raw : raw.substring(0, max);
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private static void encode(FriendlyByteBuf buf, SocialRunecraftSyncS2CPacket m) {
        buf.writeVarInt(Math.min(MAX_LIST_ITEMS, m.standingEntries().size()));
        int sCount = 0;
        for (StandingSummaryEntry s : m.standingEntries()) {
            if (sCount++ >= MAX_LIST_ITEMS) break;
            buf.writeUtf(s.audienceKey(), 64);
            buf.writeUtf(s.bandKey(), 64);
            buf.writeUtf(s.reasonKey(), 128);
            buf.writeBoolean(s.confidentialTrustSeparated());
        }
        buf.writeVarInt(Math.min(MAX_LIST_ITEMS, m.returnCards().size()));
        int rCount = 0;
        for (ReturnCardEntry c : m.returnCards()) {
            if (rCount++ >= MAX_LIST_ITEMS) break;
            buf.writeUtf(c.cardId(), 128);
            buf.writeUtf(c.proseLine(), 256);
            buf.writeVarLong(c.recordedDay());
            buf.writeUtf(c.templateKey(), 128);
            buf.writeUtf(c.actorLabel(), 96);
            buf.writeUtf(c.settlementLabel(), 96);
            buf.writeUtf(c.detailKey(), 128);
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
        buf.writeUtf(m.activeSettlementName(), 96);
    }

    private static int readBoundedCount(FriendlyByteBuf buf, String label) {
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_LIST_ITEMS) {
            throw new io.netty.handler.codec.DecoderException(
                    "Invalid SocialRunecraftSyncS2CPacket " + label + " count: " + count);
        }
        return count;
    }

    private static SocialRunecraftSyncS2CPacket decode(FriendlyByteBuf buf) {
        int sSize = readBoundedCount(buf, "standing");
        List<StandingSummaryEntry> standing = new ArrayList<>(sSize);
        for (int i = 0; i < sSize; i++) {
            standing.add(new StandingSummaryEntry(
                    buf.readUtf(64), buf.readUtf(64), buf.readUtf(128), buf.readBoolean()));
        }
        int rSize = readBoundedCount(buf, "returnCards");
        List<ReturnCardEntry> cards = new ArrayList<>(rSize);
        for (int i = 0; i < rSize; i++) {
            cards.add(new ReturnCardEntry(
                    buf.readUtf(128), buf.readUtf(256), buf.readVarLong(),
                    buf.readUtf(128), buf.readUtf(96), buf.readUtf(96), buf.readUtf(128)));
        }
        boolean dnd = buf.readBoolean();
        boolean quietHours = buf.readBoolean();
        int mSize = readBoundedCount(buf, "mutedSettlements");
        List<String> muted = new ArrayList<>(mSize);
        for (int i = 0; i < mSize; i++) {
            muted.add(buf.readUtf(64));
        }
        int aSize = readBoundedCount(buf, "activeMicroChoiceIds");
        List<String> choices = new ArrayList<>(aSize);
        for (int i = 0; i < aSize; i++) {
            choices.add(buf.readUtf(64));
        }
        String settlementName = buf.readUtf(96);
        return new SocialRunecraftSyncS2CPacket(standing, cards, dnd, quietHours, muted, choices, settlementName);
    }
}
