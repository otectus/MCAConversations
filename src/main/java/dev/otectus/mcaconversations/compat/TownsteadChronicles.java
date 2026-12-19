package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Conversations' side of Townstead's Chronicles (plan "Events and Chronicles integration").
 *
 * <h2>Reading: belief, never truth, never blocking</h2>
 *
 * <p>{@link #heard} answers how much a villager has heard, from the belief side
 * ({@code beliefs().knownStories}), as a coarse band for wording only: a rumour may colour a line, never
 * satisfy a condition that awards, completes or convicts. The answer is whatever is cached; a stale or
 * missing one schedules one small page read (12 stories from {@code Cursor.START}) and answers
 * {@link State#PENDING} meanwhile, so dialogue never waits for the archive. Reads are coalesced per
 * villager and capped in flight; each completes on Townstead's reader thread and is brought back with
 * {@code server.execute}, where a result from a previous world or a previous content generation is
 * rejected rather than stored. Unavailable, failed and empty stay three different answers.
 *
 * <h2>Publishing: at most once, after the commit</h2>
 *
 * <p>{@link #publish} records a committed Conversations milestone (a kept promise, a reconciliation)
 * under a {@code mcaconversations:} trigger key, for which this mod ships the external Chronicle
 * templates. Townstead 0.8.0 increments the counter before it tries to tell a story, so an empty
 * result is never retried and the counter is never bumped separately. Each milestone identity is
 * written to a ledger <em>before</em> the call: delivery is at-most-once per identity, and a crash
 * between the two loses the moment rather than doubling it. Exactly-once across a crash needs a
 * caller-supplied dedupe key in Townstead's API, which 0.8.0 does not have.
 */
public final class TownsteadChronicles {

    public static final String NAMESPACE = "mcaconversations";
    public static final String PROMISE_KEPT = NAMESPACE + ":promise_kept";
    public static final String RECONCILED = NAMESPACE + ":reconciled";

    /** The first, and only, page read per villager: small, well under Townstead's 256 ceiling. */
    static final int FIRST_PAGE = 12;
    static final int MAX_CACHED = 256;
    static final int MAX_IN_FLIGHT = 8;
    /** A known answer is reused this long. */
    static final int FRESH_TICKS = 2400;
    /** A failed read is not retried sooner than this. */
    static final int RETRY_TICKS = 600;

    public enum State { UNAVAILABLE, PENDING, FAILED, KNOWN }

    /**
     * What one villager has heard. {@code stories} counts the first page; {@code circulating} those
     * whose reach is wider than their participants.
     */
    public record Heard(State state, int stories, int circulating, long readAt) {

        public static final Heard UNAVAILABLE = new Heard(State.UNAVAILABLE, 0, 0, 0L);
        public static final Heard PENDING = new Heard(State.PENDING, 0, 0, 0L);

        /** {@code none}, {@code some}, {@code many}, or empty when not known. */
        public String band() {
            if (state != State.KNOWN) {
                return "";
            }
            if (circulating == 0) {
                return "none";
            }
            return circulating <= 3 ? "some" : "many";
        }
    }

    private record Entry(long epoch, long generation, Heard heard) {
    }

    /** Counters for the status command. */
    public record Stats(int cached, int inFlight, long requests, long rejectedLate, long failures, long published,
                        long suppressedDuplicates) {
    }

    private static final Map<UUID, Entry> CACHE = new ConcurrentHashMap<>();
    private static final Set<UUID> IN_FLIGHT = ConcurrentHashMap.newKeySet();
    private static final AtomicLong REQUESTS = new AtomicLong();
    private static final AtomicLong REJECTED_LATE = new AtomicLong();
    private static final AtomicLong FAILURES = new AtomicLong();
    private static final AtomicLong PUBLISHED = new AtomicLong();
    private static final AtomicLong SUPPRESSED = new AtomicLong();

    private TownsteadChronicles() {
    }

    // --- reading --------------------------------------------------------------------------------

    /** How much {@code villager} has heard. Never blocks; may schedule one bounded read. */
    public static Heard heard(Entity villager) {
        if (villager == null || villager.getServer() == null || villager.level() == null
                || !Townstead.chronicleImportsEnabled() || !Townstead.has(TownsteadCapability.READ_CHRONICLES)) {
            return Heard.UNAVAILABLE;
        }
        long now = villager.level().getGameTime();
        Entry entry = CACHE.get(villager.getUUID());
        if (entry != null && entry.epoch() == ServerEpoch.current() && entry.generation() == Townstead.generation()) {
            Heard heard = entry.heard();
            int fresh = heard.state() == State.FAILED ? RETRY_TICKS : FRESH_TICKS;
            if (now >= heard.readAt() && now - heard.readAt() < fresh) {
                return heard;
            }
        }
        if (!Townstead.bridge().archiveAvailable()) {
            return Heard.UNAVAILABLE;
        }
        request(villager.getServer(), villager.getUUID(), now);
        return entry != null && entry.heard().state() == State.KNOWN ? entry.heard() : Heard.PENDING;
    }

    private static void request(MinecraftServer server, UUID villager, long now) {
        if (IN_FLIGHT.size() >= MAX_IN_FLIGHT || !IN_FLIGHT.add(villager)) {
            return; // coalesced with the read already running, or the in-flight budget is spent
        }
        REQUESTS.incrementAndGet();
        long epoch = ServerEpoch.current();
        long generation = Townstead.generation();
        try {
            Townstead.bridge().knownStories(villager, null, FIRST_PAGE).whenComplete((page, error) -> {
                try {
                    server.execute(() -> accept(villager, epoch, generation, page, error, now));
                } catch (Throwable rejected) {
                    // The server is gone; nothing to bring the answer back to.
                    IN_FLIGHT.remove(villager);
                }
            });
        } catch (Throwable t) {
            IN_FLIGHT.remove(villager);
            FAILURES.incrementAndGet();
            McaConversations.LOGGER.debug("Chronicles read could not start", t);
        }
    }

    /**
     * Back on the server thread. Rejected, and not stored, when the world or the content generation
     * changed while the read was running. Returns whether the answer was stored.
     */
    static boolean accept(UUID villager, long epoch, long generation, TownsteadPage<TownsteadStoryView> page,
                          Throwable error, long readAt) {
        IN_FLIGHT.remove(villager);
        if (epoch != ServerEpoch.current() || generation != Townstead.generation()) {
            REJECTED_LATE.incrementAndGet();
            return false;
        }
        Heard heard;
        if (error != null || page == null) {
            FAILURES.incrementAndGet();
            heard = new Heard(State.FAILED, 0, 0, readAt);
        } else {
            int circulating = (int) page.items().stream().filter(TownsteadStoryView::circulates).count();
            heard = new Heard(State.KNOWN, page.items().size(), circulating, readAt);
        }
        if (CACHE.size() >= MAX_CACHED) {
            CACHE.clear();
        }
        CACHE.put(villager, new Entry(epoch, generation, heard));
        return true;
    }

    // --- publishing -----------------------------------------------------------------------------

    /**
     * Records a committed milestone once per {@code identity}. Returns true when a Chronicle moment was
     * attempted now; false when publication is off, unbound, or this identity was already attempted.
     */
    public static boolean publish(ServerLevel level, Entity villager, ServerPlayer player, String triggerKey,
                                  String identity, float magnitude, Map<String, String> params) {
        if (level == null || villager == null || triggerKey == null || !triggerKey.startsWith(NAMESPACE + ":")
                || identity == null || identity.isEmpty() || !Townstead.chroniclePublicationsEnabled()
                || !Townstead.has(TownsteadCapability.PUBLISH_CHRONICLE)) {
            return false;
        }
        // A Persona, a story actor or an actor that cannot be told apart never becomes public record
        // through this mod; checked before the claim, so a refusal leaves nothing to dedupe against.
        if (!dev.otectus.mcaconversations.compat.policy.InteractionPolicy.generic(player, villager,
                dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Surface.PUBLISH)) {
            return false;
        }
        Ledger ledger = Ledger.get(level.getServer());
        if (!ledger.claim(identity, level.getGameTime())) {
            SUPPRESSED.incrementAndGet();
            return false;
        }
        OptionalLong id = Townstead.bridge().emitChronicle(level, villager, player, triggerKey, magnitude,
                params == null ? Map.of() : params);
        PUBLISHED.incrementAndGet();
        if (Townstead.debug()) {
            McaConversations.LOGGER.info("Chronicle {} for {}: {}", triggerKey, identity,
                    id.isPresent() ? "story " + id.getAsLong() : "counted, no story told");
        }
        return true;
    }

    // --- lifecycle and diagnostics --------------------------------------------------------------

    /** Server stop: forget cached answers and in-flight bookkeeping. Late completions are then rejected. */
    public static void reset() {
        CACHE.clear();
        IN_FLIGHT.clear();
    }

    public static Stats stats() {
        return new Stats(CACHE.size(), IN_FLIGHT.size(), REQUESTS.get(), REJECTED_LATE.get(), FAILURES.get(),
                PUBLISHED.get(), SUPPRESSED.get());
    }

    /**
     * Milestone identities already handed to Townstead, so a reload, a restart or a repeated click
     * never publishes the same moment twice. Bounded and pruned by age; plain strings only.
     */
    static final class Ledger extends SavedData {
        static final String NAME = "mcaconversations_townstead_chronicles";
        static final int MAX = 4096;
        static final long KEEP_TICKS = 24000L * 120L;

        private final LinkedHashMap<String, Long> claimed = new LinkedHashMap<>();

        // 1.21.1 SavedData API: computeIfAbsent takes a SavedData.Factory, and both the loader and
        // save() receive a HolderLookup.Provider.
        static Ledger get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(
                    new SavedData.Factory<>(Ledger::new, Ledger::load, null), NAME);
        }

        static Ledger load(CompoundTag tag, HolderLookup.Provider provider) {
            Ledger ledger = new Ledger();
            CompoundTag claims = tag.getCompound("claimed");
            for (String key : claims.getAllKeys()) {
                ledger.claimed.put(key, claims.getLong(key));
            }
            return ledger;
        }

        /** True the first time an identity is seen; false ever after, until it ages out. */
        boolean claim(String identity, long now) {
            claimed.values().removeIf(at -> now - at > KEEP_TICKS);
            if (claimed.containsKey(identity)) {
                return false;
            }
            while (claimed.size() >= MAX) {
                claimed.remove(claimed.keySet().iterator().next());
            }
            claimed.put(identity, now);
            setDirty();
            return true;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
            CompoundTag claims = new CompoundTag();
            claimed.forEach(claims::putLong);
            tag.put("claimed", claims);
            return tag;
        }
    }
}
