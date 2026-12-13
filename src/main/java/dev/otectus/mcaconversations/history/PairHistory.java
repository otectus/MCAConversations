package dev.otectus.mcaconversations.history;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Everything one villager and one player share (spec §8.1).
 *
 * <p>Threads, commitments, claims and recency are all keyed by the <em>pair</em> rather than by the
 * villager, because they are all things that exist only between two people: a promise made to one
 * player is not owed to another, and a secret told to one is not known by the village. Episodes are
 * deliberately <b>not</b> here — an episode belongs to the villager and can be discussed by anyone
 * who has heard of it, which is what makes shared knowledge and privacy separable.
 *
 * <p>Mutating methods return {@code true} when something actually changed, so the saved-data wrapper
 * marks the world dirty on a real mutation and not on a read (spec §21.6).
 */
public final class PairHistory {

    /**
     * Subjects whose last decision is remembered.
     *
     * <p>Small on purpose. This is what a callback names, and a callback is only worth making about
     * something recent enough that the player remembers it too — sixteen subjects is already more
     * than one pair will revisit. Over the cap the oldest decision goes, which is the one whose
     * callback would have landed as "you said something about this once" anyway.
     */
    public static final int MAX_EXCHANGES = 16;

    private final Map<String, SharedThreadRecord> threads = new LinkedHashMap<>();
    private final Map<String, CommitmentRecord> commitments = new LinkedHashMap<>();
    private final Map<String, PlayerClaimRecord> claims = new LinkedHashMap<>();
    private final Map<String, StanceEchoRecord> exchanges = new LinkedHashMap<>();
    private TopicRecencyRecord recency = TopicRecencyRecord.EMPTY;
    private long firstMetDay = Long.MIN_VALUE;
    private long lastTalkedDay = Long.MIN_VALUE;

    /**
     * Distinct days this pair had a meaningful exchange (Stability spec §8.5). Counted on the
     * monotonic game-time day, so {@code /time set} can never mint an extra one, and a clock that
     * reads earlier than the last credited day credits nothing.
     */
    private int contactDays;
    private long lastContactDay = Long.MIN_VALUE;
    /** Whether the contact record has been initialised; the legacy decision is taken exactly then. */
    private boolean contactInitialized;
    /** Provenance: an upgraded world's one-time import treated this pair as already acquainted. */
    private boolean legacyContact;

    /** Upper bound on the day counter, so a corrupted save cannot carry an absurd value forward. */
    public static final int MAX_CONTACT_DAYS = 100_000;

    /**
     * Told when this pair speaks, so the villager that owns the pair can keep its own activity day
     * without polling every pair it holds. Set by {@link VillagerHistory} when it hands the record out
     * or reads one back; a pair built on its own — a unit test, a throwaway — simply has nobody to tell.
     */
    private java.util.function.LongConsumer talkListener = day -> { };

    /** Records this load discarded to fit the caps. Transient: it describes one read, not the state. */
    private int discardedOnLoad;

    // --- Threads ------------------------------------------------------------------------------------

    public Optional<SharedThreadRecord> thread(String templateId) {
        return Optional.ofNullable(threads.get(normalize(templateId)));
    }

    public List<SharedThreadRecord> threads() {
        return List.copyOf(threads.values());
    }

    /** Threads that may be offered today, most recently active first. */
    public List<SharedThreadRecord> resumable(long today) {
        List<SharedThreadRecord> out = new ArrayList<>();
        for (SharedThreadRecord thread : threads.values()) {
            if (thread.isReady(today)) {
                out.add(thread);
            }
        }
        out.sort(Comparator.comparingLong(SharedThreadRecord::lastMentionedDay).reversed());
        return List.copyOf(out);
    }

    /** The unrepaired rupture between this pair, if there is one. */
    public Optional<SharedThreadRecord> rupture() {
        for (SharedThreadRecord thread : threads.values()) {
            if (thread.status() == ThreadStatus.RUPTURED) {
                return Optional.of(thread);
            }
        }
        return Optional.empty();
    }

