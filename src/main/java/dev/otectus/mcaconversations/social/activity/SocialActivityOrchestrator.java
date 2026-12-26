package dev.otectus.mcaconversations.social.activity;

import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.api.v1.model.ActivityLifecycleState;
import dev.otectus.mcaconversations.api.v1.model.ActivityMicroChoice;
import dev.otectus.mcaconversations.api.v1.model.ActivityOutcomeArtifact;
import dev.otectus.mcaconversations.api.v1.model.ActivitySessionView;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.api.v1.spi.SocialActivityAdapter;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.api.v1.spi.SocialGameAdapter;
import dev.otectus.mcaconversations.social.CanonicalActorIds;
import dev.otectus.mcaconversations.social.clock.SocialClockGovernor;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
import dev.otectus.mcaconversations.social.invitation.InvitationManager;
import dev.otectus.mcaconversations.social.memory.SocialMemoryService;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipRecord;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import dev.otectus.mcaconversations.McaConversations;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.annotation.Nullable;

/**
 * Orchestrates shared social activities and structured turn-based social games ({@code chess},
 * {@code dice}). Strictly enforces real participation before creating shared-activity memories or
 * relationship rewards.
 */
public final class SocialActivityOrchestrator {

    public static final int MAX_ACTIVE_SESSIONS = 128;
    public static final long SESSION_IDLE_TIMEOUT_TICKS = 6_000L;
    public static final long PATHING_BLOCK_TICKS = 200L;
    public static final double ACTIVITY_MAX_DISTANCE_SQ = 256.0D;
    public static final long MIN_STEP_INTERVAL_TICKS = 10L;
    public static final int MAX_MICRO_CHOICES = 8;
    public static final float MAX_MICRO_CHOICE_WARMTH_BONUS = 0.12F;

    private static final ResourceLocation SOURCE = ResourceLocation.tryBuild("mcaconversations", "activities");
    private static final AtomicBoolean BUILTINS_REGISTERED = new AtomicBoolean(false);
    private static final Map<UUID, MutableSession> SESSIONS = new ConcurrentHashMap<>();

    private SocialActivityOrchestrator() {
    }

    private static final class MutableSession {
        final UUID sessionId;
        final ResourceLocation activityId;
        final UUID hostVillagerId;
        final Set<UUID> participantIds;
        final Optional<BlockPos> location;
        /** The accepted invitation this session fulfils, when it began from one. */
        final Optional<UUID> invitationId;
        final long startedGameDay;
        final int targetSteps;
        String state;
        ActivityLifecycleState lifecycleState = ActivityLifecycleState.ACTIVE;
        int progressSteps;
        boolean playerParticipated;
        long lastActivityTick;
        long lastStepTick = Long.MIN_VALUE;
        long pausedSinceTick = -1L;
        long pathBlockedTicks = 0L;
        net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension;
        final List<ActivityMicroChoice> selectedChoices = new ArrayList<>();
        final List<ActivityOutcomeArtifact> producedArtifacts = new ArrayList<>();

        MutableSession(
                UUID sessionId,
                ResourceLocation activityId,
                UUID hostVillagerId,
                Set<UUID> participantIds,
                Optional<BlockPos> location,
                Optional<UUID> invitationId,
                long startedGameDay,
                int targetSteps,
                long nowTick) {
            this.sessionId = sessionId;
            this.activityId = activityId;
            this.hostVillagerId = hostVillagerId;
            this.participantIds = Set.copyOf(participantIds);
            this.location = location == null ? Optional.empty() : location;
            this.invitationId = invitationId;
            this.startedGameDay = startedGameDay;
            this.targetSteps = Math.max(1, targetSteps);
            this.state = "active";
            this.progressSteps = 0;
            this.playerParticipated = false;
            this.lastActivityTick = nowTick;
        }

        ActivitySessionView toView() {
            return new ActivitySessionView(
                    sessionId,
                    activityId,
                    hostVillagerId,
                    participantIds,
                    state,
                    location,
                    startedGameDay,
                    progressSteps,
                    targetSteps,
                    playerParticipated);
        }
    }

    public static void registerBuiltInAdapters() {
        if (!BUILTINS_REGISTERED.compareAndSet(false, true)) {
            return;
        }
        SocialExtensionRegistry registry = SocialExtensionRegistry.instance();
        for (BuiltInActivityKind kind : BuiltInActivityKind.values()) {
            ResourceLocation id = ResourceLocation.tryBuild("mcaconversations", kind.key);
            if (registry.activityAdapter(id).isEmpty()) {
                registry.registerActivityAdapter(new BuiltInSimpleActivityAdapter(id, kind));
            }
        }
        ResourceLocation chessId = ResourceLocation.tryBuild("mcaconversations", "chess");
        if (registry.gameAdapter(chessId).isEmpty()) {
            registry.registerGameAdapter(new ChessGameAdapter(chessId));
        }
        ResourceLocation diceId = ResourceLocation.tryBuild("mcaconversations", "dice");
        if (registry.gameAdapter(diceId).isEmpty()) {
            registry.registerGameAdapter(new DiceGameAdapter(diceId));
        }
    }

