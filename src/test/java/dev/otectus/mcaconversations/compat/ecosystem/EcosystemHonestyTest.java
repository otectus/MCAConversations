package dev.otectus.mcaconversations.compat.ecosystem;

import dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EcosystemHonestyTest {

    @Test
    void ourOwnActivitiesAreNotReportedAsAnInstalledCompanion() {
        SocialActivityOrchestrator.registerBuiltInAdapters();
        IntegrationRegistry.Entry activities = FutureSocialContracts.probeAll().stream()
                .filter(entry -> entry.id().equals("mca_activities")).findFirst().orElseThrow();
        assertEquals(IntegrationStatus.CONTRACT_ONLY, activities.status());
    }

    @Test
    void aPerformanceIsHeardOnceAndNotAgainWithinTheCooldown() {
        UUID performer = UUID.randomUUID();
        Optional<String> lute = Optional.of("lute");
        long step = EffectiveInstrumentsBridge.SAMPLE_INTERVAL_TICKS;
        try {
            assertFalse(EffectiveInstrumentsBridge.observe(performer, lute, 0L), "a single look is not enough");
            assertTrue(EffectiveInstrumentsBridge.observe(performer, lute, step));
            assertFalse(EffectiveInstrumentsBridge.observe(performer, lute, 2 * step), "still the same performance");

            assertFalse(EffectiveInstrumentsBridge.observe(performer, Optional.empty(), 3 * step));
            assertFalse(EffectiveInstrumentsBridge.observe(performer, lute, 4 * step));
            assertFalse(EffectiveInstrumentsBridge.observe(performer, lute, 5 * step), "stopped and restarted too soon");

            long later = step + EffectiveInstrumentsBridge.PERFORMANCE_COOLDOWN_TICKS;
            assertTrue(EffectiveInstrumentsBridge.observe(performer, lute, later));
        } finally {
            EffectiveInstrumentsBridge.clearPlayer(performer);
        }
    }

    public record FakeMobileState(String instrumentId) {
    }

    public static final class FakeInstrumentsApi {
        public static FakeMobileState getMobileState(String playerToken) {
            if ("throw".equals(playerToken)) {
                throw new IllegalStateException("transient mobile state glitch");
            }
            if ("idle".equals(playerToken)) {
                return null;
            }
            return new FakeMobileState("effectiveinstruments:" + playerToken);
        }
    }

    @Test
    void boundHandlesResolveOnceAndSurviveTransientRuntimeFailure() {
        EffectiveInstrumentsBridge.reset();
        try {
            var bound = EffectiveInstrumentsBridge.bindHandles(FakeInstrumentsApi.class, String.class);
            assertTrue(bound.isPresent(), "MethodHandles must bind cleanly against public API shape");
            assertEquals(Optional.of("effectiveinstruments:flute"),
                    EffectiveInstrumentsBridge.pollWithHandles(bound.get(), "flute"));
            assertEquals(Optional.empty(),
                    EffectiveInstrumentsBridge.pollWithHandles(bound.get(), "throw"),
                    "transient runtime error must return empty without crashing");
            assertEquals(Optional.of("effectiveinstruments:lute"),
                    EffectiveInstrumentsBridge.pollWithHandles(bound.get(), "lute"),
                    "subsequent polls must still work after a transient runtime error");
            assertEquals(Optional.empty(),
                    EffectiveInstrumentsBridge.pollWithHandles(bound.get(), "idle"));
        } finally {
            EffectiveInstrumentsBridge.reset();
        }
    }
}
