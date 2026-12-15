package dev.otectus.mcaconversations.conversation;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * One player's live conversation, shared by both frontends (plan §7.1). Transient by design: it is
 * never persisted, and a restart or relog loses nothing that matters, because every durable
 * consequence lives in MCA memories, the progress ledger, or the disposition store.
 *
 * <p>It answers four questions the rest of the system keeps asking:
 * <ul>
 *   <li><b>Who is talking, about what?</b> — villager, topic, depth class, current branch.</li>
 *   <li><b>What was the player actually offered?</b> — the current question and its constraint-filtered
 *       answers, so a submitted answer can be checked against what was on screen.</li>
 *   <li><b>How much has this conversation already paid out?</b> — the per-conversation heart budget
 *       counters that {@code conversations_affection_apply} clamps against.</li>
 *   <li><b>Have I seen this exact submission already?</b> — a short ring of transaction ids.</li>
 *   <li><b>What was just said, and what does it mean?</b> — the semantic turn state: the current beat,
 *       what the villager just did with it, how the player's last line landed, and the facts this
 *       exchange has established so far (spec §6.4).</li>
 * </ul>
 *
 * <p>The turn state is bounded on purpose. Facts are capped, the beat history is a short ring, and
 * none of it is persisted — anything that must outlive the conversation is written explicitly as a
 * callback through the progress and memory stores.</p>
 *
 * <p>Mutated on the server thread only, from the dialogue actions, the network mixins and the chat
 * dispatcher.
 */
public final class ConversationSession {

    /** Which frontend an offer belongs to: a GUI offer lives with MCA's screen, a chat offer with the session. */
    public enum Frontend { GUI, CHAT }

    /**
     * Immutable view of the exact ordered answer set MCA most recently offered this player.
     *
     * <p>{@code generation} is the content generation the offer was minted under. It is server-side
     * only — nothing puts it on the wire — and exists so a submission cannot execute against a
     * catalog that a reload has already replaced.
     */
    public record ChoiceOffer(long revision, UUID villagerId, String questionId,
                              List<String> answerIds, Frontend frontend,
                              long createdGameTime, boolean consumed, long generation,
                              long utteranceSeq) {
        public ChoiceOffer {
            answerIds = answerIds == null ? List.of() : List.copyOf(answerIds);
            utteranceSeq = Math.max(-1L, utteranceSeq);
        }

        /** An offer that has not been sent yet, so it names no line. */
        public ChoiceOffer(long revision, UUID villagerId, String questionId, List<String> answerIds,
                           Frontend frontend, long createdGameTime, boolean consumed, long generation) {
            this(revision, villagerId, questionId, answerIds, frontend, createdGameTime, consumed, generation, -1L);
        }
    }

    // A client keeps its high-water mark across session expiry and player death. Reusing a
    // revision would make its next offer disappear, or let a delayed old packet answer a new one.
    private static final java.util.concurrent.atomic.AtomicLong NEXT_OFFER_REVISION =
            new java.util.concurrent.atomic.AtomicLong();

    private static final int MAX_TRANSACTIONS = 8;

    /** How many delivered utterances the session remembers: enough for one turn and the one before. */
    static final int MAX_UTTERANCES = 8;

    /** How many beats back anti-repetition and the debug trace can see. */
    private static final int MAX_RECENT_BEATS = 8;

    /**
     * Ceiling on facts one exchange may establish. A conversation that has said more than this many
     * distinct things has drifted; the cap keeps the per-click checks trivially cheap (spec §6.10).
     */
    private static final int MAX_TURN_FACTS = 24;

    private final UUID playerId;
    /**
     * The identity of this session's utterances when no handle names the discussion — chat mode's
     * ambient exchanges, a graphical page MCA opened without an accepted interaction. Minted with the
     * object, never persisted.
     */
    private final UUID sessionNonce = UUID.randomUUID();

    private ConversationHandle handle;
    private UUID villagerId;
    private String topicId;
    private DepthClass budget = DepthClass.QUICK;
    private String branch;
    private String currentQuestion;
    private List<String> currentAnswers = List.of();
    private UUID offerVillagerId;
    private long offerRevision;
    private long offerGeneration = ContentGeneration.current();
    private long offerCreatedGameTime;
    private boolean offerConsumed;
    private long offerUtteranceSeq = -1L;
    private long topicReturnRevision = -1L;
    private Frontend offerFrontend = Frontend.GUI;
    private long startedGameTime;
    private long lastActivityGameTime;
    private int positiveApplied;
    private int negativeApplied;
    private Frontend frontend = Frontend.GUI;
    private CloseReason lastCloseReason;

