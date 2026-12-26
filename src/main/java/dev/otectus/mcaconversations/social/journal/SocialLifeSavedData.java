package dev.otectus.mcaconversations.social.journal;

import dev.otectus.mcaconversations.api.v1.event.CorrectionEvent;
import dev.otectus.mcaconversations.social.budget.ClientActionIdempotencyBuffer;
import dev.otectus.mcaconversations.social.correspondence.LetterRecord;
import dev.otectus.mcaconversations.social.information.FactMentionTracker;
import dev.otectus.mcaconversations.social.information.InformationRecord;
import dev.otectus.mcaconversations.social.invitation.InvitationRecord;
import dev.otectus.mcaconversations.social.invitation.InvitationState;
import dev.otectus.mcaconversations.social.invitation.PlayerQuietPreferences;
import dev.otectus.mcaconversations.social.progression.CulturalClueService;
import dev.otectus.mcaconversations.social.relationship.SocialIntroductionRecord;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Bounded per-world storage for Milestone IV social life state
 * ({@code data/mcaconversations_social_life.dat}): invitations, correspondence, provenance-tracked
 * information, and strictly disclosed player social-journal entries.
 */
public final class SocialLifeSavedData extends SavedData {

    private static final String DATA_NAME = "mcaconversations_social_life";
    public static final int SCHEMA_VERSION = 200;
    public static final int MAX_INVITATIONS = 1024;
    public static final int MAX_LETTERS = 1024;
    public static final int MAX_INFORMATION = 512;
    public static final int MAX_CORRECTIONS = 256;
    public static final int MAX_INTRODUCTIONS_PER_PLAYER = 128;
    public static final int MAX_PLAYERS_JOURNAL = 256;
    public static final int MAX_NOTES_PER_PLAYER = 256;
    public static final int MAX_PENDING_RECOVERY_PER_PLAYER = 128;
    public static final int MAX_UNLOCK_CHARACTERS_PER_PLAYER = 256;
    public static final int MAX_UNLOCK_TOPICS_PER_CHARACTER = 32;
    public static final int MAX_EXPOSURE_TRACKED = 4096;
    public static final int MAX_DISMISSED_RETURNS_PER_PLAYER = 128;
    public static final int CURRENT_JOURNAL_RECOVERY_VERSION = 2;

    private final Map<UUID, InvitationRecord> invitations = new LinkedHashMap<>();
    private final Map<UUID, LetterRecord> letters = new LinkedHashMap<>();
    private final Map<UUID, InformationRecord> information = new LinkedHashMap<>();
    private final Map<UUID, CorrectionEvent> corrections = new LinkedHashMap<>();
    private final Map<UUID, Map<UUID, SocialIntroductionRecord>> introductions = new LinkedHashMap<>();
    private final FactMentionTracker factMentions = new FactMentionTracker();
    private final Map<UUID, Map<UUID, DisclosedNpcNote>> disclosedJournals = new LinkedHashMap<>(16, 0.75F, true);
    /**
     * Spillover archive used when hot {@link #disclosedJournals} exceeds {@link #MAX_PLAYERS_JOURNAL}
     * in detached snapshots and legacy inline saves.
     * On a live server, spilled journals are persisted to {@link PlayerJournalArchiveSavedData}.
     */
    private final Map<UUID, Map<UUID, DisclosedNpcNote>> archivedJournals = new LinkedHashMap<>();
    private final Map<UUID, Long> lastJournalUpdateDay = new LinkedHashMap<>();
    private final Map<UUID, Long> journalRevisions = new LinkedHashMap<>();
    private final Map<UUID, Integer> journalRecoveryVersion = new LinkedHashMap<>();
    private final Map<UUID, java.util.Set<UUID>> pendingRecoveryRefs = new LinkedHashMap<>();
    private final Map<UUID, java.util.Set<UUID>> prunedNoteIds = new LinkedHashMap<>();
    private final Map<UUID, Map<UUID, java.util.Set<String>>> persistedTopicUnlocks = new LinkedHashMap<>();
    private final StateChangeNoticeLedger stateChangeNotices = new StateChangeNoticeLedger();
    private final PlayerQuietPreferences quietPreferences = new PlayerQuietPreferences();
    private final ClientActionIdempotencyBuffer idempotencyBuffer = new ClientActionIdempotencyBuffer();
    private final Map<UUID, long[]> loadedExposure = new LinkedHashMap<>();
    private final CulturalClueService culturalClues = new CulturalClueService();
    private final Map<UUID, java.util.Set<String>> dismissedReturns = new LinkedHashMap<>();
    private transient java.nio.file.Path archiveDirectory;
    private final java.util.Set<UUID> pendingDeceasedCheck = new java.util.HashSet<>();

    private SocialLifeSavedData() {
    }

    public static SocialLifeSavedData get(MinecraftServer server) {
        SocialLifeSavedData data = server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(
                        SocialLifeSavedData::new,
                        (tag, registries) -> load(tag),
                        null),
                DATA_NAME);
        if (data.archiveDirectory == null) {
            data.attachArchives(server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("data"));
        }
        return data;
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
        for (UUID participant : record.participantIds()) {
            bumpJournalRevision(participant);
        }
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
        bumpJournalRevision(record.recipientPlayerId());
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

    public FactMentionTracker factMentions() {
        return factMentions;
    }

    /** Records a per-speaker fact mention and marks saved data dirty so cooldowns survive restart. */
    public void recordFactMention(UUID speakerId, UUID playerId, String factId, long businessDay, int revision) {
        if (speakerId == null || playerId == null || factId == null || factId.isBlank()) {
            return;
        }
        factMentions.recordMention(speakerId, playerId, factId, businessDay, revision);
        setDirty();
    }