    public static Optional<ActivitySessionView> startSession(
            ServerLevel level,
            ResourceLocation activityId,
            UUID hostVillagerId,
            Set<UUID> participantIds,
            Optional<BlockPos> location) {
        return startSession(level, activityId, hostVillagerId, participantIds, location, Optional.empty());
    }

    /** As above, for a session that fulfils {@code invitationId} when it is genuinely completed. */
    public static Optional<ActivitySessionView> startSession(
            ServerLevel level,
            ResourceLocation activityId,
            UUID hostVillagerId,
            Set<UUID> participantIds,
            Optional<BlockPos> location,
            Optional<UUID> invitationId) {
        if (level == null || level.getServer() == null || activityId == null || hostVillagerId == null) {
            return Optional.empty();
        }
        registerBuiltInAdapters();
        Optional<SocialActivityAdapter> adapterOpt = SocialExtensionRegistry.instance().activityAdapter(activityId);
        SocialActivityAdapter.ActivitySpec spec = adapterOpt.map(SocialActivityAdapter::spec)
                .or(() -> SocialExtensionRegistry.instance().gameAdapter(activityId).map(SocialGameAdapter::spec))
                .orElse(null);
        if (spec == null) {
            return Optional.empty();
        }
        Set<UUID> participants = participantIds == null ? Set.of() : Set.copyOf(participantIds);
        if (participants.size() < spec.minParticipants() || participants.size() > spec.maxParticipants()) {
            return Optional.empty();
        }
        if (spec.requiresLocation() && (location == null || location.isEmpty())) {
            return Optional.empty();
        }
        if (spec.defaultTargetSteps() < 1 || participants.isEmpty()) return Optional.empty();
        long today = SocialClockGovernor.businessDay(level.getServer());
        long nowTick = WorldClock.gameTime(level.getServer());
        MutableSession session = new MutableSession(
                UUID.randomUUID(),
                activityId,
                hostVillagerId,
                participants,
                location,
                invitationId == null ? Optional.empty() : invitationId,
                today,
                spec.defaultTargetSteps(),
                nowTick);
        session.dimension = level.dimension();
        if (!allPresent(level, session) || !admit(session)) return Optional.empty();
        // Reserve before calling adapters. Some optional integrations start physical animations here.
        try {
            if (adapterOpt.isPresent() && !adapterOpt.get().canStart(level, hostVillagerId, participants, session.location)) {
                SESSIONS.remove(session.sessionId, session);
                return Optional.empty();
            }
        } catch (RuntimeException failure) {
            McaConversations.LOGGER.error("Cannot start activity {}", activityId, failure);
            finish(level, session.sessionId, ActivityLifecycleState.FAILED);
            return Optional.empty();
        }
        return Optional.of(session.toView());
    }

    /** Pure deterministic session starter for server/simulation callers. */
    public static ActivitySessionView startSessionPure(
            ResourceLocation activityId,
            UUID hostVillagerId,
            Set<UUID> participantIds,
            Optional<BlockPos> location,
            long businessDay,
            long nowTick,
            int targetSteps) {
        registerBuiltInAdapters();
        MutableSession session = new MutableSession(
                UUID.randomUUID(), activityId, hostVillagerId,
                participantIds == null ? Set.of() : participantIds,
                location, Optional.empty(), businessDay, Math.max(1, targetSteps), nowTick);
        if (!admit(session)) throw new IllegalStateException("Activity capacity reached or actor already busy");
        return session.toView();
    }

    public static boolean atCapacity() {
        return SESSIONS.size() >= MAX_ACTIVE_SESSIONS;
    }

    private static synchronized boolean admit(MutableSession candidate) {
        if (atCapacity() || candidate.participantIds.isEmpty()
                || candidate.participantIds.contains(candidate.hostVillagerId)) return false;
        for (MutableSession other : SESSIONS.values()) {
            if (other.hostVillagerId.equals(candidate.hostVillagerId)
                    || other.participantIds.contains(candidate.hostVillagerId)
                    || candidate.participantIds.contains(other.hostVillagerId)
                    || !java.util.Collections.disjoint(other.participantIds, candidate.participantIds)
                    || (candidate.invitationId.isPresent() && candidate.invitationId.equals(other.invitationId))) return false;
        }
        return SESSIONS.putIfAbsent(candidate.sessionId, candidate) == null;
    }

    private static boolean allPresent(ServerLevel level, MutableSession session) {
        if (level == null || !level.dimension().equals(session.dimension)) return false;
        for (UUID id : session.participantIds) {
            ServerPlayer actor = level.getServer().getPlayerList().getPlayer(id);
            if (actor == null || actor.hasDisconnected() || !isParticipantWithinActivityRange(level, session, actor)) return false;
        }
        return true;
    }

    static boolean isCurrent(ServerPlayer actor, UUID id) {
        MutableSession session = SESSIONS.get(id);
        return session != null && session.lifecycleState == ActivityLifecycleState.ACTIVE
                && session.participantIds.contains(actor.getUUID()) && allPresent(actor.serverLevel(), session)
                && WorldClock.gameTime(actor.getServer()) - session.lastActivityTick <= SESSION_IDLE_TIMEOUT_TICKS;
    }

