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
 * Spoken-line bubbles (handoff §5.1, §6.4): a villager's spoken line shown in that villager's
 * overhead bubble in place of its attention icon. Enabled by default ({@code [signals]
 * spokenLineBubbles}). Client thread only.
 *
 * <h2>Which lines</h2>
 *
 * <p>Covers both MCA: Conversations' tagged villager lines ({@link UtteranceTag.Kind#NPC_LINE}) and
 * untagged/external villager chat lines intercepted from MCA Reborn, Townstead, and other MCA add-ons
 * via {@link #offerExternal(UUID, Component, int, long, int)}. Options blocks, heart feedback, player
 * chat, and non-speech system notices never become spoken-line bubbles.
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
    public static final int FADE_OUT_TICKS = 20;
    /** Characters above which spoken-line bubbles gain extra reading time. */
    static final int EXTRA_TEXT_THRESHOLD = 40;
    /** Maximum extra reading ticks added for long multi-sentence spoken lines. */
    static final int MAX_LENGTH_BONUS_TICKS = 360;
    private static final UUID EXTERNAL_CONVERSATION_ID =
            UUID.fromString("00000000-0000-4000-8000-6d6361657874");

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
    private static long nextExternalSeq = 1L;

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

    /**
     * Offers an external/untagged villager chat line (e.g. from MCA Reborn, Townstead, or another
     * add-on) by minting a client-local monotonic utterance identity for it.
     */
    public static boolean offerExternal(UUID speaker, Component text, int entityId, long now, int durationTicks) {
        if (speaker == null || text == null || entityId < 0 || durationTicks <= 0) {
            return false;
        }
        String plain = dev.otectus.mcaconversations.client.dialogue.emotion.EmotionMarkupParser
                .stripToPlainText(text.getString()).trim();
        if (plain.isEmpty()) {
            return false;
        }
        UtteranceTag.Id synthetic = new UtteranceTag.Id(
                EXTERNAL_CONVERSATION_ID, nextExternalSeq++, UtteranceTag.Kind.NPC_LINE, speaker);
        return offer(synthetic, text, entityId, now, durationTicks);
    }

    /** Scales {@code baseTicks} upward with message length so full spoken lines linger long enough to read. */
    public static int durationTicks(int baseTicks, Component text) {
        if (baseTicks <= 0 || text == null) {
            return baseTicks;
        }
        String plain = dev.otectus.mcaconversations.client.dialogue.emotion.EmotionMarkupParser
                .stripToPlainText(text.getString()).trim();
        int len = plain.length();
        if (len <= EXTRA_TEXT_THRESHOLD) {
            return baseTicks;
        }
        int bonus = Math.min(MAX_LENGTH_BONUS_TICKS, len - EXTRA_TEXT_THRESHOLD);
        return baseTicks + bonus;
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
        nextExternalSeq = 1L;
    }

    public static int size() {
        return BY_SPEAKER.size();
    }
}
