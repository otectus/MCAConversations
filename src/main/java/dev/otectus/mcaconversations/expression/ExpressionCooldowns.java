package dev.otectus.mcaconversations.expression;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The frequency limits of handoff §4.4, as plain bookkeeping: an actor-wide interval per cooldown
 * group, a longer one for invitations toward one player, a per-player ambient budget that greetings,
 * farewells, state reactions and invitations share, and the last two profiles each villager played.
 *
 * <p>Nothing here is spent by asking. {@link #allows} is a read; only {@link #record}, called after
 * an expression was actually dispatched, consumes anything — so a probe, an ineligible event or a
 * backend that suppressed the event leaves every budget where it was.
 *
 * <p>Server thread only. Every map is bounded and least-recently-used, so a long-running server with
 * thousands of villagers keeps only the recent ones; an evicted entry simply has no cooldown left.
 */
public final class ExpressionCooldowns {

    static final int MAX_ACTORS = 4096;
    static final int MAX_PLAYERS = 1024;
    static final int RECENT_PROFILES = 2;

    /** The configurable limits, resolved by the caller from config. */
    public record Limits(int directedTicks, int ambientTicks, int invitationTicks, int ambientBudget,
                         int ambientWindowTicks) {
        public static final Limits DEFAULTS = new Limits(40, 120, 600, 6, 1200);
    }

    private final Map<UUID, long[]> actorUntil = lru(MAX_ACTORS);
    private final Map<String, Long> invitationUntil = lru(MAX_ACTORS);
    private final Map<UUID, Deque<Long>> ambientSpent = lru(MAX_PLAYERS);
    private final Map<UUID, Deque<String>> recent = lru(MAX_ACTORS);

    /** Why an event was refused by a limit, or null when every limit allows it. */
    public String refusal(UUID actor, UUID player, ExpressionTrigger.Group group, long now, Limits limits) {
        long[] until = actorUntil.get(actor);
        if (until != null && now < until[group.ordinal()]) {
            return "actor cooldown (" + group.key() + ")";
        }
        if (group == ExpressionTrigger.Group.INVITATION && player != null) {
            Long invite = invitationUntil.get(actor + "/" + player);
            if (invite != null && now < invite) {
                return "invitation interval toward this player";
            }
        }
        if (group != ExpressionTrigger.Group.DIRECTED && player != null && limits.ambientBudget() >= 0) {
            Deque<Long> spent = ambientSpent.get(player);
            if (spent != null) {
                long horizon = now - limits.ambientWindowTicks();
                int live = 0;
                for (Long tick : spent) {
                    if (tick > horizon) {
                        live++;
                    }
                }
                if (live >= limits.ambientBudget()) {
                    return "player ambient budget";
                }
            }
        }
        return null;
    }

    /**
     * Spends the limits for one dispatched expression. {@code cooldownTicks} below zero means the
     * group's default. A directed expression also holds off ambient ones briefly, so a greeting
     * cannot land on top of the reply it follows.
     */
    public void record(UUID actor, UUID player, ExpressionTrigger.Group group, int cooldownTicks, String profile,
                       long now, Limits limits) {
        long[] until = actorUntil.computeIfAbsent(actor, ignored -> new long[ExpressionTrigger.Group.values().length]);
        int interval = cooldownTicks >= 0 ? cooldownTicks : switch (group) {
            case DIRECTED -> limits.directedTicks();
            case AMBIENT -> limits.ambientTicks();
            case INVITATION -> limits.ambientTicks();
        };
        until[group.ordinal()] = Math.max(until[group.ordinal()], now + interval);
        if (group == ExpressionTrigger.Group.DIRECTED) {
            until[ExpressionTrigger.Group.AMBIENT.ordinal()] = Math.max(until[ExpressionTrigger.Group.AMBIENT.ordinal()],
                    now + interval);
        }
        if (group == ExpressionTrigger.Group.INVITATION && player != null) {
            invitationUntil.put(actor + "/" + player, now + Math.max(limits.invitationTicks(), interval));
        }
        if (group != ExpressionTrigger.Group.DIRECTED && player != null) {
            Deque<Long> spent = ambientSpent.computeIfAbsent(player, ignored -> new ArrayDeque<>());
            spent.addLast(now);
            long horizon = now - limits.ambientWindowTicks();
            while (!spent.isEmpty() && (spent.peekFirst() <= horizon || spent.size() > 64)) {
                spent.removeFirst();
            }
        }
        if (profile != null) {
            Deque<String> played = recent.computeIfAbsent(actor, ignored -> new ArrayDeque<>());
            played.addLast(profile);
            while (played.size() > RECENT_PROFILES) {
                played.removeFirst();
            }
        }
    }

    /** The last two profiles {@code actor} played, oldest first. */
    public List<String> recentProfiles(UUID actor) {
        Deque<String> played = recent.get(actor);
        return played == null ? List.of() : List.copyOf(played);
    }

    /** Ticks left on the actor's cooldown for {@code group}, for {@code /conversations expressions inspect}. */
    public long remaining(UUID actor, ExpressionTrigger.Group group, long now) {
        long[] until = actorUntil.get(actor);
        return until == null ? 0L : Math.max(0L, until[group.ordinal()] - now);
    }

    public void forgetActor(UUID actor) {
        actorUntil.remove(actor);
        recent.remove(actor);
    }

    public void forgetPlayer(UUID player) {
        ambientSpent.remove(player);
    }

    public void clear() {
        actorUntil.clear();
        invitationUntil.clear();
        ambientSpent.clear();
        recent.clear();
    }

    public int trackedActors() {
        return actorUntil.size();
    }

    private static <K, V> Map<K, V> lru(int max) {
        return new LinkedHashMap<>(64, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > max;
            }
        };
    }
}
