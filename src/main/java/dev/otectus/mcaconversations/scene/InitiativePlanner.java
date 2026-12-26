package dev.otectus.mcaconversations.scene;

import dev.otectus.mcaconversations.FeatureId;
import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.chat.ChatDelivery;
import dev.otectus.mcaconversations.chat.UtteranceAudience;
import dev.otectus.mcaconversations.chat.VillagerAttention;
import dev.otectus.mcaconversations.compat.CapitalsCompat;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.ReputationBridge;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatPersons;
import dev.otectus.mcaconversations.conversation.ConversationCatalog;
import dev.otectus.mcaconversations.conversation.ConversationCatalogLoader;
import dev.otectus.mcaconversations.conversation.DeliveryIntent;
import dev.otectus.mcaconversations.conversation.TopicEntry;
import dev.otectus.mcaconversations.conversation.TopicGate;
import dev.otectus.mcaconversations.court.CourtMemorySavedData;
import dev.otectus.mcaconversations.history.CommitmentRecord;
import dev.otectus.mcaconversations.history.EpisodeRecord;
import dev.otectus.mcaconversations.history.History;
import dev.otectus.mcaconversations.history.NarrativeValue;
import dev.otectus.mcaconversations.history.PairHistory;
import dev.otectus.mcaconversations.history.PrivacyLevel;
import dev.otectus.mcaconversations.hub.DynamicHub;
import dev.otectus.mcaconversations.hub.HubDomain;
import dev.otectus.mcaconversations.locale.VariantPools;
import dev.otectus.mcaconversations.social.CanonicalActorIds;
import dev.otectus.mcaconversations.social.journal.SocialJournalService;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.journal.StateChangeNoticeLedger;
import dev.otectus.mcaconversations.template.SlotRenderer;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

/**
 * Villagers who bring something up — with a verified reason, an actionable follow-up route,
 * atomic reservation/delivery, and a persisted per-player notice ledger so unchanged village news
 * is never replayed in a chorus.
 */
public final class InitiativePlanner {

    /** Lang prefix for initiative bark pools. */
    public static final String PHRASE_PREFIX = "conversations.initiative.";

    /** Maximum age (in days) of an unannounced legacy episode before treating it as stale backlog. */
    public static final long MAX_BACKLOG_AGE_DAYS = 7L;

    /** Ticks a queued initiative may wait before its pending reservation lapses. */
    static final long PENDING_TTL_TICKS = 200L;
    static final int MAX_PENDING = 1024;

    private static final AtomicLong NEXT_TOKEN = new AtomicLong(1L);
    private static final Object RESERVATION_LOCK = new Object();

    /** Reservation entry pairing a monotonic token with canonical speaker, recipient, purpose, and expiry tick. */
    public record Reservation(
            long token,
            String pairKey,
            UUID canonicalSpeakerId,
            UUID recipientId,
            ScenePurpose purpose,
            long createdAtTick,
            long expiresAtTick) {
    }