    public boolean putThread(SharedThreadRecord thread) {
        if (thread == null || thread.templateId().isEmpty()) {
            return false;
        }
        SharedThreadRecord existing = threads.get(thread.key());
        if (thread.equals(existing)) {
            return false;
        }
        if (existing == null && threads.size() >= HistoryCaps.threadsPerPair() && !pruneOneThread()) {
            return false;
        }
        threads.put(thread.key(), thread);
        return true;
    }

    /**
     * Drops one closed or lapsed thread to make room.
     *
     * <p>Never a live one, and never a rupture: a pair at the thread cap with nothing closed simply
     * does not open a new thread, which is the correct outcome — losing an unresolved obligation to
     * make room for a new subject would be exactly the untracked-promise failure (spec §8.8).
     */
    private boolean pruneOneThread() {
        String victim = null;
        long oldest = Long.MAX_VALUE;
        for (Map.Entry<String, SharedThreadRecord> entry : threads.entrySet()) {
            SharedThreadRecord thread = entry.getValue();
            if (!thread.status().isClosed() || thread.hasObligation()) {
                continue;
            }
            long day = thread.lastMentionedDay();
            if (day < oldest || (day == oldest && victim != null && entry.getKey().compareTo(victim) < 0)) {
                oldest = day;
                victim = entry.getKey();
            }
        }
        if (victim == null) {
            return false;
        }
        threads.remove(victim);
        return true;
    }

    // --- Commitments --------------------------------------------------------------------------------

    public Optional<CommitmentRecord> commitment(String id) {
        return Optional.ofNullable(commitments.get(normalize(id)));
    }

    public List<CommitmentRecord> commitments() {
        return List.copyOf(commitments.values());
    }

    /** Outstanding promises whose due day has arrived, oldest first. */
    public List<CommitmentRecord> due(long today) {
        List<CommitmentRecord> out = new ArrayList<>();
        for (CommitmentRecord commitment : commitments.values()) {
            if (commitment.isDue(today) && commitment.resolver().isAvailable()) {
                out.add(commitment);
            }
        }
        out.sort(Comparator.comparingLong(c -> c.dueDay().orElse(c.createdDay())));
        return List.copyOf(out);
    }

    public boolean putCommitment(CommitmentRecord commitment) {
        if (commitment == null || commitment.id().isEmpty()) {
            return false;
        }
        CommitmentRecord existing = commitments.get(commitment.id());
        if (commitment.equals(existing)) {
            return false;
        }
        if (existing == null && commitments.size() >= HistoryCaps.commitmentsPerPair()
                && !pruneOneCommitment()) {
            return false;
        }
        commitments.put(commitment.id(), commitment);
        return true;
    }

    /**
     * Drops one settled promise to make room.
     *
     * <p>Settled promises are the only ones that may be forgotten. A pair at the cap with nothing
     * settled records no new promise, which is the correct outcome: losing an outstanding one to make
     * room for another is the untracked-promise failure the caps exist to prevent (spec §8.8).
     */
    private boolean pruneOneCommitment() {
        String victim = null;
        long oldest = Long.MAX_VALUE;
        for (Map.Entry<String, CommitmentRecord> entry : commitments.entrySet()) {
            CommitmentRecord candidate = entry.getValue();
            if (!candidate.state().isSettled()) {
                continue;
            }
            long day = candidate.resolvedDay().orElse(candidate.createdDay());
            if (day < oldest || (day == oldest && victim != null && entry.getKey().compareTo(victim) < 0)) {
                oldest = day;
                victim = entry.getKey();
            }
        }
        if (victim == null) {
            return false;
        }
        commitments.remove(victim);
        return true;
    }

    // --- Player claims --------------------------------------------------------------------------------

    public Optional<PlayerClaimRecord> claim(String type) {
        return Optional.ofNullable(claims.get(normalize(type)));
    }

    public List<PlayerClaimRecord> claims() {
        return List.copyOf(claims.values());
    }

