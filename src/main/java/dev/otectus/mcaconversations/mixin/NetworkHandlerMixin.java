package dev.otectus.mcaconversations.mixin;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.chat.ChatModeSession;
import dev.otectus.mcaconversations.compat.mca.McaHandles;
import dev.otectus.mcaconversations.conversation.ConversationHandle;
import dev.otectus.mcaconversations.conversation.ConversationSessions;
import dev.otectus.mcaconversations.conversation.ConversationSession;
import dev.otectus.mcaconversations.conversation.InteractionBoundary;
import dev.otectus.mcaconversations.conversation.NativeGuiIntegration;
import dev.otectus.mcaconversations.conversation.OfferDispatch;
import dev.otectus.mcaconversations.conversation.UtteranceStamp;
import dev.otectus.mcaconversations.network.ChoiceClearS2C;
import dev.otectus.mcaconversations.network.ChoiceOfferS2C;
import dev.otectus.mcaconversations.network.ConversationRef;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

/**
 * Chat mode's one delivery-redirection hook. MCA's {@code say}/{@code next} dialogue actions deliver
 * villager lines and question prompts as S2C GUI payloads through {@code Network.sendToPlayer};
 * with no interact screen open they are useless to the client. While a {@link ChatModeSession} redirect
 * scope is open for the target player, this converts those payloads into chat instead and cancels the
 * send. Every other payload (gift responses, village payloads, and all dialogue payloads when no scope is
 * open) passes through byte-identical.
 *
 * <p><b>One target, given as a string.</b> MCA's classes moved from {@code net.mca.*} to
 * {@code net.conczin.mca.*} in 7.7.1-alpha.1, and on 1.21.1 the {@code cobalt.network}
 * {@code NetworkHandler}/{@code Message} pair became {@code network.Network}/{@code HandleablePayload}.
 * Naming the target as a string rather than a class literal is what keeps the MCA jar off this mod's
 * compile classpath; {@link Pseudo} keeps an unmatched target from being an error. It does not stop
 * Mixin looking it up, and that lookup logs a {@code WARN Error loading class} indistinguishable from a
 * real breakage in a bug report; {@code compat.MixinTargetPlugin} skips a target the MCA jar lacks
 * before the lookup.
 *
 * <p><b>Why {@link Coerce}.</b> The target parameter is MCA's {@code HandleablePayload}, whose package
 * is exactly what varies, so it cannot be named here. {@code @Coerce} lets the handler declare a
 * supertype — {@code Object} — and Mixin inserts the cast; {@code McaHandles} then identifies the
 * payload by a {@link Class} resolved from the probed root.
 *
 * <p><b>It is also the interaction boundary.</b> A graphical dialogue payload is the earliest point
 * at which this mod can see both that MCA accepted an interaction and which villager it accepted;
 * {@link InteractionBoundary} mints the discussion's handle there, so the offer it records names a
 * real villager instead of {@code null}.
 *
 * <p><b>And where lines get their identity</b> (protocol 5). In a managed graphical discussion,
 * one of MCA's own single-line packets — a page prompt, a native {@code say} — is re-sent carrying
 * its utterance tag and the untagged original is cancelled; lines this mod says are tagged where they
 * are written and pass through untouched. Offers are handed to {@link OfferDispatch}, which holds them
 * to the end of a turn this mod drives so each one names the line it belongs to.
 *
 * <p>{@code remap = false}: MCA's own method. {@code require = 0} (config default): if MCA reshapes
 * {@code sendToPlayer} the injection silently no-ops, {@code ChatModeSession.redirectionAvailable()}
 * stays false, and chat mode degrades gracefully. Any runtime failure falls through to normal delivery.
 */
@Pseudo
@Mixin(targets = "net.conczin.mca.network.Network", remap = false)
public abstract class NetworkHandlerMixin {

