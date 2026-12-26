package dev.otectus.mcaconversations.event;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.chat.ChatModeDispatcher;
import dev.otectus.mcaconversations.chat.ChatModeScheduler;
import dev.otectus.mcaconversations.chat.ChatModeSession;
import dev.otectus.mcaconversations.chat.ConversationMovementController;
import dev.otectus.mcaconversations.chat.GreetOnApproach;
import dev.otectus.mcaconversations.chat.VillagerAttention;
import dev.otectus.mcaconversations.command.ConversationsCommand;
import dev.otectus.mcaconversations.compat.CapitalsBridge;
import dev.otectus.mcaconversations.compat.HeartsteadChatCoordination;
import dev.otectus.mcaconversations.compat.McaBridge;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.ServerEpoch;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatPersons;
import dev.otectus.mcaconversations.conversation.CloseReason;
import dev.otectus.mcaconversations.conversation.ConversationDanger;
import dev.otectus.mcaconversations.conversation.ConversationDistancePolicy;
import dev.otectus.mcaconversations.conversation.ConversationHandle;
import dev.otectus.mcaconversations.conversation.ConversationLifecycle;
import dev.otectus.mcaconversations.conversation.ConversationPresence;
import dev.otectus.mcaconversations.conversation.ConversationSession;
import dev.otectus.mcaconversations.conversation.ConversationSessions;
import dev.otectus.mcaconversations.court.CourtNewsPoller;
import dev.otectus.mcaconversations.disposition.DispositionSavedData;
import dev.otectus.mcaconversations.progress.ProgressSavedData;
import dev.otectus.mcaconversations.gossip.GossipDetectors;
import dev.otectus.mcaconversations.gossip.GossipSavedData;
import dev.otectus.mcaconversations.history.ConversationHistorySavedData;
import dev.otectus.mcaconversations.state.ConversationState;
import dev.otectus.mcaconversations.state.StateTracker;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import dev.otectus.mcaconversations.debug.PerfCounters;
import dev.otectus.mcaconversations.util.ResumableSweep;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * NeoForge game-bus wiring. Every MCA-dependent handler early-outs on
 * {@link McaBridge#isAvailable()} and the relevant config toggle before touching {@link McaCompat}.
 *
 * <p>There is no capability lifecycle here any more. Gift memory and the chat-mode opt-in are data
 * attachments, which need no attach event, no invalidation, and no {@code PlayerEvent.Clone} copy —
 * {@code copyOnDeath} on the attachment type covers death and respawn, and NeoForge already carries
 * serializable attachments through an End return. See
 * {@link dev.otectus.mcaconversations.gift.ConversationsAttachments}.
 */
@EventBusSubscriber(modid = McaConversations.MOD_ID)
public final class ConversationsEvents {

    /** Chat mode as last seen by the server tick, so a switch-off is acted on exactly once. */
    private static volatile boolean chatModeWasEnabled = true;

    private record InteractDedupKey(
            java.util.UUID playerId,
            int entityId,
            net.minecraft.world.InteractionHand hand) {
    }

    private static final int MAX_OBSERVED_INTERACTS = 512;
    private static final java.util.Map<InteractDedupKey, Long> OBSERVED_INTERACTS =
            new java.util.LinkedHashMap<>(64, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<InteractDedupKey, Long> eldest) {
                    return size() > MAX_OBSERVED_INTERACTS;
                }
            };

    /**
     * 1-tick deduplication across {@code EntityInteractSpecific} and {@code EntityInteract} so
     * MCA 7.8.5's {@code VillagerEntityMCA#interactAt} neither swallows observation nor double-runs
     * it on non-MCA entities.
     */
    public static boolean shouldProcessVillagerInteract(
            java.util.UUID playerId, int entityId, net.minecraft.world.InteractionHand hand, long gameTime) {
        if (playerId == null || hand == null) {
            return false;
        }
        InteractDedupKey key = new InteractDedupKey(playerId, entityId, hand);
        synchronized (OBSERVED_INTERACTS) {
            Long prev = OBSERVED_INTERACTS.get(key);
            if (prev != null && prev == gameTime) {
                return false;
            }
            OBSERVED_INTERACTS.put(key, gameTime);
            return true;
        }
    }

    public static void clearInteractObservationPlayer(java.util.UUID playerId) {
        if (playerId == null) {
            return;
        }
        synchronized (OBSERVED_INTERACTS) {
            OBSERVED_INTERACTS.keySet().removeIf(k -> playerId.equals(k.playerId()));
        }
    }

    public static void resetInteractObservation() {
        synchronized (OBSERVED_INTERACTS) {
            OBSERVED_INTERACTS.clear();
        }
    }

    private ConversationsEvents() {
    }

    // --- Player session lifecycle ---------------------------------------------

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            // close() releases the attention leases and cancels queued replies; the rest is
            // per-player state that is not the session's to drop.
            ChatModeSession.clear(player.getUUID(), CloseReason.DISCONNECTED);
            GreetOnApproach.clear(player.getUUID());
            dev.otectus.mcaconversations.scene.InitiativeGate.clearPlayer(player.getUUID());
            dev.otectus.mcaconversations.scene.InitiativePlanner.clearPlayer(player.getUUID());
            dev.otectus.mcaconversations.compat.TownsteadSpecialActions.forget(player.getUUID());
            dev.otectus.mcaconversations.hub.DynamicHub.clear(player.getUUID());
            dev.otectus.mcaconversations.expression.ExpressionDirector.playerLeft(player.getUUID());
            dev.otectus.mcaconversations.attention.AttentionService.playerLeft(player.getUUID());
            dev.otectus.mcaconversations.network.PresentationPreferences.forget(player.getUUID());
            dev.otectus.mcaconversations.conversation.DynamicAudienceService.onPlayerLogout(player);
            dev.otectus.mcaconversations.social.flow.InterruptedConversationCache.clearPlayer(player.getUUID());
            dev.otectus.mcaconversations.compat.ecosystem.EffectiveInstrumentsBridge.clearPlayer(player.getUUID());
            dev.otectus.mcaconversations.social.initiative.SocialInitiativeEngine.clearPlayer(player.getUUID());
            dev.otectus.mcaconversations.social.group.GroupConversationManager.leaveOrRemove(player.getUUID());
            dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator
                    .onPlayerLogout(player.serverLevel(), player.getUUID());
            dev.otectus.mcaconversations.compat.supernatural.native_dialogue.NativeNpcDialogueService
                    .onPlayerLogout(player.getUUID());
            dev.otectus.mcaconversations.compat.RomanticExpansion.playerLoggedOut(player.getUUID());
            dev.otectus.mcaconversations.compat.SocialExpansion.playerLoggedOut(player.getUUID());
            dev.otectus.mcaconversations.chat.DynamicAudienceChatRouter.clearPlayer(player.getUUID());
            dev.otectus.mcaconversations.social.journal.SocialJournalService.clearPlayerPage(player.getUUID());
            dev.otectus.mcaconversations.network.SocialJournalActionC2SPacket.clearPlayer(player.getUUID());
            ChatModeDispatcher.clearOptInCache(player.getUUID());
            clearInteractObservationPlayer(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator.shutdown(event.getServer());
        dev.otectus.mcaconversations.social.clock.SocialClockSavedData.flushCheckpoint(event.getServer());
    }

    /** Clear process-static references before another integrated world starts in the same JVM. */
    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        // Back to "nobody is talking to anybody" before the sessions themselves go, so a store that
        // outlives this world by a moment cannot consult a registry that has already been emptied.
        ConversationHistorySavedData.peek(event.getServer())
                .ifPresent(data -> data.store().setLiveSessionPredicate(null));
        dev.otectus.mcaconversations.compat.ReputationBridge.clearPendingRemarks();
        ChatModeScheduler.reset();
        ChatModeSession.reset(CloseReason.DISCONNECTED);
        // Forget who was talking to whom and advance the handle epoch, so no discussion identity
        // from the world that just stopped can ever equal one minted by the next.
        dev.otectus.mcaconversations.conversation.ConversationLifecycle.reset();
        dev.otectus.mcaconversations.network.ConversationLifecycleBridge.shutdown();
        dev.otectus.mcaconversations.compat.NativeInteractionClose.shutdown();
        VillagerAttention.reset();
        GreetOnApproach.reset();
        resetMaintenance();
        PerfCounters.SERVER.reset();
        dev.otectus.mcaconversations.hub.DynamicHub.reset();
        dev.otectus.mcaconversations.conversation.TalkOpening.reset();
        CapitalsBridge.Holder.clearCaches();
        // Releases Townstead's event subscriptions too: they are process-static on Townstead's side and
        // would otherwise deliver the next world's events to listeners built for this one.
        dev.otectus.mcaconversations.compat.Townstead.serverStopped();
        dev.otectus.mcaconversations.compat.Heartstead.serverStopped();
        dev.otectus.mcaconversations.compat.RomanticExpansion.serverStopped();
        dev.otectus.mcaconversations.compat.SocialExpansion.serverStopped();
        dev.otectus.mcaconversations.compat.TownsteadChronicles.reset();
        dev.otectus.mcaconversations.chat.TownsteadChatPolicy.Facts.resetHolds();
        dev.otectus.mcaconversations.gift.GiftNeedObservation.reset();
        dev.otectus.mcaconversations.compat.emotecraft.EmotecraftEmoteObserver.serverStopped();
        dev.otectus.mcaconversations.compat.mobcompat.MobCompatEventObserver.serverStopped();
        dev.otectus.mcaconversations.expression.ExpressionDirector.reset();
        dev.otectus.mcaconversations.attention.AttentionService.reset();
        dev.otectus.mcaconversations.network.PresentationPreferences.reset();
        dev.otectus.mcaconversations.scene.InitiativePlanner.resetPending();
        dev.otectus.mcaconversations.scene.InitiativeGate.reset();
        dev.otectus.mcaconversations.locale.LineVoice.reset();
        dev.otectus.mcaconversations.conversation.UtteranceStamp.reset();
        // The bundle holds MCA's parsed Question objects strongly, so it has to be dropped with the
        // rest: a retained executable table belongs to one server lifecycle and must never be
        // reachable from the next.
        dev.otectus.mcaconversations.conversation.ContentReloadCoordinator.reset();
        dev.otectus.mcaconversations.social.event.SocialEventBus.reset();
        dev.otectus.mcaconversations.social.flow.InterruptedConversationCache.reset();
        dev.otectus.mcaconversations.social.initiative.SocialInitiativeEngine.reset();
        dev.otectus.mcaconversations.social.group.GroupConversationManager.reset();
        dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator.reset();
        dev.otectus.mcaconversations.compat.ecosystem.EffectiveInstrumentsBridge.reset();
        dev.otectus.mcaconversations.social.journal.SocialJournalService.reset();
        dev.otectus.mcaconversations.network.SocialJournalActionC2SPacket.reset();
        ChatModeDispatcher.resetOptInCache();
        resetInteractObservation();
        dev.otectus.mcaconversations.social.economy.ShareReservationCoordinator.reset();
        dev.otectus.mcaconversations.social.exploration.DiscoveryPublicationService.reset();
        dev.otectus.mcaconversations.compat.supernatural.native_dialogue.NativeNpcDialogueService.resetForTest();
        dev.otectus.mcaconversations.compat.TownsteadSpecialActions.reset();
        dev.otectus.mcaconversations.chat.DynamicAudienceChatRouter.clearAll();
        dev.otectus.mcaconversations.api.v1.McaConversationsApi.installBackend(null);
        // After the clear, not before: an entry written by a straggler between here and the next
        // start belongs to neither epoch and so can never be served.
        ServerEpoch.advance();
    }

    // --- Chat mode -------------------------------------------------------------

    /**
     * Single HIGH-priority chat listener: runs experimental local-chat routing first (which may
     * cancel the global broadcast and run Chat Mode itself) and otherwise delegates directly to
     * {@link ChatModeDispatcher#onChat} without waiting for LOWEST. Running at HIGH ensures chat
     * formatting/proximity-chat mods (e.g., LocalizedChat) that cancel or rewrite at LOW/NORMAL
     * cannot hide player chat from Villager Chat Mode.
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onServerChat(ServerChatEvent event) {
        if (!McaBridge.isAvailable() || !McaConversationsConfig.COMMON.enableChatMode.get()) {
            return;
        }
        if (ChatModeDispatcher.interceptLocalChat(event)) {
            String raw = event.getRawText();
            if (raw != null && !raw.isBlank()) {
                HeartsteadChatCoordination.markChatHandledByConversations(event.getPlayer(), raw);
            }
            return;
        }
        if (!event.isCanceled()) {
            String raw = event.getRawText();
            String text = (raw != null && !raw.isBlank()) ? raw : event.getMessage().getString();
            if (ChatModeDispatcher.shouldClaimChatForHeartstead(event.getPlayer(), text)) {
                HeartsteadChatCoordination.markChatHandledByConversations(event.getPlayer(), text);
            }
            ChatModeDispatcher.onChat(event);
        }
    }

    // --- Startup summary -------------------------------------------------------

    /**
     * Logs, once, what chat mode will actually do on this server.
     *
     * <p>Chat mode changes how player chat behaves — who is opted in, whether villager replies are
     * visible to bystanders, and (when {@code chatModeLocalChat} is on) whether messages stay
     * radius-local and unsigned. Those are consequential enough that an operator should not have to
     * read four config keys to discover them, so the effective combination is stated plainly in the
     * log at startup.
     */
    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        // Before the early return below: the epoch is what keeps a previous world's cached answers
        // out of this one, and it is owed regardless of whether chat mode is on.
        ServerEpoch.advance();

        dev.otectus.mcaconversations.social.event.SocialEventBus.reset();
        dev.otectus.mcaconversations.social.event.SocialEventBus.subscribeInternal(
                dev.otectus.mcaconversations.history.CommitmentObserver::onSocialEvent);
        dev.otectus.mcaconversations.social.event.SocialEventBus.subscribeInternal(
                dev.otectus.mcaconversations.social.ambition.AmbitionManager::onSocialEvent);
        dev.otectus.mcaconversations.social.event.SocialEventBus.subscribeInternal(
                ConversationsEvents::forwardHistoricEventsToChronicles);
        dev.otectus.mcaconversations.api.v1.McaConversationsApi.installBackend(
                dev.otectus.mcaconversations.social.CoreApiBackend.INSTANCE);
        dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator.registerBuiltInAdapters();
        if (dev.otectus.mcaconversations.compat.ecosystem.KingdomsSocialBridge.hasPoliticalApis()
                || dev.otectus.mcaconversations.compat.KingdomAudienceBridge.isAvailable()) {
            dev.otectus.mcaconversations.compat.ecosystem.KingdomsSocialBridge.ensureSpiProvidersRegistered();
        }
        dev.otectus.mcaconversations.compat.ecosystem.RunicEcosystemBridge.ensureLoreSpiRegistered();
        dev.otectus.mcaconversations.social.migration.SocialMigrationManager.verifyOrMigrateAll(event.getServer());

        // Teardown stage 6 before stage 7: MCA's own interaction is closed first, then the client is
        // told its window is gone. Both are registered here so conversation/ never has to import
        // compat/ or network/, and both re-bind every start so an integrated world opened twice
        // reaches the world that is actually running.
        dev.otectus.mcaconversations.compat.NativeInteractionClose.install(event.getServer());
        dev.otectus.mcaconversations.network.ConversationLifecycleBridge.install(event.getServer());

        // Townstead posts no settings event for a world load, so the Switchboard is read now; its
        // event feed is subscribed per world and released again on stop (plan "Respect the effective
        // Switchboard", "Replace missed transitions with a controlled event stream").
        dev.otectus.mcaconversations.compat.Townstead.serverStarted(event.getServer());
        dev.otectus.mcaconversations.compat.Heartstead.serverStarted(event.getServer());
        dev.otectus.mcaconversations.compat.RomanticExpansion.serverStarted(event.getServer());
        dev.otectus.mcaconversations.compat.SocialExpansion.serverStarted(event.getServer());
        // Emotecraft's server emote event, by name, once per JVM: the source of players' own emotes
        // for [expressions] playerEmoteResponses. Accepting only while a server runs.
        dev.otectus.mcaconversations.compat.emotecraft.EmotecraftEmoteObserver.serverStarted(
                net.neoforged.fml.ModList.get().isLoaded(
                        dev.otectus.mcaconversations.compat.emotecraft.EmotecraftEmoteObserver.MOD_ID));
        dev.otectus.mcaconversations.compat.mobcompat.MobCompatEventObserver.serverStarted(
                net.neoforged.fml.ModList.get().isLoaded(
                        dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge.MOD_ID));

        // Likewise owed regardless: history eviction must know who is mid-conversation before the
        // first player can be, and the store cannot ask conversation/ itself without depending on it.
        ConversationHistorySavedData.get(event.getServer()).store()
                .setLiveSessionPredicate(ConversationSessions::hasSessionWith);

        McaConversationsConfig.Common c = McaConversationsConfig.COMMON;
        if (!c.enableChatMode.get()) {
            return;
        }
        McaConversations.LOGGER.info(
                "Chat mode is ON: players are opted {} by default; villager replies are {}; "
                        + "radius-local player chat is {}. "
                        + "Knobs: enableChatMode, chatModeDefaultOn, chatModePublicReplies, chatModeLocalChat.",
                c.chatModeDefaultOn.get() ? "IN" : "OUT",
                c.chatModePublicReplies.get()
                        ? "public (nearby players see them)" : "private (whisper model)",
                c.chatModeLocalChat.get()
                        ? "ENABLED (opted-in players' chat becomes unsigned and radius-limited)"
                        : "disabled (vanilla chat untouched)");
    }

    // --- Player name sync ------------------------------------------------------

    /**
     * Keeps the player's MCA family-tree name in sync with the name they chose in the MCA editor, so
     * every villager — ours and MCA's own — addresses them by that name instead of the vanilla username.
     */
    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!McaBridge.isAvailable() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        McaCompat.syncPlayerFamilyName(player);
        ChatModeDispatcher.syncOptInCache(player);
        dev.otectus.mcaconversations.social.journal.SocialJournalService.reconcilePlayerJournalIfNeeded(player);
        dev.otectus.mcaconversations.compat.RomanticExpansion.playerLoggedIn(player);
        dev.otectus.mcaconversations.compat.SocialExpansion.playerLoggedIn(player);
        dev.otectus.mcaconversations.social.journal.OrganicSocialDirector.maybeSendReturnLetters(player);
        dev.otectus.mcaconversations.social.journal.SocialJournalService.sendSyncTo(player);
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!McaBridge.isAvailable() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        dev.otectus.mcaconversations.attention.AttentionService.requestResync(player.getUUID());
        ChatModeDispatcher.syncOptInCache(player);
        dev.otectus.mcaconversations.social.journal.SocialJournalService.sendSyncTo(player);
    }

    /**
     * A villager leaving the world (unloaded, removed) ends any typed-chat dialogue Townstead was told
     * about, and a player changing dimension ends theirs: neither close can be left to the sweep's
     * slower cadence, because Townstead keeps the villager marked in dialogue until told.
     */
    @SubscribeEvent
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !McaBridge.isAvailable()) {
            return;
        }
        Entity entity = event.getEntity();
        // Whatever was read about this UUID belongs to an earlier incarnation; it is pending until it
        // has ticked, because Townstead registers a new Persona only after inserting its entity.
        if (dev.otectus.mcaconversations.compat.policy.PersonaAccess.modern() && McaCompat.isMcaVillager(entity)) {
            dev.otectus.mcaconversations.compat.policy.PersonaAccess.onJoin(entity);
        }
        if (McaCompat.isMcaVillager(entity)) {
            // Seen again under its own UUID: a hold placed when it was discarded (costume revert) lifts.
            dev.otectus.mcaconversations.compat.state.TownsteadIntegrationLedger.villagerPresent(entity.getUUID());
        }
        if (entity.isAlive() && dev.otectus.mcaconversations.social.CanonicalActorIds.isSocialActor(entity)
                && !MobCompatPersons.isNonSocialPerson(entity)) {
            net.minecraft.server.MinecraftServer server = event.getLevel().getServer();
            // Observed one tick later, after the readiness barrier. This only retracts stale death news
            // and pending prunes, never creates any, so it runs for protected subjects too.
            dev.otectus.mcaconversations.compat.policy.PersonaAccess.whenReady(entity, () -> {
                if (McaCompat.isMcaVillager(entity)) {
                    GossipDetectors.onVillagerAlive(server, entity);
                }
                dev.otectus.mcaconversations.social.journal.SocialJournalService.onVillagerLoaded(server, entity);
            });
        }
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide()) {
            if (dev.otectus.mcaconversations.compat.policy.PersonaAccess.modern()
                    && McaCompat.isMcaVillager(event.getEntity())) {
                dev.otectus.mcaconversations.compat.policy.PersonaAccess.onLeave(event.getEntity());
            }
            dev.otectus.mcaconversations.compat.supernatural.native_dialogue.NativeNpcDialogueService
                    .onEntityInvalidated(event.getEntity());
        }
        if (event.getLevel().isClientSide() || !McaBridge.isAvailable()) {
            return;
        }
        if (McaCompat.isMcaVillager(event.getEntity())) {
            java.util.UUID vid = event.getEntity().getUUID();
            if (event.getEntity().getRemovalReason() == Entity.RemovalReason.DISCARDED
                    && dev.otectus.mcaconversations.compat.policy.PersonaAccess.modern()) {
                // Townstead's costume revert discards a villager and dresses a new mob as it; the old
                // UUID may come back. Its letters and invitations wait until it is seen again.
                dev.otectus.mcaconversations.compat.state.TownsteadIntegrationLedger.villagerDiscarded(
                        vid, event.getLevel().getGameTime());
            }
            ConversationSessions.clearVillager(vid, CloseReason.ENTITY_UNLOADED);
            VillagerAttention.release(vid);
            dev.otectus.mcaconversations.compat.Townstead.invalidate(vid);
            dev.otectus.mcaconversations.compat.TownsteadDialogueTracking.villagerGone(vid);
            // 1.8.3: unloaded or removed — its gesture stops and its signals go; its novelty stays.
            dev.otectus.mcaconversations.expression.ExpressionDirector.interrupt(vid,
                    dev.otectus.mcaconversations.expression.ExpressionBackend.StopReason.REMOVED);
            dev.otectus.mcaconversations.attention.AttentionService.villagerGone(event.getEntity().getServer(),
                    vid, false);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onObserveVillagerInteractSpecific(
            net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.isCanceled()) {
            return;
        }
        observeVillagerInteract(event.getLevel(), event.getEntity(), event.getTarget(), event.getHand());
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onObserveVillagerInteract(
            net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract event) {
        if (event.isCanceled()) {
            return;
        }
        observeVillagerInteract(event.getLevel(), event.getEntity(), event.getTarget(), event.getHand());
    }

    private static void observeVillagerInteract(
            net.minecraft.world.level.Level level,
            net.minecraft.world.entity.player.Player rawPlayer,
            Entity target,
            net.minecraft.world.InteractionHand hand) {
        if (level == null || level.isClientSide()
                || hand != net.minecraft.world.InteractionHand.MAIN_HAND
                || !(rawPlayer instanceof ServerPlayer player)
                || target == null) {
            return;
        }
        if (!shouldProcessVillagerInteract(player.getUUID(), target.getId(), hand, level.getGameTime())) {
            return;
        }
        // Let Social Expansion handle right-clicks with its own social devices cleanly once.
        if (dev.otectus.mcaconversations.gift.PrivateItemGuard.isSocialDeviceItem(player.getMainHandItem())
                || dev.otectus.mcaconversations.compat.SocialExpansion.bridge().isSocialDevice(player.getMainHandItem())) {
            return;
        }
        if (McaBridge.isAvailable() && McaCompat.isMcaVillager(target)) {
            // Observation only: this handler does not decide who wins the click. It may withdraw a
            // grant the client still holds for a villager that now belongs to Townstead; a grant
            // itself only ever comes as the reply to the client's own screen query.
            dev.otectus.mcaconversations.compat.TownsteadSpecialActions.revokeIfOwned(player, target);
            dev.otectus.mcaconversations.social.heartstead.HeartsteadEventIngest
                    .maybeJoinEncounterOnInteract(player, target);
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            java.util.UUID pid = player.getUUID();
            ChatModeSession.clear(pid, CloseReason.DIMENSION_CHANGED);
            GreetOnApproach.clear(pid);
            dev.otectus.mcaconversations.scene.InitiativePlanner.clearPlayer(pid);
            dev.otectus.mcaconversations.hub.DynamicHub.clear(pid);
            dev.otectus.mcaconversations.social.group.GroupConversationManager.leaveOrRemove(pid);
            dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator
                    .onPlayerLogout(player.serverLevel(), pid);
            dev.otectus.mcaconversations.chat.DynamicAudienceChatRouter.clearPlayer(pid);
            dev.otectus.mcaconversations.compat.supernatural.native_dialogue.NativeNpcDialogueService
                    .onPlayerLogout(pid);
            dev.otectus.mcaconversations.compat.TownsteadDialogueTracking.close(pid);
            // Attention notices the new dimension on its next tick and resnapshots; a gesture half
            // pending for this player must not join anything there.
            dev.otectus.mcaconversations.expression.ExpressionDirector.conversationEnded(pid);
            if (McaBridge.isAvailable()) {
                dev.otectus.mcaconversations.social.journal.SocialJournalService.sendSyncTo(player);
            }
        }
    }

    // --- Gossip detection ------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (!event.getEntity().level().isClientSide()) {
            dev.otectus.mcaconversations.compat.supernatural.native_dialogue.NativeNpcDialogueService
                    .onEntityInvalidated(event.getEntity());
        }
        if (event.getEntity() instanceof ServerPlayer player) {
            java.util.UUID pid = player.getUUID();
            ChatModeSession.clear(pid, CloseReason.PLAYER_LEFT);
            GreetOnApproach.clear(pid);
            dev.otectus.mcaconversations.scene.InitiativePlanner.clearPlayer(pid);
            dev.otectus.mcaconversations.hub.DynamicHub.clear(pid);
            dev.otectus.mcaconversations.social.group.GroupConversationManager.leaveOrRemove(pid);
            dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator
                    .onPlayerLogout(player.serverLevel(), pid);
            dev.otectus.mcaconversations.chat.DynamicAudienceChatRouter.clearPlayer(pid);
            dev.otectus.mcaconversations.compat.supernatural.native_dialogue.NativeNpcDialogueService
                    .onPlayerLogout(pid);
            dev.otectus.mcaconversations.expression.ExpressionDirector.conversationEnded(pid);
        }
        if (!McaBridge.isAvailable() || event.getEntity().level().isClientSide()) {
            return;
        }
        if (dev.otectus.mcaconversations.social.CanonicalActorIds.isSocialActor(event.getEntity())) {
            Entity villager = event.getEntity();
            boolean isMca = McaCompat.isMcaVillager(villager);
            if (isMca && !MobCompatPersons.isNonSocialPerson(villager)) {
                GossipDetectors.onVillagerDeath(villager);
                scheduleDeathPrune(villager);
            }
            if (villager.getServer() != null) {
                java.util.UUID canonicalId = dev.otectus.mcaconversations.social.CanonicalActorIds.of(villager);
                dev.otectus.mcaconversations.social.group.GroupConversationManager.leaveOrRemove(canonicalId);
                var life = dev.otectus.mcaconversations.social.journal.SocialLifeSavedData.get(villager.getServer());
                life.onVillagerRemoved(canonicalId);
                for (ServerPlayer online : villager.getServer().getPlayerList().getPlayers()) {
                    if (life.note(online.getUUID(), canonicalId).isPresent()) {
                        dev.otectus.mcaconversations.social.journal.SocialJournalService
                                .markPlayerDirty(online.getUUID());
                    }
                }
                if (villager.level() instanceof net.minecraft.server.level.ServerLevel srvLevel) {
                    dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator
                            .onVillagerRemoved(srvLevel, canonicalId);
                    dev.otectus.mcaconversations.social.journal.OrganicSocialDirector.onKnownContactDied(
                            villager.getServer(), srvLevel, canonicalId,
                            isMca ? McaCompat.getHomeVillageName(villager) : java.util.Optional.empty());
                    handleInstitutionalSuccessionOnDeath(villager.getServer(), canonicalId);
                }
            }
            if (isMca) {
                ConversationSessions.clearVillager(villager.getUUID(), CloseReason.SPEAKER_DEAD);
                VillagerAttention.release(villager.getUUID());
                dev.otectus.mcaconversations.compat.TownsteadDialogueTracking.villagerGone(villager.getUUID());
                dev.otectus.mcaconversations.compat.Townstead.invalidate(villager.getUUID());
                dev.otectus.mcaconversations.expression.ExpressionDirector.interrupt(villager.getUUID(),
                        dev.otectus.mcaconversations.expression.ExpressionBackend.StopReason.DEATH);
                dev.otectus.mcaconversations.attention.AttentionService.villagerGone(villager.getServer(),
                        villager.getUUID(), true);
            }
        }
    }

    private static void forwardHistoricEventsToChronicles(
            net.minecraft.server.MinecraftServer server,
            dev.otectus.mcaconversations.api.v1.event.SocialEventView event) {
        if (server == null || event == null || event.type() == null) {
            return;
        }
        var bridges = dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry
                .instance().worldChronicleBridges();
        if (bridges.isEmpty()) {
            return;
        }
        var type = event.type();
        if (type != dev.otectus.mcaconversations.api.v1.event.SocialEventType.FRIENDSHIP_MILESTONE_REACHED
                && type != dev.otectus.mcaconversations.api.v1.event.SocialEventType.PERSONAL_MILESTONE_ACHIEVED
                && type != dev.otectus.mcaconversations.api.v1.event.SocialEventType.RELATIONSHIP_RECONCILED) {
            return;
        }
        java.util.UUID actorId = event.primaryActorId().orElse(null);
        if (actorId == null) {
            return;
        }
        var mems = dev.otectus.mcaconversations.social.memory.SocialMemoryService
                .query(server, actorId, event.secondaryActorId(), 1);
        dev.otectus.mcaconversations.api.v1.model.MemoryView mem = mems.isEmpty() ? null : mems.get(0);
        for (var bridge : bridges) {
            try {
                bridge.recordHistoricSocialEvent(server, event, mem);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void handleInstitutionalSuccessionOnDeath(
            net.minecraft.server.MinecraftServer server, java.util.UUID deceasedVillagerId) {
        try {
            var sites = dev.otectus.mcaconversations.social.institution.SiteInstitutionSavedData.get(server);
            long day = dev.otectus.mcaconversations.social.clock.SocialClockGovernor.businessDay(server);
            for (var site : sites.allSites()) {
                if (site.activeProprietorUuid().filter(deceasedVillagerId::equals).isPresent()
                        && site.deputyUuid().isPresent()) {
                    dev.otectus.mcaconversations.social.institution.SuccessionService.executeSiteSuccession(
                            sites,
                            dev.otectus.mcaconversations.social.relationship.RelationshipSavedData.get(server),
                            dev.otectus.mcaconversations.social.memory.SocialMemorySavedData.get(server),
                            site.siteId(),
                            deceasedVillagerId,
                            site.deputyUuid().get(),
                            site.signatureMenuVariant(),
                            site.consentingContractIds(),
                            "proprietor_passing_handover",
                            day);
                }
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Institutional succession check failed on death", t);
        }
    }

    /** Handles villager zombification or non-villager conversion cleanly without dangling sessions. */
    @SubscribeEvent
    public static void onLivingConversion(LivingConversionEvent.Post event) {
        Entity original = event.getEntity();
        if (original == null || original.level().isClientSide() || !McaBridge.isAvailable()) {
            return;
        }
        if (!McaCompat.isMcaVillager(original)) {
            return;
        }
        Entity outcome = event.getOutcome();
        if (outcome != null && McaCompat.isMcaVillager(outcome)) {
            return;
        }
        java.util.UUID vid = original.getUUID();
        ConversationSessions.clearVillager(vid, CloseReason.SPEAKER_UNAVAILABLE);
        VillagerAttention.release(vid);
        dev.otectus.mcaconversations.compat.TownsteadDialogueTracking.villagerGone(vid);
        dev.otectus.mcaconversations.compat.Townstead.invalidate(vid);
        dev.otectus.mcaconversations.expression.ExpressionDirector.interrupt(vid,
                dev.otectus.mcaconversations.expression.ExpressionBackend.StopReason.REMOVED);
        dev.otectus.mcaconversations.attention.AttentionService.villagerGone(original.getServer(), vid, false);
        dev.otectus.mcaconversations.social.group.GroupConversationManager.leaveOrRemove(vid);
        if (original.level() instanceof net.minecraft.server.level.ServerLevel srvLevel) {
            dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator
                    .onVillagerRemoved(srvLevel, vid);
        }
        if (!MobCompatPersons.isNonSocialPerson(original)) {
            scheduleDeathPrune(original);
        }
    }

    /** Queues durable state cleanup for 14 MC days so corpse/Staff-of-Life revivals lose nothing. */
    private static void scheduleDeathPrune(Entity villager) {
        try {
            net.minecraft.server.MinecraftServer server = villager.getServer();
            if (server != null) {
                GossipSavedData.get(server).scheduleDeathPrune(
                        villager.getUUID(), server.overworld().getGameTime());
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("failed to schedule deferred death prune; ignoring", t);
        }
    }

    /** A dead villager's disposition records are meaningless once the revival window expires. */
    private static void dropDispositions(net.minecraft.server.MinecraftServer server, java.util.UUID villagerId) {
        if (!McaConversationsConfig.COMMON.enableDispositions.get()) {
            return;
        }
        try {
            if (server != null) {
                DispositionSavedData.get(server).removeVillager(villagerId);
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("disposition death-prune failed; ignoring", t);
        }
    }

    /**
     * A dead villager whose revival window has expired can never continue its arcs, so its progress
     * rows are dropped with its disposition.
     */
    private static void dropProgress(net.minecraft.server.MinecraftServer server, java.util.UUID villagerId) {
        try {
            if (server != null) {
                ProgressSavedData.get(server).removeVillager(villagerId);
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("progress death-prune failed; ignoring", t);
        }
    }

    /**
     * A dead villager's identity and history go the same way as their progress rows.
     *
     * <p>Their episodes were theirs, their threads were with them, and their opinions were about
     * neighbours they can no longer discuss. Nothing left in the world could read any of it back, and
     * keeping it would be the one way this store could grow without bound in a long-lived world.
     */
    private static void dropLivingHistory(net.minecraft.server.MinecraftServer server, java.util.UUID villagerId) {
        try {
            if (server != null) {
                dev.otectus.mcaconversations.identity.Identity.forget(server, villagerId);
                dev.otectus.mcaconversations.history.History.forget(server, villagerId);
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("living-history death-prune failed; ignoring", t);
        }
    }

    private static void dropCourtAndAttention(net.minecraft.server.MinecraftServer server, java.util.UUID villagerId) {
        try {
            if (server != null) {
                dev.otectus.mcaconversations.court.CourtMemorySavedData.get(server).removeVillager(villagerId);
                dev.otectus.mcaconversations.attention.AttentionService.purgeDeadVillagerLedger(server, villagerId);
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("court/attention death-prune failed; ignoring", t);
        }
    }

    // --- Conversation states ---------------------------------------------------

    /**
     * Incoming damage — including a blow armour or a shield goes on to absorb entirely (spec §5.3).
     *
     * <p>This fires before any reduction, so it is the earliest and the most complete view of a
     * villager being attacked, and a villager who was swung at is in exactly as much trouble as one
     * who was cut. It shares the incident with {@link #onLivingDamage} below: {@link ConversationDanger}
     * folds the two events of one blow into a single interruption.
     *
     * <p>Two separate concerns live here and only one of them is behind a switch. Ending the
     * conversation is unconditional: being free to run away from whatever is hitting you is not a
     * feature, and it is indifferent to who attacked — the zombie behind the villager is the case
     * that matters most. Marking the villager annoyed at the player who hit them <em>is</em> a
     * conversation-state feature, still gated on {@code enableStates} and still requiring the
     * attacker to be that player.
     *
     * <p>Never cancels and never modifies the event.
     */
    @SubscribeEvent
    public static void onLivingIncomingDamage(LivingIncomingDamageEvent event) {
        interruptOnDamage(event.getEntity());
    }

    /**
     * Damage that survived every reduction and is about to be applied — the confirmed half of the
     * blow, and the NeoForge counterpart of the Forge build's {@code LivingHurtEvent}.
     *
     * <p>Present as well as the incoming event because the two catch different things: a hit fully
     * absorbed raises only the first, and a source that arrives without one would raise only the
     * second. Between them one blow is seen once, which is what the incident deduplication is for.
     */
    @SubscribeEvent
    public static void onLivingDamage(LivingDamageEvent.Pre event) {
        interruptOnDamage(event.getEntity());
    }

    /** Confirmed post-mitigation hit: applies ANNOYED/conflict only when damage actually landed. */
    @SubscribeEvent
    public static void onLivingDamagePost(LivingDamageEvent.Post event) {
        if (event.getNewDamage() <= 0.0F) {
            return;
        }
        Entity target = event.getEntity();
        if (!McaBridge.isAvailable() || target.level().isClientSide()
                || !McaConversationsConfig.COMMON.enableStates.get()) {
            return;
        }
        if (McaCompat.isMcaVillager(target) && !MobCompatPersons.isNonSocialPerson(target)
                && event.getSource().getEntity() instanceof ServerPlayer player) {
            StateTracker.apply(target, player, ConversationState.ANNOYED);
            if (McaConversationsConfig.relationshipAwareDialogue()) {
                dev.otectus.mcaconversations.social.conflict.ConflictService.recordConflict(target, player,
                        dev.otectus.mcaconversations.social.conflict.ConflictSeverity.MINOR_DISAGREEMENT, "hurt");
            }
        }
    }

    /** The half both damage events share: one incident, one interruption, one re-open delay. */
    private static void interruptOnDamage(Entity target) {
        if (!McaBridge.isAvailable() || target == null || target.level().isClientSide()
                || target.getServer() == null) {
            return;
        }
        long now = target.getServer().overworld().getGameTime();
        if (McaCompat.isMcaVillager(target)) {
            try {
                ConversationDanger.onAttacked(target, target.getUUID(), now);
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("attack interruption failed for {}", target.getUUID(), t);
            }
            return;
        }
        // Native MobCompat actors (guards, recruits, knights, wandering traders) take damage on
        // their native mob rather than on the hidden MCA proxy; interrupt any live discussion backed
        // by this native actor too. Short-circuit immediately when MobCompat is absent or no
        // conversations are active so non-MCA combat/mob-farms never scan online players.
        if (!dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge.isLoaded()) {
            return;
        }
        java.util.List<ConversationHandle> handles = ConversationPresence.handles();
        if (handles.isEmpty()) {
            return;
        }
        try {
            if (target.level() instanceof net.minecraft.server.level.ServerLevel level) {
                for (ConversationHandle handle : handles) {
                    Entity proxy = level.getEntity(handle.villagerId());
                    if (proxy == null) continue;
                    Entity nativeActor = dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge
                            .resolveNativeActor(proxy);
                    if (nativeActor == target) {
                        ConversationDanger.onAttacked(proxy, proxy.getUUID(), now);
                    }
                }
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("native-actor attack interruption failed for {}", target.getUUID(), t);
        }
    }

    /** Most Townstead signals turned into narrative per tick; the rest wait for the next. */
    private static final int TOWNSTEAD_SIGNALS_PER_TICK = 32;

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        // Post replaces the old TickEvent.ServerTickEvent + phase == END guard.
        if (!McaBridge.isAvailable()) {
            return;
        }
        PerfCounters perf = PerfCounters.SERVER;
        net.minecraft.server.MinecraftServer server = event.getServer();
        dev.otectus.mcaconversations.compat.supernatural.native_dialogue.NativeNpcDialogueService
                .onServerTick(server);
        try {
            dev.otectus.mcaconversations.compat.policy.PersonaAccess.tick();
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Persona readiness drain failed", t);
        }
        try {
            // Deferred chat-mode replies are due-checked every tick (deadline queue, not the modulo cadence).
            long gameTime = server.overworld().getGameTime();
            long tick = server.getTickCount();
            long started = PerfCounters.start();
            ChatModeScheduler.drain(gameTime);
                if ((tick % dev.otectus.mcaconversations.compat.ecosystem.EffectiveInstrumentsBridge.SAMPLE_INTERVAL_TICKS) == 60L) {
                    dev.otectus.mcaconversations.compat.ecosystem.EffectiveInstrumentsBridge.tick(server, gameTime);
                }
            perf.end(PerfCounters.Section.CHAT_DRAIN, started);

            started = PerfCounters.start();
            var clockAdvance = dev.otectus.mcaconversations.social.clock.SocialClockGovernor.advanceTick(server);
            long lastSocialMicros = perf.stats(PerfCounters.Section.SOCIAL_SYSTEMS).p95() / 1000L;
            var backpressure = dev.otectus.mcaconversations.social.budget.SocialBudgets.evaluateBackpressure(
                    lastSocialMicros,
                    dev.otectus.mcaconversations.social.event.SocialEventBus.pendingCount());
            if (backpressure == dev.otectus.mcaconversations.social.budget.SocialBudgets.BackpressureStage.DEFER_AMBIENT) {
                perf.count(PerfCounters.Count.BACKPRESSURE_DEFERRED_PASSES, 1);
            } else if (backpressure == dev.otectus.mcaconversations.social.budget.SocialBudgets.BackpressureStage.SHED_DECORATIVE) {
                perf.count(PerfCounters.Count.BACKPRESSURE_SHED_PASSES, 1);
            }
            dev.otectus.mcaconversations.social.event.SocialEventBus.drain(
                    server, McaConversationsConfig.socialEventBudgetPerTick());
            if (!clockAdvance.newlyCrossedDayBoundaries().isEmpty()) {
                dev.otectus.mcaconversations.social.relationship.RelationshipSavedData.get(server)
                        .expireDialogue(dev.otectus.mcaconversations.util.WorldClock.gameDay(server));
                for (long crossedDay : clockAdvance.newlyCrossedDayBoundaries()) {
                    if (clockAdvance.sleepJumpDetected()) {
                        dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator
                                .onSleepDayBoundaryCrossed(server, crossedDay);
                    }
                    dev.otectus.mcaconversations.social.invitation.InvitationManager.tickExpiry(server);
                    dev.otectus.mcaconversations.social.memory.SocialMemorySavedData.get(server).pruneExpired(crossedDay);
                }
            }
            if (!clockAdvance.pausedEmptyServer()) {
                if (backpressure != dev.otectus.mcaconversations.social.budget.SocialBudgets.BackpressureStage.SHED_DECORATIVE
                        && McaConversationsConfig.enableNpcToNpcRelationships()) {
                    dev.otectus.mcaconversations.social.network.NpcSocialPulse.tick(server, tick, gameTime);
                }
                if ((tick % 20L) == 0L) {
                    dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator.tickSessions(server);
                    dev.otectus.mcaconversations.social.correspondence.CorrespondenceManager.tickDeliveries(server);
                }
                dev.otectus.mcaconversations.social.journal.SocialJournalService.flushDirtySyncs(server);
                if ((tick % 100L) == 20L) {
                    dev.otectus.mcaconversations.social.invitation.InvitationManager.tickExpiry(server);
                }
                if ((tick % 200L) == 40L
                        && backpressure == dev.otectus.mcaconversations.social.budget.SocialBudgets.BackpressureStage.NORMAL) {
                    var lifeData = dev.otectus.mcaconversations.social.journal.SocialLifeSavedData.get(server);
                    lifeData.pruneExpiredInformation(clockAdvance.businessDay());
                    if (McaConversationsConfig.enableRumorPropagation() && !lifeData.allInformation().isEmpty()) {
                        dev.otectus.mcaconversations.social.information.InformationLedger.propagateSweep(
                                server, collectLoadedVillagerSettlements(server));
                    }
                }
            }
            perf.end(PerfCounters.Section.SOCIAL_SYSTEMS, started);

            // 1.8.3: expression joins and queued gestures, then the bounded attention work (its own
            // per-player phase, half a period from the greeting scan, sixteen pairs a tick at most).
            started = PerfCounters.start();
            dev.otectus.mcaconversations.expression.ExpressionDirector.tick(server, gameTime);
            perf.end(PerfCounters.Section.EXPRESSIONS, started);
            started = PerfCounters.start();
            dev.otectus.mcaconversations.attention.AttentionService.tick(server, tick);
            perf.end(PerfCounters.Section.ATTENTION_SIGNALS, started);

            // Villager attention (typing awareness + conversation presence) is applied every tick.
            started = PerfCounters.start();
            VillagerAttention.tick(server, gameTime);
            perf.end(PerfCounters.Section.ATTENTION, started);
            // A config reload can switch chat mode off under live chat conversations; end them once,
            // on the tick the change is first seen, rather than leaving their offers to be refused.
            boolean chatEnabled = McaConversationsConfig.COMMON.enableChatMode.get();
            if (chatModeWasEnabled && !chatEnabled) {
                ConversationSessions.closeChatSessions();
            }
            chatModeWasEnabled = chatEnabled;

            // Presence leases and the continued-distance policy, driven from the ownership index alone:
            // one map of live discussions, never a scan of the world's entities (spec §4.3, §5.4).
            started = PerfCounters.start();
            tickDiscussions(server, gameTime);
            perf.end(PerfCounters.Section.DISCUSSIONS, started);

            // The approach scan: one light cadence carrying both things a villager may say to somebody
            // walking past. Greeting and initiative are separately switchable, so the scan runs when
            // either is on and each half checks its own switch — a server that turned greetings off has
            // not thereby decided that a due promise should go unmentioned. Each player keeps the same
            // 40-tick period, but the players are spread across those 40 ticks (MaintenanceSchedule).
            if (McaConversationsConfig.COMMON.enableChatMode.get()
                    && (McaConversationsConfig.COMMON.chatModeGreetOnApproach.get()
                            || McaConversationsConfig.maxInitiativesPerVillagerPlayerDay() > 0)) {
                started = PerfCounters.start();
                GreetOnApproach.scan(server, player -> MaintenanceSchedule.playerDue(player, tick));
                perf.end(PerfCounters.Section.GREET_SCAN, started);
            }
            // Typed-chat conversations Townstead was told about, closed once their sticky window lapses
            // without a farewell (an unanswered greeting, a player who simply walked off).
            started = PerfCounters.start();
            dev.otectus.mcaconversations.compat.TownsteadDialogueTracking.sweep(
                    player -> MaintenanceSchedule.playerDue(player, tick),
                    (playerId, villagerId) -> dev.otectus.mcaconversations.chat.ChatModeDispatcher
                            .chatConversationLapsed(playerId, villagerId, gameTime));
            perf.end(PerfCounters.Section.TOWNSTEAD_SWEEP, started);

            // Townstead's event feed: listeners only invalidated and queued; the narrative half runs
            // here, a bounded number per tick, never inside Townstead's own tick.
            started = PerfCounters.start();
            dev.otectus.mcaconversations.compat.Townstead.pollSettings(server);
            dev.otectus.mcaconversations.compat.Townstead.drain(server, TOWNSTEAD_SIGNALS_PER_TICK);
            perf.end(PerfCounters.Section.TOWNSTEAD_DRAIN, started);

            // Court news rides its own cadence, deliberately not the gossip sweep's: a capital's chronicle
            // changes far less often than a village's marriages do, and the poll reads an optional mod.
            // Offset from the gossip phase, so the two never share a tick at their common default.
            int courtInterval = Math.max(1, McaConversationsConfig.COMMON.capitalNewsPollSeconds.get() * 20);
            if (MaintenanceSchedule.courtDue(tick, courtInterval)) {
                started = PerfCounters.start();
                CourtNewsPoller.tick(server);
                perf.end(PerfCounters.Section.COURT_POLL, started);
            }

            int interval = McaConversationsConfig.COMMON.gossipScanIntervalTicks.get();
            // Staggered Heartstead world-state sweep (loaded villagers near online players only).
            if (Math.floorMod(tick, 40L) == 17L) {
                dev.otectus.mcaconversations.social.heartstead.HeartsteadEventIngest.sweep(server, gameTime);
            }
            // Bounded Social Expansion sweep (online players only; never scans offline or chunks).
            int seInterval = Math.max(20, McaConversationsConfig.socialExpansionSyncIntervalTicks());
            if (Math.floorMod(tick, seInterval) == 7L) {
                dev.otectus.mcaconversations.social.socialexpansion.SocialExpansionEventIngest.sweep(server, gameTime);
            }
            if (MaintenanceSchedule.due(MaintenanceSchedule.Job.GOSSIP, tick, interval)) {
                started = PerfCounters.start();
                GossipDetectors.scan(server);
                perf.end(PerfCounters.Section.GOSSIP_SCAN, started);
            }
            if (MaintenanceSchedule.due(MaintenanceSchedule.Job.SESSION_SWEEP, tick, interval)) {
                started = PerfCounters.start();
                ConversationSessions.sweep(gameTime);
                perf.end(PerfCounters.Section.SESSION_SWEEP, started);
            }
            if (MaintenanceSchedule.due(MaintenanceSchedule.Job.RUMOURS, tick, interval)) {
                started = PerfCounters.start();
                spreadVillageTalk(server);
                perf.end(PerfCounters.Section.RUMOURS, started);
            }
            if (MaintenanceSchedule.due(MaintenanceSchedule.Job.STORE_PRUNE, tick, interval)) {
                started = PerfCounters.start();
                pruneExpiredDeaths(server, gameTime);
                perf.end(PerfCounters.Section.DEATH_PRUNE, started);
                started = PerfCounters.start();
                pruneStaleDispositions(server, gameTime);
                perf.end(PerfCounters.Section.PRUNE_DISPOSITION, started);
                started = PerfCounters.start();
                pruneStaleProgress(server, gameTime);
                perf.end(PerfCounters.Section.PRUNE_PROGRESS, started);
            }
            if (MaintenanceSchedule.due(MaintenanceSchedule.Job.HISTORY_PRUNE, tick, interval)) {
                started = PerfCounters.start();
                pruneLivingHistory(server);
                perf.end(PerfCounters.Section.PRUNE_HISTORY, started);
            }
        } finally {
            perf.endTick();
        }
    }

    /** Zero-chunk-ticket lookup of already-loaded villagers around online players and their village IDs. */
    private static java.util.Map<java.util.UUID, Integer> collectLoadedVillagerSettlements(
            net.minecraft.server.MinecraftServer server) {
        java.util.Map<java.util.UUID, Integer> out = new java.util.HashMap<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            net.minecraft.server.level.ServerLevel level = player.serverLevel();
            java.util.OptionalInt near = McaCompat.findNearestVillageId(level, player.blockPosition(), 64);
            if (near.isPresent()) {
                int villageId = near.getAsInt();
                for (Entity resident : McaCompat.loadedVillageResidents(level, villageId)) {
                    out.put(resident.getUUID(), villageId);
                }
            }
        }
        return out;
    }

    /** One resumable pass per store; each prune call examines one bounded batch (WP-D2). */
    private static final ResumableSweep<java.util.UUID> DISPOSITION_PRUNE = new ResumableSweep<>();
    private static final ResumableSweep<java.util.UUID> PROGRESS_PRUNE = new ResumableSweep<>();
    private static final ResumableSweep<java.util.UUID> HISTORY_PRUNE = new ResumableSweep<>();
    private static long dispositionPassStartedAt = Long.MIN_VALUE;
    private static long progressPassStartedAt = Long.MIN_VALUE;
    private static long historyPassDay = Long.MIN_VALUE;

    /** Forgets every pass in progress: a new world has different stores. */
    static void resetMaintenance() {
        DISPOSITION_PRUNE.reset();
        PROGRESS_PRUNE.reset();
        HISTORY_PRUNE.reset();
        dispositionPassStartedAt = Long.MIN_VALUE;
        progressPassStartedAt = Long.MIN_VALUE;
        historyPassDay = Long.MIN_VALUE;
        GossipDetectors.reset();
    }

    /**
     * The lifecycle tick: every live graphical discussion, judged once per tick (spec §4.3, §4.7).
     *
     * <p>Two things are asked of each one, and nothing else. Is its window still reporting itself —
     * because a graphical offer has no reading timeout, so the lease is the only thing that tells a
     * player who is reading from a client that crashed. And are the pair still close enough to be
     * talking, which since 1.7.1 means the configured continue distance with a grace band behind it
     * rather than a click failing silently at eight blocks.
     *
     * <p>Driven entirely from the presence index, which is a handful of UUIDs: no entity scan, no
     * area query, and at most one entity lookup per discussion. A server where nobody is talking to
     * anybody does no work here at all. Chat-frontend discussions are deliberately excluded — they
     * have no window to lease and their own radius and attention span already govern them.
     *
     * <p>The clock is server time, so a paused single-player world expires nothing: the tick that
     * would notice never runs.
     */
    private static void tickDiscussions(net.minecraft.server.MinecraftServer server, long gameTime) {
        java.util.List<ConversationHandle> handles = ConversationPresence.handles();
        if (handles.isEmpty()) {
            return;
        }
        ConversationDistancePolicy policy = ConversationDistancePolicy.configured();
        int leaseTicks = McaConversationsConfig.guiLeaseTicks();
        for (ConversationHandle handle : handles) {
            if (handle.frontend() != ConversationSession.Frontend.GUI) {
                continue;
            }
            try {
                CloseReason reason = judgeDiscussion(server, handle, policy, leaseTicks, gameTime);
                if (reason != null) {
                    ConversationLifecycle.terminate(handle, reason);
                    continue;
                }
                holdStill(server, handle, gameTime);
            } catch (Throwable t) {
                // A discussion that cannot be judged is not a discussion worth keeping a villager for.
                McaConversations.LOGGER.debug("conversation tick failed for {}; closing it", handle, t);
                ConversationLifecycle.terminate(handle, CloseReason.CONTAINED_ERROR);
            }
        }
    }

    /**
     * The stationary hold for one live graphical discussion, renewed for this tick (spec §5.2).
     *
     * <p>Here rather than in {@code VillagerAttention.tick} for two reasons. It is the only tick that
     * knows the discussion is still legitimate — judged a line earlier against distance, lease and
     * identity — and it runs whatever {@code enableChatMode} says, which is what makes a graphical
     * conversation hold its villager on a server with chat mode switched off.
     *
     * <p>The controller decides; this method only acts on a decision to end the discussion, because
     * ending one is the lifecycle's business and never the movement layer's.
     */
    private static void holdStill(net.minecraft.server.MinecraftServer server, ConversationHandle handle,
                                  long gameTime) {
        ServerPlayer player = server.getPlayerList().getPlayer(handle.playerId());
        if (player == null) {
            return;
        }
        Entity villager = player.serverLevel().getEntity(handle.villagerId());
        ConversationMovementController.Stance stance =
                ConversationMovementController.tickHold(handle, villager, player, gameTime);
        if (stance == ConversationMovementController.Stance.REVOKE_ATTACKED) {
            ConversationDanger.onAttacked(villager, handle.villagerId(), gameTime);
        } else if (stance == ConversationMovementController.Stance.REVOKE_DANGER) {
            ConversationDanger.onDanger(villager, handle.villagerId(), gameTime);
        }
    }

    /**
     * Why this discussion must end now, or null while it may go on.
     *
     * <p>Ordered most fundamental first, so an ending is reported as the thing that actually happened:
     * a player who logged out is disconnected rather than merely quiet, and a villager who is gone is
     * gone rather than far away. The lease is asked before the distance for the same reason — a
     * window that has stopped reporting itself is no longer a conversation to measure.
     */
    private static CloseReason judgeDiscussion(net.minecraft.server.MinecraftServer server,
                                               ConversationHandle handle,
                                               ConversationDistancePolicy policy,
                                               int leaseTicks, long gameTime) {
        ServerPlayer player = server.getPlayerList().getPlayer(handle.playerId());
        if (player == null || player.hasDisconnected()) {
            return CloseReason.DISCONNECTED;
        }
        if (!player.isAlive() || player.isSpectator()) {
            return CloseReason.PLAYER_LEFT;
        }
        Entity villager = player.serverLevel().getEntity(handle.villagerId());
        if (villager == null) {
            // Not in the player's level: either the pair are in different dimensions now, or the
            // villager has left the loaded world. Both end the discussion; they are told apart only
            // so the ending names what happened. Never force-load a chunk to keep a conversation.
            return elsewhere(server, player, handle.villagerId())
                    ? CloseReason.DIMENSION_CHANGED : CloseReason.ENTITY_UNLOADED;
        }
        if (!villager.isAlive()) {
            return CloseReason.SPEAKER_DEAD;
        }
        if (villager instanceof net.minecraft.world.entity.LivingEntity living && living.isSleeping()) {
            // Alive and here, but gone to bed: nobody is holding the other half of this conversation.
            return CloseReason.SPEAKER_UNAVAILABLE;
        }
        if (!dev.otectus.mcaconversations.compat.Townstead.canTalk(villager)) {
            return CloseReason.SPEAKER_UNAVAILABLE;
        }
        // Ownership can change mid-discussion (a Persona registers, a story is offered, a costume goes
        // on). Anything but a generic route ends this one, so neither the dialogue nor the stationary
        // hold below outlives it; only the one-tick readiness wait is let through.
        dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Decision owner =
                dev.otectus.mcaconversations.compat.policy.InteractionPolicy.evaluate(player, villager,
                        dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Surface.HOLD);
        if (owner.route() != dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Route.GENERIC
                && owner.reason() != dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Reason.LOADING) {
            return CloseReason.SPEAKER_UNAVAILABLE;
        }
        if (ConversationPresence.leaseExpired(handle, gameTime, leaseTicks)) {
            // The window is gone: dismissed without its close arriving, or a client that stopped.
            // Either way the villager is released without waiting for anybody to acknowledge it.
            return CloseReason.CLIENT_CLOSED;
        }
        ConversationDistancePolicy.Verdict verdict = policy.judge(player.distanceToSqr(villager),
                ConversationPresence.outsideSince(handle), gameTime);
        ConversationPresence.noteOutside(handle, verdict.outsideSince());
        return verdict.terminate() ? CloseReason.OUT_OF_RANGE : null;
    }

    /** Whether this villager is loaded in some level other than the player's. */
    private static boolean elsewhere(net.minecraft.server.MinecraftServer server, ServerPlayer player,
                                     java.util.UUID villagerId) {
        for (net.minecraft.server.level.ServerLevel level : server.getAllLevels()) {
            if (level != player.serverLevel() && level.getEntity(villagerId) != null) {
                return true;
            }
        }
        return false;
    }

    private static void pruneExpiredDeaths(net.minecraft.server.MinecraftServer server, long gameTime) {
        try {
            GossipSavedData gossip = GossipSavedData.get(server);
            for (java.util.UUID deadId : gossip.dueDeathPrunes(gameTime, GossipSavedData.DEATH_PRUNE_GRACE_TICKS)) {
                Entity live = findLiveVillager(server, deadId);
                if (live != null) {
                    GossipDetectors.onVillagerAlive(server, live);
                    continue;
                }
                if (gossip.cancelDeathPrune(deadId)) {
                    gossip.removeSnapshot(deadId);
                    dropDispositions(server, deadId);
                    dropProgress(server, deadId);
                    dropLivingHistory(server, deadId);
                    dropCourtAndAttention(server, deadId);
                    dev.otectus.mcaconversations.social.emotion.EmotionSavedData.get(server)
                            .removeVillager(deadId);
                    dev.otectus.mcaconversations.social.memory.SocialMemorySavedData.get(server)
                            .archiveMemorialAndRemoveVillager(deadId);
                    dev.otectus.mcaconversations.social.relationship.RelationshipSavedData.get(server)
                            .removeVillager(deadId);
                    dev.otectus.mcaconversations.social.ambition.AmbitionSavedData.get(server)
                            .removeVillager(deadId);
                    dev.otectus.mcaconversations.social.network.SocialNetworkSavedData.get(server)
                            .removeVillager(deadId);
                    dev.otectus.mcaconversations.social.group.GroupConversationManager
                            .leaveOrRemove(deadId);
                    dev.otectus.mcaconversations.social.journal.SocialLifeSavedData.get(server)
                            .onVillagerRemoved(deadId);
                    dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator
                            .onVillagerRemoved(deadId);
                }
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("deferred death prune failed; ignoring", t);
        }
    }

    private static Entity findLiveVillager(net.minecraft.server.MinecraftServer server, java.util.UUID id) {
        for (net.minecraft.server.level.ServerLevel level : server.getAllLevels()) {
            Entity candidate = level.getEntity(id);
            if (candidate != null && candidate.isAlive() && McaCompat.isMcaVillager(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    /**
     * Age-based disposition pruning, one bounded batch per call. A new pass starts at most once per
     * in-game hour; a pass in progress continues at every store phase until it has visited every
     * villager it started with (WP-D2).
     */
    private static void pruneStaleDispositions(net.minecraft.server.MinecraftServer server, long gameTime) {
        int staleDays = McaConversationsConfig.dispositionStaleDays();
        if (staleDays <= 0 || !McaConversationsConfig.COMMON.enableDispositions.get()) {
            return;
        }
        try {
            if (!DISPOSITION_PRUNE.inPass()) {
                if (!MaintenanceSchedule.storePassMayStart(gameTime, dispositionPassStartedAt)) {
                    return;
                }
                dispositionPassStartedAt = gameTime;
            }
            DispositionSavedData data = DispositionSavedData.get(server);
            java.util.List<java.util.UUID> batch = DISPOSITION_PRUNE.next(data::villagerIds,
                    MaintenanceSchedule.STORE_PRUNE_BATCH);
            PerfCounters.SERVER.count(PerfCounters.Count.PRUNE_VILLAGERS_EXAMINED, batch.size());
            data.pruneVillagers(batch, gameTime, staleDays * 24_000L);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("disposition prune failed; ignoring", t);
        }
    }

    /**
     * Age-based progress pruning, paced like the disposition prune. Uses the disposition stale-days
     * knob rather than adding a second one: both are "this pair has not spoken in a very long time"
     * and an operator should not have to reason about two numbers.
     */
    private static void pruneStaleProgress(net.minecraft.server.MinecraftServer server, long gameTime) {
        int staleDays = McaConversationsConfig.dispositionStaleDays();
        if (staleDays <= 0) {
            return;
        }
        try {
            if (!PROGRESS_PRUNE.inPass()) {
                if (!MaintenanceSchedule.storePassMayStart(gameTime, progressPassStartedAt)) {
                    return;
                }
                progressPassStartedAt = gameTime;
            }
            ProgressSavedData data = ProgressSavedData.get(server);
            java.util.List<java.util.UUID> batch = PROGRESS_PRUNE.next(data::villagerIds,
                    MaintenanceSchedule.STORE_PRUNE_BATCH);
            PerfCounters.SERVER.count(PerfCounters.Count.PRUNE_VILLAGERS_EXAMINED, batch.size());
            data.pruneVillagers(batch, gameTime, staleDays * 24_000L);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("progress prune failed; ignoring", t);
        }
    }

    /**
     * Expiry-based history pruning, one bounded batch per call.
     *
     * <p>Deliberately not a tick job of its own. §21.6 forbids a per-tick scan of history, and every
     * expiry rule it applies is day-granular, so a pass starts only when the in-game day has changed —
     * it used to run forty times a day over the whole store — and continues in batches until it has
     * visited every villager it started with. Durable history is never discarded by the pacing; what
     * expires is exactly what expired before.
     */
    private static void pruneLivingHistory(net.minecraft.server.MinecraftServer server) {
        try {
            // Histories are dated in world days; memories and the social network in business days.
            long today = dev.otectus.mcaconversations.util.WorldClock.gameDay(server);
            long businessDay = dev.otectus.mcaconversations.social.clock.SocialClockGovernor.businessDay(server);
            if (!HISTORY_PRUNE.inPass()) {
                if (today == historyPassDay) {
                    return;
                }
                historyPassDay = today;
                dev.otectus.mcaconversations.social.network.SocialNetworkSavedData.get(server)
                        .markStaleDormant(businessDay, 14L);
            }
            java.util.List<java.util.UUID> batch = HISTORY_PRUNE.next(
                    () -> dev.otectus.mcaconversations.history.History.villagerIds(server),
                    MaintenanceSchedule.HISTORY_PRUNE_BATCH);
            PerfCounters.SERVER.count(PerfCounters.Count.HISTORY_VILLAGERS_EXAMINED, batch.size());
            dev.otectus.mcaconversations.history.History.prune(server, today, batch);
            dev.otectus.mcaconversations.social.memory.SocialMemorySavedData.get(server).pruneExpired(businessDay);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("living-history prune failed; ignoring", t);
        }
    }

    /**
     * One pass of village talk, riding the same low-frequency cadence as everything else here.
     *
     * <p>Deliberately not a job of its own. §16.4 says propagation runs on the existing village sweep
     * or as a conversation consequence, and the sweep already runs at the right frequency: a story
     * moving between two neighbours is not urgent, and a pass every few thousand ticks is the point.
     */
    private static void spreadVillageTalk(net.minecraft.server.MinecraftServer server) {
        try {
            long today = dev.otectus.mcaconversations.util.WorldClock.gameDay(server);
            dev.otectus.mcaconversations.history.RumourPropagation.sweep(server, today);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("rumour sweep failed; ignoring", t);
        }
    }

    // --- Commands ----------------------------------------------------------------

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        ConversationsCommand.register(event.getDispatcher());
    }

    // --- Datapack listeners ------------------------------------------------------

    /**
     * Registers this mod's one content listener.
     *
     * <p>Eleven listeners used to be registered here, each publishing its own section at its own
     * moment. {@code ContentReloadCoordinator} stages all eleven plus the dialogue validation index
     * and publishes once, so a reload lands as one decision rather than eleven.
     *
     * <p>{@code HIGH} rather than the default: MCA registers its {@code Dialogues} listener at
     * {@code NORMAL} from its own mod constructor, and which of the two lands first in the NORMAL
     * list was decided by a parallel-construction race at startup
     * ({@code docs/RELOAD-TRANSACTION-BOUNDARY.md} §3.3). At {@code HIGH} this mod's listener is
     * always earlier in the reload list, so its verdict is known at the one moment MCA's map can
     * still be corrected.
     *
     * <p>MCA-independent — these are our own resources — so it attaches regardless of
     * {@link McaBridge#isAvailable()}; each loaded index is inert until its feature is on.
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        dev.otectus.mcaconversations.compat.RomanticExpansion.onReload();
        dev.otectus.mcaconversations.compat.SocialExpansion.onReload();
        event.addListener(dev.otectus.mcaconversations.conversation.ContentReloadCoordinator.begin());
    }

    /** Observe completion after MCA's NORMAL-priority listener has had its apply turn. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onAddReloadCompletionListener(AddReloadListenerEvent event) {
        event.addListener(dev.otectus.mcaconversations.conversation.ContentReloadCoordinator
                .completionListener());
    }
}
