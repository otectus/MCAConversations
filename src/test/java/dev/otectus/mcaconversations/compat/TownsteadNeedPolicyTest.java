package dev.otectus.mcaconversations.compat;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The need priority the plan specifies over Townstead's per-need readings: collapse, then any enabled
 * crisis (heat and cold included), then ordinary discomfort; disabled needs never count; unknown bands
 * are never healthy. Townstead 0.8.0's own {@code primaryNeed()} misses an above-neutral heat crisis and
 * neither of its helpers filters disabled needs, which is why this policy exists.
 */
class TownsteadNeedPolicyTest {

    private static TownsteadNeedLevel hunger(int value, boolean enabled) {
        String band = value <= 25 ? "starving" : value < 50 ? "famished" : value < 60 ? "hungry"
                : value < 80 ? "adequate" : "well_fed";
        return new TownsteadNeedLevel(TownsteadNeedLevel.HUNGER, value, 0, 100, 80, band, value <= 25, enabled);
    }

    private static TownsteadNeedLevel thirst(int value, boolean enabled) {
        return new TownsteadNeedLevel(TownsteadNeedLevel.THIRST, value, 0, 20, 16, value <= 4 ? "dehydrated" : "hydrated",
                value <= 4, enabled);
    }

    private static TownsteadNeedLevel energy(int value, boolean enabled) {
        return new TownsteadNeedLevel(TownsteadNeedLevel.ENERGY, value, 0, 20, 17, value <= 4 ? "exhausted" : "alert",
                value <= 4, enabled);
    }

    private static TownsteadNeedLevel temperature(String band, boolean crisis, boolean enabled) {
        // Above neutral for the hot bands: Townstead's primaryNeed() measures shortfall only and misses these.
        int value = band.equals("sweltering") || band.equals("hot") ? 400 : band.equals("freezing") ? 330 : 370;
        return new TownsteadNeedLevel(TownsteadNeedLevel.TEMPERATURE, value, 300, 450, 370, band, crisis, enabled);
    }

    private static Map<String, TownsteadNeedLevel> levels(TownsteadNeedLevel... levels) {
        Map<String, TownsteadNeedLevel> out = new LinkedHashMap<>();
        for (TownsteadNeedLevel level : levels) {
            out.put(level.needId(), level);
        }
        return out;
    }

    private static TownsteadNeedLevel comfortable() {
        return temperature("comfortable", false, true);
    }

    @Test
    void collapseOutranksEverything() {
        var a = TownsteadNeedPolicy.assess(levels(hunger(10, true), temperature("sweltering", true, true)), true);
        assertEquals("collapsed", a.primary());
        assertTrue(a.crisis());
    }

    @Test
    void anAboveNeutralHeatCrisisIsSelectedAndCountsAsCrisis() {
        var a = TownsteadNeedPolicy.assess(levels(hunger(90, true), thirst(18, true), energy(18, true),
                temperature("sweltering", true, true)), false);
        assertEquals("temperature", a.primary());
        assertTrue(a.crisis());
        assertTrue(a.thermalCrisis());
        assertEquals(TownsteadThermalBand.SWELTERING, a.thermal().orElseThrow());
    }

    @Test
    void aColdCrisisOutranksAnOrdinaryHungerDeficit() {
        var a = TownsteadNeedPolicy.assess(levels(hunger(40, true), temperature("freezing", true, true)), false);
        assertEquals("temperature", a.primary());
        assertEquals("cold", a.thermal().orElseThrow().side());
    }

    @Test
    void anyEnabledCrisisOutranksOrdinaryDiscomfort() {
        // Hot (not a crisis) against a starving villager: the starvation crisis wins.
        var a = TownsteadNeedPolicy.assess(levels(hunger(20, true), temperature("hot", false, true)), false);
        assertEquals("hunger", a.primary());
        assertTrue(a.crisis());
    }

    @Test
    void disabledNeedsNeverCountAtAll() {
        var a = TownsteadNeedPolicy.assess(levels(hunger(0, false), thirst(0, false), energy(20, true), comfortable()),
                false);
        assertEquals("none", a.primary(), "a switched-off need, however empty, is not a need");
        assertFalse(a.crisis(), "and it is never a crisis either");
        var heat = TownsteadNeedPolicy.assess(levels(hunger(90, true), temperature("sweltering", true, false)), false);
        assertEquals("none", heat.primary());
        assertFalse(heat.crisis());
        assertTrue(heat.thermal().isEmpty(), "a disabled temperature reports no band");
    }

