package dev.otectus.mcaconversations.chat;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.chat.Addressing.Address;
import dev.otectus.mcaconversations.chat.ChatModeSession.Session;
import dev.otectus.mcaconversations.chat.IntentMatcher.Decision;
import dev.otectus.mcaconversations.chat.IntentMatcher.Scored;
import dev.otectus.mcaconversations.chat.Normalizer.NormalizedMessage;
import dev.otectus.mcaconversations.chat.VillagerFinder.VillagerCandidate;
import dev.otectus.mcaconversations.compat.McaBridge;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.conversation.ContentOperation;
import dev.otectus.mcaconversations.conversation.ChoiceSelectionService;
import dev.otectus.mcaconversations.conversation.ConversationSession;
import dev.otectus.mcaconversations.conversation.ConversationSessions;
import dev.otectus.mcaconversations.conversation.EngagementPolicy;
import dev.otectus.mcaconversations.disposition.DispositionApply;
import dev.otectus.mcaconversations.disposition.DispositionAxis;
import dev.otectus.mcaconversations.disposition.Dispositions;
import dev.otectus.mcaconversations.gift.ConversationsCapabilities;
import dev.otectus.mcaconversations.state.ConversationState;
import dev.otectus.mcaconversations.state.StateTracker;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.ServerChatEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Orchestrates the chat-mode pipeline (spec §3). The only class that sees {@link ServerChatEvent} data.
 *
 * <p><b>Threading:</b> {@code ServerChatEvent} fires on a background thread (Forge 1.20.1 wraps chat
 * decoration in {@code CompletableFuture.supplyAsync}). The subscriber therefore captures only the
 * plain {@code (player, raw text)} and hops to the main thread via {@code server.execute} before any
 * entity access. All matching, session mutation, {@code selectAnswer}, and delivery run on the server
 * thread from {@link #handle} onward.
 *
 * <p>Phase 1 wires the plumbing and the {@code /conversations chat debug-ask} milestone driver; the NLU
 * matching that turns free text into a {@code (question, answer)} binding arrives in Phase 2, in
 * {@link #handle}.
 */
public final class ChatModeDispatcher {

    /** Tension bump applied when a villager is insulted in chat (within {@link DispositionApply#MAX_DELTA}). */
    private static final int INSULT_TENSION = 6;

    /** Stems of the two time-of-day greetings that count as a bare greeting on their own. */
    private static final String MORNING_STEM = Normalizer.stemToken("morning");
    private static final String EVENING_STEM = Normalizer.stemToken("evening");

    private ChatModeDispatcher() {
    }

    /**
     * EXPERIMENTAL radius-local chat (Phase 4, {@code chatModeLocalChat}, default off): cancels the
     * sender's global chat message and re-sends it as an <b>unsigned system message</b> to players
     * within {@code chatModeAddressedRadius} only, then runs the normal matching pipeline on the same
     * main-thread hop. Returns true iff the event was consumed (the caller must not also route it
     * through {@link #onChat}).
     *
     * <p><b>Signed-chat trade-off (why this is opt-in):</b> a canceled message never reaches vanilla
     * broadcast, so recipients lose the 1.19+ signed-message chain (chat reporting) for these lines.
     * The event is only canceled after the rebroadcast task is accepted — a failed submission falls
     * back to untouched vanilla chat rather than eating the message.
     */
    public static boolean interceptLocalChat(ServerChatEvent event) {
        if (!McaConversationsConfig.COMMON.chatModeLocalChat.get()) {
            return false;
        }
        ServerPlayer player = event.getPlayer();
        if (player == null || !isOptedIn(player)) {
            return false;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        // The local-chat owner takes getRawText(): it cancels the event and renders the line itself,
        // so it presents what the player typed rather than another mod's decoration of it.
        AcceptedChat accepted = AcceptedChat.of(player, event.getRawText(),
                server.overworld().getGameTime());
        try {
            hop(server, () -> {
                rebroadcastLocal(player, accepted.text());
                handle(player, accepted.text());
            }, "chat-mode local-chat delivery failed");
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("local-chat thread hop failed; leaving vanilla chat untouched", t);
            return false;
        }
        event.setCanceled(true);
        return true;
    }

    /** Vanilla-style {@code <name> text} line to the sender + players within the addressed radius. */
    private static void rebroadcastLocal(ServerPlayer sender, String raw) {
        if (sender.hasDisconnected()) {
            return;
        }
        // A canceled chat event never reaches vanilla's broadcast OR its log — keep the server's
        // chat record (moderation history) intact.
        McaConversations.LOGGER.info("[local-chat] <{}> {}", sender.getGameProfile().getName(), raw);
        double radius = McaConversationsConfig.chatModeAddressedRadius();
        double r2 = radius * radius;
        Component line = Component.literal("<").append(sender.getDisplayName())
                .append(Component.literal("> " + raw));
        sender.sendSystemMessage(line);
        for (ServerPlayer other : sender.serverLevel().players()) {
            if (other != sender && !other.hasDisconnected() && other.distanceToSqr(sender) <= r2) {
                other.sendSystemMessage(line);
            }
        }
    }

    /**
     * Background-thread entry point: capture plain data and hop to the server thread.
     *
     * <p>Deliberately <em>not</em> where the bundle is captured. This runs off the server thread, and
     * background work must have no ambient bundle — the operation begins where the work does, inside
     * the hop.
     */
    public static void onChat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        if (player == null) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        // Prefer raw text so proximity-chat mods that decorate event.getMessage() with distance/channel
        // prefixes do not mask addressing or intent keywords; fall back to the Component text when blank.
        String raw = event.getRawText();
        String text = (raw != null && !raw.isBlank()) ? raw : event.getMessage().getString();
        AcceptedChat accepted = AcceptedChat.of(player, text,
                server.overworld().getGameTime());
        try {
            hop(server, () -> handle(player, accepted.text()), "chat-mode handler failed; ignoring message");
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("chat-mode thread hop failed; ignoring message", t);
        }
    }

    /**
     * Submits one chat message's work to the server thread. Both entry points go through here, so their
     * content pinning cannot drift apart again: until 1.8.0 local chat opened its pin around this
     * submission, on the network thread, and the scheduled pipeline ran with no pin at all. Throws if
     * the submission itself is refused, which {@link #interceptLocalChat} relies on to leave vanilla chat
     * untouched.
     */
    private static void hop(MinecraftServer server, Runnable work, String failure) {
        server.execute(() -> pinnedHop(work, failure));
    }

    /**
     * The server-thread body of a chat hop: one captured bundle around the whole pipeline. Target,
     * address, normalize, match, gate-preview and drive all read content, and a reload landing between
     * two of them would answer one message out of two different catalogs. The pin is opened here, on the
     * thread the work runs on, because {@link ContentOperation} is thread-confined and not inheritable.
     * A failing step is contained and logged under {@code failure}. Package-private for
     * {@code ChatModeDispatcherHopTest}.
     */
    static void pinnedHop(Runnable work, String failure) {
        try (ContentOperation ignored = ContentOperation.open()) {
            work.run();
        } catch (Throwable t) {
            McaConversations.LOGGER.warn(failure, t);
        }
    }

    /**
     * Server-thread pipeline (§3): target → address → normalize → match → gate-preview → drive. Every
     * step fails safe; a villager either answers in chat via the redirect scope, deflects in character,
     * or stays silent. Never throws to the caller.
     */
    static void handle(ServerPlayer player, String raw) {
        if (player.hasDisconnected() || !player.isAlive() || player.isSpectator()) {
            return;
        }
        if (!McaBridge.isAvailable() || !McaConversationsConfig.COMMON.enableChatMode.get()) {
            return;
        }
        if (raw == null) {
            return;
        }
        String rawMessage = raw.strip();
        if (rawMessage.isEmpty() || rawMessage.startsWith("/")) {
            return;
        }
        if (!isOptedIn(player)) {
            return;
        }

        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        long now = server.overworld().getGameTime();

        // Anti-spam floor: at most one processed message per cooldown window (drop extras silently).
        Session existing = ChatModeSession.peek(player.getUUID());
        int cooldown = McaConversationsConfig.COMMON.chatModeCooldownTicks.get();
        if (existing != null && cooldown > 0 && now - existing.lastProcessedGameTime < cooldown
                && existing.lastProcessedGameTime != 0) {
            return;
        }

        // A message addressed to another player by name is theirs, not a villager's, no matter which
        // villager happens to be sticky or in the look cone. Checked before targeting so it costs no
        // miss and leaves the session intact.
        if (isPlayerDirected(player, rawMessage)) {
            return;
        }

        // Targeting (tiers 1–4): gather within the larger addressed radius, let Addressing resolve.
        double addressedRadius = McaConversationsConfig.chatModeAddressedRadius();
        List<VillagerCandidate> candidates = VillagerFinder.candidates(player, addressedRadius);
        if (candidates.isEmpty()) {
            dev.otectus.mcaconversations.compat.supernatural.native_dialogue.NativeNpcDialogueService
                    .tryHandleChat(player, rawMessage);
            return;
        }
        List<String> names = new ArrayList<>(candidates.size());
        List<Double> lookDots = new ArrayList<>(candidates.size());
        for (VillagerCandidate c : candidates) {
            names.add(c.name());
            lookDots.add(c.lookDot());
        }
        int stickyIndex = stickyIndex(existing, candidates, now);
        if (existing != null && stickyIndex < 0) {
            ConversationSessions.raw(player.getUUID()).flatMap(ConversationSession::currentOffer)
                    .filter(offer -> offer.frontend() == ConversationSession.Frontend.CHAT)
                    .ifPresent(offer -> existing.clearQuestion());
        }
        double lookConeCos = lookConeCos(McaConversationsConfig.COMMON.chatModeLookConeDegrees.get());
        Address address = Addressing.resolve(rawMessage, names, lookDots, stickyIndex, lookConeCos,
                reservedNameWords());
        if (address.targetIndex() < 0) {
            return;
        }
        VillagerCandidate target = candidates.get(address.targetIndex());
        boolean directed = address.directed();

        // A tier-3/4 (look-at / ambient) target must be within the tighter ambient radius to overhear;
        // tier-1 (named) and tier-2 (sticky) reach across the full addressed radius.
        double ambientRadius = McaConversationsConfig.chatModeRadius();
        boolean reachesAcross = address.named() || address.targetIndex() == stickyIndex;
        if (!reachesAcross && target.distSqr() > ambientRadius * ambientRadius) {
            return;
        }

        // Respect an active "stop talking" mute for this villager↔player pairing (spec §11).
        if (existing != null && directed && existing.isMuted(target.entity().getUUID(), now)) {
            return;
        }

        // Ambient (tier 4): any nearby villager the message applies to may answer (spec §12);
        // muted pairings are filtered per candidate inside.
        if (!directed) {
            markProcessed(player, now);
            handleAmbient(player, address.message(), candidates, ambientRadius, now);
            return;
        }

        // --- Directed (tiers 1–3): exactly one villager answers ---

        // Busy guard: don't drive the engine while the villager is in another player's GUI interaction.
        Optional<UUID> interacting = McaCompat.isInteractingWith(target.entity());
        if (interacting.isPresent() && !interacting.get().equals(player.getUUID())) {
            markProcessed(player, now);
            deflect(target, player, "busy");
            return;
        }

        markProcessed(player, now);

        // A baby cannot hold a conversation; it babbles back and the exchange ends there. Placed
        // after the busy gate so a baby another player is interacting with still reports "busy".
        if (McaCompat.isBaby(target.entity())) {
            deflect(target, player, "babble");
            attend(target, player, now);
            return;
        }

        // Expire stale chat offers before either numbers or natural-language replies read them.
        ConversationSessions.peek(player.getUUID(), now);
        IntentIndex index = ChatIntentLoader.active();
        String currentQuestion = contextFor(existing, target);
        List<String> offered = currentQuestion == null
                ? List.of() : ChatModeSession.currentAnswers(player.getUUID());

        // A live decision may be answered by its number. The villager listed the choices with its
        // last line, so "2" is as much a way of naming a stance as typing the words would be, and it
        // drives the identical selectAnswer call the GUI button drives.
        if (!offered.isEmpty()) {
            java.util.OptionalInt choice = QuickReplies.parse(address.message(), offered.size());
            if (choice.isPresent()) {
                java.util.Optional<String> picked = QuickReplies.answerFor(offered, choice.getAsInt());
                if (picked.isPresent()
                        && McaCompat.checkConstraints(target.entity(), player, currentQuestion, picked.get())) {
                    ConversationSession.ChoiceOffer offer = ConversationSessions.raw(player.getUUID())
                            .flatMap(ConversationSession::currentOffer).orElse(null);
                    if (offer != null && ConversationSessions.consumeOffer(player.getUUID(),
                            offer.revision(), choice.getAsInt() - 1, now).isPresent()) {
                        drive(target, player, currentQuestion, picked.get(), now);
                        return;
                    }
                }
            }
        }

        // 2.1.0: directed natural governance questions & explicit numbered governance selections
        // (strictly private; never ambient; bare "yes"/"sim" never commits).
        if (offered.isEmpty()
                && DynamicAudienceChatRouter.tryHandleDirected(player, target.entity(), address.message(), now)) {
            attend(target, player, now);
            return;
        }

        // A dynamic hub entry is an exact offer the villager has just made, so it is matched ahead
        // of the general corpus: a phrase the player was shown a moment ago should not have to win a
        // scoring contest against every topic in the pack (spec §14.2).
        // 1.8.3: a villager whose attention signal this player can see is asked "what's on your mind?" —
        // the answer is the conversation that signal advertises, re-validated, never a reroll into
        // something unrelated. A signal that went stale since it was shown falls through to the hub.
        if (offered.isEmpty() && dev.otectus.mcaconversations.hub.HubLabels.asksForAttention(address.message())) {
            dev.otectus.mcaconversations.attention.AttentionService.evaluateOnDemand(player, target.entity());
            if (dev.otectus.mcaconversations.attention.AttentionService
                    .currentOffer(player.getUUID(), target.entity().getUUID()).isPresent()) {
                java.util.Optional<dev.otectus.mcaconversations.conversation.TopicEntry> advertised =
                        dev.otectus.mcaconversations.attention.AttentionService.resolveForOpening(target.entity(), player);
                if (advertised.isPresent() && McaCompat.checkConstraints(target.entity(), player,
                        advertised.get().entryQuestion(), advertised.get().entryAnswer())) {
                    drive(target, player, advertised.get().entryQuestion(), advertised.get().entryAnswer(), now);
                    return;
                }
            }
        }
        if (offered.isEmpty()) {
            dev.otectus.mcaconversations.hub.HubPlan hub =
                    dev.otectus.mcaconversations.hub.DynamicHub.open(target.entity(), player, gameDay(player));
            java.util.Optional<dev.otectus.mcaconversations.hub.HubSlot> picked =
                    dev.otectus.mcaconversations.hub.HubLabels.resolve(hub, address.message());
            if (picked.isEmpty() && dev.otectus.mcaconversations.hub.HubLabels.asksForAttention(address.message())) {
                picked = dev.otectus.mcaconversations.hub.DynamicHub
                        .resolveAttentionFollowUp(hub, target.entity(), player, gameDay(player));
            }
            if (picked.isPresent() && driveHubSlot(target, player, picked.get(), now)) {
                return;
            }
        }

        NormalizedMessage normalized = Normalizer.normalize(address.message(), index.synonyms(), player.getLanguage());
        if (normalized.contentStems.isEmpty() && normalized.tokens.isEmpty()) {
            // "Hey Anna" strips to nothing, but the greeting itself is the message — answer it.
            if (address.named() && address.greeting()) {
                routeSystem(target, player, "greet", now);
                return;
            }
            // A bare name ("Nataliya?") is a call, not a question: acknowledge, turn, and wait.
            if (address.named()) {
                ChatDelivery.villagerSays(target.entity(), player,
                        voiced(target.entity(), player, "chatmode.attentive"),
                        UtteranceAudience.ofStaticLine("chatmode.attentive"));
                ChatModeSession.recordExchange(player.getUUID(), target.entity().getUUID(), now);
                dev.otectus.mcaconversations.compat.TownsteadDialogueTracking.open(player, target.entity());
                attend(target, player, now);
            }
            return;
        }

        // Small-utterance greeting short-circuit (§6.6): a short "hi"/"hello" is a guaranteed greet,
        // kept away from the topic-threshold math (hello canonicalizes hi/hiya/yo/howdy/greetings).
        if (isSmallGreeting(normalized)) {
            routeSystem(target, player, "greet", now);
            return;
        }

        // While a decision is open, score the choices on the table (plus the ways out) rather than
        // every topic in the pack: a weak global match must never masquerade as an answer (§7.3).
        List<Scored> ranked = IntentMatcher.rank(index, normalized, currentQuestion, offered);
        List<Scored> eligible = new ArrayList<>();
        for (Scored s : ranked) {
            if (GatePreview.eligible(target.entity(), player, s)) {
                eligible.add(s);
            }
        }

        double minScore = McaConversationsConfig.COMMON.chatModeMinScore.get();
        double ambientMinScore = McaConversationsConfig.COMMON.chatModeAmbientMinScore.get();
        Decision decision = IntentMatcher.decide(eligible, true, minScore, ambientMinScore);

        switch (decision.outcome()) {
            case MATCH -> fulfil(target, player, decision.chosen(), now);
            case AMBIGUOUS -> clarify(target, player, decision.chosen(), decision.alternative(), now);
            case NONE -> {
                // A toddler that understood the topic but is gated out of it says so in its own
                // words rather than falling through to the adult confusion ladder.
                if (gatedTopicMiss(ranked, eligible, minScore)
                        && "toddler".equals(McaCompat.getAgeGroup(target.entity()).orElse(""))) {
                    deflect(target, player, "kidtopic");
                    attend(target, player, now);
                    return;
                }
                // Confusion is only in-character when the message was plausibly aimed at the villager:
                // an explicit name, or an engagement cue (question form / second person — spec §5 tier 2).
                // A sticky/look-at capture of ordinary player-to-player chat stays silent, costs no miss,
                // and keeps the session so the player can re-engage.
                if (address.named() || looksEngaged(normalized)) {
                    graduatedConfusion(target, player, now);
                }
            }
        }
    }

    /**
     * Pure engagement cue (spec §5 tier 2): the message reads as talking <em>to</em> someone — it is a
     * question ({@code ?} or a leading question word) or uses second person ({@code you}/{@code your}).
     */
    static boolean looksEngaged(NormalizedMessage msg) {
        return msg.interrogative || msg.contentStems.contains("you") || msg.contentStems.contains("your")
                || msg.contentStems.contains("voce") || msg.contentStems.contains("seu")
                || msg.contentStems.contains("sua");
    }

    /**
     * Ambient broadcast (spec §12): each in-range, un-busy, off-cooldown villager scores the message
     * against its <em>own</em> eligible intents; the top {@code chatModeMaxResponders} answer, staggered,
     * and only the first becomes the sticky target. Player-to-player conversation is left alone.
     */
    private static void handleAmbient(ServerPlayer player, String message, List<VillagerCandidate> candidates,
                                      double ambientRadius, long now) {
        IntentIndex index = ChatIntentLoader.active();
        NormalizedMessage normalized = Normalizer.normalize(message, index.synonyms(), player.getLanguage());
        if (normalized.contentStems.isEmpty() && normalized.tokens.isEmpty()) {
            return;
        }
        // "hello" called into a crowd should get ONE villager waving back, not the whole square
        // scoring it as a topic. Ambient greetings route to a single hail instead.
        if (isSmallGreeting(normalized)) {
            ambientHail(player, candidates, ambientRadius, now);
            return;
        }

        double minScore = McaConversationsConfig.COMMON.chatModeMinScore.get();
        double ambientMinScore = McaConversationsConfig.COMMON.chatModeAmbientMinScore.get();
        int cooldown = McaConversationsConfig.COMMON.chatModeCooldownTicks.get();
        double r2 = ambientRadius * ambientRadius;

        // The ranking depends only on (message, index, no-context) — identical for every candidate.
        // Only GatePreview eligibility differs per villager, so rank once and filter per candidate.
        List<Scored> ranked = IntentMatcher.rank(index, normalized, null);

        Session session = ChatModeSession.peek(player.getUUID());
        List<AmbientSelection.Responder> pool = new ArrayList<>();
        Scored[] chosenByCandidate = new Scored[candidates.size()];
        for (int i = 0; i < candidates.size(); i++) {
            VillagerCandidate c = candidates.get(i);
            if (c.distSqr() > r2) {
                continue; // out of ambient hearing range
            }
            if (session != null && session.isMuted(c.entity().getUUID(), now)) {
                continue; // "stop talking" pairing — this villager stays quiet for this player
            }
            Long lastAmbient = ChatModeSession.lastAmbient(c.entity().getUUID());
            if (lastAmbient != null && cooldown > 0 && now - lastAmbient < cooldown) {
                continue; // this villager already answered an ambient message recently
            }
            Optional<UUID> interacting = McaCompat.isInteractingWith(c.entity());
            if (interacting.isPresent() && !interacting.get().equals(player.getUUID())) {
                continue; // busy with another player's GUI — silently skip in ambient
            }
            TownsteadChatPolicy.Facts facts = TownsteadChatPolicy.Facts.of(c.entity(), player);
            if (!TownsteadChatPolicy.ambientEligible(facts)) {
                continue; // asleep, collapsed, panicking or mid-reaction: nobody shouts back from there
            }
            List<Scored> eligible = new ArrayList<>();
            for (Scored s : ranked) {
                if (GatePreview.eligible(c.entity(), player, s)) {
                    eligible.add(s);
                }
            }
            Decision d = IntentMatcher.decide(eligible, false, minScore, ambientMinScore);
            if (d.outcome() == IntentMatcher.Outcome.MATCH && ambientAnswerable(d.chosen())) {
                chosenByCandidate[i] = d.chosen();
                pool.add(new AmbientSelection.Responder(i,
                        d.chosen().score() * TownsteadChatPolicy.ambientWeight(facts), c.distSqr(), facts.working()));
            }
        }
        if (pool.isEmpty()) {
            return;
        }

        int maxResponders = McaConversationsConfig.COMMON.chatModeMaxResponders.get();
        List<AmbientSelection.Responder> responders = AmbientSelection.select(pool, maxResponders,
                TownsteadChatPolicy.MAX_WORKING_RESPONDERS);
        for (int rank = 0; rank < responders.size(); rank++) {
            AmbientSelection.Responder r = responders.get(rank);
            VillagerCandidate c = candidates.get(r.candidateIndex());
            Scored chosen = chosenByCandidate[r.candidateIndex()];
            int stagger = AmbientSelection.staggerOffsetTicks(c.entity().getUUID(), rank);
            respondAmbient(c, player, chosen, now, stagger, rank == 0);
            ChatModeSession.markAmbient(c.entity().getUUID(), now);
            if (!canAnotherAmbientResponderSpeak(ConversationSessions.raw(player.getUUID()).orElse(null))) {
                // One player can answer one live exchange. A later terminal-only voice may speak,
                // but it must never replace this villager's question, budget or frozen context.
                ChatModeSession.recordExchange(player.getUUID(), c.entity().getUUID(), now);
                dev.otectus.mcaconversations.compat.TownsteadDialogueTracking.open(player, c.entity());
                break;
            }
        }
    }

    static boolean canAnotherAmbientResponderSpeak(ConversationSession session) {
        return session == null || session.topicId().isEmpty()
                && session.currentOffer().filter(offer -> !offer.consumed() && !offer.answerIds().isEmpty()).isEmpty();
    }

    /** Topic and greeting intents are shoutable to a crowd; directed controls (farewell/mute/decline/insult) are not. */
    private static boolean ambientAnswerable(Scored chosen) {
        return !chosen.isSystem() || "greet".equals(chosen.system());
    }

    /** Drives one ambient responder; only the first (rank 0) becomes the sticky target. */
    private static void respondAmbient(VillagerCandidate target, ServerPlayer player, Scored chosen,
                                       long now, int stagger, boolean makeSticky) {
        if (chosen.isSystem()) {
            if ("greet".equals(chosen.system())) {
                hail(target, player, now, stagger, makeSticky);
            }
            return; // farewell/mute/decline are directed controls — not meaningful shouted to a crowd
        }
        driveStaggered(target, player, chosen.question(), chosen.answer(), now, stagger, makeSticky);
    }

    /** True if the message is aimed at another player (an {@code @}-reply or a player-name vocative). */
    /**
     * True for a message that is nothing but a greeting: "hi"/"hello" and friends in three content
     * tokens or fewer, or a bare "good morning"/"good evening". These bypass topic scoring entirely
     * so a wave never gets mistaken for a question.
     */
    static boolean isSmallGreeting(NormalizedMessage msg) {
        if (msg.contentStems.contains("hello") && msg.contentTokenCount() <= 3) {
            return true;
        }
        return (msg.contentStems.contains(MORNING_STEM) || msg.contentStems.contains(EVENING_STEM))
                && msg.contentTokenCount() <= 2;
    }

    /**
     * Words that must never be read as a villager's name: every keyword the loaded intent packs use,
     * plus the normalizer's stopwords. Without this a content word like "work" could fuzzy-match a
     * villager called "Wark" and silently redirect the message.
     */
    private static Set<String> reservedNameWords() {
        Set<String> out = new HashSet<>(ChatIntentLoader.active().keywordVocabulary());
        out.addAll(Normalizer.stopwords());
        return out;
    }

    /**
     * True when the best-scoring intent was confident enough but was filtered out by
     * {@link GatePreview} — i.e. the villager understood the topic but is not allowed to discuss it.
     * Used to give toddlers a specific "that's grown-up talk" reply instead of generic confusion.
     */
    static boolean gatedTopicMiss(List<Scored> ranked, List<Scored> eligible, double minScore) {
        if (ranked.isEmpty()) {
            return false;
        }
        Scored top = ranked.get(0);
        return !top.isSystem() && top.score() >= minScore && !eligible.contains(top);
    }

    /**
     * Ambient greeting: the nearest eligible villager waves back, and only that one. Skips villagers
     * that are muted, still on their ambient cooldown, or busy in someone else's interaction screen.
     */
    private static void ambientHail(ServerPlayer player, List<VillagerCandidate> candidates,
                                    double ambientRadius, long now) {
        double r2 = ambientRadius * ambientRadius;
        int cooldown = McaConversationsConfig.COMMON.chatModeCooldownTicks.get();
        Session session = ChatModeSession.peek(player.getUUID());
        for (VillagerCandidate c : candidates) {
            if (c.distSqr() > r2) {
                continue;
            }
            if (session != null && session.isMuted(c.entity().getUUID(), now)) {
                continue;
            }
            Long lastAmbient = ChatModeSession.lastAmbient(c.entity().getUUID());
            if (lastAmbient != null && cooldown > 0 && now - lastAmbient < cooldown) {
                continue;
            }
            Optional<UUID> interacting = McaCompat.isInteractingWith(c.entity());
            if (interacting.isPresent() && !interacting.get().equals(player.getUUID())) {
                continue;
            }
            TownsteadChatPolicy.Facts facts = TownsteadChatPolicy.Facts.of(c.entity(), player);
            if (!TownsteadChatPolicy.ambientEligible(facts)) {
                continue;
            }
            hail(c, player, now, 0, true);
            ChatModeSession.markAmbient(c.entity().getUUID(), now);
            return;
        }
    }

    private static boolean isPlayerDirected(ServerPlayer player, String message) {
        if (message.startsWith("@")) {
            return true;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        List<String> names = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p != player) {
                names.add(p.getGameProfile().getName());
            }
        }
        return !names.isEmpty() && Addressing.resolve(message, names).named();
    }

    /** Drives the matched intent through MCA's engine (redirect scope open) or routes a system intent. */
    private static void fulfil(VillagerCandidate target, ServerPlayer player, Scored chosen, long now) {
        if (chosen.isSystem()) {
            routeSystem(target, player, chosen.system(), now);
            return;
        }
        if (chosen.contextScoped()) {
            ConversationSession session = ConversationSessions.raw(player.getUUID()).orElse(null);
            ConversationSession.ChoiceOffer offer = session == null ? null : session.currentOffer().orElse(null);
            if (offer == null || offer.villagerId() != null
                    && !offer.villagerId().equals(target.entity().getUUID())
                    || !session.consumeOfferedAnswer(chosen.question(), chosen.answer())) {
                return;
            }
            try {
                drive(target, player, chosen.question(), chosen.answer(), now);
            } finally {
                dev.otectus.mcaconversations.network.ConversationsNetwork.clearOffer(player,
                        offer.revision(), dev.otectus.mcaconversations.network.ChoiceClearS2C.Reason.CONSUMED);
            }
            return;
        }
        drive(target, player, chosen.question(), chosen.answer(), now);
    }

    private static void routeSystem(VillagerCandidate target, ServerPlayer player, String system, long now) {
        switch (system) {
            case "greet" -> hail(target, player, now, 0, true);
            case "farewell" -> farewell(target, player);
            case "mute" -> mute(target, player, now);
            case "drop" -> decline(target, player, now);
            case "insult" -> insult(target, player);
            default -> McaConversations.LOGGER.debug("chat-mode system intent '{}' not handled", system);
        }
    }

    /**
     * Obvious in-game insult (spec §11): in-character rebuke + the villager turns ANNOYED with a small
     * tension bump — the same social response as striking one. Never censors: the player's message still
     * posts to chat untouched. Only reached when {@code chatModeInsultDetection} is on (gated in
     * {@link GatePreview}); {@link StateTracker}/{@link Dispositions} additionally no-op if their own
     * subsystems are disabled.
     */
    private static void insult(VillagerCandidate target, ServerPlayer player) {
        deflect(target, player, "insult");
        StateTracker.apply(target.entity(), player, ConversationState.ANNOYED);
        int tension = Math.min(DispositionApply.MAX_DELTA,
                INSULT_TENSION + dev.otectus.mcaconversations.compat.mobcompat.MobCompatTendencies
                        .insultTensionBonus(target.entity()));
        Dispositions.apply(target.entity(), player,
                new DispositionApply("chatmode.insult", Map.of(DispositionAxis.TENSION, tension)));
        dev.otectus.mcaconversations.conversation.Relationships.creditContact(target.entity(), player);
        if (McaConversationsConfig.relationshipAwareDialogue()) {
            dev.otectus.mcaconversations.social.conflict.ConflictService.recordConflict(
                    target.entity(), player,
                    dev.otectus.mcaconversations.social.conflict.ConflictSeverity.MINOR_DISAGREEMENT, "insult");
        }
    }

    /** Goodbye line + end stickiness (spec §9): the villager stops being the default target. */
    private static void farewell(VillagerCandidate target, ServerPlayer player) {
        dev.otectus.mcaconversations.conversation.SocialFacts facts =
                dev.otectus.mcaconversations.conversation.Relationships.facts(target.entity(), player);
        String pool = GreetingPolicy.farewell(
                dev.otectus.mcaconversations.conversation.SocialPolicy.band(facts,
                        McaConversationsConfig.socialThresholds(), McaConversationsConfig.relationshipAwareDialogue()),
                dev.otectus.mcaconversations.conversation.SocialPolicy.contact(facts), facts.roles());
        // A goodbye that comes with a gesture names it on the line itself: the villager waves or nods
        // when the goodbye is heard, not when it is queued (handoff §8.1).
        boolean wave = GreetingPolicy.waves(pool)
                && dev.otectus.mcaconversations.compat.mobcompat.MobCompatTendencies
                        .ofEntity(target.entity()).allowWarmWave();
        deflect(target, player, pool.substring("chatmode.".length()), wave
                ? dev.otectus.mcaconversations.conversation.DeliveryIntent.FAREWELL
                : dev.otectus.mcaconversations.conversation.DeliveryIntent.NONE);
        dev.otectus.mcaconversations.conversation.Relationships.creditContact(target.entity(), player);
        Session s = ChatModeSession.get(player.getUUID());
        s.villagerId = null;
        s.clearQuestion();
        s.consecutiveMisses = 0;
        releaseChatAttention(target, player); // conversation over — back to their day
        dev.otectus.mcaconversations.compat.TownsteadDialogueTracking.close(player.getUUID(), target.entity().getUUID());
    }

    /** "Stop talking" (spec §11): mute this villager↔player pairing for {@code chatModeMuteTicks}. */
    private static void mute(VillagerCandidate target, ServerPlayer player, long now) {
        Session s = ChatModeSession.get(player.getUUID());
        int muteTicks = McaConversationsConfig.COMMON.chatModeMuteTicks.get();
        s.mute(target.entity().getUUID(), now + Math.max(0, muteTicks));
        s.clearQuestion();
        deflect(target, player, "muted");
        releaseChatAttention(target, player); // asked to leave the player be — walks off too
        dev.otectus.mcaconversations.compat.TownsteadDialogueTracking.close(player.getUUID(), target.entity().getUUID());
    }

    /** "Never mind" (spec §11): drop the open sub-question; never counts as a miss. */
    private static void decline(VillagerCandidate target, ServerPlayer player, long now) {
        ChatModeSession.get(player.getUUID()).clearQuestion();
        deflect(target, player, "dropped");
        attend(target, player, now); // still conversing, just changing the subject
    }

    private static dev.otectus.mcaconversations.conversation.ChoiceOutcome drive(
            VillagerCandidate target, ServerPlayer player, String question, String answer, long now) {
        return driveStaggered(target, player, question, answer, now, 0, true);
    }

    /** The same live gates apply to packet shortcuts as to text typed into chat. */
    public static boolean canSelectOfferedChoice(Entity villager, ServerPlayer player, long now) {
        try (ContentOperation ignored = ContentOperation.open()) {
            return canSelectOfferedChoicePinned(villager, player, now);
        }
    }

    private static boolean canSelectOfferedChoicePinned(Entity villager, ServerPlayer player, long now) {
        if (!McaConversationsConfig.COMMON.enableChatMode.get() || !isOptedIn(player)
                || McaCompat.isBaby(villager)
                || villager instanceof net.minecraft.world.entity.LivingEntity living && living.isSleeping()
                || McaCompat.isInteractingWith(villager)
                        .filter(id -> !id.equals(player.getUUID())).isPresent()) {
            return false;
        }
        Session session = ChatModeSession.peek(player.getUUID());
        if (session == null) {
            return true;
        }
        int cooldown = McaConversationsConfig.COMMON.chatModeCooldownTicks.get();
        return !session.isMuted(villager.getUUID(), now)
                && (cooldown <= 0 || session.lastProcessedGameTime == 0
                        || now - session.lastProcessedGameTime >= cooldown);
    }

    /**
     * Entry used after the numbered packet service has atomically consumed a CHAT offer. Reports how
     * the exchange ended, so the caller never signals success for an answer that never ran.
     */
    public static dev.otectus.mcaconversations.conversation.ChoiceOutcome selectOfferedChoice(
            Entity villager, ServerPlayer player, String question, String answer, long now) {
        try (ContentOperation ignored = ContentOperation.open()) {
            return selectOfferedChoicePinned(villager, player, question, answer, now);
        }
    }

    private static dev.otectus.mcaconversations.conversation.ChoiceOutcome selectOfferedChoicePinned(
            Entity villager, ServerPlayer player, String question, String answer, long now) {
        markProcessed(player, now);
        VillagerCandidate target = new VillagerCandidate(villager,
                McaCompat.getVillagerName(villager).orElse(""),
                villager.distanceToSqr(player), 1.0D);
        return drive(target, player, question, answer, now);
    }

    /**
     * Drives one exchange with an optional delivery {@code stagger} and, when {@code makeSticky}, marks
     * the villager as the sticky target. Ambient non-first responders drive normally but do not steal
     * stickiness (spec §12.4).
     */
    private static dev.otectus.mcaconversations.conversation.ChoiceOutcome driveStaggered(
            VillagerCandidate target, ServerPlayer player, String question,
            String answer, long now, int stagger, boolean makeSticky) {
        // Every exchange replaces the old decision, including a subject change whose result only
        // says a line and never sends a follow-up menu. Keep both frontend views synchronized.
        // Superseded, not consumed: this decision is being replaced unanswered, and telling the
        // client it was accepted is the same lie as reporting success for an action that threw. An
        // offer the selection service already claimed is left alone — its own outcome names it.
        ConversationSessions.raw(player.getUUID()).flatMap(ConversationSession::currentOffer)
                .filter(offer -> !offer.consumed())
                .ifPresent(offer -> dev.otectus.mcaconversations.network.ConversationsNetwork.clearOffer(player,
                        offer.revision(), dev.otectus.mcaconversations.network.ChoiceClearS2C.Reason.SUPERSEDED));
        ConversationSession shared = ConversationSessions.get(player.getUUID(), now);
        shared.setVillagerId(target.entity().getUUID());
        shared.setFrontend(ConversationSession.Frontend.CHAT);
        shared.clearOffer();
        boolean showHearts = McaConversationsConfig.COMMON.chatModeShowHeartChanges.get();
        int heartsBefore = showHearts ? McaCompat.getHearts(player, target.entity()) : 0;
        // The message was accepted a thread hop (and, for a numbered reply, a client round trip) ago.
        // Re-check the pair before MCA's engine runs: an answer must not fire at a villager the
        // player has since walked away from, left the dimension of, or outlived.
        double engageRadius = McaConversationsConfig.chatModeAddressedRadius();
        EngagementPolicy.Verdict verdict = EngagementPolicy.evaluate(
                player, target.entity(), engageRadius * engageRadius);
        if (!verdict.ok()) {
            McaConversations.LOGGER.debug("chat-mode answer abandoned before selectAnswer: {}", verdict);
            ConversationSessions.close(player.getUUID(),
                    dev.otectus.mcaconversations.conversation.CloseReason.of(verdict));
            return dev.otectus.mcaconversations.conversation.ChoiceOutcome.of(verdict);
        }

        // Chat, hub shortcuts and numbered chat replies all arrive here immediately before MCA's
        // engine runs. Recheck the complete catalog gate so a topic that changed kingdom/standing
        // after it was offered cannot be entered through this direct path.
        if (!dev.otectus.mcaconversations.conversation.TopicGate
                .allows(question, answer, target.entity(), player)) {
            return dev.otectus.mcaconversations.conversation.ChoiceOutcome.REQUIREMENTS_CHANGED;
        }

        // A villager on shift or worn out puts off a long or personal topic with a line instead of
        // ignoring the player; a collapsed or desperate one opens nothing past small talk (Townstead
        // spec §13.3). Only a new topic is deferred: a reply inside one already open carries on.
        java.util.Optional<dev.otectus.mcaconversations.conversation.TopicEntry> opening =
                dev.otectus.mcaconversations.conversation.ConversationCatalogLoader.active().byStarter(question, answer);
        if (opening.isPresent() && TownsteadChatPolicy.defersTopic(
                TownsteadChatPolicy.Facts.of(target.entity(), player), opening.get().depth())) {
            deflect(target, player, "busy");
            ChatModeSession.recordExchange(player.getUUID(), target.entity().getUUID(), now);
            return dev.otectus.mcaconversations.conversation.ChoiceOutcome.SPEAKER_UNAVAILABLE;
        }

        // Chat drives MCA's engine directly rather than through the submission packet, so the GUI's
        // planning hook never fires here. Calling it explicitly is what keeps the two frontends
        // behaviourally equivalent: the same topic opens the same scene whichever way it was asked
        // for, and switching between them mid-conversation reuses one frozen plan (spec 3.1.8).
        dev.otectus.mcaconversations.scene.ConversationPlanner
                .onAnswerSubmitted(target.entity(), player, question, answer);
        boolean ok;
        long revisionBefore = ConversationSessions.raw(player.getUUID())
                .flatMap(ConversationSession::currentOffer)
                .map(ConversationSession.ChoiceOffer::revision).orElse(-1L);
        try (ChatModeSession.Scope scope = ChatModeSession.open(player, target.entity(), stagger);
             dev.otectus.mcaconversations.conversation.ConversationOutcomes.Submission submission =
                     dev.otectus.mcaconversations.conversation.ConversationOutcomes.begin(target.entity(), player,
                             question, answer, ConversationSession.Frontend.CHAT)) {
            ok = McaCompat.selectAnswer(target.entity(), player, question, answer);
            submission.succeeded(ok);
            if (showHearts && ok) {
                // Delivery is deferred through the scheduler, so the delta lands before the line renders.
                scope.heartsDelta = McaCompat.getHearts(player, target.entity()) - heartsBefore;
            }
            if (ok) {
                // Re-arm before the queued options capture their revision.
                ChoiceSelectionService.reofferAfterTerminal(player, target.entity(), question,
                        revisionBefore, now);
                // selectAnswer may have left a new decision open; the redirect mixin recorded what was
                // offered, so the reply can carry the choices the GUI would have drawn as buttons.
                String nextQuestion = ChatModeSession.currentQuestion(player.getUUID());
                if (nextQuestion != null && !isHubQuestion(nextQuestion)) {
                    QuickReplies.optionsBlock(nextQuestion, ChatModeSession.currentAnswers(player.getUUID()))
                            .ifPresent(line -> {
                                long revision = ConversationSessions.raw(player.getUUID())
                                        .flatMap(ConversationSession::currentOffer)
                                        .map(ConversationSession.ChoiceOffer::revision).orElse(-1L);
                                if (scope.linesScheduled > 0) {
                                    scope.options = line;
                                    scope.optionsRevision = revision;
                                } else {
                                    ChatDelivery.scheduleOptionsOnly(target.entity(), player, line, revision, stagger);
                                }
                            });
                }
            }
        }
        if (ok) {
            if (dev.otectus.mcaconversations.conversation.MeaningfulExchange.counts(question, answer)) {
                dev.otectus.mcaconversations.conversation.Relationships.creditContact(target.entity(), player);
            } else if (dev.otectus.mcaconversations.conversation.MeaningfulExchange.countsNativeReply(question, answer)) {
                dev.otectus.mcaconversations.conversation.Relationships.creditNativeSpokenExchange(
                        target.entity(), player, question, answer);
            }
            // The redirect mixin may have recorded a follow-up currentQuestion during selectAnswer;
            // recordExchange marks the sticky target + resets the miss ladder without clearing it.
            if (makeSticky) {
                ChatModeSession.recordExchange(player.getUUID(), target.entity().getUUID(), now);
                dev.otectus.mcaconversations.compat.TownsteadDialogueTracking.open(player, target.entity());
            }
            attend(target, player, now);
            // The one place a bystander may join in. Off by default, capped at one voice per
            // exchange, and every interjection has to answer the beat that was just spoken.
            dev.otectus.mcaconversations.chat.group.GroupDirector
                    .maybeInterject(target.entity(), player, now);
            return dev.otectus.mcaconversations.conversation.ChoiceOutcome.CONSUMED;
        }
        // A refused engine call is a contained failure, not a turn: the exchange ends through the
        // one teardown path, with the reason that says a technical fault stopped it. Nothing is
        // retried and no consequence is assumed to have landed.
        McaConversations.LOGGER.warn("chat-mode selectAnswer({}, {}) reported failure", question, answer);
        // Capture a partially created successor before teardown removes the only record of it.
        ConversationSessions.raw(player.getUUID()).flatMap(ConversationSession::currentOffer)
                .ifPresent(offer -> dev.otectus.mcaconversations.network.ConversationsNetwork.clearOffer(
                        player, offer.revision(),
                        dev.otectus.mcaconversations.network.ChoiceClearS2C.Reason.EXECUTION_FAILED));
        ConversationSessions.close(player.getUUID(),
                dev.otectus.mcaconversations.conversation.CloseReason.CONTAINED_ERROR);
        return dev.otectus.mcaconversations.conversation.ChoiceOutcome.EXECUTION_FAILED;
    }

    /** Graduated in-character confusion (§11), tracked per session: confused → hint → shrug+mute. */
    private static void graduatedConfusion(VillagerCandidate target, ServerPlayer player, long now) {
        Session s = ChatModeSession.get(player.getUUID());
        s.consecutiveMisses++;
        if (s.consecutiveMisses == 1) {
            deflect(target, player, "confused");
            attend(target, player, now);
        } else if (s.consecutiveMisses == 2) {
            deflectHint(target, player);
            attend(target, player, now);
        } else {
            deflect(target, player, "shrug");
            // The villager disengages from this player for a while — flailing at Agnes never mutes Ilsa.
            int cooldown = McaConversationsConfig.COMMON.chatModeCooldownTicks.get();
            s.mute(target.entity().getUUID(), now + Math.max(0, cooldown) * 4L);
            releaseChatAttention(target, player); // demonstratively turns back to work
        }
    }

    private static void releaseChatAttention(VillagerCandidate target, ServerPlayer player) {
        dev.otectus.mcaconversations.conversation.ConversationHandle owned = ownerOf(player, target);
        if (owned != null) {
            VillagerAttention.releaseIfOwned(target.entity().getUUID(), owned);
        }
        VillagerAttention.releaseIfOwned(target.entity(), player);
    }

    private static void clarify(VillagerCandidate target, ServerPlayer player, Scored top, Scored alt, long now) {
        // %1$s = player name (auto), %2$s = first topic, %3$s = second topic.
        ChatDelivery.villagerSays(target.entity(), player,
                voiced(target.entity(), player, "chatmode.clarify", topicName(top), topicName(alt)),
                UtteranceAudience.ofStaticLine("chatmode.clarify"));
        attend(target, player, now); // waiting on the player's answer
    }

    private static void deflect(VillagerCandidate target, ServerPlayer player, String key) {
        deflect(target, player, key, dev.otectus.mcaconversations.conversation.DeliveryIntent.NONE);
    }

    private static void deflect(VillagerCandidate target, ServerPlayer player, String key,
                                dev.otectus.mcaconversations.conversation.DeliveryIntent intent) {
        ChatDelivery.villagerSays(target.entity(), player, voiced(target.entity(), player, "chatmode." + key), 0,
                UtteranceAudience.ofStaticLine("chatmode." + key), intent);
    }

    private static void deflectHint(VillagerCandidate target, ServerPlayer player) {
        // %1$s = player name (auto), %2$s = the topic list.
        ChatDelivery.villagerSays(target.entity(), player,
                voiced(target.entity(), player, "chatmode.hint", eligibleTopics(target, player)),
                UtteranceAudience.ofStaticLine("chatmode.hint"));
    }

    /** The current game day, for the records that count in days rather than ticks. */
    private static long gameDay(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        return dev.otectus.mcaconversations.util.WorldClock.gameDay(server);
    }

    /**
     * Opens the topic behind a dynamic hub entry, as though the player had pressed its button.
     *
     * <p>The entry never routes anywhere of its own: it drives the topic's real question and answer,
     * so a contextual shortcut and the menu path are the same conversation reached two different
     * ways. Returns false when the topic is unknown or its constraints refuse this pairing, so the
     * message falls through to ordinary matching rather than being swallowed.
     */
    private static boolean driveHubSlot(VillagerCandidate target, ServerPlayer player,
                                        dev.otectus.mcaconversations.hub.HubSlot slot, long now) {
        java.util.Optional<dev.otectus.mcaconversations.conversation.TopicEntry> entry =
                dev.otectus.mcaconversations.conversation.ConversationCatalogLoader.active()
                        .topic(slot.topic());
        if (entry.isEmpty()) {
            if (dev.otectus.mcaconversations.social.dialogue.SocialDialogueCatalog.active()
                    .topic(slot.topic()).isPresent()) {
                return dev.otectus.mcaconversations.social.dialogue.SocialDialogueRunner
                        .tryOpen(target.entity(), player, java.util.Optional.of(slot.topic()));
            }
            return false;
        }
        String question = entry.get().entryQuestion();
        String answer = entry.get().entryAnswer();
        if (!McaCompat.checkConstraints(target.entity(), player, question, answer)
                || !dev.otectus.mcaconversations.conversation.TopicGate
                        .allows(question, answer, target.entity(), player)) {
            // The player typed the phrase of an entry this villager was showing them, so silence is
            // the one answer that is not available: they asked for something they were offered.
            return explainUnavailable(target, player, slot);
        }
        drive(target, player, question, answer, now);
        return true;
    }

    /**
     * Says, in plain words, why an offered hub entry cannot be opened.
     *
     * <p>Descriptive only. The sentence is about a topic this player was just shown — nothing hidden,
     * undiscovered or age-gated ever reaches here, because nothing of that kind is ever on the hub —
     * and it names no topic id, no condition and no eligibility reason. Sent as narration rather than
     * as villager speech: a refusal to open a menu entry is the game telling the player where they
     * stand, not the villager saying a line.
     */
    private static boolean explainUnavailable(VillagerCandidate target, ServerPlayer player,
                                              dev.otectus.mcaconversations.hub.HubSlot slot) {
        dev.otectus.mcaconversations.hub.TopicAvailability reason =
                availabilityOf(target, player, slot);
        net.minecraft.network.chat.Component sentence =
                reason.sentence(McaCompat.getVillagerName(target.entity())
                        .filter(name -> !name.isBlank())
                        .<net.minecraft.network.chat.Component>map(
                                net.minecraft.network.chat.Component::literal)
                        .orElse(null));
        if (sentence == null) {
            return false;
        }
        player.sendSystemMessage(sentence);
        return true;
    }

    /** Which of the three social reasons applies, from what the server already knows. */
    static dev.otectus.mcaconversations.hub.TopicAvailability availabilityOf(
            VillagerCandidate target, ServerPlayer player,
            dev.otectus.mcaconversations.hub.HubSlot slot) {
        try {
            if (McaCompat.isInteractingWith(target.entity())
                    .filter(holder -> !holder.equals(player.getUUID())).isPresent()) {
                return dev.otectus.mcaconversations.hub.TopicAvailability.BUSY;
            }
            long today = gameDay(player);
            boolean discussedToday = dev.otectus.mcaconversations.history.History
                    .of(target.entity())
                    .flatMap(history -> history.peekPair(player.getUUID()))
                    .map(pair -> pair.recency().daysSince(
                            dev.otectus.mcaconversations.history.TopicRecencyRecord.Level.TOPIC,
                            slot.topic(), today) == 0L)
                    .orElse(false);
            if (discussedToday) {
                return dev.otectus.mcaconversations.hub.TopicAvailability.DISCUSSED_TODAY;
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("availability explanation fell back to 'not ready'", t);
        }
        return dev.otectus.mcaconversations.hub.TopicAvailability.NOT_READY;
    }

    /** Preferred hint order for the shipped topic hubs; datapack-added topics follow alphabetically. */
    private static final List<String> TOPIC_ORDER =
            List.of("chitchat", "greet", "profession", "village", "events", "personal",
                    "relationships", "us", "family", "townstead", "mobcompat");

    /**
     * The topics this villager can <em>actually</em> discuss with this player (spec §11 step 2): the
     * distinct questions of the global topic intents, kept only when at least one bound answer passes
     * its constraints (a spouse sees "us", a parent sees "the family", everyone else doesn't). Falls
     * back to the static {@code dialogue.chatmode.topics} list if nothing survives.
     */
    private static Component eligibleTopics(VillagerCandidate target, ServerPlayer player) {
        IntentIndex index = ChatIntentLoader.active();
        Set<String> suffixes = new HashSet<>();
        for (IntentIndex.CompiledIntent intent : index.activeIntents(null)) {
            IntentBinding b = intent.source;
            if (b.isSystem() || b.question() == null || suffixes.contains(topicSuffix(b.question()))) {
                continue;
            }
            if (McaCompat.checkConstraints(target.entity(), player, b.question(), b.answer())) {
                suffixes.add(topicSuffix(b.question()));
            }
        }
        if (suffixes.isEmpty()) {
            return Component.translatable("dialogue.chatmode.topics");
        }
        MutableComponent out = Component.empty();
        // Contextual entries first and at most three of them (spec §14.2). They are what this
        // villager has going on right now, so they belong above a list of standing categories — and
        // each label says no more than its domain, which is what keeps a menu from leaking.
        List<String> hubLabels = new ArrayList<>();
        // 1.8.3: the villager's attention signal for this player leads, with its "(new)" marker — the same
        // label the menu entry and the bubble show, and the phrase that opens it.
        dev.otectus.mcaconversations.attention.AttentionService.evaluateOnDemand(player, target.entity());
        dev.otectus.mcaconversations.attention.AttentionService.currentOffer(player.getUUID(), target.entity().getUUID())
                .filter(dev.otectus.mcaconversations.attention.AttentionService.Offer::fresh)
                .ifPresent(offer -> hubLabels.add(offer.labelKey()));
        boolean attentionLabel = !hubLabels.isEmpty();
        for (dev.otectus.mcaconversations.hub.HubSlot slot
                : dev.otectus.mcaconversations.hub.DynamicHub.showing(player.getUUID()).slots()) {
            hubLabels.add(dev.otectus.mcaconversations.hub.HubLabels.langKey(slot));
        }
        for (int i = 0; i < hubLabels.size(); i++) {
            if (i > 0) {
                out.append(Component.literal(", "));
            }
            out.append(Component.translatable(hubLabels.get(i)));
            if (i == 0 && attentionLabel) {
                out.append(Component.translatable("gui.mcaconversations.signal.new_inline"));
            }
        }
        List<String> ordered = orderedTopics(suffixes);
        for (int i = 0; i < ordered.size(); i++) {
            if (i > 0 || !hubLabels.isEmpty()) {
                out.append(Component.literal(", "));
            }
            out.append(Component.translatableWithFallback(
                    "dialogue.chatmode.topic." + ordered.get(i), ordered.get(i)));
        }
        return out;
    }

    /** Pure: the hub's short name — the last dot segment ({@code conversations.cat.chitchat} → {@code chitchat}). */
    static String topicSuffix(String questionId) {
        int i = questionId.lastIndexOf('.');
        return i < 0 ? questionId : questionId.substring(i + 1);
    }

    /** Pure: dedupes and orders topic suffixes — shipped hubs first in a fixed order, extras alphabetical. */
    static List<String> orderedTopics(Set<String> suffixes) {
        List<String> out = new ArrayList<>(new java.util.TreeSet<>(suffixes));
        out.sort(java.util.Comparator.comparingInt(s -> {
            int i = TOPIC_ORDER.indexOf(s);
            return i < 0 ? TOPIC_ORDER.size() : i;
        }));
        return out;
    }

    /**
     * Renders a chat-mode line in the villager's personality voice via MCA's own {@code getTranslatable}
     * (the same path {@code QuestVoiceResolver} uses): the personality-overlay marker and the random
     * {@code /N} variant are picked by MCA, and the spouse-aware player name is auto-bound to {@code %1$s}
     * (extra args land at {@code %2$s+}). Falls back to a raw translatable — with the player name manually
     * at {@code %1$s} — if MCA has no line (e.g. the entity isn't a loaded villager).
     */
    private static Component voiced(Entity villager, ServerPlayer player, String phrase, Object... extraArgs) {
        // Babies babble and toddlers get their own shorter variants of every chat-mode family.
        String aged = AgeVoice.phrase(phrase, McaCompat.getAgeGroup(villager));
        // If age didn't override to baby/toddler, allow MobCompat species/role voice remapping.
        String effective = aged.equals(phrase)
                ? dev.otectus.mcaconversations.compat.mobcompat.MobCompatVoice.phrase(aged, villager)
                : aged;
        Optional<MutableComponent> line = McaCompat.getDialogueLine(villager, player, effective, extraArgs);
        if (line.isPresent()) {
            return line.get();
        }
        Object[] fallback = new Object[extraArgs.length + 1];
        fallback[0] = player.getDisplayName();
        System.arraycopy(extraArgs, 0, fallback, 1, extraArgs.length);
        return Component.translatable("dialogue." + effective, fallback);
    }

    static Component topicName(Scored s) {
        if (s.contextScoped() && s.question() != null && s.answer() != null) {
            return Component.translatable("dialogue." + s.question() + "." + s.answer());
        }
        String answer = s.answer() != null ? s.answer() : (s.system() != null ? s.system() : s.id());
        // Topic names are shown to the player (clarify prompts, debug output), so they get a
        // translatable label; a humanized answer id remains the fallback for un-localized topics.
        String fallback = answer == null ? "" : answer.replace('_', ' ');
        return Component.translatableWithFallback("dialogue.chatmode.topic." + answer, fallback);
    }

    /**
     * The candidate index of the still-in-range sticky partner (spec §5 tier 2), or -1. The sticky
     * pointer only survives while the last exchange is within {@code chatModeStickinessTicks}; past
     * that the window has lapsed and no villager is the default target.
     */
    private static int stickyIndex(Session session, List<VillagerCandidate> candidates, long now) {
        if (session == null || session.villagerId == null) {
            return -1;
        }
        if (ChatModeSession.stickinessLapsed(session, now, McaConversationsConfig.chatModeStickinessTicks())) {
            return -1; // stickiness window lapsed
        }
        for (int i = 0; i < candidates.size(); i++) {
            if (session.villagerId.equals(candidates.get(i).entity().getUUID())) {
                return i;
            }
        }
        return -1;
    }

    /** {@code cos(coneHalfAngle)} for look-at gating, or {@code NaN} when the cone is disabled (0°). */
    private static double lookConeCos(double coneDegrees) {
        return coneDegrees <= 0 ? Double.NaN : Math.cos(Math.toRadians(coneDegrees));
    }

    private static String contextFor(Session session, VillagerCandidate target) {
        if (session == null || session.currentQuestion() == null || session.villagerId == null) {
            return null;
        }
        if (!session.villagerId.equals(target.entity().getUUID())) {
            return null;
        }
        ConversationSession.ChoiceOffer offer = ConversationSessions.raw(session.playerId)
                .flatMap(ConversationSession::currentOffer).orElse(null);
        if (offer == null || offer.villagerId() != null
                && !offer.villagerId().equals(target.entity().getUUID())
                || offer.villagerId() == null && !McaCompat.isInteractingWith(target.entity())
                        .filter(session.playerId::equals).isPresent()) {
            return null;
        }
        // Category hubs and silent non-scoped menus are meaningless as chat context — treat them as no context.
        return resolveContext(session.currentQuestion(),
                ContentOperation.bundle().dialogues(), ContentOperation.bundle().intents());
    }

    /**
     * Resolves the intent-matching context for {@code question}. Hubs and silent sub-menus without
     * context-scoped intents map to {@code null} so global topic intents keep their normal floor.
     */
    static String resolveContext(String question,
                                 dev.otectus.mcaconversations.conversation.DialogueResourceIndex dialogues,
                                 IntentIndex intents) {
        if (isHubQuestion(question)) {
            return null;
        }
        if (dialogues != null && dialogues.isSilentQuestion(question)
                && (intents == null || !intents.hasContextScopedIntents(question))) {
            return null;
        }
        return question;
    }

    /** True for the navigation pages: menus in the GUI, and nothing to answer in chat. */
    private static boolean isHubQuestion(String question) {
        return question == null || question.equals("conversations")
                || question.startsWith("conversations.cat.");
    }

    private static void markProcessed(ServerPlayer player, long now) {
        ChatModeSession.get(player.getUUID()).lastProcessedGameTime = now;
    }

    /**
     * The Phase-1 de-risk milestone: drive the nearest villager's dialogue engine at an explicit
     * {@code (question, answer)} and let the redirect mixin surface the reply in chat. Returns a short
     * status the command reports. Op-gated by the command.
     */
    public static String debugAsk(ServerPlayer player, String questionId, String answerName) {
        try (ContentOperation ignored = ContentOperation.open()) {
            return debugAskPinned(player, questionId, answerName);
        }
    }

    private static String debugAskPinned(ServerPlayer player, String questionId, String answerName) {
        if (!McaBridge.isAvailable()) {
            return "MCA is not available; chat mode is inert.";
        }
        double radius = McaConversationsConfig.chatModeAddressedRadius();
        List<VillagerFinder.VillagerCandidate> candidates = VillagerFinder.candidates(player, radius);
        if (candidates.isEmpty()) {
            return "No MCA villager within " + (int) radius + " blocks.";
        }
        VillagerFinder.VillagerCandidate target = candidates.get(0);
        if (!dev.otectus.mcaconversations.conversation.TopicGate
                .allows(questionId, answerName, target.entity(), player)) {
            return "That catalog topic is not currently available for this villager and player.";
        }
        // The op test driver plans too, so "debug-ask a topic opener" reproduces what a real click
        // would produce rather than a version of it with no scene behind it.
        dev.otectus.mcaconversations.scene.ConversationPlanner
                .onAnswerSubmitted(target.entity(), player, questionId, answerName);
        boolean ok;
        try (ChatModeSession.Scope scope = ChatModeSession.open(player, target.entity());
             dev.otectus.mcaconversations.conversation.ConversationOutcomes.Submission submission =
                     dev.otectus.mcaconversations.conversation.ConversationOutcomes.begin(target.entity(), player,
                             questionId, answerName, ConversationSession.Frontend.CHAT)) {
            ok = McaCompat.selectAnswer(target.entity(), player, questionId, answerName);
            submission.succeeded(ok);
        }
        if (!ok) {
            return "selectAnswer failed for (" + questionId + ", " + answerName + ") — see debug log.";
        }
        if (dev.otectus.mcaconversations.conversation.MeaningfulExchange.counts(questionId, answerName)) {
            dev.otectus.mcaconversations.conversation.Relationships.creditContact(target.entity(), player);
        } else if (dev.otectus.mcaconversations.conversation.MeaningfulExchange.countsNativeReply(questionId, answerName)) {
            dev.otectus.mcaconversations.conversation.Relationships.creditNativeSpokenExchange(
                    target.entity(), player, questionId, answerName);
        }
        MinecraftServer server = player.getServer();
        long now = server != null ? server.overworld().getGameTime() : 0L;
        ChatModeSession.recordExchange(player.getUUID(), target.entity().getUUID(), now);
        dev.otectus.mcaconversations.compat.TownsteadDialogueTracking.open(player, target.entity());
        String name = target.name().isBlank() ? "villager" : target.name();
        String redirect = ChatModeSession.redirectionAvailable() ? "" : " (warning: delivery redirect not active)";
        return "Asked " + name + " (" + questionId + " / " + answerName + ")." + redirect;
    }

    /**
     * Proactive greet-on-approach entry: an actual hello, sticky so the player can just reply.
     *
     * <p>Unlike a greeting the player started, this one does not stop the villager: someone who says
     * hello as you pass carries on with their day unless you answer (Stability spec §10.2). Replying
     * reaches the ordinary path, which holds them then.
     */
    static void proactiveGreet(VillagerCandidate target, ServerPlayer player, long now, boolean brief) {
        proactiveGreet(target, player, now, brief, null, null, null);
    }

    static void proactiveGreet(VillagerCandidate target, ServerPlayer player, long now, boolean brief,
                               Runnable onDelivered, Runnable onDropped) {
        proactiveGreet(target, player, now, brief, null, onDelivered, onDropped);
    }

    static void proactiveGreet(VillagerCandidate target, ServerPlayer player, long now, boolean brief,
                               java.util.function.BooleanSupplier deliveryGate,
                               Runnable onDelivered, Runnable onDropped) {
        // Brief: a villager at work says hello without a gesture that could interrupt the job.
        hail(target, player, now, 0, true, false, !brief, true, deliveryGate, onDelivered, onDropped);
    }

    /**
     * Server entry for the client's typing packet: full re-validation (flags, opt-in, liveness) so a
     * stray or forged packet can at most make villagers glance over, then attention holds/release.
     */
    public static void onTypingStatus(ServerPlayer player, boolean typing) {
        if (!McaBridge.isAvailable() || !McaConversationsConfig.COMMON.enableChatMode.get()
                || !McaConversationsConfig.COMMON.chatModeTypingAttention.get()) {
            return;
        }
        if (player.hasDisconnected() || !player.isAlive() || player.isSpectator() || !isOptedIn(player)) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        long now = server.overworld().getGameTime();
        if (typing) {
            VillagerAttention.playerTyping(player, now);
        } else {
            VillagerAttention.playerStoppedTyping(player);
        }
    }

    /**
     * Conversation attention: the villager stays put facing the player until the timer lapses.
     *
     * <p>Booked under this player's accepted discussion when they are in one with this same villager,
     * so the hold can only be released by that discussion's ending. A chat exchange that never went
     * through an interaction boundary books an unowned hold exactly as before, and is released by
     * player instead — nothing that worked without a handle needs one now.
     */
    private static void attend(VillagerCandidate target, ServerPlayer player, long now) {
        int ticks = McaConversationsConfig.chatModeAttentionTicks();
        if (ticks > 0) {
            VillagerAttention.hold(target.entity(), player, now + ticks,
                    AttentionLedger.Source.CONVERSATION, ownerOf(player, target));
        }
    }

    /** This player's handle when it names this villager, else null (an unowned hold). */
    private static dev.otectus.mcaconversations.conversation.ConversationHandle ownerOf(
            ServerPlayer player, VillagerCandidate target) {
        return dev.otectus.mcaconversations.conversation.ConversationPresence.ofPlayer(player.getUUID())
                .filter(handle -> handle.villagerId().equals(target.entity().getUUID()))
                .orElse(null);
    }

    /**
     * A real greeting (not the {@code greet/checkin} "how have you been" <em>answer</em>, which reads
     * as a reply to a question nobody asked): a line from the pool {@link GreetingPolicy} chooses for
     * this pair — stranger, regular, friend, confidant, spouse, relative, guarded or hostile — rendered
     * in personality voice. Sticky when directed at one player so a plain reply carries the
     * conversation on.
     */
    private static void hail(VillagerCandidate target, ServerPlayer player, long now, int stagger,
                             boolean makeSticky) {
        hail(target, player, now, stagger, makeSticky, true, true);
    }

    private static void hail(VillagerCandidate target, ServerPlayer player, long now, int stagger,
                             boolean makeSticky, boolean holdAttention, boolean react) {
        hail(target, player, now, stagger, makeSticky, holdAttention, react, false, null, null, null);
    }

    private static void hail(VillagerCandidate target, ServerPlayer player, long now, int stagger,
                             boolean makeSticky, boolean holdAttention, boolean react,
                             boolean proactiveUnsolicited,
                             java.util.function.BooleanSupplier deliveryGate,
                             Runnable onDelivered, Runnable onDropped) {
        // What the villager may assume decides the words: a first meeting never draws the pool that
        // greets old friends by name (Stability spec §9.2).
        String pool = greetingPool(target.entity(), player,
                dev.otectus.mcaconversations.conversation.Relationships.facts(target.entity(), player));
        // The gesture rides on the line and plays when it is heard (handoff §8.1); a cold or guarded
        // hello comes with none, exactly as before.
        boolean wave = react && GreetingPolicy.waves(pool)
                && dev.otectus.mcaconversations.compat.mobcompat.MobCompatTendencies
                        .ofEntity(target.entity()).allowWarmWave();
        Runnable deliveredCallback = proactiveUnsolicited && makeSticky
                ? () -> {
                    if (onDelivered != null) {
                        onDelivered.run();
                    }
                    long deliveredAt = player.getServer() == null ? now
                            : player.getServer().overworld().getGameTime();
                    ChatModeSession.recordExchange(player.getUUID(), target.entity().getUUID(), deliveredAt);
                    dev.otectus.mcaconversations.compat.TownsteadDialogueTracking.open(player, target.entity());
                }
                : onDelivered;
        dev.otectus.mcaconversations.conversation.DeliveryIntent intent = wave
                ? dev.otectus.mcaconversations.conversation.DeliveryIntent.greeting(deliveryGate, deliveredCallback, onDropped)
                : dev.otectus.mcaconversations.conversation.DeliveryIntent.none(deliveryGate, deliveredCallback, onDropped);
        ChatDelivery.villagerSays(target.entity(), player, voiced(target.entity(), player, pool), stagger,
                UtteranceAudience.ofStaticLine(pool), intent);
        if (makeSticky && !proactiveUnsolicited) {
            ChatModeSession.recordExchange(player.getUUID(), target.entity().getUUID(), now);
            dev.otectus.mcaconversations.compat.TownsteadDialogueTracking.open(player, target.entity());
            dev.otectus.mcaconversations.conversation.Relationships.creditContact(target.entity(), player);
        }
        if (holdAttention) {
            attend(target, player, now);
        }
    }

    /**
     * The greeting pool this villager uses for this player: band, contact, a good public name and,
     * for a relative, which relative. {@code /conversations social inspect} reports the same call, so
     * what it prints is what the villager says.
     */
    public static String greetingPool(Entity villager, ServerPlayer player,
                                      dev.otectus.mcaconversations.conversation.SocialFacts facts) {
        return GreetingPolicy.pool(
                dev.otectus.mcaconversations.conversation.SocialPolicy.band(facts,
                        McaConversationsConfig.socialThresholds(), McaConversationsConfig.relationshipAwareDialogue()),
                dev.otectus.mcaconversations.conversation.SocialPolicy.contact(facts),
                publiclyRespected(villager, player), facts.roles());
    }

    /**
     * The villager's community thinks well of the player (Stability spec §8.7): MCA: Reputation's
     * standing bias on respect is positive. Courtesy only — it is never evidence that this villager
     * saw anything, and without Reputation it is simply false.
     */
    private static boolean publiclyRespected(Entity villager, ServerPlayer player) {
        try {
            return dev.otectus.mcaconversations.compat.ReputationBridge.isAvailable()
                    && dev.otectus.mcaconversations.compat.ReputationBridge.publicStandingFit(player, villager, "respect") > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * True when this player's chat conversation with this villager has lapsed: the sticky pointer
     * moved or was dropped, or its window ran out. What the Townstead dialogue sweep asks.
     */
    public static boolean chatConversationLapsed(UUID playerId, UUID villagerId, long now) {
        Session session = ChatModeSession.peek(playerId);
        if (session == null || session.villagerId == null || !session.villagerId.equals(villagerId)) {
            return true;
        }
        int stickinessTicks = McaConversationsConfig.chatModeStickinessTicks();
        return stickinessTicks > 0 && now - session.lastExchangeGameTime >= stickinessTicks;
    }

    /**
     * Scoring introspection for {@code /conversations chat debug <msg>} (Phase 4, op-gated): runs the
     * real pipeline — targeting, normalization, ranking, gate preview, both decisions — completely
     * <b>read-only</b>: no session writes, no cooldown, no delivery, no {@code selectAnswer}. Safe to
     * run while the feature is live.
     */
    public static List<String> debugScore(ServerPlayer player, String message) {
        try (ContentOperation ignored = ContentOperation.open()) {
            return debugScorePinned(player, message);
        }
    }

    private static List<String> debugScorePinned(ServerPlayer player, String message) {
        if (!McaBridge.isAvailable()) {
            return List.of("MCA is not available; chat mode is inert.");
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return List.of("No server.");
        }
        long now = server.overworld().getGameTime();
        double addressedRadius = McaConversationsConfig.chatModeAddressedRadius();
        List<VillagerCandidate> candidates = VillagerFinder.candidates(player, addressedRadius);
        if (candidates.isEmpty()) {
            return List.of("No MCA villager within " + (int) addressedRadius + " blocks.");
        }

        List<String> names = new ArrayList<>(candidates.size());
        List<Double> lookDots = new ArrayList<>(candidates.size());
        for (VillagerCandidate c : candidates) {
            names.add(c.name());
            lookDots.add(c.lookDot());
        }
        Session existing = ChatModeSession.peek(player.getUUID());
        int stickyIndex = stickyIndex(existing, candidates, now);
        double lookConeCos = lookConeCos(McaConversationsConfig.COMMON.chatModeLookConeDegrees.get());
        Address address = Addressing.resolve(message.strip(), names, lookDots, stickyIndex, lookConeCos,
                reservedNameWords());
        if (address.targetIndex() < 0) {
            return List.of("No target resolved.");
        }
        VillagerCandidate target = candidates.get(address.targetIndex());
        String tier = address.named() ? "1 (named)"
                : address.targetIndex() == stickyIndex ? "2 (sticky)"
                : address.directed() ? "3 (look-at)" : "4 (ambient/nearest)";

        // Expire stale chat offers before either numbers or natural-language replies read them.
        ConversationSessions.peek(player.getUUID(), now);
        IntentIndex index = ChatIntentLoader.active();
        String currentQuestion = contextFor(existing, target);
        List<String> offered = currentQuestion == null
                ? List.of() : ChatModeSession.currentAnswers(player.getUUID());

        NormalizedMessage normalized = Normalizer.normalize(address.message(), index.synonyms(), player.getLanguage());
        List<Scored> ranked = IntentMatcher.rank(index, normalized, currentQuestion, offered);
        Set<String> eligibleIds = new HashSet<>();
        List<Scored> eligible = new ArrayList<>();
        for (Scored s : ranked) {
            if (GatePreview.eligible(target.entity(), player, s)) {
                eligibleIds.add(s.id());
                eligible.add(s);
            }
        }
        double minScore = McaConversationsConfig.COMMON.chatModeMinScore.get();
        double ambientMinScore = McaConversationsConfig.COMMON.chatModeAmbientMinScore.get();
        Decision directed = IntentMatcher.decide(eligible, true, minScore, ambientMinScore);
        Decision ambient = IntentMatcher.decide(eligible, false, minScore, ambientMinScore);

        List<String> out = new ArrayList<>();
        out.add("target: " + (target.name().isBlank() ? "villager" : target.name())
                + " — tier " + tier + (currentQuestion != null ? " — context " + currentQuestion : ""));
        out.add("stems: " + String.join(" ", normalized.contentStems)
                + (normalized.negatedStems.isEmpty() ? "" : " | negated: " + String.join(" ", normalized.negatedStems)));
        out.addAll(formatRanked(ranked, eligibleIds, 5));
        out.add(String.format("directed(≥%.2f): %s%s — ambient(≥%.2f): %s", minScore,
                directed.outcome(), directed.chosen() != null ? " " + directed.chosen().id() : "",
                ambientMinScore, ambient.outcome()));
        return out;
    }

    /** Pure formatting: top-{@code limit} ranked intents, gate-ineligible ones marked. */
    static List<String> formatRanked(List<Scored> ranked, Set<String> eligibleIds, int limit) {
        if (ranked.isEmpty()) {
            return List.of("no intent scored above zero");
        }
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, ranked.size()); i++) {
            Scored s = ranked.get(i);
            String binding = s.isSystem() ? "system:" + s.system() : s.question() + "/" + s.answer();
            out.add(String.format("%d. %s %.3f (%s)%s%s", i + 1, s.id(), s.score(), binding,
                    s.contextScoped() ? " [ctx]" : "",
                    eligibleIds.contains(s.id()) ? "" : " [gated]"));
        }
        return out;
    }

    /** Thread-safe opt-in cache so off-thread Forge {@code ServerChatEvent} never reads player capabilities. */
    private static final java.util.concurrent.ConcurrentHashMap<UUID, Boolean> OPT_IN_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    public static void syncOptInCache(ServerPlayer player) {
        if (player == null) {
            return;
        }
        boolean enabled = ConversationsCapabilities.getChatMode(player)
                .map(ChatModePlayerState::isEnabled)
                .orElse(McaConversationsConfig.COMMON.chatModeDefaultOn.get());
        OPT_IN_CACHE.put(player.getUUID(), enabled);
    }

    public static void setOptInCache(UUID playerId, boolean enabled) {
        if (playerId != null) {
            OPT_IN_CACHE.put(playerId, enabled);
        }
    }

    public static void clearOptInCache(UUID playerId) {
        if (playerId != null) {
            OPT_IN_CACHE.remove(playerId);
        }
    }

    public static void resetOptInCache() {
        OPT_IN_CACHE.clear();
    }

    public static boolean isOptedIn(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        MinecraftServer server = player.getServer();
        if (server != null && !server.isSameThread()) {
            Boolean cached = OPT_IN_CACHE.get(player.getUUID());
            return cached != null ? cached : McaConversationsConfig.COMMON.chatModeDefaultOn.get();
        }
        boolean enabled = ConversationsCapabilities.getChatMode(player)
                .map(ChatModePlayerState::isEnabled)
                .orElse(McaConversationsConfig.COMMON.chatModeDefaultOn.get());
        OPT_IN_CACHE.put(player.getUUID(), enabled);
        return enabled;
    }

    /**
     * Lightweight pre-filter checked on {@code ServerChatEvent} so Conversations only suppresses
     * Heartstead's free-text chat listener when the player is opted into Chat Mode, already in an
     * active villager chat session, and sending a non-command message.
     */
    public static boolean shouldClaimChatForHeartstead(ServerPlayer player, String rawMessage) {
        if (player == null || rawMessage == null || player.hasDisconnected()
                || !player.isAlive() || player.isSpectator()) {
            return false;
        }
        if (!McaConversationsConfig.COMMON.enableChatMode.get() || !isOptedIn(player)) {
            return false;
        }
        String trimmed = rawMessage.strip();
        if (trimmed.isEmpty() || trimmed.startsWith("/")) {
            return false;
        }
        return ChatModeSession.hasActiveStickyOrOffer(
                player.getUUID(), player.level().getGameTime(), McaConversationsConfig.chatModeStickinessTicks());
    }
}