    static boolean permitsMove(ActivitySessionView view, UUID actor, String choice) {
        if (view == null || actor == null || choice == null || !"active".equals(view.state())
                || view.progressSteps() >= view.targetSteps() || view.participantIds().isEmpty()) return false;
        UUID turn = view.participantIds().stream().sorted().skip(view.progressSteps() % view.participantIds().size())
                .findFirst().orElseThrow();
        return actor.equals(turn) && (findMicroChoice(view.activityId(), choice).isPresent()
                || ("mcaconversations:chess".equals(view.activityId().toString()) && "resign".equals(choice)));
    }

    /** Micro-choices contextualized to the active shared activity (CONV-204). */
    public static List<ActivityMicroChoice> availableMicroChoices(ResourceLocation activityId) {
        String path = activityId == null ? "" : activityId.getPath();
        return switch (path) {
            case "cooking", "share_meal" -> List.of(
                    new ActivityMicroChoice("share_secret_herb", "mcaconversations.activity.choice.herb", "recipe_note", 0.06F),
                    new ActivityMicroChoice("steady_broth", "mcaconversations.activity.choice.broth", "recipe_note", 0.04F));
            case "chess", "dice" -> List.of(
                    new ActivityMicroChoice("cautious_opening", "mcaconversations.activity.choice.cautious", "play_habit", 0.04F),
                    new ActivityMicroChoice("bold_gambit", "mcaconversations.activity.choice.gambit", "play_habit", 0.05F));
            case "fishing" -> List.of(
                    new ActivityMicroChoice("mend_line_together", "mcaconversations.activity.choice.line", "shared_catch", 0.05F),
                    new ActivityMicroChoice("quiet_watch", "mcaconversations.activity.choice.watch", "shared_catch", 0.04F));
            case "hunting_tracking" -> List.of(
                    new ActivityMicroChoice("read_mud_tracks", "mcaconversations.activity.choice.tracks", "trail_note", 0.05F),
                    new ActivityMicroChoice("share_thermos", "mcaconversations.activity.choice.warmth", "trail_note", 0.05F));
            case "tavern_drinks" -> List.of(
                    new ActivityMicroChoice("raise_lantern_toast", "mcaconversations.activity.choice.toast", "hearth_toast", 0.06F),
                    new ActivityMicroChoice("swap_road_song", "mcaconversations.activity.choice.song", "hearth_toast", 0.05F));
            default -> List.of(
                    new ActivityMicroChoice("share_anecdote", "mcaconversations.activity.choice.anecdote", "shared_keepsake", 0.04F),
                    new ActivityMicroChoice("take_a_breather", "mcaconversations.activity.choice.breather", "shared_keepsake", 0.03F));
        };
    }

    /**
     * The living entity behind a host id, which for a mob MCA: Mob Compatibility bridged is its
     * character's id rather than the entity's own.
     */
    @Nullable
    static Entity findHost(ServerLevel level, UUID hostId, ServerPlayer near) {
        Entity direct = level.getEntity(hostId);
        if (direct != null) {
            return direct;
        }
        return level.getEntities(near, near.getBoundingBox().inflate(16.0D),
                        e -> e.isAlive() && hostId.equals(CanonicalActorIds.of(e)))
                .stream().findFirst().orElse(null);
    }

    private static boolean isParticipantWithinActivityRange(
            ServerLevel level, MutableSession session, ServerPlayer actor) {
        if (level == null || session == null || actor == null
                || !actor.isAlive() || actor.isRemoved() || actor.isSpectator()
                || actor.level() != level) {
            return false;
        }
        Entity host = findHost(level, session.hostVillagerId, actor);
        if (host == null || !host.isAlive() || host.isRemoved()
                || actor.distanceToSqr(host) > ACTIVITY_MAX_DISTANCE_SQ) {
            return false;
        }
        if (InvitationManager.isRomanticActivityId(session.activityId)
                && !dev.otectus.mcaconversations.compat.McaCompat.isRomanceEligible(host, actor)) return false;
        if (session.location.isPresent()) {
            BlockPos pos = session.location.get();
            if (actor.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > ACTIVITY_MAX_DISTANCE_SQ) {
                return false;
            }
        }
        return true;
    }

    private static boolean allowStepCadence(MutableSession session, long nowTick) {
        return session.lastStepTick == Long.MIN_VALUE
                || (nowTick - session.lastStepTick) >= MIN_STEP_INTERVAL_TICKS;
    }

