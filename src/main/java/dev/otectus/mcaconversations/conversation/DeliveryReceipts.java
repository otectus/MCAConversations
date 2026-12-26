package dev.otectus.mcaconversations.conversation;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.chat.UtteranceAudience;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where a delivered line is reported, once, to everything that waits on delivery (handoff §8.1).
 *
 * <p>Order matters and is fixed: the line's own intent first (an initiative's budget is spent, a
 * remark is consumed), then the expression director (a gesture may join its settled reply), then the
 * attention service (the line may have been the one a bubble advertised). Each listener is guarded on
 * its own, so a failure in presentation never undoes the bookkeeping before it and never reaches the
 * conversation.
 */
public final class DeliveryReceipts {

    private DeliveryReceipts() {
    }

    /** Typed chat: called by {@code ChatDelivery} after the line was sent to its speaker. */
    public static void chatDelivered(Entity speaker, ServerPlayer recipient, List<UUID> overheard, Component line,
                                     LineContext context, long tick) {
        Optional<UtteranceTag.Id> id = readTag(line);
        emit(new DeliveryReceipt(speaker, recipient, overheard, id.map(UtteranceTag.Id::identity).orElse(null),
                id.map(UtteranceTag.Id::seq).orElse(-1L), ConversationSession.Frontend.CHAT, context, tick));
    }

    /**
     * The graphical frontend: called after a villager line went to MCA's network with its tag. Silent
     * page prompts and feedback blocks are not villager utterances and report nothing.
     */
    public static void guiDelivered(Entity speaker, ServerPlayer recipient, Component line, DeliveryIntent intent) {
        if (speaker == null || recipient == null) {
            return;
        }
        Optional<UtteranceTag.Id> id = readTag(line);
        if (id.isPresent() && id.get().kind() != UtteranceTag.Kind.NPC_LINE) {
            return;
        }
        UtteranceAudience audience = dev.otectus.mcaconversations.chat.ChatDelivery.audienceOf(speaker, recipient);
        LineContext context = LineContext.capture(speaker, recipient, audience, intent);
        emit(new DeliveryReceipt(speaker, recipient, List.of(), id.map(UtteranceTag.Id::identity).orElse(null),
                id.map(UtteranceTag.Id::seq).orElse(-1L), ConversationSession.Frontend.GUI, context,
                speaker.level().getGameTime()));
    }

    static void emit(DeliveryReceipt receipt) {
        DeliveryIntent intent = receipt.context() == null ? null : receipt.context().intent();
        if (intent != null) {
            try {
                intent.fireDelivered();
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("delivery follow-up failed; the line itself was delivered", t);
            }
        }
        try {
            dev.otectus.mcaconversations.expression.ExpressionDirector.onDelivered(receipt);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("expression delivery hook failed; dialogue unaffected", t);
        }
        try {
            dev.otectus.mcaconversations.attention.AttentionService.onDelivered(receipt);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("attention delivery hook failed; dialogue unaffected", t);
        }
    }

    private static Optional<UtteranceTag.Id> readTag(Component line) {
        try {
            return line == null ? Optional.empty() : UtteranceTag.read(line);
        } catch (Throwable t) {
            return Optional.empty();
        }
    }
}
