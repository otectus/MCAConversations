package dev.otectus.mcaconversations.attention;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Which semantic revision of which source each player has been delivered, and which signals they have
 * snoozed or muted (handoff §5.5, §8.4). Pure data; {@link NoveltyLedgerSavedData} persists it.
 *
 * <h2>What makes a record</h2>
 *
 * <p>Only four things, every one of them meaningful: a line that answered a source was delivered, a
 * player snoozed or muted a signal, a source started being tracked because something happened to it
 * (a thread opened, an arc advanced), or a resolved source was retired. Looking at a villager, walking
 * past one, or a scan that finds nothing new writes nothing, so a settlement does not grow a record
 * per resident.
 *
 * <h2>Absence is conservative</h2>
 *
 * <p>Whether a source with no record is new is the provider's call, and for anything that could
 * predate this ledger — a thread, an arc stage, a promise made before 1.8.3 — the answer is no. An
 * upgraded world therefore starts quiet instead of flooding; and because eviction only ever removes
 * records, a capped or pruned ledger makes old matters quiet, never new again.
 *
 * <p>A ledger written by a newer schema is kept byte-for-byte and the feature reads nothing from it:
 * nothing is new, nothing is overwritten, and the rest of the save is untouched.
 */
public final class NoveltyLedger {

    public static final int SCHEMA = 1;
    /** "Tracked, nothing delivered yet": any current revision differs from it. */
    public static final long NOTHING_DELIVERED = Long.MIN_VALUE;

    static final int MAX_PLAYERS = 4096;
    static final int MAX_VILLAGERS_PER_PLAYER = 512;
    static final int MAX_SOURCES_PER_PAIR = 16;
    static final int MAX_MUTED_PER_PLAYER = 256;

    /** One source's state for one pair. */
    public record Entry(long delivered, long snoozedUntil) {
    }

    private static final class Book {
        final Map<UUID, Map<String, Entry>> pairs = lru(MAX_VILLAGERS_PER_PLAYER);
        final Set<UUID> muted = new LinkedHashSet<>();
    }

    private final Map<UUID, Book> books = lru(MAX_PLAYERS);
    private long trackingSinceDay;
    private CompoundTag future;

    public NoveltyLedger(long trackingSinceDay) {
        this.trackingSinceDay = trackingSinceDay;
    }

    /** The game day this world started tracking novelty: content older than this is never new. */
    public long trackingSinceDay() {
        return trackingSinceDay;
    }

    /** False when a newer schema was found: the feature then treats nothing as new and writes nothing. */
    public boolean usable() {
        return future == null;
    }

    public Optional<Entry> entry(UUID player, UUID villager, String source) {
        if (!usable()) {
            return Optional.empty();
        }
        Book book = books.get(player);
        Map<String, Entry> pair = book == null ? null : book.pairs.get(villager);
        return pair == null ? Optional.empty() : Optional.ofNullable(pair.get(source));
    }

    /**
     * Whether {@code revision} of {@code source} is new to this player. With a record, new means the
     * delivered revision differs; without one it is {@code newWithoutRecord}, which the provider sets.
     */
    public boolean isNew(UUID player, UUID villager, String source, long revision, boolean newWithoutRecord) {
        if (!usable()) {
            return false;
        }
        return entry(player, villager, source).map(entry -> entry.delivered() != revision).orElse(newWithoutRecord);
    }

    /** Starts tracking a source because something happened to it; a no-op when it is already tracked. */
    public boolean track(UUID player, UUID villager, String source, long previousRevision) {
        if (!usable() || entry(player, villager, source).isPresent()) {
            return false;
        }
        pair(player, villager).put(source, new Entry(previousRevision, 0L));
        return true;
    }

    /** The matching line was delivered: this revision is no longer new to this player. */
    public void markDelivered(UUID player, UUID villager, String source, long revision) {
        if (!usable()) {
            return;
        }
        Map<String, Entry> pair = pair(player, villager);
        Entry previous = pair.remove(source);
        pair.put(source, new Entry(revision, previous == null ? 0L : previous.snoozedUntil()));
    }

    public void snooze(UUID player, UUID villager, String source, long until) {
        if (!usable()) {
            return;
        }
        Map<String, Entry> pair = pair(player, villager);
        Entry previous = pair.remove(source);
        pair.put(source, new Entry(previous == null ? NOTHING_DELIVERED : previous.delivered(), until));
    }

    public boolean snoozed(UUID player, UUID villager, String source, long now) {
        return entry(player, villager, source).map(entry -> entry.snoozedUntil() > now).orElse(false);
    }

    /** Clears every snooze this player set on this villager; delivered revisions stay. Returns how many. */
    public int clearSnoozes(UUID player, UUID villager) {
        Book book = books.get(player);
        Map<String, Entry> pair = book == null ? null : book.pairs.get(villager);
        if (pair == null) {
            return 0;
        }
        int cleared = 0;
        for (Map.Entry<String, Entry> entry : pair.entrySet()) {
            if (entry.getValue().snoozedUntil() != 0L) {
                entry.setValue(new Entry(entry.getValue().delivered(), 0L));
                cleared++;
            }
        }
        return cleared;
    }

    /** The source resolved or expired: forget it, so its next episode starts fresh. */
    public boolean retire(UUID player, UUID villager, String source) {
        Book book = books.get(player);
        Map<String, Entry> pair = book == null ? null : book.pairs.get(villager);
        return pair != null && pair.remove(source) != null;
    }

