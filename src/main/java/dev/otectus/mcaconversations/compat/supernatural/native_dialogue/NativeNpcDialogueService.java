package dev.otectus.mcaconversations.compat.supernatural.native_dialogue;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.supernatural.SupernaturalIdentityResolver;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import dev.otectus.mcaconversations.network.NativeNpcDialogueCloseS2C;
import dev.otectus.mcaconversations.network.NativeNpcDialogueOpenS2C;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import dev.otectus.mcaconversations.conversation.ContentReloadCoordinator;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Authoritative server-side manager for scoped native Vampirism and Werewolves NPC dialogue.
 *
 * <p>Enforces viewer-independent identity/eligibility revalidation on open, selection, and tick;
 * prevents double-execution or forged choices via monotonic session revisions; and immediately
 * closes active sessions if an NPC transforms, becomes hostile, dies, or leaves reach/dimension.
 */
public final class NativeNpcDialogueService {

    public static final double MAX_INTERACT_DIST_SQR = 64.0D;
    public static final String BACK_CHOICE_ID = "__back__";
    private static final long REFUSAL_COOLDOWN_TICKS = 40L;
    private static final long CHAT_COOLDOWN_TICKS = 60L;

    public record ActiveSession(
            UUID sessionId,
            UUID playerUuid,
            UUID entityUuid,
            int entityId,
            ResourceKey<Level> dimension,
            String npcType,
            String roleBadgeKey,
            String speakerName,
            String nodeId,
            int revision,
            Set<String> offeredChoiceIds,
            boolean hasBack,
            long openedGameTime,
            long generation) {
        public ActiveSession(UUID sessionId, UUID playerUuid, UUID entityUuid, int entityId, ResourceKey<Level> dimension,
                             String npcType, String roleBadgeKey, String speakerName, String nodeId, int revision,
                             Set<String> offeredChoiceIds, boolean hasBack, long openedGameTime) {
            this(sessionId, playerUuid, entityUuid, entityId, dimension, npcType, roleBadgeKey, speakerName, nodeId,
                    revision, offeredChoiceIds, hasBack, openedGameTime,
                    dev.otectus.mcaconversations.conversation.ContentGeneration.current());
        }

        boolean currentGeneration() {
            return generation == ContentReloadCoordinator.committed().generation();
        }
    }

    public enum SelectStatus {
        ACCEPTED_NEXT_NODE,
        ACCEPTED_CLOSED,
        CLOSED_BY_CLIENT,
        REJECTED_NO_SESSION,
        REJECTED_STALE_REVISION,
        REJECTED_FORGED_CHOICE,
        REJECTED_ON_COOLDOWN,
        REJECTED_INELIGIBLE
    }

    public record SelectOutcome(
            SelectStatus status,
            @Nullable ActiveSession updatedSession,
            @Nullable String replyKey,
            @Nullable String closeReasonKey) {
    }

    private static final Map<UUID, ActiveSession> SESSIONS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_REFUSAL_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_CHAT_TICK = new ConcurrentHashMap<>();
    private static int tickCounter;

    private NativeNpcDialogueService() {
    }

    public static void resetForTest() {
        SESSIONS.clear();
        LAST_REFUSAL_TICK.clear();
        LAST_CHAT_TICK.clear();
        tickCounter = 0;
        dev.otectus.mcaconversations.social.dialogue.SocialDialogueRunner.resetForTest();
    }

    public static Optional<ActiveSession> peekSession(@Nullable UUID playerUuid) {
        return playerUuid == null ? Optional.empty() : Optional.ofNullable(SESSIONS.get(playerUuid));
    }

