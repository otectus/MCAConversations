package dev.otectus.mcaconversations.conversation;

import dev.otectus.mcaconversations.chat.UtteranceAudience;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.Optional;
import java.util.UUID;

/**
 * Everything a delivered line has to say about itself, frozen when the line was written (handoff §4.1,
 * §8.1) and carried to its delivery.
 *
 * <p>A typed-chat line is queued behind a typing delay. Reading the session's "current topic" or
 * "last result" when it finally lands could describe a later turn, so a bystander's interjection or
 * the second line of a reply could be animated, or counted as heard, for something it never said.
 * Capturing here, beside the stamping that gives the line its identity, keeps the two in step.
 *
 * @param speaker     the villager saying it
 * @param submission  the reply this line answers, or {@link #NO_SUBMISSION}
 * @param bound       whether the session metadata below belongs to this speaker's own exchange
 * @param topic       the catalog topic of that exchange, or empty
 * @param episode     the narrative episode the exchange's scene is about, when it names one
 * @param thread      the shared thread the scene continues, when it names one
 * @param beat        the beat the villager is on, or empty
 * @param opening     true for the line of a topic's opening beat, before any reply in the topic
 * @param expression  explicit expression metadata on that beat ({@code BeatContract#expression})
 * @param audience    who the line itself was classified for
 * @param intent      what the line is for beyond the conversation, such as a greeting
 * @param generation  the content generation the line was written under
 */
public record LineContext(UUID speaker, long submission, boolean bound, Optional<String> topic,
                          Optional<UUID> episode, Optional<String> thread, Optional<String> beat, boolean opening,
                          Optional<String> expression, UtteranceAudience audience, DeliveryIntent intent,
                          long generation) {

    public static final long NO_SUBMISSION = -1L;

    public LineContext {
        topic = topic == null ? Optional.empty() : topic;
        episode = episode == null ? Optional.empty() : episode;
        thread = thread == null ? Optional.empty() : thread;
        beat = beat == null ? Optional.empty() : beat;
        expression = expression == null ? Optional.empty() : expression;
        audience = audience == null ? UtteranceAudience.participantOnly("unclassified") : audience;
        intent = intent == null ? DeliveryIntent.NONE : intent;
    }

    /**
     * Captures the context for {@code villager} speaking to {@code player} right now. Never throws: an
     * unreadable session yields an unbound context, which no expression and no novelty rule acts on
     * beyond its explicit intent.
     */
    public static LineContext capture(Entity villager, ServerPlayer player, UtteranceAudience audience,
                                      DeliveryIntent intent) {
        UUID speaker = villager == null ? null : villager.getUUID();
        long submission = ConversationOutcomes.activeSubmissionId();
        long generation = 0L;
        try {
            generation = ContentOperation.bundle().generation();
        } catch (Throwable ignored) {
            // No bundle in scope: generation 0, which only diagnostics read.
        }
        try {
            ConversationSession session = player == null ? null
                    : ConversationSessions.raw(player.getUUID()).orElse(null);
            if (session == null || speaker == null || !speaker.equals(session.villagerId())) {
                return new LineContext(speaker, submission, false, Optional.empty(), Optional.empty(),
                        Optional.empty(), Optional.empty(), false, Optional.empty(), audience, intent, generation);
            }
            Optional<String> beat = session.currentBeatId();
            boolean opening = beat.isPresent() && beat.equals(session.openingBeatId())
                    && session.substantiveReplies() == 0;
            Optional<String> expression = beat.flatMap(id -> {
                try {
                    return BeatContractLoader.active().beat(id).flatMap(BeatContract::expression);
                } catch (Throwable t) {
                    return Optional.empty();
                }
            });
            return new LineContext(speaker, submission, true, session.topicId(),
                    session.plan().flatMap(dev.otectus.mcaconversations.scene.ConversationPlan::episodeId),
                    session.plan().flatMap(dev.otectus.mcaconversations.scene.ConversationPlan::threadId),
                    beat, opening, expression, audience, intent, generation);
        } catch (Throwable t) {
            return new LineContext(speaker, submission, false, Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.empty(), false, Optional.empty(), audience, intent, generation);
        }
    }
}
