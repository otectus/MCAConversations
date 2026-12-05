package dev.otectus.mcaconversations.expression;

import java.util.Optional;

/**
 * What happened, as an expression rule may name it (handoff §7.2). Every trigger is a delivered
 * occurrence or a state <em>transition</em>, never a condition sampled every tick: a rule can only
 * fire when one of these is reported, once, with a stable occurrence identity behind it.
 */
public enum ExpressionTrigger {

    /** A settled reply's relevant villager line reached the player (settled and delivered, joined). */
    DIALOGUE_DELIVERED("dialogue_delivered", Group.DIRECTED),
    /** A greeting line reached the player. */
    GREETING_DELIVERED("greeting_delivered", Group.AMBIENT),
    /** A farewell line reached the player. */
    FAREWELL_DELIVERED("farewell_delivered", Group.AMBIENT),
    /** A meaningful state change with no line behind it, such as a gift that relieved a need. */
    STATE_TRANSITION("state_transition", Group.AMBIENT),
    /** A rare invitation toward a nearby, attending player whose attention signal is eligible. */
    ATTENTION_INVITATION("attention_invitation", Group.INVITATION),
    /**
     * A nearby player played an Emotecraft emote of their own that a rule maps explicitly, by UUID
     * (handoff §9.4). Reported by the server-side observer only, never by a client packet; off unless
     * {@code [expressions] playerEmoteResponses} is on.
     */
    PLAYER_EMOTE_OBSERVED("player_emote_observed", Group.AMBIENT);

    /** The three cooldown families of handoff §4.4. */
    public enum Group {
        /** A focal reply: actor-wide 40-tick interval by default. */
        DIRECTED("directed_expression"),
        /** Greetings, farewells and other ambient reactions: 120 ticks, plus the per-player budget. */
        AMBIENT("ambient_expression"),
        /** Invitations: at least 600 ticks toward the same player, sharing the ambient budget. */
        INVITATION("invitation");

        private final String key;

        Group(String key) {
            this.key = key;
        }

        public String key() {
            return key;
        }

        public static Optional<Group> byKey(String raw) {
            for (Group group : values()) {
                if (group.key.equals(raw)) {
                    return Optional.of(group);
                }
            }
            return Optional.empty();
        }
    }

    private final String key;
    private final Group defaultGroup;

    ExpressionTrigger(String key, Group defaultGroup) {
        this.key = key;
        this.defaultGroup = defaultGroup;
    }

    public String key() {
        return key;
    }

    public Group defaultGroup() {
        return defaultGroup;
    }

    /**
     * Arbitration rank of the event class (handoff §3.3 rows 3–5): a focal reply outranks a greeting,
     * which outranks an invitation. Hard interruptions and external poses are not events at all; they
     * are refusals checked before any of these.
     */
    public int rank() {
        return switch (this) {
            case DIALOGUE_DELIVERED -> 3;
            case GREETING_DELIVERED, FAREWELL_DELIVERED, STATE_TRANSITION -> 2;
            // An answer to somebody's wave is ambient: never above a reply, never queued over a greeting.
            case ATTENTION_INVITATION, PLAYER_EMOTE_OBSERVED -> 1;
        };
    }

    public static Optional<ExpressionTrigger> byKey(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        for (ExpressionTrigger trigger : values()) {
            if (trigger.key.equals(raw.trim())) {
                return Optional.of(trigger);
            }
        }
        return Optional.empty();
    }
}