    public void mute(UUID player, UUID villager) {
        if (!usable()) {
            return;
        }
        Set<UUID> muted = book(player).muted;
        muted.add(villager);
        while (muted.size() > MAX_MUTED_PER_PLAYER) {
            Iterator<UUID> oldest = muted.iterator();
            oldest.next();
            oldest.remove();
        }
    }

    public boolean unmute(UUID player, UUID villager) {
        Book book = books.get(player);
        return book != null && book.muted.remove(villager);
    }

    public boolean isMuted(UUID player, UUID villager) {
        Book book = books.get(player);
        return book != null && book.muted.contains(villager);
    }

    /** A villager died or was removed for good: nothing about them is new to anybody any more. */
    public int forgetVillager(UUID villager) {
        int removed = 0;
        for (Book book : books.values()) {
            boolean removedPair = book.pairs.remove(villager) != null;
            boolean removedMute = book.muted.remove(villager);
            if (removedPair || removedMute) {
                removed++;
            }
        }
        return removed;
    }

    public int pairCount() {
        int count = 0;
        for (Book book : books.values()) {
            count += book.pairs.size();
        }
        return count;
    }

    private Map<String, Entry> pair(UUID player, UUID villager) {
        return book(player).pairs.computeIfAbsent(villager, ignored -> lru(MAX_SOURCES_PER_PAIR));
    }

    private Book book(UUID player) {
        return books.computeIfAbsent(player, ignored -> new Book());
    }

    // --- persistence ------------------------------------------------------------------------------

    public CompoundTag save() {
        if (future != null) {
            return future.copy();
        }
        CompoundTag root = new CompoundTag();
        root.putInt("schema", SCHEMA);
        root.putLong("tracking_since_day", trackingSinceDay);
        ListTag players = new ListTag();
        for (Map.Entry<UUID, Book> book : books.entrySet()) {
            CompoundTag player = new CompoundTag();
            player.putUUID("player", book.getKey());
            ListTag pairs = new ListTag();
            for (Map.Entry<UUID, Map<String, Entry>> pair : book.getValue().pairs.entrySet()) {
                CompoundTag villager = new CompoundTag();
                villager.putUUID("villager", pair.getKey());
                ListTag sources = new ListTag();
                for (Map.Entry<String, Entry> source : pair.getValue().entrySet()) {
                    CompoundTag entry = new CompoundTag();
                    entry.putString("source", source.getKey());
                    entry.putLong("delivered", source.getValue().delivered());
                    if (source.getValue().snoozedUntil() != 0L) {
                        entry.putLong("snoozed_until", source.getValue().snoozedUntil());
                    }
                    sources.add(entry);
                }
                villager.put("sources", sources);
                pairs.add(villager);
            }
            player.put("pairs", pairs);
            ListTag muted = new ListTag();
            for (UUID villager : book.getValue().muted) {
                CompoundTag id = new CompoundTag();
                id.putUUID("villager", villager);
                muted.add(id);
            }
            player.put("muted", muted);
            players.add(player);
        }
        root.put("players", players);
        return root;
    }

    /**
     * Reads a saved ledger. Absent fields take their defaults; malformed entries are skipped one at a
     * time; a newer schema is preserved untouched and disables only this feature's reads.
     */
    public static NoveltyLedger load(CompoundTag root, long today) {
        int schema = root.contains("schema", Tag.TAG_INT) ? root.getInt("schema") : SCHEMA;
        NoveltyLedger ledger = new NoveltyLedger(root.contains("tracking_since_day", Tag.TAG_LONG)
                ? root.getLong("tracking_since_day") : today);
        if (schema > SCHEMA) {
            ledger.future = root.copy();
            return ledger;
        }
        ListTag players = root.getList("players", Tag.TAG_COMPOUND);
        Set<UUID> seen = new HashSet<>();
        for (int i = 0; i < players.size(); i++) {
            CompoundTag player = players.getCompound(i);
            if (!player.hasUUID("player") || !seen.add(player.getUUID("player"))) {
                continue;
            }
            UUID playerId = player.getUUID("player");
            ListTag pairs = player.getList("pairs", Tag.TAG_COMPOUND);
            for (int j = 0; j < pairs.size(); j++) {
                CompoundTag villager = pairs.getCompound(j);
                if (!villager.hasUUID("villager")) {
                    continue;
                }
                UUID villagerId = villager.getUUID("villager");
                ListTag sources = villager.getList("sources", Tag.TAG_COMPOUND);
                for (int k = 0; k < sources.size(); k++) {
                    CompoundTag entry = sources.getCompound(k);
                    String source = entry.getString("source");
                    if (source.isEmpty() || source.length() > 160 || !entry.contains("delivered", Tag.TAG_LONG)) {
                        continue;
                    }
                    ledger.pair(playerId, villagerId).put(source, new Entry(entry.getLong("delivered"),
                            entry.contains("snoozed_until", Tag.TAG_LONG) ? entry.getLong("snoozed_until") : 0L));
                }
            }
            ListTag muted = player.getList("muted", Tag.TAG_COMPOUND);
            for (int j = 0; j < muted.size(); j++) {
                CompoundTag id = muted.getCompound(j);
                if (id.hasUUID("villager")) {
                    ledger.mute(playerId, id.getUUID("villager"));
                }
            }
        }
        return ledger;
    }

    private static <K, V> Map<K, V> lru(int max) {
        return new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > max;
            }
        };
    }
}
