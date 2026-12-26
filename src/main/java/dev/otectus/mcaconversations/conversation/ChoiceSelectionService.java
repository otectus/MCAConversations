package dev.otectus.mcaconversations.conversation;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.chat.ChatModeDispatcher;
import dev.otectus.mcaconversations.compat.McaBridge;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.network.ChoiceClearS2C;
import dev.otectus.mcaconversations.network.ChoiceOfferS2C;
import dev.otectus.mcaconversations.network.ConversationRef;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.UUID;

/** Server-authoritative validation and one-shot execution for numeric choice packets. */
public final class ChoiceSelectionService {

    private ChoiceSelectionService() {
    }

    /**
     * How far apart this exchange may be held, read fresh each time (spec §5.4).
     *
     * <p>This used to be one constant, {@code GUI_DISTANCE_SQR = 64.0}, which is eight blocks and was
     * neither configurable nor shared with anything else. The policy replaces it with the configured
     * continue distance, the hard limit past it and the grace between them. Only the graphical
     * frontend uses this: the chat frontend keeps its own ambient and addressed radii, which answer a
     * different question and are not merged into it.
     */
    private static ConversationDistancePolicy distancePolicy() {
        return ConversationDistancePolicy.configured();
    }

    /**
     * Ends the discussion when an action was attempted from past the hard limit; nothing otherwise.
     *
     * <p>Inside the grace band an out-of-range reply is a refusal and only a refusal: the player is a
     * step too far, the answer does not run, and the window stays where it is until the grace runs
     * out in the lifecycle tick. Past the immediate-close distance there is nothing left to wait for,
     * so the discussion ends here rather than a tick later — by handle, so a reply from a player who
     * is no longer the villager's partner can never close somebody else's conversation.
     */
    private static void closeIfBeyondImmediate(ServerPlayer player, Entity villager,
                                               ConversationDistancePolicy policy) {
        if (villager == null || !policy.beyondImmediate(player.distanceToSqr(villager))) {
            return;
        }
        ConversationPresence.ofVillager(villager.getUUID())
                .filter(handle -> handle.playerId().equals(player.getUUID()))
                .ifPresent(handle -> ConversationLifecycle.terminate(handle, CloseReason.OUT_OF_RANGE));
    }

    public static boolean select(ServerPlayer player, long revision, int absoluteIndex, UUID candidateVillagerId) {
        return submit(player, null, revision, absoluteIndex, candidateVillagerId).ok();
    }

    /** As above for a numbered click that named the discussion it was made in (protocol 4). */
    public static boolean select(ServerPlayer player, UUID sessionId, long revision, int absoluteIndex,
                                 UUID candidateVillagerId) {
        return submit(player, sessionId, revision, absoluteIndex, candidateVillagerId).ok();
    }

    /**
     * Validates and, if it survives, executes one numbered reply, naming what happened.
     *
     * <p>Every refusal carries its own outcome to the client, and the success signal is sent once
     * execution has actually succeeded — not from a {@code finally} that fired after a thrown
     * action, and not while ignoring the {@code false} the reflective call came back with.
     *
     * <p>The whole submission runs against one captured bundle. Validating the offer's generation,
     * resolving the villager, checking the catalog's age gate and then executing the answer are half
     * a dozen content reads; a reload committing between any two of them would mean the reply was
     * judged against one body of content and executed against another.
     */
    public static ChoiceOutcome submit(ServerPlayer player, long revision, int absoluteIndex,
                                       UUID candidateVillagerId) {
        return submit(player, null, revision, absoluteIndex, candidateVillagerId);
    }

    /**
     * As above, for a submission that named its discussion.
     *
     * <p>{@code sessionId} may be null, and null is not a refusal: MCA's own dialogue packet and
     * chat mode's ambient exchanges carry no handle and are judged exactly as they were before
     * handles existed. What a <em>wrong</em> session id buys is a refusal that leaves the live
     * conversation alone — see {@link HandleAuthority}.
     */
    public static ChoiceOutcome submit(ServerPlayer player, UUID sessionId, long revision, int absoluteIndex,
                                       UUID candidateVillagerId) {
        // One turn: whatever offer the answer's actions mint is sent when they have all run, naming
        // the last line they delivered — MCA sends a page's prompt after its answer list.
        try (ContentOperation ignored = ContentOperation.open();
             OfferDispatch.Turn turn = OfferDispatch.openTurn()) {
            return submitPinned(player, sessionId, revision, absoluteIndex, candidateVillagerId);
        }
    }

