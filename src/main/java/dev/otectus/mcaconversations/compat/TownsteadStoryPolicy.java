package dev.otectus.mcaconversations.compat;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * The one question every Conversations frontend asks before it talks to a villager on its own
 * terms: may a generic conversation happen here, or does Townstead's authored content own this
 * interaction (plan "Protect authored Personas and stories on the server")?
 *
 * <p>It is asked by hub and topic visibility ({@code TopicGate}, {@code QuestionMixin}), typed-chat
 * targeting, proactive greetings, and the final server-side validation of every selection
 * ({@code ChoiceSelectionService}), so a hidden action cannot come back through typed chat, a deep
 * link, a stale button or a crafted selection packet.
 *
 * <h2>What 0.8.0 lets this answer</h2>
 *
 * <p>Townstead 0.8.0's v1 facade publishes no Persona or story policy: nothing says which actions an
 * authored Persona hides from a given player, or whether a story currently owns the interaction. So
 * the policy is the conservative one the plan prescribes: a villager recognised as a Persona (through
 * the isolated {@link TownsteadCapability#STORY_POLICY} fallback) stays on its native interaction route
 * — Townstead's own screen, menus, greetings and stories — and Conversations offers it nothing generic.
 * Ordinary villagers are unaffected. Where the fallback did not bind, Personas cannot be told apart
 * and the status command says so; nothing private is read to work around that.
 */
public final class TownsteadStoryPolicy {

    /** Why a villager is or is not open to generic conversation. */
    public enum Verdict {
        /** No Townstead, or an ordinary villager: Conversations behaves as it always has. */
        GENERIC,
        /** An authored Persona: native interaction only. */
        NATIVE_ONLY
    }

    public record Decision(Verdict verdict, String reason) {
        static final Decision GENERIC = new Decision(Verdict.GENERIC, "");

        public boolean allowsGeneric() {
            return verdict == Verdict.GENERIC;
        }
    }

    private TownsteadStoryPolicy() {
    }

    /** The policy for this villager as {@code viewer} would meet them. Never throws. */
    public static Decision decide(Entity villager, ServerPlayer viewer) {
        if (villager == null || !Townstead.active()) {
            return Decision.GENERIC;
        }
        if (!Townstead.canTalk(villager)) {
            return new Decision(Verdict.NATIVE_ONLY, "Townstead state form cannot talk");
        }
        try {
            TownsteadPersonaView persona = Townstead.persona(villager);
            if (persona.known() && persona.persona()) {
                return new Decision(Verdict.NATIVE_ONLY, "Townstead Persona " + persona.personaId());
            }
        } catch (Throwable t) {
            return Decision.GENERIC;
        }
        return Decision.GENERIC;
    }

    /** Shorthand for {@code decide(villager, viewer).allowsGeneric()}. */
    public static boolean genericAllowed(Entity villager, ServerPlayer viewer) {
        return decide(villager, viewer).allowsGeneric();
    }

    /**
     * The name {@code viewer} may see for text naming a villager: a Persona's told-only family name is
     * removed until Townstead says the viewer was told it. Identity without the fallback.
     */
    public static String viewerSafeName(ServerPlayer viewer, String name) {
        return Townstead.nameFor(viewer, name);
    }

    /** True when Persona recognition is bound, so the policy above can tell Personas apart at all. */
    public static boolean recognitionAvailable() {
        return Townstead.has(TownsteadCapability.STORY_POLICY);
    }
}
