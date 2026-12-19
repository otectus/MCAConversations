package dev.otectus.mcaconversations.conversation;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.check.CheckTier;
import dev.otectus.mcaconversations.compat.Townstead;
import dev.otectus.mcaconversations.expression.ExpressionDirector;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/**
 * One validated reply, from the moment it is accepted to the moment its effects are settled
 * (Townstead spec §12.1).
 *
 * <p>MCA runs a result's actions in content order, and a reply's heart change, check tier, beat and
 * reaction request arrive from different actions in whatever order the JSON lists them. Nothing
 * outside this mod may depend on that order, so the actions only <em>record</em> here, and the
 * submission settles once, when the outermost scope closes: Townstead is told the measured heart
 * change, and the settled reply is handed to the expression director.
 *
 * <p>Since 1.8.3 the settle no longer plays anything itself. A gesture needs two facts — this reply
 * settled successfully, and its relevant villager line was delivered — and in typed chat the line is
 * still behind its typing delay here. {@link ExpressionDirector} joins the two by this submission's
 * id, in either order, and makes the one ownership decision for the event: native playback, an
 * explicitly requested legacy Townstead reaction, or nothing (handoff §8.1, §9.2).
 *
 * <p>Server thread only. Scopes nest — the numbered chat reply runs the chat path inside the choice
 * service — and only the outermost settles. {@link ConversationSession#claimSideEffect} makes a second
 * settle of the same submission a no-op.
 */
public final class ConversationOutcomes {

    private static final String SIDE_EFFECTS = "outcome";
    private static final ThreadLocal<Submission> ACTIVE = new ThreadLocal<>();
    /** Globally unique submission ids; a session's own counter restarts per session. */
    private static final AtomicLong NEXT_SUBMISSION = new AtomicLong(1L);

    private ConversationOutcomes() {
    }

    /**
     * A legacy Townstead reaction content asked for by {@code conversations_townstead_react}: a shipped
     * semantic, or any reaction id a pack supplies. Its explicit meaning is preserved — it is the one
     * route by which a Conversations event is delegated to Townstead's broadcasting backend.
     */
    public record ReactionRequest(ResourceLocation reaction, String semantic) {
    }

    /**
     * A native expression content asked for by {@code conversations_expression}: a profile id, or a
     * semantic the expression rules map. The strongest information an event can carry after beat
     * metadata (handoff §4.1).
     */
    public record ExpressionRequest(Optional<String> profile, Optional<String> semantic) {
        public ExpressionRequest {
            profile = profile == null ? Optional.empty() : profile;
            semantic = semantic == null ? Optional.empty() : semantic;
        }
    }

    /** The open submission. {@link #close()} settles it when it is the outermost scope. */
    public static final class Submission implements AutoCloseable {
        private final long id;
        private final Entity villager;
        private final ServerPlayer player;
        private final ConversationSession.Frontend frontend;
        private final ConversationSession session;
        private final StanceFamily stance;
        private final String topic;
        private final String question;
        private final String answer;
        /**
         * Topic-completion inputs, captured now because the {@code end} op runs inside the answer and
         * resets the session's topic before this submission settles (see {@link TopicExhaustion}).
         */
        private final String openingBeatId;
        private final int repliesBefore;
        private int depth = 1;
        private boolean succeeded;
        private int measuredHearts;
        private CheckTier tier;
        private OutcomeFamily outcome;
        private NpcSpeechAct act;
        private ReactionRequest requested;
        private ExpressionRequest expression;

        private Submission(Entity villager, ServerPlayer player, ConversationSession.Frontend frontend,
                           ConversationSession session, StanceFamily stance, String question, String answer) {
            this.id = NEXT_SUBMISSION.getAndIncrement();
            this.villager = villager;
            this.player = player;
            this.frontend = frontend;
            this.session = session;
            this.stance = stance;
            this.question = question;
            this.answer = answer;
            this.topic = session == null ? null : session.topicId().orElse(null);
            this.openingBeatId = session == null ? null : session.openingBeatId().orElse(null);
            this.repliesBefore = session == null ? 0 : session.substantiveReplies();
        }

        public long id() {
            return id;
        }

        /** Whether the answer ran. A reply that failed still reports its real heart change, but plays nothing. */
        public void succeeded(boolean ok) {
            this.succeeded = ok;
        }

        @Override
        public void close() {
            if (--depth > 0) {
                return;
            }
            ACTIVE.remove();
            settle(this);
        }
    }

    /**
     * Opens a submission for a reply about to run, or joins the one already open on this thread.
     * {@code session} may be null; the reply then has no once-per-submission guard beyond this scope.
     */
    public static Submission begin(Entity villager, ServerPlayer player, String question, String answer,
                                   ConversationSession.Frontend frontend) {
        Submission current = ACTIVE.get();
        if (current != null) {
            current.depth++;
            return current;
        }
        ConversationSession session = player == null ? null
                : ConversationSessions.raw(player.getUUID()).orElse(null);
        if (session != null) {
            session.beginSubmission();
        }
        StanceFamily stance = null;
        try {
            stance = BeatContractLoader.active().reply(question, answer).map(ReplyContract::stance).orElse(null);
        } catch (Throwable ignored) {
            // A reply with no declared stance is ordinary; it simply contributes no stance tag.
        }
        Submission submission = new Submission(villager, player, frontend, session, stance, question, answer);
        ACTIVE.set(submission);
        return submission;
    }

