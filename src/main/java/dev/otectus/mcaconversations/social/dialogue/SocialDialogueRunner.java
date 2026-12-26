package dev.otectus.mcaconversations.social.dialogue;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.api.v1.model.AudienceStandingView;
import dev.otectus.mcaconversations.api.v1.model.EmotionalStateView;
import dev.otectus.mcaconversations.api.v1.model.MemoryArchetype;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.api.v1.model.MemoryView;
import dev.otectus.mcaconversations.api.v1.model.RelationshipView;
import dev.otectus.mcaconversations.api.v1.model.SkillVerbDiscipline;
import dev.otectus.mcaconversations.api.v1.model.StandingAudience;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.TownsteadStoryPolicy;
import dev.otectus.mcaconversations.compat.ecosystem.ImmersiveCraftingBridge;
import dev.otectus.mcaconversations.compat.ecosystem.IntegrationRegistry;
import dev.otectus.mcaconversations.compat.ecosystem.IntegrationStatus;
import dev.otectus.mcaconversations.compat.ecosystem.RunicEcosystemBridge;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatProfile;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver;
import dev.otectus.mcaconversations.compat.policy.EffectGuard;
import dev.otectus.mcaconversations.identity.Identity;
import dev.otectus.mcaconversations.identity.VillagerIdentityRecord;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import dev.otectus.mcaconversations.network.NativeNpcDialogueCloseS2C;
import dev.otectus.mcaconversations.network.NativeNpcDialogueOpenS2C;
import dev.otectus.mcaconversations.social.emotion.EmotionEngine;
import dev.otectus.mcaconversations.social.emotion.EmotionalState;
import dev.otectus.mcaconversations.social.journal.OrganicSocialDirector;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemoryService;
import dev.otectus.mcaconversations.social.personality.PersonalityVector;
import dev.otectus.mcaconversations.social.progression.SkillVerbRegistry;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipService;
import dev.otectus.mcaconversations.social.standing.SixAudienceStandingResolver;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.ArrayList;
import dev.otectus.mcaconversations.conversation.ContentGeneration;
import dev.otectus.mcaconversations.conversation.ContentReloadCoordinator;
import dev.otectus.mcaconversations.social.CanonicalActorIds;
import dev.otectus.mcaconversations.social.institution.SiteInstitutionSavedData;
import dev.otectus.mcaconversations.social.institution.SuccessionService;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Authoritative server-side runner for declarative {@code data/<ns>/social_dialogues/*.json}
 * trees ({@link SocialDialogueCatalog}).
 *
 * <p>Reuses the existing Protocol 13 {@link NativeNpcDialogueOpenS2C} /
 * {@link NativeNpcDialogueCloseS2C} transport so multi-turn social dialogues work across both
 * Forge 1.20.1 and NeoForge 1.21.1 without breaking wire compatibility, while enforcing strict
 * server-side session revision checks, distance/alive/dimension guards, and real relationship,
 * emotion, and memory mutations.
 */
public final class SocialDialogueRunner {

    public static final double MAX_INTERACT_DIST_SQR = 64.0D;
    public static final String BACK_CHOICE_ID = "__back__";

    public record ActiveSession(
            UUID sessionId,
            UUID playerId,
            UUID villagerId,
            int entityId,
            ResourceKey<Level> dimension,
            String topicId,
            String nodeId,
            List<String> nodeHistory,
            int revision,
            Set<String> offeredChoiceIds,
            String speakerName,
            String roleBadgeKey,
            long openedGameTime,
            boolean rewarding,
            Set<String> answeredNodes,
            long generation) {

        public ActiveSession(UUID sessionId, UUID playerId, UUID villagerId, int entityId,
                             ResourceKey<Level> dimension, String topicId, String nodeId, List<String> nodeHistory,
                             int revision, Set<String> offeredChoiceIds, String speakerName, String roleBadgeKey,
                             long openedGameTime, boolean rewarding, Set<String> answeredNodes) {
            this(sessionId, playerId, villagerId, entityId, dimension, topicId, nodeId, nodeHistory, revision,
                    offeredChoiceIds, speakerName, roleBadgeKey, openedGameTime, rewarding, answeredNodes,
                    ContentGeneration.current());
        }

        public boolean currentGeneration() {
            return generation == ContentReloadCoordinator.committed().generation();
        }

        /** A session that may still take effect and has answered nothing yet. */
        public ActiveSession(UUID sessionId, UUID playerId, UUID villagerId, int entityId,
                             ResourceKey<Level> dimension, String topicId, String nodeId, List<String> nodeHistory,
                             int revision, Set<String> offeredChoiceIds, String speakerName, String roleBadgeKey,
                             long openedGameTime) {
            this(sessionId, playerId, villagerId, entityId, dimension, topicId, nodeId, nodeHistory, revision,
                    offeredChoiceIds, speakerName, roleBadgeKey, openedGameTime, true, Set.of());
        }

        /**
         * Whether answering the current node changes anything: only the first answer to each node does,
         * so going back and answering again is conversation, not another reward.
         */
        public boolean answerTakesEffect() {
            return rewarding && !answeredNodes.contains(nodeId);
        }

        /** The nodes answered once the current one is. */
        Set<String> answeredWithCurrent() {
            Set<String> next = new LinkedHashSet<>(answeredNodes);
            next.add(nodeId);
            return Set.copyOf(next);
        }
    }

    public enum StepStatus {
        NEXT_NODE,
        COMPLETED,
        REJECTED_STALE,
        REJECTED_FORGED
    }

    public record StepOutcome(
            StepStatus status,
            @Nullable String nextNodeId,
            @Nullable SocialDialogueCatalog.ResponseSpec chosenResponse) {
    }

    private static final Map<UUID, ActiveSession> SESSIONS = new ConcurrentHashMap<>();
    private static int tickCounter;

    private SocialDialogueRunner() {
    }

    public static void resetForTest() {
        SESSIONS.clear();
        tickCounter = 0;
    }

    public static Optional<ActiveSession> peekSession(@Nullable UUID playerId) {
        return playerId == null ? Optional.empty() : Optional.ofNullable(SESSIONS.get(playerId));
    }

    /** Builds the full live Runecraft/Social 2.0 evaluation context for a villager/player pair. */
    public static SocialDialogueCatalog.EvaluationContext buildContext(
            MinecraftServer server, Entity villager, ServerPlayer player) {
        RelationshipView rel = RelationshipService.inspect(server, villager, player);
        EmotionalStateView em = EmotionEngine.evaluate(server, villager);
        Optional<VillagerIdentityRecord> idOpt = Identity.of(villager);
        PersonalityVector pVec = Identity.personalityVector(villager);
        Map<String, Float> personalityMap = pVec == null ? Map.of() : pVec.toApiView().dimensions();

        String profession = McaCompat.getProfessionId(villager).orElse("villager");
        String age = McaCompat.ageGroup(villager).id();
        String culture = MobCompatResolver.profileOf(villager)
                .map(MobCompatProfile::cultureId)
                .filter(c -> c != null && !c.isBlank())
                .or(() -> idOpt.flatMap(VillagerIdentityRecord::culturalBackground))
                .orElse("");

        Set<String> activeIntegrations = collectActiveIntegrations();
        long today = WorldClock.gameDay(server);
        Set<String> recentTopics = RelationshipSavedData.get(server).recentDialogue(CanonicalActorIds.of(villager), player.getUUID(), today);

        Optional<String> epistemicLevel = Optional.empty();
        try {
            List<MemoryView> memories = SocialMemoryService.query(
                    player.serverLevel(), CanonicalActorIds.of(villager), Optional.of(player.getUUID()), 8);
            for (MemoryView mv : memories) {
                if (mv.archetype() == MemoryArchetype.TURNING_POINT
                        || mv.archetype() == MemoryArchetype.IMPRESSION
                        || mv.archetype() == MemoryArchetype.PROMISE) {
                    epistemicLevel = Optional.of("firsthand");
                    break;
                }
                if (epistemicLevel.isEmpty() && mv.archetype() == MemoryArchetype.SECONDHAND) {
                    epistemicLevel = Optional.of("secondhand");
                }
            }
        } catch (Throwable ignored) {
        }

        Map<String, String> standings = new LinkedHashMap<>();
        try {
            Map<StandingAudience, AudienceStandingView> resolved =
                    SixAudienceStandingResolver.resolveActive(player.serverLevel(), player, Optional.empty(), null);
            for (Map.Entry<StandingAudience, AudienceStandingView> e : resolved.entrySet()) {
                standings.put(e.getKey().key(), e.getValue().standingBandKey());
            }
        } catch (Throwable ignored) {
        }

        Map<String, Integer> skills = new LinkedHashMap<>();
        try {
            Map<SkillVerbDiscipline, Integer> spiSkills = SkillVerbRegistry.collectAllDisciplines(player);
            for (SkillVerbDiscipline d : SkillVerbDiscipline.values()) {
                int lvl = spiSkills.getOrDefault(d,
                        RunicEcosystemBridge.querySkillDisciplineLevel(player, d).orElse(0));
                if (lvl > 0) {
                    skills.put(d.key(), lvl);
                }
            }
        } catch (Throwable ignored) {
        }

        boolean hasAuthenticProvenance = false;
        try {
            ServerLevel lvl = player.serverLevel();
            hasAuthenticProvenance = ImmersiveCraftingBridge.inspectRichProvenance(lvl, player.getMainHandItem())
                    .filter(p -> !p.reproduction()).isPresent()
                    || ImmersiveCraftingBridge.inspectRichProvenance(lvl, player.getOffhandItem())
                    .filter(p -> !p.reproduction()).isPresent();
        } catch (Throwable ignored) {
        }

        Set<String> culturalClues = Set.of();
        try {
            if (server != null) {
                culturalClues = SocialLifeSavedData.get(server).culturalClues().cluesFor(player.getUUID());
            }
        } catch (Throwable ignored) {
        }

        return new SocialDialogueCatalog.EvaluationContext(
                rel.trust(),
                rel.resentment(),
                rel.familiarity(),
                rel.respect(),
                em.dominantEmotion(),
                rel.activeRoles(),
                new LinkedHashSet<>(idOpt.map(VillagerIdentityRecord::hobbies).orElse(Set.of())),
                idOpt.map(VillagerIdentityRecord::interests).map(Set::copyOf).orElse(Set.of()),
                profession,
                age,
                culture,
                activeIntegrations,
                personalityMap,
                recentTopics,
                epistemicLevel,
                Map.copyOf(standings),
                Map.copyOf(skills),
                hasAuthenticProvenance,
                culturalClues, permissions(server, villager, player));
    }

    /** Proposes the highest-fit eligible {@link SocialDialogueCatalog} topic for the Dynamic Hub. */
    public static Optional<SocialDialogueCatalog.TopicEntry> proposeForHub(Entity villager, ServerPlayer player) {
        if (villager == null || player == null || player.getServer() == null
                || !McaCompat.isMcaVillager(villager)
                || EffectGuard.withheld(player, villager)
                || !TownsteadStoryPolicy.genericAllowed(villager, player)) {
            return Optional.empty();
        }
        SocialDialogueCatalog catalog = SocialDialogueCatalog.active();
        if (catalog.isEmpty()) {
            return Optional.empty();
        }
        try {
            MinecraftServer server = player.getServer();
            SocialDialogueCatalog.EvaluationContext ctx = buildContext(server, villager, player);
            long seed = WorldClock.gameDay(server) ^ villager.getUUID().getLeastSignificantBits()
                    ^ player.getUUID().getMostSignificantBits();
            return catalog.selectBest(ctx, seed)
                    .filter(t -> !ctx.recentTopicIds().contains(t.id()));
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Social dialogue hub proposal failed", t);
            return Optional.empty();
        }
    }

    /** True when {@code topicId} is in {@link SocialDialogueCatalog} and currently eligible for this pair. */
    public static boolean isTopicAvailableForPair(String topicId, Entity villager, ServerPlayer player) {
        if (topicId == null || villager == null || player == null || player.getServer() == null) {
            return false;
        }
        Optional<SocialDialogueCatalog.TopicEntry> entry = SocialDialogueCatalog.active().topic(topicId);
        if (entry.isEmpty()) {
            return false;
        }
        if (EffectGuard.withheld(player, villager) || !TownsteadStoryPolicy.genericAllowed(villager, player)) {
            return false;
        }
        try {
            return SocialDialogueCatalog.active()
                    .rejectionReason(entry.get(), buildContext(player.getServer(), villager, player))
                    .isEmpty();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Opens an interactive multi-turn {@link SocialDialogueCatalog} conversation for this villager. */
    public static boolean tryOpen(Entity villager, ServerPlayer player, Optional<String> explicitTopicId) {
        if (villager == null || player == null || player.hasDisconnected() || !player.isAlive()
                || player.isSpectator() || player.level() != villager.level()
                || player.getServer() == null || !villager.isAlive() || villager.isRemoved()
                || !McaCompat.isMcaVillager(villager)
                || player.distanceToSqr(villager) > MAX_INTERACT_DIST_SQR
                || EffectGuard.withheld(player, villager)
                || !TownsteadStoryPolicy.genericAllowed(villager, player)) {
            return false;
        }
        SocialDialogueCatalog catalog = SocialDialogueCatalog.active();
        if (catalog.isEmpty()) {
            return false;
        }
        MinecraftServer server = player.getServer();
        SocialDialogueCatalog.EvaluationContext ctx = buildContext(server, villager, player);
        Optional<SocialDialogueCatalog.TopicEntry> selected;
        if (explicitTopicId != null && explicitTopicId.isPresent() && !explicitTopicId.get().isBlank()) {
            selected = catalog.topic(explicitTopicId.get())
                    .filter(t -> catalog.rejectionReason(t, ctx).isEmpty());
        } else {
            long seed = WorldClock.gameDay(server) ^ villager.getUUID().getLeastSignificantBits()
                    ^ player.getUUID().getMostSignificantBits();
            selected = catalog.selectBest(ctx, seed);
        }
        if (selected.isEmpty()) {
            return false;
        }
        SocialDialogueCatalog.TopicEntry topic = selected.get();
        Optional<SocialDialogueCatalog.NodeSpec> entryNodeOpt = topic.entryNode();
        if (entryNodeOpt.isEmpty()) {
            return false;
        }
        SocialDialogueCatalog.NodeSpec entryNode = entryNodeOpt.get();

        ActiveSession prev = SESSIONS.remove(player.getUUID());
        if (prev != null) {
            ConversationsNetwork.sendNativeDialogueClose(player, new NativeNpcDialogueCloseS2C(
                    prev.sessionId(), "", "", prev.speakerName()));
        }

        List<NativeNpcDialogueOpenS2C.ChoiceView> views = new ArrayList<>();
        Set<String> offered = new LinkedHashSet<>();
        for (SocialDialogueCatalog.ResponseSpec resp : entryNode.responses()) {
            views.add(new NativeNpcDialogueOpenS2C.ChoiceView(resp.id(), resp.labelKey(), true, false));
            offered.add(resp.id());
        }

        String speakerName = McaCompat.getVillagerName(villager)
                .filter(n -> !n.isBlank())
                .orElseGet(() -> villager.getName().getString());
        String roleBadgeKey = dev.otectus.mcaconversations.network.DialogueLimits.DOMAIN_PREFIX + topic.domain();
        long now = WorldClock.gameTime(server);

        ActiveSession session = new ActiveSession(
                UUID.randomUUID(),
                player.getUUID(),
                villager.getUUID(),
                villager.getId(),
                villager.level().dimension(),
                topic.id(),
                entryNode.id(),
                List.of(),
                1,
                Set.copyOf(offered),
                speakerName,
                roleBadgeKey,
                now,
                // Reopened while still cooling down, it can be read again but has already had its effect.
                !ctx.recentTopicIds().contains(topic.id()),
                Set.of());
        SESSIONS.put(player.getUUID(), session);
        ConversationsNetwork.sendNativeDialogueOpen(player, new NativeNpcDialogueOpenS2C(
                session.sessionId(),
                session.entityId(),
                session.villagerId(),
                session.speakerName(),
                session.roleBadgeKey(),
                session.nodeId(),
                session.revision(),
                entryNode.phraseKey(),
                "",
                false,
                List.copyOf(views)));
        return true;
    }

    /**
     * Handles a {@code NativeNpcDialogueSelectC2S} packet if {@code sessionId} belongs to an active
     * social dialogue session; returns {@code false} so native supernatural sessions proceed normally.
     */
    public static boolean handleSelect(
            ServerPlayer player,
            UUID sessionId,
            int revision,
            String choiceId,
            boolean closeOnly) {
        if (player == null || sessionId == null) {
            return false;
        }
        ActiveSession current = SESSIONS.get(player.getUUID());
        if (current == null || !current.sessionId().equals(sessionId)) {
            return false;
        }
        if (!current.currentGeneration()) {
            invalidateAndNotify(player, current, "gui.mcaconversations.native_dialogue.closed.invalid");
            return true;
        }
        if (revision != current.revision()) return true;
        if (closeOnly) {
            SESSIONS.remove(player.getUUID(), current);
            return true;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            SESSIONS.remove(player.getUUID(), current);
            return true;
        }
        ServerLevel level = player.serverLevel();
        if (!level.dimension().equals(current.dimension())) {
            invalidateAndNotify(player, current, "gui.mcaconversations.native_dialogue.closed.invalid");
            return true;
        }
        Entity villager = level.getEntity(current.villagerId());
        if (villager == null || !villager.isAlive() || villager.isRemoved()
                || player.distanceToSqr(villager) > MAX_INTERACT_DIST_SQR) {
            invalidateAndNotify(player, current, "gui.mcaconversations.native_dialogue.closed.invalid");
            return true;
        }

        Optional<SocialDialogueCatalog.TopicEntry> topicOpt = SocialDialogueCatalog.active().topic(current.topicId());
        if (topicOpt.isEmpty() || player.isSpectator() || !player.isAlive() || player.hasDisconnected()
                || villager.getId() != current.entityId() || EffectGuard.withheld(player, villager)
                || !TownsteadStoryPolicy.genericAllowed(villager, player)
                || !permissions(server, villager, player).allows(topicOpt.get())
                || (!topicOpt.get().predicate().ages().isEmpty()
                    && !topicOpt.get().predicate().ages().contains(McaCompat.ageGroup(villager).id()))) {
            invalidateAndNotify(player, current, "gui.mcaconversations.native_dialogue.closed.invalid");
            return true;
        }
        SocialDialogueCatalog.TopicEntry topic = topicOpt.get();

        // Support navigating back to previous node without re-applying effects.
        if (BACK_CHOICE_ID.equals(choiceId)) {
            if (current.revision() != revision || current.nodeHistory().isEmpty()) {
                return true;
            }
            List<String> nextHistory = new ArrayList<>(current.nodeHistory());
            String prevNodeId = nextHistory.remove(nextHistory.size() - 1);
            Optional<SocialDialogueCatalog.NodeSpec> prevNodeOpt = topic.node(prevNodeId);
            if (prevNodeOpt.isEmpty()) {
                invalidateAndNotify(player, current, "");
                return true;
            }
            sendNode(player, current, prevNodeOpt.get(), List.copyOf(nextHistory), current.answeredNodes());
            return true;
        }

        StepOutcome step = stepPure(current, revision, choiceId, topic);
        if (step.status() == StepStatus.REJECTED_STALE || step.status() == StepStatus.REJECTED_FORGED) {
            return true;
        }

        SocialDialogueCatalog.ResponseSpec resp = step.chosenResponse();
        if (step.status() == StepStatus.COMPLETED) {
            if (!SESSIONS.remove(player.getUUID(), current)) {
                return true;
            }
            if (resp != null && claimEffect(server, villager, current, topic)) {
                applyResponseEffects(server, level, villager, player, topic, resp);
            }
            ConversationsNetwork.sendNativeDialogueClose(player, new NativeNpcDialogueCloseS2C(
                    current.sessionId(), "", "", current.speakerName()));
            return true;
        }

        Optional<SocialDialogueCatalog.NodeSpec> nextNodeOpt = topic.node(step.nextNodeId());
        if (nextNodeOpt.isEmpty()) {
            SESSIONS.remove(player.getUUID(), current);
            ConversationsNetwork.sendNativeDialogueClose(player, new NativeNpcDialogueCloseS2C(
                    current.sessionId(), "", "", current.speakerName()));
            return true;
        }

        List<String> nextHistory = new ArrayList<>(current.nodeHistory());
        nextHistory.add(current.nodeId());
        if (!sendNode(player, current, nextNodeOpt.get(), List.copyOf(nextHistory), current.answeredWithCurrent())) {
            return true;
        }
        if (resp != null && claimEffect(server, villager, current, topic)) {
            applyResponseEffects(server, level, villager, player, topic, resp);
        }
        return true;
    }

    /** Pure, side-effect-free step validation for deterministic unit testing. */
    public static StepOutcome stepPure(
            @Nullable ActiveSession current,
            int revision,
            @Nullable String choiceId,
            @Nullable SocialDialogueCatalog.TopicEntry topic) {
        if (current == null || topic == null || !current.currentGeneration()
                || !current.topicId().equals(topic.id()) || current.revision() != revision) {
            return new StepOutcome(StepStatus.REJECTED_STALE, null, null);
        }
        if (choiceId == null || !current.offeredChoiceIds().contains(choiceId)) {
            return new StepOutcome(StepStatus.REJECTED_FORGED, null, null);
        }
        Optional<SocialDialogueCatalog.NodeSpec> nodeOpt = topic.node(current.nodeId());
        if (nodeOpt.isEmpty()) {
            return new StepOutcome(StepStatus.REJECTED_FORGED, null, null);
        }
        SocialDialogueCatalog.ResponseSpec chosen = null;
        for (SocialDialogueCatalog.ResponseSpec resp : nodeOpt.get().responses()) {
            if (resp.id().equals(choiceId)) {
                chosen = resp;
                break;
            }
        }
        if (chosen == null) {
            return new StepOutcome(StepStatus.REJECTED_FORGED, null, null);
        }
        if (chosen.endsConversation() || chosen.nextNodeId().isEmpty()
                || topic.node(chosen.nextNodeId()).isEmpty()) {
            return new StepOutcome(StepStatus.COMPLETED, null, chosen);
        }
        return new StepOutcome(StepStatus.NEXT_NODE, chosen.nextNodeId(), chosen);
    }

    private static boolean sendNode(
            ServerPlayer player,
            ActiveSession previous,
            SocialDialogueCatalog.NodeSpec nextNode,
            List<String> history,
            Set<String> answeredNodes) {
        List<NativeNpcDialogueOpenS2C.ChoiceView> views = new ArrayList<>();
        Set<String> offered = new LinkedHashSet<>();
        for (SocialDialogueCatalog.ResponseSpec resp : nextNode.responses()) {
            views.add(new NativeNpcDialogueOpenS2C.ChoiceView(resp.id(), resp.labelKey(), true, false));
            offered.add(resp.id());
        }
        ActiveSession updated = new ActiveSession(
                previous.sessionId(),
                previous.playerId(),
                previous.villagerId(),
                previous.entityId(),
                previous.dimension(),
                previous.topicId(),
                nextNode.id(),
                history,
                previous.revision() + 1,
                Set.copyOf(offered),
                previous.speakerName(),
                previous.roleBadgeKey(),
                previous.openedGameTime(),
                previous.rewarding(),
                answeredNodes, previous.generation());
        if (!SESSIONS.replace(player.getUUID(), previous, updated)) {
            return false;
        }
        ConversationsNetwork.sendNativeDialogueOpen(player, new NativeNpcDialogueOpenS2C(
                updated.sessionId(),
                updated.entityId(),
                updated.villagerId(),
                updated.speakerName(),
                updated.roleBadgeKey(),
                updated.nodeId(),
                updated.revision(),
                nextNode.phraseKey(),
                "",
                !history.isEmpty(),
                List.copyOf(views)));
        return true;
    }

    private static void applyResponseEffects(
            MinecraftServer server,
            ServerLevel level,
            Entity villager,
            ServerPlayer player,
            SocialDialogueCatalog.TopicEntry topic,
            SocialDialogueCatalog.ResponseSpec resp) {
        try {
            Map<RelationshipDimension, Float> mapped = new EnumMap<>(RelationshipDimension.class);
            for (Map.Entry<String, Float> d : resp.dimensionDeltas().entrySet()) {
                RelationshipDimension.byKey(d.getKey()).ifPresent(dim -> mapped.put(dim, d.getValue()));
            }
            String attitude = resp.attitude() == null ? "" : resp.attitude().toLowerCase(Locale.ROOT);
            boolean explicitRomantic = "romantic".equals(attitude) || "flirt".equals(attitude);
            if (!mapped.isEmpty()) {
                RelationshipService.applyInteraction(
                        villager, player, "social_dialogue:" + topic.id(), mapped, explicitRomantic);
            }
            if (resp.emotionShift().isPresent()) {
                EmotionalState.byKey(resp.emotionShift().get()).ifPresent(state -> {
                    ResourceLocation causeId = ResourceLocation.tryParse("mcaconversations:social_dialogue/" + topic.id());
                    if (causeId != null) {
                        EmotionEngine.recordCause(server, villager, player, state, 0.35F, causeId, "social_dialogue");
                    }
                });
            }
            if (resp.memoryCategory().isPresent()) {
                MemoryCategory category = MemoryCategory.valueOf(resp.memoryCategory().get().toUpperCase(Locale.ROOT));
                ResourceLocation source = ResourceLocation.tryParse("mcaconversations:social_dialogue");
                if (source != null) {
                    SocialMemoryService.recordVerified(
                            level,
                            CanonicalActorIds.of(villager),
                            Optional.of(player.getUUID()),
                            Optional.of(villager.blockPosition()),
                            category,
                            0.45F,
                            0.50F,
                            "social_dialogue:" + topic.id() + ":" + resp.id(),
                            source,
                            topic.id(),
                            true,
                            Optional.empty());
                }
            }
            OrganicSocialDirector.onSpokenExchange(villager, player, "social_dialogue." + topic.id(), resp.id());
        } catch (RuntimeException t) {
            McaConversations.LOGGER.error("Social dialogue response effects failed for {}/{}", topic.id(), resp.id(), t);
        }
    }

    public static void onServerTick(MinecraftServer server) {
        if (server == null || SESSIONS.isEmpty()) {
            return;
        }
        tickCounter++;
        if (tickCounter % 10 != 0) {
            return;
        }
        for (ActiveSession session : List.copyOf(SESSIONS.values())) {
            ServerPlayer player = server.getPlayerList().getPlayer(session.playerId());
            if (player == null || player.hasDisconnected() || !player.isAlive()) {
                SESSIONS.remove(session.playerId(), session);
                continue;
            }
            ServerLevel level = player.serverLevel();
            if (!level.dimension().equals(session.dimension())) {
                invalidateAndNotify(player, session, "gui.mcaconversations.native_dialogue.closed.invalid");
                continue;
            }
            Entity villager = level.getEntity(session.villagerId());
            if (villager == null || !villager.isAlive() || villager.isRemoved()
                    || player.distanceToSqr(villager) > MAX_INTERACT_DIST_SQR) {
                invalidateAndNotify(player, session, "gui.mcaconversations.native_dialogue.closed.invalid");
            }
        }
    }

    public static void onEntityInvalidated(@Nullable Entity entity) {
        if (entity == null || SESSIONS.isEmpty()) {
            return;
        }
        UUID villagerId = entity.getUUID();
        MinecraftServer server = entity.getServer();
        for (ActiveSession session : List.copyOf(SESSIONS.values())) {
            if (!session.villagerId().equals(villagerId)) {
                continue;
            }
            if (SESSIONS.remove(session.playerId(), session) && server != null) {
                ServerPlayer player = server.getPlayerList().getPlayer(session.playerId());
                if (player != null && !player.hasDisconnected()) {
                    ConversationsNetwork.sendNativeDialogueClose(player, new NativeNpcDialogueCloseS2C(
                            session.sessionId(),
                            "gui.mcaconversations.native_dialogue.closed.invalid",
                            "",
                            session.speakerName()));
                }
            }
        }
    }

    public static void close(ServerPlayer player) {
        peekSession(player.getUUID()).ifPresent(session -> invalidateAndNotify(player, session, ""));
    }

    public static void onPlayerLogout(@Nullable UUID playerId) {
        if (playerId != null) {
            SESSIONS.remove(playerId);
        }
    }

    private static void invalidateAndNotify(ServerPlayer player, ActiveSession session, String reasonKey) {
        if (!SESSIONS.remove(session.playerId(), session)) return;
        ConversationsNetwork.sendNativeDialogueClose(player, new NativeNpcDialogueCloseS2C(
                session.sessionId(),
                reasonKey == null ? "" : reasonKey,
                "",
                session.speakerName()));
    }

    private static Set<String> collectActiveIntegrations() {
        Set<String> out = new LinkedHashSet<>();
        try {
            for (IntegrationRegistry.Entry entry : IntegrationRegistry.all().values()) {
                if (entry.status() == IntegrationStatus.ACTIVE) {
                    if (entry.id() != null && !entry.id().isBlank()) {
                        out.add(entry.id().toLowerCase(Locale.ROOT));
                    }
                    if (entry.modId() != null && !entry.modId().isBlank()) {
                        out.add(entry.modId().toLowerCase(Locale.ROOT));
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return Set.copyOf(out);
    }

    private static SocialDialogueCatalog.Permissions permissions(MinecraftServer server, Entity villager, ServerPlayer player) {
        var site = SiteInstitutionSavedData.get(server).getSite(SuccessionService.LANTERN);
        return new SocialDialogueCatalog.Permissions(McaCompat.isRomanceEligible(villager, player),
                SuccessionService.lanternTopics(site.orElse(null), CanonicalActorIds.of(villager)));
    }

    private static boolean claimEffect(MinecraftServer server, Entity villager, ActiveSession session,
                                       SocialDialogueCatalog.TopicEntry topic) {
        // Claim once, before applying any effect. Subsequent new nodes belong to the same paid reading.
        return session.answerTakesEffect() && (!session.answeredNodes().isEmpty()
                || RelationshipSavedData.get(server).claimDialogue(CanonicalActorIds.of(villager),
                session.playerId(), topic.id(), WorldClock.gameDay(server), topic.cooldownDays()));
    }

    public static void contentPublished(MinecraftServer server) {
        if (SESSIONS.isEmpty()) return;
        server.execute(() -> {
            for (ActiveSession session : List.copyOf(SESSIONS.values())) {
                if (session.currentGeneration()) continue;
                ServerPlayer player = server.getPlayerList().getPlayer(session.playerId());
                if (player == null || player.hasDisconnected()) SESSIONS.remove(session.playerId(), session);
                else invalidateAndNotify(player, session, "gui.mcaconversations.native_dialogue.closed.invalid");
            }
        });
    }
}