    public static Optional<ActivityMicroChoice> selectMicroChoice(
            ServerLevel level, UUID sessionId, ServerPlayer actor, String choiceId) {
        if (level == null || level.getServer() == null || actor == null || sessionId == null) {
            return Optional.empty();
        }
        MutableSession session = SESSIONS.get(sessionId);
        if (session == null || !session.participantIds.contains(actor.getUUID())
                || session.lifecycleState != ActivityLifecycleState.ACTIVE
                || level != actor.serverLevel() || !isCurrent(actor, sessionId)
                || !permitsMove(session.toView(), actor.getUUID(), choiceId)
                || SocialExtensionRegistry.instance().gameAdapter(session.activityId).isPresent()
                || findMicroChoice(session.activityId, choiceId).isEmpty()) {
            return Optional.empty();
        }
        long nowTick = WorldClock.gameTime(level.getServer());
        if (!allowStepCadence(session, nowTick)) {
            return Optional.empty();
        }
        Optional<SocialActivityAdapter> adapter = SocialExtensionRegistry.instance().activityAdapter(session.activityId);
        try {
            if (adapter.isEmpty() || !adapter.get().onStep(level, session.toView(), actor)) return Optional.empty();
        } catch (RuntimeException failure) {
            McaConversations.LOGGER.error("Activity step failed for {}", sessionId, failure);
            finish(level, sessionId, ActivityLifecycleState.FAILED);
            return Optional.empty();
        }
        Optional<ActivityMicroChoice> selected = selectMicroChoicePure(sessionId, actor.getUUID(), choiceId, nowTick);
        if (selected.isPresent()) {
            session.lastStepTick = nowTick;
            SharedActivityService.narrate(actor, Component.translatable(selected.get().labelKey()));
            if (session.progressSteps >= session.targetSteps) {
                finish(level, sessionId, ActivityLifecycleState.COMPLETED);
            }
        }
        return selected;
    }

    private static Optional<ActivityMicroChoice> findMicroChoice(ResourceLocation activityId, String choiceId) {
        String wanted = choiceId == null ? "" : choiceId;
        return availableMicroChoices(activityId).stream()
                .filter(c -> c.choiceId().equals(wanted))
                .findFirst();
    }

    public static Optional<ActivityMicroChoice> selectMicroChoicePure(
            UUID sessionId, UUID actorId, String choiceId, long nowTick) {
        MutableSession session = sessionId == null ? null : SESSIONS.get(sessionId);
        if (session == null || actorId == null || !session.participantIds.contains(actorId)
                || session.lifecycleState != ActivityLifecycleState.ACTIVE) {
            return Optional.empty();
        }
        if (!permitsMove(session.toView(), actorId, choiceId) || !allowStepCadence(session, nowTick)
                || nowTick - session.lastActivityTick > SESSION_IDLE_TIMEOUT_TICKS) return Optional.empty();
        ActivityMicroChoice matched = findMicroChoice(session.activityId, choiceId).orElse(null);
        if (matched == null) {
            return Optional.empty();
        }
        if (session.selectedChoices.size() < MAX_MICRO_CHOICES) session.selectedChoices.add(matched);
        session.lastStepTick = nowTick;
        session.playerParticipated = true;
        session.progressSteps++;
        session.lastActivityTick = nowTick;
        return Optional.of(matched);
    }

    public static Optional<SocialGameAdapter.GameMoveResult> submitGameMove(
            ServerLevel level,
            UUID sessionId,
            ServerPlayer actor,
            String moveNotation) {
        if (level == null || level.getServer() == null || sessionId == null || actor == null) {
            return Optional.empty();
        }
        MutableSession session = SESSIONS.get(sessionId);
        if (session == null || !"active".equals(session.state) || !session.participantIds.contains(actor.getUUID())) {
            return Optional.empty();
        }
        Optional<SocialGameAdapter> adapterOpt = SocialExtensionRegistry.instance().gameAdapter(session.activityId);
        long nowTick = WorldClock.gameTime(level.getServer());
        if (adapterOpt.isEmpty() || level != actor.serverLevel() || !isCurrent(actor, sessionId)
                || !permitsMove(session.toView(), actor.getUUID(), moveNotation)
                || !allowStepCadence(session, nowTick)) {
            return Optional.empty();
        }
        SocialGameAdapter.GameMoveResult result;
        try {
            result = java.util.Objects.requireNonNull(adapterOpt.get().submitMove(level, session.toView(), actor, moveNotation));
        } catch (RuntimeException failure) {
            McaConversations.LOGGER.error("Game adapter failed for {}", sessionId, failure);
            finish(level, sessionId, ActivityLifecycleState.FAILED);
            return Optional.empty();
        }
        if (result.accepted() && "resign".equals(moveNotation)) {
            finish(level, sessionId, ActivityLifecycleState.RESIGNED);
            return Optional.of(result);
        }
        if (!result.accepted()) {
            return Optional.of(result);
        }
        session.playerParticipated = true;
        session.progressSteps++;
        session.lastActivityTick = nowTick;
        session.lastStepTick = nowTick;
        findMicroChoice(session.activityId, moveNotation).ifPresent(session.selectedChoices::add);
        result.narration().ifPresent(line -> SharedActivityService.narrate(actor, line));
        if (result.finished() || session.progressSteps >= session.targetSteps) {
            result.winnerId().ifPresent(winner -> SharedActivityService.narrate(actor, Component.translatable(
                    "mcaconversations.activity.game." + (actor.getUUID().equals(winner) ? "won" : "lost"))));
            finish(level, sessionId, ActivityLifecycleState.COMPLETED);
        }
        return Optional.of(result);
    }

