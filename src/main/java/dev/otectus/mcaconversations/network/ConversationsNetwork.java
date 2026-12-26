package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.chat.ChatModeDispatcher;
import dev.otectus.mcaconversations.conversation.ChoiceSelectionService;
import dev.otectus.mcaconversations.conversation.CloseReason;
import dev.otectus.mcaconversations.conversation.ConversationLifecycle;
import dev.otectus.mcaconversations.conversation.ConversationPresence;
import dev.otectus.mcaconversations.conversation.ConversationSession;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * MCA: Conversations' strict client/server channel. Choice payloads carry only a revision and an
 * index; question and answer ids remain server-owned.
 *
 * <p>This is chat mode's one deviation from the "no new client code/packets" posture: typing state
 * simply does not exist server-side. The mod is already required on both sides (MCA dependency), so
 * strict protocol compatibility is correct — a 1.20 client cannot reach a 1.21 server anyway, and
 * no legacy decoder is needed.
 *
 * <p>Registration must happen from a {@code RegisterPayloadHandlersEvent} listener on the mod bus.
 * The 1.20.1 build registered its {@code SimpleChannel} straight from the mod constructor; doing the
 * equivalent late on NeoForge throws.
 */
public final class ConversationsNetwork {

    /**
     * Bumped from the Forge channel's {@code "1"}: the payload id, encoding and framing all changed
     * with the loader, so nothing on the old protocol could have talked to this anyway.
     */
    public static final String PROTOCOL = NetworkProtocol.version();

    private static volatile ChoicePacketSink sink = ChoicePacketSink.NONE;

    public static void installSink(ChoicePacketSink incoming) {
        sink = incoming == null ? ChoicePacketSink.NONE : incoming;
    }

    static ChoicePacketSink sink() { return sink; }

    private static volatile PresentationPacketSink presentationSink = PresentationPacketSink.NONE;

    /** Installs the physical client's expression and attention sink; client setup only. */
    public static void installPresentationSink(PresentationPacketSink incoming) {
        presentationSink = incoming == null ? PresentationPacketSink.NONE : incoming;
    }

    static PresentationPacketSink presentationSink() {
        return presentationSink;
    }

    private static volatile SocialPacketSink socialSink = SocialPacketSink.NONE;

    /** Installs the physical client's social journal/activity sink; client setup only. */
    public static void installSocialSink(SocialPacketSink incoming) {
        socialSink = incoming == null ? SocialPacketSink.NONE : incoming;
    }

    static SocialPacketSink socialSink() {
        return socialSink;
    }

    private static volatile DynamicAudiencePacketSink dynamicAudienceSink = DynamicAudiencePacketSink.NONE;

    /** Installs the physical client's dynamic governance audience sink; client setup only. */
    public static void installDynamicAudienceSink(DynamicAudiencePacketSink incoming) {
        dynamicAudienceSink = incoming == null ? DynamicAudiencePacketSink.NONE : incoming;
    }

    static DynamicAudiencePacketSink dynamicAudienceSink() {
        return dynamicAudienceSink;
    }

    private static final java.util.Set<String> WARNED_OVERSIZED_OFFERS =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    private ConversationsNetwork() {
    }

