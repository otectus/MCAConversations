package dev.otectus.mcaconversations.social.activity;

import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.api.v1.model.ActivitySessionView;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.api.v1.spi.SocialActivityAdapter;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.api.v1.spi.SocialGameAdapter;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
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

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Orchestrates shared social activities and structured turn-based social games ({@code chess},
 * {@code dice}). Strictly enforces real participation before creating shared-activity memories or
 * relationship rewards.
 */
public final class SocialActivityOrchestrator {

    public static final int MAX_ACTIVE_SESSIONS = 128;
    public static final long SESSION_IDLE_TIMEOUT_TICKS = 6_000L;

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
        final long startedGameDay;
        final int targetSteps;
        String state;
        int progressSteps;
        boolean playerParticipated;
        long lastActivityTick;
        int gameRound;
        String lastGameSummary = "";

        MutableSession(
                UUID sessionId,
                ResourceLocation activityId,
                UUID hostVillagerId,
                Set<UUID> participantIds,
                Optional<BlockPos> location,
                long startedGameDay,
                int targetSteps,
                long nowTick) {
            this.sessionId = sessionId;
            this.activityId = activityId;
            this.hostVillagerId = hostVillagerId;
            this.participantIds = Set.copyOf(participantIds);
            this.location = location == null ? Optional.empty() : location;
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
        if (level == null || level.getServer() == null || activityId == null || hostVillagerId == null) {
            return Optional.empty();
        }
        registerBuiltInAdapters();
        Optional<SocialActivityAdapter> adapterOpt = SocialExtensionRegistry.instance().activityAdapter(activityId);
        if (adapterOpt.isEmpty()) {
            return Optional.empty();
        }
        SocialActivityAdapter adapter = adapterOpt.get();
        SocialActivityAdapter.ActivitySpec spec = adapter.spec();
        Set<UUID> participants = participantIds == null ? Set.of() : Set.copyOf(participantIds);
        if (participants.size() < spec.minParticipants() || participants.size() > spec.maxParticipants()) {
            return Optional.empty();
        }
        if (spec.requiresLocation() && (location == null || location.isEmpty())) {
            return Optional.empty();
        }
        if (!adapter.canStart(level, hostVillagerId, participants, location == null ? Optional.empty() : location)) {
            return Optional.empty();
        }
        if (SESSIONS.size() >= MAX_ACTIVE_SESSIONS) {
            Iterator<UUID> it = SESSIONS.keySet().iterator();
            if (it.hasNext()) {
                SESSIONS.remove(it.next());
            }
        }
        long today = WorldClock.gameDay(level.getServer());
        long nowTick = WorldClock.gameTime(level.getServer());
        MutableSession session = new MutableSession(
                UUID.randomUUID(),
                activityId,
                hostVillagerId,
                participants,
                location,
                today,
                spec.defaultTargetSteps(),
                nowTick);
        SESSIONS.put(session.sessionId, session);
        return Optional.of(session.toView());
    }

    public static Optional<ActivitySessionView> advanceStep(
            ServerLevel level,
            UUID sessionId,
            ServerPlayer actor) {
        if (level == null || level.getServer() == null || sessionId == null || actor == null) {
            return Optional.empty();
        }
        MutableSession session = SESSIONS.get(sessionId);
        if (session == null || !"active".equals(session.state) || !session.participantIds.contains(actor.getUUID())) {
            return Optional.empty();
        }
        Optional<SocialActivityAdapter> adapterOpt = SocialExtensionRegistry.instance().activityAdapter(session.activityId);
        if (adapterOpt.isEmpty() || !adapterOpt.get().onStep(level, session.toView(), actor)) {
            return Optional.empty();
        }
        session.playerParticipated = true;
        session.progressSteps++;
        session.lastActivityTick = WorldClock.gameTime(level.getServer());
        if (session.progressSteps >= session.targetSteps) {
            return finish(level, sessionId, true);
        }
        return Optional.of(session.toView());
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
        if (adapterOpt.isEmpty()) {
            return Optional.empty();
        }
        SocialGameAdapter.GameMoveResult result = adapterOpt.get().submitMove(level, session.toView(), actor, moveNotation);
        if (!result.accepted()) {
            return Optional.of(result);
        }
        session.playerParticipated = true;
        session.progressSteps++;
        session.gameRound++;
        session.lastActivityTick = WorldClock.gameTime(level.getServer());
        if (result.finished() || session.progressSteps >= session.targetSteps) {
            finish(level, sessionId, true);
        }
        return Optional.of(result);
    }

