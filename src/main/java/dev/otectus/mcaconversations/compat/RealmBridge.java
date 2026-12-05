package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reflection-only access to MCA: Kingdoms' political conversation contract
 * ({@code dev.otectus.mcakingdoms.api.realms.RealmConversationApi}, contract 1, Kingdoms 0.4.0+). Nothing here links a
 * Kingdoms type; every call is total, and without the contract {@link #isAvailable()} is false, so a realm condition
 * fails, a realm action says it is unavailable and a realm commitment is never offered.
 */
public final class RealmBridge {
    static final String API = "dev.otectus.mcakingdoms.api.realms.RealmConversationApi";
    public static final int CONTRACT = 1;
    static final String UNAVAILABLE = "mcaconversations.realm.unavailable";
    private static volatile Boolean available;
    private static boolean reported;
    private static final ConcurrentHashMap<String, Method> METHODS = new ConcurrentHashMap<>();

    /** An action's answer: {@code state} COMMITTED, PENDING_ACKNOWLEDGEMENT, REJECTED or BLOCKED. */
    public record Reply(String state, String reason, String commitment, boolean duplicate) {
        public boolean committed() { return "COMMITTED".equals(state) || "PENDING_ACKNOWLEDGEMENT".equals(state); }
    }

    private RealmBridge() {
    }

    public static boolean isAvailable() {
        Boolean known = available;
        if (known != null) return known;
        boolean ok = false;
        if (KingdomsIdentity.installed().filter(g -> g == KingdomsIdentity.Generation.CURRENT).isPresent()) {
            try { ok = (int) Class.forName(API).getMethod("contractVersion").invoke(null) == CONTRACT; }
            catch (Throwable absent) { ok = false; }
        }
        available = ok;
        return ok;
    }

    static Method method(String name) throws ReflectiveOperationException {
        Method cached = METHODS.get(name);
        if (cached != null) {
            return cached;
        }
        for (Method m : Class.forName(API).getMethods()) {
            if (m.getName().equals(name)) {
                METHODS.putIfAbsent(name, m);
                return m;
            }
        }
        throw new NoSuchMethodException(name);
    }

    /** Formats nullable map values without leaking literal {@code "null"} strings. */
    public static String str(Object value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String text = String.valueOf(value);
        return text.isBlank() ? fallback : text;
    }

    @SuppressWarnings("unchecked")
    public static Optional<Map<String, Object>> context(ServerPlayer viewer, Entity speaker) {
        if (!isAvailable() || viewer == null || speaker == null) return Optional.empty();
        try { return (Optional<Map<String, Object>>) method("context").invoke(null, viewer, speaker); }
        catch (Throwable failure) { report(failure); return Optional.empty(); }
    }

    @SuppressWarnings("unchecked")
    public static Reply act(ServerPlayer viewer, Entity speaker, String action, UUID operation) {
        if (!isAvailable() || viewer == null || speaker == null || action == null) return new Reply("BLOCKED", UNAVAILABLE, "", false);
        try {
            Map<String, Object> answer = (Map<String, Object>) method("act").invoke(null, viewer, speaker, action, operation);
            if (answer == null) {
                return new Reply("BLOCKED", UNAVAILABLE, "", false);
            }
            return new Reply(
                    str(answer.get("state"), "BLOCKED"),
                    str(answer.get("reason"), UNAVAILABLE),
                    str(answer.get("commitment"), ""),
                    Boolean.TRUE.equals(answer.get("duplicate")));
        } catch (Throwable failure) {
            report(failure);
            return new Reply("BLOCKED", UNAVAILABLE, "", false);
        }
    }

    /** {@code PENDING}, {@code KEPT}, {@code BROKEN}, {@code VOID} or {@code UNKNOWN}. */
    public static String commitment(MinecraftServer server, String reference) {
        if (!isAvailable() || server == null || reference == null) return "UNKNOWN";
        try { return String.valueOf(method("commitment").invoke(null, server, reference)); }
        catch (Throwable failure) { report(failure); return "UNKNOWN"; }
    }

    /** Whether the context offers {@code action} to this viewer now. */
    public static boolean offers(ServerPlayer viewer, Entity speaker, String action) {
        return context(viewer, speaker).map(c -> c.get("actions") instanceof List<?> list && list.contains(action)).orElse(false);
    }

    static void report(Throwable failure) {
        if (!reported) {
            reported = true;
            McaConversations.LOGGER.warn("MCA: Kingdoms' political conversation contract failed; realm dialogue is unavailable: {}", failure.toString());
        }
    }
}
