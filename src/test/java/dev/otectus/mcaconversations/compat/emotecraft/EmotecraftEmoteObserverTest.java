package dev.otectus.mcaconversations.compat.emotecraft;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The name-only binding to Emotecraft's server emote event, against stand-ins shaped like the real
 * classes (checked against Emotecraft 2.2.7 for Forge 1.20.1 and 2.4.12 for NeoForge 1.21.1: an
 * {@code Event<T>} with {@code register(T)}/{@code unregister(T)}, a one-method
 * {@code EmotePlayEvent(emote, UUID)}, and a static {@code isForcedEmote(UUID)}).
 */
class EmotecraftEmoteObserverTest {

    /** Stands in for Player Animator's {@code core.impl.event.Event<T>}. */
    public static final class Event<T> {
        final List<T> listeners = new ArrayList<>();

        public void register(T listener) {
            listeners.add(listener);
        }

        public void unregister(T listener) {
            listeners.remove(listener);
        }
    }

    /** Stands in for {@code KeyframeAnimation}, which is a {@code Supplier<UUID>} in every shipped version. */
    public record Animation(UUID uuid) implements Supplier<UUID> {
        @Override
        public UUID get() {
            return uuid;
        }
    }

    /** Stands in for {@code ServerEmoteEvents}. */
    public static final class Events {
        public static final Event<EmotePlayEvent> EMOTE_PLAY = new Event<>();

        @FunctionalInterface
        public interface EmotePlayEvent {
            void onEmotePlay(Animation emote, UUID userID);
        }
    }

    /** Stands in for {@code ServerEmoteAPI}. */
    public static final class Api {
        static final Set<UUID> FORCED = new HashSet<>();

        public static boolean isForcedEmote(UUID player) {
            return FORCED.contains(player);
        }
    }

    private static final String EVENTS = Events.class.getName();
    private static final String LISTENER = Events.EmotePlayEvent.class.getName();
    private static final String API = Api.class.getName();
    private static final UUID WAVING = UUID.fromString("33b912f8-0aa0-45e6-a2d4-9b5677e6f35c");

    @BeforeEach
    @AfterEach
    void reset() {
        EmotecraftEmoteObserver.resetForTesting();
        Events.EMOTE_PLAY.listeners.clear();
        Api.FORCED.clear();
    }

    private static void install() {
        EmotecraftEmoteObserver.install(EmotecraftEmoteObserverTest.class.getClassLoader(), EVENTS, LISTENER, API);
    }

    private static void fire(UUID emote, UUID player) {
        for (Events.EmotePlayEvent listener : List.copyOf(Events.EMOTE_PLAY.listeners)) {
            listener.onEmotePlay(new Animation(emote), player);
        }
    }

    @Test
    void bindsOneListenerAndReportsWhatAPlayerPlayed() {
        install();
        EmotecraftEmoteObserver.serverStarted(true);
        assertEquals(EmotecraftEmoteObserver.State.ACTIVE, EmotecraftEmoteObserver.state());
        assertEquals(1, Events.EMOTE_PLAY.listeners.size());
        UUID player = UUID.randomUUID();
        fire(WAVING, player);
        assertEquals(List.of(new EmotecraftEmoteObserver.Observation(player, WAVING)), EmotecraftEmoteObserver.drain(16));
        assertEquals(List.of(), EmotecraftEmoteObserver.drain(16), "drained once");
    }

    @Test
    void aSecondWorldInTheSameProcessDoesNotRegisterASecondListener() {
        install();
        EmotecraftEmoteObserver.serverStarted(true);
        EmotecraftEmoteObserver.serverStopped();
        EmotecraftEmoteObserver.serverStarted(true);
        assertEquals(1, Events.EMOTE_PLAY.listeners.size());
    }

    @Test
    void nothingIsAcceptedWhileNoServerRuns() {
        install();
        UUID player = UUID.randomUUID();
        fire(WAVING, player);
        assertTrue(EmotecraftEmoteObserver.drain(16).isEmpty(), "not started yet");
        EmotecraftEmoteObserver.serverStarted(true);
        fire(WAVING, player);
        EmotecraftEmoteObserver.serverStopped();
        assertTrue(EmotecraftEmoteObserver.drain(16).isEmpty(), "a stopped server's emotes do not reach the next");
        fire(WAVING, player);
        assertTrue(EmotecraftEmoteObserver.drain(16).isEmpty());
    }

