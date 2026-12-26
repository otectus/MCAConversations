package dev.otectus.mcaconversations.compat.policy;

import dev.otectus.mcaconversations.compat.ServerEpoch;
import dev.otectus.mcaconversations.compat.Townstead;
import dev.otectus.mcaconversations.compat.TownsteadBridge;
import dev.otectus.mcaconversations.compat.TownsteadCapability;
import dev.otectus.mcaconversations.compat.TownsteadCompat;
import dev.otectus.mcaconversations.compat.TownsteadPersonaView;
import dev.otectus.mcaconversations.compat.TownsteadProbe;
import dev.otectus.mcaconversations.compat.policy.InteractionPolicy.AudienceKey;
import dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Evidence;
import dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Facts;
import dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Story;
import dev.otectus.mcaconversations.compat.policy.InteractionPolicy.SubjectKey;
import dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Surface;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Fresh, server-side reads of who a villager is, for {@link InteractionPolicy}.
 *
 * <h2>What is cached, and what is not</h2>
 *
 * <p>A <b>positive</b> Persona recognition is remembered for {@link #POSITIVE_TICKS} per entity
 * incarnation: remembering it can only ever withhold generic dialogue, never grant it. A
 * <b>negative</b> answer, and every story probe, is shared only within the game tick it was read in
 * (one operation's worth of calls), so no 200-tick window can outlive a Persona's registration. Both
 * are keyed by {@link SubjectKey} (epoch, dimension, UUID, runtime id), and dropped when the entity
 * joins or leaves a level.
 *
 * <h2>Readiness</h2>
 *
 * <p>Townstead inserts a new Persona's entity into the level before it registers the Persona instance,
 * so anything reading during that window sees an ordinary villager. An entity is therefore
 * {@link Evidence#PENDING} until it has ticked once and a game tick has passed since it joined. That
 * closes the observed window; it cannot prove a future script has finished, which is why a
 * recognition failure is never converted into "ordinary".
 */
public final class PersonaAccess {

    static final int POSITIVE_TICKS = 200;
    private static final int MAX_ENTRIES = 1024;

    private record Positive(long gameTime) {
    }

    private record TickRead<T>(long gameTime, T value) {
    }

    private static final Map<SubjectKey, Positive> POSITIVES = new ConcurrentHashMap<>();
    private static final Map<SubjectKey, TickRead<Evidence>> EVIDENCE = new ConcurrentHashMap<>();
    private static final Map<AudienceKey, TickRead<Story>> STORIES = new ConcurrentHashMap<>();
    /** The game tick each entity incarnation last joined a level. */
    private static final Map<UUID, long[]> JOINED = new ConcurrentHashMap<>();
    private static final AtomicLong REVISION = new AtomicLong(1L);
    /** Work held until its entity has passed the readiness barrier. Server thread only. */
    private static final java.util.ArrayDeque<Deferred> DEFERRED = new java.util.ArrayDeque<>();
    private static final int MAX_DEFERRED = 4096;

    private record Deferred(Entity entity, int runtimeId, long readyTick, Runnable work) {
    }

    /** Server ticks since this class was last cleared; a monotonic clock for diagnostics. */
    private static volatile long serverTick;

    private PersonaAccess() {
    }

    /** The diagnostic server tick (see {@link #serverTick}). */
    public static long serverTick() {
        return serverTick;
    }

    /** Monotonic: bumped whenever recognition evidence may have changed (join, leave, settings, reset). */
    public static long revision() {
        return REVISION.get();
    }

    /** Townstead's content generation, so a decision can be told apart across Switchboard changes. */
    public static long generation() {
        try {
            return Townstead.generation();
        } catch (Throwable t) {
            return 0L;
        }
    }

    /** True when this installation can contain Personas or stories Conversations must yield to. */
    public static boolean modern() {
        TownsteadCompat.Installation installation = TownsteadCompat.installation();
        return installation == TownsteadCompat.Installation.MODERN || installation == TownsteadCompat.Installation.BROKEN;
    }

    /** Gathers {@link Facts} for one decision. Never throws. */
    static Facts facts(@Nullable ServerPlayer viewer, @Nullable Entity subject, Surface surface) {
        if (subject == null || subject.level() == null || subject.level().isClientSide()
                || subject.isRemoved() || !subject.isAlive()) {
            return new Facts(Evidence.INDETERMINATE, false, TownsteadProbe.UNKNOWN, Story.UNKNOWN, false, true);
        }
        if (viewer != null && interactive(surface) && (viewer.isRemoved() || viewer.hasDisconnected()
                || viewer.level() != subject.level())) {
            return new Facts(Evidence.INDETERMINATE, false, TownsteadProbe.UNKNOWN, Story.UNKNOWN, false, true);
        }
        MinecraftServer server = subject.getServer();
        if (server == null || !server.isSameThread()) {
            // Off-thread or detached: nothing is read, nothing is granted.
            return new Facts(Evidence.INDETERMINATE, true, TownsteadProbe.UNKNOWN, Story.UNKNOWN, false, false);
        }
        boolean canTalk = safeCanTalk(subject);
        TownsteadCompat.Installation installation = TownsteadCompat.installation();
        switch (installation) {
            case ABSENT -> {
                return new Facts(Evidence.ABSENT, canTalk, TownsteadProbe.NO, Story.NONE, false, false);
            }
            case LEGACY -> {
                return new Facts(Evidence.LEGACY_NO_PERSONAS, canTalk, TownsteadProbe.NO, Story.NONE, false, false);
            }
            case BROKEN -> {
                return new Facts(Evidence.INDETERMINATE, canTalk, TownsteadProbe.UNKNOWN, Story.UNKNOWN, false, false);
            }
            default -> {
                // MODERN, below.
            }
        }
        TownsteadBridge bridge = Townstead.bridge();
        boolean recognition = bridge.has(TownsteadCapability.STORY_POLICY);
        Evidence evidence = evidence(bridge, subject, recognition);
        if (evidence != Evidence.ORDINARY) {
            return new Facts(evidence, canTalk, TownsteadProbe.UNKNOWN, Story.UNKNOWN, recognition, false);
        }
        TownsteadProbe costume = bridge.costumeHost(subject);
        Story story = story(bridge, viewer, subject);
        return new Facts(evidence, canTalk, costume, story, true, false);
    }

    /** OPEN, SELECT and HOLD need the viewer beside the villager; references and publication do not. */
    private static boolean interactive(Surface surface) {
        return surface == Surface.OPEN || surface == Surface.SELECT || surface == Surface.HOLD;
    }

    private static boolean safeCanTalk(Entity subject) {
        try {
            return Townstead.canTalk(subject);
        } catch (Throwable t) {
            return false;
        }
    }

    private static Evidence evidence(TownsteadBridge bridge, Entity subject, boolean recognition) {
        if (!recognition) {
            return Evidence.INDETERMINATE;
        }
        SubjectKey key = key(subject);
        long now = subject.level().getGameTime();
        Positive positive = POSITIVES.get(key);
        if (positive != null && now >= positive.gameTime() && now - positive.gameTime() < POSITIVE_TICKS) {
            return Evidence.PERSONA;
        }
        if (pending(subject, now)) {
            return Evidence.PENDING;
        }
        TickRead<Evidence> cached = EVIDENCE.get(key);
        if (cached != null && cached.gameTime() == now) {
            return cached.value();
        }
        Evidence read;
        try {
            TownsteadPersonaView view = bridge.persona(subject);
            read = !view.known() ? Evidence.INDETERMINATE : view.persona() ? Evidence.PERSONA : Evidence.ORDINARY;
        } catch (Throwable t) {
            read = Evidence.INDETERMINATE;
        }
        bound(EVIDENCE);
        EVIDENCE.put(key, new TickRead<>(now, read));
        if (read == Evidence.PERSONA) {
            bound(POSITIVES);
            POSITIVES.put(key, new Positive(now));
        }
        return read;
    }

    /** Before the first tick after a join, a Persona may not be registered yet. */
    static boolean pending(Entity subject, long now) {
        if (subject.tickCount < 1) {
            return true;
        }
        long[] joined = JOINED.get(subject.getUUID());
        return joined != null && joined[1] == subject.getId() && now <= joined[0];
    }

    private static Story story(TownsteadBridge bridge, @Nullable ServerPlayer viewer, Entity subject) {
        AudienceKey key = new AudienceKey(key(subject), viewer == null ? null : viewer.getUUID());
        long now = subject.level().getGameTime();
        TickRead<Story> cached = STORIES.get(key);
        if (cached != null && cached.gameTime() == now) {
            return cached.value();
        }
        Story story;
        TownsteadProbe scene = bridge.inScene(subject);
        if (scene == TownsteadProbe.YES) {
            story = Story.ACTIVE;
        } else if (viewer == null) {
            // Villager-wide surfaces: only a running scene is knowable without a player. A build
            // without the scene probe (0.8.0) leaves these to the per-player checks at claim time.
            story = Story.NONE;
        } else {
            TownsteadProbe offered = bridge.storyOwns(viewer, subject);
            story = offered == TownsteadProbe.YES ? Story.OFFER
                    : offered == TownsteadProbe.NO ? Story.NONE : Story.UNKNOWN;
        }
        bound(STORIES);
        STORIES.put(key, new TickRead<>(now, story));
        return story;
    }

    static SubjectKey key(Entity subject) {
        String dimension;
        try {
            dimension = subject.level().dimension().location().toString();
        } catch (Throwable t) {
            dimension = "";
        }
        return new SubjectKey(ServerEpoch.current(), dimension, subject.getUUID(), subject.getId());
    }

    private static void bound(Map<?, ?> map) {
        if (map.size() >= MAX_ENTRIES) {
            map.clear();
        }
    }

    // --- lifecycle --------------------------------------------------------------------------------

    /** An entity joined a level (spawn, chunk load, dimension change): it is pending, and re-read. */
    public static void onJoin(Entity entity) {
        if (entity == null || entity.level() == null || entity.level().isClientSide()) {
            return;
        }
        forget(entity.getUUID());
        if (JOINED.size() >= MAX_ENTRIES * 4) {
            JOINED.clear();
        }
        JOINED.put(entity.getUUID(), new long[]{entity.level().getGameTime(), entity.getId()});
        REVISION.incrementAndGet();
    }

    /**
     * Runs {@code work} on the server thread once {@code entity} is past the readiness barrier (the
     * tick after it joined), if it is still the same live incarnation then. Dropped otherwise, and
     * dropped rather than queued without bound.
     */
    public static void whenReady(Entity entity, Runnable work) {
        if (entity == null || work == null || entity.level() == null || entity.level().isClientSide()) {
            return;
        }
        if (DEFERRED.size() >= MAX_DEFERRED) {
            return;
        }
        DEFERRED.addLast(new Deferred(entity, entity.getId(), entity.level().getGameTime() + 1L, work));
    }

    /** Drains deferred work whose entity is ready. Called once per server tick. */
    public static void tick() {
        serverTick++;
        int budget = DEFERRED.size();
        while (budget-- > 0) {
            Deferred next = DEFERRED.pollFirst();
            if (next == null) {
                return;
            }
            Entity entity = next.entity();
            if (entity.isRemoved() || !entity.isAlive() || entity.getId() != next.runtimeId()) {
                continue;
            }
            long now = entity.level().getGameTime();
            if (now < next.readyTick() || pending(entity, now)) {
                // An entity in a chunk that never ticks never becomes ready; give up after a while.
                if (now - next.readyTick() < POSITIVE_TICKS) {
                    DEFERRED.addLast(next);
                }
                continue;
            }
            try {
                next.work().run();
            } catch (Throwable ignored) {
                // Observation only; a failure here must not take the tick with it.
            }
        }
    }

    /** An entity left a level: nothing read about it survives. */
    public static void onLeave(Entity entity) {
        if (entity == null) {
            return;
        }
        forget(entity.getUUID());
        JOINED.remove(entity.getUUID());
        REVISION.incrementAndGet();
    }

    /** Townstead's state for one villager changed: drop what was read about it. */
    public static void invalidate(UUID entity) {
        if (entity != null) {
            forget(entity);
            REVISION.incrementAndGet();
        }
    }

    /** World start, stop, settings change: forget everything. */
    public static void clear() {
        POSITIVES.clear();
        EVIDENCE.clear();
        STORIES.clear();
        JOINED.clear();
        DEFERRED.clear();
        REVISION.incrementAndGet();
    }

    private static void forget(UUID entity) {
        if (!POSITIVES.isEmpty()) {
            POSITIVES.keySet().removeIf(key -> key.entity().equals(entity));
        }
        if (!EVIDENCE.isEmpty()) {
            EVIDENCE.keySet().removeIf(key -> key.entity().equals(entity));
        }
        if (!STORIES.isEmpty()) {
            STORIES.keySet().removeIf(key -> key.subject().entity().equals(entity));
        }
    }
}