    /** Claims the player has contradicted and not yet clarified. */
    public List<PlayerClaimRecord> disputedClaims() {
        List<PlayerClaimRecord> out = new ArrayList<>();
        for (PlayerClaimRecord claim : claims.values()) {
            if (claim.disputed()) {
                out.add(claim);
            }
        }
        return List.copyOf(out);
    }

    /**
     * Records a claim.
     *
     * <p>A second, different answer for the same type does not overwrite: it produces a disputed
     * record that still carries the old value, so a clarification scene can refer to both
     * (spec §8.6).
     */
    public boolean recordClaim(PlayerClaimRecord claim) {
        if (claim == null || !claim.isAttributable()) {
            return false;
        }
        PlayerClaimRecord existing = claims.get(claim.type());
        if (existing != null) {
            PlayerClaimRecord updated = existing.contradictedBy(claim.value(), claim.sourceReply(), claim.day());
            if (updated.equals(existing)) {
                return false;
            }
            claims.put(claim.type(), updated);
            return true;
        }
        if (claims.size() >= HistoryCaps.claimsPerPair() && !pruneOneClaim()) {
            return false;
        }
        claims.put(claim.type(), claim);
        return true;
    }

    /**
     * Drops the oldest settled claim to make room; never a disputed one.
     *
     * <p>A disputed claim is the only kind a scene still has something to say about — it is the pair's
     * open question — so it outranks every quiet answer that has never been contradicted.
     */
    private boolean pruneOneClaim() {
        String victim = claims.entrySet().stream()
                .filter(entry -> !entry.getValue().disputed())
                .min(Comparator.<Map.Entry<String, PlayerClaimRecord>>comparingLong(
                                entry -> entry.getValue().day())
                        .thenComparing(Map.Entry.comparingByKey()))
                .map(Map.Entry::getKey)
                .orElse(null);
        if (victim == null) {
            return false;
        }
        claims.remove(victim);
        return true;
    }

    public boolean clarifyClaim(String type, long day) {
        PlayerClaimRecord existing = claims.get(normalize(type));
        if (existing == null) {
            return false;
        }
        PlayerClaimRecord updated = existing.clarified(day);
        if (updated.equals(existing)) {
            return false;
        }
        claims.put(existing.type(), updated);
        return true;
    }

    // --- Decisions --------------------------------------------------------------------------------

    /** What was last decided about {@code subject} between these two, if anything was. */
    public Optional<StanceEchoRecord> exchange(String subject) {
        return Optional.ofNullable(exchanges.get(normalize(subject)));
    }

    /** Every remembered decision, newest day first. */
    public List<StanceEchoRecord> exchanges() {
        List<StanceEchoRecord> out = new ArrayList<>(exchanges.values());
        out.sort(Comparator.comparingLong(StanceEchoRecord::day).reversed());
        return List.copyOf(out);
    }

    /**
     * Remembers how one subject was last left.
     *
     * <p>One row per subject rather than a log: a callback wants the state the subject was left in,
     * and the fourth-most-recent thing said about the ink is not that. Re-deciding a subject
     * overwrites, which is the correct behaviour — the player changed their mind, and the villager
     * should remember the mind they ended up with.
     */
    public boolean recordExchange(StanceEchoRecord exchange) {
        if (exchange == null || !exchange.isMeaningful()) {
            return false;
        }
        StanceEchoRecord existing = exchanges.get(exchange.subject());
        if (exchange.equals(existing)) {
            return false;
        }
        exchanges.put(exchange.subject(), exchange);
        if (exchanges.size() > MAX_EXCHANGES) {
            exchanges.entrySet().stream()
                    .min(Comparator.comparingLong(entry -> entry.getValue().day()))
                    .map(Map.Entry::getKey)
                    .ifPresent(exchanges::remove);
        }
        return true;
    }

    // --- Recency and the shared clock -----------------------------------------------------------------

    public TopicRecencyRecord recency() {
        return recency;
    }

    public boolean recordPlayed(String scene, String subject, String shape, String topic, long day) {
        TopicRecencyRecord updated = recency.played(scene, subject, shape, topic, day);
        boolean changed = !updated.equals(recency) || lastTalkedDay != day;
        recency = updated;
        if (firstMetDay == Long.MIN_VALUE) {
            firstMetDay = day;
        }
        lastTalkedDay = day;
        talkListener.accept(day);
        return changed;
    }

