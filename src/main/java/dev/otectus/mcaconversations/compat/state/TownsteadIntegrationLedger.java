package dev.otectus.mcaconversations.compat.state;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import net.minecraft.server.MinecraftServer;

import javax.annotation.Nullable;
import java.util.Set;

/**
 * Server-side access to {@link TownsteadIntegrationSavedData} for the code that announces Townstead
 * transitions. Bound to the running server at start and released at stop; with no server bound (tests,
 * early startup) every claim succeeds and nothing is stored, which is exactly the pre-2.0.3 behaviour.
 */
public final class TownsteadIntegrationLedger {

    private static volatile MinecraftServer server;

    private TownsteadIntegrationLedger() {
    }

    public static void serverStarted(MinecraftServer started) {
        server = started;
        try {
            TownsteadIntegrationSavedData data = TownsteadIntegrationSavedData.get(started);
            if (!data.state().writable()) {
                McaConversations.LOGGER.warn("Townstead integration state was written by a newer build; "
                        + "it is kept unchanged and not updated this session");
            } else if (data.state().quarantined() > 0) {
                McaConversations.LOGGER.warn("Townstead integration state: {} malformed row(s) dropped",
                        data.state().quarantined());
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Townstead integration state could not be opened", t);
        }
    }

    public static void serverStopped() {
        server = null;
    }

    /** How long a claim is kept: the longest gossip retention, at least one day. */
    static long retentionTicks() {
        try {
            return Math.max(1L, McaConversationsConfig.COMMON.gossipRetentionDays.get()) * 24000L;
        } catch (Throwable t) {
            return 7L * 24000L;
        }
    }

    /**
     * Claims an event identity once. A raw origin string is hashed so no third-party text is stored.
     * False on a replay, or when the ledger is full of live claims (the news is skipped, never a live
     * claim dropped).
     */
    public static boolean claim(@Nullable String identity, long gameTime) {
        MinecraftServer bound = server;
        if (bound == null || identity == null || identity.isEmpty()) {
            return true;
        }
        try {
            String key = identity.length() == 64 && identity.chars().allMatch(c -> Character.digit(c, 16) >= 0)
                    ? identity : TownsteadIntegrationState.eventKey(identity);
            TownsteadIntegrationSavedData data = TownsteadIntegrationSavedData.get(bound);
            if (!data.state().writable()) {
                return true;
            }
            return data.mutate(state -> state.claim(key, gameTime, gameTime + retentionTicks()), ok -> ok);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Townstead integration claim failed; announcing as before", t);
            return true;
        }
    }

    /**
     * Records the world's Switchboard as one partition per system. Turning a system back on is a
     * genuine edge the store sequences; callers that keep their own baselines reseed silently after it.
     */
    public static void switchboard(Set<String> disabled, Set<String> known, long gameTime) {
        MinecraftServer bound = server;
        if (bound == null) {
            return;
        }
        try {
            TownsteadIntegrationSavedData data = TownsteadIntegrationSavedData.get(bound);
            for (String system : known) {
                data.mutate(state -> state.observe("*", "switchboard", null, null, system,
                                disabled.contains(system) ? "off" : "on", gameTime),
                        o -> o.edge() == TownsteadIntegrationState.Edge.SEEDED
                                || o.edge() == TownsteadIntegrationState.Edge.CHANGED);
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Townstead switchboard record failed; ignoring", t);
        }
    }

    /** The partition kind recording an MCA villager discarded while loaded under a modern install. */
    static final String PRESENCE = "villager_presence";
    static final String AWAY = "away";

    /**
     * Records that a loaded MCA villager was discarded (not killed, not unloaded) while a modern
     * Townstead was installed. Townstead's {@code WildCostume.revert} does exactly that when it turns a
     * villager into a costumed mob under a new UUID, and may later convert the mob back, so the old UUID
     * is neither gone nor an ordinary absent friend: its correspondence waits until it is seen again.
     * One row per such villager; under the transition cap the row is skipped and logged.
     */
    public static void villagerDiscarded(@Nullable java.util.UUID villager, long gameTime) {
        MinecraftServer bound = server;
        if (bound == null || villager == null) {
            return;
        }
        try {
            TownsteadIntegrationState.Observation result = TownsteadIntegrationSavedData.get(bound).mutate(
                    state -> state.observe("*", PRESENCE, villager, null, null, AWAY, gameTime),
                    o -> o.edge() == TownsteadIntegrationState.Edge.SEEDED
                            || o.edge() == TownsteadIntegrationState.Edge.CHANGED);
            if (result.edge() == TownsteadIntegrationState.Edge.SKIPPED) {
                McaConversations.LOGGER.debug("Townstead integration state full or read-only; a discarded "
                        + "villager's correspondence is not held");
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Townstead discard record failed; ignoring", t);
        }
    }

    /** The villager is in a level again (or died, which other stores handle): the record goes. */
    public static void villagerPresent(@Nullable java.util.UUID villager) {
        MinecraftServer bound = server;
        if (bound == null || villager == null) {
            return;
        }
        try {
            TownsteadIntegrationSavedData data = TownsteadIntegrationSavedData.get(bound);
            if (data.state().transition("*", PRESENCE, villager, null, null).isPresent()) {
                data.mutate(state -> state.forgetTransition("*", PRESENCE, villager, null, null), changed -> changed);
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Townstead presence record failed; ignoring", t);
        }
    }

    /**
     * Whether {@link #villagerDiscarded} recorded this villager and it has not been seen since:
     * {@code UNKNOWN} when the state cannot be read, {@code NO} with no server bound (tests, startup).
     */
    public static dev.otectus.mcaconversations.compat.TownsteadProbe discardedUnseen(@Nullable java.util.UUID villager) {
        MinecraftServer bound = server;
        if (bound == null || villager == null) {
            return dev.otectus.mcaconversations.compat.TownsteadProbe.NO;
        }
        try {
            return dev.otectus.mcaconversations.compat.TownsteadProbe.of(TownsteadIntegrationSavedData.get(bound)
                    .state().transition("*", PRESENCE, villager, null, null)
                    .map(t -> AWAY.equals(t.baseline())).orElse(false));
        } catch (Throwable t) {
            return dev.otectus.mcaconversations.compat.TownsteadProbe.UNKNOWN;
        }
    }

    /** Prunes expired claims; called on the slow maintenance cadence. */
    public static void prune(long gameTime) {
        MinecraftServer bound = server;
        if (bound == null) {
            return;
        }
        try {
            TownsteadIntegrationSavedData data = TownsteadIntegrationSavedData.get(bound);
            data.mutate(state -> state.prune(gameTime), changed -> changed);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Townstead integration prune failed; ignoring", t);
        }
    }

    /** For the status command: transitions, claims, paused promises, dropped rows, writability. */
    public static String summary() {
        MinecraftServer bound = server;
        if (bound == null) {
            return "not loaded";
        }
        TownsteadIntegrationState state = TownsteadIntegrationSavedData.get(bound).state();
        return state.transitionCount() + " baselines, " + state.seenCount() + " claims, "
                + state.suspendedCount() + " paused promises" + (state.quarantined() > 0
                ? ", " + state.quarantined() + " malformed rows dropped" : "")
                + (state.writable() ? "" : ", read-only (newer format)");
    }
}
