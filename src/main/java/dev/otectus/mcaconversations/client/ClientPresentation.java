package dev.otectus.mcaconversations.client;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.client.attention.AttentionRenderer;
import dev.otectus.mcaconversations.client.attention.ClientAttentionState;
import dev.otectus.mcaconversations.client.attention.SpokenLines;
import dev.otectus.mcaconversations.client.expression.AnimationAssets;
import dev.otectus.mcaconversations.client.expression.McaPoseAdapter;
import dev.otectus.mcaconversations.client.expression.VillagerExpressionController;
import dev.otectus.mcaconversations.network.AttentionDeltaS2C;
import dev.otectus.mcaconversations.network.AttentionEntry;
import dev.otectus.mcaconversations.network.AttentionSnapshotS2C;
import dev.otectus.mcaconversations.network.AttentionSnoozeC2S;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import dev.otectus.mcaconversations.network.ExpressionStartS2C;
import dev.otectus.mcaconversations.network.ExpressionStopS2C;
import dev.otectus.mcaconversations.network.PresentationCapabilitiesC2S;
import dev.otectus.mcaconversations.network.PresentationPacketSink;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.util.Optional;
import java.util.UUID;

/**
 * The physical client's half of expressions and attention signals (handoff §6, §8): the packet sink, the
 * per-tick advance, the render hooks, cleanup on every boundary that invalidates client state, and the
 * capability hint the server uses to skip what this client will not draw.
 *
 * <p>Client-only by construction ({@code value = Dist.CLIENT}); nothing in common code names it.
 */
@EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT)
public final class ClientPresentation implements PresentationPacketSink {

    public static final ClientPresentation INSTANCE = new ClientPresentation();

    private ClientPresentation() {
    }

    // --- the sink ---------------------------------------------------------------------------------

    @Override
    public void expressionStart(ExpressionStartS2C message) {
        VillagerExpressionController.start(message);
    }

    @Override
    public void expressionStop(ExpressionStopS2C message) {
        VillagerExpressionController.stop(message);
    }

    @Override
    public void attentionSnapshot(AttentionSnapshotS2C message) {
        ClientAttentionState.snapshot(message);
    }

    @Override
    public void attentionDelta(AttentionDeltaS2C message) {
        ClientAttentionState.delta(message);
    }

    // --- hints and preferences --------------------------------------------------------------------

    /** Tells the server what this client draws. Safe to call any time; a no-op off a connection. */
    public static void sendCapabilities() {
        try {
            if (Minecraft.getInstance().getConnection() == null) {
                return;
            }
            ConversationsNetwork.sendCapabilities(new PresentationCapabilitiesC2S(PresentationCapabilitiesC2S.REVISION,
                    AnimationAssets.current().digest(), McaConversationsConfig.gestureAmplitude() > 0.0F,
                    McaConversationsConfig.attentionBubbles()));
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("could not send presentation capabilities", t);
        }
    }

    /** The current partner's signal, for the menu entry and the preference rows. */
    public static Optional<AttentionEntry> partnerSignal(UUID villager) {
        return ClientAttentionState.entry(villager);
    }

