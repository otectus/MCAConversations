package dev.otectus.mcaconversations.scene;

import dev.otectus.mcaconversations.chat.ChatDelivery;
import dev.otectus.mcaconversations.chat.ChatModeScheduler;
import dev.otectus.mcaconversations.chat.GreetOnApproach;
import dev.otectus.mcaconversations.conversation.DeliveryIntent;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Atomic pre-speak reservation tests for villager initiatives: while a raised line is in flight
 * neither the same pair nor another villager in the crowd can speak for the same player; synchronous
 * delivery, delayed delivery, dropped lines, and stale receipts are all handled deterministically.
 */
class InitiativeDeliveryTest {

    @AfterEach
    void reset() {
        InitiativePlanner.resetPending();
        InitiativeGate.reset();
        ChatModeScheduler.reset();
    }

    @Test
    void nothingIsPendingUntilALineIsQueued() {
        UUID player = UUID.randomUUID();
        assertFalse(InitiativePlanner.pending("villager|player", 100L));
        assertFalse(InitiativePlanner.hasPlayerPendingReservation(player, 100L));
    }

    @Test
    void preSpeakReservationBlocksPairAndPlayerUntilConsumedOrReleased() {
        UUID player = UUID.randomUUID();
        long token = InitiativePlanner.reserve("villagerA|" + player, player, 100L);
        assertTrue(token > 0);
        assertTrue(InitiativePlanner.pending("villagerA|" + player, 120L));
        assertTrue(InitiativePlanner.hasPlayerPendingReservation(player, 120L),
                "crowd must see player as reserved while one initiative is in flight");

        // Second reservation for same pair is rejected while active.
        assertTrue(InitiativePlanner.reserve("villagerA|" + player, player, 120L) < 0);

        // Stale token cannot consume the live reservation.
        assertFalse(InitiativePlanner.consumeReservation("villagerA|" + player, player, token + 99));
        assertTrue(InitiativePlanner.pending("villagerA|" + player, 120L));

        // Matching token consumes cleanly (synchronous or delayed delivery).
        assertTrue(InitiativePlanner.consumeReservation("villagerA|" + player, player, token));
        assertFalse(InitiativePlanner.pending("villagerA|" + player, 120L));
        assertFalse(InitiativePlanner.hasPlayerPendingReservation(player, 120L));
        // Double consumption is a no-op.
        assertFalse(InitiativePlanner.consumeReservation("villagerA|" + player, player, token));
    }

    @Test
    void droppedLineReleasesReservationImmediatelyAndLapsesAtTtl() {
        UUID player = UUID.randomUUID();
        long token1 = InitiativePlanner.reserve("villager|" + player, player, 100L);
        assertTrue(token1 > 0);
        InitiativePlanner.releaseReservation("villager|" + player, player, token1);
        assertFalse(InitiativePlanner.pending("villager|" + player, 101L));
        assertFalse(InitiativePlanner.hasPlayerPendingReservation(player, 101L));

        // Even without explicit release, reservation lapses cleanly at TTL.
        long token2 = InitiativePlanner.reserve("villager|" + player, player, 200L);
        assertTrue(token2 > 0);
        assertTrue(InitiativePlanner.pending("villager|" + player, 250L));
        assertFalse(InitiativePlanner.pending("villager|" + player, 200L + InitiativePlanner.PENDING_TTL_TICKS));
        assertFalse(InitiativePlanner.hasPlayerPendingReservation(player, 200L + InitiativePlanner.PENDING_TTL_TICKS));
    }

    @Test
    void expiredReservationCannotCommitAfterNewerSpeakerReservedPlayerSlot() {
        UUID player = UUID.randomUUID();
        long staleToken = InitiativePlanner.reserve("villagerA|" + player, player, 100L);
        assertTrue(staleToken > 0);

        // At tick 305 (past TTL 200), villagerA's reservation expired and villagerB reserves the player slot.
        long replacementToken = InitiativePlanner.reserve("villagerB|" + player, player, 305L);
        assertTrue(replacementToken > 0);

        // Late callback from villagerA MUST NOT succeed in consuming reservation while villagerB owns player slot,
        // and MUST NOT disturb villagerB's active reservation.
        assertFalse(InitiativePlanner.consumeReservation("villagerA|" + player, player, staleToken),
                "stale token from villagerA must fail atomic pair+player consumption after replacement");
        assertTrue(InitiativePlanner.hasPlayerPendingReservation(player, 310L));
        assertTrue(InitiativePlanner.consumeReservation("villagerB|" + player, player, replacementToken));
    }

