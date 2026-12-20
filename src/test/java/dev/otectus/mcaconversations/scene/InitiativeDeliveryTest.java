package dev.otectus.mcaconversations.scene;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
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
}
