package dev.otectus.mcaconversations.chat;

import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Edge detection for proactive greeting (Phase 4): greet on radius entry, never on presence. */
class GreetOnApproachTest {

    private static final UUID A = UUID.nameUUIDFromBytes("a".getBytes());
    private static final UUID B = UUID.nameUUIDFromBytes("b".getBytes());
    private static final UUID C = UUID.nameUUIDFromBytes("c".getBytes());

    @Test
    void firstScanCountsEveryoneAsEntered() {
        assertEquals(Set.of(A, B), GreetOnApproach.newlyEntered(null, Set.of(A, B)));
        assertEquals(Set.of(A), GreetOnApproach.newlyEntered(Set.of(), Set.of(A)));
    }

    @Test
    void stayingInsideIsNotEntering() {
        assertTrue(GreetOnApproach.newlyEntered(Set.of(A, B), Set.of(A, B)).isEmpty());
    }

    @Test
    void onlyTheNewArrivalCounts() {
        assertEquals(Set.of(C), GreetOnApproach.newlyEntered(Set.of(A, B), Set.of(A, B, C)));
    }

    @Test
    void leavingAndReturningCountsAsEnteringAgain() {
        // Scan 1: A inside. Scan 2: A left. Scan 3: A back → entered again.
        Set<UUID> afterLeave = Set.of();
        assertEquals(Set.of(A), GreetOnApproach.newlyEntered(afterLeave, Set.of(A)));
    }

    @Test
    void emptyCurrentYieldsNothing() {
        assertTrue(GreetOnApproach.newlyEntered(Set.of(A), Set.of()).isEmpty());
    }

    // --- Randomized greet roll: deterministic per (villager, player, day) ----------

    private static final UUID PLAYER = UUID.nameUUIDFromBytes("player".getBytes());

    @Test
    void rollIsDeterministicWithinADay() {
        boolean first = GreetOnApproach.rollGreet(A, PLAYER, 100, 0.5);
        for (int i = 0; i < 5; i++) {
            assertEquals(first, GreetOnApproach.rollGreet(A, PLAYER, 100, 0.5),
                    "re-entering the radius must not re-roll");
        }
    }

    @Test
    void chanceExtremesAreAbsolute() {
        for (long day = 0; day < 50; day++) {
            assertTrue(GreetOnApproach.rollGreet(A, PLAYER, day, 1.0), "chance 1 always greets");
            assertTrue(!GreetOnApproach.rollGreet(A, PLAYER, day, 0.0), "chance 0 never greets");
        }
    }

    @Test
    void rollVariesAcrossVillagersAndDays() {
        // With chance 0.5 over 200 samples, both outcomes must occur (deterministic, not random flake).
        int greetsByDay = 0;
        for (long day = 0; day < 200; day++) {
            if (GreetOnApproach.rollGreet(A, PLAYER, day, 0.5)) {
                greetsByDay++;
            }
        }
        assertTrue(greetsByDay > 0 && greetsByDay < 200, "outcome must vary by day, got " + greetsByDay);

        int greetsByVillager = 0;
        for (int i = 0; i < 200; i++) {
            UUID v = UUID.nameUUIDFromBytes(("villager-" + i).getBytes());
            if (GreetOnApproach.rollGreet(v, PLAYER, 100, 0.5)) {
                greetsByVillager++;
            }
        }
        assertTrue(greetsByVillager > 0 && greetsByVillager < 200,
                "outcome must vary by villager, got " + greetsByVillager);
    }

    @Test
    void rollRateRoughlyTracksChance() {
        // Sanity: at 0.35 over 1000 (villager, day) samples, the greet rate lands in a broad band.
        int greets = 0;
        for (int i = 0; i < 1000; i++) {
            UUID v = UUID.nameUUIDFromBytes(("v" + i).getBytes());
            if (GreetOnApproach.rollGreet(v, PLAYER, i, 0.35)) {
                greets++;
            }
        }
        assertTrue(greets > 250 && greets < 450, "expected ~350/1000, got " + greets);
    }

    @Test
    void personalityWeightsFavorOutgoingVillagers() {
        assertTrue(GreetOnApproach.personalityWeight("peppy") > 1.0);
        assertTrue(GreetOnApproach.personalityWeight("friendly") > 1.0);
        assertTrue(GreetOnApproach.personalityWeight("shy") < 1.0);
        assertTrue(GreetOnApproach.personalityWeight("grumpy") < 1.0);
        assertEquals(1.0, GreetOnApproach.personalityWeight("witty"), 1e-9);
        assertEquals(1.0, GreetOnApproach.personalityWeight(""), 1e-9, "unknown/absent personality is neutral");
    }

    @Test
    void boundaryPacingHysteresisPreventsRepeatedCrowdReentryUntilTrueDeparture() {
        double enterR2 = 12.0 * 12.0;
        double keepR2 = (12.0 + GreetOnApproach.EXIT_HYSTERESIS_BLOCKS)
                * (12.0 + GreetOnApproach.EXIT_HYSTERESIS_BLOCKS);

        // Initial approach into a crowd: A and B at 11.8 blocks enter once.
        GreetOnApproach.EdgeScanResult scan1 = GreetOnApproach.scanEdgesWithHysteresis(
                null, java.util.Map.of(A, 11.8 * 11.8, B, 11.9 * 11.9, C, 13.5 * 13.5), enterR2, keepR2);
        assertEquals(Set.of(A, B), scan1.newlyEntered());
        assertEquals(Set.of(A, B), scan1.nextInside());

        // Player steps slightly outside 12.0 blocks (to 12.6 blocks, still within 14.5 hysteresis band).
        GreetOnApproach.EdgeScanResult scan2 = GreetOnApproach.scanEdgesWithHysteresis(
                scan1.nextInside(), java.util.Map.of(A, 12.6 * 12.6, B, 13.1 * 13.1, C, 13.5 * 13.5), enterR2, keepR2);
        assertTrue(scan2.newlyEntered().isEmpty());
        assertEquals(Set.of(A, B), scan2.nextInside(), "villagers inside hysteresis band must stay latched");

        // Player steps back inside 12.0 blocks (11.7 blocks): zero spurious re-entry burst!
        GreetOnApproach.EdgeScanResult scan3 = GreetOnApproach.scanEdgesWithHysteresis(
                scan2.nextInside(), java.util.Map.of(A, 11.7 * 11.7, B, 11.8 * 11.8), enterR2, keepR2);
        assertTrue(scan3.newlyEntered().isEmpty(), "boundary pacing must not re-fire newlyEntered");

        // Player genuinely leaves beyond keepRadius (> 14.5 blocks) and later returns inside 12.0 blocks.
        GreetOnApproach.EdgeScanResult afterDeparture = GreetOnApproach.scanEdgesWithHysteresis(
                scan3.nextInside(), java.util.Map.of(A, 15.2 * 15.2), enterR2, keepR2);
        assertTrue(afterDeparture.nextInside().isEmpty());
        GreetOnApproach.EdgeScanResult afterReturn = GreetOnApproach.scanEdgesWithHysteresis(
                afterDeparture.nextInside(), java.util.Map.of(A, 11.4 * 11.4), enterR2, keepR2);
        assertEquals(Set.of(A), afterReturn.newlyEntered(), "returning after genuine departure re-enters cleanly");
    }
}