    @Test
    void lateExpiredOrReplacedQueuedLineNeverVisiblySpeaksOrSpendsCooldown() {
        UUID player = UUID.randomUUID();
        UUID villagerA = UUID.randomUUID();
        UUID villagerB = UUID.randomUUID();
        String pairA = InitiativePlanner.pairKeyFor(villagerA, player);
        String pairB = InitiativePlanner.pairKeyFor(villagerB, player);

        AtomicLong clock = new AtomicLong(100L);
        List<String> visibleMessages = new ArrayList<>();
        AtomicInteger committedA = new AtomicInteger();
        AtomicInteger droppedA = new AtomicInteger();
        AtomicInteger committedB = new AtomicInteger();

        long tokenA = InitiativePlanner.reserve(pairA, villagerA, player, ScenePurpose.GREETING, clock.get());
        assertTrue(tokenA > 0L);

        DeliveryIntent intentA = DeliveryIntent.greeting(
                () -> InitiativePlanner.isReservationValid(pairA, player, tokenA, clock.get()),
                () -> {
                    if (InitiativePlanner.consumeReservation(pairA, player, tokenA, clock.get())) {
                        committedA.incrementAndGet();
                        InitiativeGate.recordPlayerAmbient(player, villagerA, clock.get());
                    }
                },
                () -> {
                    InitiativePlanner.releaseReservation(pairA, player, tokenA);
                    droppedA.incrementAndGet();
                });

        // Queue villagerA's line for delayed delivery at tick 320 (past PENDING_TTL_TICKS = 200).
        ChatDelivery.scheduleValidatedDelivery(
                player, 320L, Component.literal("VillagerA: stale hello"), () -> true, intentA,
                msg -> visibleMessages.add(msg.getString()));

        // At tick 305, villagerA's reservation expired; villagerB legitimately reserves and schedules for 330.
        clock.set(305L);
        long tokenB = InitiativePlanner.reserve(pairB, villagerB, player, ScenePurpose.GREETING, clock.get());
        assertTrue(tokenB > 0L);
        DeliveryIntent intentB = DeliveryIntent.greeting(
                () -> InitiativePlanner.isReservationValid(pairB, player, tokenB, clock.get()),
                () -> {
                    if (InitiativePlanner.consumeReservation(pairB, player, tokenB, clock.get())) {
                        committedB.incrementAndGet();
                        InitiativeGate.recordPlayerAmbient(player, villagerB, clock.get());
                    }
                },
                () -> InitiativePlanner.releaseReservation(pairB, player, tokenB));
        ChatDelivery.scheduleValidatedDelivery(
                player, 330L, Component.literal("VillagerB: fresh hello"), () -> true, intentB,
                msg -> visibleMessages.add(msg.getString()));

        // Drain at tick 320: villagerA's expired queue entry MUST NOT visibly speak and MUST NOT clear villagerB.
        clock.set(320L);
        ChatModeScheduler.drain(320L);
        assertTrue(visibleMessages.isEmpty(),
                "late/expired queue entry must be suppressed BEFORE visible emission: " + visibleMessages);
        assertEquals(0, committedA.get());
        assertEquals(1, droppedA.get());
        assertTrue(InitiativePlanner.isReservationValid(pairB, player, tokenB, 320L),
                "dropping expired tokenA must leave newer replacement tokenB intact");

        // Drain at tick 330: villagerB's valid entry delivers visibly and commits shared cooldown once.
        clock.set(330L);
        ChatModeScheduler.drain(330L);
        assertEquals(List.of("VillagerB: fresh hello"), visibleMessages);
        assertEquals(1, committedB.get());
        assertTrue(InitiativeGate.isPlayerOnSharedCooldown(player, 340L));
    }

