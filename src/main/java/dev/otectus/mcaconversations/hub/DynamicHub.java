package dev.otectus.mcaconversations.hub;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.FeatureId;
import dev.otectus.mcaconversations.api.v1.McaConversationsApi;
import dev.otectus.mcaconversations.api.v1.model.EmotionalStateView;
import dev.otectus.mcaconversations.api.v1.model.RelationshipView;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.api.v1.spi.SocialTopicProvider;
import dev.otectus.mcaconversations.conversation.AgeGroup;
import dev.otectus.mcaconversations.conversation.ConversationCatalog;
import dev.otectus.mcaconversations.conversation.ConversationCatalogLoader;
import dev.otectus.mcaconversations.conversation.TopicGate;
import dev.otectus.mcaconversations.history.EpisodeRecord;
import dev.otectus.mcaconversations.history.History;
import dev.otectus.mcaconversations.history.NarrativeCatalogLoader;
import dev.otectus.mcaconversations.history.PairHistory;
import dev.otectus.mcaconversations.history.PrivacyLevel;
import dev.otectus.mcaconversations.history.SharedThreadRecord;
import dev.otectus.mcaconversations.history.VillagerHistory;
import dev.otectus.mcaconversations.scene.ContinuationResolver;
import dev.otectus.mcaconversations.scene.SceneCatalogLoader;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Works out which contextual entries the hub should show this time (spec §14.2, §14.3).
 *
 * <p>Three questions, answered from records that already exist rather than from a fresh selection
 * pass, because the hub is drawn on a menu click and the plan's performance rule is explicit that
 * nothing expensive may run there:
 *
 * <ol>
 *   <li><b>Where were we?</b> — the highest-priority resumable thread.</li>
 *   <li><b>What's on your mind?</b> — the villager's most salient live situation that the player has
 *       <em>not</em> been told about. Its label says nothing at all, because by construction the
 *       player has no way of knowing what it is.</li>
 *   <li><b>Ask about…</b> — the most salient situation the player <em>has</em> been told about, so
 *       the label may name its domain without telling them anything new.</li>
 * </ol>
 *
 * <h2>What can never appear</h2>
 *
 * <p>Anything the villager would not repeat. A situation recorded {@code speaker_only} is not offered
 * as a menu entry even to the person it was disclosed to, because a button is a standing offer and a
 * confidence is not. Everything more specific than a domain stays inside the scene, which has its own
 * conditions and its own privacy to answer to.
 */
public final class DynamicHub {