    /**
     * Completes or cancels a session. Refuses to fabricate shared-activity memories or warmth when
     * the player never genuinely participated to completion.
     */
    private static Optional<ActivitySessionView> finish(ServerLevel level, UUID sessionId, ActivityLifecycleState outcome) {
        if (level == null || sessionId == null || !outcome.isTerminal()) return Optional.empty();
        MutableSession session = SESSIONS.get(sessionId);
        if (session == null || !SESSIONS.remove(sessionId, session)) return Optional.empty();
        // Removing the exact session claims settlement before any reentrant adapter or event callbacks.
        try {
            if (outcome == ActivityLifecycleState.COMPLETED && (!earned(session.toView())
                    || !allPresent(level, session) || !settleInvitation(level, session))) {
                outcome = ActivityLifecycleState.FAILED;
            }
            terminal(session, outcome);
            if (outcome == ActivityLifecycleState.COMPLETED) reward(level, session);
        } catch (RuntimeException failure) {
            terminal(session, ActivityLifecycleState.FAILED);
            McaConversations.LOGGER.error("Activity settlement failed for {}", sessionId, failure);
        } finally {
            // Completion callbacks observe the settled outcome. A broken extension cannot
            // consume an invitation between its completion and the player's reward.
            boolean completed = session.lifecycleState == ActivityLifecycleState.COMPLETED;
            try {
                SocialExtensionRegistry.instance().activityAdapter(session.activityId).ifPresent(adapter ->
                        adapter.onComplete(level, session.toView(), completed));
            } catch (RuntimeException failure) {
                McaConversations.LOGGER.error("Activity completion callback failed for {}", sessionId, failure);
            } finally {
                SharedActivityService.onEnded(level.getServer(), session.toView(), completed);
            }
        }
        return Optional.of(session.toView());
    }

    private static void terminal(MutableSession session, ActivityLifecycleState outcome) {
        session.lifecycleState = outcome;
        session.state = outcome == ActivityLifecycleState.CANCELLED_CLEAN ? "cancelled" : outcome.stateKey();
    }

    static boolean earned(ActivitySessionView session) {
        return "active".equals(session.state()) && session.playerParticipated()
                && session.progressSteps() == session.targetSteps();
    }

    private static boolean settleInvitation(ServerLevel level, MutableSession session) {
        if (session.invitationId.isEmpty()) return true;
        UUID id = session.invitationId.get();
        var invitation = dev.otectus.mcaconversations.social.journal.SocialLifeSavedData.get(level.getServer())
                .invitation(id).orElse(null);
        return invitation != null && session.hostVillagerId.equals(invitation.issuerVillagerId())
                && invitation.participantIds().containsAll(session.participantIds)
                && InvitationManager.complete(level, id, session.participantIds.iterator().next());
    }

    private static void reward(ServerLevel level, MutableSession session) {
        MinecraftServer server = level.getServer();
        // Relationship and keepsake dates are world days; only the session's own start is a business day.
        long today = WorldClock.gameDay(server);
        long nowTick = WorldClock.gameTime(server);
        RelationshipSavedData relData = RelationshipSavedData.get(server);
        float microWarmth = 0.0F;
        for (ActivityMicroChoice choice : session.selectedChoices) {
            microWarmth += Math.max(0.0F, choice.warmthDelta()) * 0.5F;
        }
        microWarmth = Math.min(MAX_MICRO_CHOICE_WARMTH_BONUS, microWarmth);
        for (UUID participant : session.participantIds) {
            RelationshipRecord rel = relData.getOrCreate(session.hostVillagerId, participant);
            rel.add(RelationshipDimension.FAMILIARITY, 0.08F);
            rel.add(RelationshipDimension.AFFECTION, 0.06F + microWarmth);
            rel.add(RelationshipDimension.TRUST, 0.04F);
            recordOutcomeArtifactsPure(rel, session, Optional.empty(), today);
            rel.recordInteractionMetadata(
                    "activity:" + session.activityId.getPath(), today, nowTick, true);
            relData.markModified();

            SocialMemoryService.recordVerified(
                    level,
                    session.hostVillagerId,
                    Optional.of(participant),
                    session.location,
                    MemoryCategory.SHARED_ACTIVITY,
                    0.68F,
                    0.65F,
                    "shared_activity:" + session.activityId,
                    SOURCE,
                    session.activityId.getPath(),
                    InvitationManager.isRomanticActivityId(session.activityId),
                    Optional.of(session.activityId));
        }
        Map<String, String> payload = new java.util.LinkedHashMap<>(Map.of(
                "session_id", session.sessionId.toString(),
                "activity_id", session.activityId.toString(),
                "steps", Integer.toString(session.progressSteps)));
        // Completing the invitation emits COMMITMENT_FULFILLED; naming it here lets a listener that
        // follows both events count the evening once.
        session.invitationId.ifPresent(id -> payload.put("invitation_id", id.toString()));
        SocialEventBus.emit(
                SocialEventType.SHARED_ACTIVITY_COMPLETED,
                SOURCE,
                Optional.of(session.hostVillagerId),
                session.participantIds.stream().findFirst(),
                session.participantIds,
                Optional.empty(),
                today,
                nowTick,
                SocialEventVisibility.PARTICIPANTS_ONLY,
                Map.copyOf(payload));
    }

