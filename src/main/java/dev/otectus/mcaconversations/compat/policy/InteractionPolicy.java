package dev.otectus.mcaconversations.compat.policy;

import dev.otectus.mcaconversations.compat.TownsteadProbe;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.UUID;

/**
 * The single server-side decision about who owns an interaction with a villager: Conversations'
 * generic dialogue, or Townstead's authored route (a Persona, a story, a costume).
 *
 * <p>Every generic surface asks this before it claims a villager, commits an effect, sends a packet
 * or stores text: opening the hub, a selection, holding a villager still, ambient and greeting
 * lines, attention prompts, gossip and social mentions, Chronicle publication and diagnostics. The
 * answer is an immutable {@link Decision}; it is never cached as an authorization across
 * operations (see {@link PersonaAccess} for what is cached and why).
 *
 * <h2>Resolution order</h2>
 * <ol>
 *   <li>The subject must be a live, loaded, server-side entity, read on the server thread.</li>
 *   <li>A form that cannot talk (a transformed werewolf) is {@link Route#SILENT}.</li>
 *   <li>Absent Townstead, and the 0.7.x legacy facade (which has no Personas), keep ordinary MCA
 *       admission.</li>
 *   <li>On a modern (API v1) or unidentifiable installation, a just-joined entity is
 *       {@link Evidence#PENDING}; a failed or unbound recognition probe is
 *       {@link Evidence#INDETERMINATE}. Both {@link Route#DEFER}: they never grant.</li>
 *   <li>A recognised Persona is {@link Route#NATIVE}, whatever its reveal or story stage, and
 *       whatever Townstead's content switches say.</li>
 *   <li>An ordinary actor that is a costume host, or is offered a story by, or is in a story with,
 *       this player is {@link Route#NATIVE}; an unanswerable story probe {@link Route#DEFER}s.</li>
 *   <li>Otherwise {@link Route#GENERIC}.</li>
 * </ol>
 *
 * <p>No route cancels MCA's own management, gifts, cure or service actions: {@code NATIVE} means
 * "leave the interaction to its owner", not "open some screen".
 *
 * <p>Nothing here names a Townstead type or a client class; it is always-loaded common code.
 */
public final class InteractionPolicy {

    /** What the server could establish about who a villager is. */
    public enum Evidence { ABSENT, LEGACY_NO_PERSONAS, PENDING, ORDINARY, PERSONA, INDETERMINATE }

    /** What the server could establish about a story with this villager. */
    public enum Story { NONE, OFFER, ACTIVE, COMPLETE, UNKNOWN }

    /** Who owns the interaction. Wire codes are fixed and never ordinals. */
    public enum Route {
        DEFER(0), GENERIC(1), NATIVE(2), SILENT(3);

        private final int wire;

        Route(int wire) {
            this.wire = wire;
        }

        public int wire() {
            return wire;
        }

        @Nullable
        public static Route fromWire(int code) {
            for (Route route : values()) {
                if (route.wire == code) {
                    return route;
                }
            }
            return null;
        }
    }

    /** The purpose a decision is asked for; recorded for diagnostics and refusal counts. */
    public enum Surface { OPEN, SELECT, HOLD, AMBIENT, ATTENTION, SOCIAL, REFERENCE, PUBLISH, INSPECT }

    /**
     * Why. Safe to show an operator: a reason never carries a Persona id, a story id, a name or an
     * exception message.
     */
    public enum Reason {
        BASELINE, READY, LOADING, NO_CONTRACT, AUTHOR_OWNS, STORY_OWNS,
        FORM_BLOCKED, COSTUME, NATIVE_BUSY, RISK, STALE, SYSTEM_OFF;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** One entity incarnation: a reused UUID with a new runtime id, or a new epoch, is a new subject. */
    public record SubjectKey(long epoch, String dimension, UUID entity, int runtimeId) {
    }

