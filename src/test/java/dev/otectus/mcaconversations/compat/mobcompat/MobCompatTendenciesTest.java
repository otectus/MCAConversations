package dev.otectus.mcaconversations.compat.mobcompat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MobCompatTendenciesTest {

    private static MobCompatProfile profile(MobCompatSpecies species, MobCompatSubRole role, boolean hostile) {
        return new MobCompatProfile(species, role, "", "", hostile ? "hostile" : "friendly",
                "active", hostile, false, false);
    }

    @Test
    void speciesAndRoleTendenciesReflectAuthenticArchetypes() {
        assertEquals(MobCompatTendencies.Tendency.NEUTRAL, MobCompatTendencies.of(null));

        MobCompatTendencies.Tendency illager = MobCompatTendencies.of(
                profile(MobCompatSpecies.ILLAGER, MobCompatSubRole.PILLAGER, true));
        assertEquals(0.0D, illager.greetFrequencyMultiplier());
        assertEquals(5, illager.insultTensionBonus());
        assertFalse(illager.allowWarmWave());
        assertTrue(illager.solemnDefault());

        MobCompatTendencies.Tendency ribbit = MobCompatTendencies.of(
                profile(MobCompatSpecies.RIBBIT, MobCompatSubRole.RIBBIT_NITWIT, false));
        assertTrue(ribbit.greetFrequencyMultiplier() > 1.2D);
        assertTrue(ribbit.replyDelayMultiplier() < 1.0D);
        assertTrue(ribbit.allowWarmWave());

        MobCompatTendencies.Tendency ribbitGuard = MobCompatTendencies.of(
                profile(MobCompatSpecies.RIBBIT, MobCompatSubRole.RIBBIT_GUARD, false));
        assertFalse(ribbitGuard.allowWarmWave());

        MobCompatTendencies.Tendency dwarf = MobCompatTendencies.of(
                profile(MobCompatSpecies.DWARF, MobCompatSubRole.DWARF_BLACKSMITH, false));
        assertTrue(dwarf.respectGainMultiplier() > 1.0D);
        assertTrue(dwarf.trustGainMultiplier() < 1.0D);
        assertFalse(dwarf.allowWarmWave());

        MobCompatTendencies.Tendency dwarfKing = MobCompatTendencies.of(
                profile(MobCompatSpecies.DWARF, MobCompatSubRole.DWARF_KING, false));
        assertTrue(dwarfKing.solemnDefault());
        assertTrue(dwarfKing.greetFrequencyMultiplier() < dwarf.greetFrequencyMultiplier());

        MobCompatTendencies.Tendency goblinBard = MobCompatTendencies.of(
                profile(MobCompatSpecies.GOBLIN, MobCompatSubRole.GOBLIN_BARD, false));
        assertTrue(goblinBard.replyDelayMultiplier() < 0.8D);
        assertTrue(goblinBard.greetFrequencyMultiplier() >= 1.4D);

        MobCompatTendencies.Tendency wizard = MobCompatTendencies.of(
                profile(MobCompatSpecies.ARCANE_WIZARD, MobCompatSubRole.WIZARD_PRIEST, false));
        assertTrue(wizard.replyDelayMultiplier() > 1.1D);
        assertTrue(wizard.solemnDefault());
    }
}
