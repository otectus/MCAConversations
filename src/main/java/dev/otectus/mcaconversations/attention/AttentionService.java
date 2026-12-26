package dev.otectus.mcaconversations.attention;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.McaBridge;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.ServerEpoch;
import dev.otectus.mcaconversations.conversation.AgeGroup;
import dev.otectus.mcaconversations.conversation.ContentOperation;
import dev.otectus.mcaconversations.conversation.ConversationCatalogLoader;
import dev.otectus.mcaconversations.conversation.ConversationPresence;
import dev.otectus.mcaconversations.conversation.DeliveryReceipt;
import dev.otectus.mcaconversations.conversation.TopicEntry;
import dev.otectus.mcaconversations.expression.ExpressionDirector;
import dev.otectus.mcaconversations.history.EpisodeRecord;
import dev.otectus.mcaconversations.history.History;
import dev.otectus.mcaconversations.history.SharedThreadRecord;
import dev.otectus.mcaconversations.network.AttentionDeltaS2C;
import dev.otectus.mcaconversations.network.AttentionEntry;
import dev.otectus.mcaconversations.network.AttentionSnapshotS2C;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import dev.otectus.mcaconversations.network.PresentationPreferences;
import dev.otectus.mcaconversations.progress.Progress;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Per-player attention signals: which nearby villagers have something new, available and permitted for
 * this player, kept in step with the client by snapshots and deltas (handoff §5, §8.2, §8.5). Server
 * thread only.
 *
 * <h2>Budgets</h2>
 *
 * <p>Each player is refreshed once per {@value #REFRESH_SLOTS} ticks, the players spread across those
 * ticks on their own phase (half a period away from the greeting scan). A refresh looks at no more than
 * {@value #MAX_VILLAGERS_PER_REFRESH} nearby villagers — the conversation partner and the closest first,
 * the rest rotating — and only queues them; at most {@value #MAX_PAIRS_PER_TICK} pairs are evaluated per
 * tick, in arrival order, so a burst waits rather than lengthening a tick. Changes go out as deltas; a
 * snapshot is sent only after login, a world change, a reload or an overflow.
 *
 * <h2>Lifecycle of a signal</h2>
 *
 * <p>Offered when a provider's source is new to this player, reachable through its real entry, and
 * allowed by its rule. Looking at it or walking past changes nothing. Opening the villager hides it on
 * the client; it clears when the line that answers it is delivered — not when the menu opens, not when a
 * line is queued — and then only for the player who heard it. Snoozing hides it and keeps it new.
 */
public final class AttentionService {

    static final int REFRESH_SLOTS = 40;
    static final int REFRESH_OFFSET = 20;
    static final int MAX_PAIRS_PER_TICK = 16;
    static final int MAX_VILLAGERS_PER_REFRESH = 32;
    static final int MAX_OFFERS_PER_PLAYER = 32;
    static final int MAX_QUEUE = 4096;
    static final int MAX_VIEWERS = 1024;
    /** The client drops an entry this long after its last refresh; refreshed at half that. */
    static final long LEASE_TICKS = 400L;
    static final long SNOOZE_RATE_TICKS = 10L;
    static final double INVITATION_RANGE = 8.0D;

    record Pair(UUID player, UUID villager) {
    }

    /** One signal this player is being shown. */
    public record Offer(UUID actor, int entityId, long token, int wire, AttentionCandidate candidate,
                        AttentionRule rule, AttentionCategory shown, String labelKey, boolean fresh, long since,
                        long expiry) {
        AttentionEntry entry() {
            return new AttentionEntry(actor, entityId, token, shown.key(), rule.urgency(), labelKey, wire, expiry,
                    fresh);
        }

        Offer leased(long until) {
            return new Offer(actor, entityId, token, wire, candidate, rule, shown, labelKey, fresh, since, until);
        }
    }

    static final class Viewer {
        final Map<UUID, Offer> offers = new LinkedHashMap<>();
        final Map<UUID, Offer> upserts = new LinkedHashMap<>();
        final Set<UUID> removals = new LinkedHashSet<>();
        long revision;
        boolean snapshotDue = true;
        boolean sentToClient;
        int cursor;
        int nextWire = 1;
        long lastSnooze = Long.MIN_VALUE;
        ResourceKey<Level> dimension;
    }

    private static final Map<UUID, Viewer> VIEWERS = new LinkedHashMap<>();
    private static final Deque<Pair> QUEUE = new ArrayDeque<>();
    private static final Set<Pair> QUEUED = new HashSet<>();
    private static final Map<String, Long> STATS = new TreeMap<>();
    private static boolean wasEnabled;

    private AttentionService() {
    }

    // --- the tick ---------------------------------------------------------------------------------

    public static void tick(MinecraftServer server, long tick) {
        boolean enabled = McaConversationsConfig.attentionEnabled() && McaBridge.isAvailable();
        if (!enabled) {
            if (wasEnabled) {
                clearAll(server);
            }
            wasEnabled = false;
            return;
        }
        wasEnabled = true;
        long now = server.overworld().getGameTime();
        long today = dev.otectus.mcaconversations.util.WorldClock.gameDay(server);
        try (ContentOperation ignored = ContentOperation.open()) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                Viewer viewer = viewer(player.getUUID());
                if (viewer == null) {
                    continue;
                }
                if (viewer.dimension != player.level().dimension()) {
                    // A world change: nothing from the previous dimension may stay on screen.
                    viewer.dimension = player.level().dimension();
                    viewer.offers.clear();
                    viewer.upserts.clear();
                    viewer.removals.clear();
                    viewer.snapshotDue = true;
                }
                if (Math.floorMod(player.getUUID().hashCode() + REFRESH_OFFSET, REFRESH_SLOTS)
                        == Math.floorMod(tick, REFRESH_SLOTS)) {
                    refresh(player, viewer, now);
                }
            }
            if (!QUEUE.isEmpty()) {
                NoveltyLedgerSavedData data = NoveltyLedgerSavedData.get(server);
                for (int i = 0; i < MAX_PAIRS_PER_TICK && !QUEUE.isEmpty(); i++) {
                    Pair pair = QUEUE.pollFirst();
                    QUEUED.remove(pair);
                    evaluate(server, data, pair, today, now);
                }
            }
            flush(server);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("attention tick failed; signals will catch up next refresh", t);
        }
    }

    private static void refresh(ServerPlayer player, Viewer viewer, long now) {
        if (!PresentationPreferences.wantsSignals(player.getUUID())) {
            pruneWhenSignalsOff(viewer, now);
            return;
        }
        double distance = McaConversationsConfig.attentionInterestDistance();
        ServerLevel level = player.serverLevel();
        List<Entity> nearby = level.getEntities((Entity) null, player.getBoundingBox().inflate(distance),
                entity -> entity.isAlive() && McaCompat.isMcaVillager(entity)
                        && dev.otectus.mcaconversations.compat.Townstead.canTalk(entity)
                        // A raider's or suspended proxy's hidden person (MCA: Mob Compatibility) never signals interest.
                        && !dev.otectus.mcaconversations.compat.mobcompat.MobCompatPersons.isNonSocialPerson(entity)
                        && entity.distanceToSqr(player) <= distance * distance);
        UUID partner = ConversationPresence.ofPlayer(player.getUUID())
                .map(dev.otectus.mcaconversations.conversation.ConversationHandle::villagerId).orElse(null);
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);
        nearby.sort(Comparator.<Entity>comparingInt(entity -> entity.getUUID().equals(partner) ? 0 : 1)
                .thenComparingInt(entity -> attending(eye, look, entity) ? 0 : 1)
                .thenComparingDouble(entity -> entity.distanceToSqr(player)));
        Set<UUID> present = new HashSet<>();
        nearby.forEach(entity -> present.add(entity.getUUID()));
        List<Entity> chosen = new ArrayList<>(Math.min(nearby.size(), MAX_VILLAGERS_PER_REFRESH));
        int head = Math.min(nearby.size(), MAX_VILLAGERS_PER_REFRESH / 2);
        chosen.addAll(nearby.subList(0, head));
        List<Entity> rest = nearby.subList(head, nearby.size());
        if (!rest.isEmpty()) {
            int room = MAX_VILLAGERS_PER_REFRESH - head;
            int start = Math.floorMod(viewer.cursor, rest.size());
            for (int i = 0; i < Math.min(room, rest.size()); i++) {
                chosen.add(rest.get((start + i) % rest.size()));
            }
            viewer.cursor = start + Math.min(room, rest.size());
        }
        for (Entity villager : chosen) {
            enqueue(new Pair(player.getUUID(), villager.getUUID()));
        }
        // Gone from the interest range: the signal goes with it.
        for (UUID actor : new ArrayList<>(viewer.offers.keySet())) {
            if (!present.contains(actor)) {
                remove(viewer, actor);
            }
        }
        // Lease refresh: a cheap re-upsert, so a client that missed a removal recovers on its own.
        for (Map.Entry<UUID, Offer> entry : viewer.offers.entrySet()) {
            if (entry.getValue().expiry() - now < LEASE_TICKS / 2) {
                Offer leased = entry.getValue().leased(now + LEASE_TICKS);
                entry.setValue(leased);
                viewer.upserts.put(entry.getKey(), leased);
            }
        }
    }

    /** Evaluates one pair now: the probe, the providers, the rules, the ledger, and the choice. */
    private static void evaluate(MinecraftServer server, NoveltyLedgerSavedData data, Pair pair, long today, long now) {
        ServerPlayer player = server.getPlayerList().getPlayer(pair.player());
        Viewer viewer = VIEWERS.get(pair.player());
        if (player == null || viewer == null) {
            return;
        }
        count("pairs_evaluated");
        Entity villager = player.serverLevel().getEntity(pair.villager());
        double distance = McaConversationsConfig.attentionInterestDistance();
        ConversationAvailabilityProbe.Reason reason = ConversationAvailabilityProbe.pair(villager, player, distance);
        NoveltyLedger ledger = data.ledger();
        boolean sendToClient = PresentationPreferences.wantsSignals(pair.player());
        if (reason != ConversationAvailabilityProbe.Reason.AVAILABLE || villager == null
                || ledger.isMuted(player.getUUID(), villager.getUUID())) {
            count("pair_" + reason.name().toLowerCase(java.util.Locale.ROOT));
            remove(viewer, pair.villager(), sendToClient);
            return;
        }
        AttentionCatalog rules = ContentOperation.bundle().attention();
        List<AttentionCandidate> candidates = AttentionProviders.collect(villager, player, today, now, ledger, rules);
        retireResolvedNeeds(data, rules, player.getUUID(), villager.getUUID(), candidates);
        List<AttentionSelector.Ranked> ranked = rank(villager, player, candidates, rules, ledger, today, now);
        Offer current = viewer.offers.get(villager.getUUID());
        Optional<AttentionSelector.Shown> shown = current == null ? Optional.empty()
                : Optional.of(new AttentionSelector.Shown(current.candidate().source(), current.candidate().revision(),
                current.rule().category().rankClass(), current.since()));
        Optional<AttentionSelector.Ranked> chosen = AttentionSelector.choose(ranked, shown, now);
        if (McaConversationsConfig.attentionDebug() && !candidates.isEmpty()) {
            McaConversations.LOGGER.info("Attention: villager={} player={} candidates={} eligible={} chosen={}",
                    villager.getUUID(), player.getUUID(), candidates.size(), ranked.size(),
                    chosen.map(pick -> pick.candidate().provider() + "/" + pick.shown()).orElse("none"));
        }
        if (chosen.isEmpty()) {
            remove(viewer, villager.getUUID(), sendToClient);
            return;
        }
        AttentionSelector.Ranked pick = chosen.get();
        boolean fresh = ledger.isNew(player.getUUID(), villager.getUUID(), pick.candidate().source(),
                pick.candidate().revision(), pick.candidate().newWithoutRecord());
        // A generic preview says only "Something new", whatever category stands behind it; temperature
        // says which side it is on, so its accessible label distinguishes hot from cold.
        String label = pick.shown() == AttentionCategory.GENERAL ? AttentionCategory.genericLabelKey()
                : pick.shown() == AttentionCategory.TEMPERATURE ? temperatureLabel(villager)
                : pick.shown().labelKey();
        boolean same = current != null && current.candidate().source().equals(pick.candidate().source())
                && current.candidate().revision() == pick.candidate().revision();
        if (same && current.shown() == pick.shown() && current.fresh() == fresh
                && current.entityId() == villager.getId()) {
            return;
        }
        if (!same && viewer.offers.size() >= MAX_OFFERS_PER_PLAYER && current == null) {
            count("offer_cap");
            return;
        }
        Offer offer = new Offer(villager.getUUID(), villager.getId(),
                same ? current.token() : ThreadLocalRandom.current().nextLong(), viewer.nextWire++, pick.candidate(),
                pick.rule(), pick.shown(), label, fresh, same ? current.since() : now, now + LEASE_TICKS);
        recordOffer(viewer, villager.getUUID(), offer, sendToClient);
        count(same ? "offers_updated" : "offers_new");
        if (sendToClient) {
            maybeInvite(villager, player, offer);
        }
    }

    private static String temperatureLabel(Entity villager) {
        try {
            String side = dev.otectus.mcaconversations.compat.Townstead.needs(villager, AttentionProviders.NEEDS_TTL_TICKS)
                    .thermalSide();
            if ("hot".equals(side) || "cold".equals(side)) {
                return AttentionCategory.TEMPERATURE.labelKey() + "." + side;
            }
        } catch (Throwable ignored) {
            // An unreadable side keeps the neutral label.
        }
        return AttentionCategory.TEMPERATURE.labelKey();
    }

    /** Applies the rule, requirement, novelty, snooze and route checks; returns what may be shown. */
    static List<AttentionSelector.Ranked> rank(Entity villager, ServerPlayer player, List<AttentionCandidate> candidates,
                                              AttentionCatalog rules, NoveltyLedger ledger, long today, long now) {
        List<AttentionSelector.Ranked> out = new ArrayList<>();
        Set<String> sources = new HashSet<>();
        boolean reminders = McaConversationsConfig.attentionReminders();
        for (AttentionCandidate candidate : candidates) {
            if (sources.contains(candidate.source())) {
                continue;
            }
            Optional<AttentionRule> found = rules.ruleFor(candidate.provider(), candidate.opportunity());
            if (found.isEmpty()) {
                continue;
            }
            AttentionRule rule = found.get();
            if (rule.adultSpeaker() && McaCompat.ageGroup(villager) != AgeGroup.ADULT) {
                count("requirement_adult");
                continue;
            }
            if (rule.romantic() && !ExpressionDirector.romanticEligible(villager, player)) {
                count("requirement_romantic");
                continue;
            }
            boolean fresh = ledger.isNew(player.getUUID(), villager.getUUID(), candidate.source(), candidate.revision(),
                    candidate.newWithoutRecord());
            boolean unresolved = candidate.provider() == AttentionRule.Provider.PROMISE_DUE
                    || candidate.provider() == AttentionRule.Provider.TOWNSTEAD_NEED
                    || candidate.provider() == AttentionRule.Provider.KINGDOMS_AUDIENCE;
            if (!fresh && !(reminders && unresolved)) {
                continue;
            }
            if (ledger.snoozed(player.getUUID(), villager.getUUID(), candidate.source(), now)) {
                count("snoozed");
                continue;
            }
            ConversationAvailabilityProbe.Verdict route = ConversationAvailabilityProbe.route(villager, player,
                    candidate.routeTopic(), today, candidate.provider() == AttentionRule.Provider.CONTINUATION);
            if (!route.available()) {
                count("route_" + route.reason().name().toLowerCase(java.util.Locale.ROOT));
                continue;
            }
            PreviewDisclosure disclosure = candidate.maxDisclosure().narrowest(rule.disclosure());
            AttentionCategory shown = disclosure.showsCategory() ? rule.category() : AttentionCategory.GENERAL;
            sources.add(candidate.source());
            out.add(new AttentionSelector.Ranked(candidate, rule, shown));
        }
        return out;
    }

    private static void retireResolvedNeeds(NoveltyLedgerSavedData data, AttentionCatalog rules, UUID player,
                                            UUID villager, List<AttentionCandidate> candidates) {
        if (rules.rules(AttentionRule.Provider.TOWNSTEAD_NEED).isEmpty()) {
            return;
        }
        Set<String> live = new HashSet<>();
        candidates.forEach(candidate -> live.add(candidate.source()));
        boolean changed = false;
        for (String source : AttentionProviders.needSources()) {
            if (!live.contains(source) && data.ledger().entry(player, villager, source).isPresent()) {
                changed |= data.ledger().retire(player, villager, source);
            }
        }
        if (changed) {
            data.changed();
        }
    }

    private static void maybeInvite(Entity villager, ServerPlayer player, Offer offer) {
        if (!offer.fresh() || offer.rule().invitationProfile().isEmpty()
                || !McaConversationsConfig.attentionInvitations()
                || player.distanceToSqr(villager) > INVITATION_RANGE * INVITATION_RANGE
                || !attending(player.getEyePosition(), player.getViewVector(1.0F), villager)
                || ConversationPresence.ofPlayer(player.getUUID()).isPresent()) {
            return;
        }
        if (ExpressionDirector.invite(villager, player, offer.rule().invitationProfile().get())) {
            count("invitations");
        }
    }

    /** Within a narrow cone of the player's view: plausibly looking at the villager. */
    static boolean attending(Vec3 eye, Vec3 look, Entity villager) {
        Vec3 to = villager.getEyePosition().subtract(eye);
        double length = to.length();
        return length > 1.0E-4 && look.dot(to.scale(1.0D / length)) > 0.95D;
    }

    private static void flush(MinecraftServer server) {
        for (Map.Entry<UUID, Viewer> entry : VIEWERS.entrySet()) {
            Viewer viewer = entry.getValue();
            boolean wantsSignals = PresentationPreferences.wantsSignals(entry.getKey());
            if (!wantsSignals) {
                viewer.upserts.clear();
                viewer.snapshotDue = false;
                if (viewer.removals.isEmpty()) {
                    continue;
                }
            } else if (!viewer.snapshotDue && viewer.upserts.isEmpty() && viewer.removals.isEmpty()) {
                continue;
            }
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                continue;
            }
            long epoch = ServerEpoch.current();
            if (!wantsSignals) {
                ConversationsNetwork.sendAttentionDelta(player,
                        new AttentionDeltaS2C(epoch, ++viewer.revision, List.of(), List.copyOf(viewer.removals)));
                viewer.removals.clear();
                count("deltas");
                continue;
            }
            if (viewer.snapshotDue || viewer.upserts.size() > AttentionDeltaS2C.MAX_CHANGES
                    || viewer.removals.size() > AttentionDeltaS2C.MAX_CHANGES) {
                List<AttentionEntry> entries = new ArrayList<>();
                for (Offer offer : viewer.offers.values()) {
                    if (entries.size() < AttentionSnapshotS2C.MAX_ENTRIES) {
                        entries.add(offer.entry());
                    }
                }
                ConversationsNetwork.sendAttentionSnapshot(player, new AttentionSnapshotS2C(epoch, ++viewer.revision, entries));
                viewer.sentToClient = true;
                count("snapshots");
            } else {
                List<AttentionEntry> upserts = new ArrayList<>();
                viewer.upserts.values().forEach(offer -> upserts.add(offer.entry()));
                ConversationsNetwork.sendAttentionDelta(player, new AttentionDeltaS2C(epoch, ++viewer.revision, upserts,
                        List.copyOf(viewer.removals)));
                viewer.sentToClient = true;
                count("deltas");
            }
            viewer.snapshotDue = false;
            viewer.upserts.clear();
            viewer.removals.clear();
        }
    }

    // --- delivery, snooze, events ----------------------------------------------------------------

    /**
     * A villager line was delivered. Whatever source it answered is no longer new to the player who
     * heard it — and, for a public situation, to the players who overheard it. Only the matching
     * source: an unrelated line leaves every other signal exactly as it was.
     */
    public static void onDelivered(DeliveryReceipt receipt) {
        if (receipt == null || !McaConversationsConfig.attentionEnabled() || receipt.speaker() == null
                || receipt.recipient() == null || !receipt.context().bound()) {
            return;
        }
        MinecraftServer server = receipt.recipient().getServer();
        if (server == null) {
            return;
        }
        NoveltyLedgerSavedData data = NoveltyLedgerSavedData.get(server);
        NoveltyLedger ledger = data.ledger();
        if (!ledger.usable()) {
            return;
        }
        Entity villager = receipt.speaker();
        UUID player = receipt.recipient().getUUID();
        long today = dev.otectus.mcaconversations.util.WorldClock.gameDay(server);
        boolean changed = false;
        Optional<EpisodeRecord> episode = receipt.context().episode()
                .flatMap(id -> History.of(villager).flatMap(history -> history.episode(id)));
        if (episode.isPresent()) {
            String source = "episode:" + episode.get().id();
            long revision = episode.get().state().ordinal();
            ledger.markDelivered(player, villager.getUUID(), source, revision);
            changed = true;
            if (receipt.context().audience().bystandersMayHear()) {
                for (UUID other : receipt.overheard()) {
                    ledger.markDelivered(other, villager.getUUID(), source, revision);
                }
            }
        }
        Optional<SharedThreadRecord> thread = receipt.context().thread()
                .flatMap(id -> History.pair(villager, receipt.recipient()).flatMap(pair -> pair.thread(id)));
        if (thread.isPresent()) {
            ledger.markDelivered(player, villager.getUUID(), "thread:" + thread.get().key(),
                    thread.get().nextEligibleDay());
            changed = true;
        }
        if (receipt.context().opening() && receipt.context().topic().isPresent()) {
            String topic = receipt.context().topic().get();
            Optional<TopicEntry> entry = ConversationCatalogLoader.active().topic(topic);
            if (entry.isPresent() && entry.get().arc().isPresent()) {
                String arc = entry.get().arc().get().id();
                ledger.markDelivered(player, villager.getUUID(), "arc:" + arc,
                        Progress.arcStage(villager, receipt.recipient(), arc));
                changed = true;
            }
            Viewer viewer = VIEWERS.get(player);
            Offer offer = viewer == null ? null : viewer.offers.get(villager.getUUID());
            if (offer != null && offer.candidate().routeTopic().equals(topic)
                    && (offer.candidate().provider() == AttentionRule.Provider.PROMISE_DUE
                    || offer.candidate().provider() == AttentionRule.Provider.TOWNSTEAD_NEED
                    || offer.candidate().provider() == AttentionRule.Provider.KINGDOMS_AUDIENCE)) {
                ledger.markDelivered(player, villager.getUUID(), offer.candidate().source(), offer.candidate().revision());
                changed = true;
            }
        }
        if (changed) {
            data.changed();
            count("consumed");
            enqueueFirst(new Pair(player, villager.getUUID()));
        }
    }

    /** "Remind me later" or "mute this villager", validated against this player's own current offers. */
    public static void onSnoozeRequest(ServerPlayer player, long token, boolean mute) {
        Viewer viewer = VIEWERS.get(player.getUUID());
        MinecraftServer server = player.getServer();
        if (viewer == null || server == null) {
            return;
        }
        long now = server.overworld().getGameTime();
        if (viewer.lastSnooze != Long.MIN_VALUE && now - viewer.lastSnooze < SNOOZE_RATE_TICKS) {
            count("snooze_rate_limited");
            return;
        }
        viewer.lastSnooze = now;
        Offer offer = null;
        for (Offer candidate : viewer.offers.values()) {
            if (candidate.token() == token) {
                offer = candidate;
                break;
            }
        }
        if (offer == null) {
            count("snooze_stale");
            return;
        }
        NoveltyLedgerSavedData data = NoveltyLedgerSavedData.get(server);
        if (mute) {
            data.ledger().mute(player.getUUID(), offer.actor());
        } else {
            int ticks = offer.rule().snoozeTicks() >= 0 ? offer.rule().snoozeTicks()
                    : McaConversationsConfig.attentionSnoozeTicks();
            data.ledger().snooze(player.getUUID(), offer.actor(), offer.candidate().source(), now + ticks);
        }
        data.changed();
        remove(viewer, offer.actor());
        count(mute ? "muted" : "snoozed_by_player");
    }

    /** A thread was opened between this pair: it is tracked from now, so its readiness is new. */
    public static void threadOpened(Entity villager, ServerPlayer player, String templateId) {
        track(villager, player, "thread:" + templateId, NoveltyLedger.NOTHING_DELIVERED);
    }

    /** An arc advanced past {@code completedStage}: the next stage is new to this player. */
    public static void arcAdvanced(Entity villager, ServerPlayer player, String arcId, int completedStage) {
        track(villager, player, "arc:" + arcId, completedStage);
    }

    private static void track(Entity villager, ServerPlayer player, String source, long previous) {
        if (villager == null || player == null || player.getServer() == null
                || !McaConversationsConfig.attentionEnabled()) {
            return;
        }
        try {
            NoveltyLedgerSavedData data = NoveltyLedgerSavedData.get(player.getServer());
            if (data.ledger().track(player.getUUID(), villager.getUUID(), source, previous)) {
                data.changed();
            }
            enqueue(new Pair(player.getUUID(), villager.getUUID()));
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("attention tracking failed; the source simply stays quiet", t);
        }
    }

    /** Something about this pair changed: evaluate it soon rather than at the next refresh. */
    public static void invalidate(UUID player, UUID villager) {
        if (player != null && villager != null) {
            enqueue(new Pair(player, villager));
        }
    }

    /** Marks any active {@link AttentionRule.Provider#KINGDOMS_AUDIENCE} signal delivered when the player opens or acts in a Kingdoms audience. */
    public static void markKingdomsOfferConsumed(ServerPlayer player, Entity villager) {
        if (player == null || villager == null || player.getServer() == null
                || !McaConversationsConfig.attentionEnabled()) {
            return;
        }
        Viewer viewer = VIEWERS.get(player.getUUID());
        Offer offer = viewer == null ? null : viewer.offers.get(villager.getUUID());
        if (offer != null && offer.candidate().provider() == AttentionRule.Provider.KINGDOMS_AUDIENCE) {
            NoveltyLedgerSavedData data = NoveltyLedgerSavedData.get(player.getServer());
            data.ledger().markDelivered(player.getUUID(), villager.getUUID(),
                    offer.candidate().source(), offer.candidate().revision());
            data.changed();
            remove(viewer, villager.getUUID());
            count("consumed");
        }
    }

    // --- the GUI and chat entry ------------------------------------------------------------------

    /** The signal this player is currently shown for this villager, if any. */
    public static Optional<Offer> currentOffer(UUID player, UUID villager) {
        Viewer viewer = player == null ? null : VIEWERS.get(player);
        return viewer == null || villager == null ? Optional.empty() : Optional.ofNullable(viewer.offers.get(villager));
    }

    /**
     * Evaluates and caches the attention offer for {@code (player, villager)} when no unexpired
     * offer is currently cached — used when the dialogue GUI or Chat Mode consults the offer even
     * while overhead attention bubbles are disabled ({@code wantsSignals=false}).
     */
    public static void evaluateOnDemand(ServerPlayer player, Entity villager) {
        if (!McaConversationsConfig.attentionEnabled() || player == null || villager == null) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        long now = server.overworld().getGameTime();
        if (currentOffer(player.getUUID(), villager.getUUID()).filter(o -> o.expiry() > now).isPresent()) {
            return;
        }
        if (viewer(player.getUUID()) == null) {
            return;
        }
        long today = dev.otectus.mcaconversations.util.WorldClock.gameDay(server);
        evaluate(server, NoveltyLedgerSavedData.get(server), new Pair(player.getUUID(), villager.getUUID()), today, now);
    }

    /** Whether the hub's "Something on your mind?" entry is listed for this pair. */
    public static boolean guiEntryVisible(ServerPlayer player, Entity villager) {
        if (!McaConversationsConfig.attentionEnabled() || player == null || villager == null) {
            return false;
        }
        evaluateOnDemand(player, villager);
        return currentOffer(player.getUUID(), villager.getUUID()).filter(Offer::fresh).isPresent();
    }

    /**
     * Opens the conversation the current signal advertises, after re-validating it through the probe.
     * Returns the entry it opened, or empty for a stale offer — in which case nothing at all is opened:
     * an unrelated topic is never consumed as a fallback.
     */
    public static Optional<TopicEntry> resolveForOpening(Entity villager, ServerPlayer player) {
        if (villager == null || player == null || player.getServer() == null) {
            return Optional.empty();
        }
        MinecraftServer server = player.getServer();
        Pair pair = new Pair(player.getUUID(), villager.getUUID());
        Offer before = currentOffer(player.getUUID(), villager.getUUID()).orElse(null);
        if (before == null) {
            count("open_stale");
            return Optional.empty();
        }
        try (ContentOperation ignored = ContentOperation.open()) {
            long now = server.overworld().getGameTime();
            long today = dev.otectus.mcaconversations.util.WorldClock.gameDay(server);
            evaluate(server, NoveltyLedgerSavedData.get(server), pair, today, now);
            Offer after = currentOffer(player.getUUID(), villager.getUUID()).orElse(null);
            if (after == null || !after.candidate().source().equals(before.candidate().source())) {
                count("open_changed");
                return Optional.empty();
            }
            ConversationAvailabilityProbe.Verdict route = ConversationAvailabilityProbe.route(villager, player,
                    after.candidate().routeTopic(), today,
                    after.candidate().provider() == AttentionRule.Provider.CONTINUATION);
            count(route.available() ? "opened" : "open_unavailable");
            return route.entry();
        }
    }

    // --- lifecycle --------------------------------------------------------------------------------

    public static void requestResync(UUID player) {
        Viewer viewer = player == null ? null : VIEWERS.get(player);
        if (viewer != null) {
            viewer.snapshotDue = true;
        }
    }

    /** A content reload: every offer is re-validated from scratch; no source becomes unread. */
    public static void contentReloaded() {
        for (Viewer viewer : VIEWERS.values()) {
            viewer.offers.clear();
            viewer.upserts.clear();
            viewer.removals.clear();
            viewer.snapshotDue = true;
        }
        QUEUE.clear();
        QUEUED.clear();
    }

    /**
     * A villager left the world; live overhead signals go immediately, while permanent ledger
     * erasure waits for the 14-day revival prune ({@link #purgeDeadVillagerLedger}).
     */
    public static void villagerGone(MinecraftServer server, UUID villager, boolean permanent) {
        if (villager == null) {
            return;
        }
        for (Viewer viewer : VIEWERS.values()) {
            if (viewer.offers.containsKey(villager)) {
                remove(viewer, villager);
            }
        }
        AttentionProviders.forgetNeeds(villager);
    }

    /** Purges attention novelty entries for a villager whose 14-day revival grace expired. */
    public static void purgeDeadVillagerLedger(MinecraftServer server, UUID villager) {
        if (villager == null || server == null) {
            return;
        }
        NoveltyLedgerSavedData.peek(server).ifPresent(data -> {
            if (data.ledger().forgetVillager(villager) > 0) {
                data.changed();
            }
        });
    }

    public static void playerLeft(UUID player) {
        if (player != null) {
            VIEWERS.remove(player);
            QUEUE.removeIf(pair -> pair.player().equals(player));
            QUEUED.removeIf(pair -> pair.player().equals(player));
        }
    }

    public static void reset() {
        VIEWERS.clear();
        QUEUE.clear();
        QUEUED.clear();
        STATS.clear();
        AttentionProviders.reset();
        wasEnabled = false;
    }

    private static void clearAll(MinecraftServer server) {
        for (Map.Entry<UUID, Viewer> entry : VIEWERS.entrySet()) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player != null) {
                ConversationsNetwork.sendAttentionSnapshot(player,
                        new AttentionSnapshotS2C(ServerEpoch.current(), ++entry.getValue().revision, List.of()));
            }
        }
        VIEWERS.clear();
        QUEUE.clear();
        QUEUED.clear();
    }

    private static Viewer viewer(UUID player) {
        Viewer viewer = VIEWERS.get(player);
        if (viewer == null) {
            if (VIEWERS.size() >= MAX_VIEWERS) {
                return null;
            }
            viewer = new Viewer();
            VIEWERS.put(player, viewer);
        }
        return viewer;
    }

    static void pruneWhenSignalsOff(Viewer viewer, long now) {
        if (viewer == null) {
            return;
        }
        if (viewer.sentToClient) {
            viewer.offers.keySet().forEach(viewer.removals::add);
            viewer.upserts.clear();
            viewer.sentToClient = false;
        }
        viewer.offers.values().removeIf(offer -> offer.expiry() <= now);
    }

    static void recordOffer(Viewer viewer, UUID actor, Offer offer, boolean sendToClient) {
        viewer.offers.put(actor, offer);
        if (sendToClient) {
            viewer.upserts.put(actor, offer);
            viewer.removals.remove(actor);
        }
    }

    private static void remove(Viewer viewer, UUID actor) {
        remove(viewer, actor, true);
    }

    private static void remove(Viewer viewer, UUID actor, boolean sendToClient) {
        if (viewer != null && viewer.offers.remove(actor) != null) {
            viewer.upserts.remove(actor);
            if (sendToClient || viewer.sentToClient) {
                viewer.removals.add(actor);
            }
        }
    }

    private static void enqueue(Pair pair) {
        if (QUEUED.size() < MAX_QUEUE && QUEUED.add(pair)) {
            QUEUE.addLast(pair);
        }
    }

    private static void enqueueFirst(Pair pair) {
        if (QUEUED.add(pair)) {
            QUEUE.addFirst(pair);
        } else {
            QUEUE.remove(pair);
            QUEUE.addFirst(pair);
        }
    }

    private static void count(String key) {
        STATS.merge(key, 1L, Long::sum);
    }

    // --- diagnostics ------------------------------------------------------------------------------

    public static Map<String, Long> stats() {
        return Map.copyOf(STATS);
    }

    public static int queued() {
        return QUEUE.size();
    }

    public static int viewers() {
        return VIEWERS.size();
    }

    /** {@code /conversations attention inspect}: the caller's own view of one villager. */
    public static List<String> inspect(Entity villager, ServerPlayer player) {
        List<String> lines = new ArrayList<>();
        MinecraftServer server = player.getServer();
        if (server == null) {
            return lines;
        }
        long now = server.overworld().getGameTime();
        long today = dev.otectus.mcaconversations.util.WorldClock.gameDay(server);
        try (ContentOperation ignored = ContentOperation.open()) {
            ConversationAvailabilityProbe.Reason reason = ConversationAvailabilityProbe.pair(villager, player,
                    McaConversationsConfig.attentionInterestDistance());
            NoveltyLedger ledger = NoveltyLedgerSavedData.get(server).ledger();
            lines.add("pair: " + reason.name().toLowerCase(java.util.Locale.ROOT)
                    + (ledger.isMuted(player.getUUID(), villager.getUUID()) ? " (muted by you)" : ""));
            AttentionCatalog rules = ContentOperation.bundle().attention();
            for (AttentionCandidate candidate : AttentionProviders.collect(villager, player, today, now, ledger, rules)) {
                String rule = rules.ruleFor(candidate.provider(), candidate.opportunity()).map(AttentionRule::id)
                        .orElse("no rule");
                boolean fresh = ledger.isNew(player.getUUID(), villager.getUUID(), candidate.source(),
                        candidate.revision(), candidate.newWithoutRecord());
                String delivered = ledger.entry(player.getUUID(), villager.getUUID(), candidate.source())
                        .map(entry -> entry.delivered() == NoveltyLedger.NOTHING_DELIVERED ? "tracked"
                                : "seen " + entry.delivered()).orElse("no record");
                ConversationAvailabilityProbe.Verdict route = ConversationAvailabilityProbe.route(villager, player,
                        candidate.routeTopic(), today, candidate.provider() == AttentionRule.Provider.CONTINUATION);
                lines.add(candidate.provider().key() + " " + candidate.source() + " rev " + candidate.revision()
                        + ": " + rule + ", " + (fresh ? "new" : "not new") + " (" + delivered + "), route "
                        + candidate.routeTopic() + " " + route.reason().name().toLowerCase(java.util.Locale.ROOT)
                        + (ledger.snoozed(player.getUUID(), villager.getUUID(), candidate.source(), now) ? ", snoozed" : ""));
            }
            lines.add("shown: " + currentOffer(player.getUUID(), villager.getUUID())
                    .map(offer -> offer.shown().key() + " (" + offer.candidate().source() + ", "
                            + (offer.fresh() ? "new" : "reminder") + ")").orElse("nothing"));
        }
        return lines;
    }

    /** {@code /conversations attention snooze}: snoozes this player's current signal for a villager. */
    public static boolean snoozeCurrent(ServerPlayer player, Entity villager, Optional<AttentionCategory> category) {
        Optional<Offer> offer = currentOffer(player.getUUID(), villager.getUUID())
                .filter(found -> category.isEmpty() || found.shown() == category.get()
                        || found.rule().category() == category.get());
        if (offer.isEmpty() || player.getServer() == null) {
            return false;
        }
        Viewer viewer = VIEWERS.get(player.getUUID());
        viewer.lastSnooze = Long.MIN_VALUE;
        onSnoozeRequest(player, offer.get().token(), false);
        return true;
    }

    /** {@code /conversations attention clear-snooze}: clears this player's snoozes and mute for a villager. */
    public static int clearSnooze(ServerPlayer player, Entity villager) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return 0;
        }
        NoveltyLedgerSavedData data = NoveltyLedgerSavedData.get(server);
        int cleared = data.ledger().clearSnoozes(player.getUUID(), villager.getUUID());
        if (data.ledger().unmute(player.getUUID(), villager.getUUID())) {
            cleared++;
        }
        if (cleared > 0) {
            data.changed();
            invalidate(player.getUUID(), villager.getUUID());
        }
        return cleared;
    }
}