    /**
     * The submission open on this thread, or {@link LineContext#NO_SUBMISSION}. A line written while a
     * reply runs carries this id to its delivery, which is how the two halves of a gesture find each
     * other.
     */
    public static long activeSubmissionId() {
        Submission s = ACTIVE.get();
        return s == null ? LineContext.NO_SUBMISSION : s.id;
    }

    // --- recording, from actions ---------------------------------------------------------------

    /** Adds a measured heart change. False when no submission is open, so the caller reports it now. */
    public static boolean recordHearts(int measured) {
        Submission s = ACTIVE.get();
        if (s == null) {
            return false;
        }
        s.measuredHearts += measured;
        return true;
    }

    /** The tier a check resolved to. The first one resolved in a submission is the one it keeps. */
    public static void recordCheckTier(CheckTier tier) {
        Submission s = ACTIVE.get();
        if (s != null && s.tier == null) {
            s.tier = tier;
        }
    }

    /** The beat the villager's line moved onto: its outcome family and speech act. */
    public static void recordBeat(BeatContract beat) {
        Submission s = ACTIVE.get();
        if (s != null && beat != null) {
            s.outcome = beat.outcome().orElse(null);
            s.act = beat.npcAct();
        }
    }

    /**
     * Queues an explicit legacy Townstead reaction. The first request in a submission is the primary
     * one and later ones are ignored. With no submission open there is no reply to join and no line
     * to wait for, so it is decided now, once, exactly as before 1.8.3.
     */
    public static void requestReaction(Entity villager, ServerPlayer player, ReactionRequest request) {
        if (request == null) {
            return;
        }
        Submission s = ACTIVE.get();
        if (s != null) {
            if (s.requested == null) {
                s.requested = request;
            }
            return;
        }
        ExpressionDirector.legacyImmediate(villager, player, request);
    }

    /**
     * Queues an explicit native expression ({@code conversations_expression}). First request wins.
     * Outside a submission it has no reply to belong to and is ignored: an expression is always bound
     * to a delivered line or a recorded state change, never fired from a stray action.
     */
    public static void requestExpression(ExpressionRequest request) {
        Submission s = ACTIVE.get();
        if (s != null && request != null && s.expression == null) {
            s.expression = request;
        }
    }

    /** Tells Townstead about a heart change that happened outside any submission. */
    public static void markHeartChangeNow(Entity villager, int measured) {
        if (villager == null || measured == 0 || !Townstead.active()) {
            return;
        }
        try {
            Townstead.bridge().markHeartChange(villager, measured, villager.level().getGameTime());
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Townstead heart notification failed", t);
        }
        // The relationship moved: Townstead's player-relationship tags for this villager are stale.
        Townstead.invalidateViewerFacts(villager.getUUID());
    }

    // --- settling ------------------------------------------------------------------------------

    private static void settle(Submission s) {
        if (s.villager == null || s.player == null) {
            return;
        }
        if (s.session != null && !s.session.claimSideEffect(SIDE_EFFECTS, "settle")) {
            return;
        }
        // Ownership may have moved while the reply ran (or the reply was queued): nothing of
        // Conversations' own is settled for a villager that is no longer generic.
        if (dev.otectus.mcaconversations.compat.policy.EffectGuard.withheld(s.player, s.villager)) {
            return;
        }
        // The heart notification first, and exactly once, so a reaction keyed on Townstead's heart
        // tags sees it. Unchanged by 1.8.3: presentation never moves the measured change.
        markHeartChangeNow(s.villager, s.measuredHearts);
        if (s.succeeded) {
            // The reply ran: count it against the topic it was submitted in and record the topic as
            // discussed when this was the authored way out. Guarded inside; never delays the reaction.
            TopicExhaustion.onReplySettled(s.villager, s.player, s.session, s.topic, s.question, s.answer,
                    s.openingBeatId, s.repliesBefore);
        }
        Optional<ReactionSemantic> derived = s.succeeded
                ? ReactionSemantic.derive(s.tier, s.outcome, s.stance, s.act, s.measuredHearts)
                : Optional.empty();
        try {
            ExpressionDirector.onSettled(new ExpressionDirector.SettledReply(s.id, s.villager, s.player, s.frontend,
                    s.succeeded, derived.map(ReactionSemantic::key), Optional.ofNullable(s.expression),
                    Optional.ofNullable(s.requested), s.topic, s.stance, s.tier, s.measuredHearts));
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("expression settle hook failed; the reply is unaffected", t);
        }
    }

    /** Test seam: the submission open on this thread, if any. */
    static Optional<Submission> active() {
        return Optional.ofNullable(ACTIVE.get());
    }
}
