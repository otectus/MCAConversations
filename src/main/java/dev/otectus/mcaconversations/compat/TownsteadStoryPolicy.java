package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.compat.policy.AudienceNames;
import dev.otectus.mcaconversations.compat.policy.InteractionPolicy;
import dev.otectus.mcaconversations.compat.policy.PersonaAccess;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * The question every Conversations frontend asks before it talks to a villager on its own terms: may
 * a generic conversation happen here, or does Townstead own this interaction?
 *
 * <p>Kept as the stable entry point its many callers already use (hub and topic visibility, typed
 * chat targeting, greetings, attention, and the final validation of every selection). The decision
 * itself is {@link InteractionPolicy}: fail-closed, independent of Townstead's content switches, and
 * never cached as an authorization. Only a {@link InteractionPolicy.Route#GENERIC} route allows
 * generic dialogue; {@code NATIVE}, {@code DEFER} and {@code SILENT} all leave the villager alone.
 */
public final class TownsteadStoryPolicy {

    /** Why a villager is or is not open to generic conversation. */
    public enum Verdict {
        /** No Townstead, the legacy facade, or a verified ordinary villager. */
        GENERIC,
        /** Townstead owns it, or ownership could not be ruled out: native interaction only. */
        NATIVE_ONLY
    }

    /**
     * The decision for one villager. {@link #reason()} is a symbolic key that never carries a Persona
     * id, a story id or a name, so it is safe to print to an operator.
     */
    public record Decision(Verdict verdict, String reason, InteractionPolicy.Decision detail) {

        public boolean allowsGeneric() {
            return verdict == Verdict.GENERIC;
        }

        public InteractionPolicy.Route route() {
            return detail.route();
        }
    }

    private TownsteadStoryPolicy() {
    }

    /** The policy for this villager as {@code viewer} would meet them, opening it. Never throws. */
    public static Decision decide(Entity villager, ServerPlayer viewer) {
        return decide(villager, viewer, InteractionPolicy.Surface.OPEN);
    }

    /** As {@link #decide(Entity, ServerPlayer)}, for a named surface. */
    public static Decision decide(Entity villager, ServerPlayer viewer, InteractionPolicy.Surface surface) {
        InteractionPolicy.Decision detail = InteractionPolicy.evaluate(viewer, villager, surface);
        return new Decision(detail.generic() ? Verdict.GENERIC : Verdict.NATIVE_ONLY,
                detail.reason().key(), detail);
    }

    /** Shorthand for {@code decide(villager, viewer).allowsGeneric()}. */
    public static boolean genericAllowed(Entity villager, ServerPlayer viewer) {
        return InteractionPolicy.generic(viewer, villager, InteractionPolicy.Surface.OPEN);
    }

    /** As {@link #genericAllowed(Entity, ServerPlayer)}, for a named surface. */
    public static boolean genericAllowed(Entity villager, ServerPlayer viewer, InteractionPolicy.Surface surface) {
        return InteractionPolicy.generic(viewer, villager, surface);
    }

    /**
     * The name {@code viewer} may see for text naming a villager: a Persona's told-only family name is
     * removed until Townstead says the viewer was told it. When that cannot be done safely the neutral
     * reference is returned, never the raw text.
     */
    public static String viewerSafeName(ServerPlayer viewer, String name) {
        return AudienceNames.forViewer(viewer, name).orElseGet(() -> AudienceNames.neutral().getString());
    }

    /** True when Persona recognition works, so the policy above can tell Personas apart at all. */
    public static boolean recognitionAvailable() {
        return !PersonaAccess.modern() || Townstead.bridge().has(TownsteadCapability.STORY_POLICY);
    }
}
