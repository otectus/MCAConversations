package dev.otectus.mcaconversations.mixin;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge;
import dev.otectus.mcaconversations.conversation.ChoiceSelectionService;
import dev.otectus.mcaconversations.conversation.ConversationGuard;
import dev.otectus.mcaconversations.conversation.ConversationSession;
import dev.otectus.mcaconversations.conversation.ConversationSessions;
import dev.otectus.mcaconversations.conversation.NativeGuiIntegration;
import dev.otectus.mcaconversations.conversation.TopicGate;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

/**
 * Validates GUI dialogue submissions for this mod's own questions before MCA acts on them.
 *
 * <p>MCA's {@code receive} resolves the villager by UUID out of the player's level and calls
 * {@code selectAnswer} — no distance check, no open-screen check, no constraint re-check, no replay
 * protection (verified byte-identical in MCA 7.6.20 and 7.7.0-beta.2). A crafted or duplicated
 * client packet can therefore drive any question/answer pair against any villager in the level. That
 * is cheap today and expensive once an answer can set a one-shot milestone.
 *
 * <p>Scope is deliberately tiny: {@link ConversationGuard} judges only questions whose id starts with
 * {@code conversations}, and every native MCA question returns immediately. Nothing about MCA's own
 * dialogue semantics changes for anyone else.
 *
 * <p>{@code remap = false}: MCA's own method. {@code require = 0} (config default): if MCA ever
 * reshapes this class the injection silently no-ops and submissions behave exactly as they do
 * without this mod. When the hook is installed, validation failures reject owned submissions;
 * the affection and progress actions also enforce their own idempotency and caps.
 *
 * <p><b>Two targets, one jar</b> — see {@link NetworkHandlerMixin} for why both MCA package roots are
 * listed and why {@link org.spongepowered.asm.mixin.Pseudo} is set. No {@code @Coerce} is needed
 * here: every shadowed field is a {@link UUID} or a {@link String}, and {@code receive} takes only a
 * {@code ServerPlayer}, so this mixin never had to name an MCA type in the first place.
 */
@Pseudo
@Mixin(targets = {
        "forge.net.mca.network.c2s.InteractionDialogueMessage",
        "forge.net.conczin.mca.network.c2s.InteractionDialogueMessage",
}, priority = 950, remap = false)
public abstract class InteractionDialogueMessageMixin {

    @Shadow
    @Final
    private UUID villagerUUID;

    @Shadow
    @Final
    private String question;

    @Shadow
    @Final
    private String answer;

    /** True while this message holds a {@code DialoguePairScope} opened at HEAD. */
    @org.spongepowered.asm.mixin.Unique
    private boolean mcaconversations$scoped;

    @Inject(method = "receive(Lnet/minecraft/server/level/ServerPlayer;)V", at = @At("RETURN"), require = 0)
    private void mcaconversations$closePairScope(ServerPlayer player, CallbackInfo ci) {
        if (mcaconversations$scoped) {
            mcaconversations$scoped = false;
            dev.otectus.mcaconversations.conversation.DialoguePairScope.closeCurrent();
            // Native MCA dialogue ran on passthrough (e.g. keepDialogueGuiOpen=false or non-owned
            // interact state): credit spoken contact if this was a genuine spoken reply rather than
            // hub/menu navigation. Deduplicated per tick in SocialJournalService.
            if (player != null && villagerUUID != null) {
                try {
                    net.minecraft.world.entity.Entity entity = player.serverLevel().getEntity(villagerUUID);
                    if (entity != null && dev.otectus.mcaconversations.compat.McaCompat.isMcaVillager(entity)) {
                        boolean chatRedirectsToHub = dev.otectus.mcaconversations.McaConversationsConfig
                                .hubEntryMode().replacesMcaChat()
                                && dev.otectus.mcaconversations.compat.TownsteadStoryPolicy
                                        .genericAllowed(entity, player);
                        if (dev.otectus.mcaconversations.conversation.MeaningfulExchange
                                .countsNativeReply(question, answer, chatRedirectsToHub)) {
                            dev.otectus.mcaconversations.conversation.Relationships.creditNativeSpokenExchange(
                                    entity, player, question, answer, chatRedirectsToHub);
                            dev.otectus.mcaconversations.social.journal.OrganicSocialDirector
                                    .onSpokenExchange(entity, player, question, answer);
                        }
                    }
                } catch (Throwable t) {
                    McaConversations.LOGGER.debug("Native dialogue contact credit failed; ignoring", t);
                }
            }
        }
    }

    @Inject(method = "receive(Lnet/minecraft/server/level/ServerPlayer;)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void mcaconversations$validateSubmission(ServerPlayer player, CallbackInfo ci) {
        if (player != null && villagerUUID != null) {
            net.minecraft.world.entity.Entity entity = player.serverLevel().getEntity(villagerUUID);
            if (entity != null && !MobCompatBridge.mayDialogue(entity, player)) {
                ci.cancel();
                dev.otectus.mcaconversations.conversation.TalkOpening.refuse(player, entity);
                return;
            }
        }
        if (!ConversationGuard.isOurQuestion(question) && !TopicGate.isCatalogStarter(question, answer)) {
            if (NativeGuiIntegration.handleNativeDialogueSubmission(player, villagerUUID, question, answer).enteredMca()) {
                ci.cancel();
                return;
            }
            net.minecraft.world.entity.Entity asked = player == null || villagerUUID == null
                    ? null : player.serverLevel().getEntity(villagerUUID);
            if (!dev.otectus.mcaconversations.compat.mca.McaHandles.isQuestionPending(asked, player, question)
                    .orElse(Boolean.TRUE)) {
                // MCA asked something else, or nothing. Its handler refuses the answer, so there is no
                // reply to route and no conversation to credit.
                return;
            }
            // MCA's own receive runs next ONLY on NOT_DISPATCHED: name the pair for the redirect.
            // Closed at RETURN; a throw leaves a scope that goes stale at the next tick.
            dev.otectus.mcaconversations.conversation.DialoguePairScope.push(player, villagerUUID);
            mcaconversations$scoped = true;
            return;
        }
        // Owned submissions use the same one-shot executor as numbered choices. Letting MCA's
        // receive continue after a validation-only injection left native actions outside the pinned
        // operation and unable to report execution failure or clear a partially created successor.
        ci.cancel();
        if (player == null || villagerUUID == null) {
            return;
        }
        ConversationSession.ChoiceOffer offer = ConversationSessions.raw(player.getUUID())
                .flatMap(ConversationSession::currentOffer).orElse(null);
        if (offer == null || offer.frontend() != ConversationSession.Frontend.GUI
                || !offer.questionId().equals(question)) {
            // This packet has no revision. An unrelated question must never clear the live offer.
            return;
        }
        int index = offer.answerIds().indexOf(answer);
        if (index < 0 || offer.consumed()) {
            return;
        }
        try {
            ChoiceSelectionService.submit(player, offer.revision(), index, villagerUUID);
        } catch (Throwable t) {
            McaConversations.LOGGER.warn("dialogue submission failed", t);
        }
    }
}
