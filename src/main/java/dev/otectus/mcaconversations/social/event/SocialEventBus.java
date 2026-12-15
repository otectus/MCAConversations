package dev.otectus.mcaconversations.social.event;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.api.v1.event.SocialEventPostedEvent;
import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventView;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.api.v1.spi.SocialEventListener;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.social.budget.SocialBudgets;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

/**
 * Bounded, deduplicated, recursion-guarded server social event bus.
 *
 * <p>Prevents unbounded event storms and cross-mod recursive feedback loops by enforcing:
 * queue capacity ({@value SocialBudgets#MAX_EVENT_QUEUE_CAPACITY}), recent event-id deduplication
 * ({@value SocialBudgets#EVENT_DEDUPE_WINDOW}), maximum nesting depth ({@value SocialBudgets#MAX_EVENT_RECURSION_DEPTH}),
 * maximum cross-mod hop budget ({@value SocialBudgets#MAX_CROSS_MOD_HOPS}), and per-tick budgeted drain.
 */
public final class SocialEventBus {

    private static final Object LOCK = new Object();
    private static final Deque<SocialEventView> QUEUE = new ArrayDeque<>();
    private static final LinkedHashSet<String> DEDUPE_RING = new LinkedHashSet<>();
    private static final List<BiConsumer<MinecraftServer, SocialEventView>> INTERNAL_SUBSCRIBERS =
            new CopyOnWriteArrayList<>();
    private static final ThreadLocal<Integer> RECURSION_DEPTH = ThreadLocal.withInitial(() -> 0);

    private SocialEventBus() {
    }

    /** Registers a core internal subscriber that persists across world resets. */
    public static void subscribeInternal(BiConsumer<MinecraftServer, SocialEventView> listener) {
        if (listener != null && !INTERNAL_SUBSCRIBERS.contains(listener)) {
            INTERNAL_SUBSCRIBERS.add(listener);
        }
    }

    /** Clears pending queued events and dedupe state when switching or stopping worlds. */
    public static void reset() {
        synchronized (LOCK) {
            QUEUE.clear();
            DEDUPE_RING.clear();
        }
    }

    public static int pendingCount() {
        synchronized (LOCK) {
            return QUEUE.size();
        }
    }

    /** Age in ticks of the oldest currently queued social event, or {@code 0} when empty. */
    public static long oldestQueuedAgeTicks(long currentGameTime) {
        synchronized (LOCK) {
            SocialEventView head = QUEUE.peekFirst();
            if (head == null) {
                return 0L;
            }
            return Math.max(0L, currentGameTime - head.gameTime());
        }
    }

