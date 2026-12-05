package dev.otectus.mcaconversations.compat.emotecraft;

import dev.otectus.mcaconversations.McaConversations;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * The server-side source of "a player just played this emote" for villagers' optional answers (handoff
 * §9.4), bound to Emotecraft by name only. No Emotecraft or Player Animator type is linked: the
 * listener is a {@link Proxy} of Emotecraft's own {@code ServerEmoteEvents$EmotePlayEvent}, registered
 * on its {@code EMOTE_PLAY} event through reflection, so a server without Emotecraft never resolves any
 * of it and this class loads anywhere.
 *
 * <h2>What counts as an occurrence</h2>
 *
 * <p>Emotecraft fires {@code EMOTE_PLAY} on the server when it accepts an emote stream from a player's
 * own connection, after its verification event, and when another mod plays one through its server API.
 * The user id it passes is the one it took from the sending connection, so the player is authenticated
 * by the network layer, not by anything a packet claims. The emote itself is the client's: its UUID is
 * as reliable as the client that sent it, which is why a villager's answer is cosmetic, budgeted and
 * mapped only for UUIDs a rule names. An emote another mod forced onto a player is not something the
 * player did, and is dropped when the drain sees it (Emotecraft records the forced flag before firing).
 *
 * <h2>Threads</h2>
 *
 * <p>Emotecraft fires the event from its network handler — on Forge 1.20.1 the netty thread, without a
 * hand-off — so the listener does one thing: it records the newest emote per player in a bounded map.
 * Everything that reads the world happens on the server thread, from {@link #drain}. One player's spam
 * replaces their own pending entry and cannot crowd anybody else out.
 *
 * <h2>When it cannot be trusted</h2>
 *
 * <p>Any missing class, field or method leaves the observer {@link State#UNAVAILABLE} with the reason,
 * reported by {@code /conversations expressions status}; it is never half-bound. Emotecraft absent is
 * {@link State#ABSENT}. Either way villagers simply do not answer emotes, and nothing else changes.
 */
public final class EmotecraftEmoteObserver {

    public static final String MOD_ID = "emotecraft";
    static final String EVENTS_CLASS = "io.github.kosmx.emotes.api.events.server.ServerEmoteEvents";
    static final String LISTENER_CLASS = "io.github.kosmx.emotes.api.events.server.ServerEmoteEvents$EmotePlayEvent";
    static final String API_CLASS = "io.github.kosmx.emotes.api.events.server.ServerEmoteAPI";
    /** Most players with an emote waiting for the drain; a player already waiting replaces their own. */
    static final int MAX_PENDING = 256;

    /** Whether this server can observe player emotes at all. */
    public enum State {
        /** Not installed yet: no server has started in this JVM. */
        NOT_INSTALLED,
        /** Emotecraft is not loaded. */
        ABSENT,
        /** Emotecraft is loaded but its server API did not bind; see {@link #detail()}. */
        UNAVAILABLE,
        /** Listening to Emotecraft's server-side emote events. */
        ACTIVE
    }

    /** One emote a player played, as Emotecraft's server reported it. */
    public record Observation(UUID player, UUID emote) {
    }

    /** The bound reflective surface. Package-private so a test can bind it to stand-in classes. */
    static final class Binding {
        private final Object event;
        private final Method unregister;
        private final Object listener;
        private final Method isForced;

        private Binding(Object event, Method unregister, Object listener, Method isForced) {
            this.event = event;
            this.unregister = unregister;
            this.listener = listener;
            this.isForced = isForced;
        }

        /**
         * Resolves everything first and registers last, so a failure at any step registers nothing.
         *
         * @throws ReflectiveOperationException when any member is missing or of the wrong shape
         */
        static Binding bind(ClassLoader loader, String eventsClass, String listenerClass, String apiClass,
                            InvocationHandler handler) throws ReflectiveOperationException {
            Class<?> events = Class.forName(eventsClass, true, loader);
            Class<?> listenerType = Class.forName(listenerClass, true, loader);
            Class<?> api = Class.forName(apiClass, true, loader);
            if (!listenerType.isInterface()) {
                throw new NoSuchMethodException(listenerClass + " is not an interface");
            }
            Method callback = null;
            for (Method method : listenerType.getMethods()) {
                if (Modifier.isAbstract(method.getModifiers())) {
                    if (callback != null) {
                        throw new NoSuchMethodException(listenerClass + " has more than one abstract method");
                    }
                    callback = method;
                }
            }
            if (callback == null || !"onEmotePlay".equals(callback.getName()) || callback.getParameterCount() != 2
                    || callback.getParameterTypes()[1] != UUID.class) {
                throw new NoSuchMethodException(listenerClass + ".onEmotePlay(emote, UUID) not found");
            }
            Object event = events.getField("EMOTE_PLAY").get(null);
            if (event == null) {
                throw new NoSuchFieldException(eventsClass + ".EMOTE_PLAY is null");
            }
            Method register = event.getClass().getMethod("register", Object.class);
            Method unregister = event.getClass().getMethod("unregister", Object.class);
            Method isForced = api.getMethod("isForcedEmote", UUID.class);
            if (!Modifier.isStatic(isForced.getModifiers()) || isForced.getReturnType() != boolean.class) {
                throw new NoSuchMethodException(apiClass + ".isForcedEmote(UUID) is not a static boolean");
            }
            Object listener = Proxy.newProxyInstance(listenerType.getClassLoader(), new Class<?>[]{listenerType},
                    handler);
            register.invoke(event, listener);
            return new Binding(event, unregister, listener, isForced);
        }

        boolean forced(UUID player) {
            try {
                return Boolean.TRUE.equals(isForced.invoke(null, player));
            } catch (Throwable t) {
                // Unreadable: treat as forced. An answer to something the player may not have done is
                // worse than one missed answer.
                return true;
            }
        }

        void unbind() {
            try {
                unregister.invoke(event, listener);
            } catch (Throwable ignored) {
                // Emotecraft's event outlives this JVM's servers anyway; a stale listener drops everything.
            }
        }
    }

    private static final Map<UUID, UUID> PENDING = new ConcurrentHashMap<>();
    private static final AtomicLong RECEIVED = new AtomicLong();
    private static final AtomicLong DROPPED = new AtomicLong();
    private static final AtomicLong UNREADABLE = new AtomicLong();
    private static volatile Binding binding;
    private static volatile State state = State.NOT_INSTALLED;
    private static volatile String detail = "";
    private static volatile boolean accepting;

    private EmotecraftEmoteObserver() {
    }

    /**
     * A server started: binds once per JVM when Emotecraft is loaded, and starts accepting. Idempotent,
     * so an integrated server opening a second world does not register a second listener.
     *
     * @param emotecraftLoaded whether the loader reports Emotecraft present
     */
    public static synchronized void serverStarted(boolean emotecraftLoaded) {
        PENDING.clear();
        if (binding == null && state != State.UNAVAILABLE) {
            if (!emotecraftLoaded) {
                state = State.ABSENT;
                detail = "Emotecraft is not installed";
            } else {
                install(EmotecraftEmoteObserver.class.getClassLoader(), EVENTS_CLASS, LISTENER_CLASS, API_CLASS);
            }
        }
        accepting = binding != null;
    }

    /** The server stopped: nothing more is accepted, and nothing pending survives into the next world. */
    public static void serverStopped() {
        accepting = false;
        PENDING.clear();
    }

    /** Binds to the named classes; a test calls this with stand-ins. */
    static synchronized void install(ClassLoader loader, String eventsClass, String listenerClass, String apiClass) {
        try {
            binding = Binding.bind(loader, eventsClass, listenerClass, apiClass, EmotecraftEmoteObserver::invoke);
            state = State.ACTIVE;
            detail = "listening to Emotecraft's server emote events";
            McaConversations.LOGGER.info("Emotecraft found: villagers can answer players' emotes when "
                    + "[expressions] playerEmoteResponses is on");
        } catch (Throwable t) {
            binding = null;
            state = State.UNAVAILABLE;
            detail = "Emotecraft's server API did not bind (" + t.getClass().getSimpleName()
                    + (t.getMessage() == null ? "" : ": " + t.getMessage()) + ")";
            McaConversations.LOGGER.warn("Emotecraft is installed but its server emote events could not be bound; "
                    + "villagers will not answer players' emotes: {}", detail);
        }
    }

    /** The proxy's one behaviour: record the newest emote per player. Never throws into Emotecraft. */
    private static Object invoke(Object proxy, Method method, Object[] args) {
        switch (method.getName()) {
            case "onEmotePlay" -> {
                try {
                    record(args);
                } catch (Throwable ignored) {
                    // Emotecraft's network handler is no place for this mod's failure.
                }
                return null;
            }
            case "hashCode" -> {
                return System.identityHashCode(proxy);
            }
            case "equals" -> {
                return args != null && args.length == 1 && proxy == args[0];
            }
            case "toString" -> {
                return "mcaconversations player-emote observer";
            }
            default -> {
                return null;
            }
        }
    }

    private static void record(Object[] args) {
        if (!accepting || args == null || args.length != 2 || !(args[1] instanceof UUID player)) {
            return;
        }
        RECEIVED.incrementAndGet();
        UUID emote = emoteId(args[0]);
        if (emote == null) {
            UNREADABLE.incrementAndGet();
            return;
        }
        if (PENDING.size() >= MAX_PENDING && !PENDING.containsKey(player)) {
            DROPPED.incrementAndGet();
            return;
        }
        PENDING.put(player, emote);
    }

    /**
     * The emote's UUID. Player Animator's {@code KeyframeAnimation} is a {@code Supplier<UUID>} in every
     * version Emotecraft has shipped on 1.20.1 and 1.21.1, which needs no reflection; {@code getUuid()}
     * is the fallback should that ever stop being true.
     */
    static UUID emoteId(Object emote) {
        if (emote instanceof Supplier<?> supplier) {
            try {
                if (supplier.get() instanceof UUID id) {
                    return id;
                }
            } catch (Throwable ignored) {
                // Fall through to the named accessor.
            }
        }
        if (emote == null) {
            return null;
        }
        try {
            Object id = emote.getClass().getMethod("getUuid").invoke(emote);
            return id instanceof UUID uuid ? uuid : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Server thread: removes and returns at most {@code max} pending observations, in no particular
     * player order. Each player appears at most once.
     */
    public static List<Observation> drain(int max) {
        if (PENDING.isEmpty() || max <= 0) {
            return List.of();
        }
        List<Observation> out = new ArrayList<>(Math.min(max, PENDING.size()));
        Iterator<Map.Entry<UUID, UUID>> entries = PENDING.entrySet().iterator();
        while (entries.hasNext() && out.size() < max) {
            Map.Entry<UUID, UUID> entry = entries.next();
            entries.remove();
            out.add(new Observation(entry.getKey(), entry.getValue()));
        }
        return out;
    }

    /** Whether the emote this player is playing right now was forced on them by another mod or a command. */
    public static boolean forced(UUID player) {
        Binding bound = binding;
        return bound == null || bound.forced(player);
    }

    public static State state() {
        return state;
    }

    public static String detail() {
        return detail;
    }

    /** Diagnostics: events received, ignored as unreadable, and dropped at the pending bound. */
    public static String counters() {
        return "received " + RECEIVED.get() + ", unreadable " + UNREADABLE.get() + ", dropped " + DROPPED.get()
                + ", pending " + PENDING.size();
    }

    /** Tests only: forgets the binding (unregistering it) so another test can bind afresh. */
    static synchronized void resetForTesting() {
        Binding bound = binding;
        if (bound != null) {
            bound.unbind();
        }
        binding = null;
        state = State.NOT_INSTALLED;
        detail = "";
        accepting = false;
        PENDING.clear();
        RECEIVED.set(0);
        DROPPED.set(0);
        UNREADABLE.set(0);
    }
}