    /** Completes a session purely for tests/simulation, recording durable {@code RecipeNote}/{@code PlayHabitTag} artifacts. */
    public static Optional<List<ActivityOutcomeArtifact>> completePureForTest(
            RelationshipSavedData relData,
            UUID sessionId,
            Optional<String> partnerName,
            long businessDay,
            long nowTick) {
        MutableSession session = sessionId == null ? null : SESSIONS.remove(sessionId);
        if (session == null || !earned(session.toView())) {
            return Optional.empty();
        }
        session.state = "completed";
        session.lifecycleState = ActivityLifecycleState.COMPLETED;
        session.lastActivityTick = nowTick;
        if (relData != null) {
            float microWarmth = 0.0F;
            for (ActivityMicroChoice choice : session.selectedChoices) {
                microWarmth += Math.max(0.0F, choice.warmthDelta()) * 0.5F;
            }
            microWarmth = Math.min(MAX_MICRO_CHOICE_WARMTH_BONUS, microWarmth);
            for (UUID participant : session.participantIds) {
                RelationshipRecord rel = relData.getOrCreate(session.hostVillagerId, participant);
                rel.add(RelationshipDimension.FAMILIARITY, 0.08F);
                rel.add(RelationshipDimension.AFFECTION, 0.06F + microWarmth);
                rel.add(RelationshipDimension.TRUST, 0.04F);
                recordOutcomeArtifactsPure(rel, session, partnerName, businessDay);
                relData.markModified();
            }
        }
        return Optional.of(List.copyOf(session.producedArtifacts));
    }

    private static void recordOutcomeArtifactsPure(
            RelationshipRecord rel,
            MutableSession session,
            Optional<String> partnerName,
            long businessDay) {
        String path = session.activityId.getPath();
        String chosenTag = session.selectedChoices.isEmpty()
                ? path : session.selectedChoices.get(session.selectedChoices.size() - 1).choiceId();
        ActivityOutcomeArtifact artifact;
        if ("cooking".equals(path) || "share_meal".equals(path)) {
            String recipeId = "shared_" + path + "_" + chosenTag;
            rel.addRecipeNote(new RecipeNote(recipeId, "mcaconversations.activity.recipe_note." + path, partnerName, businessDay));
            artifact = new ActivityOutcomeArtifact("recipe_note", recipeId, businessDay, partnerName);
        } else if ("chess".equals(path) || "dice".equals(path)) {
            rel.recordPlayHabit(path, chosenTag, partnerName, businessDay);
            artifact = new ActivityOutcomeArtifact("play_habit", path + ":" + chosenTag, businessDay, partnerName);
        } else if ("fishing".equals(path)) {
            artifact = new ActivityOutcomeArtifact("shared_catch", chosenTag, businessDay, partnerName);
        } else if ("hunting_tracking".equals(path)) {
            artifact = new ActivityOutcomeArtifact("trail_note", chosenTag, businessDay, partnerName);
        } else if ("tavern_drinks".equals(path)) {
            artifact = new ActivityOutcomeArtifact("hearth_toast", chosenTag, businessDay, partnerName);
        } else {
            artifact = new ActivityOutcomeArtifact("shared_keepsake", chosenTag, businessDay, partnerName);
        }
        session.producedArtifacts.add(artifact);
    }

    /** Seven-state interruption handler (CONV-204): preserves progress on pause/disconnect with zero penalty. */
    public static Optional<ActivitySessionView> interruptSessionPure(
            UUID sessionId,
            ActivityLifecycleState reason,
            long nowTick) {
        MutableSession session = sessionId == null ? null : SESSIONS.get(sessionId);
        if (session == null || reason == null || session.lifecycleState.isTerminal()) {
            return Optional.empty();
        }
        if (reason == ActivityLifecycleState.COMPLETED || reason == ActivityLifecycleState.ACTIVE) return Optional.empty();
        if (reason.isTerminal()) {
            if (!SESSIONS.remove(sessionId, session)) return Optional.empty();
            terminal(session, reason);
            return Optional.of(session.toView());
        }
        session.lifecycleState = reason;
        session.state = reason.stateKey();
        session.pausedSinceTick = nowTick;
        session.lastActivityTick = nowTick;
        return Optional.of(session.toView());
    }

    /** Resumes a paused/interrupted activity cleanly without losing accumulated progress. */
    public static Optional<ActivitySessionView> resumeSessionPure(UUID sessionId, long nowTick) {
        MutableSession session = sessionId == null ? null : SESSIONS.get(sessionId);
        if (session == null || !session.lifecycleState.isPausedOrInterrupted()) {
            return Optional.empty();
        }
        session.lifecycleState = ActivityLifecycleState.ACTIVE;
        session.state = "active";
        session.pausedSinceTick = -1L;
        session.pathBlockedTicks = 0L;
        session.lastActivityTick = nowTick;
        return Optional.of(session.toView());
    }

