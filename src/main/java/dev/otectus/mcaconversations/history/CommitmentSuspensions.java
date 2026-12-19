package dev.otectus.mcaconversations.history;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.compat.state.TownsteadIntegrationSavedData;
import dev.otectus.mcaconversations.compat.state.TownsteadIntegrationState;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Pauses a player's promises to a villager while Townstead owns that villager, so a deadline cannot
 * run out during time the player was not allowed to keep it.
 *
 * <p>A pause is recorded when a meeting with the villager is withheld (the player tried to talk and
 * the interaction went to Townstead). It stores the days left on each outstanding, judgeable promise
 * with a due day. When the pair next meets generically, each paused promise gets a new due day
 * ({@code today + remaining}) before anything is judged. A villager that never becomes generic again
 * keeps its promises outstanding and unjudged: nothing is broken for time nobody could act in.
 *
 * <p>Obligations are identified by a name-based UUID over villager, player, promise id and creation
 * day. Those four values never change for a stored promise, so the identity survives restarts and
 * rewrites without changing the commitment record's own format.
 */
public final class CommitmentSuspensions {

    static final String DEPENDENCY = "townstead_ownership";

    private CommitmentSuspensions() {
    }

    /** The durable identity of one stored promise. */
    static UUID obligationId(UUID villager, UUID player, CommitmentRecord commitment) {
        String key = villager + "|" + player + "|" + commitment.id() + "|" + commitment.createdDay();
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }

    /** Pure: days left on a promise at {@code today}, or empty when it has no clock worth pausing. */
    static OptionalLong remainingDays(CommitmentRecord commitment, long today) {
        if (commitment == null || !commitment.isOutstanding() || !commitment.resolver().isJudgeable()
                || commitment.dueDay().isEmpty()) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(Math.max(0L, commitment.dueDay().getAsLong() - today));
    }

    /** A meeting with this villager was withheld: pause every running promise between the pair. */
    public static void pause(ServerPlayer player, Entity villager) {
        if (player == null || villager == null || !History.enabled()) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        try {
            List<CommitmentRecord> outstanding = History.pair(villager, player)
                    .map(PairHistory::commitments).orElse(List.of());
            if (outstanding.isEmpty()) {
                return;
            }
            long today = WorldClock.gameDay(server);
            String dim = villager.level().dimension().location().toString();
            TownsteadIntegrationSavedData data = TownsteadIntegrationSavedData.get(server);
            for (CommitmentRecord commitment : outstanding) {
                OptionalLong remaining = remainingDays(commitment, today);
                if (remaining.isEmpty()) {
                    continue;
                }
                UUID obligation = obligationId(villager.getUUID(), player.getUUID(), commitment);
                boolean stored = data.mutate(state -> state.suspend(new TownsteadIntegrationState.Suspension(
                        obligation, player.getUUID(), villager.getUUID(), dim, DEPENDENCY,
                        remaining.getAsLong(), TownsteadIntegrationState.UNIT_DAY, today)), ok -> ok);
                if (!stored) {
                    McaConversations.LOGGER.debug("commitment pause store is full; promise left unjudged");
                }
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("commitment pause failed; ignoring", t);
        }
    }

    /**
     * The pair meets generically again: every paused promise resumes with its remaining days counted
     * from today. Runs before the meeting judges anything.
     */
    public static void resume(ServerPlayer player, Entity villager) {
        if (player == null || villager == null || !History.enabled()) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        try {
            TownsteadIntegrationSavedData data = TownsteadIntegrationSavedData.get(server);
            if (data.state().suspendedCount() == 0) {
                return;
            }
            long today = WorldClock.gameDay(server);
            for (CommitmentRecord commitment : History.pair(villager, player)
                    .map(PairHistory::commitments).orElse(List.of())) {
                UUID obligation = obligationId(villager.getUUID(), player.getUUID(), commitment);
                if (data.state().suspension(obligation).isEmpty()) {
                    continue;
                }
                TownsteadIntegrationState.Suspension paused = data.mutate(
                        state -> state.resume(obligation).orElse(null), s -> s != null);
                if (paused != null && commitment.isOutstanding()) {
                    History.reschedule(villager, player, commitment.id(), today + paused.remaining());
                }
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("commitment resume failed; ignoring", t);
        }
    }
}