    @Test
    void ordinaryDeficitsRankByTheirOwnScaleAndTieInFixedOrder() {
        // Hunger 30/100 (fraction 0.30) against thirst 8/20 (0.40): hunger is the deeper deficit.
        assertEquals("hunger", TownsteadNeedPolicy.assess(levels(hunger(30, true), thirst(8, true), energy(20, true),
                comfortable()), false).primary());
        // Equal fractions: hunger before thirst before energy, so the answer never flickers.
        assertEquals("hunger", TownsteadNeedPolicy.assess(levels(hunger(40, true), thirst(8, true), energy(8, true),
                comfortable()), false).primary());
        assertEquals("thirst", TownsteadNeedPolicy.assess(levels(hunger(90, true), thirst(8, true), energy(8, true),
                comfortable()), false).primary());
    }

    @Test
    void energyKeepsThePreReleaseWordFatigue() {
        assertEquals("fatigue", TownsteadNeedPolicy.assess(levels(hunger(90, true), thirst(18, true), energy(6, true),
                comfortable()), false).primary());
    }

    @Test
    void mildThermalBandsAreNotPressingButColdAndHotAre() {
        assertEquals("none", TownsteadNeedPolicy.assess(levels(hunger(90, true), temperature("chilly", false, true)),
                false).primary());
        assertEquals("temperature", TownsteadNeedPolicy.assess(levels(hunger(90, true),
                temperature("cold", false, true)), false).primary());
    }

    @Test
    void anUnknownBandIsUnknownNeverHealthy() {
        var a = TownsteadNeedPolicy.assess(levels(hunger(90, true), temperature("blistering", false, true)), false);
        assertEquals("unknown", a.primary());
        assertTrue(a.thermalUnknown());
        // A real deficit still outranks the unknown band.
        assertEquals("hunger", TownsteadNeedPolicy.assess(levels(hunger(30, true),
                temperature("blistering", false, true)), false).primary());
    }

    @Test
    void aViewWithLevelsUsesThePolicyAndReportsDisabledNeedsAsDisabled() {
        TownsteadNeedsView view = new TownsteadNeedsView(0, 0f, 0f, 0, 0, 0f, 0, false, true,
                levels(hunger(0, false), thirst(0, false), energy(20, true), temperature("cold", false, true)), true);
        assertEquals(TownsteadNeedsView.DISABLED, view.hungerState());
        assertEquals(TownsteadNeedsView.DISABLED, view.thirstState());
        assertEquals("rested", view.fatigueState());
        assertEquals("cold", view.temperatureState());
        assertEquals("cold", view.thermalSide());
        assertEquals("temperature", view.primaryNeed());
        assertFalse(view.inCrisis());
        assertFalse(view.stable());
    }

    @Test
    void energyConvertsToFatigueOnlyAtTheBoundaryAndClamps() {
        assertEquals(0, TownsteadNeedsView.fatigueFromEnergy(20), "fully rested is no fatigue");
        assertEquals(20, TownsteadNeedsView.fatigueFromEnergy(0), "spent is full fatigue");
        assertEquals(16, TownsteadNeedsView.fatigueFromEnergy(4));
        assertEquals(0, TownsteadNeedsView.fatigueFromEnergy(99), "out of range clamps rather than going negative");
        assertEquals(20, TownsteadNeedsView.fatigueFromEnergy(-5));
        TownsteadNeedsView legacyShape = new TownsteadNeedsView(100, 0f, 0f, 20, 20, 0f,
                TownsteadNeedsView.fatigueFromEnergy(4), false, false);
        assertEquals("exhausted", legacyShape.fatigueBucket(), "the pre-1.8.2 fatigue bands keep their meaning");
        assertEquals(4, legacyShape.energy());
    }

    @Test
    void aLegacyReadingKeepsItsPreReleaseThirstMeaning() {
        TownsteadNeedsView gated = new TownsteadNeedsView(100, 0f, 0f, 2, 2, 0f, 0, false, true);
        assertEquals("quenched", gated.thirstState(), "0.7.x: unsimulated thirst still reads quenched");
        assertFalse(gated.needEnabled(TownsteadNeedLevel.TEMPERATURE), "0.7.x has no temperature");
        assertEquals("", gated.temperatureState());
    }
}
