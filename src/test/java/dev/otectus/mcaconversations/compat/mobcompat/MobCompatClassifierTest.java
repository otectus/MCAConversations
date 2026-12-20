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
        MobCompatProfile released = classify("mcamobcompat:villagerpatrols", "villagerpatrols:knight", "",
                "friendly", "released", false);
        assertTrue(released.isReleasedResident(), "RELEASED actors must report isReleasedResident()");
        assertTrue(released.isSocialActive(), "RELEASED residents remain socially active with former-role history");
        MobCompatProfile waiting = classify("mcamobcompat:villagerpatrols", "villagerpatrols:knight", "",
                "friendly", "waiting", false);
        assertFalse(waiting.isSocialActive(), "WAITING actors must not be socially active");
        MobCompatProfile departed = classify("mcamobcompat:villagerpatrols", "villagerpatrols:knight", "",
                "friendly", "departed", false);
        assertFalse(departed.isSocialActive(), "DEPARTED actors must not be socially active");

        Optional<MobCompatProfile> ordinary = MobCompatClassifier.classify(
                null, "minecraft:villager", "", "friendly", "active", false, false, false);
        assertTrue(ordinary.isEmpty());
    }

    @Test
    void classifiesAllThirtyFourFantasyKnightsAndFactionsRegistryRows() {
        // 31 verified humanoid NPCs from villagerpatrols 1.0.3 -> FANTASY_FACTION with distinct subroles
        String[] allHumanoids = {
                "villagerpatrols:knight", "villagerpatrols:knight_shield", "villagerpatrols:knight_leader",
                "villagerpatrols:village_guard", "villagerpatrols:village_guard_leader",
                "villagerpatrols:male_healer", "villagerpatrols:female_healer",
                "villagerpatrols:male_wizard", "villagerpatrols:female_wizard",
                "villagerpatrols:elf", "villagerpatrols:dwarf",
                "villagerpatrols:male_villager", "villagerpatrols:female_villager",
                "villagerpatrols:evil_knight", "villagerpatrols:evil_knight_shield", "villagerpatrols:evil_knight_leader",
                "villagerpatrols:bandit", "villagerpatrols:orc", "villagerpatrols:evil_wizard",
                "villagerpatrols:vampire", "villagerpatrols:male_vampire_villager", "villagerpatrols:female_vampire_villager",
                "villagerpatrols:shadow",
                "villagerpatrols:human_pillager", "villagerpatrols:human_vindicator", "villagerpatrols:human_evoker",
                "villagerpatrols:human_swordsman", "villagerpatrols:human_archer",
                "villagerpatrols:human_horseman", "villagerpatrols:human_ravager_rider", "villagerpatrols:human_witch"
        };
        assertEquals(31, allHumanoids.length);
        for (String actor : allHumanoids) {
            MobCompatProfile p = classify("mcamobcompat:fantasy_factions", actor, "", "neutral", "active", false);
            assertEquals(MobCompatSpecies.FANTASY_FACTION, p.species(), actor);
            assertTrue(p.isSocialActive(), actor);
        }
        assertEquals(MobCompatSubRole.FACTION_KNIGHT_LEADER,
                classify("mcamobcompat:fantasy_factions", "villagerpatrols:knight_leader", "", "friendly", "active", false).subRole());
        assertEquals(MobCompatSubRole.FACTION_BANDIT,
                classify("mcamobcompat:fantasy_knights_hostiles", "villagerpatrols:bandit", "", "hostile", "active", true).subRole());
        assertEquals(MobCompatSubRole.FACTION_KNIGHT_LEADER,
                classify("mcamobcompat:fantasy_knights", "villagerpatrols:knight_leader", "", "friendly", "active", false).subRole());
        assertEquals(MobCompatSubRole.FACTION_HEALER,
                classify("mcamobcompat:fantasy_factions", "villagerpatrols:male_healer", "", "friendly", "active", false).subRole());
        assertEquals(MobCompatSubRole.FACTION_WIZARD,
                classify("mcamobcompat:fantasy_factions", "villagerpatrols:female_wizard", "", "neutral", "active", false).subRole());

        // 3 non-NPC objects/projectiles MUST be excluded even if an adapter ID were supplied
        String[] excluded = {
                "villagerpatrols:camping_seat",
                "villagerpatrols:wizard_magic_projectile",
                "villagerpatrols:shadow_rider_spawn"
        };
        for (String actor : excluded) {
            assertTrue(MobCompatClassifier.classify("mcamobcompat:fantasy_factions", actor, "",
                    "neutral", "active", false, false, false).isEmpty(), actor + " must classify empty");
        }
    }

    @Test
    void classifiesAllThirteenMillagerRegistryRowsAndExcludesConstructsAndProjectiles() {
        // 8 garrison soldiers -> MILLAGER
        assertEquals(MobCompatSubRole.MILLAGER_ARCHER,
                classify("mcamobcompat:millager", "millager:archer", "", "friendly", "active", false).subRole());
        assertEquals(MobCompatSubRole.MILLAGER_INFANTRY,
                classify("mcamobcompat:millager", "millager:breacher", "", "friendly", "active", false).subRole());
        assertEquals(MobCompatSubRole.MILLAGER_DOCTOR,
                classify("mcamobcompat:millager", "millager:doctor", "", "friendly", "active", false).subRole());
        assertEquals(MobCompatSubRole.MILLAGER_LANCER,
                classify("mcamobcompat:millager", "millager:lancer", "", "friendly", "active", false).subRole());
        assertEquals(MobCompatSubRole.MILLAGER_INFANTRY,
                classify("mcamobcompat:millager", "millager:mauler", "", "friendly", "active", false).subRole());
        assertEquals(MobCompatSubRole.MILLAGER_INFANTRY,
                classify("mcamobcompat:millager", "millager:rioter", "", "friendly", "active", false).subRole());
        assertEquals(MobCompatSubRole.MILLAGER_SCOUTER,
                classify("mcamobcompat:millager", "millager:scouter", "", "friendly", "active", false).subRole());
        assertEquals(MobCompatSubRole.MILLAGER_INFANTRY,
                classify("mcamobcompat:millager", "millager:swordmaster", "", "friendly", "active", false).subRole());
        // Villager Commander profession hint -> MILLAGER_COMMANDER
        assertEquals(MobCompatSubRole.MILLAGER_COMMANDER,
                classify("mcamobcompat:millager", "minecraft:villager", "millager:commander", "friendly", "active", false).subRole());

        // Hostile standing overrides friendly default for shared-ID rogue outpost variants
        MobCompatProfile rogue = classify("mcamobcompat:millager", "millager:archer", "", "hostile", "active", true);
        assertEquals(MobCompatSpecies.MILLAGER, rogue.species());
        assertTrue(rogue.hostileRole());

        // 5 non-NPC constructs / projectiles MUST be excluded
        String[] excluded = {
                "millager:bee_golem",
                "millager:explosive_arrow",
                "millager:molotov_cocktail",
                "millager:molotov_cocktail_plus",
                "millager:tnt_projectile"
        };
        for (String actor : excluded) {
            assertTrue(MobCompatClassifier.classify("mcamobcompat:millager", actor, "",
                    "friendly", "active", false, false, false).isEmpty(), actor + " must classify empty");
        }
    }
}
