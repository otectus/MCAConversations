package dev.otectus.mcaconversations.compat.mobcompat;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Granular role and archetype classifications for every bridged NPC in {@code MCA: Mob Compatibility}.
 */
public enum MobCompatSubRole {

    // Illagers (matching MCAMobCompatibility IllagerOutfit 11 archetypes)
    PILLAGER("pillager", MobCompatSpecies.ILLAGER),
    ILLAGER_BRUTE("illager_brute", MobCompatSpecies.ILLAGER),
    ILLAGER_HEAVY("illager_heavy", MobCompatSpecies.ILLAGER),
    ILLAGER_CONJURER("illager_conjurer", MobCompatSpecies.ILLAGER),
    ILLAGER_ILLUSIONIST("illager_illusionist", MobCompatSpecies.ILLAGER),
    ILLAGER_NECROMANCER("illager_necromancer", MobCompatSpecies.ILLAGER),
    ILLAGER_ALCHEMIST("illager_alchemist", MobCompatSpecies.ILLAGER),
    ILLAGER_PYROMANCER("illager_pyromancer", MobCompatSpecies.ILLAGER),
    ILLAGER_CRYOMANCER("illager_cryomancer", MobCompatSpecies.ILLAGER),
    ILLAGER_SCHOLAR("illager_scholar", MobCompatSpecies.ILLAGER),
    ILLAGER_ENGINEER("illager_engineer", MobCompatSpecies.ILLAGER),

    // Witches (vanilla + Special Mobs)
    WITCH_SWAMP("witch_swamp", MobCompatSpecies.WITCH),
    WITCH_SPECIAL("witch_special", MobCompatSpecies.WITCH),

    // Ribbits & Guard Ribbits
    RIBBIT_NITWIT("ribbit_nitwit", MobCompatSpecies.RIBBIT),
    RIBBIT_GARDENER("ribbit_gardener", MobCompatSpecies.RIBBIT),
    RIBBIT_SORCERER("ribbit_sorcerer", MobCompatSpecies.RIBBIT),
    RIBBIT_FISHERMAN("ribbit_fisherman", MobCompatSpecies.RIBBIT),
    RIBBIT_MERCHANT("ribbit_merchant", MobCompatSpecies.RIBBIT),
    RIBBIT_GUARD("ribbit_guard", MobCompatSpecies.RIBBIT),

    // Dwarves (Dwarf's Tyranny)
    DWARF_VILLAGER("dwarf_villager", MobCompatSpecies.DWARF),
    DWARF_BLACKSMITH("dwarf_blacksmith", MobCompatSpecies.DWARF),
    DWARF_INNKEEPER("dwarf_innkeeper", MobCompatSpecies.DWARF),
    DWARF_JEWELER("dwarf_jeweler", MobCompatSpecies.DWARF),
    DWARF_GUARD("dwarf_guard", MobCompatSpecies.DWARF),
    DWARF_KING("dwarf_king", MobCompatSpecies.DWARF),

    // Goblins (Goblin's Tyranny)
    GOBLIN_BARTENDER("goblin_bartender", MobCompatSpecies.GOBLIN),
    GOBLIN_MERCHANT("goblin_merchant", MobCompatSpecies.GOBLIN),
    GOBLIN_WANDERER("goblin_wanderer", MobCompatSpecies.GOBLIN),
    GOBLIN_BLACKSMITH("goblin_blacksmith", MobCompatSpecies.GOBLIN),
    GOBLIN_BARD("goblin_bard", MobCompatSpecies.GOBLIN),
    GOBLIN_DRUNK("goblin_drunk", MobCompatSpecies.GOBLIN),

    // Kobolds (Kobolds!)
    KOBOLD_GENERAL("kobold_general", MobCompatSpecies.KOBOLD),
    KOBOLD_WARRIOR("kobold_warrior", MobCompatSpecies.KOBOLD),
    KOBOLD_ENCHANTER("kobold_enchanter", MobCompatSpecies.KOBOLD),
    KOBOLD_ENGINEER("kobold_engineer", MobCompatSpecies.KOBOLD),
    KOBOLD_PIRATE("kobold_pirate", MobCompatSpecies.KOBOLD),
    KOBOLD_CAPTAIN("kobold_captain", MobCompatSpecies.KOBOLD),
    KOBOLD_RASCAL("kobold_rascal", MobCompatSpecies.KOBOLD),

    // Sea Dwellers / Mermorphs (Realm RPG: Sea Dwellers)
    MERMORPH_PELAGIC("mermorph_pelagic", MobCompatSpecies.SEA_DWELLER),
    MERMORPH_CAVERN("mermorph_cavern", MobCompatSpecies.SEA_DWELLER),
    MERMORPH_BLACKSMITH("mermorph_blacksmith", MobCompatSpecies.SEA_DWELLER),
    MERMORPH_COLLECTOR("mermorph_collector", MobCompatSpecies.SEA_DWELLER),
    MERMORPH_CORAL("mermorph_coral", MobCompatSpecies.SEA_DWELLER),
    MERMORPH_HUNTER("mermorph_hunter", MobCompatSpecies.SEA_DWELLER),
    MERMORPH_POLAR("mermorph_polar", MobCompatSpecies.SEA_DWELLER),
    MERMORPH_RIVER("mermorph_river", MobCompatSpecies.SEA_DWELLER),
    MERMORPH_ARCHITECT("mermorph_architect", MobCompatSpecies.SEA_DWELLER),
    MERMORPH_FARMER("mermorph_farmer", MobCompatSpecies.SEA_DWELLER),
    MERMORPH_AXOLOTL("mermorph_axolotl", MobCompatSpecies.SEA_DWELLER),