    /** player -> the hub they were last shown, bounded LRU so long-running servers evict oldest entries smoothly. */
    private static final Map<UUID, HubPlan> SHOWING = Collections.synchronizedMap(
            new LinkedHashMap<>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<UUID, HubPlan> eldest) {
                    return size() > MAX_TRACKED_PLAYERS;
                }
            });

    /** Bound on remembered hubs, so a long-running server cannot accumulate players forever. */
    private static final int MAX_TRACKED_PLAYERS = 1024;

    private DynamicHub() {
    }

    /** How many dynamic entries this server allows. Zero reproduces the 1.4.0 hub exactly. */
    public static int slotBudget() {
        return Math.max(0, Math.min(HubPlan.MAX_SLOTS, McaConversationsConfig.dynamicTopicSlots()));
    }

    /**
     * Computes and remembers the hub for this player and villager.
     *
     * <p>Called when the hub is about to be drawn. Never throws: a hub that cannot be planned shows
     * the six fixed categories, which is exactly the 1.4.0 menu and never a broken one.
     */
    public static HubPlan open(Entity villager, ServerPlayer player, long today) {
        if (player == null) {
            return HubPlan.EMPTY;
        }
        HubPlan plan = HubPlan.EMPTY;
        // Planning a hub reads the catalog, the scenes, the narrative templates and the age gate. One
        // capture for the whole plan, so the entries on the menu are entries of one bundle.
        try (dev.otectus.mcaconversations.conversation.ContentOperation ignored =
                     dev.otectus.mcaconversations.conversation.ContentOperation.open()) {
            if (McaConversationsConfig.dynamicFeature(FeatureId.DYNAMIC, false) && slotBudget() > 0
                    && villager != null) {
                plan = planFor(villager, player, today);
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("dynamic hub planning failed; showing the fixed hub", t);
            plan = HubPlan.EMPTY;
        }
        remember(player.getUUID(), plan);
        return plan;
    }

    /** The hub this player is currently being shown. */
    public static HubPlan showing(UUID playerId) {
        if (playerId == null) {
            return HubPlan.EMPTY;
        }
        return SHOWING.getOrDefault(playerId, HubPlan.EMPTY);
    }

    /** Forgets a player's hub, on logout or when the conversation ends. */
    public static void clear(UUID playerId) {
        if (playerId != null) {
            SHOWING.remove(playerId);
        }
    }

    /** Drops menus owned by the server that just stopped. */
    public static void reset() {
        SHOWING.clear();
    }

    /** Test seam: publish a hub without a world. */
    public static void showForTesting(UUID playerId, HubPlan plan) {
        remember(playerId, plan == null ? HubPlan.EMPTY : plan);
    }

    /**
     * The three candidates, from records that already exist.
     *
     * <p>Package-visible and world-free below the two history reads, so the rules can be exercised
     * without a server.
     */
    static HubPlan planFor(Entity villager, ServerPlayer player, long today) {
        int budget = slotBudget();
        Optional<VillagerHistory> history = History.of(villager);
        HubPlan plan;
        if (history.isPresent()) {
            VillagerHistory records = history.get();
            Optional<PairHistory> pair = records.peekPair(player.getUUID());
            List<EpisodeRecord> live = records.liveEpisodes(today);
            plan = build(pair.map(record -> ContinuationResolver.continuable(record,
                                    NarrativeCatalogLoader.active(), SceneCatalogLoader.active(),
                                    records::episode, today))
                            .orElse(List.of()),
                    live, player.getUUID(), budget);
        } else {
            plan = HubPlan.EMPTY;
        }
        plan = ensureInterruptedResumeSlot(plan, villager, player, budget);
        plan = ensurePassiveNoticeFollowUp(plan, villager, player, today, budget);
        plan = appendSpiTopicProposals(plan, villager, player, budget);
        plan = appendSocialDialogueProposal(plan, villager, player, budget);
        return withoutUnavailableTopics(plan, villager, player);
    }

    /** Surfaces an interrupted conversation's topic at the top of the hub so returning players pick up where they left off. */
    private static HubPlan ensureInterruptedResumeSlot(HubPlan base, Entity villager, ServerPlayer player, int budget) {
        if (budget <= 0 || villager == null || player == null || !(villager.level() instanceof net.minecraft.server.level.ServerLevel level)) {
            return base == null ? HubPlan.EMPTY : base;
        }
        var ctxOpt = dev.otectus.mcaconversations.social.flow.InterruptedConversationCache
                .peekResumable(player.getUUID(), villager.getUUID(), level.getGameTime());
        if (ctxOpt.isEmpty()) {
            return base == null ? HubPlan.EMPTY : base;
        }
        String topic = ctxOpt.get().activeTopicId().orElse("");
        if (topic == null || topic.isBlank()) {
            return base == null ? HubPlan.EMPTY : base;
        }
        Optional<HubSlot> slot = slotOf(HubSlot.Kind.CONTINUE, topic);
        if (slot.isEmpty()) {
            return base == null ? HubPlan.EMPTY : base;
        }
        List<HubSlot> current = base == null ? List.of() : base.slots();
        for (HubSlot existing : current) {
            if (existing.topic().equals(slot.get().topic())) {
                return base;
            }
        }
        List<HubSlot> merged = new ArrayList<>(Math.min(budget, current.size() + 1));
        merged.add(slot.get());
        for (HubSlot existing : current) {
            if (merged.size() >= budget) break;
            if (existing.kind() != HubSlot.Kind.CONTINUE) {
                merged.add(existing);
            }
        }
        return new HubPlan(merged);
    }

    /**
     * Ensures a villager who recently delivered an unsolicited village-news / state-change notice
     * keeps that exact subject reachable in the hub under a readable domain-specific {@code ASK}
     * label while the underlying episode remains live, until the player actually asks about it.
     */
    private static HubPlan ensurePassiveNoticeFollowUp(
            HubPlan base, Entity villager, ServerPlayer player, long today, int budget) {
        if (budget <= 0 || player == null || villager == null || player.getServer() == null) {
            return base == null ? HubPlan.EMPTY : base;
        }
        java.util.UUID canonicalSpeaker = dev.otectus.mcaconversations.social.journal.SocialJournalService
                .resolveCanonicalCharacterId(villager);
        var noticeOpt = dev.otectus.mcaconversations.social.journal.SocialLifeSavedData.get(player.getServer())
                .stateChangeNotices().activeFollowUp(player.getUUID(), canonicalSpeaker, today);
        if (noticeOpt.isEmpty()) {
            return base == null ? HubPlan.EMPTY : base;
        }
        Optional<VillagerHistory> vh = History.of(villager);
        java.util.function.Predicate<UUID> episodeLive = epId -> vh
                .flatMap(h -> h.episode(epId))
                .filter(ep -> ep.isLive(today) && offerable(ep.privacy()))
                .isPresent();
        return mergePassiveNoticeFollowUp(base, noticeOpt.get(), episodeLive, budget);
    }

    /**
     * Pure merger for an announced passive notice follow-up: drops stale notices whose backing
     * episode is no longer live and surfaces a domain-specific {@link HubSlot.Kind#ASK} slot.
     */
    static HubPlan mergePassiveNoticeFollowUp(
            HubPlan base,
            dev.otectus.mcaconversations.social.journal.StateChangeNoticeLedger.DeliveredNotice notice,
            java.util.function.Predicate<UUID> episodeLive,
            int budget) {
        HubPlan safeBase = base == null ? HubPlan.EMPTY : base;
        if (budget <= 0 || notice == null || notice.acknowledged()) {
            return safeBase;
        }
        if (notice.episodeId() != null && episodeLive != null && !episodeLive.test(notice.episodeId())) {
            return safeBase;
        }
        Optional<HubSlot> followSlot = slotOf(HubSlot.Kind.ASK, notice.topic());
        if (followSlot.isEmpty()) {
            return safeBase;
        }
        List<HubSlot> current = safeBase.slots();
        for (int i = 0; i < current.size(); i++) {
            HubSlot existing = current.get(i);
            if (existing.topic().equals(followSlot.get().topic())) {
                if (existing.kind() == HubSlot.Kind.MIND) {
                    List<HubSlot> upgraded = new ArrayList<>(current);
                    upgraded.set(i, followSlot.get());
                    return new HubPlan(upgraded);
                }
                return safeBase;
            }
        }
        List<HubSlot> merged = new ArrayList<>(Math.min(budget, current.size() + 1));
        int idx = 0;
        if (!current.isEmpty() && current.get(0).kind() == HubSlot.Kind.CONTINUE) {
            merged.add(current.get(0));
            idx = 1;
        }
        if (merged.size() < budget) {
            merged.add(followSlot.get());
        }
        for (; idx < current.size() && merged.size() < budget; idx++) {
            HubSlot existing = current.get(idx);
            if (existing.kind() != HubSlot.Kind.ASK) {
                merged.add(existing);
            }
        }
        return new HubPlan(merged);
    }

    /**
     * Resolves a Chat Mode {@code "What's on your mind?"} inquiry to either an offered {@code MIND}
     * slot or the active passive-notice {@code ASK} slot on {@code hub}.
     */
    public static Optional<HubSlot> resolveAttentionFollowUp(
            HubPlan hub, Entity villager, ServerPlayer player, long today) {
        if (hub == null || hub.isEmpty()) {
            return Optional.empty();
        }
        for (HubSlot slot : hub.slots()) {
            if (slot.kind() == HubSlot.Kind.MIND) {
                return Optional.of(slot);
            }
        }
        if (villager != null && player != null && player.getServer() != null) {
            UUID canonicalSpeaker = dev.otectus.mcaconversations.social.journal.SocialJournalService
                    .resolveCanonicalCharacterId(villager);
            var noticeOpt = dev.otectus.mcaconversations.social.journal.SocialLifeSavedData.get(player.getServer())
                    .stateChangeNotices().activeFollowUp(player.getUUID(), canonicalSpeaker, today);
            if (noticeOpt.isPresent()) {
                String topic = noticeOpt.get().topic();
                for (HubSlot slot : hub.slots()) {
                    if (slot.topic().equals(topic)) {
                        return Optional.of(slot);
                    }
                }
            }
        }
        return Optional.empty();
    }

    private static HubPlan appendSpiTopicProposals(HubPlan base, Entity villager, ServerPlayer player, int budget) {
        if (base == null || base.slots().size() >= budget
                || !(villager.level() instanceof net.minecraft.server.level.ServerLevel level)) {
            return base == null ? HubPlan.EMPTY : base;
        }
        var providers = SocialExtensionRegistry.instance().topicProviders();
        if (providers.isEmpty()) {
            return base;
        }
        EmotionalStateView emotion = McaConversationsApi.queryEmotion(level, villager.getUUID())
                .orElse(new EmotionalStateView(villager.getUUID(), "contentment", 0.2F,
                        Map.of("contentment", 0.2F), "", 0L, false, false));
        RelationshipView rel = McaConversationsApi.queryRelationship(level, villager.getUUID(), player.getUUID())
                .orElse(new RelationshipView(villager.getUUID(), player.getUUID(), 0, "single",
                        0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F,
                        java.util.Set.of(), "none", 0L, 0));

        List<SocialTopicProvider.TopicProposal> allProposals = new ArrayList<>();
        for (SocialTopicProvider provider : providers) {
            try {
                List<SocialTopicProvider.TopicProposal> proposed =
                        provider.proposeTopics(level, villager.getUUID(), player, rel, emotion);
                if (proposed != null) {
                    allProposals.addAll(proposed);
                }
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("Topic SPI {} failed", provider.id(), t);
            }
        }
        if (allProposals.isEmpty()) {
            return base;
        }
        allProposals.sort((a, b) -> Integer.compare(b.priority(), a.priority()));
        List<HubSlot> merged = new ArrayList<>(base.slots());
        for (SocialTopicProvider.TopicProposal proposal : allProposals) {
            if (merged.size() >= budget || proposal.topicId() == null) {
                break;
            }
            HubDomain domain = HubDomain.byKey(proposal.domainKey()).orElse(HubDomain.EVERYDAY);
            merged.add(new HubSlot(HubSlot.Kind.ASK, domain, proposal.topicId().getPath()));
        }
        return new HubPlan(merged);
    }

    /** Surfaces the top eligible declarative Social 2.0 topic when the hub still has free slot room. */
    private static HubPlan appendSocialDialogueProposal(HubPlan base, Entity villager, ServerPlayer player, int budget) {
        if (base == null || base.slots().size() >= budget) {
            return base == null ? HubPlan.EMPTY : base;
        }
        var proposed = dev.otectus.mcaconversations.social.dialogue.SocialDialogueRunner
                .proposeForHub(villager, player);
        if (proposed.isEmpty()) {
            return base;
        }
        var topic = proposed.get();
        Optional<HubSlot> slot = slotOf(HubSlot.Kind.ASK, topic.id());
        if (slot.isEmpty()) {
            return base;
        }
        List<HubSlot> merged = new ArrayList<>(base.slots());
        for (HubSlot existing : merged) {
            if (existing.topic().equals(slot.get().topic())) {
                return base;
            }
        }
        merged.add(slot.get());
        return new HubPlan(merged);
    }

    /**
     * Drops entries the catalog says this villager is too young to be asked about. The hub is an
     * entry path like any other, and a slot that opened a teen-and-adult topic on a child would walk
     * straight past the allow-list the answer list and the packets enforce.
     */
    static HubPlan withoutTopicsTooOldFor(HubPlan plan, AgeGroup age) {
        ConversationCatalog catalog = ConversationCatalogLoader.active();
        List<HubSlot> kept = new ArrayList<>(plan.slots().size());
        for (HubSlot slot : plan.slots()) {
            if (catalog.topic(slot.topic()).map(entry -> entry.allowsAge(age)).orElse(true)) {
                kept.add(slot);
            }
        }
        return kept.size() == plan.slots().size() ? plan : new HubPlan(kept);
    }

    /** Drops every slot whose catalog age, kingdom or standing restriction no longer passes. */
    static HubPlan withoutUnavailableTopics(HubPlan plan, Entity villager, ServerPlayer player) {
        ConversationCatalog catalog = ConversationCatalogLoader.active();
        boolean hasCatalog = !catalog.topics().isEmpty();
        List<HubSlot> kept = new ArrayList<>(plan.slots().size());
        for (HubSlot slot : plan.slots()) {
            boolean allowed = catalog.topic(slot.topic())
                    .map(entry -> TopicGate.allows(entry, villager, player))
                    .orElseGet(() -> !hasCatalog
                            || dev.otectus.mcaconversations.social.dialogue.SocialDialogueRunner
                                    .isTopicAvailableForPair(slot.topic(), villager, player));
            if (allowed) {
                kept.add(slot);
            }
        }
        return kept.size() == plan.slots().size() ? plan : new HubPlan(kept);
    }

    /**
     * The rules themselves.
     *
     * @param resumable ready threads, highest priority first
     * @param live      the villager's live episodes, most salient first
     * @param player    who is being spoken to, so "have they been told" can be answered
     * @param budget    how many entries this server allows
     */
    static HubPlan build(List<SharedThreadRecord> resumable, List<EpisodeRecord> live,
                         UUID player, int budget) {
        if (budget <= 0) {
            return HubPlan.EMPTY;
        }
        List<HubSlot> slots = new ArrayList<>(HubPlan.MAX_SLOTS);

        for (SharedThreadRecord thread : resumable) {
            if (!offerable(thread.privacy())) {
                continue;
            }
            Optional<HubSlot> slot = slotOf(HubSlot.Kind.CONTINUE, thread.topic());
            if (slot.isPresent()) {
                slots.add(slot.get());
                break;
            }
        }

        for (EpisodeRecord episode : live) {
            if (!offerable(episode.privacy()) || episode.isKnownTo(player)) {
                continue;
            }
            Optional<HubSlot> slot = slotOf(HubSlot.Kind.MIND, topicOf(episode));
            if (slot.isPresent()) {
                slots.add(slot.get());
                break;
            }
        }

        for (EpisodeRecord episode : live) {
            if (!offerable(episode.privacy()) || !episode.isKnownTo(player)) {
                continue;
            }
            Optional<HubSlot> slot = slotOf(HubSlot.Kind.ASK, topicOf(episode));
            if (slot.isPresent()) {
                slots.add(slot.get());
                break;
            }
        }

        return new HubPlan(slots.size() <= budget ? slots : slots.subList(0, budget));
    }

    /**
     * True when a fact at this level may be advertised as a button.
     *
     * <p>A menu entry is a standing offer, which is a different thing from a villager choosing to
     * disclose something in the middle of a conversation. Anything they would not repeat is not
     * offered here at all, even to the person it concerns.
     */
    private static boolean offerable(PrivacyLevel privacy) {
        return privacy != null && privacy != PrivacyLevel.SPEAKER_ONLY;
    }

    /** The topic an episode belongs to: the first segment of its subject. */
    public static String topicOf(EpisodeRecord episode) {
        String subject = episode == null ? "" : episode.subject();
        int dot = subject.indexOf('.');
        return dot > 0 ? subject.substring(0, dot) : subject;
    }

    private static Optional<HubSlot> slotOf(HubSlot.Kind kind, String topic) {
        String normalized = topic == null ? "" : topic.trim().toLowerCase(Locale.ROOT);
        return HubDomain.ofTopic(normalized)
                .map(domain -> new HubSlot(kind, domain, normalized))
                .filter(HubSlot::isWellFormed);
    }

    private static void remember(UUID playerId, HubPlan plan) {
        if (playerId == null) {
            return;
        }
        if (plan.isEmpty()) {
            SHOWING.remove(playerId);
        } else {
            SHOWING.put(playerId, plan);
        }
    }
}
