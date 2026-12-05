package dev.otectus.mcaconversations.client.attention;

import dev.otectus.mcaconversations.conversation.UtteranceTag;
import net.minecraft.network.chat.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Spoken-line bubbles (handoff §5.1, §6.4): a short excerpt of a villager line this client has already
 * been sent, drawn for a few seconds in that villager's bubble in place of its attention icon. Off by
 * default ({@code [signals] spokenLineBubbles}). Client thread only.
 *
 * <h2>Which lines</h2>
 *
 * <p>Only what the server already chose to send this player, exactly as received: a chat message this
 * mod tagged as a villager's own line ({@link UtteranceTag.Kind#NPC_LINE}) whose tag names the villager
 * speaking — typed-chat replies, greetings and farewells, and the public replies this player overheard
 * because the server sent them. The excerpt is the tagged component itself, so its translation,
 * personality overlay, template values and styling are the chat line's own; the speaker's name prefix,
 * a heart suffix and an options block are not part of it (they sit outside it, the last two under a
 * {@code FEEDBACK} tag), and an untagged chat message is never read at all. Graphical lines carry no
 * speaker in their tag and are already on the card, so they never become bubbles.
 *
 * <p>Nothing is sent anywhere and nothing is rebroadcast: who may see a line was decided on the server
 * when it was delivered, and this only lays it out for the one client that received it. The line stays
 * in chat, which remains the place it is read in full.
 *
 * <h2>Identity, not text</h2>
 *
 * <p>Keyed by the line's utterance identity: the same line arriving twice restarts nothing, and a
 * villager saying the same sentence twice is two lines. One bubble per villager — a newer line replaces
 * the older — and at most {@value #MAX_SPEAKERS} villagers at once.
 */
public final class SpokenLines {

    static final int MAX_SPEAKERS = 32;
    static final int RECENT_IDS = 64;
    /** Ticks a line fades out over at the end of its time (under FULL and REDUCED motion). */
    public static final int FADE_OUT_TICKS = 10;

    /**
     * One line on show.
     *
     * @param speaker      the villager
     * @param entityId     the villager's client entity id when the line arrived, checked with the uuid
     * @param id           the line's utterance identity
     * @param text         the line exactly as received
     * @param receivedTick client tick it arrived at
     * @param expiresTick  client tick it is gone at
     */
    public record Line(UUID speaker, int entityId, UtteranceTag.Id id, Component text, long receivedTick,
                       long expiresTick) {
    }

    private static final Map<UUID, Line> BY_SPEAKER = new LinkedHashMap<>();
    private static final Map<UUID, Long> ENDED = new LinkedHashMap<>();
    private static final Deque<UtteranceTag.Id> RECENT = new ArrayDeque<>();

    private SpokenLines() {
    }

    /** Whether {@code id} is a line this feature may show: a villager's own, naming the speaker. */
    public static boolean eligible(UtteranceTag.Id id) {
        return id != null && id.kind() == UtteranceTag.Kind.NPC_LINE && id.speaker() != null;
    }

    /**
     * Offers a received line. Pure bookkeeping, so a test can drive it without a client.
     *
     * @param entityId the speaker's entity id on this client, or a negative value when the speaker is not
     *                 loaded here — then nothing is shown, because a bubble never conjures a villager
     * @return true when the line is now showing
     */
    public static boolean offer(UtteranceTag.Id id, Component text, int entityId, long now, int durationTicks) {
        if (!eligible(id) || text == null || entityId < 0 || durationTicks <= 0) {
            return false;
        }
        for (UtteranceTag.Id seen : RECENT) {
            if (seen.sameUtterance(id)) {
                return false;
            }
        }
        RECENT.addLast(id);
        while (RECENT.size() > RECENT_IDS) {
            RECENT.removeFirst();
        }
        BY_SPEAKER.remove(id.speaker());
        while (BY_SPEAKER.size() >= MAX_SPEAKERS) {
            Iterator<UUID> oldest = BY_SPEAKER.keySet().iterator();
            oldest.next();
            oldest.remove();
        }
        BY_SPEAKER.put(id.speaker(), new Line(id.speaker(), entityId, id, text, now, now + durationTicks));
        ENDED.remove(id.speaker());
        return true;
    }

    /** Once per client tick: lines whose time is up go, and the tick they went at is kept briefly. */
    public static void tick(long now) {
        Iterator<Line> lines = BY_SPEAKER.values().iterator();
        while (lines.hasNext()) {
            Line line = lines.next();
            if (line.expiresTick() <= now) {
                lines.remove();
                ENDED.put(line.speaker(), now);
            }
        }
        ENDED.values().removeIf(at -> now - at > 40L);
        while (ENDED.size() > MAX_SPEAKERS) {
            Iterator<UUID> oldest = ENDED.keySet().iterator();
            oldest.next();
            oldest.remove();
        }
    }

    public static Optional<Line> line(UUID speaker) {
        return speaker == null ? Optional.empty() : Optional.ofNullable(BY_SPEAKER.get(speaker));
    }

    public static List<Line> all() {
        return List.copyOf(BY_SPEAKER.values());
    }

    /** The client tick this villager's last line went at, or {@link Long#MIN_VALUE}; the icon fades back in. */
    public static long endedAt(UUID speaker) {
        Long at = speaker == null ? null : ENDED.get(speaker);
        return at == null ? Long.MIN_VALUE : at;
    }

    /** The villager left this client (unloaded, removed, died): its line goes now. */
    public static void forget(UUID speaker) {
        if (speaker != null) {
            BY_SPEAKER.remove(speaker);
            ENDED.remove(speaker);
        }
    }

    /** Disconnect, respawn, dimension change, or the feature switched off. */
    public static void clear() {
        BY_SPEAKER.clear();
        ENDED.clear();
        RECENT.clear();
    }

    public static int size() {
        return BY_SPEAKER.size();
    }
}