    @Inject(method = "sendToPlayer", at = @At("HEAD"), cancellable = true, require = 0)
    private static void mcaconversations$redirectDialogueToChat(@Coerce Object message, ServerPlayer player,
                                                               CallbackInfo ci) {
        // Minting an offer stamps it with a generation, and the same packet decides which answers
        // the player will be able to submit. Both come from one captured bundle.
        try (dev.otectus.mcaconversations.conversation.ContentOperation ignored =
                     dev.otectus.mcaconversations.conversation.ContentOperation.open()) {
            ChatModeSession.markRedirectInstalled();
            if (McaHandles.isQuestionResponse(message)) {
                dev.otectus.mcaconversations.conversation.TalkOpening.noteSent();
                // questionText() re-parses the line out of JSON, so ask whether we are redirecting
                // before paying for it: with no scope open this fires for every GUI dialogue packet.
                if (ChatModeSession.activeFor(player)
                        && ChatModeSession.deliverQuestion(player, McaHandles.questionText(message),
                                McaHandles.isSilentQuestion(message))) {
                    ci.cancel();
                } else if (!NativeGuiIntegration.isSendingSideReply()
                        && UtteranceStamp.restampQuestion(player, message)) {
                    // MCA's own line in a managed discussion, already re-sent carrying its utterance
                    // tag; the untagged original must not follow it.
                    ci.cancel();
                }
            } else if (McaHandles.isDialogueResponse(message)) {
                dev.otectus.mcaconversations.conversation.TalkOpening.noteSent();
                // Record what the player was actually offered for BOTH frontends. This payload is the
                // only place the constraint-filtered answer list exists, and knowing it is what lets
                // the submission validator reject an answer that was never on screen.
                boolean chat = ChatModeSession.activeFor(player);
                // Ownership is settled before anything is claimed: the speaker MCA names is resolved
                // and the interaction policy consulted BEFORE a discussion is begun, a handle taken
                // over, a rate limit charged or an offer recorded. A page Townstead owns (a Persona,
                // a story, a costume, or an actor that cannot yet be told apart) passes through to
                // its owner untouched, and any generic discussion this player still held with that
                // villager is ended by its exact handle.
                net.minecraft.world.entity.Entity responder = chat
                        ? resolveChatSpeaker(player)
                        : InteractionBoundary.resolveInteracting(player).orElse(null);
                if (responder == null
                        || !dev.otectus.mcaconversations.compat.TownsteadStoryPolicy.genericAllowed(responder, player,
                                dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Surface.OPEN)) {
                    if (responder != null) {
                        InteractionBoundary.withdraw(player, responder.getUUID());
                    }
                    // No generic offer exists for this page, so no generic selection can consume it.
                    // A graphical page continues to MCA's (or the owner's) own screen; a typed-chat
                    // page has no screen to reach, so it is dropped rather than leaked as a GUI.
                    if (chat) {
                        ci.cancel();
                    }
                    return;
                }
                // A graphical offer's villager is MCA's answer, not a guess and not a null. This is
                // also where a graphical discussion is accepted: it is the first moment the server
                // both knows MCA took the interaction and has something to put on the screen.
                ConversationHandle handle = chat ? null
                        : InteractionBoundary.beginGui(player, responder).orElse(null);
                if (!chat && handle == null) {
                    // No handle, no offer: a graphical page is never recorded against a null speaker.
                    return;
                }
                UUID speaker = chat ? ChatModeSession.activeVillagerId(player) : handle.villagerId();
                ConversationSession.ChoiceOffer offer = ConversationSessions.recordOffer(
                        player.getUUID(), speaker,
                        McaHandles.responseQuestion(message), McaHandles.responseAnswers(message),
                        chat ? ConversationSession.Frontend.CHAT : ConversationSession.Frontend.GUI,
                        player.level().getGameTime());
                // A category whose every topic this pair has finished gets one villager line saying
                // so; the page itself still carries its back answer, so it is never an empty menu.
                if (speaker != null) {
                    net.minecraft.world.entity.Entity villager = player.serverLevel().getEntity(speaker);
                    ConversationSessions.raw(player.getUUID()).ifPresent(session ->
                            dev.otectus.mcaconversations.conversation.TopicExhaustion.onPageOffered(
                                    villager, player, session, offer.questionId(), offer.answerIds()));
                }
                ConversationRef ref = handle == null
                        ? ConversationsNetwork.refFor(player) : ConversationRef.of(handle);
                if (offer.answerIds().size() <= ChoiceOfferS2C.MAX_CHOICES) {
                    if (offer.answerIds().isEmpty()) {
                        ConversationsNetwork.clearOffer(player, ref, offer.revision(),
                                ChoiceClearS2C.Reason.NONE);
                    } else {
                        // Held to the end of the turn when this mod is driving one, so the offer can
                        // name the line the turn ends on (MCA sends the page prompt after this packet).
                        OfferDispatch.offer(player, ref, offer);
                    }
                } else {
                    ConversationsNetwork.clearOffer(player, ref, offer.revision(),
                            ChoiceClearS2C.Reason.NONE);
                    ConversationsNetwork.warnOversizedOffer(offer.questionId(), offer.answerIds().size());
                }
                if (chat) {
                    ci.cancel();
                }
            } else if (McaHandles.isAnalysisResults(message)) {
                if (ChatModeSession.swallowAnalysis(player)) {
                    ci.cancel();
                }
            } else if (McaHandles.isVillagerMessage(message)) {
                dev.otectus.mcaconversations.conversation.TalkOpening.noteSent();
                if (NativeGuiIntegration.redirectVillagerMessageToGui(player, message)) {
                    ci.cancel();
                }
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("chat-mode delivery redirect failed; passing packet through", t);
        }
    }

    /** Client side: the one place that shows a Talk request really left, whoever pressed the button. */
    @Inject(method = "sendToServer", at = @At("HEAD"), require = 0)
    private static void mcaconversations$noteTalkRequest(@Coerce Object message, CallbackInfo ci) {
        dev.otectus.mcaconversations.conversation.TalkInitDispatch.onSendToServer(message);
    }

    @org.spongepowered.asm.mixin.Unique
    @javax.annotation.Nullable
    private static net.minecraft.world.entity.Entity resolveChatSpeaker(ServerPlayer player) {
        UUID id = ChatModeSession.activeVillagerId(player);
        return id == null ? null : player.serverLevel().getEntity(id);
    }
}
