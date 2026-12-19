package dev.otectus.mcaconversations.compat.policy;

import dev.otectus.mcaconversations.compat.FeatureGate;
import dev.otectus.mcaconversations.compat.Townstead;
import dev.otectus.mcaconversations.compat.TownsteadProbe;
import dev.otectus.mcaconversations.compat.TownsteadSystems;
import dev.otectus.mcaconversations.compat.state.TownsteadIntegrationLedger;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The one server-side decision for correspondence and invitations: may this villager, known by UUID
 * and possibly not loaded, write to (or invite) this particular player now?
 *
 * <p>Three kinds of evidence are kept apart and never stand in for one another:
 * <ul>
 *   <li><b>Persona membership</b>, global: Townstead's registry by UUID
 *       ({@link dev.otectus.mcaconversations.compat.TownsteadCapability#PERSONA_REGISTRY}). A match
 *       blocks. A negative answer clears membership only.</li>
 *   <li><b>Story ownership</b>, per recipient: {@code activeGivers} for the actual recipient, which
 *       needs that player online. A match blocks; a failed read defers; absence is not proof of no
 *       offer, because Townstead attaches stories by conditions on the live villager. So an unloaded
 *       sender is only cleared of the offer veto when the {@code stories} system is verifiably off.</li>
 *   <li><b>Costume evidence</b>: a loaded costume host is protected through {@link InteractionPolicy}.
 *       A villager Townstead turned into a costumed mob was discarded under its own UUID, which
 *       {@link TownsteadIntegrationLedger#villagerDiscarded} records; its mail waits until it is seen
 *       again.</li>
 * </ul>
 *
 * <p>Absent Townstead and the 0.7.x legacy facade have no Personas: everything is
 * {@link Verdict#ALLOW}, exactly as before 2.0.3. A modern installation whose binding broke never
 * falls back to that; its unanswerable reads {@link Verdict#DEFER}.
 *
 * <p>Nothing is cached here: every read happens when the decision is asked for, on the server thread,
 * and a {@link GiverCache} shares one recipient's story read only within one pass. Server thread only.
 */
public final class CorrespondencePolicy {

    /** What a caller may do now. */
    public enum Verdict { ALLOW, BLOCK, DEFER }

    /** Why. Safe for logs and operators: never a Persona id, story id or name. */
    public enum Reason {
        BASELINE, READY, PERSONA, STORY, COSTUME, NATIVE, FORM, LOADING,
        REGISTRY_UNKNOWN, STORY_UNKNOWN, STORY_UNRESOLVED, RECIPIENT_OFFLINE, DISCARDED_UNSEEN, OFF_THREAD;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public record Decision(Verdict verdict, Reason reason) {

        public boolean allowed() {
            return verdict == Verdict.ALLOW;
        }

        public boolean blocked() {
            return verdict == Verdict.BLOCK;
        }
    }

    /**
     * Everything {@link #decide} needs about one sender and one recipient. A pure value, so the
     * order is testable without a game.
     *
     * @param modern     a modern (API v1) or broken-modern installation, which can have Personas
     * @param loaded     the sender is loaded: {@link InteractionPolicy}'s decision for the recipient
     *                   (online) or for no viewer (offline); {@code null} when not loaded
     * @param registry   Persona membership by UUID
     * @param recipientOnline the recipient is a connected player
     * @param storyGiver the sender is in the recipient's {@code activeGivers}: {@code UNKNOWN} when the
     *                   read failed or was not made (recipient offline)
     * @param stories    the {@code stories} system gate
     * @param discarded  the sender was discarded while loaded and has not been seen since
     */
    public record Facts(boolean modern, @Nullable InteractionPolicy.Decision loaded, TownsteadProbe registry,
                        boolean recipientOnline, TownsteadProbe storyGiver, FeatureGate.Verdict stories,
                        TownsteadProbe discarded) {
    }

    /** The decision as a function, for pure code that cannot reach a server (tests, migration). */
    @FunctionalInterface
    public interface Gate {
        Decision check(UUID sender, UUID recipient);
    }

    private CorrespondencePolicy() {
    }

    /**
     * {@link #contact} bound to {@code server}. With no server, an installation that can have Personas
     * defers everything and any other allows everything, as before 2.0.3.
     */
    public static Gate gate(@Nullable MinecraftServer server) {
        GiverCache givers = new GiverCache();
        return (sender, recipient) -> contact(server, sender, recipient, givers);
    }

    // --- decision ---------------------------------------------------------------------------------

    /** May {@code sender} write to, invite, or be credited by {@code recipient} now? */
    public static Decision contact(@Nullable MinecraftServer server, @Nullable UUID sender, @Nullable UUID recipient) {
        return contact(server, sender, recipient, null);
    }

    /** As above, sharing one recipient's story read across a pass through {@code givers}. */
    public static Decision contact(@Nullable MinecraftServer server, @Nullable UUID sender, @Nullable UUID recipient,
                                   @Nullable GiverCache givers) {
        if (!PersonaAccess.modern()) {
            return new Decision(Verdict.ALLOW, Reason.BASELINE);
        }
        if (server == null || sender == null || recipient == null) {
            return new Decision(Verdict.DEFER, Reason.REGISTRY_UNKNOWN);
        }
        if (!server.isSameThread()) {
            return new Decision(Verdict.DEFER, Reason.OFF_THREAD);
        }
        try {
            return decide(gather(server, sender, recipient, givers));
        } catch (Throwable t) {
            return new Decision(Verdict.DEFER, Reason.REGISTRY_UNKNOWN);
        }
    }

    /**
     * Whether a stored record from {@code sender} may show the sender's (masked) name: depends on
     * Persona membership alone, never on a story with anyone. Unknown membership hides the name.
     */
    public static boolean nameVisible(@Nullable MinecraftServer server, @Nullable UUID sender) {
        if (!PersonaAccess.modern()) {
            return true;
        }
        if (server == null || sender == null || !server.isSameThread()) {
            return false;
        }
        try {
            Entity loaded = loadedSender(server, sender);
            if (loaded != null) {
                InteractionPolicy.Decision decision =
                        InteractionPolicy.evaluate(null, loaded, InteractionPolicy.Surface.REFERENCE);
                if (decision.reason() == InteractionPolicy.Reason.AUTHOR_OWNS) {
                    return false;
                }
            }
            return Townstead.bridge().personaById(server, sender) == TownsteadProbe.NO;
        } catch (Throwable t) {
            return false;
        }
    }

    /** The resolution order of the class javadoc, over gathered facts. */
    public static Decision decide(@Nullable Facts facts) {
        if (facts == null) {
            return new Decision(Verdict.DEFER, Reason.REGISTRY_UNKNOWN);
        }
        if (!facts.modern()) {
            return new Decision(Verdict.ALLOW, Reason.BASELINE);
        }
        // Global membership first: a Persona match blocks whoever the recipient is, wherever it is.
        if (facts.registry() == TownsteadProbe.YES) {
            return new Decision(Verdict.BLOCK, Reason.PERSONA);
        }
        InteractionPolicy.Decision loaded = facts.loaded();
        if (loaded != null) {
            switch (loaded.route()) {
                case NATIVE -> {
                    return new Decision(Verdict.BLOCK, switch (loaded.reason()) {
                        case AUTHOR_OWNS -> Reason.PERSONA;
                        case STORY_OWNS -> Reason.STORY;
                        case COSTUME -> Reason.COSTUME;
                        default -> Reason.NATIVE;
                    });
                }
                // A form that cannot talk (a transformed werewolf) is temporary: wait, do not refuse.
                case SILENT -> {
                    return new Decision(Verdict.DEFER, Reason.FORM);
                }
                case DEFER -> {
                    return new Decision(Verdict.DEFER, Reason.LOADING);
                }
                default -> {
                    // GENERIC for this viewer. With no viewer the story offer was not asked.
                    return facts.recipientOnline() ? new Decision(Verdict.ALLOW, Reason.READY)
                            : new Decision(Verdict.DEFER, Reason.RECIPIENT_OFFLINE);
                }
            }
        }
        if (facts.discarded() != TownsteadProbe.NO) {
            return new Decision(Verdict.DEFER, Reason.DISCARDED_UNSEEN);
        }
        if (facts.registry() != TownsteadProbe.NO) {
            return new Decision(Verdict.DEFER, Reason.REGISTRY_UNKNOWN);
        }
        if (!facts.recipientOnline()) {
            return new Decision(Verdict.DEFER, Reason.RECIPIENT_OFFLINE);
        }
        if (facts.storyGiver() == TownsteadProbe.YES) {
            return new Decision(Verdict.BLOCK, Reason.STORY);
        }
        if (facts.storyGiver() == TownsteadProbe.UNKNOWN) {
            return new Decision(Verdict.DEFER, Reason.STORY_UNKNOWN);
        }
        // Not a Persona, no running story with this player. A story offer is decided on the live
        // villager, so only a verifiably disabled stories system clears it for an unloaded one.
        return facts.stories() == FeatureGate.Verdict.OFF ? new Decision(Verdict.ALLOW, Reason.READY)
                : new Decision(Verdict.DEFER, Reason.STORY_UNRESOLVED);
    }

    // --- gathering --------------------------------------------------------------------------------

    /** One pass's story reads, one per recipient. Never kept beyond the pass, never shared across players. */
    public static final class GiverCache {
        private final Map<UUID, Optional<Set<UUID>>> reads = new HashMap<>();

        Optional<Set<UUID>> givers(ServerPlayer player) {
            return reads.computeIfAbsent(player.getUUID(), id -> Townstead.bridge().storyGivers(player));
        }
    }

    static Facts gather(MinecraftServer server, UUID sender, UUID recipient, @Nullable GiverCache cache) {
        ServerPlayer player = server.getPlayerList().getPlayer(recipient);
        boolean online = player != null && !player.hasDisconnected();
        TownsteadProbe registry = Townstead.bridge().personaById(server, sender);
        Entity loaded = loadedSender(server, sender);
        if (loaded != null) {
            // Seen: a discard hold placed before the ledger was bound cannot outlive it.
            TownsteadIntegrationLedger.villagerPresent(sender);
            InteractionPolicy.Decision decision =
                    InteractionPolicy.evaluate(online ? player : null, loaded, InteractionPolicy.Surface.SOCIAL);
            return new Facts(true, decision, registry, online, TownsteadProbe.UNKNOWN,
                    FeatureGate.Verdict.UNKNOWN, TownsteadProbe.NO);
        }
        TownsteadProbe giver = TownsteadProbe.UNKNOWN;
        if (online) {
            Optional<Set<UUID>> givers = cache != null ? cache.givers(player) : Townstead.bridge().storyGivers(player);
            giver = givers.map(set -> TownsteadProbe.of(set.contains(sender))).orElse(TownsteadProbe.UNKNOWN);
        }
        return new Facts(true, null, registry, online, giver,
                FeatureGate.system(TownsteadSystems.STORIES).verdict(),
                TownsteadIntegrationLedger.discardedUnseen(sender));
    }

    @Nullable
    private static Entity loadedSender(MinecraftServer server, UUID sender) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(sender);
            if (entity != null && entity.isAlive() && !entity.isRemoved()) {
                return entity;
            }
        }
        return null;
    }
}