    /**
     * Attempts to open scoped native dialogue when the player right-clicks an eligible non-MCA
     * supernatural NPC whose native {@code interact} returned {@code PASS}.
     */
    public static boolean tryOpen(ServerPlayer player, Mob mob) {
        if (player == null || mob == null || player.hasDisconnected() || !player.isAlive()) {
            return false;
        }
        if (player.distanceToSqr(mob) > MAX_INTERACT_DIST_SQR) {
            return false;
        }
        SupernaturalIdentityResolver.Resolution res = SupernaturalIdentityResolver.resolve(mob, player);
        if (!res.canOpenNativeDialogue()) {
            maybeNotifyIneligible(player, mob, res);
            return false;
        }
        Optional<String> npcTypeOpt = NativeNpcDialoguePack.npcTypeForKind(res.kind());
        if (npcTypeOpt.isEmpty()) {
            return false;
        }
        String npcType = npcTypeOpt.get();
        Optional<NativeNpcDialoguePack> packOpt = NativeNpcDialogueRegistry.get(npcType);
        if (packOpt.isEmpty()) {
            return false;
        }
        NativeNpcDialoguePack pack = packOpt.get();
        MinecraftServer server = player.getServer();
        long gameTime = server == null ? mob.level().getGameTime() : server.overworld().getGameTime();
        NativeNpcMemorySavedData memoryStore = server != null ? NativeNpcMemorySavedData.get(server) : null;
        NativeNpcMemorySavedData.PairMemory memory = memoryStore == null
                ? null : memoryStore.peek(mob.getUUID(), player.getUUID());

        ActiveSession prev = SESSIONS.remove(player.getUUID());
        if (prev != null) {
            ConversationsNetwork.sendNativeDialogueClose(player, new NativeNpcDialogueCloseS2C(
                    prev.sessionId(), "", "", prev.speakerName()));
        }

        BuiltNode built = buildNode(pack, "root", res, memory, gameTime);
        if (built == null) {
            return false;
        }
        ActiveSession session = new ActiveSession(
                UUID.randomUUID(),
                player.getUUID(),
                mob.getUUID(),
                mob.getId(),
                mob.level().dimension(),
                npcType,
                pack.roleBadgeKey(),
                mob.getName().getString(),
                "root",
                1,
                built.offeredIds(),
                built.hasBack(),
                gameTime);
        SESSIONS.put(player.getUUID(), session);
        ConversationsNetwork.sendNativeDialogueOpen(player, new NativeNpcDialogueOpenS2C(
                session.sessionId(),
                session.entityId(),
                session.entityUuid(),
                session.speakerName(),
                session.roleBadgeKey(),
                session.nodeId(),
                session.revision(),
                built.promptKey(),
                "",
                built.hasBack(),
                built.views()));
        return true;
    }

