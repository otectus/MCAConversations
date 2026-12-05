package dev.otectus.mcaconversations.conversation;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.List;
import java.util.UUID;

/**
 * The authoritative record that one villager line actually reached a player (handoff §8.1).
 *
 * <p>Emitted from exactly two places: a graphical line handed to MCA's network once its utterance tag
 * is on it, and a typed-chat line at the moment {@code ChatDelivery} sends it, after the engagement
 * check a queued line has to pass. Never from formatting, stamping, scheduling or history rendering:
 * a line that was queued and then dropped because the player walked away produces no receipt, and
 * so spends no budget, consumes no novelty and plays no gesture.
 *
 * <p>"Delivered" means the server sent it. It does not claim anybody read it, and nothing that
 * matters for gameplay waits on a client acknowledgement of it.
 *
 * @param speaker    the villager, as a live entity on the server
 * @param recipient  the player the line was addressed to
 * @param overheard  bystanders the line was also sent to, in a public typed-chat reply
 * @param identity   the conversation identity carried in the line's utterance tag, or null
 * @param seq        the line's sequence number in that conversation, or -1
 * @param frontend   which frontend delivered it
 * @param context    the line's frozen context
 * @param tick       server game time at delivery
 */
public record DeliveryReceipt(Entity speaker, ServerPlayer recipient, List<UUID> overheard, UUID identity, long seq,
                              ConversationSession.Frontend frontend, LineContext context, long tick) {

    public DeliveryReceipt {
        overheard = overheard == null ? List.of() : List.copyOf(overheard);
    }

    /** The submission this line answers, or {@link LineContext#NO_SUBMISSION}. */
    public long submission() {
        return context.submission();
    }
}
