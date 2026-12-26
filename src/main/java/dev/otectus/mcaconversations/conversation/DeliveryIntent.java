package dev.otectus.mcaconversations.conversation;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/**
 * What a line is for beyond the conversation it belongs to, decided by the code that wrote it.
 *
 * <p>{@link #deliveryGate} is re-evaluated right before visible emission so a queued line whose
 * reservation expired/was replaced or whose recipient/speaker became unavailable never visibly
 * speaks. {@link #fireDelivered()} and {@link #fireDropped()} share an atomic settlement latch so
 * duplicate or late callbacks can never double-spend budgets, memories, or release a newer
 * replacement reservation.
 *
 * @param kind         the procedural meaning of the line
 * @param onDelivered  work that becomes true only once the line is heard; null for none
 * @param onDropped    cleanup when the scheduled line is dropped before delivery; null for none
 * @param deliveryGate optional delivery-time revalidation gate evaluated before visible output
 * @param settled      shared one-shot latch for {@code onDelivered}/{@code onDropped}, or null on stateless constants
 */
public record DeliveryIntent(
        Kind kind,
        Runnable onDelivered,
        Runnable onDropped,
        BooleanSupplier deliveryGate,
        AtomicBoolean settled) {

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

    public static final DeliveryIntent NONE = new DeliveryIntent(Kind.NONE, null, null, null, null);
    public static final DeliveryIntent GREETING = new DeliveryIntent(Kind.GREETING, null, null, null, null);
    public static final DeliveryIntent FAREWELL = new DeliveryIntent(Kind.FAREWELL, null, null, null, null);

    public DeliveryIntent(Kind kind, Runnable onDelivered) {
        this(kind, onDelivered, null, null,
                onDelivered != null ? new AtomicBoolean(false) : null);
    }

    public DeliveryIntent(Kind kind, Runnable onDelivered, Runnable onDropped) {
        this(kind, onDelivered, onDropped, null,
                (onDelivered != null || onDropped != null) ? new AtomicBoolean(false) : null);
    }

    public DeliveryIntent(Kind kind, BooleanSupplier deliveryGate, Runnable onDelivered, Runnable onDropped) {
        this(kind, onDelivered, onDropped, deliveryGate,
                (onDelivered != null || onDropped != null || deliveryGate != null) ? new AtomicBoolean(false) : null);
    }

    public DeliveryIntent {
        kind = kind == null ? Kind.NONE : kind;
    }

    public static DeliveryIntent initiative(Runnable onDelivered) {
        return new DeliveryIntent(Kind.INITIATIVE, null, onDelivered, null);
    }

    public static DeliveryIntent initiative(Runnable onDelivered, Runnable onDropped) {
        return new DeliveryIntent(Kind.INITIATIVE, null, onDelivered, onDropped);
    }

    public static DeliveryIntent initiative(BooleanSupplier deliveryGate, Runnable onDelivered, Runnable onDropped) {
        return new DeliveryIntent(Kind.INITIATIVE, deliveryGate, onDelivered, onDropped);
    }

    public static DeliveryIntent greeting(Runnable onDelivered, Runnable onDropped) {
        return new DeliveryIntent(Kind.GREETING, null, onDelivered, onDropped);
    }

    public static DeliveryIntent greeting(BooleanSupplier deliveryGate, Runnable onDelivered, Runnable onDropped) {
        return new DeliveryIntent(Kind.GREETING, deliveryGate, onDelivered, onDropped);
    }

    public static DeliveryIntent none(Runnable onDelivered, Runnable onDropped) {
        return new DeliveryIntent(Kind.NONE, null, onDelivered, onDropped);
    }

    public static DeliveryIntent none(BooleanSupplier deliveryGate, Runnable onDelivered, Runnable onDropped) {
        return new DeliveryIntent(Kind.NONE, deliveryGate, onDelivered, onDropped);
    }

    /** Re-evaluates the optional delivery-time gate before emitting visible chat/speech. */
    public boolean canDeliverNow() {
        if (settled != null && settled.get()) {
            return false;
        }
        if (deliveryGate == null) {
            return true;
        }
        try {
            return deliveryGate.getAsBoolean();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Runs {@link #onDelivered} at most once, mutually exclusive with {@link #fireDropped()}. */
    public boolean fireDelivered() {
        if (settled != null && !settled.compareAndSet(false, true)) {
            return false;
        }
        if (onDelivered != null) {
            try {
                onDelivered.run();
            } catch (Throwable ignored) {
            }
        }
        return true;
    }

    /** Safely runs {@link #onDropped} at most once, mutually exclusive with {@link #fireDelivered()}. */
    public boolean fireDropped() {
        if (settled != null && !settled.compareAndSet(false, true)) {
            return false;
        }
        if (onDropped != null) {
            try {
                onDropped.run();
            } catch (Throwable ignored) {
            }
            return true;
        }
        return false;
    }
}
