package dev.otectus.mcaconversations.client.expression;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.expression.ExpressionBackend;
import dev.otectus.mcaconversations.expression.ExpressionProfile;
import dev.otectus.mcaconversations.network.ExpressionStartS2C;
import dev.otectus.mcaconversations.network.ExpressionStopS2C;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Which villager is playing which expression on this client, and where it is in it (handoff §6.1, §8.2).
 * Client thread only; no gameplay effect of any kind.
 *
 * <p>Playback is advanced once per client tick and only ever <em>sampled</em> while rendering, so shadow
 * passes, extra render layers, a GUI portrait and high frame rates all see the same pose, and none of
 * them can speed an expression up or consume it. State is keyed by entity id and confirmed by uuid on
 * every lookup, because numeric ids are reused.
 *
 * <p>A start that arrives before its villager is tracked waits in a small bounded queue
 * ({@value #MAX_PENDING} events, {@value #PENDING_TTL} ticks) and is never allowed to load or spawn
 * anything. A late start joins the clip partway through, or is skipped when most of it has gone; an old
 * wave never restarts from zero. A stop names its event, so a stop delayed behind a newer start cannot
 * cancel the newer one.
 */
public final class VillagerExpressionController {

    static final int MAX_ACTIVE = 64;
    static final int MAX_PENDING = 256;
    static final long PENDING_TTL = 40L;
    /** A stop for anything but danger eases out over this many ticks; danger and death stop at once. */
    static final int RELEASE_TICKS = 2;

    /** One villager's expression. */
    static final class Active {
        final UUID actor;
        final int entityId;
        final long actorSeq;
        final long eventId;
        final String profile;
        final ClipCodec.Clip clip;
        final ClipCodec.Playback playback;
        final int boneMask;
        int remaining;
        int releasing = -1;

        Active(ExpressionStartS2C message, String profile, ClipCodec.Clip clip, int offset, int remaining) {
            this.actor = message.actor();
            this.entityId = message.entityId();
            this.actorSeq = message.actorSeq();
            this.eventId = message.eventId();
            this.profile = profile;
            this.clip = clip;
            this.playback = ClipCodec.play(clip, offset);
            this.boneMask = message.boneMask();
            this.remaining = remaining;
        }

        /** 1 while playing, easing to 0 over a release. */
        float weight() {
            return releasing < 0 ? 1.0F : Math.max(0.0F, releasing / (float) RELEASE_TICKS);
        }
    }

    private record Pending(ExpressionStartS2C message, long at) {
    }

    private static final Map<Integer, Active> ACTIVE = new HashMap<>();
    private static final Deque<Pending> PENDING = new ArrayDeque<>();
    private static long epoch = Long.MIN_VALUE;
    private static long clientTick;
    private static final Map<String, Long> COUNTS = new HashMap<>();

    private VillagerExpressionController() {
    }

    /** True when anything plays at all: the render hook's fast path. */
    public static boolean any() {
        return !ACTIVE.isEmpty();
    }

    /** The expression {@code entity} is playing, if any; the uuid is checked, not just the id. */
    static Optional<Active> activeFor(LivingEntity entity) {
        Active active = ACTIVE.get(entity.getId());
        return active != null && active.actor.equals(entity.getUUID()) ? Optional.of(active) : Optional.empty();
    }

    public static boolean hasActiveFor(LivingEntity entity) {
        return entity != null && activeFor(entity).isPresent();
    }

    public static void start(ExpressionStartS2C message) {
        if (message.epoch() < epoch) {
            count("dropped_old_epoch");
            return;
        }
        if (message.epoch() > epoch) {
            clear();
            epoch = message.epoch();
        }
        if (McaConversationsConfig.gestureAmplitude() <= 0.0F) {
            return;
        }
        ClientLevel level = Minecraft.getInstance().level;
        Entity entity = level == null ? null : level.getEntity(message.entityId());
        if (entity == null || !entity.getUUID().equals(message.actor())) {
            while (PENDING.size() >= MAX_PENDING) {
                PENDING.pollFirst();
                count("pending_overflow");
            }
            PENDING.addLast(new Pending(message, clientTick));
            return;
        }
        attach(message, entity, 0L);
    }

    public static void stop(ExpressionStopS2C message) {
        if (message.epoch() != epoch) {
            return;
        }
        PENDING.removeIf(pending -> pending.message().eventId() == message.eventId());
        Active active = ACTIVE.get(message.entityId());
        if (active == null || !active.actor.equals(message.actor()) || active.eventId != message.eventId()
                || active.actorSeq != message.actorSeq()) {
            count("stale_stop");
            return;
        }
        if (message.reason() == ExpressionBackend.StopReason.DANGER
                || message.reason() == ExpressionBackend.StopReason.DEATH
                || message.reason() == ExpressionBackend.StopReason.REMOVED) {
            // No conversational easing may delay fleeing or fighting.
            ACTIVE.remove(message.entityId());
        } else if (active.releasing < 0) {
            active.releasing = RELEASE_TICKS;
        }
    }

    private static void attach(ExpressionStartS2C message, Entity entity, long elapsedTicks) {
        Active current = ACTIVE.get(entity.getId());
        if (current != null && current.actor.equals(message.actor()) && current.actorSeq >= message.actorSeq()) {
            count("dropped_older_sequence");
            return;
        }
        String profile = message.profile();
        Optional<ClipCodec.Clip> clip = AnimationAssets.clip(profile);
        for (Iterator<String> fallback = message.fallbacks().iterator(); clip.isEmpty() && fallback.hasNext(); ) {
            profile = fallback.next();
            clip = AnimationAssets.clip(profile);
        }
        if (clip.isEmpty()) {
            count("no_clip");
            return;
        }
        long elapsed = Math.max(0L, elapsedTicks);
        int duration = Math.min(message.duration(), ExpressionProfile.HARD_MAX_TICKS);
        if (elapsed > duration / 2) {
            // Mostly over by the time we could show it: skip rather than replay an old gesture.
            count("skipped_late");
            return;
        }
        if (ACTIVE.size() >= MAX_ACTIVE && current == null) {
            count("active_cap");
            return;
        }
        ACTIVE.put(entity.getId(), new Active(message, profile, clip.get(), (int) elapsed, duration - (int) elapsed));
        count("started");
    }

    /** Once per client tick: advance, release, expire, attach late arrivals. */
    public static void tick() {
        clientTick++;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            if (!ACTIVE.isEmpty() || !PENDING.isEmpty()) {
                clear();
            }
            return;
        }
        for (Iterator<Map.Entry<Integer, Active>> it = ACTIVE.entrySet().iterator(); it.hasNext(); ) {
            Active active = it.next().getValue();
            Entity entity = level.getEntity(active.entityId);
            if (entity == null || !entity.getUUID().equals(active.actor) || !entity.isAlive()
                    || entity instanceof LivingEntity living && living.isSleeping()) {
                it.remove();
                continue;
            }
            active.playback.tick();
            active.remaining--;
            if (active.releasing >= 0) {
                active.releasing--;
            }
            if (active.remaining <= 0 || !active.playback.active() || active.releasing == 0) {
                it.remove();
            }
        }
        if (!PENDING.isEmpty()) {
            List<Pending> retry = new ArrayList<>(PENDING);
            PENDING.clear();
            for (Pending pending : retry) {
                if (clientTick - pending.at() > PENDING_TTL) {
                    count("pending_expired");
                    continue;
                }
                Entity entity = level.getEntity(pending.message().entityId());
                if (entity != null && entity.getUUID().equals(pending.message().actor())) {
                    attach(pending.message(), entity, Math.max(0L, clientTick - pending.at()));
                } else {
                    PENDING.addLast(pending);
                }
            }
        }
    }

    /** The villager left this client's world: nothing of it may linger or attach to a reused id. */
    public static void entityGone(Entity entity) {
        if (entity != null) {
            Active active = ACTIVE.get(entity.getId());
            if (active != null && active.actor.equals(entity.getUUID())) {
                ACTIVE.remove(entity.getId());
            }
        }
    }

    /** Disconnect, world change, resource reload. */
    public static void clear() {
        ACTIVE.clear();
        PENDING.clear();
    }

    /** Leaving a server forgets its epoch too. */
    public static void disconnected() {
        clear();
        epoch = Long.MIN_VALUE;
    }

    private static void count(String key) {
        COUNTS.merge(key, 1L, Long::sum);
    }

    /** For {@code /conversations client diagnose}-style reporting. */
    public static Map<String, Long> counts() {
        return Map.copyOf(COUNTS);
    }

    public static int activeCount() {
        return ACTIVE.size();
    }
}