    public void recordCorrection(CorrectionEvent correction) {
        if (correction == null || correction.correctionId() == null) {
            return;
        }
        if (!corrections.containsKey(correction.correctionId()) && corrections.size() >= MAX_CORRECTIONS) {
            Iterator<UUID> it = corrections.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        corrections.put(correction.correctionId(), correction);
        setDirty();
    }

    public Optional<CorrectionEvent> correction(UUID correctionId) {
        return correctionId == null ? Optional.empty() : Optional.ofNullable(corrections.get(correctionId));
    }

    public Collection<CorrectionEvent> allCorrections() {
        return List.copyOf(corrections.values());
    }

    public List<SocialIntroductionRecord> introductionsForPlayer(UUID playerId) {
        ensureMetadata(playerId);
        Map<UUID, SocialIntroductionRecord> map = playerId == null ? null : introductions.get(playerId);
        return map == null ? List.of() : List.copyOf(map.values());
    }

    public void putIntroduction(UUID playerId, SocialIntroductionRecord intro) {
        ensureMetadata(playerId);
        if (playerId == null || intro == null || intro.introId() == null) {
            return;
        }
        Map<UUID, SocialIntroductionRecord> map = introductions.computeIfAbsent(playerId, k -> new LinkedHashMap<>());
        if (!map.containsKey(intro.introId()) && map.size() >= MAX_INTRODUCTIONS_PER_PLAYER) {
            Iterator<UUID> it = map.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        map.put(intro.introId(), intro);
        setDirty();
    }

    // --- Disclosed social journal ----------------------------------------------------------------

    public Map<UUID, DisclosedNpcNote> journalForPlayer(UUID playerId) {
        if (playerId == null) {
            return Map.of();
        }
        Map<UUID, DisclosedNpcNote> map = loadOrHotJournal(playerId, false);
        return map == null ? Map.of() : Map.copyOf(map);
    }

    public Optional<DisclosedNpcNote> note(UUID playerId, UUID villagerId) {
        if (playerId == null || villagerId == null) {
            return Optional.empty();
        }
        Map<UUID, DisclosedNpcNote> map = loadOrHotJournal(playerId, false);
        return map == null ? Optional.empty() : Optional.ofNullable(map.get(villagerId));
    }

    public void putNote(UUID playerId, DisclosedNpcNote note, long gameDay) {
        putNoteInternal(playerId, note, gameDay, false);
    }

    /**
     * Inserts a backfilled note during existing-save recovery. Never evicts newer disclosures when
     * the player's journal is already at capacity, and never resurrects an explicitly pruned entry.
     */
    public boolean putBackfilledNote(UUID playerId, DisclosedNpcNote note, long gameDay) {
        return putNoteInternal(playerId, note, gameDay, true);
    }

    private boolean putNoteInternal(UUID playerId, DisclosedNpcNote note, long gameDay, boolean backfill) {
        if (playerId == null || note == null || note.villagerId() == null) {
            return false;
        }
        if (backfill && isNotePruned(playerId, note.villagerId())) {
            return false;
        }
        Map<UUID, DisclosedNpcNote> map = loadOrHotJournal(playerId, true);
        boolean existing = map.containsKey(note.villagerId());
        if (!existing && map.size() >= MAX_NOTES_PER_PLAYER) {
            if (backfill) {
                return false;
            }
            UUID victim = selectEvictionVictim(map);
            if (victim != null) {
                map.remove(victim);
                markNotePruned(playerId, victim);
            }
        }
        if (!backfill) {
            unmarkNotePruned(playerId, note.villagerId());
        }
        map.put(note.villagerId(), note);
        lastJournalUpdateDay.put(playerId, Math.max(gameDay, lastJournalUpdateDay.getOrDefault(playerId, 0L)));
        bumpJournalRevision(playerId);
        setDirty();
        return true;
    }

    /**
     * Deterministic eviction independent of post-restart UUID save ordering: keeps romantic/family
     * bonds, milestones, and most-recently-spoken contacts, evicting the stalest low-disclosure entry
     * first with UUID tie-break.
     */
    private static UUID selectEvictionVictim(Map<UUID, DisclosedNpcNote> map) {
        UUID victim = null;
        long bestScore = Long.MAX_VALUE;
        for (Map.Entry<UUID, DisclosedNpcNote> entry : map.entrySet()) {
            DisclosedNpcNote n = entry.getValue();
            long recency = Math.max(n.lastSpokenDay(), n.firstMetDay());
            long priority = 0L;
            String lbl = n.relationshipLabelKey();
            if ("spouse".equals(lbl) || "engaged".equals(lbl) || "romantic_partner".equals(lbl)
                    || "family_member".equals(lbl)) {
                priority += 100_000_000L;
            } else if ("confidant".equals(lbl) || "close_friend".equals(lbl) || "friend".equals(lbl)) {
                priority += 10_000_000L;
            }
            priority += (long) n.milestoneKeys().size() * 100_000L;
            priority += (long) n.sharedMemoryKeys().size() * 10_000L;
            priority += (long) n.disclosedInterests().size() * 1_000L;
            if (n.disclosedAmbition().isPresent()) {
                priority += 5_000L;
            }
            long score = priority + Math.max(0L, recency + 1L);
            if (victim == null || score < bestScore
                    || (score == bestScore && entry.getKey().compareTo(victim) < 0)) {
                victim = entry.getKey();
                bestScore = score;
            }
        }
        return victim;
    }

    void attachArchives(java.nio.file.Path directory) {
        // Older saves may contain inline overflow and cold players' metadata in the main
        // file. Fold each into its own shard once, retaining the original hot working set.
        Set<UUID> cold = new java.util.LinkedHashSet<>(archivedJournals.keySet());
        for (var index : List.of(introductions, journalRevisions, journalRecoveryVersion, pendingRecoveryRefs,
                prunedNoteIds, persistedTopicUnlocks, dismissedReturns, lastJournalUpdateDay)) {
            cold.addAll(index.keySet());
        }
        cold.removeAll(disclosedJournals.keySet());
        for (var entry : archivedJournals.entrySet()) {
            UUID id = entry.getKey();
            var notes = disclosedJournals.computeIfAbsent(id, ignored -> new LinkedHashMap<>());
            entry.getValue().forEach((actor, note) -> {
                if (!isNotePruned(id, actor)) notes.putIfAbsent(actor, note);
            });
            pendingDeceasedCheck.add(id);
            setDirty();
        }
        archivedJournals.clear();
        // An affected save can contain a newly created, partial hot record beside an unindexed
        // legacy file. Preserve newer disclosures and intentional pruning while recovering omissions.
        for (UUID id : List.copyOf(disclosedJournals.keySet())) {
            CompoundTag disk = PlayerJournalArchiveSavedData.read(directory, id);
            if (disk == null) continue;
            var map = disclosedJournals.get(id);
            if (disk.contains("metadata", Tag.TAG_COMPOUND)) {
                var metadata = load(disk.getCompound("metadata"));
                // A spill may have completed just before a crash, ahead of the main world save.
                if (metadata.journalRevision(id) <= journalRevision(id)) continue;
                transferMetadata(id, metadata, true);
                metadata.transferMetadata(id, this, false);
                map.clear();
            }
            var shard = PlayerJournalArchiveSavedData.load(disk);
            shard.notes().forEach((actor, note) -> {
                if (!isNotePruned(id, actor)) map.putIfAbsent(actor, note);
            });
            lastJournalUpdateDay.merge(id, shard.lastUpdatedDay(), Math::max);
            pendingDeceasedCheck.add(id);
            setDirty();
        }
        // Only enable spilling after reconciling existing files. Never replace a shard
        // with an empty journal merely because the main save has metadata for its owner.
        archiveDirectory = directory;
        for (UUID id : cold) {
            if (!disclosedJournals.containsKey(id)) loadOrHotJournal(id, true);
            spill(id);
        }
        while (disclosedJournals.size() > MAX_PLAYERS_JOURNAL) spill(disclosedJournals.keySet().iterator().next());
    }

    private void ensureMetadata(UUID playerId) {
        if (archiveDirectory != null && playerId != null && !disclosedJournals.containsKey(playerId)) {
            loadOrHotJournal(playerId, true);
        }
    }

    private Map<UUID, DisclosedNpcNote> loadOrHotJournal(UUID playerId, boolean create) {
        var hot = disclosedJournals.get(playerId);
        if (hot != null) return hot;
        var restored = archivedJournals.get(playerId);
        CompoundTag disk = restored == null && archiveDirectory != null
                ? PlayerJournalArchiveSavedData.read(archiveDirectory, playerId) : null;
        if (!create && disk == null) return restored;
        if (disclosedJournals.size() >= MAX_PLAYERS_JOURNAL) {
            spill(disclosedJournals.keySet().iterator().next());
        }
        if (disk != null) {
            var shard = PlayerJournalArchiveSavedData.load(disk);
            restored = shard.notes();
            lastJournalUpdateDay.putIfAbsent(playerId, shard.lastUpdatedDay());
            if (disk.contains("metadata", Tag.TAG_COMPOUND)) {
                load(disk.getCompound("metadata")).transferMetadata(playerId, this, false);
            }
        }
        var map = restored == null ? new LinkedHashMap<UUID, DisclosedNpcNote>() : new LinkedHashMap<>(restored);
        disclosedJournals.put(playerId, map);
        archivedJournals.remove(playerId);
        if (restored != null) {
            pendingDeceasedCheck.add(playerId);
            setDirty();
        }
        return map;
    }

    private void spill(UUID id) {
        var notes = disclosedJournals.get(id);
        if (archiveDirectory == null) {
            // Detached NBT snapshots have no external storage. Keep the complete inline archive.
            archivedJournals.put(id, notes);
        } else {
            SocialLifeSavedData metadata = new SocialLifeSavedData();
            transferMetadata(id, metadata, false);
            PlayerJournalArchiveSavedData.write(archiveDirectory, id, notes,
                    lastJournalUpdateDay.getOrDefault(id, 0L), metadata.save(new CompoundTag()));
            // Drop RAM ownership only after the complete replacement is durable.
            transferMetadata(id, metadata, true);
            lastJournalUpdateDay.remove(id);
        }
        disclosedJournals.remove(id);
        pendingDeceasedCheck.remove(id);
        setDirty();
    }

    // Reuse the main NBT codecs for per-player auxiliary records, including legacy migrations.
    private void transferMetadata(UUID id, SocialLifeSavedData to, boolean remove) {
        transfer(id, introductions, to.introductions, remove);
        transfer(id, journalRevisions, to.journalRevisions, remove);
        transfer(id, journalRecoveryVersion, to.journalRecoveryVersion, remove);
        transfer(id, pendingRecoveryRefs, to.pendingRecoveryRefs, remove);
        transfer(id, prunedNoteIds, to.prunedNoteIds, remove);
        transfer(id, persistedTopicUnlocks, to.persistedTopicUnlocks, remove);
        transfer(id, dismissedReturns, to.dismissedReturns, remove);
    }

    private static <T> void transfer(UUID id, Map<UUID,T> from, Map<UUID,T> to, boolean remove) {
        if (remove) from.remove(id);
        else if (from.containsKey(id)) to.putIfAbsent(id, from.get(id));
    }

    public boolean isPlayerArchived(UUID playerId) {
        return playerId != null && (pendingDeceasedCheck.contains(playerId) || !disclosedJournals.containsKey(playerId)
                && (archivedJournals.containsKey(playerId) || (archiveDirectory != null
                && java.nio.file.Files.isRegularFile(PlayerJournalArchiveSavedData.path(archiveDirectory, playerId)))));
    }

    /** Lazily reconciles deceased flags on a restored player's notes against authoritative MCA state. */
    public int reconcilePlayerDeceasedFlags(UUID playerId, java.util.function.Predicate<UUID> isDeceased) {
        if (playerId == null || isDeceased == null) {
            return 0;
        }
        Map<UUID, DisclosedNpcNote> peek = loadOrHotJournal(playerId, false);
        if (peek == null || peek.isEmpty()) {
            pendingDeceasedCheck.remove(playerId);
            return 0;
        }
        Map<UUID, DisclosedNpcNote> map = loadOrHotJournal(playerId, true);
        pendingDeceasedCheck.remove(playerId);
        int updated = 0;
        for (Map.Entry<UUID, DisclosedNpcNote> e : new ArrayList<>(map.entrySet())) {
            DisclosedNpcNote note = e.getValue();
            boolean shouldBeDeceased = isDeceased.test(e.getKey());
            if (shouldBeDeceased && !note.deceased()) {
                map.put(e.getKey(), note.markDeceased());
                updated++;
            } else if (!shouldBeDeceased && note.deceased()) {
                map.put(e.getKey(), note.markAlive());
                updated++;
            }
        }
        if (updated > 0) {
            bumpJournalRevision(playerId);
            setDirty();
        }
        return updated;
    }

    public long journalRevision(UUID playerId) {
        ensureMetadata(playerId);
        return playerId == null ? 0L : journalRevisions.getOrDefault(playerId, 0L);
    }

    public long bumpJournalRevision(UUID playerId) {
        ensureMetadata(playerId);
        if (playerId == null) {
            return 0L;
        }
        long next = journalRevisions.getOrDefault(playerId, 0L) + 1L;
        journalRevisions.put(playerId, next);
        return next;
    }

    public int journalRecoveryVersion(UUID playerId) {
        ensureMetadata(playerId);
        return playerId == null ? 0 : journalRecoveryVersion.getOrDefault(playerId, 0);
    }

    public void setJournalRecoveryVersion(UUID playerId, int version) {
        ensureMetadata(playerId);
        if (playerId == null) {
            return;
        }
        int prev = journalRecoveryVersion.getOrDefault(playerId, 0);
        if (version > prev) {
            journalRecoveryVersion.put(playerId, version);
            setDirty();
        }
    }

    public java.util.Set<UUID> pendingRecoveryRefs(UUID playerId) {
        ensureMetadata(playerId);
        if (playerId == null) {
            return java.util.Set.of();
        }
        var set = pendingRecoveryRefs.get(playerId);
        return set == null ? java.util.Set.of() : java.util.Set.copyOf(set);
    }

    public void addPendingRecoveryRef(UUID playerId, UUID villagerId) {
        ensureMetadata(playerId);
        if (playerId == null || villagerId == null || isNotePruned(playerId, villagerId)) {
            return;
        }
        var set = pendingRecoveryRefs.computeIfAbsent(playerId, k -> new java.util.LinkedHashSet<>());
        if (set.size() < MAX_PENDING_RECOVERY_PER_PLAYER && set.add(villagerId)) {
            setDirty();
        }
    }

    public boolean removePendingRecoveryRef(UUID playerId, UUID villagerId) {
        ensureMetadata(playerId);
        if (playerId == null || villagerId == null) {
            return false;
        }
        var set = pendingRecoveryRefs.get(playerId);
        if (set != null && set.remove(villagerId)) {
            if (set.isEmpty()) {
                pendingRecoveryRefs.remove(playerId);
            }
            setDirty();
            return true;
        }
        return false;
    }

    public boolean isNotePruned(UUID playerId, UUID villagerId) {
        ensureMetadata(playerId);
        if (playerId == null || villagerId == null) {
            return false;
        }
        var set = prunedNoteIds.get(playerId);
        return set != null && set.contains(villagerId);
    }

    public void markNotePruned(UUID playerId, UUID villagerId) {
        ensureMetadata(playerId);
        if (playerId == null || villagerId == null) {
            return;
        }
        var set = prunedNoteIds.computeIfAbsent(playerId, k -> new java.util.LinkedHashSet<>());
        if (set.size() >= MAX_NOTES_PER_PLAYER && !set.contains(villagerId)) {
            var it = set.iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        if (set.add(villagerId)) {
            setDirty();
        }
    }

    private void unmarkNotePruned(UUID playerId, UUID villagerId) {
        ensureMetadata(playerId);
        var set = prunedNoteIds.get(playerId);
        if (set != null && set.remove(villagerId)) {
            if (set.isEmpty()) {
                prunedNoteIds.remove(playerId);
            }
        }
    }

    /** Persists a player+character-scoped topic unlock (idempotent, survives null/unloaded turn-ins). */
    public boolean recordTopicUnlock(UUID playerId, UUID characterId, String topic) {
        ensureMetadata(playerId);
        if (playerId == null || characterId == null || topic == null || topic.isBlank()) {
            return false;
        }
        String norm = topic.trim().toLowerCase(java.util.Locale.ROOT);
        Map<UUID, java.util.Set<String>> byChar =
                persistedTopicUnlocks.computeIfAbsent(playerId, k -> new LinkedHashMap<>());
        if (!byChar.containsKey(characterId) && byChar.size() >= MAX_UNLOCK_CHARACTERS_PER_PLAYER) {
            Iterator<UUID> it = byChar.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        java.util.Set<String> topics = byChar.computeIfAbsent(characterId, k -> new java.util.LinkedHashSet<>());
        if (topics.size() >= MAX_UNLOCK_TOPICS_PER_CHARACTER && !topics.contains(norm)) {
            return false;
        }
        if (topics.add(norm)) {
            setDirty();
            return true;
        }
        return false;
    }

    public boolean hasPersistedTopicUnlock(UUID playerId, UUID characterId, String topic) {
        ensureMetadata(playerId);
        if (playerId == null || characterId == null || topic == null || topic.isBlank()) {
            return false;
        }
        Map<UUID, java.util.Set<String>> byChar = persistedTopicUnlocks.get(playerId);
        if (byChar == null) {
            return false;
        }
        java.util.Set<String> topics = byChar.get(characterId);
        return topics != null && topics.contains(topic.trim().toLowerCase(java.util.Locale.ROOT));
    }

    public java.util.Set<String> persistedTopicUnlocksFor(UUID playerId, UUID characterId) {
        ensureMetadata(playerId);
        if (playerId == null || characterId == null) {
            return java.util.Set.of();
        }
        Map<UUID, java.util.Set<String>> byChar = persistedTopicUnlocks.get(playerId);
        if (byChar == null) {
            return java.util.Set.of();
        }
        java.util.Set<String> topics = byChar.get(characterId);
        return topics == null ? java.util.Set.of() : java.util.Set.copyOf(topics);
    }

    public StateChangeNoticeLedger stateChangeNotices() {
        return stateChangeNotices;
    }

    public boolean recordStateChangeNoticeDelivered(UUID playerId, StateChangeNoticeLedger.DeliveredNotice notice) {
        boolean recorded = stateChangeNotices.recordDelivered(playerId, notice);
        if (recorded) {
            setDirty();
        }
        return recorded;
    }

    public boolean acknowledgeStateChangeTopic(UUID playerId, UUID speakerId, String topic) {
        boolean changed = stateChangeNotices.acknowledgeTopic(playerId, speakerId, topic);
        if (changed) {
            setDirty();
        }
        return changed;
    }

    /**
     * Removes only journal memory/milestone keys matching {@code memoryPrefix}/{@code milestonePrefix}
     * for {@code (playerId, villagerId)}, leaving all unrelated Conversations memories intact.
     */
    public boolean stripNoteKeysByPrefix(UUID playerId, UUID villagerId, String memoryPrefix, String milestonePrefix) {
        if (playerId == null || villagerId == null) {
            return false;
        }
        Map<UUID, DisclosedNpcNote> map = loadOrHotJournal(playerId, false);
        if (map == null) {
            return false;
        }
        DisclosedNpcNote existing = map.get(villagerId);
        if (existing == null) {
            return false;
        }
        List<String> nextMemories = new ArrayList<>();
        for (String key : existing.sharedMemoryKeys()) {
            if (memoryPrefix == null || !key.startsWith(memoryPrefix)) {
                nextMemories.add(key);
            }
        }
        List<String> nextMilestones = new ArrayList<>();
        for (String key : existing.milestoneKeys()) {
            if (milestonePrefix == null || !key.startsWith(milestonePrefix)) {
                nextMilestones.add(key);
            }
        }
        if (nextMemories.size() == existing.sharedMemoryKeys().size()
                && nextMilestones.size() == existing.milestoneKeys().size()) {
            return false;
        }
        Map<UUID, DisclosedNpcNote> writable = loadOrHotJournal(playerId, true);
        writable.put(villagerId, new DisclosedNpcNote(
                existing.villagerId(), existing.displayName(), existing.knownProfession(),
                existing.lastKnownSettlement(), existing.disclosedInterests(), existing.disclosedAmbition(),
                existing.knownFamilyLinks(), existing.relationshipLabelKey(),
                nextMemories, nextMilestones, existing.firstMetDay(), existing.lastSpokenDay(), existing.deceased()));
        bumpJournalRevision(playerId);
        setDirty();
        return true;
    }

    public long lastJournalUpdateDay(UUID playerId) {
        ensureMetadata(playerId);
        return lastJournalUpdateDay.getOrDefault(playerId, 0L);
    }

    public PlayerQuietPreferences quietPreferences() {
        return quietPreferences;
    }

    public void setQuietPreferences(UUID playerId, PlayerQuietPreferences.Entry entry) {
        quietPreferences.put(playerId, entry);
        setDirty();
    }

    public ClientActionIdempotencyBuffer idempotencyBuffer() {
        return idempotencyBuffer;
    }

    public CulturalClueService culturalClues() {
        return culturalClues;
    }

    public boolean unlockCulturalClue(UUID playerId, String clueId) {
        boolean unlocked = culturalClues.unlockClue(playerId, clueId);
        if (unlocked) {
            setDirty();
        }
        return unlocked;
    }

    public boolean isReturnCardDismissed(UUID playerId, String cardId) {
        ensureMetadata(playerId);
        if (playerId == null || cardId == null || cardId.isBlank()) {
            return false;
        }
        var set = dismissedReturns.get(playerId);
        return set != null && set.contains(cardId.trim());
    }

    public boolean dismissReturnCard(UUID playerId, String cardId) {
        ensureMetadata(playerId);
        if (playerId == null || cardId == null || cardId.isBlank()) {
            return false;
        }
        var set = dismissedReturns.computeIfAbsent(playerId, k -> new java.util.LinkedHashSet<>());
        if (set.size() >= MAX_DISMISSED_RETURNS_PER_PLAYER && !set.contains(cardId.trim())) {
            var it = set.iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        boolean added = set.add(cardId.trim());
        if (added) {
            setDirty();
        }
        return added;
    }

    /** Returns {@code true} if already processed; otherwise records key and marks dirty. */
    public boolean markActionProcessedOrDuplicate(UUID playerId, String actionKey) {
        boolean dup = idempotencyBuffer.isDuplicateOrRecord(playerId, actionKey);
        if (!dup) {
            setDirty();
        }
        return dup;
    }

    public void recordLoadedExposureTicks(UUID villagerId, long ticks, long businessDay) {
        if (villagerId == null || ticks <= 0L) {
            return;
        }
        long[] entry = ensureExposure(villagerId, businessDay);
        entry[0] = Math.min(240_000L, entry[0] + ticks);
        setDirty();
    }

    public void recordInvitationSent(UUID villagerId, long businessDay) {
        if (villagerId == null) {
            return;
        }
        long[] entry = ensureExposure(villagerId, businessDay);
        if (businessDay - entry[2] > 14L) {
            entry[1] = 0L;
            entry[2] = businessDay;
        }
        entry[1]++;
        setDirty();
    }

    public long recentLoadedHours(UUID villagerId) {
        long[] entry = villagerId == null ? null : loadedExposure.get(villagerId);
        return entry == null ? 0L : entry[0] / 1000L;
    }

    public int invitationsSent14d(UUID villagerId, long currentDay) {
        long[] entry = villagerId == null ? null : loadedExposure.get(villagerId);
        if (entry == null || currentDay - entry[2] > 14L) {
            return 0;
        }
        return (int) Math.min(Integer.MAX_VALUE, entry[1]);
    }

    private long[] ensureExposure(UUID villagerId, long businessDay) {
        long[] entry = loadedExposure.get(villagerId);
        if (entry == null) {
            if (loadedExposure.size() >= MAX_EXPOSURE_TRACKED) {
                var it = loadedExposure.keySet().iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                }
            }
            entry = new long[]{0L, 0L, Math.max(0L, businessDay)};
            loadedExposure.put(villagerId, entry);
        }
        return entry;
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
                for (UUID participant : inv.participantIds()) {
                    bumpJournalRevision(participant);
                }
                changed = true;
            }
        }
        for (Map.Entry<UUID, Map<UUID, DisclosedNpcNote>> pEntry : disclosedJournals.entrySet()) {
            DisclosedNpcNote note = pEntry.getValue().get(villagerId);
            if (note != null && !note.deceased()) {
                pEntry.getValue().put(villagerId, note.markDeceased());
                bumpJournalRevision(pEntry.getKey());
                changed = true;
            }
        }
        for (Map.Entry<UUID, Map<UUID, DisclosedNpcNote>> pEntry : List.copyOf(archivedJournals.entrySet())) {
            DisclosedNpcNote note = pEntry.getValue().get(villagerId);
            if (note != null && !note.deceased()) {
                pEntry.getValue().put(villagerId, note.markDeceased());
                changed = true;
            }
        }
        if (changed) {
            setDirty();
        }
    }

    /** Clears a deceased flag when an NPC is verified alive again (Staff of Life / revival). */
    public void onVillagerRevived(UUID villagerId) {
        onVillagerRevivedAffected(villagerId);
    }

    /**
     * Clears a deceased flag when an NPC is verified alive again and returns the set of player UUIDs
     * whose journal actually transitioned from deceased to alive.
     */
    public Set<UUID> onVillagerRevivedAffected(UUID villagerId) {
        if (villagerId == null) {
            return Set.of();
        }
        Set<UUID> affected = new LinkedHashSet<>();
        for (Map.Entry<UUID, Map<UUID, DisclosedNpcNote>> pEntry : disclosedJournals.entrySet()) {
            DisclosedNpcNote note = pEntry.getValue().get(villagerId);
            if (note != null && note.deceased()) {
                pEntry.getValue().put(villagerId, note.markAlive());
                bumpJournalRevision(pEntry.getKey());
                affected.add(pEntry.getKey());
            }
        }
        for (Map.Entry<UUID, Map<UUID, DisclosedNpcNote>> pEntry : List.copyOf(archivedJournals.entrySet())) {
            DisclosedNpcNote note = pEntry.getValue().get(villagerId);
            if (note != null && note.deceased()) {
                pEntry.getValue().put(villagerId, note.markAlive());
                affected.add(pEntry.getKey());
            }
        }
        if (!affected.isEmpty()) {
            setDirty();
        }
        return affected.isEmpty() ? Set.of() : Collections.unmodifiableSet(affected);
    }

    // --- NBT persistence -------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        return save(root);
    }

    public CompoundTag save(CompoundTag root) {
        root.putInt("schema_version", SCHEMA_VERSION);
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

        if (!archivedJournals.isEmpty()) {
            ListTag archived = new ListTag();
            for (Map.Entry<UUID, Map<UUID, DisclosedNpcNote>> pEntry : new TreeMap<>(archivedJournals).entrySet()) {
                CompoundTag pTag = new CompoundTag();
                pTag.putUUID("player", pEntry.getKey());
                pTag.putLong("updated", lastJournalUpdateDay.getOrDefault(pEntry.getKey(), 0L));
                ListTag noteList = new ListTag();
                for (DisclosedNpcNote note : new TreeMap<>(pEntry.getValue()).values()) {
                    noteList.add(note.save());
                }
                pTag.put("notes", noteList);
                archived.add(pTag);
            }
            root.put("journals_archive", archived);
        }

        root.put("fact_mentions", factMentions.save());
        ListTag corrList = new ListTag();
        for (CorrectionEvent corr : new TreeMap<>(corrections).values()) {
            CompoundTag cTag = new CompoundTag();
            cTag.putUUID("id", corr.correctionId());
            cTag.putString("origin_event", corr.targetOriginEventId());
            if (corr.issuingDomain() != null) {
                cTag.putString("domain", corr.issuingDomain().toString());
            }
            corr.issuingSettlementId().ifPresent(s -> cTag.putInt("settlement", s));
            cTag.putLong("day", corr.issuedBusinessDay());
            cTag.putString("reason", corr.amendmentReasonKey());
            CompoundTag amended = new CompoundTag();
            for (Map.Entry<String, String> e : new TreeMap<>(corr.amendedFields()).entrySet()) {
                amended.putString(e.getKey(), e.getValue());
            }
            cTag.put("fields", amended);
            corr.receiptId().ifPresent(r -> cTag.putString("receipt", r));
            corrList.add(cTag);
        }
        root.put("corrections", corrList);

        ListTag introPlayers = new ListTag();
        for (Map.Entry<UUID, Map<UUID, SocialIntroductionRecord>> entry : new TreeMap<>(introductions).entrySet()) {
            CompoundTag ipTag = new CompoundTag();
            ipTag.putUUID("player", entry.getKey());
            ListTag iList = new ListTag();
            for (SocialIntroductionRecord rec : new TreeMap<>(entry.getValue()).values()) {
                iList.add(rec.save());
            }
            ipTag.put("items", iList);
            introPlayers.add(ipTag);
        }
        root.put("introductions", introPlayers);
        root.put("quiet_prefs", quietPreferences.save());
        root.put("idempotency_buf", idempotencyBuffer.save());
        CompoundTag expTag = new CompoundTag();
        for (Map.Entry<UUID, long[]> e : new TreeMap<>(loadedExposure).entrySet()) {
            CompoundTag v = new CompoundTag();
            v.putLong("ticks", e.getValue()[0]);
            v.putLong("invites", e.getValue()[1]);
            v.putLong("day", e.getValue()[2]);
            expTag.put(e.getKey().toString(), v);
        }
        root.put("loaded_exposure", expTag);
        root.put("cultural_clues", culturalClues.save());
        CompoundTag dismissedTag = new CompoundTag();
        for (Map.Entry<UUID, java.util.Set<String>> e : new TreeMap<>(dismissedReturns).entrySet()) {
            ListTag list = new ListTag();
            for (String card : new java.util.TreeSet<>(e.getValue())) {
                list.add(net.minecraft.nbt.StringTag.valueOf(card));
            }
            dismissedTag.put(e.getKey().toString(), list);
        }
        root.put("dismissed_returns", dismissedTag);

        CompoundTag recVerTag = new CompoundTag();
        for (Map.Entry<UUID, Integer> e : new TreeMap<>(journalRecoveryVersion).entrySet()) {
            recVerTag.putInt(e.getKey().toString(), e.getValue());
        }
        root.put("journal_recovery_ver", recVerTag);

        CompoundTag pendingTag = new CompoundTag();
        for (Map.Entry<UUID, java.util.Set<UUID>> e : new TreeMap<>(pendingRecoveryRefs).entrySet()) {
            ListTag list = new ListTag();
            for (UUID ref : new java.util.TreeSet<>(e.getValue())) {
                list.add(net.minecraft.nbt.StringTag.valueOf(ref.toString()));
            }
            pendingTag.put(e.getKey().toString(), list);
        }
        root.put("journal_pending_refs", pendingTag);

        CompoundTag prunedTag = new CompoundTag();
        for (Map.Entry<UUID, java.util.Set<UUID>> e : new TreeMap<>(prunedNoteIds).entrySet()) {
            ListTag list = new ListTag();
            for (UUID ref : new java.util.TreeSet<>(e.getValue())) {
                list.add(net.minecraft.nbt.StringTag.valueOf(ref.toString()));
            }
            prunedTag.put(e.getKey().toString(), list);
        }
        root.put("journal_pruned_ids", prunedTag);

        CompoundTag unlocksTag = new CompoundTag();
        for (Map.Entry<UUID, Map<UUID, java.util.Set<String>>> pe : new TreeMap<>(persistedTopicUnlocks).entrySet()) {
            CompoundTag charMap = new CompoundTag();
            for (Map.Entry<UUID, java.util.Set<String>> ce : new TreeMap<>(pe.getValue()).entrySet()) {
                ListTag list = new ListTag();
                for (String t : new java.util.TreeSet<>(ce.getValue())) {
                    list.add(net.minecraft.nbt.StringTag.valueOf(t));
                }
                charMap.put(ce.getKey().toString(), list);
            }
            unlocksTag.put(pe.getKey().toString(), charMap);
        }
        root.put("persisted_topic_unlocks", unlocksTag);

        root.put("state_change_notices", stateChangeNotices.save());

        CompoundTag revTag = new CompoundTag();
        for (Map.Entry<UUID, Long> e : new TreeMap<>(journalRevisions).entrySet()) {
            if (e.getValue() != null && e.getValue() > 0L) {
                revTag.putLong(e.getKey().toString(), e.getValue());
            }
        }
        root.put("journal_revisions", revTag);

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
        if (root.contains("journals_archive", Tag.TAG_LIST)) {
            ListTag list = root.getList("journals_archive", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag pTag = list.getCompound(i);
                if (!pTag.hasUUID("player")) {
                    continue;
                }
                UUID playerId = pTag.getUUID("player");
                data.lastJournalUpdateDay.putIfAbsent(playerId, pTag.getLong("updated"));
                Map<UUID, DisclosedNpcNote> map = data.archivedJournals.computeIfAbsent(playerId, k -> new LinkedHashMap<>());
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
        if (root.contains("fact_mentions", Tag.TAG_LIST)) {
            data.factMentions.load(root.getList("fact_mentions", Tag.TAG_COMPOUND));
        }
        if (root.contains("corrections", Tag.TAG_LIST)) {
            ListTag cList = root.getList("corrections", Tag.TAG_COMPOUND);
            for (int i = 0; i < cList.size(); i++) {
                CompoundTag cTag = cList.getCompound(i);
                if (!cTag.hasUUID("id")) {
                    continue;
                }
                ResourceLocation domain = ResourceLocation.tryParse(cTag.getString("domain"));
                Map<String, String> fields = new LinkedHashMap<>();
                if (cTag.contains("fields", Tag.TAG_COMPOUND)) {
                    CompoundTag fTag = cTag.getCompound("fields");
                    for (String k : fTag.getAllKeys()) {
                        fields.put(k, fTag.getString(k));
                    }
                }
                CorrectionEvent corr = new CorrectionEvent(
                        cTag.getUUID("id"),
                        cTag.getString("origin_event"),
                        domain == null ? ResourceLocation.tryBuild("mcaconversations", "core") : domain,
                        cTag.contains("settlement", Tag.TAG_INT) ? Optional.of(cTag.getInt("settlement")) : Optional.empty(),
                        cTag.getLong("day"),
                        cTag.getString("reason"),
                        fields,
                        cTag.contains("receipt", Tag.TAG_STRING) ? Optional.of(cTag.getString("receipt")) : Optional.empty());
                data.corrections.put(corr.correctionId(), corr);
            }
        }
        if (root.contains("introductions", Tag.TAG_LIST)) {
            ListTag ipList = root.getList("introductions", Tag.TAG_COMPOUND);
            for (int i = 0; i < ipList.size(); i++) {
                CompoundTag ipTag = ipList.getCompound(i);
                if (!ipTag.hasUUID("player") || !ipTag.contains("items", Tag.TAG_LIST)) {
                    continue;
                }
                Map<UUID, SocialIntroductionRecord> map = data.introductions.computeIfAbsent(
                        ipTag.getUUID("player"), k -> new LinkedHashMap<>());
                ListTag items = ipTag.getList("items", Tag.TAG_COMPOUND);
                for (int j = 0; j < items.size(); j++) {
                    SocialIntroductionRecord rec = SocialIntroductionRecord.load(items.getCompound(j));
                    if (rec != null) {
                        map.put(rec.introId(), rec);
                    }
                }
            }
        }
        if (root.contains("quiet_prefs", Tag.TAG_COMPOUND)) {
            data.quietPreferences.loadFrom(root.getCompound("quiet_prefs"));
        }
        if (root.contains("idempotency_buf", Tag.TAG_COMPOUND)) {
            data.idempotencyBuffer.loadFrom(root.getCompound("idempotency_buf"));
        }
        if (root.contains("loaded_exposure", Tag.TAG_COMPOUND)) {
            CompoundTag expTag = root.getCompound("loaded_exposure");
            for (String key : expTag.getAllKeys()) {
                try {
                    UUID id = UUID.fromString(key);
                    CompoundTag v = expTag.getCompound(key);
                    data.loadedExposure.put(id, new long[]{
                            Math.max(0L, v.getLong("ticks")),
                            Math.max(0L, v.getLong("invites")),
                            Math.max(0L, v.getLong("day"))});
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        if (root.contains("cultural_clues", Tag.TAG_COMPOUND)) {
            data.culturalClues.loadFrom(root.getCompound("cultural_clues"));
        }
        if (root.contains("dismissed_returns", Tag.TAG_COMPOUND)) {
            CompoundTag dTag = root.getCompound("dismissed_returns");
            for (String uuidKey : dTag.getAllKeys()) {
                try {
                    UUID playerId = UUID.fromString(uuidKey);
                    if (dTag.contains(uuidKey, Tag.TAG_LIST)) {
                        ListTag list = dTag.getList(uuidKey, Tag.TAG_STRING);
                        var set = data.dismissedReturns.computeIfAbsent(playerId, k -> new java.util.LinkedHashSet<>());
                        for (int i = 0; i < list.size() && set.size() < MAX_DISMISSED_RETURNS_PER_PLAYER; i++) {
                            String id = list.getString(i);
                            if (!id.isBlank()) {
                                set.add(id);
                            }
                        }
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        if (root.contains("journal_recovery_ver", Tag.TAG_COMPOUND)) {
            CompoundTag rTag = root.getCompound("journal_recovery_ver");
            for (String uuidKey : rTag.getAllKeys()) {
                try {
                    data.journalRecoveryVersion.put(UUID.fromString(uuidKey), rTag.getInt(uuidKey));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        if (root.contains("journal_pending_refs", Tag.TAG_COMPOUND)) {
            CompoundTag pTag = root.getCompound("journal_pending_refs");
            for (String uuidKey : pTag.getAllKeys()) {
                try {
                    UUID playerId = UUID.fromString(uuidKey);
                    ListTag list = pTag.getList(uuidKey, Tag.TAG_STRING);
                    var set = data.pendingRecoveryRefs.computeIfAbsent(playerId, k -> new java.util.LinkedHashSet<>());
                    for (int i = 0; i < list.size() && set.size() < MAX_PENDING_RECOVERY_PER_PLAYER; i++) {
                        try {
                            set.add(UUID.fromString(list.getString(i)));
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        if (root.contains("journal_pruned_ids", Tag.TAG_COMPOUND)) {
            CompoundTag pTag = root.getCompound("journal_pruned_ids");
            for (String uuidKey : pTag.getAllKeys()) {
                try {
                    UUID playerId = UUID.fromString(uuidKey);
                    ListTag list = pTag.getList(uuidKey, Tag.TAG_STRING);
                    var set = data.prunedNoteIds.computeIfAbsent(playerId, k -> new java.util.LinkedHashSet<>());
                    for (int i = 0; i < list.size() && set.size() < MAX_NOTES_PER_PLAYER; i++) {
                        try {
                            set.add(UUID.fromString(list.getString(i)));
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        if (root.contains("persisted_topic_unlocks", Tag.TAG_COMPOUND)) {
            CompoundTag uTag = root.getCompound("persisted_topic_unlocks");
            for (String pKey : uTag.getAllKeys()) {
                try {
                    UUID playerId = UUID.fromString(pKey);
                    CompoundTag cMap = uTag.getCompound(pKey);
                    Map<UUID, java.util.Set<String>> byChar =
                            data.persistedTopicUnlocks.computeIfAbsent(playerId, k -> new LinkedHashMap<>());
                    for (String cKey : cMap.getAllKeys()) {
                        try {
                            UUID charId = UUID.fromString(cKey);
                            ListTag list = cMap.getList(cKey, Tag.TAG_STRING);
                            var set = byChar.computeIfAbsent(charId, k -> new java.util.LinkedHashSet<>());
                            for (int i = 0; i < list.size() && set.size() < MAX_UNLOCK_TOPICS_PER_CHARACTER; i++) {
                                String t = list.getString(i);
                                if (!t.isBlank()) {
                                    set.add(t.trim().toLowerCase(java.util.Locale.ROOT));
                                }
                            }
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        if (root.contains("state_change_notices", Tag.TAG_COMPOUND)) {
            data.stateChangeNotices.loadFrom(root.getCompound("state_change_notices"));
        }
        if (root.contains("journal_revisions", Tag.TAG_COMPOUND)) {
            CompoundTag revTag = root.getCompound("journal_revisions");
            for (String uuidKey : revTag.getAllKeys()) {
                try {
                    long rev = revTag.getLong(uuidKey);
                    if (rev > 0L) {
                        data.journalRevisions.put(UUID.fromString(uuidKey), rev);
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        // Legacy archived_player_ids was incomplete. Discover cold shards directly by UUID.
        return data;
    }
}
