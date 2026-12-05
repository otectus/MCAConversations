package dev.otectus.mcaconversations.conversation;

/**
 * What a line is for beyond the conversation it belongs to, decided by the code that wrote it.
 *
 * <p>Two things hang off a line's delivery that must never happen at scheduling time: a procedural
 * gesture (a greeting is waved at when it is heard, not when it is queued), and the spending of
 * whatever the line used up — an initiative's daily budget, a court or standing remark. Before 1.8.3
 * those were spent the moment the line was queued, so a player who walked away during the typing
 * delay lost a remark they never heard (handoff §2.1). {@link #onDelivered} runs only from a
 * successful delivery, exactly once.
 *
 * @param kind        the procedural meaning of the line
 * @param onDelivered work that becomes true only once the line is heard; null for none
 */
public record DeliveryIntent(Kind kind, Runnable onDelivered) {

    public enum Kind {
        /** An ordinary line; nothing procedural rides on it. */
        NONE,
        /** A greeting: the villager may wave or nod once it is heard. */
        GREETING,
        /** A farewell: the villager may wave or nod once it is heard. */
        FAREWELL,
        /** A villager raising something on their own initiative; its budget is spent on delivery. */
        INITIATIVE
    }

    public static final DeliveryIntent NONE = new DeliveryIntent(Kind.NONE, null);
    public static final DeliveryIntent GREETING = new DeliveryIntent(Kind.GREETING, null);
    public static final DeliveryIntent FAREWELL = new DeliveryIntent(Kind.FAREWELL, null);

    public DeliveryIntent {
        kind = kind == null ? Kind.NONE : kind;
    }

    public static DeliveryIntent initiative(Runnable onDelivered) {
        return new DeliveryIntent(Kind.INITIATIVE, onDelivered);
    }
}