    public static void handleSelect(
            ServerPlayer player,
            UUID sessionId,
            int revision,
            String choiceId,
            boolean closeOnly) {
        if (player == null || sessionId == null) {
            return;
        }
        if (dev.otectus.mcaconversations.social.dialogue.SocialDialogueRunner
                .handleSelect(player, sessionId, revision, choiceId, closeOnly)) {
            return;
        }
        ActiveSession session = SESSIONS.get(player.getUUID());
        if (session == null || !session.sessionId().equals(sessionId)) {
            return;
        }
        if (!session.currentGeneration()) {
            invalidateAndNotify(player, session, "gui.mcaconversations.native_dialogue.closed.invalid");
            return;
        }
        if (revision != session.revision()) return;
        if (closeOnly) {
            SESSIONS.remove(player.getUUID(), session);
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        ServerLevel level = player.serverLevel();
        if (!level.dimension().equals(session.dimension())) {
            invalidateAndNotify(player, session, "gui.mcaconversations.native_dialogue.closed.invalid");
            return;
        }
        Entity entity = level.getEntity(session.entityUuid());
        if (entity == null || !entity.isAlive() || entity.isRemoved()
                || player.distanceToSqr(entity) > MAX_INTERACT_DIST_SQR) {
            invalidateAndNotify(player, session, "gui.mcaconversations.native_dialogue.closed.invalid");
            return;
        }
        SupernaturalIdentityResolver.Resolution res = SupernaturalIdentityResolver.resolve(entity, player);
        if (!res.canOpenNativeDialogue()) {
            String reasonKey = !res.werewolves().speakerCanTalk()
                    ? "gui.mcaconversations.native_dialogue.closed.transformed"
                    : "gui.mcaconversations.native_dialogue.closed.hostile";
            invalidateAndNotify(player, session, reasonKey);
            return;
        }
        Optional<NativeNpcDialoguePack> packOpt = NativeNpcDialogueRegistry.get(session.npcType());
        if (packOpt.isEmpty()) {
            invalidateAndNotify(player, session, "gui.mcaconversations.native_dialogue.closed.invalid");
            return;
        }
        long gameTime = server.overworld().getGameTime();
        NativeNpcMemorySavedData memoryStore = NativeNpcMemorySavedData.get(server);
        SelectOutcome outcome = applySelectionPure(
                SESSIONS,
                session,
                revision,
                choiceId,
                packOpt.get(),
                res,
                memoryStore,
                gameTime);
        dispatchOutcome(player, session, outcome, packOpt.get(), res, memoryStore, gameTime);
    }

    /**
     * Pure, race-safe selection state transition verified both in runtime and unit tests.
     *
     * <p>Replaces the active session's revision BEFORE mutating memory/cooldowns so double-clicks,
     * duplicate packets, or forged IDs cannot apply an outcome twice.
     */
    public static SelectOutcome applySelectionPure(
            Map<UUID, ActiveSession> sessionMap,
            @Nullable ActiveSession current,
            int revision,
            @Nullable String rawChoiceId,
            NativeNpcDialoguePack pack,
            SupernaturalIdentityResolver.Resolution res,
            NativeNpcMemorySavedData memoryStore,
            long gameTime) {
        if (current == null) {
            return new SelectOutcome(SelectStatus.REJECTED_NO_SESSION, null, null, null);
        }
        if (!current.currentGeneration() || current.revision() != revision) {
            return new SelectOutcome(SelectStatus.REJECTED_STALE_REVISION, null, null, null);
        }
        if (!res.canOpenNativeDialogue()) {
            sessionMap.remove(current.playerUuid(), current);
            return new SelectOutcome(
                    SelectStatus.REJECTED_INELIGIBLE, null, null,
                    "gui.mcaconversations.native_dialogue.closed.hostile");
        }
        String choiceId = rawChoiceId == null ? "" : rawChoiceId;
        if (BACK_CHOICE_ID.equals(choiceId)) {
            if (!current.hasBack()) {
                return new SelectOutcome(SelectStatus.REJECTED_FORGED_CHOICE, null, null, null);
            }
            NativeNpcMemorySavedData.PairMemory memory = memoryStore == null
                    ? null : memoryStore.peek(current.entityUuid(), current.playerUuid());
            BuiltNode built = buildNode(pack, "root", res, memory, gameTime);
            if (built == null) {
                sessionMap.remove(current.playerUuid(), current);
                return new SelectOutcome(SelectStatus.ACCEPTED_CLOSED, null, null, "");
            }
            ActiveSession next = new ActiveSession(
                    current.sessionId(),
                    current.playerUuid(),
                    current.entityUuid(),
                    current.entityId(),
                    current.dimension(),
                    current.npcType(),
                    current.roleBadgeKey(),
                    current.speakerName(),
                    "root",
                    current.revision() + 1,
                    built.offeredIds(),
                    built.hasBack(),
                    current.openedGameTime(), current.generation());
            if (!sessionMap.replace(current.playerUuid(), current, next)) {
                return new SelectOutcome(SelectStatus.REJECTED_STALE_REVISION, null, null, null);
            }
            return new SelectOutcome(SelectStatus.ACCEPTED_NEXT_NODE, next, "", null);
        }

        if (!current.offeredChoiceIds().contains(choiceId)) {
            return new SelectOutcome(SelectStatus.REJECTED_FORGED_CHOICE, null, null, null);
        }
        NativeNpcDialoguePack.Node node = pack.nodes().get(current.nodeId());
        if (node == null) {
            sessionMap.remove(current.playerUuid(), current);
            return new SelectOutcome(SelectStatus.REJECTED_INELIGIBLE, null, null,
                    "gui.mcaconversations.native_dialogue.closed.invalid");
        }
        NativeNpcDialoguePack.Choice selected = null;
        for (NativeNpcDialoguePack.Choice c : node.choices()) {
            if (c.id().equals(choiceId)) {
                selected = c;
                break;
            }
        }
        if (selected == null) {
            return new SelectOutcome(SelectStatus.REJECTED_FORGED_CHOICE, null, null, null);
        }
        NativeNpcMemorySavedData.PairMemory memory = memoryStore == null
                ? null : memoryStore.peek(current.entityUuid(), current.playerUuid());
        if (!selected.conditions().matches(res.vampirism(), res.werewolves(), memory)) {
            return new SelectOutcome(SelectStatus.REJECTED_INELIGIBLE, null, null, null);
        }
        if (memory != null && memory.isOnCooldown(selected.id(), gameTime)) {
            return new SelectOutcome(SelectStatus.REJECTED_ON_COOLDOWN, null, null, null);
        }

        // Claim the revision token BEFORE mutating memory/cooldown so duplicate clicks never execute twice.
        String targetNode = (selected.nextNode() != null && !selected.nextNode().isBlank()
                && pack.nodes().containsKey(selected.nextNode()))
                        ? selected.nextNode()
                        : current.nodeId();
        boolean closes = selected.closeOnSelect() || targetNode.isBlank();

        ActiveSession provisional = null;
        if (closes) {
            if (!sessionMap.remove(current.playerUuid(), current)) {
                return new SelectOutcome(SelectStatus.REJECTED_STALE_REVISION, null, null, null);
            }
        } else {
            provisional = new ActiveSession(
                    current.sessionId(),
                    current.playerUuid(),
                    current.entityUuid(),
                    current.entityId(),
                    current.dimension(),
                    current.npcType(),
                    current.roleBadgeKey(),
                    current.speakerName(),
                    targetNode,
                    current.revision() + 1,
                    Set.of(),
                    !"root".equals(targetNode),
                    current.openedGameTime(), current.generation());
            if (!sessionMap.replace(current.playerUuid(), current, provisional)) {
                return new SelectOutcome(SelectStatus.REJECTED_STALE_REVISION, null, null, null);
            }
        }

        String replyKey = selected.resolveReplyKey(res.vampirism(), res.werewolves(), memory);
        if (memoryStore != null) {
            memoryStore.record(
                    current.entityUuid(),
                    current.playerUuid(),
                    selected.memoryKey(),
                    selected.id(),
                    selected.cooldownTicks(),
                    gameTime);
        }

        if (closes) {
            return new SelectOutcome(SelectStatus.ACCEPTED_CLOSED, null, replyKey, "");
        }

        NativeNpcMemorySavedData.PairMemory refreshedMemory = memoryStore == null
                ? null : memoryStore.peek(current.entityUuid(), current.playerUuid());
        BuiltNode nextBuilt = buildNode(pack, targetNode, res, refreshedMemory, gameTime);
        if (nextBuilt == null) {
            sessionMap.remove(current.playerUuid(), provisional);
            return new SelectOutcome(SelectStatus.ACCEPTED_CLOSED, null, replyKey, "");
        }
        ActiveSession finalSession = new ActiveSession(
                current.sessionId(),
                current.playerUuid(),
                current.entityUuid(),
                current.entityId(),
                current.dimension(),
                current.npcType(),
                current.roleBadgeKey(),
                current.speakerName(),
                targetNode,
                current.revision() + 1,
                nextBuilt.offeredIds(),
                nextBuilt.hasBack(),
                current.openedGameTime(), current.generation());
        if (!sessionMap.replace(current.playerUuid(), provisional, finalSession))
            return new SelectOutcome(SelectStatus.REJECTED_STALE_REVISION, null, null, null);
        return new SelectOutcome(SelectStatus.ACCEPTED_NEXT_NODE, finalSession, replyKey, null);
    }

    private static void dispatchOutcome(
            ServerPlayer player,
            ActiveSession prev,
            SelectOutcome outcome,
            NativeNpcDialoguePack pack,
            SupernaturalIdentityResolver.Resolution res,
            NativeNpcMemorySavedData memoryStore,
            long gameTime) {
        switch (outcome.status()) {
            case ACCEPTED_NEXT_NODE -> {
                ActiveSession next = outcome.updatedSession();
                if (next == null) {
                    return;
                }
                NativeNpcMemorySavedData.PairMemory mem = memoryStore == null
                        ? null : memoryStore.peek(next.entityUuid(), next.playerUuid());
                BuiltNode built = buildNode(pack, next.nodeId(), res, mem, gameTime);
                if (built == null) {
                    invalidateAndNotify(player, next, "");
                    return;
                }
                ConversationsNetwork.sendNativeDialogueOpen(player, new NativeNpcDialogueOpenS2C(
                        next.sessionId(),
                        next.entityId(),
                        next.entityUuid(),
                        next.speakerName(),
                        next.roleBadgeKey(),
                        next.nodeId(),
                        next.revision(),
                        built.promptKey(),
                        outcome.replyKey() == null ? "" : outcome.replyKey(),
                        built.hasBack(),
                        built.views()));
            }
            case ACCEPTED_CLOSED -> {
                String finalReply = outcome.replyKey() == null ? "" : outcome.replyKey();
                if (!finalReply.isBlank()) {
                    player.sendSystemMessage(Component.literal("<" + prev.speakerName() + "> ")
                            .append(Component.translatable(finalReply)));
                }
                ConversationsNetwork.sendNativeDialogueClose(player, new NativeNpcDialogueCloseS2C(
                        prev.sessionId(),
                        "",
                        finalReply,
                        prev.speakerName()));
            }
            case REJECTED_INELIGIBLE ->
                    invalidateAndNotify(player, prev, outcome.closeReasonKey());
            case REJECTED_ON_COOLDOWN ->
                    player.displayClientMessage(Component.translatable(
                            "gui.mcaconversations.native_dialogue.cooldown"), true);
            case REJECTED_STALE_REVISION, REJECTED_FORGED_CHOICE, REJECTED_NO_SESSION, CLOSED_BY_CLIENT -> {
                // Ignored cleanly on duplicate click / out-of-date packet.
            }
        }
    }

    public static void contentPublished(MinecraftServer server) {
        if (SESSIONS.isEmpty()) return;
        server.execute(() -> {
            for (ActiveSession session : List.copyOf(SESSIONS.values())) {
                if (session.currentGeneration()) continue;
                ServerPlayer player = server.getPlayerList().getPlayer(session.playerUuid());
                if (player == null || player.hasDisconnected()) SESSIONS.remove(session.playerUuid(), session);
                else invalidateAndNotify(player, session, "gui.mcaconversations.native_dialogue.closed.invalid");
            }
        });
    }

    public static void onServerTick(MinecraftServer server) {
        dev.otectus.mcaconversations.social.dialogue.SocialDialogueRunner.onServerTick(server);
        if (server == null || SESSIONS.isEmpty()) {
            return;
        }
        tickCounter++;
        if (tickCounter % 10 != 0) {
            return;
        }
        List<ActiveSession> snapshot = List.copyOf(SESSIONS.values());
        for (ActiveSession session : snapshot) {
            ServerPlayer player = server.getPlayerList().getPlayer(session.playerUuid());
            if (player == null || player.hasDisconnected() || !player.isAlive()) {
                SESSIONS.remove(session.playerUuid(), session);
                continue;
            }
            ServerLevel level = player.serverLevel();
            if (!level.dimension().equals(session.dimension())) {
                invalidateAndNotify(player, session, "gui.mcaconversations.native_dialogue.closed.invalid");
                continue;
            }
            Entity entity = level.getEntity(session.entityUuid());
            if (entity == null || !entity.isAlive() || entity.isRemoved()
                    || player.distanceToSqr(entity) > MAX_INTERACT_DIST_SQR) {
                invalidateAndNotify(player, session, "gui.mcaconversations.native_dialogue.closed.invalid");
                continue;
            }
            SupernaturalIdentityResolver.Resolution res = SupernaturalIdentityResolver.resolve(entity, player);
            if (!res.canOpenNativeDialogue()) {
                String reasonKey = !res.werewolves().speakerCanTalk()
                        ? "gui.mcaconversations.native_dialogue.closed.transformed"
                        : "gui.mcaconversations.native_dialogue.closed.hostile";
                invalidateAndNotify(player, session, reasonKey);
            }
        }
    }

    public static void onEntityInvalidated(@Nullable Entity entity) {
        dev.otectus.mcaconversations.social.dialogue.SocialDialogueRunner.onEntityInvalidated(entity);
        if (entity == null || SESSIONS.isEmpty()) {
            return;
        }
        UUID entityUuid = entity.getUUID();
        MinecraftServer server = entity.getServer();
        for (ActiveSession session : List.copyOf(SESSIONS.values())) {
            if (!session.entityUuid().equals(entityUuid)) {
                continue;
            }
            if (SESSIONS.remove(session.playerUuid(), session) && server != null) {
                ServerPlayer player = server.getPlayerList().getPlayer(session.playerUuid());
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

    public static void onPlayerLogout(@Nullable UUID playerUuid) {
        dev.otectus.mcaconversations.social.dialogue.SocialDialogueRunner.onPlayerLogout(playerUuid);
        if (playerUuid != null) {
            SESSIONS.remove(playerUuid);
            LAST_REFUSAL_TICK.remove(playerUuid);
            LAST_CHAT_TICK.remove(playerUuid);
        }
    }

    /**
     * Scoped Chat Mode handler when no eligible MCA villager answers a player's message and an
     * eligible native hunter, vampire, or human-form werewolf is within range.
     */
    public static boolean tryHandleChat(ServerPlayer player, String rawMessage) {
        if (player == null || rawMessage == null || rawMessage.isBlank()) {
            return false;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        long now = server.overworld().getGameTime();
        Long prev = LAST_CHAT_TICK.get(player.getUUID());
        if (prev != null && now - prev < CHAT_COOLDOWN_TICKS) {
            return false;
        }
        double radius = McaConversationsConfig.chatModeAddressedRadius();
        AABB box = player.getBoundingBox().inflate(radius);
        List<LivingEntity> nearby = player.serverLevel().getEntitiesOfClass(
                LivingEntity.class, box,
                e -> e.isAlive() && !e.isRemoved() && e != player && !(e instanceof ServerPlayer));
        nearby.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));

        for (LivingEntity candidate : nearby) {
            if (candidate.distanceToSqr(player) > radius * radius) {
                continue;
            }
            SupernaturalIdentityResolver.Resolution res = SupernaturalIdentityResolver.resolve(candidate, player);
            if (!res.canUseChatMode() || !res.canOpenNativeDialogue()) {
                continue;
            }
            Optional<String> npcTypeOpt = NativeNpcDialoguePack.npcTypeForKind(res.kind());
            if (npcTypeOpt.isEmpty()) {
                continue;
            }
            Optional<NativeNpcDialoguePack> packOpt = NativeNpcDialogueRegistry.get(npcTypeOpt.get());
            if (packOpt.isEmpty()) {
                continue;
            }
            NativeNpcDialoguePack pack = packOpt.get();
            NativeNpcDialoguePack.Node root = pack.nodes().get("root");
            if (root == null || root.choices().isEmpty()) {
                continue;
            }
            NativeNpcMemorySavedData memoryStore = NativeNpcMemorySavedData.get(server);
            NativeNpcMemorySavedData.PairMemory mem = memoryStore.peek(candidate.getUUID(), player.getUUID());
            NativeNpcDialoguePack.Choice matched = pickChatChoice(rawMessage, root, res, mem, now);
            if (matched == null) {
                continue;
            }
            String replyKey = matched.resolveReplyKey(res.vampirism(), res.werewolves(), mem);
            if (replyKey.isBlank()) {
                continue;
            }
            LAST_CHAT_TICK.put(player.getUUID(), now);
            memoryStore.record(
                    candidate.getUUID(),
                    player.getUUID(),
                    matched.memoryKey(),
                    matched.id(),
                    matched.cooldownTicks(),
                    now);
            player.sendSystemMessage(Component.literal("<" + candidate.getName().getString() + "> ")
                    .append(Component.translatable(replyKey)));
            return true;
        }
        return false;
    }

    @Nullable
    private static NativeNpcDialoguePack.Choice pickChatChoice(
            String rawMessage,
            NativeNpcDialoguePack.Node root,
            SupernaturalIdentityResolver.Resolution res,
            NativeNpcMemorySavedData.PairMemory mem,
            long now) {
        String lower = rawMessage.toLowerCase(Locale.ROOT);
        for (NativeNpcDialoguePack.Choice c : root.choices()) {
            if (!c.conditions().matches(res.vampirism(), res.werewolves(), mem)) {
                continue;
            }
            if (mem != null && mem.isOnCooldown(c.id(), now)) {
                continue;
            }
            String cid = c.id().toLowerCase(Locale.ROOT);
            if ((cid.contains("patrol") || cid.contains("lodge"))
                    && (containsAny(lower, "patrol", "lodge", "watch", "hunter", "patrulha", "vigia", "caçador", "cacador"))) {
                return c;
            }
            if ((cid.contains("night") || cid.contains("routine") || cid.contains("welcome"))
                    && (containsAny(lower, "night", "blood", "routine", "vampire", "noite", "rotina", "sangue", "vampiro"))) {
                return c;
            }
            if ((cid.contains("moon") || cid.contains("change") || cid.contains("restraint"))
                    && (containsAny(lower, "moon", "change", "wolf", "werewolf", "lua", "lobisomem", "transform"))) {
                return c;
            }
        }
        if (containsAny(lower, "hello", "hi", "greetings", "oi", "ola", "olá", "salve", "status", "news", "novidade")) {
            for (NativeNpcDialoguePack.Choice c : root.choices()) {
                if (c.conditions().matches(res.vampirism(), res.werewolves(), mem)
                        && (mem == null || !mem.isOnCooldown(c.id(), now))
                        && !c.closeOnSelect()) {
                    return c;
                }
            }
        }
        return null;
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (haystack.contains(n)) {
                return true;
            }
        }
        return false;
    }

    private static void invalidateAndNotify(ServerPlayer player, ActiveSession session, @Nullable String reasonKey) {
        SESSIONS.remove(player.getUUID(), session);
        ConversationsNetwork.sendNativeDialogueClose(player, new NativeNpcDialogueCloseS2C(
                session.sessionId(),
                reasonKey == null ? "" : reasonKey,
                "",
                session.speakerName()));
    }

    private static void maybeNotifyIneligible(
            ServerPlayer player,
            Mob mob,
            SupernaturalIdentityResolver.Resolution res) {
        boolean isNativeSupernatural = (res.vampirism().loaded()
                && (res.vampirism().speakerIsVampire() || res.vampirism().speakerIsHunter()))
                || (res.werewolves().loaded() && res.werewolves().speakerIsWerewolf());
        if (!isNativeSupernatural
                || res.kind() == SupernaturalIdentityResolver.Kind.TOWNSTEAD_WILD_COSTUME
                || res.kind() == SupernaturalIdentityResolver.Kind.NATIVE_SERVICE_NPC
                || res.kind() == SupernaturalIdentityResolver.Kind.MCA_VILLAGER
                || res.kind() == SupernaturalIdentityResolver.Kind.MOB_COMPAT_BACKED) {
            return;
        }
        MinecraftServer server = player.getServer();
        long now = server == null ? mob.level().getGameTime() : server.overworld().getGameTime();
        Long prev = LAST_REFUSAL_TICK.get(player.getUUID());
        if (prev != null && now - prev < REFUSAL_COOLDOWN_TICKS) {
            return;
        }
        LAST_REFUSAL_TICK.put(player.getUUID(), now);
        String key = !res.werewolves().speakerCanTalk()
                ? "gui.mcaconversations.native_dialogue.refused.transformed"
                : "gui.mcaconversations.native_dialogue.refused.hostile";
        player.displayClientMessage(Component.translatable(key, mob.getName()), true);
        if (McaConversationsConfig.vampirismDebugLogging() || McaConversationsConfig.werewolvesDebugLogging()) {
            McaConversations.LOGGER.debug("Native supernatural dialogue refused for {} -> {}: {} ({})",
                    player.getScoreboardName(), mob.getName().getString(), res.kind(), res.reason());
        }
    }

    private record BuiltNode(
            String promptKey,
            List<NativeNpcDialogueOpenS2C.ChoiceView> views,
            Set<String> offeredIds,
            boolean hasBack) {
    }

    @Nullable
    private static BuiltNode buildNode(
            NativeNpcDialoguePack pack,
            String nodeId,
            SupernaturalIdentityResolver.Resolution res,
            @Nullable NativeNpcMemorySavedData.PairMemory memory,
            long gameTime) {
        NativeNpcDialoguePack.Node node = pack.nodes().get(nodeId);
        if (node == null) {
            return null;
        }
        String promptKey = node.resolvePromptKey(res.vampirism(), res.werewolves(), memory);
        List<NativeNpcDialogueOpenS2C.ChoiceView> views = new ArrayList<>();
        Set<String> offered = new LinkedHashSet<>();
        for (NativeNpcDialoguePack.Choice c : node.choices()) {
            if (!c.conditions().matches(res.vampirism(), res.werewolves(), memory)) {
                continue;
            }
            boolean onCd = memory != null && memory.isOnCooldown(c.id(), gameTime);
            views.add(new NativeNpcDialogueOpenS2C.ChoiceView(c.id(), c.labelKey(), !onCd, onCd));
            offered.add(c.id());
        }
        boolean hasBack = node.allowBack() || !"root".equals(nodeId);
        return new BuiltNode(promptKey, List.copyOf(views), Set.copyOf(offered), hasBack);
    }
}