    /** canonicalVillager|player -> active reservation (transient, bounded, guarded by {@link #RESERVATION_LOCK}). */
    private static final Map<String, Reservation> PENDING = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Reservation> eldest) {
            return size() > MAX_PENDING;
        }
    };

    /** player -> active player-wide reservation so two villagers never queue simultaneously for one player. */
    private static final Map<UUID, Reservation> PLAYER_PENDING = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, Reservation> eldest) {
            return size() > MAX_PENDING;
        }
    };

    public static String pairKeyFor(UUID canonicalSpeakerId, UUID playerId) {
        return (canonicalSpeakerId == null ? "?" : canonicalSpeakerId) + "|"
                + (playerId == null ? "?" : playerId);
    }

    private InitiativePlanner() {
    }

    /**
     * Concrete, verified state-change candidate with stable provenance, revision, and follow-up route.
     */
    public record StateChangeCandidate(
            UUID episodeId,
            String sourceEventKey,
            String revision,
            String topic,
            HubDomain domain,
            int salience,
            long updatedDay,
            long expiresDay) {

        /** Domain-specific phrase pool if authored, falling back to generic state_change. */
        public String domainPhraseKey() {
            return PHRASE_PREFIX + "state_change." + domain.key();
        }
    }

    /**
     * Something a villager has to say first, and the words/provenance for saying it.
     */
    public record Opening(
            ScenePurpose purpose,
            Optional<NarrativeValue> slot,
            Optional<StateChangeCandidate> stateChange) {

        public Opening(ScenePurpose purpose, Optional<NarrativeValue> slot) {
            this(purpose, slot, Optional.empty());
        }

        /** The lang key for this opening's pool (domain-specific for actionable state changes). */
        public String phrase() {
            if (purpose == ScenePurpose.STATE_CHANGE && stateChange.isPresent()) {
                String domainKey = stateChange.get().domainPhraseKey();
                if (VariantPools.hasKey("dialogue." + domainKey)) {
                    return domainKey;
                }
            }
            return PHRASE_PREFIX + purpose.key();
        }
    }

    // --- Pure detection & provenance selection ---------------------------------------------------

    static Set<ScenePurpose> candidates(PairHistory pair, List<EpisodeRecord> liveEpisodes, long today) {
        return candidates(pair, liveEpisodes, today, false, false);
    }

    static Set<ScenePurpose> candidates(PairHistory pair, List<EpisodeRecord> liveEpisodes, long today,
                                        boolean standingRemark) {
        return candidates(pair, liveEpisodes, today, standingRemark, false);
    }

    static Set<ScenePurpose> candidates(PairHistory pair, List<EpisodeRecord> liveEpisodes, long today,
                                        boolean standingRemark, boolean courtRemark) {
        return candidates(pair, liveEpisodes, today, standingRemark, courtRemark,
                null, null, null, topic -> true);
    }

    /**
     * Full pure candidate evaluator enforcing real actionable state changes, privacy, shared-event
     * deduplication, notice-ledger suppression, and follow-up topic reachability.
     */
    public static Set<ScenePurpose> candidates(
            PairHistory pair,
            List<EpisodeRecord> liveEpisodes,
            long today,
            boolean standingRemark,
            boolean courtRemark,
            UUID speakerId,
            UUID playerId,
            StateChangeNoticeLedger noticeLedger,
            Predicate<String> topicReachable) {
        Set<ScenePurpose> out = new LinkedHashSet<>();
        if (pair != null) {
            if (!pair.due(today).isEmpty()) {
                out.add(ScenePurpose.DUE_COMMITMENT);
            }
            if (pair.rupture().isPresent()) {
                out.add(ScenePurpose.REPAIR);
            }
            if (!pair.resumable(today).isEmpty()) {
                out.add(ScenePurpose.RESUME);
            }
        }
        if (selectStateChange(pair, liveEpisodes, today, speakerId, playerId, noticeLedger, topicReachable)
                .isPresent()) {
            out.add(ScenePurpose.STATE_CHANGE);
        }
        if (standingRemark) {
            out.add(ScenePurpose.STANDING_REMARK);
        }
        if (courtRemark) {
            out.add(ScenePurpose.COURT_REMARK);
        }
        return out;
    }

    /**
     * Selects the single highest-salience, verified, actionable state-change episode that this
     * player is allowed to hear, has a reachable follow-up topic, and has NOT already been
     * announced to this player at its current meaningful revision.
     */
    public static Optional<StateChangeCandidate> selectStateChange(
            PairHistory pair,
            List<EpisodeRecord> liveEpisodes,
            long today,
            UUID speakerId,
            UUID playerId,
            StateChangeNoticeLedger noticeLedger,
            Predicate<String> topicReachable) {
        if (pair == null || liveEpisodes == null || liveEpisodes.isEmpty()) {
            return Optional.empty();
        }
        OptionalLong lastTalkedOpt = pair.lastTalkedDay();
        if (lastTalkedOpt.isEmpty()) {
            return Optional.empty();
        }
        long lastTalked = lastTalkedOpt.getAsLong();
        Predicate<String> routeCheck = topicReachable == null ? t -> true : topicReachable;

        List<StateChangeCandidate> eligible = new ArrayList<>();
        for (EpisodeRecord ep : liveEpisodes) {
            if (ep == null || !ep.isLive(today)) {
                continue;
            }
            if (ep.privacy() == PrivacyLevel.SPEAKER_ONLY) {
                continue;
            }
            // Private/personal episode involving specific participants: never leak to outsiders.
            if (playerId != null && !ep.participants().isEmpty()
                    && !ep.participants().contains(playerId)
                    && ep.privacy() != PrivacyLevel.PUBLIC) {
                continue;
            }
            // Already explicitly witnessed by this player (and not an updated participant thread): not news.
            if (playerId != null && ep.witnessedBy().contains(playerId.toString())
                    && !ep.participants().contains(playerId)) {
                continue;
            }
            // Must have moved on after last talk, OR had a genuine non-initial same-day transition.
            boolean movedAfterTalk = ep.updatedDay() > lastTalked;
            boolean sameDayProgression = ep.updatedDay() == lastTalked
                    && ep.updatedDay() == today
                    && ep.createdDay() <= today
                    && (ep.state().isTerminal()
                        || ep.state() != dev.otectus.mcaconversations.history.EpisodeState.ACTIVE
                        || !ep.consumedMilestones().isEmpty());
            if (!movedAfterTalk && !sameDayProgression) {
                continue;
            }
            // Conservative legacy-backlog guard: stale updates older than MAX_BACKLOG_AGE_DAYS are not
            // announced unprompted when upgrading an older world.
            if (today - ep.updatedDay() > MAX_BACKLOG_AGE_DAYS) {
                continue;
            }

            String topic = DynamicHub.topicOf(ep);
            Optional<HubDomain> domain = HubDomain.ofTopic(topic);
            if (domain.isEmpty() || !routeCheck.test(topic)) {
                continue; // No verified, playable follow-up route: suppress the teaser.
            }

            String sourceEventKey = sourceEventKeyFor(ep);
            String revision = revisionFor(ep);
            if (noticeLedger != null && playerId != null) {
                if (noticeLedger.hasDelivered(playerId, sourceEventKey, revision)
                        || noticeLedger.hasDeliveredForEpisode(playerId, speakerId, ep.id(), revision)) {
                    continue; // Already announced at this exact revision to this player.
                }
            }

            long expiresDay = ep.expiresDay().isPresent()
                    ? ep.expiresDay().getAsLong()
                    : today + MAX_BACKLOG_AGE_DAYS;
            eligible.add(new StateChangeCandidate(
                    ep.id(), sourceEventKey, revision, topic, domain.get(),
                    ep.salience(), ep.updatedDay(), expiresDay));
        }
        if (eligible.isEmpty()) {
            return Optional.empty();
        }
        eligible.sort(Comparator
                .comparingInt(StateChangeCandidate::salience).reversed()
                .thenComparing(Comparator.comparingLong(StateChangeCandidate::updatedDay).reversed())
                .thenComparing(StateChangeCandidate::sourceEventKey)
                .thenComparing(StateChangeCandidate::episodeId));
        return Optional.of(eligible.get(0));
    }

    /**
     * Derives a stable source-event key. Public village-wide episodes shared by multiple witnesses
     * collapse onto one shared source key so 20 residents never repeat the same public news;
     * personal episodes remain scoped to their own episode UUID.
     */
    public static String sourceEventKeyFor(EpisodeRecord ep) {
        if (ep == null) {
            return "";
        }
        if (ep.privacy() == PrivacyLevel.PUBLIC) {
            return "shared:" + ep.kind() + ":" + ep.subject() + ":" + ep.createdDay();
        }
        return "ep:" + ep.id();
    }

    /**
     * Derives a meaningful content revision from state, payload, and milestones (excluding bare
     * timestamp refreshes) so reloads or timestamp bumps never produce a spurious new revision,
     * while genuine same-day state or fact changes do.
     */
    public static String revisionFor(EpisodeRecord ep) {
        if (ep == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(ep.state().key());
        if (!ep.payload().isEmpty()) {
            TreeMap<String, String> sorted = new TreeMap<>();
            ep.payload().forEach((k, v) -> sorted.put(k, v.kind().name() + ":" + v.raw()));
            sb.append('#').append(Integer.toHexString(sorted.toString().hashCode()));
        }
        if (!ep.consumedMilestones().isEmpty()) {
            sb.append('~').append(Integer.toHexString(new java.util.TreeSet<>(ep.consumedMilestones()).hashCode()));
        }
        return sb.toString().toLowerCase(Locale.ROOT);
    }

    static Optional<NarrativeValue> slotFor(ScenePurpose purpose, PairHistory pair, long today) {
        if (purpose != ScenePurpose.DUE_COMMITMENT || pair == null) {
            return Optional.empty();
        }
        return pair.due(today).stream().findFirst().map(CommitmentRecord::target);
    }

    /** What this villager would raise with this player right now, if anything. */
    public static Optional<Opening> find(Entity villager, ServerPlayer player, long today) {
        if (villager == null || player == null
                || !McaConversationsConfig.dynamicFeature(FeatureId.HISTORY, false)) {
            return Optional.empty();
        }
        if (MobCompatPersons.isNonSocialPerson(villager)) {
            return Optional.empty();
        }
        Optional<Boolean> maySocialize = MobCompatBridge.maySocialize(villager, player);
        if (maySocialize.isPresent() && !maySocialize.get()) {
            return Optional.empty();
        }
        try {
            PairHistory pair = History.pair(villager, player).orElse(null);
            List<EpisodeRecord> live = History.of(villager)
                    .map(history -> history.liveEpisodes(today))
                    .orElse(List.of());
            StateChangeNoticeLedger ledger = player.getServer() == null
                    ? null
                    : SocialLifeSavedData.get(player.getServer()).stateChangeNotices();
            UUID canonicalSpeaker = SocialJournalService.resolveCanonicalCharacterId(villager);
            ConversationCatalog catalog = ConversationCatalogLoader.active();
            boolean hasCatalog = !catalog.topics().isEmpty();
            Predicate<String> topicReachable = topic -> {
                Optional<TopicEntry> entry = catalog.topic(topic);
                return entry.map(e -> TopicGate.allows(e, villager, player)).orElse(!hasCatalog);
            };
            Optional<StateChangeCandidate> sc = selectStateChange(
                    pair, live, today, canonicalSpeaker, player.getUUID(), ledger, topicReachable);
            Set<ScenePurpose> candidates = new LinkedHashSet<>();
            if (pair != null) {
                if (!pair.due(today).isEmpty()) {
                    candidates.add(ScenePurpose.DUE_COMMITMENT);
                }
                if (pair.rupture().isPresent()) {
                    candidates.add(ScenePurpose.REPAIR);
                }
                if (!pair.resumable(today).isEmpty()) {
                    candidates.add(ScenePurpose.RESUME);
                }
            }
            if (dev.otectus.mcaconversations.social.flow.InterruptedConversationCache
                    .peekResumable(player.getUUID(), villager.getUUID(), gameTime(villager)).isPresent()) {
                candidates.add(ScenePurpose.RESUME);
            }
            if (sc.isPresent()) {
                candidates.add(ScenePurpose.STATE_CHANGE);
            }
            if (ReputationBridge.hasStandingRemark(player, villager, gameTime(villager))) {
                candidates.add(ScenePurpose.STANDING_REMARK);
            }
            if (hasCourtRemark(villager, today)) {
                candidates.add(ScenePurpose.COURT_REMARK);
            }
            if (candidates.isEmpty()) {
                return Optional.empty();
            }
            // Arbitrate competing purposes through DialoguePriorityArbitrator with per-pair fact cooldowns.
            List<dev.otectus.mcaconversations.social.flow.DialoguePriorityArbitrator.DialogueCandidate> arbCandidates =
                    new ArrayList<>(candidates.size());
            Map<String, ScenePurpose> purposeById = new LinkedHashMap<>();
            for (ScenePurpose p : candidates) {
                String cid = "initiative:" + p.key();
                purposeById.put(cid, p);
                Optional<String> factId = switch (p) {
                    case STATE_CHANGE -> sc.map(StateChangeCandidate::sourceEventKey);
                    case STANDING_REMARK, COURT_REMARK -> Optional.of(cid);
                    default -> Optional.empty();
                };
                int rev = p == ScenePurpose.STATE_CHANGE && sc.isPresent() ? sc.get().revision().hashCode() : 0;
                int weight = p == ScenePurpose.STATE_CHANGE && sc.isPresent() ? sc.get().salience() : 10;
                arbCandidates.add(new dev.otectus.mcaconversations.social.flow.DialoguePriorityArbitrator.DialogueCandidate(
                        cid,
                        mapPurposeToTier(p),
                        PHRASE_PREFIX + p.key(),
                        factId,
                        rev,
                        weight,
                        true,
                        p != ScenePurpose.REPAIR));
            }
            var rel = player.getServer() == null ? null
                    : dev.otectus.mcaconversations.social.relationship.RelationshipService
                            .inspect(player.getServer(), villager, player);
            var tracker = player.getServer() == null ? null
                    : SocialLifeSavedData.get(player.getServer()).factMentions();
            boolean hasTension = rel != null && rel.resentment() >= 0.35F;
            Optional<ScenePurpose> winner = dev.otectus.mcaconversations.social.flow.DialoguePriorityArbitrator
                    .arbitrate(arbCandidates, rel, hasTension, tracker, canonicalSpeaker, player.getUUID(),
                            today, dev.otectus.mcaconversations.social.information.FactMentionTracker.DEFAULT_COOLDOWN_DAYS,
                            false, false)
                    .map(open -> purposeById.get(open.leadClause().candidateId()));
            if (winner.isEmpty()) {
                winner = InitiativeGate.mostImportant(candidates);
            }
            return winner.map(purpose -> new Opening(
                    purpose,
                    slotFor(purpose, pair, today),
                    purpose == ScenePurpose.STATE_CHANGE ? sc : Optional.empty()));
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("initiative planning failed; villager stays quiet", t);
            return Optional.empty();
        }
    }

    /**
     * Finds, gates, reserves atomically, and queues one initiative line.
     *
     * <p>Reserves BEFORE calling {@link #speak} with a monotonic token so synchronous callbacks,
     * delayed callbacks, dropped lines, and stale receipts are all handled atomically.
     */
    public static boolean tryRaise(Entity villager, ServerPlayer player, long today, long now) {
        if (villager == null || player == null) {
            return false;
        }
        try {
            UUID playerId = player.getUUID();
            UUID canonicalSpeaker = CanonicalActorIds.of(villager);
            String pendingKey = pairKeyFor(canonicalSpeaker, playerId);
            if (pending(pendingKey, now) || hasPlayerPendingReservation(playerId, now)) {
                InitiativeGate.recordTrace(playerId, now, "initiative", "pending", canonicalSpeaker,
                        false, false, "SUPPRESSED", "another unsolicited line is already in flight");
                return false;
            }
            Optional<Opening> openingOpt = find(villager, player, today);
            if (openingOpt.isEmpty()) {
                return false;
            }
            Opening opening = openingOpt.get();
            ScenePurpose purpose = opening.purpose();
            InitiativeGate.Decision decision = InitiativeGate.decide(
                    villager, player, purpose, false, InitiativeGate.Weight.FULL, today, now);
            if (decision.refused()) {
                boolean quiet = InitiativeGate.isQuietSuppressedFor(villager, player);
                InitiativeGate.recordTrace(playerId, now, "initiative", purpose.key(), canonicalSpeaker,
                        false, quiet, "SUPPRESSED", decision.reason());
                return false;
            }

            long token = reserve(pendingKey, canonicalSpeaker, playerId, purpose, now);
            if (token < 0L) {
                return false;
            }
            java.util.function.BooleanSupplier deliveryGate = () -> {
                if (!villager.isAlive() || villager.isRemoved()
                        || player.hasDisconnected() || !player.isAlive() || player.isSpectator()
                        || villager.level() != player.level()) {
                    return false;
                }
                long deliveredAt = villager.getServer() == null ? now
                        : villager.getServer().overworld().getGameTime();
                long deliveredDay = villager.getServer() == null ? today
                        : WorldClock.gameDay(villager.getServer());
                if (!isReservationValid(pendingKey, playerId, token, deliveredAt)) {
                    return false;
                }
                if (InitiativeGate.decide(villager, player, purpose, false,
                        InitiativeGate.Weight.FULL, deliveredDay, deliveredAt).refused()) {
                    return false;
                }
                if (purpose == ScenePurpose.STATE_CHANGE && opening.stateChange().isPresent()) {
                    StateChangeCandidate sc = opening.stateChange().get();
                    boolean stillLive = History.of(villager)
                            .flatMap(h -> h.episode(sc.episodeId()))
                            .filter(ep -> ep.isLive(deliveredDay))
                            .isPresent();
                    if (!stillLive) {
                        return false;
                    }
                    if (villager.getServer() != null) {
                        StateChangeNoticeLedger ledger =
                                SocialLifeSavedData.get(villager.getServer()).stateChangeNotices();
                        if (ledger.hasDelivered(playerId, sc.sourceEventKey(), sc.revision())
                                || ledger.hasDeliveredForEpisode(playerId, canonicalSpeaker, sc.episodeId(), sc.revision())) {
                            return false;
                        }
                    }
                }
                return true;
            };
            Runnable onDelivered = () -> {
                long deliveredAt = villager.getServer() == null ? now
                        : villager.getServer().overworld().getGameTime();
                if (!consumeReservation(pendingKey, playerId, token, deliveredAt)) {
                    return; // Stale or replaced receipt: do not commit twice.
                }
                long deliveredDay = villager.getServer() == null ? today
                        : WorldClock.gameDay(villager.getServer());
                commit(villager, player, opening, deliveredDay, deliveredAt);
                InitiativeGate.recordTrace(playerId, deliveredAt, "initiative", purpose.key(), canonicalSpeaker,
                        true, false, "DELIVERED", "delivered");
            };
            Runnable onDropped = () -> {
                releaseReservation(pendingKey, playerId, token);
                long droppedAt = villager.getServer() == null ? now
                        : villager.getServer().overworld().getGameTime();
                InitiativeGate.recordTrace(playerId, droppedAt, "initiative", purpose.key(), canonicalSpeaker,
                        false, InitiativeGate.isQuietSuppressedFor(villager, player),
                        "DROPPED", "dropped_before_delivery");
            };

            if (!speak(villager, player, opening, deliveryGate, onDelivered, onDropped)) {
                releaseReservation(pendingKey, playerId, token);
                InitiativeGate.recordTrace(playerId, now, "initiative", purpose.key(), canonicalSpeaker,
                        false, false, "DROPPED", "no_line_resolved");
                return false;
            }
            return true;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("initiative delivery failed; villager stays quiet", t);
            return false;
        }
    }

    /**
     * Reserves pair and player slots atomically before scheduling delivery.
     * Returns a positive token on success, or {@code -1L} if either slot is already reserved.
     */
    public static long reserve(String pairKey, UUID playerId, long now) {
        return reserve(pairKey, null, playerId, null, now);
    }

    /**
     * Reserves pair and player slots atomically with full speaker/purpose metadata.
     * Returns a positive token on success, or {@code -1L} if either slot is already reserved.
     */
    public static long reserve(String pairKey, UUID canonicalSpeakerId, UUID playerId,
                               ScenePurpose purpose, long now) {
        synchronized (RESERVATION_LOCK) {
            if ((pairKey != null && pendingLocked(pairKey, now))
                    || (playerId != null && hasPlayerPendingLocked(playerId, now))) {
                return -1L;
            }
            long token = NEXT_TOKEN.incrementAndGet();
            Reservation res = new Reservation(
                    token, pairKey, canonicalSpeakerId, playerId, purpose, now, now + PENDING_TTL_TICKS);
            if (pairKey != null) {
                PENDING.put(pairKey, res);
            }
            if (playerId != null) {
                PLAYER_PENDING.put(playerId, res);
            }
            return token;
        }
    }

    /**
     * True iff {@code token} is positive, unexpired at {@code now}, and currently owns BOTH required
     * {@code pairKey} and {@code playerId} reservation slots.
     */
    public static boolean isReservationValid(String pairKey, UUID playerId, long token, long now) {
        if (token <= 0L) {
            return false;
        }
        synchronized (RESERVATION_LOCK) {
            if (pairKey != null) {
                Reservation pairRes = PENDING.get(pairKey);
                if (pairRes == null || pairRes.token() != token) {
                    return false;
                }
                if (now >= pairRes.expiresAtTick()) {
                    PENDING.remove(pairKey);
                    return false;
                }
            }
            if (playerId != null) {
                Reservation playerRes = PLAYER_PENDING.get(playerId);
                if (playerRes == null || playerRes.token() != token) {
                    return false;
                }
                if (now >= playerRes.expiresAtTick()) {
                    PLAYER_PENDING.remove(playerId);
                    return false;
                }
            }
            return pairKey != null || playerId != null;
        }
    }

    /** Consumes a reservation atomically iff {@code token} still owns all required slots. */
    public static boolean consumeReservation(String pairKey, UUID playerId, long token) {
        return consumeReservation(pairKey, playerId, token, -1L);
    }

    /**
     * Consumes a reservation atomically iff {@code token} still owns all required slots and
     * (when {@code now >= 0}) has not expired. Never disturbs a newer replacement token.
     */
    public static boolean consumeReservation(String pairKey, UUID playerId, long token, long now) {
        if (token <= 0L) {
            return false;
        }
        synchronized (RESERVATION_LOCK) {
            Reservation pairRes = pairKey == null ? null : PENDING.get(pairKey);
            Reservation playerRes = playerId == null ? null : PLAYER_PENDING.get(playerId);
            boolean pairMatches = pairKey == null
                    || (pairRes != null && pairRes.token() == token && (now < 0L || now < pairRes.expiresAtTick()));
            boolean playerMatches = playerId == null
                    || (playerRes != null && playerRes.token() == token && (now < 0L || now < playerRes.expiresAtTick()));
            if (!pairMatches || !playerMatches || (pairKey == null && playerId == null)) {
                // Clean up any half-leftover matching ONLY this old token, never a newer replacement.
                if (pairKey != null && pairRes != null && pairRes.token() == token) {
                    PENDING.remove(pairKey);
                }
                if (playerId != null && playerRes != null && playerRes.token() == token) {
                    PLAYER_PENDING.remove(playerId);
                }
                return false;
            }
            if (pairKey != null) {
                PENDING.remove(pairKey);
            }
            if (playerId != null) {
                PLAYER_PENDING.remove(playerId);
            }
            return true;
        }
    }

    /** Releases a failed or dropped reservation matching {@code token} without disturbing newer tokens. */
    public static void releaseReservation(String pairKey, UUID playerId, long token) {
        if (token <= 0L) {
            return;
        }
        synchronized (RESERVATION_LOCK) {
            if (pairKey != null) {
                Reservation cur = PENDING.get(pairKey);
                if (cur != null && cur.token() == token) {
                    PENDING.remove(pairKey);
                }
            }
            if (playerId != null) {
                Reservation cur = PLAYER_PENDING.get(playerId);
                if (cur != null && cur.token() == token) {
                    PLAYER_PENDING.remove(playerId);
                }
            }
        }
    }

    /** True while an initiative for this pair is queued and not yet delivered or lapsed. */
    static boolean pending(String key, long now) {
        if (key == null) {
            return false;
        }
        synchronized (RESERVATION_LOCK) {
            return pendingLocked(key, now);
        }
    }

    private static boolean pendingLocked(String key, long now) {
        Reservation res = PENDING.get(key);
        if (res == null) {
            return false;
        }
        if (now >= res.expiresAtTick()) {
            PENDING.remove(key);
            return false;
        }
        return true;
    }

    /** True while ANY ordinary unsolicited line is already in flight for {@code playerId}. */
    public static boolean hasPlayerPendingReservation(UUID playerId, long now) {
        if (playerId == null) {
            return false;
        }
        synchronized (RESERVATION_LOCK) {
            return hasPlayerPendingLocked(playerId, now);
        }
    }

    private static boolean hasPlayerPendingLocked(UUID playerId, long now) {
        Reservation res = PLAYER_PENDING.get(playerId);
        if (res == null) {
            return false;
        }
        if (now >= res.expiresAtTick()) {
            PLAYER_PENDING.remove(playerId);
            return false;
        }
        return true;
    }

    public static void clearPlayer(UUID playerId) {
        if (playerId == null) {
            return;
        }
        String suffix = "|" + playerId;
        synchronized (RESERVATION_LOCK) {
            PLAYER_PENDING.remove(playerId);
            PENDING.keySet().removeIf(k -> k.endsWith(suffix));
        }
    }

    /** Test seam and server-stop path. */
    public static void resetPending() {
        synchronized (RESERVATION_LOCK) {
            PENDING.clear();
            PLAYER_PENDING.clear();
        }
    }

    /** Backwards-compatible commit helper. */
    static void commit(Entity villager, ServerPlayer player, ScenePurpose purpose, long today, long now) {
        commit(villager, player, new Opening(purpose, Optional.empty(), Optional.empty()), today, now);
    }

    /**
     * What a delivered initiative spends. Runs once, from the line's delivery receipt, using the
     * delivery clock (safe across midnight), and never for a dropped line.
     */
    static void commit(Entity villager, ServerPlayer player, Opening opening, long deliveredDay, long deliveredAt) {
        ScenePurpose purpose = opening.purpose();
        if (purpose == ScenePurpose.COURT_REMARK) {
            markCourtRemarked(villager);
        }
        if (purpose == ScenePurpose.STANDING_REMARK) {
            ReputationBridge.consumeStandingRemark(player.getUUID(), deliveredAt);
        }
        InitiativeGate.record(villager, player, purpose, InitiativeGate.Weight.FULL, deliveredDay, deliveredAt);
        if (villager.getServer() != null) {
            SocialLifeSavedData life = SocialLifeSavedData.get(villager.getServer());
            UUID canonicalSpeaker = SocialJournalService.resolveCanonicalCharacterId(villager);
            life.recordFactMention(
                    canonicalSpeaker, player.getUUID(),
                    "initiative:" + purpose.key(), deliveredDay, 0);
            if (purpose == ScenePurpose.STATE_CHANGE && opening.stateChange().isPresent()) {
                StateChangeCandidate sc = opening.stateChange().get();
                life.recordFactMention(
                        canonicalSpeaker, player.getUUID(),
                        sc.sourceEventKey(), deliveredDay, sc.revision().hashCode());
                life.recordStateChangeNoticeDelivered(player.getUUID(),
                        new StateChangeNoticeLedger.DeliveredNotice(
                                sc.sourceEventKey(),
                                sc.revision(),
                                canonicalSpeaker,
                                sc.episodeId(),
                                sc.topic(),
                                sc.domain().key(),
                                deliveredDay,
                                sc.expiresDay(),
                                false));
            }
        }
        attend(villager, player, deliveredAt);
    }

    private static boolean speak(Entity villager, ServerPlayer player, Opening opening,
                                 java.util.function.BooleanSupplier deliveryGate,
                                 Runnable onDelivered, Runnable onDropped) {
        List<Object> args = new ArrayList<>(1);
        opening.slot().ifPresent(value -> args.add(render(value, villager, player)));
        Optional<Component> line = McaCompat
                .getDialogueLine(villager, player, opening.phrase(), args.toArray())
                .map(built -> (Component) built);
        if (line.isEmpty()) {
            return false;
        }
        Component finalLine = preserveWarmGreeting(villager, player, opening.purpose(), line.get());
        // Player-specific updates (state changes, promises, repairs, resumes) are strictly private
        // to the recipient so bystanders never see or hear another player's personal news.
        UtteranceAudience audience = isPrivateInitiative(opening.purpose())
                ? UtteranceAudience.participantOnly("personal initiative: " + opening.purpose().key())
                : null;
        ChatDelivery.villagerSays(villager, player, finalLine, 0,
                audience,
                DeliveryIntent.initiative(deliveryGate, onDelivered, onDropped));
        return true;
    }

    static boolean isPrivateInitiative(ScenePurpose purpose) {
        return purpose == ScenePurpose.STATE_CHANGE
                || purpose == ScenePurpose.DUE_COMMITMENT
                || purpose == ScenePurpose.REPAIR
                || purpose == ScenePurpose.RESUME;
    }

    private static Component preserveWarmGreeting(
            Entity villager,
            ServerPlayer player,
            ScenePurpose purpose,
            Component leadLine) {
        if (villager == null || player == null || villager.getServer() == null || purpose == ScenePurpose.REPAIR) {
            return leadLine;
        }
        try {
            var rel = dev.otectus.mcaconversations.social.relationship.RelationshipService
                    .inspect(villager.getServer(), villager, player);
            var candidate = new dev.otectus.mcaconversations.social.flow.DialoguePriorityArbitrator.DialogueCandidate(
                    "initiative:" + purpose.key(),
                    mapPurposeToTier(purpose),
                    "conversations.initiative." + purpose.key(),
                    Optional.empty(),
                    0,
                    10,
                    true,
                    true);
            var headerOpt = dev.otectus.mcaconversations.social.flow.DialoguePriorityArbitrator
                    .buildWarmGreetingHeader(rel, rel.resentment() >= 0.35F, candidate);
            if (headerOpt.isPresent()) {
                Optional<Component> greeting = McaCompat
                        .getDialogueLine(villager, player, headerOpt.get().salutationKey())
                        .map(built -> (Component) built);
                if (greeting.isPresent()) {
                    return Component.empty()
                            .append(greeting.get())
                            .append(" ")
                            .append(leadLine);
                }
            }
        } catch (Throwable ignored) {
        }
        return leadLine;
    }

    public static dev.otectus.mcaconversations.api.v1.model.DialoguePriorityTier mapPurposeToTier(ScenePurpose purpose) {
        if (purpose == null) {
            return dev.otectus.mcaconversations.api.v1.model.DialoguePriorityTier.ORDINARY_CONVERSATION;
        }
        return switch (purpose) {
            case REPAIR -> dev.otectus.mcaconversations.api.v1.model.DialoguePriorityTier.URGENT_INTERACTION;
            case DUE_COMMITMENT -> dev.otectus.mcaconversations.api.v1.model.DialoguePriorityTier.APPLICABLE_PROMISE;
            case RESUME -> dev.otectus.mcaconversations.api.v1.model.DialoguePriorityTier.RECENT_SHARED_EVENT;
            case STATE_CHANGE -> dev.otectus.mcaconversations.api.v1.model.DialoguePriorityTier.RESIDENT_AMBITION;
            case STANDING_REMARK, COURT_REMARK -> dev.otectus.mcaconversations.api.v1.model.DialoguePriorityTier.KNOWN_PUBLIC_DEVELOPMENT;
            default -> dev.otectus.mcaconversations.api.v1.model.DialoguePriorityTier.ORDINARY_CONVERSATION;
        };
    }

    private static boolean hasCourtRemark(Entity villager, long today) {
        try {
            if (!McaConversationsConfig.COMMON.capitalRoleRemarkEnabled.get()
                    || !CapitalsCompat.isActive()
                    || !(villager.level() instanceof ServerLevel level)
                    || level.getServer() == null) {
                return false;
            }
            return CourtMemorySavedData.get(level.getServer())
                    .freshChange(villager.getUUID(), today,
                            McaConversationsConfig.COMMON.capitalRoleRemarkDays.get())
                    .isPresent();
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("court remark check failed; villager stays quiet", t);
            return false;
        }
    }

    private static void markCourtRemarked(Entity villager) {
        try {
            if (villager.level() instanceof ServerLevel level && level.getServer() != null) {
                CourtMemorySavedData.get(level.getServer()).markRemarked(villager.getUUID());
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("court remark could not be marked spoken", t);
        }
    }

    private static long gameTime(Entity villager) {
        return villager.level() instanceof ServerLevel level ? level.getGameTime() : 0L;
    }

    private static Component render(NarrativeValue value, Entity villager, ServerPlayer player) {
        ServerLevel level = villager.level() instanceof ServerLevel serverLevel ? serverLevel : null;
        return SlotRenderer.render(value, level, "", player);
    }

    private static void attend(Entity villager, ServerPlayer player, long now) {
        int ticks = McaConversationsConfig.chatModeAttentionTicks();
        if (ticks > 0) {
            VillagerAttention.hold(villager, player, now + ticks,
                    dev.otectus.mcaconversations.chat.AttentionLedger.Source.CONVERSATION);
        }
    }
}
