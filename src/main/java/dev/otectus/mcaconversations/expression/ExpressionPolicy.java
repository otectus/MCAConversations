package dev.otectus.mcaconversations.expression;

/**
 * The server's expression policy switches, as the config spec stores them (handoff §10).
 */
public final class ExpressionPolicy {

    private ExpressionPolicy() {
    }

    /** Which backend plays the expressions this mod derives (explicit legacy directives aside). */
    public enum Backend {
        /**
         * Conversations' own playback, the default. Townstead's independently running poses keep
         * priority on the client, and an explicit {@code conversations_townstead_react} directive is
         * still delegated to Townstead when its event is public.
         */
        NATIVE,
        /**
         * The pre-1.8.3 behaviour: every derived reaction is delegated to Townstead (public events only;
         * private ones play nothing), and nothing plays natively.
         */
        TOWNSTEAD_LEGACY,
        /** No expressions at all, from either backend. */
        NONE
    }

    /**
     * Whether reply, greeting and farewell gestures play. {@link #FOLLOW_LEGACY_SWITCH} keeps a server
     * that turned {@code [townstead] reactionsEnabled} off from having the same behaviour silently
     * re-enabled under a new name: it plays outcome gestures only while that older switch is on.
     */
    public enum OutcomeExpressions {
        FOLLOW_LEGACY_SWITCH, ON, OFF
    }

    /** Which variants the rules may pick. Restrained is the curated default; expressive is opt-in. */
    public enum Intensity {
        RESTRAINED, EXPRESSIVE
    }
}
