package dev.otectus.mcaconversations.network;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The last {@link PresentationCapabilitiesC2S} each connected player sent. Server-side, transient, and
 * bounded by the number of connected players; forgotten on logout.
 *
 * <p>Absence means "shows everything", which is also what an old-protocol client would have meant —
 * though an old client cannot connect at all, since the channel requires protocol equality.
 */
public final class PresentationPreferences {

    private static final int MAX_PLAYERS = 1024;
    private static final long RESYNC_COOLDOWN_NANOS = 1_000_000_000L;
    private static final Map<UUID, PresentationCapabilitiesC2S> PREFERENCES = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_RESYNC_NANOS = new ConcurrentHashMap<>();

    private PresentationPreferences() {
    }

    static void record(UUID player, PresentationCapabilitiesC2S capabilities) {
        if (player == null || capabilities == null) {
            return;
        }
        if (PREFERENCES.size() >= MAX_PLAYERS && !PREFERENCES.containsKey(player)) {
            return;
        }
        boolean signalsWereOff = !wantsSignals(player);
        PREFERENCES.put(player, capabilities);
        if (signalsWereOff && capabilities.signals()) {
            long now = System.nanoTime();
            Long prev = LAST_RESYNC_NANOS.get(player);
            if (prev == null || (now - prev) >= RESYNC_COOLDOWN_NANOS) {
                LAST_RESYNC_NANOS.put(player, now);
                // Turned back on: the next refresh owes this player a full snapshot.
                dev.otectus.mcaconversations.attention.AttentionService.requestResync(player);
            }
        }
    }

    /** Whether this player's client draws villager gestures. */
    public static boolean wantsGestures(UUID player) {
        PresentationCapabilitiesC2S known = player == null ? null : PREFERENCES.get(player);
        return known == null || known.gestures();
    }

    /** Whether this player's client draws attention signals. */
    public static boolean wantsSignals(UUID player) {
        PresentationCapabilitiesC2S known = player == null ? null : PREFERENCES.get(player);
        return known == null || known.signals();
    }

    public static void forget(UUID player) {
        if (player != null) {
            PREFERENCES.remove(player);
            LAST_RESYNC_NANOS.remove(player);
        }
    }

    public static void reset() {
        PREFERENCES.clear();
        LAST_RESYNC_NANOS.clear();
    }
}