    /** The first beat entered after the topic began: the villager's opening line, if contracted. */
    private String openingBeatId;
    /** Replies the villager answered inside this topic; see {@link TopicExhaustion}. */
    private int substantiveReplies;
    /** Whether this topic has already been recorded as fully discussed. */
    private boolean topicConcluded;
    /** The last page for which the "nothing new to talk about" line was said, so it is said once. */
    private String nothingNewSaidOn;
    private String currentBeatId;
    private String currentSubject;
    private NpcSpeechAct lastNpcAct;
    private OutcomeFamily lastOutcome;
    private StanceFamily lastPlayerStance;

    private dev.otectus.mcaconversations.scene.ConversationPlan plan;
    private dev.otectus.mcaconversations.context.ConversationContextSnapshot snapshot;
    private dev.otectus.mcaconversations.chat.group.GroupConversationSession groupSession;
    private dev.otectus.mcaconversations.social.flow.ConversationTurnContext turnContext;

    private final Set<SemanticFact> turnFacts = new LinkedHashSet<>();
    private final Deque<String> recentBeats = new ArrayDeque<>();
    private final Deque<String> transactions = new ArrayDeque<>();
    private final Deque<Utterance> utterances = new ArrayDeque<>();
    private long utteranceSeq;
    private long submissionSeq;
    private final Set<String> claimedSideEffects = new java.util.HashSet<>();

    ConversationSession(UUID playerId, long now) {
        this.playerId = playerId;
        this.startedGameTime = now;
        this.lastActivityGameTime = now;
    }

    public UUID playerId() {
        return playerId;
    }

    public UUID villagerId() {
        return villagerId;
    }

    public void setVillagerId(UUID villagerId) {
        if (this.villagerId != null && !this.villagerId.equals(villagerId)) {
            if (this.turnContext != null) {
                dev.otectus.mcaconversations.social.flow.InterruptedConversationCache
                        .storeInterrupted(this.turnContext, lastActivityGameTime);
                this.turnContext = null;
            }
            // Switching target ends the old conversation: its budget must not carry over.
            resetTopic();
            // The handle named the old villager, so it no longer describes this session. Dropping it
            // is what keeps a teardown for the previous discussion from removing this one.
            this.handle = null;
        }
        this.villagerId = villagerId;
        if (villagerId != null && this.turnContext == null) {
            this.turnContext = dev.otectus.mcaconversations.social.flow.InterruptedConversationCache
                    .popResumable(playerId, villagerId, lastActivityGameTime)
                    .orElseGet(() -> new dev.otectus.mcaconversations.social.flow.ConversationTurnContext(
                            utteranceIdentity(), villagerId, playerId, lastActivityGameTime));
        }
    }

    public Optional<dev.otectus.mcaconversations.social.flow.ConversationTurnContext> turnContext() {
        return Optional.ofNullable(turnContext);
    }

    /**
     * The accepted discussion this session belongs to, or empty for a session that predates one —
     * chat mode's ambient exchanges still work without a minted handle.
     *
     * <p>Held here so that every late arrival (a queued reply, a click, a close) can be checked
     * against the identity of the discussion it was made in, rather than against the player id,
     * which the player's <em>next</em> discussion shares.
     */
    public Optional<ConversationHandle> handle() {
        return Optional.ofNullable(handle);
    }

    /** Attaches the identity of the discussion this session is now serving. */
    public void setHandle(ConversationHandle handle) {
        this.handle = handle;
        if (handle != null) {
            this.villagerId = handle.villagerId();
        }
    }

    public Optional<String> topicId() {
        return Optional.ofNullable(topicId);
    }

    public DepthClass budget() {
        return budget;
    }

    public Optional<String> branch() {
        return Optional.ofNullable(branch);
    }

    public void setBranch(String branch) {
        this.branch = branch;
    }

    public String currentQuestion() {
        return currentQuestion;
    }

    public List<String> currentAnswers() {
        return currentAnswers;
    }

    /** True when {@code answer} was among the answers this player was last offered for {@code question}. */
    public boolean wasOffered(String question, String answer) {
        return question != null && question.equals(currentQuestion) && currentAnswers.contains(answer);
    }