    public boolean recordInitiative(long day) {
        recency = recency.initiated(day);
        return true;
    }

    /** Marks that the pair spoke today at all, whether or not a contracted scene was played. */
    public boolean touch(long day) {
        boolean changed = false;
        if (firstMetDay == Long.MIN_VALUE) {
            firstMetDay = day;
            changed = true;
        }
        if (lastTalkedDay != day) {
            lastTalkedDay = day;
            changed = true;
        }
        talkListener.accept(day);
        return changed;
    }

    // --- Social contact (1.8.0) -------------------------------------------------------------------------

    public int contactDays() {
        return contactDays;
    }

    public boolean contactInitialized() {
        return contactInitialized;
    }

    public boolean legacyContact() {
        return legacyContact;
    }

    /**
     * Credits one meaningful exchange on {@code gameDay} — at most one per day, whatever happened in it.
     *
     * <p>The first credit initialises the record and settles, once and for good, whether this pair was
     * imported as a legacy relationship: {@code legacyAtInit} is only read then. Every later credit
     * ignores it, so a heart total that rises after the upgrade can never retroactively become legacy.
     */
    public boolean recordContact(long gameDay, boolean legacyAtInit) {
        boolean changed = false;
        if (!contactInitialized) {
            contactInitialized = true;
            legacyContact = legacyAtInit;
            changed = true;
        }
        if (lastContactDay == Long.MIN_VALUE || gameDay > lastContactDay) {
            contactDays = Math.min(MAX_CONTACT_DAYS, contactDays + 1);
            lastContactDay = gameDay;
            talkListener.accept(gameDay);
            changed = true;
        }
        return changed;
    }

    /** The day this pair first spoke; empty on a save that predates the history store (spec §22.2). */
    public java.util.OptionalLong firstMetDay() {
        return firstMetDay == Long.MIN_VALUE ? java.util.OptionalLong.empty()
                : java.util.OptionalLong.of(firstMetDay);
    }

    public java.util.OptionalLong lastTalkedDay() {
        return lastTalkedDay == Long.MIN_VALUE ? java.util.OptionalLong.empty()
                : java.util.OptionalLong.of(lastTalkedDay);
    }

    public boolean isEmpty() {
        return threads.isEmpty() && commitments.isEmpty() && claims.isEmpty() && exchanges.isEmpty()
                && recency.equals(TopicRecencyRecord.EMPTY) && firstMetDay == Long.MIN_VALUE
                && !contactInitialized;
    }

    // --- Pruning ---------------------------------------------------------------------------------------

    /**
     * Drops what has expired, in the plan's declared order: expired low-salience, then resolved and
     * already consumed, then oldest neutral (spec §8.8).
     *
     * @return how many records were removed
     */
    public int prune(long today) {
        int removed = 0;
        List<String> lapsed = new ArrayList<>();
        for (Map.Entry<String, SharedThreadRecord> entry : threads.entrySet()) {
            SharedThreadRecord thread = entry.getValue();
            if (!thread.status().isLive() || thread.hasObligation()) {
                continue;
            }
            if (thread.hasLapsed(today)) {
                lapsed.add(entry.getKey());
            }
        }
        for (String key : lapsed) {
            SharedThreadRecord thread = threads.get(key);
            // Lapsing is a status change, not a deletion: "we never finished that" is content.
            threads.put(key, thread.withStatus(ThreadStatus.LAPSED, today));
            removed++; // A state transition also needs a dirty save, even without a deletion.
        }
        List<String> settled = new ArrayList<>();
        for (Map.Entry<String, CommitmentRecord> entry : commitments.entrySet()) {
            CommitmentRecord commitment = entry.getValue();
            if (commitment.state().isSettled()
                    && today - commitment.resolvedDay().orElse(commitment.createdDay())
                            > HistoryCaps.episodeRetentionDays()) {
                settled.add(entry.getKey());
            }
        }
        for (String key : settled) {
            commitments.remove(key);
            removed++;
        }
        return removed;
    }

