package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Protocol 7 packet 16: synchronizes strictly disclosed social journal entries, open invitations,
 * and delivered correspondence. Never carries hidden numeric personality scores or undisclosed secrets.
 */
public record SocialJournalSyncS2CPacket(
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
    private static final int MAX_STR = 128;

    public SocialJournalSyncS2CPacket {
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
            interests = interests == null ? List.of() : List.copyOf(interests);
            familyLinks = familyLinks == null ? List.of() : List.copyOf(familyLinks);
            memoryKeys = memoryKeys == null ? List.of() : List.copyOf(memoryKeys);
            milestoneKeys = milestoneKeys == null ? List.of() : List.copyOf(milestoneKeys);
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

    private static String clampStr(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.length() <= MAX_STR ? raw : raw.substring(0, MAX_STR);
    }

    private static void encode(FriendlyByteBuf buf, SocialJournalSyncS2CPacket m) {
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

    static SocialJournalSyncS2CPacket decode(FriendlyByteBuf buf) {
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