    /** Records a new offer and returns its monotonically increasing immutable snapshot. */
    public ChoiceOffer setOffer(String question, List<String> answers, Frontend frontend,
                                UUID offeredVillagerId, long now) {
        if (offeredVillagerId != null) {
            setVillagerId(offeredVillagerId);
        }
        // GUI response packets do not identify a villager. Keep that absence explicit instead of
        // leaking the broader session's previous villager into this offer and rejecting a valid
        // candidate captured from the currently open interaction screen.
        this.offerVillagerId = offeredVillagerId;
        this.offerRevision = NEXT_OFFER_REVISION.incrementAndGet();
        this.offerGeneration = ContentGeneration.current();
        this.currentQuestion = question == null ? "" : question;
        this.currentAnswers = answers == null ? List.of() : List.copyOf(answers);
        this.offerFrontend = frontend == null ? Frontend.GUI : frontend;
        this.offerCreatedGameTime = now;
        this.offerConsumed = false;
        this.offerUtteranceSeq = -1L;
        this.topicReturnRevision = -1L;
        return currentOffer().orElseThrow();
    }

    /** Only the latest GUI refusal may authorize a fresh topic menu. */
    public void allowTopicReturn(long revision) {
        if (revision == offerRevision && offerFrontend == Frontend.GUI) {
            topicReturnRevision = revision;
        }
    }

    /** A recovery packet cannot replace a newer decision or reopen the menu twice. */
    public boolean claimTopicReturn(long revision) {
        if (revision < 0L || revision != topicReturnRevision) {
            return false;
        }
        topicReturnRevision = -1L;
        return true;
    }

    public Optional<ChoiceOffer> currentOffer() {
        if (currentQuestion == null) {
            return Optional.empty();
        }
        return Optional.of(new ChoiceOffer(offerRevision, offerVillagerId, currentQuestion,
                currentAnswers, offerFrontend, offerCreatedGameTime, offerConsumed, offerGeneration,
                offerUtteranceSeq));
    }

    /**
     * Claims one exact offered index before dialogue execution. The server thread is the normal
     * caller, but synchronization makes the replay guarantee explicit and testable.
     */
    public synchronized Optional<String> consumeOffer(long revision, int absoluteIndex) {
        if (currentQuestion == null || offerConsumed || revision != offerRevision
                || absoluteIndex < 0 || absoluteIndex >= currentAnswers.size()) {
            return Optional.empty();
        }
        offerConsumed = true;
        return Optional.of(currentAnswers.get(absoluteIndex));
    }

    /** Claims the exact answer sent through MCA's ordinary mouse packet. */
    public synchronized boolean consumeOfferedAnswer(String question, String answer) {
        if (currentQuestion == null || offerConsumed || !currentQuestion.equals(question)) {
            return false;
        }
        int index = currentAnswers.indexOf(answer);
        return index >= 0 && consumeOffer(offerRevision, index).isPresent();
    }

    // --- Utterances (feedback remediation §2.1) -----------------------------------

    /**
     * The identity this session's utterances are tagged with: the accepted discussion's session id
     * when there is one, so the client can match a line against the offer that names the same
     * discussion, and the session's own nonce otherwise.
     */
    public UUID utteranceIdentity() {
        return handle != null ? handle.sessionId() : sessionNonce;
    }

    /** The identity used when no handle names the discussion. */
    public UUID sessionNonce() {
        return sessionNonce;
    }

    /**
     * Records one delivered utterance and returns it with its sequence number.
     *
     * <p>The counter is per session and monotonic, distinct from the offer revision (which is global)
     * and from question ids: one turn may say several lines, and a reused question is a new utterance.
     */
    public Utterance recordUtterance(UtteranceTag.Kind kind, Frontend frontend, String strippedKey) {
        utteranceSeq++;
        Utterance said = new Utterance(utteranceIdentity(), utteranceSeq, kind, frontend, strippedKey,
                Utterance.variantOf(strippedKey), ContentGeneration.current(), -1L);
        utterances.addLast(said);
        while (utterances.size() > MAX_UTTERANCES) {
            utterances.removeFirst();
        }
        return said;
    }