    // --- Persistence -----------------------------------------------------------------------------------

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.put("threads", saveList(new TreeMap<>(threads).values().stream()
                .map(SharedThreadRecord::save).toList()));
        tag.put("commitments", saveList(new TreeMap<>(commitments).values().stream()
                .map(CommitmentRecord::save).toList()));
        tag.put("claims", saveList(new TreeMap<>(claims).values().stream()
                .map(PlayerClaimRecord::save).toList()));
        if (!exchanges.isEmpty()) {
            // Absent when there are none, so a save written before 1.5.0 and one written after it
            // with nothing decided are byte-identical.
            tag.put("exchanges", saveList(new TreeMap<>(exchanges).values().stream()
                    .map(StanceEchoRecord::save).toList()));
        }
        CompoundTag recencyTag = recency.save();
        if (!recencyTag.isEmpty()) {
            tag.put("recency", recencyTag);
        }
        if (firstMetDay != Long.MIN_VALUE) {
            tag.putLong("first_met", firstMetDay);
        }
        if (lastTalkedDay != Long.MIN_VALUE) {
            tag.putLong("last_talked", lastTalkedDay);
        }
        if (contactInitialized) {
            // Absent until a pair's first credited exchange, so every pre-1.8.0 pair saves unchanged.
            CompoundTag contact = new CompoundTag();
            contact.putInt("days", contactDays);
            if (lastContactDay != Long.MIN_VALUE) {
                contact.putLong("last", lastContactDay);
            }
            contact.putBoolean("legacy", legacyContact);
            tag.put("contact", contact);
        }
        return tag;
    }

    public static PairHistory load(CompoundTag tag) {
        PairHistory history = new PairHistory();
        if (tag == null) {
            return history;
        }
        forEachCompound(tag, "threads", row ->
                SharedThreadRecord.load(row).ifPresent(t -> history.threads.put(t.key(), t)));
        forEachCompound(tag, "commitments", row ->
                CommitmentRecord.load(row).ifPresent(c -> history.commitments.put(c.id(), c)));
        forEachCompound(tag, "claims", row ->
                PlayerClaimRecord.load(row).ifPresent(c -> history.claims.put(c.type(), c)));
        // Absent in every save written before 1.5.0, which loads as "nothing has been decided yet"
        // rather than as a migration — there is no earlier form of this to convert.
        forEachCompound(tag, "exchanges", row ->
                StanceEchoRecord.load(row).ifPresent(e -> history.exchanges.put(e.subject(), e)));
        if (tag.contains("recency", Tag.TAG_COMPOUND)) {
            // The record bounds its own four levels in its constructor, keeping the most recent
            // stamps - the same entries the mutation path would have kept.
            history.recency = TopicRecencyRecord.load(tag.getCompound("recency"));
        }
        history.firstMetDay = tag.contains("first_met") ? tag.getLong("first_met") : Long.MIN_VALUE;
        history.lastTalkedDay = tag.contains("last_talked") ? tag.getLong("last_talked") : Long.MIN_VALUE;
        if (tag.contains("contact", Tag.TAG_COMPOUND)) {
            CompoundTag contact = tag.getCompound("contact");
            history.contactInitialized = true;
            history.contactDays = Math.max(0, Math.min(MAX_CONTACT_DAYS, contact.getInt("days")));
            history.lastContactDay = contact.contains("last") ? contact.getLong("last") : Long.MIN_VALUE;
            history.legacyContact = contact.getBoolean("legacy");
        }
        history.discardedOnLoad = history.enforceLoadedCaps();
        return history;
    }

    /**
     * Applies every declared cap to what has just been read, and returns how many records that cost.
     *
     * <p>A file is not a caller. Nothing stops a hand-edited or corrupted save from holding ten
     * thousand threads for one pair, and until this existed the caps were enforced on the way in and
     * ignored on the way back — which is the same as not having them, because a world reloads.
     *
     * <p>Each collection is reduced in two stages, and the split is the whole design:
     *
     * <ol>
     *   <li><b>The mutation rule, verbatim.</b> The same private eviction the live path uses runs
     *       until the configured cap is met, so a pair that was over its cap keeps exactly the records
     *       it would have kept had it reached the cap one conversation at a time: settled promises go
     *       before outstanding ones, closed threads before obligations, quiet claims before
     *       disputed ones.</li>
     *   <li><b>The hard ceiling, unconditionally.</b> When the mutation rule refuses — a pair whose
     *       thousands of threads all carry obligations — the remainder is still cut down to the hard
     *       constant, oldest day first. Refusing here would preserve the unbounded growth the caps
     *       exist to stop, so past the hard ceiling "never drop an obligation" gives way to "a world
     *       must stay loadable". The original file is copied aside before that happens
     *       ({@code mcaconversations_history_backup}), which is the reason that backup exists.</li>
     * </ol>
     */
    private int enforceLoadedCaps() {
        int discarded = 0;
        while (threads.size() > HistoryCaps.threadsPerPair() && pruneOneThread()) {
            discarded++;
        }
        discarded += trimToHardCap(threads, HistoryCaps.HARD_THREADS_PER_PAIR,
                SharedThreadRecord::lastMentionedDay);

        while (commitments.size() > HistoryCaps.commitmentsPerPair() && pruneOneCommitment()) {
            discarded++;
        }
        discarded += trimToHardCap(commitments, HistoryCaps.HARD_COMMITMENTS_PER_PAIR,
                commitment -> commitment.resolvedDay().orElse(commitment.createdDay()));

        while (claims.size() > HistoryCaps.claimsPerPair() && pruneOneClaim()) {
            discarded++;
        }
        discarded += trimToHardCap(claims, HistoryCaps.HARD_CLAIMS_PER_PAIR, PlayerClaimRecord::day);

        // Exchanges have one cap rather than two, and their mutation rule - drop the oldest - never
        // refuses, so the single loop covers both stages.
        discarded += trimToHardCap(exchanges, MAX_EXCHANGES, StanceEchoRecord::day);
        return discarded;
    }

    /**
     * Cuts one collection down to {@code cap}, oldest day first and ties broken by key.
     *
     * <p>Deterministic on purpose: two servers handed the same file must keep the same records, or a
     * multiplayer world's history depends on which machine opened it.
     */
    private static <T> int trimToHardCap(Map<String, T> values, int cap,
                                         java.util.function.ToLongFunction<T> day) {
        if (values.size() <= cap) {
            return 0;
        }
        List<Map.Entry<String, T>> ordered = new ArrayList<>(values.entrySet());
        ordered.sort(Comparator
                .<Map.Entry<String, T>>comparingLong(entry -> day.applyAsLong(entry.getValue()))
                .thenComparing(Map.Entry.comparingByKey()));
        int discarded = values.size() - cap;
        for (int i = 0; i < discarded; i++) {
            values.remove(ordered.get(i).getKey());
        }
        return discarded;
    }

    /** How many records the load that built this pair had to discard to fit the caps. */
    int discardedOnLoad() {
        return discardedOnLoad;
    }

    /**
     * Points this pair at the villager that owns it, so one conversation updates both.
     *
     * <p>Package-private: only {@link VillagerHistory} may claim a pair, because only the villager has
     * an activity day for the pair to feed.
     */
    void listenForTalk(java.util.function.LongConsumer listener) {
        talkListener = listener == null ? day -> { } : listener;
        if (lastTalkedDay != Long.MIN_VALUE) {
            // A pair read back from disk has already spoken; the villager needs to hear that once.
            talkListener.accept(lastTalkedDay);
        }
    }

    private static ListTag saveList(List<CompoundTag> rows) {
        ListTag list = new ListTag();
        list.addAll(rows);
        return list;
    }

    private static void forEachCompound(CompoundTag tag, String key, java.util.function.Consumer<CompoundTag> action) {
        if (!tag.contains(key, Tag.TAG_LIST)) {
            return;
        }
        ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            action.accept(list.getCompound(i));
        }
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
