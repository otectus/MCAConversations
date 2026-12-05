package dev.otectus.mcaconversations.expression;

import dev.otectus.mcaconversations.network.ConversationsNetwork;
import dev.otectus.mcaconversations.network.ExpressionStartS2C;
import dev.otectus.mcaconversations.network.ExpressionStopS2C;
import dev.otectus.mcaconversations.network.PresentationPreferences;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.List;

/**
 * Conversations' own playback (handoff §3.3): one targeted start packet per chosen recipient, played by
 * the client's pose adapter from the bundled (or resource-pack) clip for the profile.
 *
 * <p>A recipient whose client said it draws no gestures is skipped: it would only discard the packet.
 * That is a bandwidth courtesy, not a decision about anybody else — the remaining recipients are sent
 * the same event, with the same profile and start tick, and see the same gesture.
 */
final class NativeExpressionBackend implements ExpressionBackend {

    static final NativeExpressionBackend INSTANCE = new NativeExpressionBackend();

    private NativeExpressionBackend() {
    }

    @Override
    public String id() {
        return "native";
    }

    @Override
    public Outcome start(ExpressionEvent event, Entity actor, List<ServerPlayer> recipients) {
        if (actor == null || recipients.isEmpty()) {
            return Outcome.UNAVAILABLE;
        }
        ExpressionStartS2C packet = new ExpressionStartS2C(event.epoch(), event.actor(), event.entityId(),
                event.actorSeq(), event.eventId(), event.profile(), event.fallbacks(), event.boneMask(),
                event.startTick(), event.duration());
        int sent = 0;
        for (ServerPlayer recipient : recipients) {
            if (PresentationPreferences.wantsGestures(recipient.getUUID())) {
                ConversationsNetwork.sendExpressionStart(recipient, packet);
                sent++;
            }
        }
        return sent > 0 ? Outcome.STARTED : Outcome.UNAVAILABLE;
    }

    @Override
    public void stop(ExpressionEvent event, List<ServerPlayer> recipients, StopReason reason) {
        ExpressionStopS2C packet = new ExpressionStopS2C(event.epoch(), event.actor(), event.entityId(),
                event.actorSeq(), event.eventId(), reason);
        for (ServerPlayer recipient : recipients) {
            ConversationsNetwork.sendExpressionStop(recipient, packet);
        }
    }
}
