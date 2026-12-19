package dev.otectus.mcaconversations.gift;

import dev.otectus.mcaconversations.compat.TownsteadNeedsView;
import dev.otectus.mcaconversations.gift.GiftNeedObservation.Relief;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A gift is only said to have helped when Townstead's own numbers moved (Townstead spec §14). */
class GiftNeedObservationTest {

    private static TownsteadNeedsView needs(int hunger, int thirst, int fatigue, boolean collapsed, boolean gated) {
        return new TownsteadNeedsView(hunger, 0f, 0f, thirst, thirst, 0f, fatigue, collapsed, gated);
    }

    @Test
    @DisplayName("an ordinary gift, or one Townstead did not consume, claims nothing")
    void nothingChanged() {
        TownsteadNeedsView same = needs(40, 10, 5, false, false);
        assertEquals(Set.of(), GiftNeedObservation.compare(same, same));
        assertEquals(Set.of(), GiftNeedObservation.compare(same, needs(38, 10, 6, false, false)),
                "needs that fell while the gift was handed over were not relieved by it");
        assertEquals(Set.of(), GiftNeedObservation.compare(null, same), "Townstead absent");
    }

    @Test
    @DisplayName("food that Townstead consumed relieves hunger; a drink only where thirst is simulated")
    void foodAndDrink() {
        assertEquals(Set.of(Relief.HUNGER),
                GiftNeedObservation.compare(needs(20, 10, 5, false, false), needs(45, 10, 5, false, false)));
        assertEquals(Set.of(Relief.THIRST),
                GiftNeedObservation.compare(needs(60, 3, 5, false, false), needs(60, 9, 5, false, false)));
        assertEquals(Set.of(),
                GiftNeedObservation.compare(needs(60, 3, 5, false, true), needs(60, 9, 5, false, true)),
                "no thirst mod: a drink cannot have relieved a thirst that does not exist");
    }

    @Test
    @DisplayName("waking from a collapse, or less fatigue, is recovery")
    void recovery() {
        assertTrue(GiftNeedObservation.compare(needs(10, 10, 20, true, false), needs(30, 10, 20, false, false))
                .containsAll(Set.of(Relief.HUNGER, Relief.RECOVERY)));
        assertEquals(Set.of(Relief.RECOVERY),
                GiftNeedObservation.compare(needs(60, 10, 14, false, false), needs(60, 10, 12, false, false)));
        assertEquals("mcaconversations.gift.relieved_hunger", Relief.HUNGER.memoryId());
    }

    @Test
    @DisplayName("with Townstead absent nothing is queued")
    void absentQueuesNothing() {
        GiftNeedObservation.onAccepted(null, null);
        assertFalse(GiftNeedObservation.pending(UUID.randomUUID(), UUID.randomUUID()));
        assertEquals(0, GiftNeedObservation.awaiting(UUID.randomUUID()));
    }

    @Test
    @DisplayName("an unreadable villager is never relieved by anything")
    void unknownClaimsNothing() {
        assertEquals(Set.of(), GiftNeedObservation.compare(dev.otectus.mcaconversations.compat.TownsteadNeedsView.EMPTY,
                needs(90, 18, 0, false, false)));
        assertEquals(Set.of(), GiftNeedObservation.compare(needs(20, 10, 5, false, false),
                dev.otectus.mcaconversations.compat.TownsteadNeedsView.EMPTY));
    }

    @Test
    @DisplayName("a refuel's own before and after readings decide what it relieved; energy is energy")
    void refuelRelief() {
        var signal = new dev.otectus.mcaconversations.compat.TownsteadSignal(
                dev.otectus.mcaconversations.compat.TownsteadSignal.Kind.REFUELED, UUID.randomUUID(), null,
                "minecraft:overworld", -1, -1L, 0L, java.util.Map.of("item", "minecraft:bread",
                "hunger_before", "20", "hunger_after", "45", "thirst_before", "10", "thirst_after", "10",
                "energy_before", "6", "energy_after", "8"));
        assertEquals(Set.of(Relief.HUNGER, Relief.RECOVERY), GiftNeedObservation.refuelRelief(signal));
        var nothing = new dev.otectus.mcaconversations.compat.TownsteadSignal(
                dev.otectus.mcaconversations.compat.TownsteadSignal.Kind.REFUELED, UUID.randomUUID(), null,
                "minecraft:overworld", -1, -1L, 0L, java.util.Map.of("item", "minecraft:bread",
                "hunger_before", "45", "hunger_after", "45"));
        assertEquals(Set.of(), GiftNeedObservation.refuelRelief(nothing));
    }

