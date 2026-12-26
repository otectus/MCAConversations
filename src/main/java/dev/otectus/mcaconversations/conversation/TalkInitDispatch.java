package dev.otectus.mcaconversations.conversation;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Counts MCA's Talk requests at the point where MCA hands them to its network, which is the only place
 * that proves one was sent. Pressing the Talk button does not: another mod may take the press, and a
 * press that MCA ignores returns just as quietly as one it acts on.
 *
 * <p>Holds two numbers and no player data, and names no client class, so the common network mixin can
 * feed it.
 */
public final class TalkInitDispatch {

    private static final String INIT_MESSAGE = "InteractionDialogueInitMessage";

    private static final AtomicInteger SENT = new AtomicInteger();
    private static volatile boolean observed;

    private TalkInitDispatch() {
    }

    /** Called for every message MCA sends to the server. */
    public static void onSendToServer(Object message) {
        observed = true;
        if (message != null && INIT_MESSAGE.equals(message.getClass().getSimpleName())) {
            SENT.incrementAndGet();
        }
    }

    /** How many Talk requests this client has sent on this connection. */
    public static int sent() {
        return SENT.get();
    }

    /**
     * Whether any MCA message has been seen here. MCA sends one as its window opens, so by the time
     * Talk can be pressed a false answer means the hook did not apply, and the count says nothing.
     */
    public static boolean observed() {
        return observed;
    }

    public static void reset() {
        SENT.set(0);
        observed = false;
    }
}
