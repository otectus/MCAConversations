package dev.otectus.mcaconversations.attention;

import dev.otectus.mcaconversations.compat.Townstead;
import dev.otectus.mcaconversations.compat.TownsteadNeedsView;
import dev.otectus.mcaconversations.conversation.ConversationCatalogLoader;
import dev.otectus.mcaconversations.conversation.TopicEntry;
import dev.otectus.mcaconversations.history.CommitmentRecord;
import dev.otectus.mcaconversations.history.EpisodeRecord;
import dev.otectus.mcaconversations.history.History;
import dev.otectus.mcaconversations.history.NarrativeCatalogLoader;
import dev.otectus.mcaconversations.history.PairHistory;
import dev.otectus.mcaconversations.history.PrivacyLevel;
import dev.otectus.mcaconversations.history.SharedThreadRecord;
import dev.otectus.mcaconversations.history.VillagerHistory;
import dev.otectus.mcaconversations.hub.DynamicHub;
import dev.otectus.mcaconversations.hub.HubDomain;
import dev.otectus.mcaconversations.progress.Progress;
import dev.otectus.mcaconversations.scene.ContinuationResolver;
import dev.otectus.mcaconversations.scene.SceneCatalogLoader;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The built-in candidate providers (handoff §3.1, §5.3): read-only projections of records that already
 * exist. Each returns opportunities with a stable source identity, a semantic revision and the topic
 * whose real entry opens them; whether one becomes a bubble is decided afterwards, by a rule, the
 * ledger and the availability probe.
 *
 * <p>Every read here is a peek. No history pair, progress record or ledger entry is created by looking.
 */
public final class AttentionProviders {

    /** A need must hold its band this long before it may be signalled, so a value at a threshold cannot blink. */
    static final long NEED_STABILIZATION_TICKS = 200L;
    /** How long a Townstead needs read may be reused. */
    static final int NEEDS_TTL_TICKS = 100;
    static final int MAX_NEED_TRACKED = 2048;

