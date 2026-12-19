package dev.otectus.mcaconversations.compat.state;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Conversations' own long-lived Townstead integration state: per-partition transition baselines, a
 * durable deduplication ledger, and paused obligations. Loader-neutral, so both ports share one codec;
 * the {@code SavedData} wrapper around it is the only loader-specific part.
 *
 * <p>Format 1 (tag names are the schema):
 * <pre>
 * format: INT = 1
 * transitions: [{dim, kind, subject?, village?, object?, baseline, sequence, lastGameTick, announced}]
 * seen:        [{key, firstGameTick, expiresGameTick}]
 * suspended:   [{obligation, player, subject, dim, dependency, remaining, unit, pausedAt}]
 * </pre>
 *
 * <p>No Townstead data, story content, display text or viewer state is stored. Rows that fail
 * validation are dropped and counted ({@link #quarantined()}); a file written by a newer format is
 * kept byte for byte and never rewritten ({@link #writable()} is false), so a downgrade cannot destroy
 * it. Every collection is bounded; under pressure new entries are refused rather than live ones
 * evicted.
 */
public final class TownsteadIntegrationState {

    public static final int FORMAT = 1;
    public static final int MAX_TRANSITIONS = 4096;
    public static final int MAX_SEEN = 8192;
    public static final int MAX_SUSPENDED = 4096;
    public static final int MAX_ID_BYTES = 256;
    public static final String UNIT_TICK = "game_tick";
    public static final String UNIT_DAY = "game_day";

    /** One partition's last accepted baseline. */
    public record Transition(String dim, String kind, @Nullable UUID subject, @Nullable Integer village,
                             @Nullable String object, String baseline, long sequence, long lastGameTick,
                             boolean announced) {

        String partition() {
            return partitionKey(dim, kind, subject, village, object);
        }
    }

    /** A claimed event identity, kept until it can no longer be replayed. */
    public record Seen(String key, long firstGameTick, long expiresGameTick) {
    }

    /** An obligation whose clock is paused while what it depends on is unavailable. */
    public record Suspension(UUID obligation, UUID player, UUID subject, String dim, String dependency,
                             long remaining, String unit, long pausedAt) {
    }

    /** What {@link #observe} found. */
    public enum Edge {
        /** First sight (or reseed after a gap): baseline stored, nothing to announce. */
        SEEDED,
        /** Same as the stored baseline. */
        UNCHANGED,
        /** A genuine change: the sequence advanced. */
        CHANGED,
        /** No room for a new partition: nothing stored, nothing to announce. */
        SKIPPED
    }

    public record Observation(Edge edge, long sequence, String eventKey) {
    }

    private final Map<String, Transition> transitions = new LinkedHashMap<>();
    private final Map<String, Seen> seen = new LinkedHashMap<>();
    private final Map<UUID, Suspension> suspended = new LinkedHashMap<>();
    private int quarantined;
    private boolean writable = true;
    /** The original tag of a newer-format file, preserved unmodified. */
    @Nullable
    private CompoundTag foreign;

    public boolean writable() {
        return writable;
    }

    public int quarantined() {
        return quarantined;
    }

    public int transitionCount() {
        return transitions.size();
    }

    public int seenCount() {
        return seen.size();
    }

    public int suspendedCount() {
        return suspended.size();
    }

    // --- transitions ----------------------------------------------------------------------------

    /**
     * Records {@code baseline} for one partition. A missing partition seeds silently; an equal baseline
     * is unchanged; a different one advances the sequence exactly once and returns the event key a
     * caller claims through {@link #claim}. Returns {@link Edge#SKIPPED} (and stores nothing) when the
     * state is read-only, an id is out of bounds, or a new partition would exceed the cap.
     */
    public Observation observe(String dim, String kind, @Nullable UUID subject, @Nullable Integer village,
                               @Nullable String object, String baseline, long gameTick) {
        if (!writable || !bounded(dim) || !bounded(kind) || (object != null && !bounded(object))
                || baseline == null || !bounded(baseline)) {
            return new Observation(Edge.SKIPPED, 0L, "");
        }
        String partition = partitionKey(dim, kind, subject, village, object);
        Transition prior = transitions.get(partition);
        if (prior == null) {
            if (transitions.size() >= MAX_TRANSITIONS) {
                return new Observation(Edge.SKIPPED, 0L, "");
            }
            transitions.put(partition, new Transition(dim, kind, subject, village, object, baseline, 0L, gameTick,
                    false));
            return new Observation(Edge.SEEDED, 0L, "");
        }
        if (prior.baseline().equals(baseline)) {
            return new Observation(Edge.UNCHANGED, prior.sequence(), "");
        }
        long sequence = prior.sequence() + 1;
        transitions.put(partition, new Transition(dim, kind, subject, village, object, baseline, sequence,
                gameTick, false));
        String key = eventKey(dim, kind, subject == null ? "" : subject.toString(),
                object == null ? (village == null ? "" : village.toString()) : object,
                prior.baseline(), baseline, Long.toString(sequence));
        return new Observation(Edge.CHANGED, sequence, key);
    }

    /** Marks a partition's current edge as announced. */
    public void markAnnounced(String dim, String kind, @Nullable UUID subject, @Nullable Integer village,
                              @Nullable String object) {
        String partition = partitionKey(dim, kind, subject, village, object);
        Transition t = transitions.get(partition);
        if (writable && t != null && !t.announced()) {
            transitions.put(partition, new Transition(t.dim(), t.kind(), t.subject(), t.village(), t.object(),
                    t.baseline(), t.sequence(), t.lastGameTick(), true));
        }
    }

    public Optional<Transition> transition(String dim, String kind, @Nullable UUID subject,
                                           @Nullable Integer village, @Nullable String object) {
        return Optional.ofNullable(transitions.get(partitionKey(dim, kind, subject, village, object)));
    }

    /** Drops one partition. False when there was none, or the state is read-only. */
    public boolean forgetTransition(String dim, String kind, @Nullable UUID subject, @Nullable Integer village,
                                    @Nullable String object) {
        return writable && transitions.remove(partitionKey(dim, kind, subject, village, object)) != null;
    }

    /** Drops every partition of one subject (a villager that died or moved), so it reseeds silently. */
    public boolean forgetSubject(UUID subject) {
        return writable && transitions.values().removeIf(t -> subject.equals(t.subject()));
    }

    // --- deduplication --------------------------------------------------------------------------

    /**
     * Claims an event identity until {@code expiresGameTick}. False when it was already claimed (a
     * replay), when the key is malformed, or when the ledger is full of unexpired claims: an unexpired
     * claim is never discarded to make room for another announcement.
     */
    public boolean claim(String key, long gameTick, long expiresGameTick) {
        if (!writable || key == null || key.isEmpty() || !bounded(key)) {
            return false;
        }
        Seen existing = seen.get(key);
        if (existing != null && existing.expiresGameTick() > gameTick) {
            return false;
        }
        if (existing == null && seen.size() >= MAX_SEEN) {
            prune(gameTick);
            if (seen.size() >= MAX_SEEN) {
                return false;
            }
        }
        seen.put(key, new Seen(key, gameTick, Math.max(gameTick, expiresGameTick)));
        return true;
    }

    public boolean claimed(String key, long gameTick) {
        Seen existing = key == null ? null : seen.get(key);
        return existing != null && existing.expiresGameTick() > gameTick;
    }

    /** Drops expired claims. True when anything changed. */
    public boolean prune(long gameTick) {
        return writable && seen.values().removeIf(s -> s.expiresGameTick() <= gameTick);
    }

    // --- suspensions ----------------------------------------------------------------------------

    /**
     * Pauses an obligation's clock. An obligation already paused keeps its first record (the clock
     * stopped then). False at capacity or when read-only; the caller must then leave the obligation
     * unjudged rather than judge it.
     */
    public boolean suspend(Suspension suspension) {
        if (!writable || suspension == null || suspension.obligation() == null || suspension.player() == null
                || suspension.subject() == null || !bounded(suspension.dim()) || !bounded(suspension.dependency())
                || !(UNIT_TICK.equals(suspension.unit()) || UNIT_DAY.equals(suspension.unit()))
                || suspension.remaining() < 0 || suspension.pausedAt() < 0) {
            return false;
        }
        if (suspended.containsKey(suspension.obligation())) {
            return true;
        }
        if (suspended.size() >= MAX_SUSPENDED) {
            return false;
        }
        suspended.put(suspension.obligation(), suspension);
        return true;
    }

    public Optional<Suspension> suspension(UUID obligation) {
        return Optional.ofNullable(obligation == null ? null : suspended.get(obligation));
    }

    /** Removes and returns a paused obligation's record. */
    public Optional<Suspension> resume(UUID obligation) {
        if (!writable || obligation == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(suspended.remove(obligation));
    }

    public boolean atSuspensionCapacity() {
        return suspended.size() >= MAX_SUSPENDED;
    }

    public Collection<Suspension> suspensions() {
        return List.copyOf(suspended.values());
    }

    // --- codec ----------------------------------------------------------------------------------

    public CompoundTag write(CompoundTag tag) {
        if (!writable && foreign != null) {
            return foreign.copy();
        }
        tag.putInt("format", FORMAT);
        ListTag ts = new ListTag();
        for (Transition t : transitions.values()) {
            CompoundTag row = new CompoundTag();
            row.putString("dim", t.dim());
            row.putString("kind", t.kind());
            if (t.subject() != null) {
                row.putUUID("subject", t.subject());
            }
            if (t.village() != null) {
                row.putInt("village", t.village());
            }
            if (t.object() != null) {
                row.putString("object", t.object());
            }
            row.putString("baseline", t.baseline());
            row.putLong("sequence", t.sequence());
            row.putLong("lastGameTick", t.lastGameTick());
            row.putByte("announced", (byte) (t.announced() ? 1 : 0));
            ts.add(row);
        }
        tag.put("transitions", ts);
        ListTag ss = new ListTag();
        for (Seen s : seen.values()) {
            CompoundTag row = new CompoundTag();
            row.putString("key", s.key());
            row.putLong("firstGameTick", s.firstGameTick());
            row.putLong("expiresGameTick", s.expiresGameTick());
            ss.add(row);
        }
        tag.put("seen", ss);
        ListTag ps = new ListTag();
        for (Suspension p : suspended.values()) {
            CompoundTag row = new CompoundTag();
            row.putUUID("obligation", p.obligation());
            row.putUUID("player", p.player());
            row.putUUID("subject", p.subject());
            row.putString("dim", p.dim());
            row.putString("dependency", p.dependency());
            row.putLong("remaining", p.remaining());
            row.putString("unit", p.unit());
            row.putLong("pausedAt", p.pausedAt());
            ps.add(row);
        }
        tag.put("suspended", ps);
        return tag;
    }

    public static TownsteadIntegrationState read(@Nullable CompoundTag tag) {
        TownsteadIntegrationState state = new TownsteadIntegrationState();
        if (tag == null || tag.isEmpty()) {
            return state;
        }
        int format = tag.contains("format", Tag.TAG_INT) ? tag.getInt("format") : FORMAT;
        if (format > FORMAT) {
            state.writable = false;
            state.foreign = tag.copy();
            return state;
        }
        for (Tag raw : tag.getList("transitions", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) raw;
            String dim = row.getString("dim");
            String kind = row.getString("kind");
            String baseline = row.getString("baseline");
            long sequence = row.getLong("sequence");
            long last = row.getLong("lastGameTick");
            byte announced = row.getByte("announced");
            String object = row.contains("object", Tag.TAG_STRING) ? row.getString("object") : null;
            if (!bounded(dim) || !bounded(kind) || !bounded(baseline) || (object != null && !bounded(object))
                    || sequence < 0 || last < 0 || (announced != 0 && announced != 1)
                    || (row.contains("subject") && !row.hasUUID("subject"))
                    || state.transitions.size() >= MAX_TRANSITIONS) {
                state.quarantined++;
                continue;
            }
            Transition t = new Transition(dim, kind, row.hasUUID("subject") ? row.getUUID("subject") : null,
                    row.contains("village", Tag.TAG_INT) ? row.getInt("village") : null, object, baseline,
                    sequence, last, announced == 1);
            state.transitions.put(t.partition(), t);
        }
        for (Tag raw : tag.getList("seen", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) raw;
            String key = row.getString("key");
            long first = row.getLong("firstGameTick");
            long expires = row.getLong("expiresGameTick");
            if (key.isEmpty() || !bounded(key) || first < 0 || expires < first || state.seen.size() >= MAX_SEEN) {
                state.quarantined++;
                continue;
            }
            state.seen.put(key, new Seen(key, first, expires));
        }
        for (Tag raw : tag.getList("suspended", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) raw;
            if (!row.hasUUID("obligation") || !row.hasUUID("player") || !row.hasUUID("subject")) {
                state.quarantined++;
                continue;
            }
            Suspension s = new Suspension(row.getUUID("obligation"), row.getUUID("player"), row.getUUID("subject"),
                    row.getString("dim"), row.getString("dependency"), row.getLong("remaining"),
                    row.getString("unit"), row.getLong("pausedAt"));
            // Already-active obligations are preserved even past the cap for new ones.
            if (!bounded(s.dim()) || !bounded(s.dependency()) || s.remaining() < 0 || s.pausedAt() < 0
                    || !(UNIT_TICK.equals(s.unit()) || UNIT_DAY.equals(s.unit()))) {
                state.quarantined++;
                continue;
            }
            state.suspended.put(s.obligation(), s);
        }
        return state;
    }

    // --- keys -----------------------------------------------------------------------------------

    static String partitionKey(String dim, String kind, @Nullable UUID subject, @Nullable Integer village,
                               @Nullable String object) {
        return lengthPrefixed(dim, kind, subject == null ? "" : subject.toString(),
                village == null ? "" : village.toString(), object == null ? "" : object);
    }

    /** SHA-256, lowercase hex, of a length-prefixed encoding of the parts. Never prose or receive time. */
    public static String eventKey(String... parts) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(lengthPrefixed(parts).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static String lengthPrefixed(String... parts) {
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            String p = part == null ? "" : part;
            out.append(p.length()).append(':').append(p);
        }
        return out.toString();
    }

    static boolean bounded(@Nullable String value) {
        return value != null && value.getBytes(StandardCharsets.UTF_8).length <= MAX_ID_BYTES;
    }

    /** Test and diagnostics view: the oldest claims first. */
    List<Seen> seenOldestFirst() {
        List<Seen> out = new ArrayList<>(seen.values());
        out.sort(Comparator.comparingLong(Seen::firstGameTick));
        return out;
    }
}
