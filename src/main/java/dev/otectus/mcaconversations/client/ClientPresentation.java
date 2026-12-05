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

    /** How far from the player a speaker is looked for when its line arrives; bubbles draw nearer than this. */
    static final double SPOKEN_LINE_LOOKUP = 48.0D;

    /**
     * A tagged villager line reached this client's chat log (from {@code ChatModeSpeech}, which located
     * it). With {@code [signals] spokenLineBubbles} on, its speaker's bubble shows it for a while. The
     * speaker is looked up once, here, among the entities this client already tracks; one that is not
     * loaded gets no bubble.
     */
    public static void spokenLine(dev.otectus.mcaconversations.conversation.UtteranceTag.Id id,
                                  net.minecraft.network.chat.Component line) {
        if (!McaConversationsConfig.spokenLineBubbles() || !SpokenLines.eligible(id)) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        int entityId = -1;
        for (net.minecraft.world.entity.Entity entity : minecraft.level.getEntities((net.minecraft.world.entity.Entity) null,
                minecraft.player.getBoundingBox().inflate(SPOKEN_LINE_LOOKUP),
                candidate -> id.speaker().equals(candidate.getUUID()))) {
            entityId = entity.getId();
            break;
        }
        SpokenLines.offer(id, line, entityId, ClientAttentionState.clientTick(), McaConversationsConfig.spokenLineTicks());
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
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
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
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            VillagerExpressionController.entityGone(event.getEntity());
            SpokenLines.forget(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        VillagerExpressionController.disconnected();
        ClientAttentionState.clear();
        SpokenLines.clear();
        sendCapabilities();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        VillagerExpressionController.disconnected();
        ClientAttentionState.clear();
        SpokenLines.clear();
        AttentionRenderer.forget();
        dev.otectus.mcaconversations.client.expression.TownsteadPoseRoute.forget();
    }

    @SubscribeEvent
    public static void onRespawnOrDimension(ClientPlayerNetworkEvent.Clone event) {
        // A respawn or a dimension change replaces the client level: nothing attached to the old one stays.
        VillagerExpressionController.clear();
        ClientAttentionState.clear();
        SpokenLines.clear();
        AttentionRenderer.forget();
        dev.otectus.mcaconversations.client.expression.TownsteadPoseRoute.forget();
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
