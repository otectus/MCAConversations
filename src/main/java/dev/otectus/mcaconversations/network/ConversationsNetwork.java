package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.chat.ChatModeDispatcher;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.Supplier;

/**
 * MCA: Conversations' strict client/server channel. Choice packets carry only a revision and an
 * index; question and answer ids remain server-owned.
 *
 * <p>This is chat mode's one deviation from the "no new client code/packets" posture: typing state
 * simply does not exist server-side. The mod is already required on both sides (MCA dependency), and
 * a client that never sends pings just gets no typing-attention — everything else works unchanged.
 */
public final class ConversationsNetwork {

    /**
     * The channel protocol, kept out of Java prose: it is a build property like every other version
     * string in this project, expanded into {@code mcaconversations-network.properties} by
     * {@code processResources}. The literal below is only the fallback for a classpath that somehow
     * has the classes without the resource, and it must stay in step with {@code gradle.properties}.
     */
    public static final String PROTOCOL = NetworkProtocol.version();
    private static final java.util.Set<String> WARNED_OVERSIZED_OFFERS =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(McaConversations.MOD_ID, "main"),
            () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    private static volatile ChoicePacketSink sink = ChoicePacketSink.NONE;
    private static volatile PresentationPacketSink presentationSink = PresentationPacketSink.NONE;
    private static volatile SocialPacketSink socialSink = SocialPacketSink.NONE;
    private static volatile DynamicAudiencePacketSink dynamicAudienceSink = DynamicAudiencePacketSink.NONE;

    private ConversationsNetwork() {
    }

    /**
     * Installs the physical client's packet sink. Called from client setup only; a dedicated server
     * never calls it and keeps {@link ChoicePacketSink#NONE}.
     */
    public static void installSink(ChoicePacketSink incoming) {
        sink = incoming == null ? ChoicePacketSink.NONE : incoming;
    }

    static ChoicePacketSink sink() {
        return sink;
    }

    /** Installs the physical client's expression and attention sink; client setup only. */
    public static void installPresentationSink(PresentationPacketSink incoming) {
        presentationSink = incoming == null ? PresentationPacketSink.NONE : incoming;
    }

    static PresentationPacketSink presentationSink() {
        return presentationSink;
    }

    /** Installs the physical client's social journal/activity sink; client setup only. */
    public static void installSocialSink(SocialPacketSink incoming) {
        socialSink = incoming == null ? SocialPacketSink.NONE : incoming;
    }

    static SocialPacketSink socialSink() {
        return socialSink;
    }

    /** Installs the physical client's dynamic governance audience sink; client setup only. */
    public static void installDynamicAudienceSink(DynamicAudiencePacketSink incoming) {
        dynamicAudienceSink = incoming == null ? DynamicAudiencePacketSink.NONE : incoming;
    }

    static DynamicAudiencePacketSink dynamicAudienceSink() {
        return dynamicAudienceSink;
    }

