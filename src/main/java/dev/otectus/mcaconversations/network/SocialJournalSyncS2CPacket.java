package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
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
 * Protocol 12 packet 16: synchronizes revisioned, request-correlated, paginated, strictly disclosed
 * social journal entries, open/recent invitations, and delivered correspondence within a real
 * serialized UTF-8 byte budget ({@link #MAX_ENCODED_BYTES}). Never carries hidden numeric
 * personality scores or undisclosed secrets.
 */
public record SocialJournalSyncS2CPacket(
        long syncRevision,
        long requestId,
        int pageIndex,
        int pageCount,
        int invitesPageIndex,
        int invitesPageCount,
        int lettersPageIndex,
        int lettersPageCount,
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
    /** Shared page cap aligned across builder, encoder, decoder, and screen (J02). */
    public static final int MAX_PAGES = 256;
    public static final int MAX_TAGS_PER_NOTE = 16;
    /** Real serialized FriendlyByteBuf payload cap so multilingual/emoji journals stay well below 32 KiB. */
    public static final int MAX_ENCODED_BYTES = 24_576;
    private static final int MAX_STR = 128;

    /** Backwards-compatible 13-argument constructor (protocol 11 shape: requestId=0, single invites/letters page). */
    public SocialJournalSyncS2CPacket(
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
            List<LetterEntry> letters) {
        this(syncRevision, 0L, pageIndex, pageCount, 0, 1, 0, 1,
                knownCount, friendsCount, familyCount, professionalCount,
                pendingInvitations, unreadLetters, lastUpdatedDay, notes, invitations, letters);
    }

    /** Backwards-compatible 10-argument constructor defaulting revision=0, requestId=0, page=0/1. */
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
        this(0L, 0L, 0, 1, 0, 1, 0, 1,
                knownCount, friendsCount, familyCount, professionalCount,
                pendingInvitations, unreadLetters, lastUpdatedDay, notes, invitations, letters);
    }

    public SocialJournalSyncS2CPacket {
        requestId = Math.max(0L, requestId);
        pageCount = Math.max(1, Math.min(MAX_PAGES, pageCount));
        pageIndex = Math.max(0, Math.min(pageCount - 1, pageIndex));
        invitesPageCount = Math.max(1, Math.min(MAX_PAGES, invitesPageCount));
        invitesPageIndex = Math.max(0, Math.min(invitesPageCount - 1, invitesPageIndex));
        lettersPageCount = Math.max(1, Math.min(MAX_PAGES, lettersPageCount));
        lettersPageIndex = Math.max(0, Math.min(lettersPageCount - 1, lettersPageIndex));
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

        /** Real serialized byte size on the wire. */
        public int estimatedEncodedBytes() {
            return measureNoteBytes(this);
        }

        /**
         * Ensures a single oversized entry (for example, 16 max-length emoji tags across 4 lists)
         * fits within {@code maxBytes} by trimming non-essential prose fields while never altering
         * {@code villagerId} or {@code relationshipLabelKey}.
         */
        public NoteEntry fitWithinByteBudget(int maxBytes) {
            if (maxBytes <= 0 || measureNoteBytes(this) <= maxBytes) {
                return this;
            }
            List<String> mems = new ArrayList<>(memoryKeys);
            List<String> miles = new ArrayList<>(milestoneKeys);
            List<String> fam = new ArrayList<>(familyLinks);
            List<String> ints = new ArrayList<>(interests);
            String amb = disclosedAmbition;
            String sett = settlementName;
            String name = displayName;
            String prof = profession;

            NoteEntry candidate = this;
            while (measureNoteBytes(candidate) > maxBytes) {
                if (!mems.isEmpty()) {
                    mems.remove(mems.size() - 1);
                } else if (!miles.isEmpty()) {
                    miles.remove(miles.size() - 1);
                } else if (!fam.isEmpty()) {
                    fam.remove(fam.size() - 1);
                } else if (!ints.isEmpty()) {
                    ints.remove(ints.size() - 1);
                } else if (!amb.isEmpty()) {
                    amb = trimUtf8Half(amb);
                } else if (!sett.isEmpty()) {
                    sett = trimUtf8Half(sett);
                } else if (prof.length() > 16) {
                    prof = trimUtf8Half(prof);
                } else if (name.length() > 16) {
                    name = trimUtf8Half(name);
                } else {
                    break;
                }
                candidate = new NoteEntry(
                        villagerId, name, prof, sett, relationshipLabelKey, amb,
                        ints, fam, mems, miles, firstMetDay, lastSpokenDay, deceased);
            }
            return candidate;
        }
    }

    public record InviteEntry(
            UUID invitationId,
            UUID issuerVillagerId,
            String issuerName,
            String kindKey,
            String stateKey,
            String settlementName,
            String locationHint,
            long issuedDay,
            long expiryDay,
            boolean strictCommitment,
            String noteKey) {

        /** Backwards-compatible 9-arg constructor (Protocol 12 shape without issuerName/locationHint). */
        public InviteEntry(
                UUID invitationId,
                UUID issuerVillagerId,
                String kindKey,
                String stateKey,
                String settlementName,
                long issuedDay,
                long expiryDay,
                boolean strictCommitment,
                String noteKey) {
            this(invitationId, issuerVillagerId, "", kindKey, stateKey, settlementName, "",
                    issuedDay, expiryDay, strictCommitment, noteKey);
        }

        public InviteEntry {
            issuerName = clampStr(issuerName);
            kindKey = clampStr(kindKey);
            stateKey = clampStr(stateKey);
            settlementName = clampStr(settlementName);
            locationHint = clampStr(locationHint);
            noteKey = clampStr(noteKey);
        }

        public int estimatedEncodedBytes() {
            return measureInviteBytes(this);
        }

        public InviteEntry fitWithinByteBudget(int maxBytes) {
            if (maxBytes <= 0 || measureInviteBytes(this) <= maxBytes) {
                return this;
            }
            String issuer = issuerName;
            String sett = settlementName;
            String loc = locationHint;
            String note = noteKey;
            InviteEntry candidate = this;
            while (measureInviteBytes(candidate) > maxBytes) {
                if (!note.isEmpty()) {
                    note = trimUtf8Half(note);
                } else if (!loc.isEmpty()) {
                    loc = trimUtf8Half(loc);
                } else if (!sett.isEmpty()) {
                    sett = trimUtf8Half(sett);
                } else if (issuer.length() > 16) {
                    issuer = trimUtf8Half(issuer);
                } else {
                    break;
                }
                candidate = new InviteEntry(
                        invitationId, issuerVillagerId, issuer, kindKey, stateKey, sett, loc,
                        issuedDay, expiryDay, strictCommitment, note);
            }
            return candidate;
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
            String replyKey,
            boolean hasAttachment,
            boolean attachmentClaimed,
            boolean lateEligible) {

        /** Backwards-compatible 10-arg constructor for existing tests/callers. */
        public LetterEntry(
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
            this(letterId, senderVillagerId, senderName, kindKey, subjectKey, bodyKey,
                    settlementName, sentDay, read, replyKey, false, false, false);
        }

        public LetterEntry {
            senderName = clampStr(senderName);
            kindKey = clampStr(kindKey);
            subjectKey = clampStr(subjectKey);
            bodyKey = clampStr(bodyKey);
            settlementName = clampStr(settlementName);
            replyKey = clampStr(replyKey);
        }

        public int estimatedEncodedBytes() {
            return measureLetterBytes(this);
        }

        public LetterEntry fitWithinByteBudget(int maxBytes) {
            if (maxBytes <= 0 || measureLetterBytes(this) <= maxBytes) {
                return this;
            }
            String sett = settlementName;
            String sender = senderName;
            LetterEntry candidate = this;
            while (measureLetterBytes(candidate) > maxBytes) {
                if (!sett.isEmpty()) {
                    sett = trimUtf8Half(sett);
                } else if (sender.length() > 16) {
                    sender = trimUtf8Half(sender);
                } else {
                    break;
                }
                candidate = new LetterEntry(
                        letterId, senderVillagerId, sender, kindKey, subjectKey, bodyKey,
                        sett, sentDay, read, replyKey, hasAttachment, attachmentClaimed, lateEligible);
            }
            return candidate;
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

    private static String trimUtf8Half(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        if (raw.length() <= 1) {
            return "";
        }
        int end = raw.length() / 2;
        if (end > 0 && Character.isHighSurrogate(raw.charAt(end - 1))) {
            end--;
        }
        return raw.substring(0, Math.max(0, end));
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

    // --- Real wire-size measurement using the exact encoder methods ------------------------------

    public static int measureEncodedBytes(SocialJournalSyncS2CPacket packet) {
        ByteBuf raw = Unpooled.buffer(256);
        try {
            FriendlyByteBuf buf = new FriendlyByteBuf(raw);
            encode(buf, packet);
            return buf.readableBytes();
        } finally {
            raw.release();
        }
    }

    public static int measureNoteBytes(NoteEntry note) {
        ByteBuf raw = Unpooled.buffer(128);
        try {
            FriendlyByteBuf buf = new FriendlyByteBuf(raw);
            writeNote(buf, note);
            return buf.readableBytes();
        } finally {
            raw.release();
        }
    }

    public static int measureInviteBytes(InviteEntry invite) {
        ByteBuf raw = Unpooled.buffer(96);
        try {
            FriendlyByteBuf buf = new FriendlyByteBuf(raw);
            writeInvite(buf, invite);
            return buf.readableBytes();
        } finally {
            raw.release();
        }
    }

    public static int measureLetterBytes(LetterEntry letter) {
        ByteBuf raw = Unpooled.buffer(128);
        try {
            FriendlyByteBuf buf = new FriendlyByteBuf(raw);
            writeLetter(buf, letter);
            return buf.readableBytes();
        } finally {
            raw.release();
        }
    }

    public static int measureHeaderBytes(
            long syncRevision,
            long requestId,
            int pageIndex,
            int pageCount,
            int invitesPageIndex,
            int invitesPageCount,
            int lettersPageIndex,
            int lettersPageCount,
            int knownCount,
            int friendsCount,
            int familyCount,
            int professionalCount,
            int pendingInvitations,
            int unreadLetters,
            long lastUpdatedDay) {
        ByteBuf raw = Unpooled.buffer(64);
        try {
            FriendlyByteBuf buf = new FriendlyByteBuf(raw);
            writeHeader(buf, syncRevision, requestId, pageIndex, pageCount,
                    invitesPageIndex, invitesPageCount, lettersPageIndex, lettersPageCount,
                    knownCount, friendsCount, familyCount, professionalCount,
                    pendingInvitations, unreadLetters, lastUpdatedDay);
            // Reserve worst-case list-size varints (3 * 5 bytes).
            return buf.readableBytes() + 15;
        } finally {
            raw.release();
        }
    }

    public static void encode(FriendlyByteBuf buf, SocialJournalSyncS2CPacket m) {
        writeHeader(buf,
                m.syncRevision(), m.requestId(),
                m.pageIndex(), m.pageCount(),
                m.invitesPageIndex(), m.invitesPageCount(),
                m.lettersPageIndex(), m.lettersPageCount(),
                m.knownCount(), m.friendsCount(), m.familyCount(), m.professionalCount(),
                m.pendingInvitations(), m.unreadLetters(), m.lastUpdatedDay());

        buf.writeVarInt(m.notes().size());
        for (NoteEntry n : m.notes()) {
            writeNote(buf, n);
        }

        buf.writeVarInt(m.invitations().size());
        for (InviteEntry i : m.invitations()) {
            writeInvite(buf, i);
        }

        buf.writeVarInt(m.letters().size());
        for (LetterEntry l : m.letters()) {
            writeLetter(buf, l);
        }
    }

    private static void writeHeader(
            FriendlyByteBuf buf,
            long syncRevision,
            long requestId,
            int pageIndex,
            int pageCount,
            int invitesPageIndex,
            int invitesPageCount,
            int lettersPageIndex,
            int lettersPageCount,
            int knownCount,
            int friendsCount,
            int familyCount,
            int professionalCount,
            int pendingInvitations,
            int unreadLetters,
            long lastUpdatedDay) {
        buf.writeVarLong(syncRevision);
        buf.writeVarLong(requestId);
        buf.writeVarInt(pageIndex);
        buf.writeVarInt(pageCount);
        buf.writeVarInt(invitesPageIndex);
        buf.writeVarInt(invitesPageCount);
        buf.writeVarInt(lettersPageIndex);
        buf.writeVarInt(lettersPageCount);
        buf.writeVarInt(knownCount);
        buf.writeVarInt(friendsCount);
        buf.writeVarInt(familyCount);
        buf.writeVarInt(professionalCount);
        buf.writeVarInt(pendingInvitations);
        buf.writeVarInt(unreadLetters);
        buf.writeVarLong(lastUpdatedDay);
    }

    private static void writeNote(FriendlyByteBuf buf, NoteEntry n) {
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

    private static void writeInvite(FriendlyByteBuf buf, InviteEntry i) {
        buf.writeUUID(i.invitationId());
        buf.writeUUID(i.issuerVillagerId());
        buf.writeUtf(i.issuerName(), MAX_STR);
        buf.writeUtf(i.kindKey(), MAX_STR);
        buf.writeUtf(i.stateKey(), MAX_STR);
        buf.writeUtf(i.settlementName(), MAX_STR);
        buf.writeUtf(i.locationHint(), MAX_STR);
        buf.writeVarLong(i.issuedDay());
        buf.writeVarLong(i.expiryDay());
        buf.writeBoolean(i.strictCommitment());
        buf.writeUtf(i.noteKey(), MAX_STR);
    }

    private static void writeLetter(FriendlyByteBuf buf, LetterEntry l) {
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
        buf.writeBoolean(l.hasAttachment());
        buf.writeBoolean(l.attachmentClaimed());
        buf.writeBoolean(l.lateEligible());
    }

    public static SocialJournalSyncS2CPacket decode(FriendlyByteBuf buf) {
        long revision = buf.readVarLong();
        long requestId = buf.readVarLong();
        if (requestId < 0L) {
            throw new DecoderException("invalid journal requestId: " + requestId);
        }
        int pageIndex = buf.readVarInt();
        int pageCount = buf.readVarInt();
        validatePageBounds("notes", pageIndex, pageCount);
        int invitesPageIndex = buf.readVarInt();
        int invitesPageCount = buf.readVarInt();
        validatePageBounds("invitations", invitesPageIndex, invitesPageCount);
        int lettersPageIndex = buf.readVarInt();
        int lettersPageCount = buf.readVarInt();
        validatePageBounds("letters", lettersPageIndex, lettersPageCount);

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
                    buf.readUtf(MAX_STR),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean()));
        }

        return new SocialJournalSyncS2CPacket(
                revision, requestId,
                pageIndex, pageCount,
                invitesPageIndex, invitesPageCount,
                lettersPageIndex, lettersPageCount,
                known, friends, family, prof, pendingInv, unread, updated,
                notes, invites, letters);
    }

    private static void validatePageBounds(String collection, int pageIndex, int pageCount) {
        if (pageCount < 1 || pageCount > MAX_PAGES || pageIndex < 0 || pageIndex >= pageCount) {
            throw new DecoderException("invalid journal " + collection + " page metadata: "
                    + pageIndex + "/" + pageCount);
        }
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