    private static ChoiceOutcome submitPinned(ServerPlayer player, UUID sessionId, long revision,
                                              int absoluteIndex, UUID candidateVillagerId) {
        if (player == null || player.hasDisconnected() || !player.isAlive() || player.isSpectator()) {
            // There is nobody left to explain anything to.
            return ChoiceOutcome.SPEAKER_UNAVAILABLE;
        }
        if (!McaBridge.isAvailable()) {
            return reject(player, revision, ChoiceOutcome.FEATURE_DISABLED);
        }
        // Before anything is resolved: is this even the conversation the player is in? A click from
        // a closed window carries a perfectly plausible revision, and answering it against whoever
        // they are talking to now is how one villager's reply ended up executing on another.
        if (HandleAuthority.judgeFor(player.getUUID(), sessionId, candidateVillagerId).stale()) {
            return reject(player, new ConversationRef(sessionId, candidateVillagerId), revision,
                    ChoiceOutcome.OBSOLETE_HANDLE);
        }
        long now = player.level().getGameTime();
        ConversationSession session = ConversationSessions.raw(player.getUUID()).orElse(null);
        ConversationSession.ChoiceOffer offer = session == null ? null : session.currentOffer().orElse(null);
        if (offer == null || offer.consumed() || offer.revision() != revision
                || absoluteIndex < 0 || absoluteIndex >= offer.answerIds().size()) {
            return reject(player, revision, ChoiceOutcome.INVALID_SUBMISSION);
        }
        if (offerTimedOut(offer, now, timeoutTicks())) {
            return reject(player, revision, ChoiceOutcome.TIMED_OUT);
        }
        if (offer.generation() != ContentGeneration.current()) {
            // The numbered card the player is answering was minted from content a reload has since
            // replaced. Claim the offer so a second reply is refused too, close the topic safely,
            // and execute nothing.
            session.consumeOffer(revision, absoluteIndex);
            session.clearOffer();
            ConversationSessions.endTopic(player.getUUID(), now, CloseReason.CONTENT_RELOADED);
            return reject(player, revision, ChoiceOutcome.CONTENT_RELOADED);
        }

        Resolution resolution = resolveVillager(player, offer, candidateVillagerId);
        if (!resolution.ok()) {
            return reject(player, revision, resolution.outcome());
        }
        Entity villager = resolution.villager();

        // The last word on authored Townstead content: whatever button, link or packet carried this
        // selection, a Persona's interaction is not Conversations' to drive.
        if (!dev.otectus.mcaconversations.compat.TownsteadStoryPolicy.genericAllowed(villager, player)) {
            return reject(player, revision, ChoiceOutcome.REQUIREMENTS_CHANGED);
        }

        if (offer.frontend() == ConversationSession.Frontend.CHAT
                && !ChatModeDispatcher.canSelectOfferedChoice(villager, player, now)) {
            return reject(player, revision, ChoiceOutcome.SPEAKER_UNAVAILABLE);
        }

        String question = offer.questionId();
        String answer = offer.answerIds().get(absoluteIndex);
        if (!McaCompat.checkConstraints(villager, player, question, answer)
                // The same age allow-list the GUI answer list and the direct packet enforce; a
                // numbered reply must not be a way around it.
                || !TopicGate.allows(question, answer, villager, player)) {
            return reject(player, revision, ChoiceOutcome.REQUIREMENTS_CHANGED);
        }
        // Claim the offer before anything runs: exactly one attempt per offer, whatever the attempt
        // then does.
        if (session.consumeOffer(revision, absoluteIndex).isEmpty()) {
            return reject(player, revision, ChoiceOutcome.INVALID_SUBMISSION);
        }

        session.setVillagerId(villager.getUUID());
        session.setFrontend(offer.frontend());
        session.touch(now);
        ChoiceOutcome outcome;
        boolean suppressedClose = false;
        try {
            if (offer.frontend() == ConversationSession.Frontend.CHAT) {
                outcome = ChatModeDispatcher.selectOfferedChoice(villager, player, question, answer, now);
            } else {
                dev.otectus.mcaconversations.scene.ConversationPlanner
                        .onAnswerSubmitted(villager, player, question, answer);
                try (NativeGuiIntegration.GuiStayScope stay = McaConversationsConfig.keepDialogueGuiOpen()
                        ? NativeGuiIntegration.openStayScope(player, villager.getUUID(),
                                !ConversationGuard.isOurQuestion(question))
                        : NativeGuiIntegration.GuiStayScope.NOOP;
                        ConversationOutcomes.Submission submission = ConversationOutcomes.begin(villager, player,
                                question, answer, ConversationSession.Frontend.GUI)) {
                    boolean ran = McaCompat.selectAnswer(villager, player, question, answer);
                    suppressedClose = stay.suppressedClose();
                    submission.succeeded(ran);
                    outcome = ran ? ChoiceOutcome.CONSUMED : ChoiceOutcome.EXECUTION_FAILED;
                }
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.error("numbered response execution failed for {}/{}", question, answer, t);
            outcome = ChoiceOutcome.EXECUTION_FAILED;
        }
        if (outcome.ok()) {
            try {
                boolean credited = false;
                if (MeaningfulExchange.counts(question, answer)) {
                    Relationships.creditContact(villager, player);
                    credited = true;
                } else {
                    boolean chatRedirectsToHub = McaConversationsConfig.hubEntryMode().replacesMcaChat()
                            && dev.otectus.mcaconversations.compat.TownsteadStoryPolicy.genericAllowed(villager, player);
                    if (MeaningfulExchange.countsNativeReply(question, answer, chatRedirectsToHub)) {
                        Relationships.creditNativeSpokenExchange(villager, player, question, answer, chatRedirectsToHub);
                        credited = true;
                    }
                }
                if (credited) {
                    dev.otectus.mcaconversations.social.journal.OrganicSocialDirector
                            .onSpokenExchange(villager, player, question, answer);
                }
            } catch (Throwable creditErr) {
                McaConversations.LOGGER.warn("post-selection contact credit failed for {}/{}: {}",
                        question, answer, creditErr.toString());
            }
            try {
                if (suppressedClose) {
                    NativeGuiIntegration.reopenMainIfStillTerminal(player, villager, question, revision);
                }
                reofferAfterTerminal(player, villager, question, revision, now);
            } catch (Throwable reopenErr) {
                McaConversations.LOGGER.warn("post-selection reopen failed for {}/{}: {}",
                        question, answer, reopenErr.toString());
            }
            ConversationsNetwork.clearOffer(player, revision, ChoiceClearS2C.Reason.CONSUMED);
            return outcome;
        }
        return failed(player, revision, question, answer, outcome);
    }

    /** Preserves MCA's menu after a successful say-only reply; never overwrites a successor. */
    public static void reofferAfterTerminal(ServerPlayer player, Entity villager, String question,
                                            long revisionBefore, long now) {
        if (player == null || player.hasDisconnected() || villager == null || !villager.isAlive()) {
            return;
        }
        try {
            ConversationSession.ChoiceOffer current = ConversationSessions.raw(player.getUUID())
                    .flatMap(ConversationSession::currentOffer)
                    .orElse(null);
            if (current == null || current.revision() != revisionBefore) {
                return;
            }
            if (current.frontend() == ConversationSession.Frontend.CHAT) {
                if (!villager.getUUID().equals(current.villagerId())) {
                    return;
                }
            } else if (McaCompat.isInteractingWith(villager)
                    .filter(player.getUUID()::equals)
                    .isEmpty()) {
                return;
            }
            // The terminal line the client is already showing is the line this re-offer belongs to;
            // inside a turn the dispatch names it, outside one the offer makes no claim.
            ConversationSessions.reofferConsumed(player.getUUID(), question, revisionBefore, now)
                    .filter(offer -> !offer.answerIds().isEmpty()
                            && offer.answerIds().size() <= ChoiceOfferS2C.MAX_CHOICES)
                    .ifPresent(offer -> OfferDispatch.offer(player, ConversationsNetwork.refFor(player), offer));
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("re-offer after terminal reply failed for {}", question, t);
        }
    }

    /**
     * A reply that did not go through, reported without pretending it did.
     *
     * <p>A partially completed action may already have scheduled the next card. That successor was
     * minted by an attempt that then failed, so it is not an offer the player may answer: it is
     * cleared along with the one they did answer. Nothing is retried and nothing is rolled back —
     * only the ending is honest.
     */
    private static ChoiceOutcome failed(ServerPlayer player, long revision, String question,
                                        String answer, ChoiceOutcome outcome) {
        ConversationsNetwork.clearOffer(player, revision, outcome.wireReason());
        long successor = ConversationSessions.raw(player.getUUID())
                .flatMap(ConversationSession::currentOffer)
                .map(ConversationSession.ChoiceOffer::revision)
                .filter(next -> next != revision)
                .orElse(-1L);
        if (successor >= 0) {
            ConversationsNetwork.clearOffer(player, successor, outcome.wireReason());
        }
        outcome.closeReason().ifPresent(reason -> ConversationSessions.close(player.getUUID(), reason));
        McaConversations.LOGGER.warn("numbered response {}/{} ended as {}", question, answer, outcome);
        return outcome;
    }

    /** The villager an offer may be answered against, or the reason it may not be. */
    private record Resolution(Entity villager, ChoiceOutcome outcome) {
        static Resolution refused(ChoiceOutcome outcome) {
            return new Resolution(null, outcome);
        }

        boolean ok() {
            return villager != null && outcome.ok();
        }
    }

    private static Resolution resolveVillager(ServerPlayer player, ConversationSession.ChoiceOffer offer,
                                              UUID candidateVillagerId) {
        if (offer.frontend() == ConversationSession.Frontend.CHAT) {
            UUID authoritative = offer.villagerId();
            if (authoritative == null || candidateVillagerId != null
                    && !authoritative.equals(candidateVillagerId)) {
                return Resolution.refused(ChoiceOutcome.OWNERSHIP_MISMATCH);
            }
            Entity villager = player.serverLevel().getEntity(authoritative);
            double radius = McaConversationsConfig.chatModeAddressedRadius();
            return alive(villager)
                    ? (player.distanceToSqr(villager) <= radius * radius
                            ? new Resolution(villager, ChoiceOutcome.CONSUMED)
                            : Resolution.refused(ChoiceOutcome.OUT_OF_RANGE))
                    : Resolution.refused(ChoiceOutcome.SPEAKER_UNAVAILABLE);
        }
        if (candidateVillagerId == null) {
            return Resolution.refused(ChoiceOutcome.OWNERSHIP_MISMATCH);
        }
        Entity villager = player.serverLevel().getEntity(candidateVillagerId);
        if (!alive(villager)) {
            return Resolution.refused(ChoiceOutcome.SPEAKER_UNAVAILABLE);
        }
        if (offer.villagerId() != null && !offer.villagerId().equals(villager.getUUID())) {
            return Resolution.refused(ChoiceOutcome.OWNERSHIP_MISMATCH);
        }
        // Same policy the chat frontend refuses by, so a click and a typed number are rejected for
        // the same stated reason; only the radius is this frontend's own.
        ConversationDistancePolicy policy = distancePolicy();
        ChoiceOutcome engagement = ChoiceOutcome.of(
                EngagementPolicy.evaluate(player, villager, policy.continueDistanceSqr()));
        if (!engagement.ok()) {
            if (engagement == ChoiceOutcome.OUT_OF_RANGE) {
                closeIfBeyondImmediate(player, villager, policy);
            }
            return Resolution.refused(engagement);
        }
        return McaCompat.isInteractingWith(villager)
                .filter(player.getUUID()::equals)
                .map(ignored -> new Resolution(villager, ChoiceOutcome.CONSUMED))
                .orElseGet(() -> Resolution.refused(ChoiceOutcome.OWNERSHIP_MISMATCH));
    }

    private static boolean alive(Entity villager) {
        return villager != null && villager.isAlive() && !villager.isRemoved()
                && McaCompat.isMcaVillager(villager)
                && dev.otectus.mcaconversations.compat.Townstead.canTalk(villager);
    }

    /**
     * A chat offer ages out with the session: nothing on screen keeps it alive, and a numbered reply
     * typed minutes later must not fire. A GUI offer is valid for exactly as long as MCA keeps its
     * screen open on that villager, which {@link #resolveVillager} already checks, so time alone
     * never expires it. Timing it out here used to reject the first click after a minute of reading
     * and hand the screen back to MCA's own answer list.
     */
    static boolean offerTimedOut(ConversationSession.ChoiceOffer offer, long now, int timeoutTicks) {
        return offer.frontend() == ConversationSession.Frontend.CHAT
                && now - offer.createdGameTime() > timeoutTicks;
    }

    /**
     * Tells the client this reply was refused, and why. Refusing a reply is not an ending: an
     * obsolete or duplicated packet must never tear down the session the player is still using.
     */
    public static ChoiceOutcome reject(ServerPlayer player, long revision, ChoiceOutcome outcome) {
        return reject(player, ConversationsNetwork.refFor(player), revision, outcome);
    }

    /**
     * As above, addressed to a named discussion rather than to the live one.
     *
     * <p>A refusal for a straggler is sent back under the straggler's own handle, so the client
     * retires the card that produced it and not the one in front of the player. Nothing about the
     * live conversation is touched — no topic-return authorization is granted for a discussion that
     * is not the live one, which is why that grant is conditioned on the outcome below.
     */
    public static ChoiceOutcome reject(ServerPlayer player, ConversationRef handle, long revision,
                                       ChoiceOutcome outcome) {
        if (outcome == ChoiceOutcome.CONTENT_RELOADED || outcome == ChoiceOutcome.REQUIREMENTS_CHANGED
                || outcome == ChoiceOutcome.INVALID_SUBMISSION || outcome == ChoiceOutcome.TIMED_OUT) {
            ConversationSessions.raw(player.getUUID()).ifPresent(session -> session.allowTopicReturn(revision));
        }
        ConversationsNetwork.clearOffer(player, handle, revision, outcome.wireReason());
        McaConversations.LOGGER.debug("refused numbered response revision {} from {}: {} ({})",
                revision, player.getGameProfile().getName(), outcome, handle);
        return outcome;
    }

    /** Opens a newly filtered menu after a refusal, without executing any answer from the old offer. */
    public static void returnToTopics(ServerPlayer player, long revision, UUID villagerId) {
        returnToTopics(player, null, revision, villagerId);
    }

    /** As above for a request that named its discussion; one from a retired discussion is refused. */
    public static void returnToTopics(ServerPlayer player, UUID sessionId, long revision, UUID villagerId) {
        if (player == null || player.hasDisconnected() || !player.isAlive() || player.isSpectator()) {
            return;
        }
        if (HandleAuthority.judgeFor(player.getUUID(), sessionId, villagerId).stale()) {
            reject(player, new ConversationRef(sessionId, villagerId), revision,
                    ChoiceOutcome.OBSOLETE_HANDLE);
            return;
        }
        try (ContentOperation ignored = ContentOperation.open();
             OfferDispatch.Turn turn = OfferDispatch.openTurn()) {
            ConversationSession session = ConversationSessions.raw(player.getUUID()).orElse(null);
            if (session == null
                    || (session.villagerId() != null && villagerId != null && !session.villagerId().equals(villagerId))
                    || !session.claimTopicReturn(revision)) {
                return;
            }
            Entity villager = villagerId == null ? null : player.serverLevel().getEntity(villagerId);
            if (villager != null && !dev.otectus.mcaconversations.compat.TownsteadStoryPolicy.genericAllowed(villager, player)) {
                reject(player, revision, ChoiceOutcome.SPEAKER_UNAVAILABLE);
                return;
            }
            ConversationDistancePolicy policy = distancePolicy();
            ChoiceOutcome outcome = ChoiceOutcome.of(
                    EngagementPolicy.evaluate(player, villager, policy.continueDistanceSqr()));
            if (outcome == ChoiceOutcome.OUT_OF_RANGE) {
                // A topic return is an effect like any other: refused from the grace band, and past
                // the hard limit the discussion it would have returned to no longer exists.
                closeIfBeyondImmediate(player, villager, policy);
            }
            if (outcome.ok() && (!alive(villager) || McaCompat.isInteractingWith(villager)
                    .filter(player.getUUID()::equals).isEmpty())) {
                outcome = ChoiceOutcome.SPEAKER_UNAVAILABLE;
            }
            if (!outcome.ok()) {
                reject(player, revision, outcome);
                return;
            }
            session.setVillagerId(villagerId);
            ConversationSessions.endTopic(player.getUUID(), player.level().getGameTime(), CloseReason.COMPLETED);
            String question = McaConversationsConfig.hubEntryMode() == dev.otectus.mcaconversations.HubEntryMode.HIDDEN
                    ? "main" : "conversations";
            if (!dev.otectus.mcaconversations.compat.mca.McaHandles.sendDialogueMenu(villager, player, question)) {
                failed(player, revision, question, "<return>", ChoiceOutcome.EXECUTION_FAILED);
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.warn("topic return failed", t);
            failed(player, revision, "<return>", "<return>", ChoiceOutcome.EXECUTION_FAILED);
        }
    }

    /** Refuses whatever offer this player currently has open, for callers that never saw a revision. */
    public static ChoiceOutcome rejectCurrent(ServerPlayer player, ChoiceOutcome outcome) {
        long revision = ConversationSessions.raw(player.getUUID())
                .flatMap(ConversationSession::currentOffer)
                .map(ConversationSession.ChoiceOffer::revision)
                .orElse(-1L);
        return revision < 0 ? outcome : reject(player, revision, outcome);
    }

    private static int timeoutTicks() {
        try {
            return McaConversationsConfig.conversationSessionTimeoutTicks();
        } catch (Throwable ignored) {
            return 1200;
        }
    }
}