    /**
     * The last line this frontend delivered in the discussion the session now serves, or -1.
     *
     * <p>Filtered by identity as well as frontend: a line said under the previous handle belongs to a
     * discussion that has ended, and naming it would point the client at a conversation it has left.
     * Feedback blocks never count — an offer belongs to what the villager said, not to the options
     * printed under it.
     */
    public long lastUtteranceSeq(Frontend frontend) {
        UUID identity = utteranceIdentity();
        java.util.Iterator<Utterance> newestFirst = utterances.descendingIterator();
        while (newestFirst.hasNext()) {
            Utterance said = newestFirst.next();
            if (said.identity().equals(identity) && said.frontend() == frontend
                    && said.kind() != UtteranceTag.Kind.FEEDBACK) {
                return said.seq();
            }
        }
        return -1L;
    }

    /** The utterances this session remembers, oldest first. */
    public List<Utterance> recentUtterances() {
        return List.copyOf(utterances);
    }

    /**
     * Notes that the live offer was sent naming {@code seq}. Only the live revision is updated, so a
     * late call for an offer that has since been replaced cannot rewrite the current one.
     */
    public void bindOfferUtterance(long revision, long seq) {
        if (revision != offerRevision || currentQuestion == null) {
            return;
        }
        offerUtteranceSeq = Math.max(-1L, seq);
        if (seq < 0) {
            return;
        }
        java.util.List<Utterance> rewritten = new java.util.ArrayList<>(utterances.size());
        for (Utterance said : utterances) {
            rewritten.add(said.seq() == seq && said.identity().equals(utteranceIdentity())
                    ? said.referencedBy(revision) : said);
        }
        utterances.clear();
        utterances.addAll(rewritten);
    }

    // --- Frozen plan and context snapshot (spec §9.3, §10.5) --------------------

    /**
     * The scene the director chose for this exchange, if the dynamic layer produced one.
     *
     * <p>Held here, on the session both frontends share, precisely so that reopening the screen or
     * switching between the GUI and chat reuses the same decision instead of re-running selection.
     * That is the whole of reroll resistance: a player who does not like the subject cannot close and
     * reopen until they get a different one.
     */
    public Optional<dev.otectus.mcaconversations.scene.ConversationPlan> plan() {
        return Optional.ofNullable(plan);
    }

    /** Freezes a plan onto the session. Replacing one is legal only when starting a new topic. */
    public void setPlan(dev.otectus.mcaconversations.scene.ConversationPlan plan) {
        this.plan = plan;
    }

    /**
     * The world as it was when this exchange began.
     *
     * <p>Captured once and reused by every condition, so two checks in one click cannot see two
     * different worlds. Volatile fields are refreshed through
     * {@link #refreshSnapshot}; pinned fields never change for the life of the scene (spec §7.4).
     */
    public Optional<dev.otectus.mcaconversations.context.ConversationContextSnapshot> snapshot() {
        return Optional.ofNullable(snapshot);
    }

    public void setSnapshot(dev.otectus.mcaconversations.context.ConversationContextSnapshot snapshot) {
        this.snapshot = snapshot;
    }

    /** Merges a fresh capture's volatile fields onto the pinned snapshot at a turn boundary. */
    public void refreshSnapshot(dev.otectus.mcaconversations.context.ConversationContextSnapshot fresh) {
        if (snapshot != null && fresh != null) {
            snapshot = snapshot.refreshed(fresh);
        }
    }

    /** Drops the open question without ending the conversation (a subject change, "never mind"). */
    public void clearOffer() {
        this.currentQuestion = null;
        this.currentAnswers = List.of();
        this.offerVillagerId = null;
        this.offerConsumed = false;
    }

    public long startedGameTime() {
        return startedGameTime;
    }

    public long lastActivityGameTime() {
        return lastActivityGameTime;
    }

    public void touch(long now) {
        this.lastActivityGameTime = now;
    }

    public Frontend frontend() {
        return frontend;
    }

    public void setFrontend(Frontend frontend) {
        this.frontend = frontend;
    }

    // --- Topic lifecycle --------------------------------------------------------

    /**
     * Starts a new topic and its heart budget. Reopening the same active exchange preserves its
     * spent budget and semantic state; only an explicit end or a different topic starts another.
     */
    public void beginTopic(String topicId, DepthClass budget, long now) {
        if (topicId != null && topicId.equals(this.topicId)) {
            touch(now);
            return;
        }
        this.topicId = topicId;
        this.budget = budget == null ? DepthClass.QUICK : budget;
        this.branch = null;
        this.positiveApplied = 0;
        this.negativeApplied = 0;
        this.startedGameTime = now;
        this.lastActivityGameTime = now;
        if (this.turnContext != null && topicId != null) {
            this.turnContext.advanceTurn(
                    dev.otectus.mcaconversations.social.flow.ConversationPhase.EXPLORATION,
                    topicId, "", null, now);
        }
        resetTurn();
    }

