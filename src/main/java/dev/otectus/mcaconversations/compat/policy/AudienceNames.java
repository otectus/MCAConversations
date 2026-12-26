package dev.otectus.mcaconversations.compat.policy;

import dev.otectus.mcaconversations.compat.Townstead;
import dev.otectus.mcaconversations.compat.TownsteadCompat;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * Names as one audience may read them.
 *
 * <p>Townstead hides a told-only Persona family name from anyone it has not been told to. Its masks
 * are string substitutions, so they are applied here as a last line of defence, after the policy has
 * already kept protected subjects out of generic text. The contract that matters is the failure one:
 * on an installation that can have Personas, a mask that is unavailable or throws yields
 * {@link Optional#empty()}, and the caller withholds the text (or uses {@link #neutral()}). The raw
 * string is never the fallback.
 *
 * <p>Absent Townstead and the 0.7.x legacy facade have no Personas, so text passes unchanged.
 */
public final class AudienceNames {

    private AudienceNames() {
    }

    /** {@code text} as {@code viewer} may read it, or empty when that cannot be made safe. */
    public static Optional<String> forViewer(@Nullable ServerPlayer viewer, @Nullable String text) {
        if (text == null || text.isEmpty() || !PersonaAccess.modern()) {
            return Optional.ofNullable(text);
        }
        if (viewer == null) {
            return forAnyone(null, text);
        }
        return apply(safeMask(() -> Townstead.bridge().nameMask(viewer)), text);
    }

    /** {@code text} as anyone at all may read it (bystanders, broadcasts, logs), or empty. */
    public static Optional<String> forAnyone(@Nullable MinecraftServer server, @Nullable String text) {
        if (text == null || text.isEmpty() || !PersonaAccess.modern()) {
            return Optional.ofNullable(text);
        }
        if (server == null) {
            return Optional.empty();
        }
        return apply(safeMask(() -> Townstead.bridge().publicNameMask(server)), text);
    }

    /**
     * The name of {@code subject} as {@code viewer} may read it: empty when the subject itself is not
     * open to generic reference (a Persona, a story actor, unknown), or when masking fails.
     */
    public static Optional<String> subjectName(@Nullable ServerPlayer viewer, @Nullable Entity subject,
                                               @Nullable String name) {
        if (subject != null && !InteractionPolicy.evaluate(viewer, subject, InteractionPolicy.Surface.REFERENCE)
                .allowPublicReference()) {
            return Optional.empty();
        }
        return forViewer(viewer, name);
    }

    /**
     * Whether a stored record about {@code subjectId} may be retold to {@code viewer}. A subject loaded
     * in {@code level} answers through the policy; one that is not loaded is retold only by name, and
     * those names pass through {@link #forViewer} at the telling. Without Personas, always true.
     */
    public static boolean referenceable(@Nullable ServerPlayer viewer, @Nullable net.minecraft.server.level.ServerLevel level,
                                        @Nullable java.util.UUID subjectId) {
        if (subjectId == null || level == null || !PersonaAccess.modern()) {
            return true;
        }
        Entity subject = level.getEntity(subjectId);
        return subject == null || InteractionPolicy.evaluate(viewer, subject, InteractionPolicy.Surface.REFERENCE)
                .allowPublicReference();
    }

    /**
     * Whether something that happened to {@code subject} may be recorded as generic village material
     * (gossip, Chronicle-backed news) for anyone to hear later. A living subject answers through the
     * policy with no viewer; one that has just died, which the policy treats as stale, is recordable
     * only when Townstead positively reads it as an ordinary villager. Without Personas, always true.
     */
    public static boolean recordable(@Nullable Entity subject) {
        if (subject == null || !PersonaAccess.modern()) {
            return true;
        }
        if (subject.isAlive() && !subject.isRemoved()) {
            return InteractionPolicy.generic(null, subject, InteractionPolicy.Surface.REFERENCE);
        }
        dev.otectus.mcaconversations.compat.TownsteadPersonaView view = Townstead.persona(subject);
        return view.known() && !view.persona();
    }

    /** The localized neutral reference used in place of a name that cannot be shown. */
    public static Component neutral() {
        return Component.translatableWithFallback("mcaconversations.townstead.someone", "someone");
    }

    private interface MaskSource {
        @Nullable
        UnaryOperator<String> get();
    }

    @Nullable
    private static UnaryOperator<String> safeMask(MaskSource source) {
        if (TownsteadCompat.installation() != TownsteadCompat.Installation.MODERN) {
            return null;
        }
        try {
            return source.get();
        } catch (Throwable t) {
            return null;
        }
    }

    private static Optional<String> apply(@Nullable UnaryOperator<String> mask, String text) {
        if (mask == null) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(mask.apply(text));
        } catch (Throwable t) {
            return Optional.empty();
        }
    }
}