    @Test
    void onePlayerKeepsOnlyTheirNewestEmoteAndCannotCrowdOthersOut() {
        install();
        EmotecraftEmoteObserver.serverStarted(true);
        UUID spammer = UUID.randomUUID();
        UUID clap = UUID.randomUUID();
        for (int i = 0; i < 1000; i++) {
            fire(i % 2 == 0 ? WAVING : clap, spammer);
        }
        UUID other = UUID.randomUUID();
        fire(WAVING, other);
        List<EmotecraftEmoteObserver.Observation> drained = EmotecraftEmoteObserver.drain(16);
        assertEquals(2, drained.size());
        assertTrue(drained.contains(new EmotecraftEmoteObserver.Observation(spammer, clap)), "the newest wins");
        assertTrue(drained.contains(new EmotecraftEmoteObserver.Observation(other, WAVING)));
    }

    @Test
    void pendingPlayersAreBoundedAndTheDrainIsBounded() {
        install();
        EmotecraftEmoteObserver.serverStarted(true);
        for (int i = 0; i < EmotecraftEmoteObserver.MAX_PENDING + 5; i++) {
            fire(WAVING, UUID.randomUUID());
        }
        assertTrue(EmotecraftEmoteObserver.counters().contains("dropped 5"), EmotecraftEmoteObserver.counters());
        assertEquals(16, EmotecraftEmoteObserver.drain(16).size());
        int rest = EmotecraftEmoteObserver.drain(Integer.MAX_VALUE).size();
        assertEquals(EmotecraftEmoteObserver.MAX_PENDING - 16, rest);
    }

    @Test
    void anEmoteForcedOnAPlayerIsReportedAsForced() {
        install();
        UUID player = UUID.randomUUID();
        assertFalse(EmotecraftEmoteObserver.forced(player));
        Api.FORCED.add(player);
        assertTrue(EmotecraftEmoteObserver.forced(player));
    }

    @Test
    void withoutABindingEverythingCountsAsForcedAndNothingIsHeard() {
        assertTrue(EmotecraftEmoteObserver.forced(UUID.randomUUID()));
        EmotecraftEmoteObserver.serverStarted(false);
        assertEquals(EmotecraftEmoteObserver.State.ABSENT, EmotecraftEmoteObserver.state());
        assertTrue(EmotecraftEmoteObserver.drain(16).isEmpty());
    }

    @Test
    void aMissingMemberLeavesTheObserverUnavailableAndRegistersNothing() {
        EmotecraftEmoteObserver.install(EmotecraftEmoteObserverTest.class.getClassLoader(), EVENTS, LISTENER,
                "no.such.ServerEmoteAPI");
        assertEquals(EmotecraftEmoteObserver.State.UNAVAILABLE, EmotecraftEmoteObserver.state());
        assertTrue(EmotecraftEmoteObserver.detail().contains("ClassNotFoundException"), EmotecraftEmoteObserver.detail());
        assertTrue(Events.EMOTE_PLAY.listeners.isEmpty(), "resolved everything before registering anything");
        EmotecraftEmoteObserver.serverStarted(true);
        assertEquals(EmotecraftEmoteObserver.State.UNAVAILABLE, EmotecraftEmoteObserver.state(), "never half-bound");
    }

    @Test
    void anEventOfTheWrongShapeIsRefused() {
        EmotecraftEmoteObserver.install(EmotecraftEmoteObserverTest.class.getClassLoader(), EVENTS, Api.class.getName(),
                API);
        assertEquals(EmotecraftEmoteObserver.State.UNAVAILABLE, EmotecraftEmoteObserver.state());
        assertTrue(Events.EMOTE_PLAY.listeners.isEmpty());
    }

    /** An animation that is no Supplier, only named accessors: the fallback path. */
    public static final class Named {
        private final UUID uuid;

        Named(UUID uuid) {
            this.uuid = uuid;
        }

        public UUID getUuid() {
            return uuid;
        }
    }

    @Test
    void theEmotesUuidIsReadWithoutKnowingItsClass() {
        assertEquals(WAVING, EmotecraftEmoteObserver.emoteId(new Animation(WAVING)));
        assertEquals(WAVING, EmotecraftEmoteObserver.emoteId(new Named(WAVING)));
        assertNull(EmotecraftEmoteObserver.emoteId(new Object()));
        assertNull(EmotecraftEmoteObserver.emoteId(null));
    }

    @Test
    void anUnreadableEmoteIsCountedAndIgnored() {
        install();
        EmotecraftEmoteObserver.serverStarted(true);
        for (Events.EmotePlayEvent listener : List.copyOf(Events.EMOTE_PLAY.listeners)) {
            listener.onEmotePlay(new Animation(null), UUID.randomUUID());
        }
        assertTrue(EmotecraftEmoteObserver.drain(16).isEmpty());
        assertTrue(EmotecraftEmoteObserver.counters().contains("unreadable 1"), EmotecraftEmoteObserver.counters());
    }
}