    /** Pathing-block watchdog: transitions to {@link ActivityLifecycleState#INTERRUPTED_PATHING_BLOCKED} after 200 blocked ticks. */
    public static Optional<ActivityLifecycleState> recordPathingTickPure(
            UUID sessionId, boolean blocked, long deltaTicks, long nowTick) {
        MutableSession session = sessionId == null ? null : SESSIONS.get(sessionId);
        if (session == null || session.lifecycleState != ActivityLifecycleState.ACTIVE) {
            return Optional.empty();
        }
        if (!blocked) {
            session.pathBlockedTicks = 0L;
            return Optional.of(ActivityLifecycleState.ACTIVE);
        }
        session.pathBlockedTicks += Math.max(1L, deltaTicks);
        if (session.pathBlockedTicks >= PATHING_BLOCK_TICKS) {
            interruptSessionPure(sessionId, ActivityLifecycleState.INTERRUPTED_PATHING_BLOCKED, nowTick);
            return Optional.of(ActivityLifecycleState.INTERRUPTED_PATHING_BLOCKED);
        }
        return Optional.of(ActivityLifecycleState.ACTIVE);
    }

    public static Optional<ActivityLifecycleState> getLifecycleState(UUID sessionId) {
        MutableSession session = sessionId == null ? null : SESSIONS.get(sessionId);
        return session == null ? Optional.empty() : Optional.of(session.lifecycleState);
    }

    public static boolean cancelSession(MinecraftServer server, UUID sessionId, UUID requesterId) {
        if (server == null || sessionId == null || requesterId == null) return false;
        ServerPlayer actor = server.getPlayerList().getPlayer(requesterId);
        return actor != null && isCurrent(actor, sessionId)
                && finish(actor.serverLevel(), sessionId, ActivityLifecycleState.CANCELLED_CLEAN).isPresent();
    }

    private static void stop(MinecraftServer server, UUID id) {
        MutableSession session = SESSIONS.get(id);
        if (session == null) return;
        ServerLevel level = session.dimension == null ? null : server.getLevel(session.dimension);
        finish(level == null ? server.overworld() : level, id, ActivityLifecycleState.CANCELLED_CLEAN);
    }

    public static Optional<ActivitySessionView> getSession(UUID sessionId) {
        MutableSession session = sessionId == null ? null : SESSIONS.get(sessionId);
        return session == null ? Optional.empty() : Optional.of(session.toView());
    }

    public static boolean isInActiveSession(UUID actorId) {
        if (actorId == null) {
            return false;
        }
        for (MutableSession s : SESSIONS.values()) {
            if ("active".equals(s.state) && (actorId.equals(s.hostVillagerId) || s.participantIds.contains(actorId))) {
                return true;
            }
        }
        return false;
    }

    public static Optional<ActivitySessionView> activeSessionForPlayer(UUID playerId) {
        if (playerId == null) {
            return Optional.empty();
        }
        for (MutableSession s : SESSIONS.values()) {
            if ("active".equals(s.state) && s.participantIds.contains(playerId)) {
                return Optional.of(s.toView());
            }
        }
        return Optional.empty();
    }

    public static int tickSessions(MinecraftServer server) {
        if (server == null || server.overworld() == null || SESSIONS.isEmpty()) {
            return 0;
        }
        long nowTick = WorldClock.gameTime(server);
        List<UUID> expired = new ArrayList<>();
        for (MutableSession s : SESSIONS.values()) {
            if (nowTick - s.lastActivityTick > SESSION_IDLE_TIMEOUT_TICKS
                    || s.dimension == null || !allPresent(server.getLevel(s.dimension), s)) {
                expired.add(s.sessionId);
            }
        }
        for (UUID id : expired) {
            stop(server, id);
        }
        return expired.size();
    }

    /**
     * Resolves any still-open active sessions across a sleep day-boundary jump in a single pass
     * without erasing progress or double-penalizing participants.
     */
    public static int onSleepDayBoundaryCrossed(MinecraftServer server, long crossedBusinessDay) {
        if (server == null || server.overworld() == null || SESSIONS.isEmpty()) {
            return 0;
        }
        List<UUID> staleCrossDay = new ArrayList<>();
        for (MutableSession s : SESSIONS.values()) {
            if ("active".equals(s.state) && crossedBusinessDay > s.startedGameDay) {
                staleCrossDay.add(s.sessionId);
            }
        }
        for (UUID id : staleCrossDay) {
            stop(server, id);
        }
        return staleCrossDay.size();
    }

    public static void onVillagerRemoved(UUID villagerId) {
        onVillagerRemoved(null, villagerId);
    }

    public static void onVillagerRemoved(ServerLevel level, UUID villagerId) {
        if (villagerId == null) {
            return;
        }
        cancelMatching(level, s -> villagerId.equals(s.hostVillagerId));
    }

    public static void onPlayerLogout(UUID playerId) {
        onPlayerLogout(null, playerId);
    }

    public static void onPlayerLogout(ServerLevel level, UUID playerId) {
        if (playerId != null) cancelMatching(level, s -> s.participantIds.contains(playerId));
    }

    private static void cancelMatching(ServerLevel level, java.util.function.Predicate<MutableSession> matches) {
        for (var session : List.copyOf(SESSIONS.values())) {
            if (!matches.test(session)) continue;
            if (level != null) stop(level.getServer(), session.sessionId);
            else if (session.dimension == null) SESSIONS.remove(session.sessionId, session);
        }
    }

