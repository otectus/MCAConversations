package dev.otectus.mcaconversations.expression;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.List;

/**
 * The narrow contract a presentation backend fulfils (handoff §3.3). Each event is offered to exactly
 * one backend, chosen once, and the backend answers with what actually happened.
 *
 * <p>{@link Outcome#SUPPRESSED} is final. A backend that declined — another system owns the villager's
 * pose, a cooldown or a sleep gate of its own refused — has made the decision for that event, and the
 * director never offers the same event to a second backend to get around it.
 */
public interface ExpressionBackend {

    enum Outcome {
        /** The expression is playing (or was handed to a backend that reported it plays). */
        STARTED,
        /** The backend exists and refused this event; nothing else may play it. */
        SUPPRESSED,
        /** The backend cannot play anything here at all (absent, disabled, wrong side). */
        UNAVAILABLE
    }

    /** Why an expression stopped early; written to the stop packet. */
    enum StopReason {
        DANGER, DEATH, REMOVED, REPLACED, DISABLED, SESSION_ENDED
    }

    String id();

    Outcome start(ExpressionEvent event, Entity actor, List<ServerPlayer> recipients);

    void stop(ExpressionEvent event, List<ServerPlayer> recipients, StopReason reason);
}
