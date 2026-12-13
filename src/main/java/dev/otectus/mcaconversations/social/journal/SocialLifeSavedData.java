package dev.otectus.mcaconversations.social.journal;

import dev.otectus.mcaconversations.social.correspondence.LetterRecord;
import dev.otectus.mcaconversations.social.information.InformationRecord;
import dev.otectus.mcaconversations.social.invitation.InvitationRecord;
import dev.otectus.mcaconversations.social.invitation.InvitationState;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Bounded per-world storage for Milestone IV social life state
 * ({@code data/mcaconversations_social_life.dat}): invitations, correspondence, provenance-tracked
 * information, and strictly disclosed player social-journal entries.
 */
public final class SocialLifeSavedData extends SavedData {

    private static final String DATA_NAME = "mcaconversations_social_life";
    public static final int MAX_INVITATIONS = 1024;
    public static final int MAX_LETTERS = 1024;
    public static final int MAX_INFORMATION = 512;
    public static final int MAX_PLAYERS_JOURNAL = 256;
    public static final int MAX_NOTES_PER_PLAYER = 256;

    private final Map<UUID, InvitationRecord> invitations = new LinkedHashMap<>();
    private final Map<UUID, LetterRecord> letters = new LinkedHashMap<>();
    private final Map<UUID, InformationRecord> information = new LinkedHashMap<>();
    private final Map<UUID, Map<UUID, DisclosedNpcNote>> disclosedJournals = new LinkedHashMap<>();
    private final Map<UUID, Long> lastJournalUpdateDay = new LinkedHashMap<>();

    private SocialLifeSavedData() {
    }

