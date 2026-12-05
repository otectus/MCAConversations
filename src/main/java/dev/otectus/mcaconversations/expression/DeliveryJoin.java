package dev.otectus.mcaconversations.expression;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Joins the two facts an outcome gesture needs — the reply settled successfully, and its relevant line
 * reached the player — by the submission's immutable id, in whichever order they arrive (handoff §8.1).
 *
 * <p>Both orders are real. In the graphical frontend MCA delivers the villager's answer from inside the
 * action that also settles the reply, so the line lands first; in typed chat the line is queued behind a
 * typing delay and arrives after the reply settled. Joining by id rather than by "the latest reply"
 * means a stale settle cannot animate a newer line, and a line dropped because the player walked off
 * simply never joins: its half expires and nothing plays.
 *
 * <p>Each submission joins at most once. A second line from the same reply, a replayed selection, a
 * line forwarded to several recipients — all resolve to the first join or to nothing. Pending halves
 * are bounded in number and in age. Pure: the clock is passed in.
 *
 * @param <S> what a settled reply carries
 * @param <D> what a delivered line carries
 */
public final class DeliveryJoin<S, D> {

    /** How long a half waits for the other: typed-chat delay is capped at 60 ticks plus a stagger. */
    public static final long TTL_TICKS = 200L;
    public static final int MAX_PENDING = 256;
    static final int MAX_CLAIMED = 1024;

    /** A completed join. */
    public record Joined<S, D>(long submission, S settled, D delivered) {
    }

    private record Half<T>(T value, long at, UUID player, UUID actor) {
    }

    private final Map<Long, Half<S>> settled = new LinkedHashMap<>();
    private final Map<Long, Half<D>> delivered = new LinkedHashMap<>();
    private final Set<Long> claimed = new LinkedHashSet<>();

    /** Records a settled reply; returns the join when its line already arrived. */
    public Optional<Joined<S, D>> settled(long submission, S value, UUID player, UUID actor, long now) {
        if (claimed.contains(submission)) {
            return Optional.empty();
        }
        Half<D> line = delivered.remove(submission);
        if (line != null && now - line.at() <= TTL_TICKS) {
            claim(submission);
            return Optional.of(new Joined<>(submission, value, line.value()));
        }
        bounded(settled).put(submission, new Half<>(value, now, player, actor));
        return Optional.empty();
    }

    /**
     * Records a delivered line; returns the join when its reply already settled. Only the first line of
     * a submission is its relevant line: a later one finds the first already pending or claimed.
     */
    public Optional<Joined<S, D>> delivered(long submission, D value, UUID player, UUID actor, long now) {
        if (claimed.contains(submission) || delivered.containsKey(submission)) {
            return Optional.empty();
        }
        Half<S> reply = settled.remove(submission);
        if (reply != null && now - reply.at() <= TTL_TICKS) {
            claim(submission);
            return Optional.of(new Joined<>(submission, reply.value(), value));
        }
        bounded(delivered).put(submission, new Half<>(value, now, player, actor));
        return Optional.empty();
    }

    /** Drops halves older than {@link #TTL_TICKS}; returns how many were dropped. */
    public int expire(long now) {
        return expire(settled, half -> now - half.at() > TTL_TICKS) + expire(delivered, half -> now - half.at() > TTL_TICKS);
    }

    /** A player's conversation ended or was taken over: nothing pending for them may join later. */
    public int dropPlayer(UUID player) {
        return expire(settled, half -> player.equals(half.player())) + expire(delivered, half -> player.equals(half.player()));
    }

    /** A villager was attacked, died or left: nothing pending for them may join later. */
    public int dropActor(UUID actor) {
        return expire(settled, half -> actor.equals(half.actor())) + expire(delivered, half -> actor.equals(half.actor()));
    }

    public int pending() {
        return settled.size() + delivered.size();
    }

    public void clear() {
        settled.clear();
        delivered.clear();
        claimed.clear();
    }

    private void claim(long submission) {
        claimed.add(submission);
        if (claimed.size() > MAX_CLAIMED) {
            Iterator<Long> oldest = claimed.iterator();
            oldest.next();
            oldest.remove();
        }
    }

    private static <T> Map<Long, Half<T>> bounded(Map<Long, Half<T>> map) {
        while (map.size() >= MAX_PENDING) {
            Iterator<Long> oldest = map.keySet().iterator();
            oldest.next();
            oldest.remove();
        }
        return map;
    }

    private static <T> int expire(Map<Long, Half<T>> map, Predicate<Half<T>> drop) {
        int dropped = 0;
        for (Iterator<Map.Entry<Long, Half<T>>> it = map.entrySet().iterator(); it.hasNext(); ) {
            if (drop.test(it.next().getValue())) {
                it.remove();
                dropped++;
            }
        }
        return dropped;
    }
}