    public static void shutdown(MinecraftServer server) {
        for (UUID id : List.copyOf(SESSIONS.keySet())) stop(server, id);
        reset();
    }

    public static void reset() {
        SESSIONS.clear();
        BUILTINS_REGISTERED.set(false);
    }

    public enum BuiltInActivityKind {
        SIT_TOGETHER("sit_together", 2, false),
        SHARE_MEAL("share_meal", 2, false),
        SHORT_WALK("short_walk", 3, false),
        CAMPFIRE_CHAT("campfire_chat", 2, false),
        VISIT_GATHERING_PLACE("visit_gathering_place", 2, false),
        WATCH_SUN("watch_sun", 2, false),
        EXCHANGE_STORIES("exchange_stories", 3, false),
        INFORMAL_CELEBRATION("informal_celebration", 3, false),
        FISHING("fishing", 3, true),
        HUNTING_TRACKING("hunting_tracking", 3, true),
        COOKING("cooking", 2, false),
        TAVERN_DRINKS("tavern_drinks", 2, false);

        final String key;
        final int steps;
        final boolean requiresLocation;

        BuiltInActivityKind(String key, int steps, boolean requiresLocation) {
            this.key = key;
            this.steps = steps;
            this.requiresLocation = requiresLocation;
        }
    }

    private static final class BuiltInSimpleActivityAdapter implements SocialActivityAdapter {
        private final ResourceLocation id;
        private final ActivitySpec spec;

        BuiltInSimpleActivityAdapter(ResourceLocation id, BuiltInActivityKind kind) {
            this.id = id;
            this.spec = new ActivitySpec(
                    id,
                    Component.translatable("mcaconversations.activity." + kind.key),
                    1,
                    4,
                    kind.steps,
                    kind.requiresLocation);
        }

        @Override
        public ResourceLocation activityId() {
            return id;
        }

        @Override
        public ActivitySpec spec() {
            return spec;
        }
    }

    private static final class ChessGameAdapter implements SocialGameAdapter {
        private final ResourceLocation id;
        private final ActivitySpec spec;

        ChessGameAdapter(ResourceLocation id) {
            this.id = id;
            this.spec = new ActivitySpec(id, Component.translatable("mcaconversations.activity.chess"), 1, 2, 3, false);
        }

        @Override
        public ResourceLocation activityId() {
            return id;
        }

        @Override
        public ActivitySpec spec() {
            return spec;
        }

        @Override
        public GameMoveResult submitMove(ServerLevel level, ActivitySessionView session, ServerPlayer player, String moveNotation) {
            if (player == null || !permitsMove(session, player.getUUID(), moveNotation))
                return new GameMoveResult(false, false, Optional.empty(), Optional.empty());
            boolean resigned = "resign".equals(moveNotation);
            Optional<ActivityMicroChoice> move = findMicroChoice(id, moveNotation);
            if (move.isEmpty() && !resigned) {
                return new GameMoveResult(false, false, Optional.empty(),
                        Optional.of(Component.translatable("mcaconversations.activity.chess.invalid_move")));
            }
            boolean finished = resigned || (session.progressSteps() + 1) >= session.targetSteps();
            // Decided once per game, so repeating a move cannot reroll it.
            boolean playerWins = !resigned && new Random(session.sessionId().getLeastSignificantBits()).nextBoolean();
            return new GameMoveResult(
                    true,
                    finished,
                    finished ? Optional.of(playerWins ? player.getUUID() : session.hostVillagerId()) : Optional.empty(),
                    move.map(m -> Component.translatable(
                            "mcaconversations.activity.chess.move", Component.translatable(m.labelKey()))));
        }
    }

    private static final class DiceGameAdapter implements SocialGameAdapter {
        private final ResourceLocation id;
        private final ActivitySpec spec;

        DiceGameAdapter(ResourceLocation id) {
            this.id = id;
            this.spec = new ActivitySpec(id, Component.translatable("mcaconversations.activity.dice"), 1, 4, 2, false);
        }

        @Override
        public ResourceLocation activityId() {
            return id;
        }

        @Override
        public ActivitySpec spec() {
            return spec;
        }

        @Override
        public GameMoveResult submitMove(ServerLevel level, ActivitySessionView session, ServerPlayer player, String moveNotation) {
            if (player == null || !permitsMove(session, player.getUUID(), moveNotation))
                return new GameMoveResult(false, false, Optional.empty(), Optional.empty());
            long seed = session.sessionId().getMostSignificantBits() ^ session.progressSteps() ^ player.getUUID().getLeastSignificantBits();
            Random rng = new Random(seed);
            int playerRoll = rng.nextInt(6) + 1;
            int villagerRoll = rng.nextInt(6) + 1;
            boolean finished = (session.progressSteps() + 1) >= session.targetSteps();
            Optional<UUID> winner = Optional.empty();
            if (finished) {
                winner = playerRoll >= villagerRoll ? Optional.of(player.getUUID()) : Optional.of(session.hostVillagerId());
            }
            return new GameMoveResult(
                    true,
                    finished,
                    winner,
                    Optional.of(Component.translatable("mcaconversations.activity.dice.roll", playerRoll, villagerRoll)));
        }
    }
}