    public static SocialLifeSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(
                        SocialLifeSavedData::new,
                        (tag, registries) -> load(tag),
                        null),
                DATA_NAME);
    }

    public static SocialLifeSavedData createEmptyForTest() {
        return new SocialLifeSavedData();
    }

    // --- Invitations -----------------------------------------------------------------------------

    public Optional<InvitationRecord> invitation(UUID id) {
        return id == null ? Optional.empty() : Optional.ofNullable(invitations.get(id));
    }

    public List<InvitationRecord> allInvitations() {
        return List.copyOf(invitations.values());
    }

    public void putInvitation(InvitationRecord record) {
        if (record == null || record.invitationId() == null) {
            return;
        }
        if (!invitations.containsKey(record.invitationId()) && invitations.size() >= MAX_INVITATIONS) {
            evictInvitation();
        }
        invitations.put(record.invitationId(), record);
        setDirty();
    }

    private void evictInvitation() {
        for (Iterator<Map.Entry<UUID, InvitationRecord>> it = invitations.entrySet().iterator(); it.hasNext(); ) {
            if (it.next().getValue().state().isTerminal()) {
                it.remove();
                return;
            }
        }
        Iterator<UUID> it = invitations.keySet().iterator();
        if (it.hasNext()) {
            it.next();
            it.remove();
        }
    }

    // --- Correspondence --------------------------------------------------------------------------

    public Optional<LetterRecord> letter(UUID letterId) {
        return letterId == null ? Optional.empty() : Optional.ofNullable(letters.get(letterId));
    }

    public List<LetterRecord> allLetters() {
        return List.copyOf(letters.values());
    }

    public List<LetterRecord> lettersForPlayer(UUID playerId) {
        if (playerId == null) {
            return List.of();
        }
        List<LetterRecord> out = new ArrayList<>();
        for (LetterRecord rec : letters.values()) {
            if (playerId.equals(rec.recipientPlayerId())) {
                out.add(rec);
            }
        }
        return List.copyOf(out);
    }

    public int lettersSentToPlayerOnDay(UUID playerId, long gameDay) {
        int count = 0;
        for (LetterRecord rec : letters.values()) {
            if (playerId.equals(rec.recipientPlayerId()) && rec.sentGameDay() == gameDay) {
                count++;
            }
        }
        return count;
    }

    public void putLetter(LetterRecord record) {
        if (record == null || record.letterId() == null) {
            return;
        }
        if (!letters.containsKey(record.letterId()) && letters.size() >= MAX_LETTERS) {
            for (Iterator<Map.Entry<UUID, LetterRecord>> it = letters.entrySet().iterator(); it.hasNext(); ) {
                if (it.next().getValue().read()) {
                    it.remove();
                    break;
                }
            }
            if (letters.size() >= MAX_LETTERS) {
                Iterator<UUID> it = letters.keySet().iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                }
            }
        }
        letters.put(record.letterId(), record);
        setDirty();
    }

    // --- Information ledger ----------------------------------------------------------------------

    public Optional<InformationRecord> info(UUID id) {
        return id == null ? Optional.empty() : Optional.ofNullable(information.get(id));
    }

    public Collection<InformationRecord> allInformation() {
        return List.copyOf(information.values());
    }

    public void putInformation(InformationRecord record) {
        if (record == null || record.infoId() == null) {
            return;
        }
        if (!information.containsKey(record.infoId()) && information.size() >= MAX_INFORMATION) {
            Iterator<UUID> it = information.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        information.put(record.infoId(), record);
        setDirty();
    }

    public int pruneExpiredInformation(long currentDay) {
        int removed = 0;
        for (Iterator<Map.Entry<UUID, InformationRecord>> it = information.entrySet().iterator(); it.hasNext(); ) {
            if (it.next().getValue().isExpired(currentDay)) {
                it.remove();
                removed++;
            }
        }
        if (removed > 0) {
            setDirty();
        }
        return removed;
    }

    // --- Disclosed social journal ----------------------------------------------------------------

    public Map<UUID, DisclosedNpcNote> journalForPlayer(UUID playerId) {
        Map<UUID, DisclosedNpcNote> map = disclosedJournals.get(playerId);
        return map == null ? Map.of() : Map.copyOf(map);
    }

    public Optional<DisclosedNpcNote> note(UUID playerId, UUID villagerId) {
        Map<UUID, DisclosedNpcNote> map = disclosedJournals.get(playerId);
        return map == null ? Optional.empty() : Optional.ofNullable(map.get(villagerId));
    }

    public void putNote(UUID playerId, DisclosedNpcNote note, long gameDay) {
        if (playerId == null || note == null || note.villagerId() == null) {
            return;
        }
        if (!disclosedJournals.containsKey(playerId) && disclosedJournals.size() >= MAX_PLAYERS_JOURNAL) {
            Iterator<UUID> it = disclosedJournals.keySet().iterator();
            if (it.hasNext()) {
                UUID evicted = it.next();
                it.remove();
                lastJournalUpdateDay.remove(evicted);
            }
        }
        Map<UUID, DisclosedNpcNote> map = disclosedJournals.computeIfAbsent(playerId, k -> new LinkedHashMap<>());
        if (!map.containsKey(note.villagerId()) && map.size() >= MAX_NOTES_PER_PLAYER) {
            Iterator<UUID> it = map.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        map.put(note.villagerId(), note);
        lastJournalUpdateDay.put(playerId, gameDay);
        setDirty();
    }

    public long lastJournalUpdateDay(UUID playerId) {
        return lastJournalUpdateDay.getOrDefault(playerId, 0L);
    }

    /** Handles NPC death/removal safely: cancels open invitations, marks journal notes deceased. */
    public void onVillagerRemoved(UUID villagerId) {
        if (villagerId == null) {
            return;
        }
        boolean changed = false;
        for (Map.Entry<UUID, InvitationRecord> entry : new ArrayList<>(invitations.entrySet())) {
            InvitationRecord inv = entry.getValue();
            if (inv.state().isOpen()
                    && (villagerId.equals(inv.issuerVillagerId()) || inv.participantIds().contains(villagerId))) {
                invitations.put(entry.getKey(), inv.withState(InvitationState.CANCELLED));
                changed = true;
            }
        }
        for (Map<UUID, DisclosedNpcNote> notes : disclosedJournals.values()) {
            DisclosedNpcNote note = notes.get(villagerId);
            if (note != null && !note.deceased()) {
                notes.put(villagerId, note.markDeceased());
                changed = true;
            }
        }
        if (changed) {
            setDirty();
        }
    }

    // --- NBT persistence -------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        return save(root);
    }

    public CompoundTag save(CompoundTag root) {
        ListTag invList = new ListTag();
        for (InvitationRecord inv : new TreeMap<>(invitations).values()) {
            invList.add(inv.save());
        }
        root.put("invitations", invList);

        ListTag letterList = new ListTag();
        for (LetterRecord rec : new TreeMap<>(letters).values()) {
            letterList.add(rec.save());
        }
        root.put("letters", letterList);

        ListTag infoList = new ListTag();
        for (InformationRecord rec : new TreeMap<>(information).values()) {
            infoList.add(rec.save());
        }
        root.put("information", infoList);

        ListTag journals = new ListTag();
        for (Map.Entry<UUID, Map<UUID, DisclosedNpcNote>> pEntry : new TreeMap<>(disclosedJournals).entrySet()) {
            CompoundTag pTag = new CompoundTag();
            pTag.putUUID("player", pEntry.getKey());
            pTag.putLong("updated", lastJournalUpdateDay.getOrDefault(pEntry.getKey(), 0L));
            ListTag noteList = new ListTag();
            for (DisclosedNpcNote note : new TreeMap<>(pEntry.getValue()).values()) {
                noteList.add(note.save());
            }
            pTag.put("notes", noteList);
            journals.add(pTag);
        }
        root.put("journals", journals);
        return root;
    }

    public static SocialLifeSavedData load(CompoundTag root) {
        SocialLifeSavedData data = new SocialLifeSavedData();
        if (root == null) {
            return data;
        }
        if (root.contains("invitations", Tag.TAG_LIST)) {
            ListTag list = root.getList("invitations", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                InvitationRecord rec = InvitationRecord.load(list.getCompound(i));
                if (rec != null) {
                    data.invitations.put(rec.invitationId(), rec);
                }
            }
        }
        if (root.contains("letters", Tag.TAG_LIST)) {
            ListTag list = root.getList("letters", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                LetterRecord rec = LetterRecord.load(list.getCompound(i));
                if (rec != null) {
                    data.letters.put(rec.letterId(), rec);
                }
            }
        }
        if (root.contains("information", Tag.TAG_LIST)) {
            ListTag list = root.getList("information", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                InformationRecord rec = InformationRecord.load(list.getCompound(i));
                if (rec != null) {
                    data.information.put(rec.infoId(), rec);
                }
            }
        }
        if (root.contains("journals", Tag.TAG_LIST)) {
            ListTag list = root.getList("journals", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag pTag = list.getCompound(i);
                if (!pTag.hasUUID("player")) {
                    continue;
                }
                UUID playerId = pTag.getUUID("player");
                data.lastJournalUpdateDay.put(playerId, pTag.getLong("updated"));
                Map<UUID, DisclosedNpcNote> map = data.disclosedJournals.computeIfAbsent(playerId, k -> new LinkedHashMap<>());
                if (pTag.contains("notes", Tag.TAG_LIST)) {
                    ListTag notes = pTag.getList("notes", Tag.TAG_COMPOUND);
                    for (int j = 0; j < notes.size(); j++) {
                        DisclosedNpcNote note = DisclosedNpcNote.load(notes.getCompound(j));
                        if (note != null) {
                            map.put(note.villagerId(), note);
                        }
                    }
                }
            }
        }
        return data;
    }
}