    /** One subject as one viewer meets it. */
    public record AudienceKey(SubjectKey subject, @Nullable UUID viewer) {
    }

    /**
     * The decision. Everything but {@link #route()} and {@link #reason()} is derived: a generic route
     * allows follow-ups, public references and effects, and nothing else allows any of them.
     */
    public record Decision(Route route, Reason reason, long revision, long generation,
                           boolean allowFollowup, boolean allowPublicReference, boolean allowEffects) {

        public static Decision of(Route route, Reason reason, long revision, long generation) {
            boolean generic = route == Route.GENERIC;
            return new Decision(route, reason, revision, generation, generic, generic, generic);
        }

        public boolean generic() {
            return route == Route.GENERIC;
        }
    }

    /**
     * Everything {@link #decide} needs, gathered by {@link PersonaAccess}. A pure value, so the whole
     * resolution order is testable without a running game.
     */
    public record Facts(Evidence evidence, boolean canTalk, TownsteadProbe costume, Story story,
                        boolean recognitionBound, boolean stale) {
    }

    private InteractionPolicy() {
    }

    /**
     * The decision for {@code subject} as {@code viewer} would meet it, for {@code surface}. A null
     * viewer asks about villager-wide surfaces (ambient speech, references). Never throws: any failure
     * is a {@link Route#DEFER}.
     */
    public static Decision evaluate(@Nullable ServerPlayer viewer, @Nullable Entity subject, Surface surface) {
        Decision decision;
        try {
            decision = decide(PersonaAccess.facts(viewer, subject, surface), PersonaAccess.revision(),
                    PersonaAccess.generation());
        } catch (Throwable t) {
            decision = Decision.of(Route.DEFER, Reason.RISK, PersonaAccess.revision(), PersonaAccess.generation());
        }
        PolicyStats.record(surface, decision);
        return decision;
    }

    /** Shorthand: may Conversations act generically here? */
    public static boolean generic(@Nullable ServerPlayer viewer, @Nullable Entity subject, Surface surface) {
        return evaluate(viewer, subject, surface).generic();
    }

    /** The resolution order of the class javadoc, over gathered facts. */
    public static Decision decide(Facts facts, long revision, long generation) {
        if (facts == null || facts.stale()) {
            return Decision.of(Route.DEFER, Reason.STALE, revision, generation);
        }
        if (!facts.canTalk()) {
            return Decision.of(Route.SILENT, Reason.FORM_BLOCKED, revision, generation);
        }
        switch (facts.evidence()) {
            case ABSENT, LEGACY_NO_PERSONAS -> {
                return Decision.of(Route.GENERIC, Reason.BASELINE, revision, generation);
            }
            case PENDING -> {
                return Decision.of(Route.DEFER, Reason.LOADING, revision, generation);
            }
            case INDETERMINATE -> {
                return Decision.of(Route.DEFER, facts.recognitionBound() ? Reason.RISK : Reason.NO_CONTRACT,
                        revision, generation);
            }
            case PERSONA -> {
                return Decision.of(Route.NATIVE, Reason.AUTHOR_OWNS, revision, generation);
            }
            default -> {
                // ORDINARY: an actor Townstead did not author, which it may still own right now.
            }
        }
        if (facts.costume() == TownsteadProbe.YES) {
            return Decision.of(Route.NATIVE, Reason.COSTUME, revision, generation);
        }
        if (facts.costume() == TownsteadProbe.UNKNOWN) {
            return Decision.of(Route.DEFER, Reason.RISK, revision, generation);
        }
        switch (facts.story()) {
            case OFFER, ACTIVE -> {
                return Decision.of(Route.NATIVE, Reason.STORY_OWNS, revision, generation);
            }
            case UNKNOWN -> {
                return Decision.of(Route.DEFER, Reason.RISK, revision, generation);
            }
            default -> {
                return Decision.of(Route.GENERIC, Reason.READY, revision, generation);
            }
        }
    }
}
