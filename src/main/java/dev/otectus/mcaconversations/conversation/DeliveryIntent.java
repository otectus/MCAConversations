package dev.otectus.mcaconversations.conversation;

/**
 * What a line is for beyond the conversation it belongs to, decided by the code that wrote it.
 *
 * <p>{@link #onDelivered} runs only from a successful delivery, exactly once. {@link #onDropped}
 * runs if the line is discarded before delivery (out of range, interaction taken over, player left)
 * so reservations can be released immediately without spending any budget or marking news heard.
 *
 * @param kind        the procedural meaning of the line
 * @param onDelivered work that becomes true only once the line is heard; null for none
 * @param onDropped   cleanup when the scheduled line is dropped before delivery; null for none
 */
public record DeliveryIntent(Kind kind, Runnable onDelivered, Runnable onDropped) {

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

    public static final DeliveryIntent NONE = new DeliveryIntent(Kind.NONE, null, null);
    public static final DeliveryIntent GREETING = new DeliveryIntent(Kind.GREETING, null, null);
    public static final DeliveryIntent FAREWELL = new DeliveryIntent(Kind.FAREWELL, null, null);

    public DeliveryIntent(Kind kind, Runnable onDelivered) {
        this(kind, onDelivered, null);
    }

    public DeliveryIntent {
        kind = kind == null ? Kind.NONE : kind;
    }

    public static DeliveryIntent initiative(Runnable onDelivered) {
        return new DeliveryIntent(Kind.INITIATIVE, onDelivered, null);
    }

    public static DeliveryIntent initiative(Runnable onDelivered, Runnable onDropped) {
        return new DeliveryIntent(Kind.INITIATIVE, onDelivered, onDropped);
    }

    public static DeliveryIntent greeting(Runnable onDelivered, Runnable onDropped) {
        return new DeliveryIntent(Kind.GREETING, onDelivered, onDropped);
    }

    public static DeliveryIntent none(Runnable onDelivered, Runnable onDropped) {
        return new DeliveryIntent(Kind.NONE, onDelivered, onDropped);
    }

    /** Safely runs the drop callback if present. */
    public void fireDropped() {
        if (onDropped != null) {
            try {
                onDropped.run();
            } catch (Throwable ignored) {
            }
        }
    }
}