    /** villager|kind|band -> first tick that band was observed; transient, bounded. */
    private static final Map<String, Long> NEED_SINCE = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
            return size() > MAX_NEED_TRACKED;
        }
    };

    private AttentionProviders() {
    }

    /** Every candidate for this pair from the providers that have at least one rule. */
    public static List<AttentionCandidate> collect(Entity villager, ServerPlayer player, long today, long now,
                                                   NoveltyLedger ledger, AttentionCatalog rules) {
        List<AttentionCandidate> out = new ArrayList<>();
        Optional<VillagerHistory> history = History.of(villager);
        Optional<PairHistory> pair = history.flatMap(records -> records.peekPair(player.getUUID()));
        long tracking = ledger.trackingSinceDay();
        if (history.isPresent()) {
            if (!rules.rules(AttentionRule.Provider.CONTINUATION).isEmpty() && pair.isPresent()) {
                continuations(pair.get(), history.get(), today, out);
            }
            if (!rules.rules(AttentionRule.Provider.PROMISE_DUE).isEmpty() && pair.isPresent()) {
                promises(pair.get(), history.get(), today, tracking, out);
            }
            if (!rules.rules(AttentionRule.Provider.UNDISCLOSED_SITUATION).isEmpty()
                    || !rules.rules(AttentionRule.Provider.KNOWN_SITUATION).isEmpty()) {
                situations(history.get(), player.getUUID(), today, tracking, out);
            }
        }
        if (!rules.rules(AttentionRule.Provider.ARC_FOLLOWUP).isEmpty()) {
            arcs(villager, player, rules, out);
        }
        if (!rules.rules(AttentionRule.Provider.TOWNSTEAD_NEED).isEmpty()) {
            needs(villager, now, out);
        }
        if (!rules.rules(AttentionRule.Provider.KINGDOMS_AUDIENCE).isEmpty()) {
            kingdomsAudience(villager, player, today, out);
        }
        return out;
    }

    /** Ready threads that still have an authored way back (the same rule {@code DynamicHub} uses). */
    static void continuations(PairHistory pair, VillagerHistory history, long today, List<AttentionCandidate> out) {
        List<SharedThreadRecord> ready = ContinuationResolver.continuable(pair, NarrativeCatalogLoader.active(),
                SceneCatalogLoader.active(), history::episode, today);
        int taken = 0;
        for (SharedThreadRecord thread : ready) {
            if (!offerable(thread.privacy()) || thread.topic().isEmpty()) {
                continue;
            }
            out.add(new AttentionCandidate(AttentionRule.Provider.CONTINUATION, thread.topic(),
                    "thread:" + thread.key(), thread.nextEligibleDay(), false, thread.topic(),
                    PreviewDisclosure.KNOWN_SUBJECT, thread.nextEligibleDay(), 60));
            if (++taken >= 2) {
                break;
            }
        }
    }

    /** Promises come due on a thread or episode with a route. Older than tracking and never seen: quiet. */
    static void promises(PairHistory pair, VillagerHistory history, long today, long tracking,
                         List<AttentionCandidate> out) {
        for (CommitmentRecord commitment : pair.due(today)) {
            Optional<String> topic = Optional.empty();
            for (SharedThreadRecord thread : pair.threads()) {
                if (thread.outstandingCommitment().filter(commitment.id()::equals).isPresent()
                        && offerable(thread.privacy()) && !thread.topic().isEmpty()) {
                    topic = Optional.of(thread.topic());
                    break;
                }
            }
            if (topic.isEmpty() && commitment.episodeId().isPresent()) {
                topic = history.episode(commitment.episodeId().get())
                        .filter(episode -> offerable(episode.privacy()))
                        .map(DynamicHub::topicOf).filter(name -> !name.isEmpty());
            }
            if (topic.isEmpty()) {
                continue;
            }
            out.add(new AttentionCandidate(AttentionRule.Provider.PROMISE_DUE, "due", "promise:" + commitment.id(),
                    commitment.stateToday(today).ordinal(), commitment.createdDay() >= tracking, topic.get(),
                    PreviewDisclosure.KNOWN_SUBJECT, commitment.dueDay().orElse(commitment.createdDay()), 70));
        }
    }

    /**
     * Live episodes: the most salient one this player has not been told about (always generic), and
     * every one they have, which is new only when its state moved on since they last heard it.
     */
    static void situations(VillagerHistory history, UUID player, long today, long tracking,
                           List<AttentionCandidate> out) {
        boolean undisclosedTaken = false;
        for (EpisodeRecord episode : history.liveEpisodes(today)) {
            if (!offerable(episode.privacy())) {
                continue;
            }
            String topic = DynamicHub.topicOf(episode);
            Optional<HubDomain> domain = HubDomain.ofTopic(topic);
            if (topic.isEmpty() || domain.isEmpty()) {
                continue;
            }
            String source = "episode:" + episode.id();
            if (!episode.isKnownTo(player)) {
                if (!undisclosedTaken) {
                    undisclosedTaken = true;
                    out.add(new AttentionCandidate(AttentionRule.Provider.UNDISCLOSED_SITUATION, domain.get().key(),
                            source, episode.state().ordinal(), episode.createdDay() >= tracking, topic,
                            PreviewDisclosure.GENERIC, episode.createdDay(), episode.salience()));
                }
            } else {
                out.add(new AttentionCandidate(AttentionRule.Provider.KNOWN_SITUATION, domain.get().key(), source,
                        episode.state().ordinal(), false, topic, PreviewDisclosure.KNOWN_SUBJECT,
                        episode.updatedDay(), episode.salience()));
            }
        }
    }

    /**
     * Arcs whose stage this pair has reached. New only against a ledger record, which the arc's own
     * advance writes: an arc that predates tracking is quiet until it next advances.
     */
    static void arcs(Entity villager, ServerPlayer player, AttentionCatalog rules, List<AttentionCandidate> out) {
        Set<String> wanted = new LinkedHashSet<>();
        boolean any = false;
        for (AttentionRule rule : rules.rules(AttentionRule.Provider.ARC_FOLLOWUP)) {
            if (rule.opportunity().isPresent()) {
                wanted.add(rule.opportunity().get());
            } else {
                any = true;
            }
        }
        Map<String, List<String>> topicsByArc = new LinkedHashMap<>();
        List<TopicEntry> ordered = new ArrayList<>(ConversationCatalogLoader.active().topics());
        ordered.sort(java.util.Comparator.comparing(TopicEntry::id));
        for (TopicEntry entry : ordered) {
            entry.arc().ifPresent(arc -> topicsByArc.computeIfAbsent(arc.id(), ignored -> new ArrayList<>())
                    .add(entry.id()));
        }
        for (Map.Entry<String, List<String>> arc : topicsByArc.entrySet()) {
            if (!any && !wanted.contains(arc.getKey())) {
                continue;
            }
            int stage = Progress.arcStage(villager, player, arc.getKey());
            if (stage <= 0) {
                continue;
            }
            // Every topic of the arc carries its stage; the route is the first one this pair can open,
            // which the probe decides later. Listed in catalog order so the choice is stable.
            for (String topic : arc.getValue()) {
                out.add(new AttentionCandidate(AttentionRule.Provider.ARC_FOLLOWUP, arc.getKey(), "arc:" + arc.getKey(),
                        stage, false, topic, PreviewDisclosure.KNOWN_SUBJECT, 0L, 50));
            }
        }
    }

    /**
     * A Townstead need that has held its band long enough to be more than noise. Only with Townstead's
     * content live, and only for the four needs that have a care topic; collapse is never signalled.
     */
    static void needs(Entity villager, long now, List<AttentionCandidate> out) {
        if (!Townstead.contentEnabled()) {
            return;
        }
        TownsteadNeedsView needs = Townstead.needs(villager, NEEDS_TTL_TICKS);
        String primary = needs.primaryNeed();
        if (!Set.of("hunger", "thirst", "fatigue", "temperature").contains(primary)) {
            return;
        }
        // The signalled need must itself be simulated and readable: a disabled or unreadable need
        // never becomes a care prompt.
        if (!dev.otectus.mcaconversations.compat.FeatureGate.need(needs,
                dev.otectus.mcaconversations.compat.FeatureGate.needIdFor(primary)).allowed()) {
            return;
        }
        int band = needs.inCrisis() ? 2 : 1;
        String key = villager.getUUID() + "|" + primary + "|" + band;
        Long since = NEED_SINCE.get(key);
        if (since == null) {
            NEED_SINCE.put(key, now);
            return;
        }
        if (now - since < NEED_STABILIZATION_TICKS) {
            return;
        }
        out.add(new AttentionCandidate(AttentionRule.Provider.TOWNSTEAD_NEED, primary, "need:" + primary, band, true,
                "wellbeing", PreviewDisclosure.CATEGORY, 0L, band == 2 ? 90 : 55));
    }

    static void kingdomsAudience(Entity villager, ServerPlayer player, long today, List<AttentionCandidate> out) {
        if (!dev.otectus.mcaconversations.compat.KingdomAudienceBridge.isAvailable()) {
            return;
        }
        dev.otectus.mcaconversations.compat.KingdomAudienceBridge.attentionSignal(player, villager)
                .ifPresent(sig -> {
                    String routeTopic = routeTopicForKingdomsCategory(sig.category());
                    String opp = sig.urgent() ? "urgent" : "routine";
                    out.add(new AttentionCandidate(
                            AttentionRule.Provider.KINGDOMS_AUDIENCE,
                            opp,
                            sig.sourceKey(),
                            sig.revision(),
                            true,
                            routeTopic,
                            PreviewDisclosure.KNOWN_SUBJECT,
                            today,
                            sig.urgent() ? 78 : 58));
                });
    }

    private static String routeTopicForKingdomsCategory(String categoryId) {
        if (categoryId == null) return "kingdom_politics_staffing";
        return switch (categoryId) {
            case "mcakingdoms:local_affairs" -> "kingdom_local_affairs";
            case "mcakingdoms:diplomacy" -> "kingdom_diplomacy";
            case "mcakingdoms:treasury" -> "kingdom_treasury";
            case "mcakingdoms:justice" -> "kingdom_justice";
            case "mcakingdoms:defence", "mcakingdoms:espionage" -> "kingdom_defence";
            case "mcaconversations:work", "work" -> "kingdom_treasury";
            default -> "kingdom_politics_staffing";
        };
    }

    /** Need sources a pair may still hold a record for, so a resolved need can be retired. */
    static List<String> needSources() {
        return List.of("need:hunger", "need:thirst", "need:fatigue", "need:temperature");
    }

    static void forgetNeeds(UUID villager) {
        NEED_SINCE.keySet().removeIf(key -> key.startsWith(villager.toString()));
    }

    static void reset() {
        NEED_SINCE.clear();
    }

    /** A standing offer is never made of something the villager would not repeat. */
    static boolean offerable(PrivacyLevel privacy) {
        return privacy != null && privacy != PrivacyLevel.SPEAKER_ONLY;
    }
}