    public static boolean publish(SocialEventView event) {
        if (event == null || event.type() == null || event.eventId() == null) {
            return false;
        }
        if (event.hopDepth() > SocialBudgets.MAX_CROSS_MOD_HOPS) {
            SocialBudgets.recordEventHopTruncated();
            return false;
        }
        if (RECURSION_DEPTH.get() >= SocialBudgets.MAX_EVENT_RECURSION_DEPTH) {
            SocialBudgets.recordEventRecursionGuarded();
            return false;
        }
        String dedupeKey = dedupeKey(event);
        synchronized (LOCK) {
            if (DEDUPE_RING.contains(dedupeKey)) {
                SocialBudgets.recordEventDeduped();
                return false;
            }
            if (QUEUE.size() >= SocialBudgets.MAX_EVENT_QUEUE_CAPACITY) {
                SocialBudgets.recordEventOverflowed();
                return false;
            }
            DEDUPE_RING.add(dedupeKey);
            while (DEDUPE_RING.size() > SocialBudgets.EVENT_DEDUPE_WINDOW) {
                Iterator<String> it = DEDUPE_RING.iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                } else {
                    break;
                }
            }
            QUEUE.addLast(event);
            SocialBudgets.recordEventPublished();
            return true;
        }
    }

    /** Convenience builder that stamps a fresh UUID, zero hop depth, and correlation id if absent. */
    public static boolean emit(
            SocialEventType type,
            ResourceLocation sourceMod,
            Optional<UUID> primaryActorId,
            Optional<UUID> secondaryActorId,
            Set<UUID> participants,
            Optional<Integer> settlementId,
            long gameDay,
            long gameTime,
            SocialEventVisibility visibility,
            Map<String, String> payload) {
        UUID eventId = UUID.randomUUID();
        return publish(new SocialEventView(
                eventId,
                type,
                sourceMod == null ? ResourceLocation.fromNamespaceAndPath("mcaconversations", "core") : sourceMod,
                primaryActorId,
                secondaryActorId,
                participants,
                settlementId,
                gameDay,
                gameTime,
                Optional.of(eventId),
                0,
                visibility,
                payload));
    }

    public static int drain(MinecraftServer server) {
        return drain(server, SocialBudgets.MAX_EVENT_DRAIN_PER_TICK);
    }

    public static int drain(MinecraftServer server, int budget) {
        if (budget <= 0) {
            return 0;
        }
        List<SocialEventView> batch = new ArrayList<>(Math.min(budget, SocialBudgets.MAX_EVENT_QUEUE_CAPACITY));
        synchronized (LOCK) {
            while (!QUEUE.isEmpty() && batch.size() < budget) {
                batch.add(QUEUE.removeFirst());
            }
        }
        if (batch.isEmpty()) {
            return 0;
        }
        int prevDepth = RECURSION_DEPTH.get();
        RECURSION_DEPTH.set(prevDepth + 1);
        try {
            for (SocialEventView event : batch) {
                dispatchOne(server, event);
            }
            SocialBudgets.recordEventsDrained(batch.size());
            return batch.size();
        } finally {
            if (prevDepth == 0) {
                RECURSION_DEPTH.remove();
            } else {
                RECURSION_DEPTH.set(prevDepth);
            }
        }
    }

    private static void dispatchOne(MinecraftServer server, SocialEventView event) {
        for (BiConsumer<MinecraftServer, SocialEventView> subscriber : INTERNAL_SUBSCRIBERS) {
            try {
                subscriber.accept(server, event);
            } catch (Throwable t) {
                SocialBudgets.recordListenerError();
                McaConversations.LOGGER.debug("Internal social event subscriber failed for {}", event.type(), t);
            }
        }
        SocialEventView publicSafeEvent = event.visibilityScope().stripsPrivateActorIds()
                ? new SocialEventView(
                        event.eventId(),
                        event.type(),
                        event.sourceMod(),
                        Optional.empty(),
                        Optional.empty(),
                        Set.of(),
                        event.settlementId(),
                        event.gameDay(),
                        event.gameTime(),
                        event.correlationId(),
                        event.hopDepth(),
                        event.visibility(),
                        event.publicSummary(),
                        event.visibilityScope(),
                        event.publicSummary())
                : event;
        for (SocialEventListener listener : SocialExtensionRegistry.instance().eventListeners()) {
            try {
                listener.onSocialEvent(server, publicSafeEvent);
            } catch (Throwable t) {
                SocialBudgets.recordListenerError();
                McaConversations.LOGGER.debug(
                        "External SPI listener {} failed on social event {}", listener.id(), event.type(), t);
            }
        }
        if (server != null) {
            try {
                NeoForge.EVENT_BUS.post(new SocialEventPostedEvent(server, publicSafeEvent));
            } catch (Throwable t) {
                SocialBudgets.recordListenerError();
                McaConversations.LOGGER.debug("NeoForge bus post failed for social event {}", event.type(), t);
            }
        }
    }

    private static String dedupeKey(SocialEventView event) {
        String idempotency = event.payload().get("idempotency_key");
        if (idempotency != null && !idempotency.isBlank()) {
            return event.type().name() + "|" + idempotency;
        }
        return event.eventId().toString();
    }
}