    /** Ends the current topic but keeps the session (the player is still standing there). */
    /**
     * Ends the topic on inactivity. An unanswered GUI offer outlives it: MCA's screen is still
     * showing exactly those answers, so dropping the offer here would make the next click bounce
     * as EXPIRED and hand the screen back to MCA's own list; the next dialogue packet replaces it
     * regardless. A consumed offer has been answered and the re-offer or the next packet already
     * supersedes it, and a chat offer has no screen keeping it alive, so both go with the topic.
     */
    public void endTopic() {
        resetTopic(offerFrontend != Frontend.GUI || offerConsumed);
    }

    /**
     * Why this session was last torn down, or empty while it has never been closed. Stamped by
     * {@link ConversationSessions#close} just before the session leaves the registry, so the
     * detached object still explains itself to a log line or a test.
     */
    public Optional<CloseReason> lastCloseReason() {
        return Optional.ofNullable(lastCloseReason);
    }

    /** Records the ending. Diagnostic only — no state depends on it (see {@link CloseReason}). */
    public void noteClosed(CloseReason reason) {
        this.lastCloseReason = reason;
    }

    private void resetTopic() {
        resetTopic(true);
    }

    private void resetTopic(boolean dropOffer) {
        // The plan and the snapshot belong to the exchange, not to the session object: carrying them
        // into the next topic would let one scene's pinned referents leak into another's.
        this.plan = null;
        this.snapshot = null;
        this.groupSession = null;
        this.topicId = null;
        this.branch = null;
        this.budget = DepthClass.QUICK;
        this.positiveApplied = 0;
        this.negativeApplied = 0;
        if (dropOffer) {
            clearOffer();
        }
        resetTurn();
    }

    public dev.otectus.mcaconversations.chat.group.GroupConversationSession groupSession(UUID leadId, String leadBeat) {
        if (groupSession == null || !groupSession.lead().equals(leadId)) {
            groupSession = new dev.otectus.mcaconversations.chat.group.GroupConversationSession(leadId, leadBeat);
        } else {
            groupSession.advanceLeadBeat(leadBeat);
        }
        return groupSession;
    }

    // --- Semantic turn state ----------------------------------------------------

    // --- Topic completion bookkeeping (hideExhaustedTopics) -----------------------

    /** The villager's opening beat for the current topic, when the route named one. */
    public Optional<String> openingBeatId() {
        return Optional.ofNullable(openingBeatId);
    }

    /** How many replies the villager has answered inside the current topic. */
    public int substantiveReplies() {
        return substantiveReplies;
    }

    public void noteSubstantiveReply() {
        if (substantiveReplies < Integer.MAX_VALUE) {
            substantiveReplies++;
        }
    }

    public boolean topicConcluded() {
        return topicConcluded;
    }

    public void markTopicConcluded() {
        this.topicConcluded = true;
    }

    /** Claims the one "nothing new" line per page; true the first time this page asks. */
    public boolean claimNothingNewLine(String question) {
        if (question == null || question.equals(nothingNewSaidOn)) {
            return false;
        }
        nothingNewSaidOn = question;
        return true;
    }

    /** The beat the villager is currently standing on, if the route was contracted. */
    public Optional<String> currentBeatId() {
        return Optional.ofNullable(currentBeatId);
    }

    /** The subject under discussion — {@code work.farmer.crop_health}, not the topic label. */
    public Optional<String> currentSubject() {
        return Optional.ofNullable(currentSubject);
    }

    /** What the villager's last line did. */
    public Optional<NpcSpeechAct> lastNpcAct() {
        return Optional.ofNullable(lastNpcAct);
    }

    /** How the villager took the player's last line, when the last beat was a reaction. */
    public Optional<OutcomeFamily> lastOutcome() {
        return Optional.ofNullable(lastOutcome);
    }

    /** What the player's last button was doing. */
    public Optional<StanceFamily> lastPlayerStance() {
        return Optional.ofNullable(lastPlayerStance);
    }

    /** Everything this exchange has established, in the order it was established. */
    public Set<SemanticFact> turnFacts() {
        return Set.copyOf(turnFacts);
    }

    /** True when {@code fact} has been established by something already said in this exchange. */
    public boolean knows(SemanticFact fact) {
        return turnFacts.contains(fact);
    }