    @Test
    void midFlightQuietSuppressionAndQueueClearCancelDeliveryWithoutSpendingMemoryOrCooldown() {
        UUID player = UUID.randomUUID();
        UUID speaker1 = UUID.randomUUID();
        UUID speaker2 = UUID.randomUUID();
        String pair1 = InitiativePlanner.pairKeyFor(speaker1, player);
        String pair2 = InitiativePlanner.pairKeyFor(speaker2, player);

        AtomicBoolean quietEnabled = new AtomicBoolean(false);
        List<String> visible = new ArrayList<>();
        AtomicInteger memoryWrites = new AtomicInteger();

        long token1 = InitiativePlanner.reserve(pair1, speaker1, player, ScenePurpose.GREETING, 100L);
        assertTrue(token1 > 0L);
        DeliveryIntent intent1 = DeliveryIntent.greeting(
                () -> !quietEnabled.get() && InitiativePlanner.isReservationValid(pair1, player, token1, 120L),
                () -> {
                    if (InitiativePlanner.consumeReservation(pair1, player, token1, 120L)) {
                        memoryWrites.incrementAndGet();
                        InitiativeGate.recordPlayerAmbient(player, speaker1, 120L);
                    }
                },
                () -> InitiativePlanner.releaseReservation(pair1, player, token1));
        ChatDelivery.scheduleValidatedDelivery(
                player, 120L, Component.literal("Speaker1: hello"), () -> true, intent1,
                msg -> visible.add(msg.getString()));

        // Player toggles Do Not Disturb at tick 110 while line is still in flight.
        quietEnabled.set(true);
        ChatModeScheduler.drain(120L);
        assertTrue(visible.isEmpty(), "line invalidated by quiet preferences during typing delay must not emit");
        assertEquals(0, memoryWrites.get(), "dropped line must not record greeting memory");
        assertFalse(InitiativeGate.isPlayerOnSharedCooldown(player, 121L), "dropped line must not spend cooldown");
        assertFalse(InitiativePlanner.hasPlayerPendingReservation(player, 121L));

        // Queue cancellation (e.g. player logout or dimension travel) immediately releases pending reservation.
        quietEnabled.set(false);
        long token2 = InitiativePlanner.reserve(pair2, speaker2, player, ScenePurpose.GREETING, 130L);
        assertTrue(token2 > 0L);
        DeliveryIntent intent2 = DeliveryIntent.greeting(
                () -> InitiativePlanner.isReservationValid(pair2, player, token2, 150L),
                memoryWrites::incrementAndGet,
                () -> InitiativePlanner.releaseReservation(pair2, player, token2));
        ChatDelivery.scheduleValidatedDelivery(
                player, 150L, Component.literal("Speaker2: hello"), () -> true, intent2,
                msg -> visible.add(msg.getString()));
        assertTrue(InitiativePlanner.hasPlayerPendingReservation(player, 135L));

        ChatModeScheduler.clearPlayer(player);
        assertFalse(InitiativePlanner.hasPlayerPendingReservation(player, 135L),
                "clearing player queue must fire drop cleanup immediately");
        ChatModeScheduler.drain(160L);
        assertTrue(visible.isEmpty());
        assertEquals(0, memoryWrites.get());
    }

