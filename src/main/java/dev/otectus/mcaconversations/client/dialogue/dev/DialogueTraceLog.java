package dev.otectus.mcaconversations.client.dialogue.dev;

import dev.otectus.mcaconversations.McaConversations;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;

/**
 * Opt-in, bounded, zero-PII client interaction trace ring for diagnosing Talk ownership, route
 * grants/revocations, screen transitions, init dispatch counts, offers, selections, heartbeats,
 * and close reasons without logging dialogue text, hidden Persona/story identities, coordinates,
 * or player credentials.
 */
public final class DialogueTraceLog {

    public static final int CAPACITY = 128;

    private static final String RUN_ID = UUID.randomUUID().toString().substring(0, 8);
    private static final Deque<String> RING = new ArrayDeque<>(CAPACITY);
    private static volatile boolean enabled = Boolean.getBoolean("mcaconversations.diag.trace");

    private DialogueTraceLog() {
    }

    public static String runId() {
        return RUN_ID;
    }

    public static boolean enabled() {
        return enabled;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
        if (value) {
            record(0L, "trace", "enabled=true");
        }
    }

    public static void record(long tick, String stage, String detail) {
        if (!enabled) {
            return;
        }
        String line = "[" + RUN_ID + " t=" + tick + "] " + stage + ": " + sanitize(detail);
        synchronized (RING) {
            if (RING.size() >= CAPACITY) {
                RING.removeFirst();
            }
            RING.addLast(line);
        }
        McaConversations.LOGGER.info("[dialogue-trace] {}", line);
    }

    public static List<String> recent(int max) {
        if (max <= 0) {
            return List.of();
        }
        synchronized (RING) {
            int size = RING.size();
            int skip = Math.max(0, size - max);
            List<String> out = new ArrayList<>(Math.min(max, size));
            int i = 0;
            for (String entry : RING) {
                if (i++ >= skip) {
                    out.add(entry);
                }
            }
            return List.copyOf(out);
        }
    }

    public static int size() {
        synchronized (RING) {
            return RING.size();
        }
    }

    public static void clear() {
        synchronized (RING) {
            RING.clear();
        }
    }

    public static String shortUuid(@Nullable UUID id) {
        return id == null ? "-" : id.toString().substring(0, 8);
    }

    private static String sanitize(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String cleaned = raw.replace('\n', ' ').replace('\r', ' ');
        return cleaned.length() <= 240 ? cleaned : cleaned.substring(0, 240);
    }
}
