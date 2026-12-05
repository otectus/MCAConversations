package dev.otectus.mcaconversations.expression;

import java.util.List;
import java.util.UUID;

/**
 * One expression the server decided a villager performs, immutable from the moment it is decided
 * (handoff §3.1). Everything a client needs to play it is here and nothing private is: the profile
 * and its fallbacks, the bones it may move, when it started and how long it may last. Why it was
 * chosen — the reply, the semantic, the relationship — stays on the server.
 *
 * @param eventId     unique per server run, so a delayed stop can only ever stop its own event
 * @param epoch       the server epoch, so nothing from a previous world matches anything in this one
 * @param actor       the villager
 * @param entityId    the villager's network id when the event started; the client checks it with the uuid
 * @param actorSeq    this villager's own event counter: a stop for an older sequence cannot stop a newer one
 * @param profile     the profile that plays
 * @param fallbacks   the client-side fallbacks, in order, should its clip be missing
 * @param boneMask    the parts the profile may move ({@link ExpressionBone} bits)
 * @param startTick   server game time the event started at
 * @param duration    ticks the event may last, release included; never more than 120
 * @param trigger     what kind of event this is, for arbitration and diagnostics
 * @param participant the player the event answers, or null for an invitation preview
 * @param recipients  who was sent it
 * @param publicEvent true when bystanders could see it
 */
public record ExpressionEvent(long eventId, long epoch, UUID actor, int entityId, long actorSeq, String profile,
                              List<String> fallbacks, int boneMask, long startTick, int duration,
                              ExpressionTrigger trigger, UUID participant, List<UUID> recipients,
                              boolean publicEvent) {

    public ExpressionEvent {
        fallbacks = List.copyOf(fallbacks);
        recipients = List.copyOf(recipients);
    }

    public long endTick() {
        return startTick + duration;
    }
}