    // Wandering Traders + Vinery Winemaker
    WANDERING_TRADER("wandering_trader", MobCompatSpecies.WANDERING_TRADER),
    WANDERING_WINEMAKER("wandering_winemaker", MobCompatSpecies.WANDERING_TRADER),

    // Iron's Spells 'n Spellbooks neutral merchant Wizards
    WIZARD_PRIEST("wizard_priest", MobCompatSpecies.ARCANE_WIZARD),
    WIZARD_APOTHECARIST("wizard_apothecarist", MobCompatSpecies.ARCANE_WIZARD),
    WIZARD_PYROMANCER("wizard_pyromancer", MobCompatSpecies.ARCANE_WIZARD),
    WIZARD_CRYOMANCER("wizard_cryomancer", MobCompatSpecies.ARCANE_WIZARD),

    // Guard Villagers
    VILLAGE_GUARD("village_guard", MobCompatSpecies.VILLAGE_GUARD),

    // Villager Recruits
    RECRUIT_SOLDIER("recruit_soldier", MobCompatSpecies.RECRUIT),
    RECRUIT_NOBLE("recruit_noble", MobCompatSpecies.RECRUIT),

    // Villager Workers
    WORKER_LABORER("worker_laborer", MobCompatSpecies.WORKER),
    WORKER_COOK("worker_cook", MobCompatSpecies.WORKER),

    // Fantasy Knights & Factions (villagerpatrols 1.0.3)
    FACTION_KNIGHT("faction_knight", MobCompatSpecies.FANTASY_FACTION),
    FACTION_KNIGHT_LEADER("faction_knight_leader", MobCompatSpecies.FANTASY_FACTION),
    FACTION_VILLAGE_GUARD("faction_village_guard", MobCompatSpecies.FANTASY_FACTION),
    FACTION_HEALER("faction_healer", MobCompatSpecies.FANTASY_FACTION),
    FACTION_WIZARD("faction_wizard", MobCompatSpecies.FANTASY_FACTION),
    FACTION_ELF("faction_elf", MobCompatSpecies.FANTASY_FACTION),
    FACTION_DWARF("faction_dwarf", MobCompatSpecies.FANTASY_FACTION),
    FACTION_TRAVELER("faction_traveler", MobCompatSpecies.FANTASY_FACTION),
    FACTION_EVIL_KNIGHT("faction_evil_knight", MobCompatSpecies.FANTASY_FACTION),
    FACTION_BANDIT("faction_bandit", MobCompatSpecies.FANTASY_FACTION),
    FACTION_ORC("faction_orc", MobCompatSpecies.FANTASY_FACTION),
    FACTION_OUTLAW_MAGE("faction_outlaw_mage", MobCompatSpecies.FANTASY_FACTION),
    FACTION_ILLAGER_MERCENARY("faction_illager_mercenary", MobCompatSpecies.FANTASY_FACTION),

    // Millager (Village Defenders 0.7.7)
    MILLAGER_COMMANDER("millager_commander", MobCompatSpecies.MILLAGER),
    MILLAGER_INFANTRY("millager_infantry", MobCompatSpecies.MILLAGER),
    MILLAGER_ARCHER("millager_archer", MobCompatSpecies.MILLAGER),
    MILLAGER_SCOUTER("millager_scouter", MobCompatSpecies.MILLAGER),
    MILLAGER_LANCER("millager_lancer", MobCompatSpecies.MILLAGER),
    MILLAGER_DOCTOR("millager_doctor", MobCompatSpecies.MILLAGER);

    private static final Map<String, MobCompatSubRole> BY_ID = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(MobCompatSubRole::id, Function.identity()));

    private final String id;
    private final MobCompatSpecies species;

    MobCompatSubRole(String id, MobCompatSpecies species) {
        this.id = id;
        this.species = species;
    }

    /** Canonical sub-role token used by conditions, lang overrides, and scene gates. */
    public String id() {
        return id;
    }

    /** Parent species of this sub-role. */
    public MobCompatSpecies species() {
        return species;
    }

    /** Lang key for the localized display title of this sub-role. */
    public String roleTitleKey() {
        return "mcaconversations.mobcompat.role." + id;
    }

    /** Resolves a canonical sub-role token (case-insensitive, trimmed). */
    public static Optional<MobCompatSubRole> byId(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(BY_ID.get(raw.trim().toLowerCase(Locale.ROOT)));
    }
}
