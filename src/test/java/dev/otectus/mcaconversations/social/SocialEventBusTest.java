package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventView;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.api.v1.spi.SocialEventListener;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.social.budget.SocialBudgets;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SocialEventBusTest {

    @BeforeEach
    @AfterEach
    void clean() {
        SocialEventBus.reset();
        SocialBudgets.resetCounters();
        SocialExtensionRegistry.instance().clearAllForTesting();
    }

    @Test
    void enforcesQueueCapacityDedupeAndHopBudget() {
        UUID duplicateId = UUID.randomUUID();
        SocialEventView first = sampleEvent(duplicateId, 0, Map.of());
        assertTrue(SocialEventBus.publish(first));
        assertFalse(SocialEventBus.publish(first), "Duplicate eventId must be dropped");
        assertEquals(1L, SocialBudgets.snapshot().eventsDeduped());

        SocialEventView overHop = sampleEvent(UUID.randomUUID(), SocialBudgets.MAX_CROSS_MOD_HOPS + 1, Map.of());
        assertFalse(SocialEventBus.publish(overHop), "Events exceeding max cross-mod hop budget must drop");
        assertEquals(1L, SocialBudgets.snapshot().eventsHopTruncated());

        for (int i = 1; i < SocialBudgets.MAX_EVENT_QUEUE_CAPACITY; i++) {
            assertTrue(SocialEventBus.publish(sampleEvent(UUID.randomUUID(), 0, Map.of())));
        }
        assertFalse(SocialEventBus.publish(sampleEvent(UUID.randomUUID(), 0, Map.of())), "Overflow event must drop");
        assertEquals(1L, SocialBudgets.snapshot().eventsOverflowed());
    }

    @Test
    void recursionDepthGuardsInfiniteLoopAndIsolatesListenerExceptions() {
        AtomicInteger delivered = new AtomicInteger();
        SocialExtensionRegistry.instance().registerEventListener(new SocialEventListener() {
            @Override
            public ResourceLocation id() {
                return ResourceLocation.fromNamespaceAndPath("test", "failing");
            }

            @Override
            public void onSocialEvent(MinecraftServer server, SocialEventView event) {
                throw new IllegalStateException("boom");
            }
        });
        SocialExtensionRegistry.instance().registerEventListener(new SocialEventListener() {
            @Override
            public ResourceLocation id() {
                return ResourceLocation.fromNamespaceAndPath("test", "reemitter");
            }

            @Override
            public void onSocialEvent(MinecraftServer server, SocialEventView event) {
                delivered.incrementAndGet();
                SocialEventBus.publish(sampleEvent(UUID.randomUUID(), event.hopDepth() + 1, Map.of()));
                SocialEventBus.drain(server, 8);
            }
        });

        assertTrue(SocialEventBus.publish(sampleEvent(UUID.randomUUID(), 0, Map.of())));
        int drained = SocialEventBus.drain(null, 8);
        assertEquals(1, drained);
        assertEquals(SocialBudgets.MAX_EVENT_RECURSION_DEPTH, delivered.get(),
                "Nested drains must stop at MAX_EVENT_RECURSION_DEPTH");
        assertEquals(1L, SocialBudgets.snapshot().eventsRecursionGuarded());
        assertTrue(SocialBudgets.snapshot().listenerErrors() >= 1L);
    }

    private static SocialEventView sampleEvent(UUID id, int hopDepth, Map<String, String> payload) {
        return new SocialEventView(
                id,
                SocialEventType.MEANINGFUL_TOPIC_DISCUSSED,
                ResourceLocation.fromNamespaceAndPath("mcaconversations", "test"),
                Optional.empty(),
                Optional.empty(),
                Set.of(),
                Optional.empty(),
                10L,
                240000L,
                Optional.of(id),
                hopDepth,
                SocialEventVisibility.PARTICIPANTS_ONLY,
                payload);
    }
}