    @Test
    @DisplayName("an absent before or after reading is unknown, never zero")
    void refuelReliefNeedsBothHalves() {
        var halfPair = new dev.otectus.mcaconversations.compat.TownsteadSignal(
                dev.otectus.mcaconversations.compat.TownsteadSignal.Kind.REFUELED, UUID.randomUUID(), null,
                "minecraft:overworld", -1, -1L, 0L, java.util.Map.of("item", "minecraft:bread",
                "hunger_after", "45", "thirst_before", "x", "thirst_after", "9"));
        assertEquals(Set.of(), GiftNeedObservation.refuelRelief(halfPair));
    }

    @Test
    @DisplayName("no inspected Townstead build can prove a donor's relief, so none is claimed")
    void donorReliefIsNotProvable() {
        org.junit.jupiter.api.Assertions.assertFalse(GiftNeedObservation.donorReliefProvable());
    }

    // --- attribution regressions (2.0.3 gift audit) ---------------------------------------------

    private static dev.otectus.mcaconversations.compat.TownsteadSignal ate(UUID who, String item) {
        return new dev.otectus.mcaconversations.compat.TownsteadSignal(
                dev.otectus.mcaconversations.compat.TownsteadSignal.Kind.REFUELED, who, null,
                "minecraft:overworld", -1, -1L, 0L, java.util.Map.of("item", item,
                "hunger_before", "10", "hunger_after", "40"));
    }

    private static java.util.Map<UUID, java.util.List<GiftNeedObservation.Given>> awaiting(UUID recipient,
            GiftNeedObservation.Given... gifts) {
        java.util.Map<UUID, java.util.List<GiftNeedObservation.Given>> map = new java.util.HashMap<>();
        map.put(recipient, new java.util.ArrayList<>(java.util.List.of(gifts)));
        return map;
    }

    @Test
    @DisplayName("identical gifts from two donors credit neither, and consume one awaiting gift")
    void twoDonorsIdenticalGifts() {
        UUID villager = UUID.randomUUID();
        var waiting = awaiting(villager, new GiftNeedObservation.Given(UUID.randomUUID(), "minecraft:bread", 0L),
                new GiftNeedObservation.Given(UUID.randomUUID(), "minecraft:bread", 5L));
        var result = GiftNeedObservation.attribute(waiting, ate(villager, "minecraft:bread"), 10L, true);
        assertTrue(result.donor().isEmpty());
        assertTrue(result.relief().isEmpty());
        assertEquals(1, waiting.get(villager).size());
    }

    @Test
    @DisplayName("an unrelated meal claims nothing and leaves the awaiting gift alone")
    void unrelatedMeal() {
        UUID villager = UUID.randomUUID();
        var waiting = awaiting(villager, new GiftNeedObservation.Given(UUID.randomUUID(), "minecraft:bread", 0L));
        var result = GiftNeedObservation.attribute(waiting, ate(villager, "minecraft:apple"), 10L, true);
        assertEquals(GiftNeedObservation.Attribution.NONE, result);
        assertEquals(1, waiting.get(villager).size());
        // A meal of the same item after the window is not this gift either.
        var late = GiftNeedObservation.attribute(waiting, ate(villager, "minecraft:bread"),
                GiftNeedObservation.ATTRIBUTION_TICKS + 1L, true);
        assertTrue(late.donor().isEmpty());
    }

    @Test
    @DisplayName("a child fed the recipient's gift never lets the recipient, or the child, claim relief")
    void childFeeding() {
        UUID parent = UUID.randomUUID();
        UUID child = UUID.randomUUID();
        UUID donor = UUID.randomUUID();
        var waiting = awaiting(parent, new GiftNeedObservation.Given(donor, "minecraft:bread", 0L));
        // Townstead's CareForYoungTask posts the refuel for the child that ate, not the feeder.
        var result = GiftNeedObservation.attribute(waiting, ate(child, "minecraft:bread"), 5L, true);
        assertEquals(GiftNeedObservation.Attribution.NONE, result);
        assertEquals(1, waiting.get(parent).size(), "the parent's awaiting gift is untouched");
    }

    @Test
    @DisplayName("an accepted gift keeps its thanks but earns no relief, even for the same item one tick later")
    void ordinaryThanksWithoutRelief() {
        UUID villager = UUID.randomUUID();
        UUID donor = UUID.randomUUID();
        var waiting = awaiting(villager, new GiftNeedObservation.Given(donor, "minecraft:bread", 0L));
        var result = GiftNeedObservation.attribute(waiting, ate(villager, "minecraft:bread"), 1L,
                GiftNeedObservation.donorReliefProvable());
        assertTrue(result.donor().isEmpty(), "no build can prove a donor's relief");
        assertTrue(result.relief().isEmpty());
        assertTrue(result.consumed());
        // The only way it could ever be credited, were relief provable: one donor, same item, a real rise.
        var hypothetical = GiftNeedObservation.attribute(
                awaiting(villager, new GiftNeedObservation.Given(donor, "minecraft:bread", 0L)),
                ate(villager, "minecraft:bread"), 1L, true);
        assertEquals(java.util.Optional.of(donor), hypothetical.donor());
    }
}
