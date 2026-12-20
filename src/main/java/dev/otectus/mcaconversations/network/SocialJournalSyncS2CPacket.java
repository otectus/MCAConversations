package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Protocol 10 packet 16: synchronizes revisioned, paginated, strictly disclosed social journal
 * entries, open invitations, and delivered correspondence. Never carries hidden numeric personality
 * scores or undisclosed secrets.
 */
public record SocialJournalSyncS2CPacket(
        long syncRevision,
        int pageIndex,
        int pageCount,
        int knownCount,
        int friendsCount,
        int familyCount,
        int professionalCount,
        int pendingInvitations,
        int unreadLetters,
        long lastUpdatedDay,
        List<NoteEntry> notes,
        List<InviteEntry> invitations,
        List<LetterEntry> letters) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SocialJournalSyncS2CPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(
                    McaConversations.MOD_ID, "social_journal_sync"));

    public static final StreamCodec<FriendlyByteBuf, SocialJournalSyncS2CPacket> STREAM_CODEC =
            StreamCodec.of(SocialJournalSyncS2CPacket::encode, SocialJournalSyncS2CPacket::decode);

    public static final int MAX_NOTES = 128;
    public static final int MAX_INVITES = 64;
    public static final int MAX_LETTERS = 64;
    public static final int MAX_TAGS_PER_NOTE = 16;
    /** Soft UTF-8 encoded payload budget so multilingual/emoji journals stay well below 32 KiB. */
    public static final int MAX_ENCODED_BYTES = 24_576;
    private static final int MAX_STR = 128;

    /** Backwards-compatible 10-argument constructor defaulting revision=0, page=0/1. */
    public SocialJournalSyncS2CPacket(
            int knownCount,
            int friendsCount,
            int familyCount,
            int professionalCount,
            int pendingInvitations,
            int unreadLetters,
            long lastUpdatedDay,
            List<NoteEntry> notes,
            List<InviteEntry> invitations,
            List<LetterEntry> letters) {
        this(0L, 0, 1, knownCount, friendsCount, familyCount, professionalCount,
                pendingInvitations, unreadLetters, lastUpdatedDay, notes, invitations, letters);
    }

    public SocialJournalSyncS2CPacket {
        pageIndex = Math.max(0, pageIndex);
        pageCount = Math.max(1, pageCount);
        if (pageIndex >= pageCount) {
            pageIndex = pageCount - 1;
        }
        notes = notes == null ? List.of() : List.copyOf(notes);
        invitations = invitations == null ? List.of() : List.copyOf(invitations);
        letters = letters == null ? List.of() : List.copyOf(letters);
        if (notes.size() > MAX_NOTES || invitations.size() > MAX_INVITES || letters.size() > MAX_LETTERS) {
            throw new IllegalArgumentException("social journal sync exceeds packet bounds");
        }
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public record NoteEntry(
            UUID villagerId,
            String displayName,
            String profession,
            String settlementName,
            String relationshipLabelKey,
            String disclosedAmbition,
            List<String> interests,
            List<String> familyLinks,
            List<String> memoryKeys,
            List<String> milestoneKeys,
            long firstMetDay,
            long lastSpokenDay,
            boolean deceased) {

        public NoteEntry {
            displayName = clampStr(displayName);
            profession = clampStr(profession);
            settlementName = clampStr(settlementName);
            relationshipLabelKey = clampStr(relationshipLabelKey);
            disclosedAmbition = clampStr(disclosedAmbition);
            interests = clampList(interests);
            familyLinks = clampList(familyLinks);
            memoryKeys = clampList(memoryKeys);
            milestoneKeys = clampList(milestoneKeys);
        }

        /** Conservative UTF-8 encoded byte estimate used by server pagination. */
        public int estimatedEncodedBytes() {
            int bytes = 16 + 16 + 1;
            bytes += utfBytes(displayName) + utfBytes(profession) + utfBytes(settlementName)
                    + utfBytes(relationshipLabelKey) + utfBytes(disclosedAmbition);
            bytes += listBytes(interests) + listBytes(familyLinks)
                    + listBytes(memoryKeys) + listBytes(milestoneKeys);
            return bytes;
        }
    }

    public record InviteEntry(
            UUID invitationId,
            UUID issuerVillagerId,
            String kindKey,
            String stateKey,
            String settlementName,
            long issuedDay,
            long expiryDay,
            boolean strictCommitment,
            String noteKey) {

        public InviteEntry {
            kindKey = clampStr(kindKey);
            stateKey = clampStr(stateKey);
            settlementName = clampStr(settlementName);
            noteKey = clampStr(noteKey);
        }
    }

    public record LetterEntry(
            UUID letterId,
            UUID senderVillagerId,
            String senderName,
            String kindKey,
            String subjectKey,
            String bodyKey,
            String settlementName,
            long sentDay,
            boolean read,
            String replyKey) {

        public LetterEntry {
            senderName = clampStr(senderName);
            kindKey = clampStr(kindKey);
            subjectKey = clampStr(subjectKey);
            bodyKey = clampStr(bodyKey);
            settlementName = clampStr(settlementName);
            replyKey = clampStr(replyKey);
        }
    }

    /** Surrogate-pair-safe string clamp so supplementary characters (emoji/CJK ext) are never split. */
    public static String clampStr(String raw) {
        if (raw == null) {
            return "";
        }
        if (raw.length() <= MAX_STR) {
            return raw;
        }
        int end = MAX_STR;
        if (end > 0 && Character.isHighSurrogate(raw.charAt(end - 1))) {
            end--;
        }
        return raw.substring(0, end);
    }

    private static List<String> clampList(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        int cap = Math.min(raw.size(), MAX_TAGS_PER_NOTE);
        List<String> out = new ArrayList<>(cap);
        for (int i = 0; i < cap; i++) {
            out.add(clampStr(raw.get(i)));
        }
        return List.copyOf(out);
    }

    private static int utfBytes(String s) {
        return 4 + (s == null ? 0 : s.getBytes(StandardCharsets.UTF_8).length);
    }

    private static int listBytes(List<String> list) {
        int total = 4;
        for (String item : list) {
            total += utfBytes(item);
        }
        return total;
    }

    public static void encode(FriendlyByteBuf buf, SocialJournalSyncS2CPacket m) {
        buf.writeVarLong(m.syncRevision());
        buf.writeVarInt(m.pageIndex());
        buf.writeVarInt(m.pageCount());
        buf.writeVarInt(m.knownCount());
        buf.writeVarInt(m.friendsCount());
        buf.writeVarInt(m.familyCount());
        buf.writeVarInt(m.professionalCount());
        buf.writeVarInt(m.pendingInvitations());
        buf.writeVarInt(m.unreadLetters());
        buf.writeVarLong(m.lastUpdatedDay());

        buf.writeVarInt(m.notes().size());
        for (NoteEntry n : m.notes()) {
            buf.writeUUID(n.villagerId());
            buf.writeUtf(n.displayName(), MAX_STR);
            buf.writeUtf(n.profession(), MAX_STR);
            buf.writeUtf(n.settlementName(), MAX_STR);
            buf.writeUtf(n.relationshipLabelKey(), MAX_STR);
            buf.writeUtf(n.disclosedAmbition(), MAX_STR);
            writeStringList(buf, n.interests());
            writeStringList(buf, n.familyLinks());
            writeStringList(buf, n.memoryKeys());
            writeStringList(buf, n.milestoneKeys());
            buf.writeVarLong(n.firstMetDay());
            buf.writeVarLong(n.lastSpokenDay());
            buf.writeBoolean(n.deceased());
        }

        buf.writeVarInt(m.invitations().size());
        for (InviteEntry i : m.invitations()) {
            buf.writeUUID(i.invitationId());
            buf.writeUUID(i.issuerVillagerId());
            buf.writeUtf(i.kindKey(), MAX_STR);
            buf.writeUtf(i.stateKey(), MAX_STR);
            buf.writeUtf(i.settlementName(), MAX_STR);
            buf.writeVarLong(i.issuedDay());
            buf.writeVarLong(i.expiryDay());
            buf.writeBoolean(i.strictCommitment());
            buf.writeUtf(i.noteKey(), MAX_STR);
        }

        buf.writeVarInt(m.letters().size());
        for (LetterEntry l : m.letters()) {
            buf.writeUUID(l.letterId());
            buf.writeUUID(l.senderVillagerId());
            buf.writeUtf(l.senderName(), MAX_STR);
            buf.writeUtf(l.kindKey(), MAX_STR);
            buf.writeUtf(l.subjectKey(), MAX_STR);
            buf.writeUtf(l.bodyKey(), MAX_STR);
            buf.writeUtf(l.settlementName(), MAX_STR);
            buf.writeVarLong(l.sentDay());
            buf.writeBoolean(l.read());
            buf.writeUtf(l.replyKey(), MAX_STR);
        }
    }

    public static SocialJournalSyncS2CPacket decode(FriendlyByteBuf buf) {
        long revision = buf.readVarLong();
        int pageIndex = buf.readVarInt();
        int pageCount = buf.readVarInt();
        if (pageCount < 1 || pageCount > 64 || pageIndex < 0 || pageIndex >= pageCount) {
            throw new DecoderException("invalid journal page metadata: " + pageIndex + "/" + pageCount);
        }
        int known = buf.readVarInt();
        int friends = buf.readVarInt();
        int family = buf.readVarInt();
        int prof = buf.readVarInt();
        int pendingInv = buf.readVarInt();
        int unread = buf.readVarInt();
        long updated = buf.readVarLong();

        int noteCount = buf.readVarInt();
        if (noteCount < 0 || noteCount > MAX_NOTES) {
            throw new DecoderException("invalid noteCount: " + noteCount);
        }
        List<NoteEntry> notes = new ArrayList<>(noteCount);
        for (int i = 0; i < noteCount; i++) {
            notes.add(new NoteEntry(
                    buf.readUUID(),
                    buf.readUtf(MAX_STR),
                    buf.readUtf(MAX_STR),
                    buf.readUtf(MAX_STR),
                    buf.readUtf(MAX_STR),
                    buf.readUtf(MAX_STR),
                    readStringList(buf),
                    readStringList(buf),
                    readStringList(buf),
                    readStringList(buf),
                    buf.readVarLong(),
                    buf.readVarLong(),
                    buf.readBoolean()));
        }

        int invCount = buf.readVarInt();
        if (invCount < 0 || invCount > MAX_INVITES) {
            throw new DecoderException("invalid invCount: " + invCount);
        }
        List<InviteEntry> invites = new ArrayList<>(invCount);
        for (int i = 0; i < invCount; i++) {
            invites.add(new InviteEntry(
                    buf.readUUID(),
                    buf.readUUID(),
                    buf.readUtf(MAX_STR),
                    buf.readUtf(MAX_STR),
                    buf.readUtf(MAX_STR),
                    buf.readVarLong(),
                    buf.readVarLong(),
                    buf.readBoolean(),
                    buf.readUtf(MAX_STR)));
        }

        int letterCount = buf.readVarInt();
        if (letterCount < 0 || letterCount > MAX_LETTERS) {
            throw new DecoderException("invalid letterCount: " + letterCount);
        }
        List<LetterEntry> letters = new ArrayList<>(letterCount);
        for (int i = 0; i < letterCount; i++) {
            letters.add(new LetterEntry(
                    buf.readUUID(),
                    buf.readUUID(),
                    buf.readUtf(MAX_STR),
                    buf.readUtf(MAX_STR),
                    buf.readUtf(MAX_STR),
                    buf.readUtf(MAX_STR),
                    buf.readUtf(MAX_STR),
                    buf.readVarLong(),
                    buf.readBoolean(),
                    buf.readUtf(MAX_STR)));
        }

        return new SocialJournalSyncS2CPacket(
                revision, pageIndex, pageCount,
                known, friends, family, prof, pendingInv, unread, updated, notes, invites, letters);
    }

    private static void writeStringList(FriendlyByteBuf buf, List<String> list) {
        int cap = Math.min(list.size(), MAX_TAGS_PER_NOTE);
        buf.writeVarInt(cap);
        for (int i = 0; i < cap; i++) {
            buf.writeUtf(clampStr(list.get(i)), MAX_STR);
        }
    }

    private static List<String> readStringList(FriendlyByteBuf buf) {
        int size = buf.readVarInt();
        if (size < 0 || size > MAX_TAGS_PER_NOTE) {
            throw new DecoderException("invalid journal list length: " + size);
        }
        List<String> out = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            out.add(buf.readUtf(MAX_STR));
        }
        return List.copyOf(out);
    }
}