    public static void register() {
        CHANNEL.registerMessage(0, TypingStatusC2S.class,
                TypingStatusC2S::encode, TypingStatusC2S::decode, TypingStatusC2S::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, ChoiceOfferS2C.class,
                ChoiceOfferS2C::encode, ChoiceOfferS2C::decode, ChoiceOfferS2C::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(2, ChoiceClearS2C.class,
                ChoiceClearS2C::encode, ChoiceClearS2C::decode, ChoiceClearS2C::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(3, ChoiceSelectC2S.class,
                ChoiceSelectC2S::encode, ChoiceSelectC2S::decode, ChoiceSelectC2S::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(4, ChoiceReturnC2S.class,
                ChoiceReturnC2S::encode, ChoiceReturnC2S::decode, ChoiceReturnC2S::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        // Protocol 4: the discussion lifecycle itself. Ids are appended, never reused — the channel
        // demands exact protocol equality, so an old client is refused at handshake rather than
        // arriving here and being misread as one of the packets above.
        CHANNEL.registerMessage(5, ConversationOpenedS2C.class,
                ConversationOpenedS2C::encode, ConversationOpenedS2C::decode, ConversationOpenedS2C::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(6, ConversationClosedS2C.class,
                ConversationClosedS2C::encode, ConversationClosedS2C::decode, ConversationClosedS2C::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(7, ConversationPresenceC2S.class,
                ConversationPresenceC2S::encode, ConversationPresenceC2S::decode, ConversationPresenceC2S::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(8, ConversationCloseC2S.class,
                ConversationCloseC2S::encode, ConversationCloseC2S::decode, ConversationCloseC2S::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        // Protocol 6 (1.8.3): villager expressions and attention signals. Appended, never renumbered.
        CHANNEL.registerMessage(9, ExpressionStartS2C.class,
                ExpressionStartS2C::encode, ExpressionStartS2C::decode, ExpressionStartS2C::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(10, ExpressionStopS2C.class,
                ExpressionStopS2C::encode, ExpressionStopS2C::decode, ExpressionStopS2C::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(11, AttentionSnapshotS2C.class,
                AttentionSnapshotS2C::encode, AttentionSnapshotS2C::decode, AttentionSnapshotS2C::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(12, AttentionDeltaS2C.class,
                AttentionDeltaS2C::encode, AttentionDeltaS2C::decode, AttentionDeltaS2C::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(13, PresentationCapabilitiesC2S.class,
                PresentationCapabilitiesC2S::encode, PresentationCapabilitiesC2S::decode,
                PresentationCapabilitiesC2S::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(14, AttentionSnoozeC2S.class,
                AttentionSnoozeC2S::encode, AttentionSnoozeC2S::decode, AttentionSnoozeC2S::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        // Protocol 7 (2.0.0): restrained social journal, group updates, initiatives, and shared activities.
        CHANNEL.registerMessage(15, OpenSocialJournalS2CPacket.class,
                OpenSocialJournalS2CPacket::encode, OpenSocialJournalS2CPacket::decode, OpenSocialJournalS2CPacket::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(16, SocialJournalSyncS2CPacket.class,
                SocialJournalSyncS2CPacket::encode, SocialJournalSyncS2CPacket::decode, SocialJournalSyncS2CPacket::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(17, SocialJournalActionC2SPacket.class,
                SocialJournalActionC2SPacket::encode, SocialJournalActionC2SPacket::decode, SocialJournalActionC2SPacket::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(18, GroupConversationUpdateS2CPacket.class,
                GroupConversationUpdateS2CPacket::encode, GroupConversationUpdateS2CPacket::decode, GroupConversationUpdateS2CPacket::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(19, SocialInitiativePromptS2CPacket.class,
                SocialInitiativePromptS2CPacket::encode, SocialInitiativePromptS2CPacket::decode, SocialInitiativePromptS2CPacket::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(20, SocialActivityHudS2CPacket.class,
                SocialActivityHudS2CPacket::encode, SocialActivityHudS2CPacket::decode, SocialActivityHudS2CPacket::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(21, SocialRunecraftSyncS2CPacket.class,
                SocialRunecraftSyncS2CPacket::encode, SocialRunecraftSyncS2CPacket::decode, SocialRunecraftSyncS2CPacket::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        // Protocol 8 (2.0.3): Townstead special action handoffs and scoped native supernatural dialogue.
        CHANNEL.registerMessage(22, TownsteadSpecialActionsS2C.class,
                TownsteadSpecialActionsS2C::encode, TownsteadSpecialActionsS2C::decode, TownsteadSpecialActionsS2C::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(23, NativeNpcDialogueOpenS2C.class,
                NativeNpcDialogueOpenS2C::encode, NativeNpcDialogueOpenS2C::decode, NativeNpcDialogueOpenS2C::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(24, NativeNpcDialogueCloseS2C.class,
                NativeNpcDialogueCloseS2C::encode, NativeNpcDialogueCloseS2C::decode, NativeNpcDialogueCloseS2C::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(25, NativeNpcDialogueSelectC2S.class,
                NativeNpcDialogueSelectC2S::encode, NativeNpcDialogueSelectC2S::decode, NativeNpcDialogueSelectC2S::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        // Protocol 9 (2.0.3): Townstead interaction routes. ID 22 above was reshaped into the scoped
        // route reply; this is the client's per-screen query that the reply answers.
        CHANNEL.registerMessage(26, InteractionRouteQueryC2S.class,
                InteractionRouteQueryC2S::encode, InteractionRouteQueryC2S::decode, InteractionRouteQueryC2S::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        // Protocol 11 (2.1.0): bounded dynamic conversational governance audience (MCA: Kingdoms 0.6.0+).
        CHANNEL.registerMessage(27, DynamicAudiencePageS2C.class,
                DynamicAudiencePageS2C::encode, DynamicAudiencePageS2C::decode, DynamicAudiencePageS2C::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(28, DynamicAudienceSelectC2S.class,
                DynamicAudienceSelectC2S::encode, DynamicAudienceSelectC2S::decode, DynamicAudienceSelectC2S::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(29, DynamicAudienceActionC2S.class,
                DynamicAudienceActionC2S::encode, DynamicAudienceActionC2S::decode, DynamicAudienceActionC2S::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(30, DynamicAudienceClearS2C.class,
                DynamicAudienceClearS2C::encode, DynamicAudienceClearS2C::decode, DynamicAudienceClearS2C::handle,
                java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void sendOpenJournal(ServerPlayer player, OpenSocialJournalS2CPacket message) {
        if (player != null && !player.hasDisconnected()) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
        }
    }

    public static void sendJournalSync(ServerPlayer player, SocialJournalSyncS2CPacket message) {
        if (player != null && !player.hasDisconnected()) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
        }
    }

    public static void sendGroupUpdate(ServerPlayer player, GroupConversationUpdateS2CPacket message) {
        if (player != null && !player.hasDisconnected()) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
        }
    }

    public static void sendSocialInitiative(ServerPlayer player, SocialInitiativePromptS2CPacket message) {
        if (player != null && !player.hasDisconnected()) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
        }
    }

    public static void sendActivityHud(ServerPlayer player, SocialActivityHudS2CPacket message) {
        if (player != null && !player.hasDisconnected()) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
        }
    }

    public static void sendRunecraftSync(ServerPlayer player, SocialRunecraftSyncS2CPacket message) {
        if (player != null && !player.hasDisconnected()) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
        }
    }

    /** Client side: validated social journal / invitation / letter / activity action. */
    public static void sendSocialAction(SocialJournalActionC2SPacket message) {
        CHANNEL.sendToServer(message);
    }

    /** One expression start, to one recipient the director chose. */
    public static void sendExpressionStart(ServerPlayer player, ExpressionStartS2C message) {
        if (player != null && !player.hasDisconnected()) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
        }
    }

    public static void sendExpressionStop(ServerPlayer player, ExpressionStopS2C message) {
        if (player != null && !player.hasDisconnected()) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
        }
    }

    public static void sendAttentionSnapshot(ServerPlayer player, AttentionSnapshotS2C message) {
        if (player != null && !player.hasDisconnected()) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
        }
    }

    public static void sendAttentionDelta(ServerPlayer player, AttentionDeltaS2C message) {
        if (player != null && !player.hasDisconnected()) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
        }
    }

    /** Client side: this client's presentation capabilities and its player's opt-outs. */
    public static void sendCapabilities(PresentationCapabilitiesC2S message) {
        CHANNEL.sendToServer(message);
    }

    /** Client side: "remind me later" or "mute this villager's signals" for one current offer. */
    public static void sendSnooze(AttentionSnoozeC2S message) {
        CHANNEL.sendToServer(message);
    }

    /** The wire name of the discussion this player is in right now, or {@link ConversationRef#NONE}. */
    public static ConversationRef refFor(ServerPlayer player) {
        return player == null ? ConversationRef.NONE : ConversationRef.of(
                dev.otectus.mcaconversations.conversation.ConversationPresence
                        .ofPlayer(player.getUUID()).orElse(null));
    }

    public static void sendDynamicAudiencePage(ServerPlayer player, DynamicAudiencePageS2C message) {
        if (player != null && message != null && !player.hasDisconnected()) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
        }
    }

    public static void sendDynamicAudienceClear(ServerPlayer player, DynamicAudienceClearS2C message) {
        if (player != null && message != null && !player.hasDisconnected()) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
        }
    }

    public static void sendDynamicAudienceSelect(DynamicAudienceSelectC2S message) {
        if (message != null) {
            CHANNEL.sendToServer(message);
        }
    }

    public static void sendDynamicAudienceAction(DynamicAudienceActionC2S message) {
        if (message != null) {
            CHANNEL.sendToServer(message);
        }
    }

    /** Announces an accepted discussion to the one player who is in it. */
    public static void sendOpened(ServerPlayer player, ConversationRef handle,
                                  dev.otectus.mcaconversations.conversation.ConversationSession.Frontend frontend) {
        if (player == null || player.hasDisconnected()) {
            return;
        }
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new ConversationOpenedS2C(handle, frontend));
        if (frontend == dev.otectus.mcaconversations.conversation.ConversationSession.Frontend.GUI
                && handle != null && handle.villagerId() != null) {
            net.minecraft.world.entity.Entity target = player.serverLevel().getEntity(handle.villagerId());
            // Unsolicited: may only invalidate a grant the client holds, never create one.
            dev.otectus.mcaconversations.compat.TownsteadSpecialActions.revokeIfOwned(player, target);
            dev.otectus.mcaconversations.conversation.DynamicAudienceService.onConversationOpened(player, handle, frontend);
        }
    }

    /** Client to server: one route query for the MCA screen that just opened. */
    public static void sendRouteQuery(InteractionRouteQueryC2S message) {
        if (message != null) {
            CHANNEL.sendToServer(message);
        }
    }

    public static void sendTownsteadSpecialActions(ServerPlayer player, TownsteadSpecialActionsS2C message) {
        if (player != null && message != null && !player.hasDisconnected()) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
        }
    }

    public static void sendNativeDialogueOpen(ServerPlayer player, NativeNpcDialogueOpenS2C message) {
        if (player != null && message != null && !player.hasDisconnected()) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
        }
    }

    public static void sendNativeDialogueClose(ServerPlayer player, NativeNpcDialogueCloseS2C message) {
        if (player != null && message != null && !player.hasDisconnected()) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
        }
    }

    public static void sendNativeDialogueSelect(NativeNpcDialogueSelectC2S message) {
        if (message != null) {
            CHANNEL.sendToServer(message);
        }
    }

    /**
     * Announces one discussion's ending. Best effort by design: a client that never receives this
     * loses nothing the server is waiting on, because no villager is held pending an acknowledgement.
     */
    public static void sendClosed(ServerPlayer player, ConversationRef handle,
                                  dev.otectus.mcaconversations.conversation.CloseReason reason) {
        if (player == null) {
            return;
        }
        dev.otectus.mcaconversations.conversation.DynamicAudienceService.onConversationClosed(
                player, handle, reason == null ? "closed" : reason.name().toLowerCase(java.util.Locale.ROOT));
        if (player.hasDisconnected()) {
            return;
        }
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new ConversationClosedS2C(handle, reason));
    }

    public static void sendOffer(ServerPlayer player, ChoiceOfferS2C offer) {
        if (player == null || player.hasDisconnected()) {
            return;
        }
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), offer);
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
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new ChoiceClearS2C(handle, revision, reason));
    }

    public static void warnOversizedOffer(String question, int count) {
        if (WARNED_OVERSIZED_OFFERS.size() < 128 && WARNED_OVERSIZED_OFFERS.add(question)) {
            McaConversations.LOGGER.warn(
                    "Question '{}' offered {} answers; numbered synchronization is disabled above {}",
                    question, count, ChoiceOfferS2C.MAX_CHOICES);
        }
    }

    /** {@code typing=true} while the chat screen is open (re-pinged ~1/s); {@code false} on close. */
    public record TypingStatusC2S(boolean typing) {

        static void encode(TypingStatusC2S msg, FriendlyByteBuf buf) {
            buf.writeBoolean(msg.typing);
        }

        static TypingStatusC2S decode(FriendlyByteBuf buf) {
            return new TypingStatusC2S(buf.readBoolean());
        }

        static void handle(TypingStatusC2S msg, Supplier<NetworkEvent.Context> ctx) {
            NetworkEvent.Context context = ctx.get();
            context.enqueueWork(() -> {
                ServerPlayer sender = context.getSender();
                if (sender != null) {
                    ChatModeDispatcher.onTypingStatus(sender, msg.typing());
                }
            });
            context.setPacketHandled(true);
        }
    }
}
