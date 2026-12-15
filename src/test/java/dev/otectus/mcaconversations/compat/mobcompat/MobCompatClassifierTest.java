package dev.otectus.mcaconversations.compat.mobcompat;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MobCompatClassifierTest {

    private static MobCompatProfile classify(String adapter, String actor, String hint,
                                             String standing, String lifecycle, boolean hostile) {
        return MobCompatClassifier.classify(adapter, actor, hint, standing, lifecycle, hostile, false, false)
                .orElseThrow(() -> new AssertionError("Expected classification for " + adapter + " / " + actor));
    }

    @Test
    void classifiesVanillaAndModdedIllagersAcrossSubRoles() {
        assertEquals(MobCompatSubRole.PILLAGER,
                classify("mcamobcompat:pillagers", "minecraft:pillager", "", "hostile", "active", true).subRole());
        assertEquals(MobCompatSubRole.ILLAGER_BRUTE,
                classify("mcamobcompat:vindicators", "minecraft:vindicator", "", "hostile", "active", true).subRole());
        assertEquals(MobCompatSubRole.ILLAGER_CONJURER,
                classify("mcamobcompat:evokers", "minecraft:evoker", "", "hostile", "active", true).subRole());
        assertEquals(MobCompatSubRole.ILLAGER_ILLUSIONIST,
                classify("mcamobcompat:illusioners", "minecraft:illusioner", "", "hostile", "active", true).subRole());

        // Representative modded Illagers from all supported mods
        assertEquals(MobCompatSubRole.ILLAGER_SCHOLAR,
                classify("mcamobcompat:illager_invasion", "illagerinvasion:archivist", "", "hostile", "active", true).subRole());
        assertEquals(MobCompatSubRole.ILLAGER_CRYOMANCER,
                classify("mcamobcompat:savage_and_ravage", "savage_and_ravage:iceologer", "", "hostile", "active", true).subRole());
        assertEquals(MobCompatSubRole.ILLAGER_HEAVY,
                classify("mcamobcompat:it_takes_a_pillage", "takesapillage:legioner", "", "hostile", "active", true).subRole());
        assertEquals(MobCompatSubRole.ILLAGER_ILLUSIONIST,
                classify("mcamobcompat:friends_and_foes", "friendsandfoes:illusioner", "", "hostile", "active", true).subRole());
        assertEquals(MobCompatSubRole.ILLAGER_CONJURER,
                classify("mcamobcompat:enchant_with_mob", "enchantwithmob:enchanter", "", "hostile", "active", true).subRole());
        assertEquals(MobCompatSubRole.ILLAGER_PYROMANCER,
                classify("mcamobcompat:illage_and_spillage", "illageandspillage:igniter", "", "hostile", "active", true).subRole());
        assertEquals(MobCompatSubRole.ILLAGER_ENGINEER,
                classify("mcamobcompat:illager_invasion", "illagerrevolutionmod:scavenger", "", "hostile", "active", true).subRole());
        assertEquals(MobCompatSubRole.ILLAGER_CONJURER,
                classify("mcamobcompat:other_illagers", "dungeons_mobs:geomancer", "", "hostile", "active", true).subRole());
        assertEquals(MobCompatSubRole.ILLAGER_BRUTE,
                classify("mcamobcompat:other_illagers", "illager_additions:spearman", "", "hostile", "active", true).subRole());
        assertEquals(MobCompatSubRole.ILLAGER_NECROMANCER,
                classify("mcamobcompat:irons_spellbooks", "irons_spellbooks:cultist", "", "hostile", "active", true).subRole());
        assertEquals(MobCompatSubRole.PILLAGER,
                classify("mcamobcompat:irons_artifice", "irons_artifice:gunslinger", "", "hostile", "active", true).subRole());
        assertEquals(MobCompatSubRole.ILLAGER_ALCHEMIST,
                classify("mcamobcompat:goety", "goety:inquillager", "", "hostile", "active", true).subRole());

        // Unknown modded illager falls back via keyword matching
        MobCompatProfile unknownCryo = classify("mcamobcompat:other_illagers", "custommod:glacier_raider", "",
                "hostile", "active", true);
        assertEquals(MobCompatSpecies.ILLAGER, unknownCryo.species());
        assertEquals(MobCompatSubRole.ILLAGER_CRYOMANCER, unknownCryo.subRole());
    }

    @Test
    void classifiesWitchesAndSpecialMobsWitches() {
        MobCompatProfile vanilla = classify("mcamobcompat:witches", "minecraft:witch", "", "hostile", "active", true);
        assertEquals(MobCompatSpecies.WITCH, vanilla.species());
        assertEquals(MobCompatSubRole.WITCH_SWAMP, vanilla.subRole());
        assertTrue(vanilla.hostileRole());

        MobCompatProfile special = classify("mcamobcompat:witches", "specialmobs:dominationwitch", "", "hostile", "active", true);
        assertEquals(MobCompatSpecies.WITCH, special.species());
        assertEquals(MobCompatSubRole.WITCH_SPECIAL, special.subRole());
    }

    @Test
    void classifiesRibbitsDwarvesGoblinsKoboldsAndSeaDwellers() {
        assertEquals(MobCompatSubRole.RIBBIT_SORCERER,
                classify("mcamobcompat:ribbits", "ribbits:ribbit", "ribbits:sorcerer", "friendly", "active", false).subRole());
        assertEquals(MobCompatSubRole.RIBBIT_NITWIT,
                classify("mcamobcompat:ribbits", "ribbits:ribbit", "", "friendly", "active", false).subRole());
        assertEquals(MobCompatSubRole.RIBBIT_GUARD,
                classify("mcamobcompat:guard_ribbits", "guardribbits:guard_ribbit", "", "friendly", "active", false).subRole());
        assertTrue(classify("mcamobcompat:ribbits", "ribbits:ribbit", "", "friendly", "active", false).isAquatic());

        assertEquals(MobCompatSubRole.DWARF_KING,
                classify("mcamobcompat:dwarfs_tyranny", "dwarfs_tyranny:dwarf_king", "", "neutral", "active", false).subRole());
        assertTrue(classify("mcamobcompat:dwarfs_tyranny", "dwarfs_tyranny:dwarf_blacksmith", "", "friendly", "active", false).isSubterranean());

        assertEquals(MobCompatSubRole.GOBLIN_DRUNK,
                classify("mcamobcompat:goblins_tyranny", "goblins_tyranny:drunk_gobs", "", "friendly", "active", false).subRole());
        assertEquals(MobCompatSubRole.GOBLIN_BARD,
                classify("mcamobcompat:goblins_tyranny", "goblins_tyranny:bard", "", "friendly", "active", false).subRole());

        assertEquals(MobCompatSubRole.KOBOLD_RASCAL,
                classify("mcamobcompat:kobolds", "kobolds:kobold_rascal", "", "neutral", "active", false).subRole());
        assertEquals(MobCompatSubRole.KOBOLD_PIRATE,
                classify("mcamobcompat:kobolds", "kobolds:kobold_pirate", "", "neutral", "active", false).subRole());

        assertEquals(MobCompatSubRole.MERMORPH_CORAL,
                classify("mcamobcompat:sea_dwellers", "seadwellers:mermorph_coral_orange", "", "friendly", "active", false).subRole());
        assertEquals(MobCompatSubRole.MERMORPH_AXOLOTL,
                classify("mcamobcompat:sea_dwellers", "seadwellers:mermorph", "axolotl", "friendly", "active", false).subRole());
        assertTrue(classify("mcamobcompat:sea_dwellers", "seadwellers:mermorph", "1", "friendly", "active", false).isAquatic());
    }

    @Test
    void classifiesTradersWizardsGuardsRecruitsAndWorkers() {
        assertEquals(MobCompatSubRole.WANDERING_TRADER,
                classify("mcamobcompat:wandering_traders", "minecraft:wandering_trader", "", "friendly", "active", false).subRole());
        assertEquals(MobCompatSubRole.WANDERING_WINEMAKER,
                classify("mcamobcompat:wandering_traders", "vinery:wandering_winemaker", "", "friendly", "active", false).subRole());
        assertEquals(MobCompatSubRole.WIZARD_APOTHECARIST,
                classify("mcamobcompat:irons_wizards", "irons_spellbooks:apothecarist", "", "neutral", "active", false).subRole());
        assertEquals(MobCompatSubRole.VILLAGE_GUARD,
                classify("mcamobcompat:guardvillagers", "guardvillagers:guard", "", "friendly", "active", false).subRole());
        assertEquals(MobCompatSubRole.RECRUIT_NOBLE,
                classify("mcamobcompat:recruits", "recruits:villager_noble", "", "friendly", "active", false).subRole());
        assertEquals(MobCompatSubRole.RECRUIT_SOLDIER,
                classify("mcamobcompat:recruits", "recruits:recruit", "", "friendly", "active", false).subRole());
        assertEquals(MobCompatSubRole.WORKER_COOK,
                classify("mcamobcompat:workers", "workers:cook", "", "friendly", "active", false).subRole());
        assertEquals(MobCompatSubRole.WORKER_LABORER,
                classify("mcamobcompat:workers", "workers:miner", "", "friendly", "active", false).subRole());
    }

    @Test
    void respectsLifecycleAndRejectsUnrelatedEntities() {
        MobCompatProfile suspended = classify("mcamobcompat:ribbits", "ribbits:ribbit", "",
                "friendly", "suspended", false);
        assertFalse(suspended.isSocialActive());
        MobCompatProfile visualOnly = classify("mcamobcompat:dwarfs_tyranny", "dwarfs_tyranny:dwarf_guard", "",
                "friendly", "visual_only", false);
        assertFalse(visualOnly.isSocialActive());

        Optional<MobCompatProfile> ordinary = MobCompatClassifier.classify(
                null, "minecraft:villager", "", "friendly", "active", false, false, false);
        assertTrue(ordinary.isEmpty());
    }
}