    /**
     * A tagged villager line reached this client's chat log (from {@code VillagerChatInterceptor}).
     * With {@code [signals] spokenLineBubbles} on, its speaker's bubble shows it for a while. The
     * speaker is looked up once, here, among the entities this client already tracks; one that is not
     * loaded gets no bubble.
     */
    public static boolean spokenLine(dev.otectus.mcaconversations.conversation.UtteranceTag.Id id,
                                     net.minecraft.network.chat.Component line) {
        if (!McaConversationsConfig.spokenLineBubbles() || !SpokenLines.eligible(id)) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return false;
        }
        int entityId = findEntityId(minecraft.level, id.speaker());
        if (entityId < 0) {
            return false;
        }
        int ticks = SpokenLines.durationTicks(McaConversationsConfig.spokenLineTicks(), line);
        return SpokenLines.offer(id, line, entityId, ClientAttentionState.clientTick(), ticks);
    }

    /**
     * Routes an intercepted MCA Reborn, Townstead, or external add-on villager line into the
     * speaker's overhead bubble when {@code [signals] spokenLineBubbles} is enabled. Preserves
     * existing {@link dev.otectus.mcaconversations.conversation.UtteranceTag} identity when present.
     */
    public static boolean spokenExternalOrTaggedLine(UUID speaker, net.minecraft.network.chat.Component line) {
        if (!McaConversationsConfig.spokenLineBubbles() || speaker == null || line == null) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return false;
        }
        int entityId = findEntityId(minecraft.level, speaker);
        if (entityId < 0) {
            return false;
        }
        int ticks = SpokenLines.durationTicks(McaConversationsConfig.spokenLineTicks(), line);
        Optional<dev.otectus.mcaconversations.conversation.UtteranceTag.Located> located =
                dev.otectus.mcaconversations.conversation.UtteranceTag.locate(line);
        if (located.isPresent()
                && located.get().id().kind() == dev.otectus.mcaconversations.conversation.UtteranceTag.Kind.NPC_LINE) {
            dev.otectus.mcaconversations.conversation.UtteranceTag.Id orig = located.get().id();
            dev.otectus.mcaconversations.conversation.UtteranceTag.Id resolved = orig.speaker() != null ? orig
                    : new dev.otectus.mcaconversations.conversation.UtteranceTag.Id(
                            orig.identity(), orig.seq(), orig.kind(), speaker);
            return SpokenLines.offer(resolved, located.get().carrier(), entityId,
                    ClientAttentionState.clientTick(), ticks);
        }
        return SpokenLines.offerExternal(speaker, line, entityId, ClientAttentionState.clientTick(), ticks);
    }

    private static final int MAX_ENTITY_ID_CACHE = 512;
    private static final java.util.Map<UUID, Integer> ENTITY_ID_CACHE =
            new java.util.LinkedHashMap<>(64, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<UUID, Integer> eldest) {
                    return size() > MAX_ENTITY_ID_CACHE;
                }
            };

    /**
     * O(1)-cached lookup of a client-loaded entity by UUID, validated via {@code level.getEntity(id)}
     * and falling back to scanning {@code entitiesForRendering()} only on cache miss or ID reuse.
     */
    @javax.annotation.Nullable
    public static net.minecraft.world.entity.Entity findLoadedEntity(
            @javax.annotation.Nullable net.minecraft.client.multiplayer.ClientLevel level,
            @javax.annotation.Nullable UUID speaker) {
        if (level == null || speaker == null) {
            return null;
        }
        Integer cachedId = ENTITY_ID_CACHE.get(speaker);
        if (cachedId != null) {
            net.minecraft.world.entity.Entity cached = level.getEntity(cachedId);
            if (cached != null && speaker.equals(cached.getUUID())) {
                return cached;
            }
            ENTITY_ID_CACHE.remove(speaker);
        }
        for (net.minecraft.world.entity.Entity entity : level.entitiesForRendering()) {
            if (speaker.equals(entity.getUUID())) {
                ENTITY_ID_CACHE.put(speaker, entity.getId());
                return entity;
            }
        }
        return null;
    }

    private static int findEntityId(net.minecraft.client.multiplayer.ClientLevel level, UUID speaker) {
        net.minecraft.world.entity.Entity entity = findLoadedEntity(level, speaker);
        return entity == null ? -1 : entity.getId();
    }

    /** "Remind me later" (or, with {@code mute}, "stop showing this villager's signals") for one villager. */
    public static boolean snooze(UUID villager, boolean mute) {
        Optional<AttentionEntry> entry = ClientAttentionState.entry(villager);
        if (entry.isEmpty() || Minecraft.getInstance().getConnection() == null) {
            return false;
        }
        ConversationsNetwork.sendSnooze(new AttentionSnoozeC2S(entry.get().token(),
                mute ? AttentionSnoozeC2S.Mode.MUTE_VILLAGER : AttentionSnoozeC2S.Mode.SNOOZE));
        return true;
    }

    // --- events -----------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        // Post replaces the old TickEvent.ClientTickEvent + phase == END guard.
        VillagerExpressionController.tick();
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null) {
            ClientAttentionState.tick(minecraft.level.getGameTime());
            if (McaConversationsConfig.spokenLineBubbles()) {
                SpokenLines.tick(ClientAttentionState.clientTick());
            } else if (SpokenLines.size() > 0) {
                SpokenLines.clear();
            }
        }
        dev.otectus.mcaconversations.client.speech.VillagerChatInterceptor.clearPending();
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        // Render in AFTER_PARTICLES (post-translucent/deferred phase) so shader packs, water, and entity batches are clean.
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            try {
                // NeoForge 21.1 hands over the frame's DeltaTracker; entities are drawn with the running partial tick.
                AttentionRenderer.render(event.getPoseStack(), event.getCamera(),
                        event.getPartialTick().getGameTimeDeltaPartialTick(true));
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("attention bubble render failed this frame", t);
            }
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            McaPoseAdapter.restoreAll();
        }
    }

    /** Whatever a gesture changed on a shared model is put back as soon as the entity's render ends. */
    @SubscribeEvent
    public static void onRenderLivingPost(RenderLivingEvent.Post<?, ?> event) {
        if (event.getRenderer().getModel() instanceof HumanoidModel<?> model) {
            McaPoseAdapter.restore(model);
        }
        dev.otectus.mcaconversations.client.expression.TownsteadPoseRoute.clearFrameRefs();
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            ENTITY_ID_CACHE.remove(event.getEntity().getUUID());
            VillagerExpressionController.entityGone(event.getEntity());
            SpokenLines.forget(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        ENTITY_ID_CACHE.clear();
        VillagerExpressionController.disconnected();
        ClientAttentionState.clear();
        SpokenLines.clear();
        dev.otectus.mcaconversations.client.speech.VillagerChatInterceptor.clearPending();
        sendCapabilities();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ENTITY_ID_CACHE.clear();
        VillagerExpressionController.disconnected();
        ClientAttentionState.clear();
        SpokenLines.clear();
        dev.otectus.mcaconversations.client.speech.VillagerChatInterceptor.clearPending();
        AttentionRenderer.forget();
        dev.otectus.mcaconversations.client.expression.TownsteadPoseRoute.forget();
        dev.otectus.mcaconversations.client.heartstead.HeartsteadPoseRoute.forget();
        dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge.forget();
        dev.otectus.mcaconversations.client.townstead.TownsteadSpecialActionsClient.clear();
        dev.otectus.mcaconversations.client.townstead.TownsteadDialogueGuiOverride.clearSessionState();
        dev.otectus.mcaconversations.client.townstead.RpgDialogueHudCoordinator.reset();
        dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages.onDisconnected();
        dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState.clear();
        dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicHudSuppressor.clear();
    }

    @SubscribeEvent
    public static void onRespawnOrDimension(ClientPlayerNetworkEvent.Clone event) {
        // A respawn or a dimension change replaces the client level: nothing attached to the old one stays.
        ENTITY_ID_CACHE.clear();
        VillagerExpressionController.clear();
        ClientAttentionState.clear();
        SpokenLines.clear();
        dev.otectus.mcaconversations.client.speech.VillagerChatInterceptor.clearPending();
        AttentionRenderer.forget();
        dev.otectus.mcaconversations.client.expression.TownsteadPoseRoute.forget();
        dev.otectus.mcaconversations.client.heartstead.HeartsteadPoseRoute.forget();
        dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge.forget();
        dev.otectus.mcaconversations.client.townstead.TownsteadSpecialActionsClient.clear();
        dev.otectus.mcaconversations.client.townstead.TownsteadDialogueGuiOverride.clearSessionState();
        dev.otectus.mcaconversations.client.townstead.RpgDialogueHudCoordinator.reset();
        dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages.onDisconnected();
        dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState.clear();
        dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicHudSuppressor.clear();
    }

    /** MOD bus: the clip registry rebuilds with every client resource reload. */
    @EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        private Setup() {
        }

        @SubscribeEvent
        public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener(AnimationAssets.INSTANCE);
        }
    }
}