    /** Mod-bus listener; wired up in the {@link McaConversations} constructor. */
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(McaConversations.MOD_ID).versioned(PROTOCOL);
        registrar.playToServer(
                TypingStatusC2S.TYPE,
                TypingStatusC2S.STREAM_CODEC,
                ConversationsNetwork::handleTyping);
        registrar.playToClient(
                ChoiceOfferS2C.TYPE,
                ChoiceOfferS2C.STREAM_CODEC,
                ConversationsNetwork::handleOffer);
        registrar.playToClient(
                ChoiceClearS2C.TYPE,
                ChoiceClearS2C.STREAM_CODEC,
                ConversationsNetwork::handleClear);
        registrar.playToServer(
                ChoiceSelectC2S.TYPE,
                ChoiceSelectC2S.STREAM_CODEC,
                ConversationsNetwork::handleSelect);
        registrar.playToServer(ChoiceReturnC2S.TYPE, ChoiceReturnC2S.STREAM_CODEC,
                ConversationsNetwork::handleReturn);
        // Protocol 4: the discussion lifecycle itself. The registrar is versioned and the version is
        // an exact match, so an older client is refused at handshake rather than arriving here.
        registrar.playToClient(ConversationOpenedS2C.TYPE, ConversationOpenedS2C.STREAM_CODEC,
                ConversationsNetwork::handleOpened);
        registrar.playToClient(ConversationClosedS2C.TYPE, ConversationClosedS2C.STREAM_CODEC,
                ConversationsNetwork::handleClosed);
        registrar.playToClient(TownsteadSpecialActionsS2C.TYPE, TownsteadSpecialActionsS2C.STREAM_CODEC,
                ConversationsNetwork::handleTownsteadActions);
        registrar.playToClient(NativeNpcDialogueOpenS2C.TYPE, NativeNpcDialogueOpenS2C.STREAM_CODEC,
                ConversationsNetwork::handleNativeDialogueOpen);
        registrar.playToClient(NativeNpcDialogueCloseS2C.TYPE, NativeNpcDialogueCloseS2C.STREAM_CODEC,
                ConversationsNetwork::handleNativeDialogueClose);
        registrar.playToServer(NativeNpcDialogueSelectC2S.TYPE, NativeNpcDialogueSelectC2S.STREAM_CODEC,
                ConversationsNetwork::handleNativeDialogueSelect);
        // Protocol 9 (2.0.3): Townstead interaction routes. townstead_special_actions was reshaped into
        // the scoped route reply; this is the client's per-screen query that the reply answers.
        registrar.playToServer(InteractionRouteQueryC2S.TYPE, InteractionRouteQueryC2S.STREAM_CODEC,
                ConversationsNetwork::handleRouteQuery);
        registrar.playToServer(ConversationPresenceC2S.TYPE, ConversationPresenceC2S.STREAM_CODEC,
                ConversationsNetwork::handlePresence);
        registrar.playToServer(ConversationCloseC2S.TYPE, ConversationCloseC2S.STREAM_CODEC,
                ConversationsNetwork::handleClose);
        // Protocol 6 (1.8.3): villager expressions and attention signals. Same six messages, same
        // fields and order as the Forge channel's ids 9-14; the versioned registrar refuses an older peer.
        registrar.playToClient(ExpressionStartS2C.TYPE, ExpressionStartS2C.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> presentationSink.expressionStart(payload)));
        registrar.playToClient(ExpressionStopS2C.TYPE, ExpressionStopS2C.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> presentationSink.expressionStop(payload)));
        registrar.playToClient(AttentionSnapshotS2C.TYPE, AttentionSnapshotS2C.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> presentationSink.attentionSnapshot(payload)));
        registrar.playToClient(AttentionDeltaS2C.TYPE, AttentionDeltaS2C.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> presentationSink.attentionDelta(payload)));
        registrar.playToServer(PresentationCapabilitiesC2S.TYPE, PresentationCapabilitiesC2S.STREAM_CODEC,
                ConversationsNetwork::handleCapabilities);
        registrar.playToServer(AttentionSnoozeC2S.TYPE, AttentionSnoozeC2S.STREAM_CODEC,
                ConversationsNetwork::handleSnooze);
        // Protocol 7 (2.0.0): restrained social journal, group updates, initiatives, and shared activities.
        registrar.playToClient(OpenSocialJournalS2CPacket.TYPE, OpenSocialJournalS2CPacket.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> socialSink.openSocialJournal(payload)));
        registrar.playToClient(SocialJournalSyncS2CPacket.TYPE, SocialJournalSyncS2CPacket.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> socialSink.syncSocialJournal(payload)));
        registrar.playToServer(SocialJournalActionC2SPacket.TYPE, SocialJournalActionC2SPacket.STREAM_CODEC,
                ConversationsNetwork::handleSocialAction);
        registrar.playToClient(GroupConversationUpdateS2CPacket.TYPE, GroupConversationUpdateS2CPacket.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> socialSink.groupConversationUpdate(payload)));
        registrar.playToClient(SocialInitiativePromptS2CPacket.TYPE, SocialInitiativePromptS2CPacket.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> socialSink.socialInitiativePrompt(payload)));
        registrar.playToClient(SocialActivityHudS2CPacket.TYPE, SocialActivityHudS2CPacket.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> socialSink.socialActivityHud(payload)));
        registrar.playToClient(SocialRunecraftSyncS2CPacket.TYPE, SocialRunecraftSyncS2CPacket.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> socialSink.syncRunecraftSocial(payload)));
        // Protocol 11 (2.1.0): bounded dynamic conversational governance pages for MCA: Kingdoms 0.6.0+.
        registrar.playToClient(DynamicAudiencePageS2C.TYPE, DynamicAudiencePageS2C.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> dynamicAudienceSink.onPage(payload)));
        registrar.playToServer(DynamicAudienceSelectC2S.TYPE, DynamicAudienceSelectC2S.STREAM_CODEC,
                ConversationsNetwork::handleDynamicAudienceSelect);
        registrar.playToServer(DynamicAudienceActionC2S.TYPE, DynamicAudienceActionC2S.STREAM_CODEC,
                ConversationsNetwork::handleDynamicAudienceAction);
        registrar.playToClient(DynamicAudienceClearS2C.TYPE, DynamicAudienceClearS2C.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> dynamicAudienceSink.onClear(payload)));
    }

    private static void handleDynamicAudienceSelect(DynamicAudienceSelectC2S payload, IPayloadContext context) {
        try {
            context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer sender) {
                    dev.otectus.mcaconversations.conversation.DynamicAudienceService.handleSelect(sender, payload);
                }
            });
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("dynamic audience select handler failed; ignoring", t);
        }
    }

    private static void handleDynamicAudienceAction(DynamicAudienceActionC2S payload, IPayloadContext context) {
        try {
            context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer sender) {
                    dev.otectus.mcaconversations.conversation.DynamicAudienceService.handleAction(sender, payload);
                }
            });
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("dynamic audience action handler failed; ignoring", t);
        }
    }

    public static void sendDynamicAudiencePage(ServerPlayer player, DynamicAudiencePageS2C message) {
        if (player != null && message != null && !player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, message);
        }
    }

    public static void sendDynamicAudienceClear(ServerPlayer player, DynamicAudienceClearS2C message) {
        if (player != null && message != null && !player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, message);
        }
    }

    public static void sendDynamicAudienceSelect(DynamicAudienceSelectC2S message) {
        if (message != null) {
            PacketDistributor.sendToServer(message);
        }
    }

    public static void sendDynamicAudienceAction(DynamicAudienceActionC2S message) {
        if (message != null) {
            PacketDistributor.sendToServer(message);
        }
    }

    private static void handleSocialAction(SocialJournalActionC2SPacket payload, IPayloadContext context) {
        try {
            context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer sender) {
                    SocialJournalActionC2SPacket.executeServer(sender, payload);
                }
            });
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("social journal action handler failed; ignoring", t);
        }
    }

    /** A cosmetic hint from a client; never trusted for eligibility. A failure costs the hint only. */
    private static void handleCapabilities(PresentationCapabilitiesC2S payload, IPayloadContext context) {
        try {
            context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer sender) {
                    PresentationPreferences.record(sender.getUUID(), payload);
                }
            });
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("presentation capabilities handler failed; ignoring", t);
        }
    }

    /** "Remind me later" / "mute this villager": validated against the player's own current offer. */
    private static void handleSnooze(AttentionSnoozeC2S payload, IPayloadContext context) {
        try {
            context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer sender) {
                    dev.otectus.mcaconversations.attention.AttentionService.onSnoozeRequest(sender, payload.token(),
                            payload.mode() == AttentionSnoozeC2S.Mode.MUTE_VILLAGER);
                }
            });
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("attention snooze handler failed; ignoring", t);
        }
    }

    /** One expression start, to one recipient the director chose. */
    public static void sendExpressionStart(ServerPlayer player, ExpressionStartS2C message) {
        if (player != null && !player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, message);
        }
    }

    public static void sendOpenJournal(ServerPlayer player, OpenSocialJournalS2CPacket message) {
        if (player != null && !player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, message);
        }
    }

    public static void sendJournalSync(ServerPlayer player, SocialJournalSyncS2CPacket message) {
        if (player != null && !player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, message);
        }
    }

    public static void sendGroupUpdate(ServerPlayer player, GroupConversationUpdateS2CPacket message) {
        if (player != null && !player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, message);
        }
    }

    public static void sendSocialInitiative(ServerPlayer player, SocialInitiativePromptS2CPacket message) {
        if (player != null && !player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, message);
        }
    }

    public static void sendActivityHud(ServerPlayer player, SocialActivityHudS2CPacket message) {
        if (player != null && !player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, message);
        }
    }

    public static void sendRunecraftSync(ServerPlayer player, SocialRunecraftSyncS2CPacket message) {
        if (player != null && !player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, message);
        }
    }

    /** Client side: validated social journal / invitation / letter / activity action. */
    public static void sendSocialAction(SocialJournalActionC2SPacket message) {
        PacketDistributor.sendToServer(message);
    }

    public static void sendExpressionStop(ServerPlayer player, ExpressionStopS2C message) {
        if (player != null && !player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, message);
        }
    }

    public static void sendAttentionSnapshot(ServerPlayer player, AttentionSnapshotS2C message) {
        if (player != null && !player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, message);
        }
    }

    public static void sendAttentionDelta(ServerPlayer player, AttentionDeltaS2C message) {
        if (player != null && !player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, message);
        }
    }

    /** Client side: this client's presentation capabilities and its player's opt-outs. */
    public static void sendCapabilities(PresentationCapabilitiesC2S message) {
        PacketDistributor.sendToServer(message);
    }

    /** Client side: "remind me later" or "mute this villager's signals" for one current offer. */
    public static void sendSnooze(AttentionSnoozeC2S message) {
        PacketDistributor.sendToServer(message);
    }

    private static void handleOpened(ConversationOpenedS2C payload, IPayloadContext context) {
        context.enqueueWork(() -> sink.opened(payload));
    }

    private static void handleClosed(ConversationClosedS2C payload, IPayloadContext context) {
        context.enqueueWork(() -> sink.closed(payload));
    }

    private static void handleTownsteadActions(TownsteadSpecialActionsS2C payload, IPayloadContext context) {
        if (!payload.malformed()) {
            context.enqueueWork(() -> sink.townsteadActions(payload));
        }
    }

    private static void handleRouteQuery(InteractionRouteQueryC2S payload, IPayloadContext context) {
        try {
            context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer sender && payload.dimension() != null
                        && payload.runtimeId() >= 0 && payload.request() > 0) {
                    dev.otectus.mcaconversations.compat.TownsteadSpecialActions.onQuery(sender, payload.dimension(),
                            payload.subject(), payload.runtimeId(), payload.request());
                }
            });
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("interaction route query handler failed; ignoring", t);
        }
    }

    /** Client to server: one route query for the MCA screen that just opened. */
    public static void sendRouteQuery(InteractionRouteQueryC2S message) {
        if (message != null) {
            PacketDistributor.sendToServer(message);
        }
    }

    public static void sendTownsteadSpecialActions(ServerPlayer player, TownsteadSpecialActionsS2C message) {
        if (player != null && message != null && !player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, message);
        }
    }

    private static void handleNativeDialogueOpen(NativeNpcDialogueOpenS2C payload, IPayloadContext context) {
        context.enqueueWork(() -> sink.nativeDialogueOpen(payload));
    }

    private static void handleNativeDialogueClose(NativeNpcDialogueCloseS2C payload, IPayloadContext context) {
        context.enqueueWork(() -> sink.nativeDialogueClose(payload));
    }

    private static void handleNativeDialogueSelect(NativeNpcDialogueSelectC2S payload, IPayloadContext context) {
        try {
            context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer player) {
                    dev.otectus.mcaconversations.compat.supernatural.native_dialogue.NativeNpcDialogueService
                            .handleSelect(player, payload.sessionId(), payload.revision(),
                                    payload.choiceId(), payload.closeOnly());
                }
            });
        } catch (Throwable t) {
            McaConversations.LOGGER.warn("dropping malformed NativeNpcDialogueSelectC2S", t);
        }
    }

    public static void sendNativeDialogueOpen(ServerPlayer player, NativeNpcDialogueOpenS2C message) {
        if (player != null && message != null && !player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, message);
        }
    }

    public static void sendNativeDialogueClose(ServerPlayer player, NativeNpcDialogueCloseS2C message) {
        if (player != null && message != null && !player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, message);
        }
    }

    public static void sendNativeDialogueSelect(NativeNpcDialogueSelectC2S message) {
        PacketDistributor.sendToServer(message);
    }

    private static void handlePresence(ConversationPresenceC2S payload, IPayloadContext context) {
        try {
            context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer sender) {
                    ConversationPresence.heartbeat(sender.getUUID(), payload.handle().sessionId(),
                            payload.handle().villagerId(), sender.level().getGameTime());
                }
            });
        } catch (Throwable t) {
            // A lost heartbeat costs one cadence, never a disconnect.
            McaConversations.LOGGER.debug("conversation presence handler failed; ignoring", t);
        }
    }

    private static void handleClose(ConversationCloseC2S payload, IPayloadContext context) {
        try {
            context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer sender) {
                    ConversationLifecycle.terminateIfCurrent(sender.getUUID(),
                            payload.handle().sessionId(), payload.handle().villagerId(),
                            CloseReason.CLIENT_CLOSED);
                }
            });
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("conversation close handler failed; ignoring", t);
        }
    }

    /** The wire name of the discussion this player is in right now, or {@link ConversationRef#NONE}. */
    public static ConversationRef refFor(ServerPlayer player) {
        return player == null ? ConversationRef.NONE
                : ConversationRef.of(ConversationPresence.ofPlayer(player.getUUID()).orElse(null));
    }

    /** Announces an accepted discussion to the one player who is in it. */
    public static void sendOpened(ServerPlayer player, ConversationRef handle,
                                  ConversationSession.Frontend frontend) {
        if (player == null || player.hasDisconnected()) {
            return;
        }
        PacketDistributor.sendToPlayer(player, new ConversationOpenedS2C(handle, frontend));
        if (frontend == ConversationSession.Frontend.GUI && handle != null && handle.villagerId() != null) {
            net.minecraft.world.entity.Entity target = player.serverLevel().getEntity(handle.villagerId());
            // Unsolicited: may only invalidate a grant the client holds, never create one.
            dev.otectus.mcaconversations.compat.TownsteadSpecialActions.revokeIfOwned(player, target);
            dev.otectus.mcaconversations.conversation.DynamicAudienceService.onConversationOpened(player, handle, frontend);
        }
    }

    /**
     * Announces one discussion's ending. Best effort by design: a client that never receives this
     * loses nothing the server is waiting on, because no villager is held pending an acknowledgement.
     */
    public static void sendClosed(ServerPlayer player, ConversationRef handle, CloseReason reason) {
        if (player == null) {
            return;
        }
        dev.otectus.mcaconversations.conversation.DynamicAudienceService.onConversationClosed(
                player, handle, reason == null ? "closed" : reason.name().toLowerCase(java.util.Locale.ROOT));
        if (player.hasDisconnected()) {
            return;
        }
        PacketDistributor.sendToPlayer(player, new ConversationClosedS2C(handle, reason));
    }

    /**
     * NeoForge runs payload handlers on the main thread by default, which is the same guarantee the
     * old {@code ctx.enqueueWork(...)} wrapper provided.
     *
     * <p>Kept defensive on purpose: an exception escaping a NeoForge payload handler disconnects the
     * player, where the Forge {@code SimpleChannel} merely logged. A failed typing ping is never
     * worth kicking someone out of the game over.
     */
    private static void handleTyping(TypingStatusC2S payload, IPayloadContext context) {
        try {
            if (context.player() instanceof ServerPlayer sender) {
                ChatModeDispatcher.onTypingStatus(sender, payload.typing());
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("typing status handler failed; ignoring", t);
        }
    }

    private static void handleOffer(ChoiceOfferS2C payload, IPayloadContext context) {
        context.enqueueWork(() -> sink.offer(payload));
    }

    private static void handleClear(ChoiceClearS2C payload, IPayloadContext context) {
        context.enqueueWork(() -> sink.clear(payload));
    }

    private static void handleReturn(ChoiceReturnC2S payload, IPayloadContext context) {
        try {
            context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer sender) {
                    ChoiceSelectionService.returnToTopics(sender, payload.handle().sessionId(),
                            payload.revision(), payload.villagerId());
                }
            });
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("choice return handler failed; ignoring", t);
        }
    }

    private static void handleSelect(ChoiceSelectC2S payload, IPayloadContext context) {
        try {
            context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer sender) {
                    ChoiceSelectionService.select(sender, payload.handle().sessionId(),
                            payload.revision(), payload.absoluteIndex(), payload.villagerId());
                }
            });
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("choice select handler failed; ignoring", t);
        }
    }

    public static void sendOffer(ServerPlayer player, ChoiceOfferS2C offer) {
        if (player == null || player.hasDisconnected()) {
            return;
        }
        PacketDistributor.sendToPlayer(player, offer);
    }

    public static void clearOffer(ServerPlayer player, long revision, ChoiceClearS2C.Reason reason) {
        clearOffer(player, refFor(player), revision, reason);
    }

    /**
     * As above for a clear that belongs to a <em>named</em> discussion rather than the current one.
     *
     * <p>Refusing a straggler has to be addressed to the discussion the straggler came from: sending
     * it under the live handle would tell the client to retire the card the player is looking at,
     * which is exactly the bug the identity work exists to remove.
     */
    public static void clearOffer(ServerPlayer player, ConversationRef handle, long revision,
                                  ChoiceClearS2C.Reason reason) {
        if (player == null || player.hasDisconnected()) {
            return;
        }
        // An offer still held for the end of its turn is retired here too, or it would be sent after
        // the clear that was meant to retire it.
        dev.otectus.mcaconversations.conversation.OfferDispatch.cancel(player, revision);
        PacketDistributor.sendToPlayer(player, new ChoiceClearS2C(handle, revision, reason));
    }

    public static void warnOversizedOffer(String question, int count) {
        if (WARNED_OVERSIZED_OFFERS.size() < 128 && WARNED_OVERSIZED_OFFERS.add(question)) {
            McaConversations.LOGGER.warn(
                    "Question '{}' offered {} answers; numbered synchronization is disabled above {}",
                    question, count, ChoiceOfferS2C.MAX_CHOICES);
        }
    }
}