    @Test
    void fortyVillagerCrowdDeliversOneLinePerIntervalPerRecipientWithFairRotationAndIdempotentCallbacks() {
        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        List<UUID> crowd = new ArrayList<>(40);
        for (int i = 0; i < 40; i++) {
            crowd.add(UUID.nameUUIDFromBytes(("crowd-villager-" + i).getBytes()));
        }

        List<UUID> deliveredSpeakersA = new ArrayList<>();
        List<UUID> deliveredSpeakersB = new ArrayList<>();

        // Simulate all 40 villagers competing simultaneously at tick 1000 for playerA and playerB.
        Optional<UUID> bestForA = GreetOnApproach.chooseBestSpeaker(crowd,
                InitiativeGate.lastSpeakerFor(playerA).orElse(null));
        assertTrue(bestForA.isPresent());

        List<DeliveryIntent> acceptedIntentsA = new ArrayList<>();
        for (UUID speaker : crowd) {
            // Only ordered candidates try to reserve while neither pending nor shared cooldown is active.
            if (!InitiativePlanner.hasPlayerPendingReservation(playerA, 1000L)
                    && !InitiativeGate.isPlayerOnSharedCooldown(playerA, 1000L)) {
                UUID chosen = GreetOnApproach.chooseBestSpeaker(crowd,
                        InitiativeGate.lastSpeakerFor(playerA).orElse(null)).orElseThrow();
                String pair = InitiativePlanner.pairKeyFor(chosen, playerA);
                long token = InitiativePlanner.reserve(pair, chosen, playerA, ScenePurpose.GREETING, 1000L);
                if (token > 0L) {
                    DeliveryIntent intent = DeliveryIntent.greeting(
                            () -> InitiativePlanner.isReservationValid(pair, playerA, token, 1015L),
                            () -> {
                                if (InitiativePlanner.consumeReservation(pair, playerA, token, 1015L)) {
                                    deliveredSpeakersA.add(chosen);
                                    InitiativeGate.recordPlayerAmbient(playerA, chosen, 1015L);
                                }
                            },
                            () -> InitiativePlanner.releaseReservation(pair, playerA, token));
                    acceptedIntentsA.add(intent);
                    ChatDelivery.scheduleValidatedDelivery(
                            playerA, 1015L, Component.literal("hello A"), () -> true, intent, m -> { });
                }
            }
            // Player B's reservation and shared cooldown are independent of Player A.
            if (!InitiativePlanner.hasPlayerPendingReservation(playerB, 1005L)
                    && !InitiativeGate.isPlayerOnSharedCooldown(playerB, 1005L)) {
                String pairB = InitiativePlanner.pairKeyFor(speaker, playerB);
                long tokenB = InitiativePlanner.reserve(pairB, speaker, playerB, ScenePurpose.GREETING, 1005L);
                if (tokenB > 0L) {
                    DeliveryIntent intentB = DeliveryIntent.greeting(
                            () -> InitiativePlanner.isReservationValid(pairB, playerB, tokenB, 1020L),
                            () -> {
                                if (InitiativePlanner.consumeReservation(pairB, playerB, tokenB, 1020L)) {
                                    deliveredSpeakersB.add(speaker);
                                    InitiativeGate.recordPlayerAmbient(playerB, speaker, 1020L);
                                }
                            },
                            () -> InitiativePlanner.releaseReservation(pairB, playerB, tokenB));
                    ChatDelivery.scheduleValidatedDelivery(
                            playerB, 1020L, Component.literal("hello B"), () -> true, intentB, m -> { });
                }
            }
        }
        ChatModeScheduler.drain(1025L);
        assertEquals(1, acceptedIntentsA.size());
        assertFalse(acceptedIntentsA.get(0).fireDelivered(), "duplicate delivery callback must be ignored");
        assertFalse(acceptedIntentsA.get(0).fireDropped(), "drop callback after delivery must be ignored");

        assertEquals(1, deliveredSpeakersA.size(), "at most 1 of 40 villagers may deliver to Player A in one interval");
        assertEquals(1, deliveredSpeakersB.size(), "Player B independently receives 1 line in the same interval");

        // Next scan inside shared cooldown (tick 1100, < 1015 + 200) stays completely silent.
        assertTrue(InitiativeGate.isPlayerOnSharedCooldown(playerA, 1100L));

        // After shared cooldown expires (tick 1250), fair speaker rotation prefers a different speaker.
        assertFalse(InitiativeGate.isPlayerOnSharedCooldown(playerA, 1250L));
        UUID secondSpeakerA = GreetOnApproach.chooseBestSpeaker(crowd,
                InitiativeGate.lastSpeakerFor(playerA).orElse(null)).orElseThrow();
        assertNotEquals(deliveredSpeakersA.get(0), secondSpeakerA,
                "crowd rotation must prefer a speaker other than the one who spoke last");
    }
}