    /** The most recent beats, newest last. Anti-repetition and the debug trace read this. */
    public List<String> recentBeats() {
        return List.copyOf(recentBeats);
    }

    /** True when {@code beatId} has already been played in this exchange. */
    public boolean playedRecently(String beatId) {
        return recentBeats.contains(beatId);
    }

    /**
     * Moves the villager onto {@code beat}: records what was said, adds the facts it establishes, and
     * pushes it onto the recent ring. Called from the {@code conversations_session} turn op as the
     * result's actions run, before {@code say} delivers the line.
     */
    public void enterBeat(BeatContract beat) {
        if (beat == null) {
            return;
        }
        if (this.openingBeatId == null) {
            this.openingBeatId = beat.id();
        }
        this.currentBeatId = beat.id();
        this.currentSubject = beat.subject();
        this.lastNpcAct = beat.npcAct();
        this.lastOutcome = beat.outcome().orElse(null);
        beat.facts().forEach(this::recordFact);
        recentBeats.addLast(beat.id());
        while (recentBeats.size() > MAX_RECENT_BEATS) {
            recentBeats.removeFirst();
        }
        if (this.turnContext != null) {
            this.turnContext.advanceTurn(
                    dev.otectus.mcaconversations.social.flow.ConversationPhase.STORYTELLING,
                    topicId, beat.id(), null, lastActivityGameTime);
        }
    }

    /** Records what the player's chosen button meant, and the facts its wording introduces. */
    public void recordPlayerStance(StanceFamily stance, Iterable<SemanticFact> introduced) {
        this.lastPlayerStance = stance;
        if (introduced != null) {
            introduced.forEach(this::recordFact);
        }
    }

    private void recordFact(SemanticFact fact) {
        if (fact == null || turnFacts.contains(fact)) {
            return;
        }
        if (turnFacts.size() >= MAX_TURN_FACTS) {
            return;
        }
        turnFacts.add(fact);
    }

    private void resetTurn() {
        this.openingBeatId = null;
        this.substantiveReplies = 0;
        this.topicConcluded = false;
        this.currentBeatId = null;
        this.currentSubject = null;
        this.lastNpcAct = null;
        this.lastOutcome = null;
        this.lastPlayerStance = null;
        this.turnFacts.clear();
        this.recentBeats.clear();
    }

    // --- Per-conversation heart budget -----------------------------------------

    public int positiveApplied() {
        return positiveApplied;
    }

    public int negativeApplied() {
        return negativeApplied;
    }

    /** Books an applied delta against this conversation's budget. */
    public void recordApplied(int granted) {
        if (granted > 0) {
            positiveApplied += granted;
        } else if (granted < 0) {
            negativeApplied += -granted;
        }
    }

    // --- Idempotency ------------------------------------------------------------

    /** Returns false when this exact submission has already been seen (a duplicated packet). */
    public boolean claimTransaction(String transactionId) {
        if (transactions.contains(transactionId)) {
            return false;
        }
        transactions.addLast(transactionId);
        while (transactions.size() > MAX_TRANSACTIONS) {
            transactions.removeFirst();
        }
        return true;
    }

    /**
     * Starts the next submission: a validated reply about to run (Townstead spec §12.1). Transient and
     * monotonic; it exists so an effect that must happen once per reply — a reaction, a heart
     * notification — can be claimed once, however many times the actions behind it run.
     *
     * <p>Deliberately separate from {@link #claimTransaction}, which is the duplicate-packet guard
     * and must not be consumed by anything else.
     */
    public long beginSubmission() {
        submissionSeq++;
        claimedSideEffects.clear();
        return submissionSeq;
    }

    public long submissionSeq() {
        return submissionSeq;
    }

    /** True the first time a side effect is claimed in the current submission, false after. */
    public boolean claimSideEffect(String namespace, String semanticKey) {
        return claimedSideEffects.add(namespace + "|" + semanticKey);
    }

    /** An unanswered GUI page retains its semantic context and budget while the player reads. */
    public boolean hasPendingGuiOffer() {
        return currentQuestion != null && !currentAnswers.isEmpty()
                && offerFrontend == Frontend.GUI && !offerConsumed;
    }

    /** True when nothing has happened for longer than {@code timeoutTicks}. */
    public boolean isExpired(long now, int timeoutTicks) {
        return now - lastActivityGameTime > timeoutTicks;
    }
}
