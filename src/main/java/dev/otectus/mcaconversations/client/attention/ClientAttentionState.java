package dev.otectus.mcaconversations.client.attention;

import dev.otectus.mcaconversations.network.AttentionDeltaS2C;
import dev.otectus.mcaconversations.network.AttentionEntry;
import dev.otectus.mcaconversations.network.AttentionSnapshotS2C;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The attention signals this client was sent, exactly as sent (handoff §8.2). Client thread only.
 *
 * <p>A snapshot replaces everything. A delta applies only when it is the next revision of the same
 * epoch; anything else — a gap, a stale epoch — is discarded and the client waits for the snapshot the
 * server sends on its next refresh rather than guessing. Entries expire on their own lease, so a removal
 * the client never received cannot leave a ghost bubble behind.
 *
 * <p>Holds no more than the server sent this player, which is only what this player may see.
 */
public final class ClientAttentionState {

    /** One received entry, with the client tick it first appeared at (for the entrance animation). */
    public record Shown(AttentionEntry entry, long appearedTick) {
    }

    private static final Map<UUID, Shown> ENTRIES = new LinkedHashMap<>();
    private static long epoch = Long.MIN_VALUE;
    private static long revision = -1L;
    private static long clientTick;
    private static long discarded;

    private ClientAttentionState() {
    }

    public static void snapshot(AttentionSnapshotS2C message) {
        if (message.epoch() < epoch) {
            discarded++;
            return;
        }
        Map<UUID, Shown> previous = Map.copyOf(ENTRIES);
        ENTRIES.clear();
        for (AttentionEntry entry : message.entries()) {
            Shown before = previous.get(entry.actor());
            ENTRIES.put(entry.actor(), new Shown(entry, before != null && before.entry().token() == entry.token()
                    ? before.appearedTick() : clientTick));
        }
        epoch = message.epoch();
        revision = message.revision();
    }

    public static void delta(AttentionDeltaS2C message) {
        if (message.epoch() != epoch || message.revision() != revision + 1L) {
            discarded++;
            return;
        }
        for (UUID removed : message.removals()) {
            ENTRIES.remove(removed);
        }
        for (AttentionEntry entry : message.upserts()) {
            Shown before = ENTRIES.get(entry.actor());
            ENTRIES.put(entry.actor(), new Shown(entry, before != null && before.entry().token() == entry.token()
                    ? before.appearedTick() : clientTick));
        }
        revision = message.revision();
    }

    /** Once per client tick: drop entries whose lease ran out. */
    public static void tick(long levelGameTime) {
        clientTick++;
        ENTRIES.values().removeIf(shown -> shown.entry().expiry() < levelGameTime);
    }

    public static Optional<AttentionEntry> entry(UUID villager) {
        Shown shown = villager == null ? null : ENTRIES.get(villager);
        return shown == null ? Optional.empty() : Optional.of(shown.entry());
    }

    public static List<Shown> all() {
        return List.copyOf(ENTRIES.values());
    }

    public static long clientTick() {
        return clientTick;
    }

    public static long discarded() {
        return discarded;
    }

    /** Disconnect or world change on this client. */
    public static void clear() {
        ENTRIES.clear();
        epoch = Long.MIN_VALUE;
        revision = -1L;
    }
}