    /**
     * Completes or cancels a session. Refuses to fabricate shared-activity memories or warmth when
     * the player never genuinely participated to completion.
     */
    public static Optional<ActivitySessionView> finish(
            ServerLevel level,
            UUID sessionId,
            boolean completedNormally) {
        if (level == null || level.getServer() == null || sessionId == null) {
            return Optional.empty();
        }
        MutableSession session = SESSIONS.remove(sessionId);
        if (session == null) {
            return Optional.empty();
        }
        boolean genuineCompletion = completedNormally
                && session.playerParticipated
                && session.progressSteps >= session.targetSteps;
        session.state = genuineCompletion ? "completed" : "cancelled";

        ActivitySessionView finalView = session.toView();
        SocialExtensionRegistry.instance().activityAdapter(session.activityId)
                .ifPresent(adapter -> {
                    try {
                        adapter.onComplete(level, finalView, genuineCompletion);
                    } catch (Throwable ignored) {
                    }
                });

        if (genuineCompletion) {
            MinecraftServer server = level.getServer();
            long today = WorldClock.gameDay(server);
            long nowTick = WorldClock.gameTime(server);
            RelationshipSavedData relData = RelationshipSavedData.get(server);
            for (UUID participant : session.participantIds) {
                RelationshipRecord rel = relData.getOrCreate(session.hostVillagerId, participant);
                rel.add(RelationshipDimension.FAMILIARITY, 0.08F);
                rel.add(RelationshipDimension.AFFECTION, 0.06F);
                rel.add(RelationshipDimension.TRUST, 0.04F);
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
                        false,
                        Optional.of(session.activityId));
            }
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
                    Map.of("session_id", session.sessionId.toString(),
                            "activity_id", session.activityId.toString(),
                            "steps", Integer.toString(session.progressSteps)));
        }
        return Optional.of(finalView);
    }

    public static boolean cancelSession(MinecraftServer server, UUID sessionId, UUID requesterId) {
        MutableSession session = SESSIONS.get(sessionId);
        if (session == null || (requesterId != null && !session.participantIds.contains(requesterId))) {
            return false;
        }
        if (server != null && server.overworld() != null) {
            finish(server.overworld(), sessionId, false);
        } else {
            SESSIONS.remove(sessionId);
        }
        return true;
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
            if (nowTick - s.lastActivityTick > SESSION_IDLE_TIMEOUT_TICKS) {
                expired.add(s.sessionId);
            }
        }
        for (UUID id : expired) {
            finish(server.overworld(), id, false);
        }
        return expired.size();
    }

    public static void onVillagerRemoved(UUID villagerId) {
        if (villagerId == null) {
            return;
        }
        SESSIONS.entrySet().removeIf(e -> villagerId.equals(e.getValue().hostVillagerId));
    }

    public static void onPlayerLogout(UUID playerId) {
        if (playerId == null) {
            return;
        }
        SESSIONS.entrySet().removeIf(e -> e.getValue().participantIds.contains(playerId));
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
        INFORMAL_CELEBRATION("informal_celebration", 3, false);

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
            if (moveNotation == null || moveNotation.isBlank()) {
                return new GameMoveResult(false, false, Optional.empty(),
                        Optional.of(Component.translatable("mcaconversations.activity.chess.invalid_move")));
            }
            boolean finished = (session.progressSteps() + 1) >= session.targetSteps()
                    || "resign".equalsIgnoreCase(moveNotation.trim());
            Optional<UUID> winner = finished && !"resign".equalsIgnoreCase(moveNotation.trim())
                    ? Optional.of(player.getUUID())
                    : Optional.of(session.hostVillagerId());
            return new GameMoveResult(
                    true,
                    finished,
                    finished ? winner : Optional.empty(),
                    Optional.of(Component.translatable("mcaconversations.activity.chess.move", moveNotation.trim())));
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
