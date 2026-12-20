package dev.otectus.mcaconversations.compat.mobcompat;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Pure, side-free classifier turning {@code MCA: Mob Compatibility} metadata (adapter id, entity
 * type id, optional role hint, standing, lifecycle) into a rich {@link MobCompatProfile}.
 *
 * <p>Covers every adapter and entity path handled by {@code MCAMobCompatibility}:
 * Pillagers, Witches (+ Special Mobs), all 11 modded Illager groups (+ tag/humanoid fallback),
 * Ribbits &amp; Guard Ribbits, Dwarves, Goblins, Kobolds, Sea Dwellers, Wandering Traders &amp;
 * Vinery Winemakers, Iron's Spells 'n Spellbooks neutral Wizards, Guard Villagers, Villager
 * Recruits, and Villager Workers.
 */
public final class MobCompatClassifier {

    private static final Map<String, MobCompatSubRole> KNOWN_ILLAGERS = Map.ofEntries(
            Map.entry("minecraft:pillager", MobCompatSubRole.PILLAGER),
            Map.entry("minecraft:vindicator", MobCompatSubRole.ILLAGER_BRUTE),
            Map.entry("minecraft:evoker", MobCompatSubRole.ILLAGER_CONJURER),
            Map.entry("minecraft:illusioner", MobCompatSubRole.ILLAGER_ILLUSIONIST),
            // Illager Invasion
            Map.entry("illagerinvasion:provoker", MobCompatSubRole.PILLAGER),
            Map.entry("illagerinvasion:basher", MobCompatSubRole.ILLAGER_HEAVY),
            Map.entry("illagerinvasion:marauder", MobCompatSubRole.ILLAGER_BRUTE),
            Map.entry("illagerinvasion:alchemist", MobCompatSubRole.ILLAGER_ALCHEMIST),
            Map.entry("illagerinvasion:firecaller", MobCompatSubRole.ILLAGER_PYROMANCER),
            Map.entry("illagerinvasion:archivist", MobCompatSubRole.ILLAGER_SCHOLAR),
            Map.entry("illagerinvasion:inquisitor", MobCompatSubRole.ILLAGER_HEAVY),
            Map.entry("illagerinvasion:necromancer", MobCompatSubRole.ILLAGER_NECROMANCER),
            Map.entry("illagerinvasion:sorcerer", MobCompatSubRole.ILLAGER_CONJURER),
            Map.entry("illagerinvasion:invoker", MobCompatSubRole.ILLAGER_CONJURER),
            // Savage & Ravage
            Map.entry("savage_and_ravage:griefer", MobCompatSubRole.ILLAGER_ENGINEER),
            Map.entry("savage_and_ravage:executioner", MobCompatSubRole.ILLAGER_BRUTE),
            Map.entry("savage_and_ravage:iceologer", MobCompatSubRole.ILLAGER_CRYOMANCER),
            Map.entry("savage_and_ravage:trickster", MobCompatSubRole.ILLAGER_ILLUSIONIST),
            // It Takes a Pillage
            Map.entry("takesapillage:archer", MobCompatSubRole.PILLAGER),
            Map.entry("takesapillage:skirmisher", MobCompatSubRole.ILLAGER_BRUTE),
            Map.entry("takesapillage:legioner", MobCompatSubRole.ILLAGER_HEAVY),
            // Friends & Foes
            Map.entry("friendsandfoes:iceologer", MobCompatSubRole.ILLAGER_CRYOMANCER),
            Map.entry("friendsandfoes:illusioner", MobCompatSubRole.ILLAGER_ILLUSIONIST),
            // Enchant with Mob
            Map.entry("enchantwithmob:enchanter", MobCompatSubRole.ILLAGER_CONJURER),
            // Illage and Spillage
            Map.entry("illageandspillage:igniter", MobCompatSubRole.ILLAGER_PYROMANCER),
            Map.entry("illageandspillage:engineer", MobCompatSubRole.ILLAGER_ENGINEER),
            Map.entry("illageandspillage:preserver", MobCompatSubRole.ILLAGER_CONJURER),
            Map.entry("illageandspillage:magispeller", MobCompatSubRole.ILLAGER_CONJURER),
            Map.entry("illageandspillage:spiritcaller", MobCompatSubRole.ILLAGER_NECROMANCER),
            Map.entry("illageandspillage:twittollager", MobCompatSubRole.ILLAGER_ENGINEER),
            Map.entry("illageandspillage:freakager", MobCompatSubRole.ILLAGER_ALCHEMIST),
            // Illager Revolution
            Map.entry("illagerrevolutionmod:blade_knight", MobCompatSubRole.ILLAGER_HEAVY),
            Map.entry("illagerrevolutionmod:soul_sage", MobCompatSubRole.ILLAGER_NECROMANCER),
            Map.entry("illagerrevolutionmod:scavenger", MobCompatSubRole.ILLAGER_ENGINEER),
            // Dungeons Mobs
            Map.entry("dungeons_mobs:geomancer", MobCompatSubRole.ILLAGER_CONJURER),
            Map.entry("dungeons_mobs:iceologer", MobCompatSubRole.ILLAGER_CRYOMANCER),
            Map.entry("dungeons_mobs:mountaineer", MobCompatSubRole.ILLAGER_BRUTE),
            Map.entry("dungeons_mobs:royal_guard", MobCompatSubRole.ILLAGER_HEAVY),
            Map.entry("dungeons_mobs:windcaller", MobCompatSubRole.ILLAGER_CONJURER),
            Map.entry("dungeons_mobs:mage", MobCompatSubRole.ILLAGER_ILLUSIONIST),
            // Illager Additions
            Map.entry("illager_additions:spearman", MobCompatSubRole.ILLAGER_BRUTE),
            // Iron's Spells 'n Spellbooks hostiles
            Map.entry("irons_spellbooks:archevoker", MobCompatSubRole.ILLAGER_CONJURER),
            Map.entry("irons_spellbooks:magehunter_vindicator", MobCompatSubRole.ILLAGER_BRUTE),
            Map.entry("irons_spellbooks:cultist", MobCompatSubRole.ILLAGER_NECROMANCER),
            // Iron's Arms 'n Artifice
            Map.entry("irons_artifice:illificer", MobCompatSubRole.ILLAGER_ENGINEER),
            Map.entry("irons_artifice:gunslinger", MobCompatSubRole.PILLAGER),
            // Goety
            Map.entry("goety:crusher", MobCompatSubRole.ILLAGER_BRUTE),
            Map.entry("goety:piker", MobCompatSubRole.ILLAGER_HEAVY),
            Map.entry("goety:storm_caster", MobCompatSubRole.ILLAGER_CONJURER),
            Map.entry("goety:cryologer", MobCompatSubRole.ILLAGER_CRYOMANCER),
            Map.entry("goety:preacher", MobCompatSubRole.ILLAGER_SCHOLAR),
            Map.entry("goety:sorcerer", MobCompatSubRole.ILLAGER_CONJURER),
            Map.entry("goety:envioker", MobCompatSubRole.ILLAGER_CONJURER),
            Map.entry("goety:inquillager", MobCompatSubRole.ILLAGER_ALCHEMIST),
            Map.entry("goety:conquillager", MobCompatSubRole.PILLAGER));

    private static final Map<String, MobCompatSubRole> KNOWN_DWARVES = Map.of(
            "dwarf_villager", MobCompatSubRole.DWARF_VILLAGER,
            "dwarf_blacksmith", MobCompatSubRole.DWARF_BLACKSMITH,
            "dwarf_innkeeper", MobCompatSubRole.DWARF_INNKEEPER,
            "dwarf_jeweler", MobCompatSubRole.DWARF_JEWELER,
            "dwarf_guard", MobCompatSubRole.DWARF_GUARD,
            "dwarf_king", MobCompatSubRole.DWARF_KING);

    private static final Map<String, MobCompatSubRole> KNOWN_GOBLINS = Map.of(
            "bartender_goblin", MobCompatSubRole.GOBLIN_BARTENDER,
            "merchant", MobCompatSubRole.GOBLIN_MERCHANT,
            "wanderer_goblin", MobCompatSubRole.GOBLIN_WANDERER,
            "blacksmith_goblin", MobCompatSubRole.GOBLIN_BLACKSMITH,
            "bard", MobCompatSubRole.GOBLIN_BARD,
            "drunk_gobs", MobCompatSubRole.GOBLIN_DRUNK);

    private static final Map<String, MobCompatSubRole> KNOWN_KOBOLDS = Map.of(
            "kobold", MobCompatSubRole.KOBOLD_GENERAL,
            "kobold_warrior", MobCompatSubRole.KOBOLD_WARRIOR,
            "kobold_enchanter", MobCompatSubRole.KOBOLD_ENCHANTER,
            "kobold_engineer", MobCompatSubRole.KOBOLD_ENGINEER,
            "kobold_pirate", MobCompatSubRole.KOBOLD_PIRATE,
            "kobold_captain", MobCompatSubRole.KOBOLD_CAPTAIN,
            "kobold_rascal", MobCompatSubRole.KOBOLD_RASCAL);

    private static final Map<String, MobCompatSubRole> KNOWN_SEA_DWELLERS = Map.ofEntries(
            Map.entry("mermorph", MobCompatSubRole.MERMORPH_PELAGIC),
            Map.entry("mermorph_cavern", MobCompatSubRole.MERMORPH_CAVERN),
            Map.entry("mermorph_blacksmith", MobCompatSubRole.MERMORPH_BLACKSMITH),
            Map.entry("mermorph_collector", MobCompatSubRole.MERMORPH_COLLECTOR),
            Map.entry("mermorph_coral_orange", MobCompatSubRole.MERMORPH_CORAL),
            Map.entry("mermorph_coral_yellow", MobCompatSubRole.MERMORPH_CORAL),
            Map.entry("mermorph_hunter", MobCompatSubRole.MERMORPH_HUNTER),
            Map.entry("mermorph_polar", MobCompatSubRole.MERMORPH_POLAR),
            Map.entry("mermorph_river", MobCompatSubRole.MERMORPH_RIVER),
            Map.entry("mermorph_architect", MobCompatSubRole.MERMORPH_ARCHITECT),
            Map.entry("mermorph_farmer", MobCompatSubRole.MERMORPH_FARMER),
            Map.entry("mermorph_axolotl", MobCompatSubRole.MERMORPH_AXOLOTL));

    private static final Map<String, MobCompatSubRole> KNOWN_WIZARDS = Map.of(
            "priest", MobCompatSubRole.WIZARD_PRIEST,
            "apothecarist", MobCompatSubRole.WIZARD_APOTHECARIST,
            "pyromancer", MobCompatSubRole.WIZARD_PYROMANCER,
            "cryomancer", MobCompatSubRole.WIZARD_CRYOMANCER);

    /** Verified Fantasy Knights & Factions (villagerpatrols 1.0.3) humanoid roster. */
    private static final Map<String, MobCompatSubRole> KNOWN_FANTASY_FACTIONS = Map.ofEntries(
            Map.entry("knight", MobCompatSubRole.FACTION_KNIGHT),
            Map.entry("knight_shield", MobCompatSubRole.FACTION_KNIGHT),
            Map.entry("knight_leader", MobCompatSubRole.FACTION_KNIGHT_LEADER),
            Map.entry("village_guard", MobCompatSubRole.FACTION_VILLAGE_GUARD),
            Map.entry("village_guard_leader", MobCompatSubRole.FACTION_VILLAGE_GUARD),
            Map.entry("male_healer", MobCompatSubRole.FACTION_HEALER),
            Map.entry("female_healer", MobCompatSubRole.FACTION_HEALER),
            Map.entry("male_wizard", MobCompatSubRole.FACTION_WIZARD),
            Map.entry("female_wizard", MobCompatSubRole.FACTION_WIZARD),
            Map.entry("elf", MobCompatSubRole.FACTION_ELF),
            Map.entry("dwarf", MobCompatSubRole.FACTION_DWARF),
            Map.entry("male_villager", MobCompatSubRole.FACTION_TRAVELER),
            Map.entry("female_villager", MobCompatSubRole.FACTION_TRAVELER),
            Map.entry("evil_knight", MobCompatSubRole.FACTION_EVIL_KNIGHT),
            Map.entry("evil_knight_shield", MobCompatSubRole.FACTION_EVIL_KNIGHT),
            Map.entry("evil_knight_leader", MobCompatSubRole.FACTION_EVIL_KNIGHT),
            Map.entry("bandit", MobCompatSubRole.FACTION_BANDIT),
            Map.entry("orc", MobCompatSubRole.FACTION_ORC),
            Map.entry("evil_wizard", MobCompatSubRole.FACTION_OUTLAW_MAGE),
            Map.entry("vampire", MobCompatSubRole.FACTION_OUTLAW_MAGE),
            Map.entry("male_vampire_villager", MobCompatSubRole.FACTION_OUTLAW_MAGE),
            Map.entry("female_vampire_villager", MobCompatSubRole.FACTION_OUTLAW_MAGE),
            Map.entry("shadow", MobCompatSubRole.FACTION_OUTLAW_MAGE),
            Map.entry("human_pillager", MobCompatSubRole.FACTION_ILLAGER_MERCENARY),
            Map.entry("human_vindicator", MobCompatSubRole.FACTION_ILLAGER_MERCENARY),
            Map.entry("human_evoker", MobCompatSubRole.FACTION_ILLAGER_MERCENARY),
            Map.entry("human_swordsman", MobCompatSubRole.FACTION_ILLAGER_MERCENARY),
            Map.entry("human_archer", MobCompatSubRole.FACTION_ILLAGER_MERCENARY),
            Map.entry("human_horseman", MobCompatSubRole.FACTION_ILLAGER_MERCENARY),
            Map.entry("human_ravager_rider", MobCompatSubRole.FACTION_ILLAGER_MERCENARY),
            Map.entry("human_witch", MobCompatSubRole.FACTION_ILLAGER_MERCENARY));

    private static final Set<String> EXCLUDED_FANTASY_FACTIONS = Set.of(
            "camping_seat", "wizard_magic_projectile", "shadow_rider_spawn");

    /** Verified Millager (Village Defenders 0.7.7) soldier roster. */
    private static final Map<String, MobCompatSubRole> KNOWN_MILLAGERS = Map.of(
            "swordmaster", MobCompatSubRole.MILLAGER_INFANTRY,
            "mauler", MobCompatSubRole.MILLAGER_INFANTRY,
            "rioter", MobCompatSubRole.MILLAGER_INFANTRY,
            "breacher", MobCompatSubRole.MILLAGER_INFANTRY,
            "archer", MobCompatSubRole.MILLAGER_ARCHER,
            "scouter", MobCompatSubRole.MILLAGER_SCOUTER,
            "lancer", MobCompatSubRole.MILLAGER_LANCER,
            "doctor", MobCompatSubRole.MILLAGER_DOCTOR,
            "commander", MobCompatSubRole.MILLAGER_COMMANDER);

    private static final Set<String> EXCLUDED_MILLAGERS = Set.of(
            "bee_golem", "explosive_arrow", "molotov_cocktail", "molotov_cocktail_plus", "tnt_projectile");

    private static final Set<String> ILLAGER_ADAPTER_PATHS = Set.of(
            "pillagers", "vindicators", "evokers", "illusioners",
            "illager_invasion", "savage_and_ravage", "it_takes_a_pillage",
            "friends_and_foes", "enchant_with_mob", "illage_and_spillage",
            "irons_spellbooks", "irons_artifice", "goety", "other_illagers");

    private MobCompatClassifier() {
    }

    /**
     * Pure classification of a bridged character's metadata.
     *
     * @param adapter       {@code CharacterInfo#adapter()} (nullable when using tag fallback)
     * @param actorType     {@code namespace:path} of the native actor entity (nullable only if adapter implies one)
     * @param actorRoleHint optional profession/variant hint (e.g. Ribbit profession path or 1.21.1 SeaDweller variant id/name)
     * @param standing      {@code CharacterInfo#standing()} name
     * @param lifecycle     {@code CharacterInfo#lifecycle()} name
     * @param hostileRole   true if hostile standing or {@code mcamobcompat_hostile} tag
     * @param nativeTrading whether native trading belongs to the body
     * @param lawEnforcement whether law enforcement
     */
    public static Optional<MobCompatProfile> classify(
            String adapter,
            String actorType,
            String actorRoleHint,
            String standing,
            String lifecycle,
            boolean hostileRole,
            boolean nativeTrading,
            boolean lawEnforcement) {

        String normAdapter = norm(adapter);
        String adapterPath = stripNamespace(normAdapter);
        String normActor = norm(actorType);
        String actorNs = namespaceOf(normActor);
        String actorPath = stripNamespace(normActor);
        String hint = norm(actorRoleHint);

        MobCompatSubRole subRole = resolveSubRole(
                adapterPath, normActor, actorNs, actorPath, hint, hostileRole);
        if (subRole == null) {
            return Optional.empty();
        }
        boolean effectiveHostile = hostileRole || "hostile".equals(norm(standing));
        return Optional.of(new MobCompatProfile(
                subRole.species(),
                subRole,
                normAdapter,
                normActor,
                norm(standing),
                norm(lifecycle),
                effectiveHostile,
                nativeTrading,
                lawEnforcement));
    }

    private static MobCompatSubRole resolveSubRole(
            String adapterPath,
            String fullActor,
            String actorNs,
            String actorPath,
            String hint,
            boolean hostileRole) {

        // 1. Exact entity-type first where specific actor type removes ambiguity.
        if (!fullActor.isEmpty()) {
            MobCompatSubRole exactIllager = KNOWN_ILLAGERS.get(fullActor);
            if (exactIllager != null) {
                return exactIllager;
            }
            if ("minecraft:witch".equals(fullActor) || "witches".equals(adapterPath)) {
                return "minecraft".equals(actorNs) ? MobCompatSubRole.WITCH_SWAMP : MobCompatSubRole.WITCH_SPECIAL;
            }
            if ("specialmobs".equals(actorNs) && actorPath.contains("witch")) {
                return MobCompatSubRole.WITCH_SPECIAL;
            }
            if ("guardribbits".equals(actorNs) || "guard_ribbits".equals(adapterPath)) {
                return MobCompatSubRole.RIBBIT_GUARD;
            }
            if ("ribbits".equals(actorNs) || "ribbits".equals(adapterPath)) {
                return "ribbit".equals(actorPath) || actorPath.isEmpty() ? classifyRibbit(hint) : MobCompatSubRole.RIBBIT_NITWIT;
            }
            if ("dwarfs_tyranny".equals(actorNs) || "dwarfs_tyranny".equals(adapterPath)) {
                return KNOWN_DWARVES.get(actorPath);
            }
            if ("goblins_tyranny".equals(actorNs) || "goblins_tyranny".equals(adapterPath)) {
                return KNOWN_GOBLINS.get(actorPath);
            }
            if ("kobolds".equals(actorNs) || "kobolds".equals(adapterPath)) {
                return KNOWN_KOBOLDS.get(actorPath);
            }
            if ("seadwellers".equals(actorNs) || "sea_dwellers".equals(adapterPath)) {
                return classifySeaDweller(actorPath, hint);
            }
            if ("vinery".equals(actorNs) && "wandering_winemaker".equals(actorPath)) {
                return MobCompatSubRole.WANDERING_WINEMAKER;
            }
            if ("minecraft:wandering_trader".equals(fullActor)) {
                return MobCompatSubRole.WANDERING_TRADER;
            }
            if ("irons_spellbooks".equals(actorNs)) {
                MobCompatSubRole wiz = KNOWN_WIZARDS.get(actorPath);
                if (wiz != null) {
                    return wiz;
                }
            }
            if ("guardvillagers".equals(actorNs)) {
                return "guard".equals(actorPath) ? MobCompatSubRole.VILLAGE_GUARD : null;
            }
            if ("workers".equals(actorNs) || "workers".equals(adapterPath)) {
                return "cook".equals(actorPath) ? MobCompatSubRole.WORKER_COOK : MobCompatSubRole.WORKER_LABORER;
            }
            if ("recruits".equals(actorNs) || "recruits".equals(adapterPath)) {
                return "villager_noble".equals(actorPath) ? MobCompatSubRole.RECRUIT_NOBLE : MobCompatSubRole.RECRUIT_SOLDIER;
            }
            if ("villagerpatrols".equals(actorNs) || "fantasy_knights".equals(adapterPath)
                    || "fantasy_knights_hostiles".equals(adapterPath)
                    || "fantasy_factions".equals(adapterPath) || "villagerpatrols".equals(adapterPath)) {
                if (EXCLUDED_FANTASY_FACTIONS.contains(actorPath)) {
                    return null;
                }
                return KNOWN_FANTASY_FACTIONS.get(actorPath);
            }
            if ("millager".equals(actorNs) || "millager".equals(adapterPath)) {
                if (EXCLUDED_MILLAGERS.contains(actorPath)) {
                    return null;
                }
                if ("millager:commander".equals(hint) || "commander".equals(hint)) {
                    return MobCompatSubRole.MILLAGER_COMMANDER;
                }
                return KNOWN_MILLAGERS.get(actorPath);
            }
        }
        if ("millager:commander".equals(hint)) {
            return MobCompatSubRole.MILLAGER_COMMANDER;
        }

        // 2. Fallback by adapter id / tag / unknown modded illager keywords.
        if (ILLAGER_ADAPTER_PATHS.contains(adapterPath)
                || (hostileRole && !actorPath.contains("witch"))) {
            return classifyUnknownIllager(actorPath, hint);
        }
        return switch (adapterPath) {
            case "witches" -> MobCompatSubRole.WITCH_SWAMP;
            case "ribbits" -> classifyRibbit(hint);
            case "guard_ribbits" -> MobCompatSubRole.RIBBIT_GUARD;
            case "dwarfs_tyranny" -> MobCompatSubRole.DWARF_VILLAGER;
            case "goblins_tyranny" -> MobCompatSubRole.GOBLIN_MERCHANT;
            case "kobolds" -> MobCompatSubRole.KOBOLD_GENERAL;
            case "sea_dwellers" -> classifySeaDweller(actorPath, hint);
            case "wandering_traders" -> MobCompatSubRole.WANDERING_TRADER;
            case "irons_wizards" -> KNOWN_WIZARDS.getOrDefault(actorPath, MobCompatSubRole.WIZARD_PRIEST);
            case "guardvillagers" -> MobCompatSubRole.VILLAGE_GUARD;
            case "recruits" -> MobCompatSubRole.RECRUIT_SOLDIER;
            case "workers" -> MobCompatSubRole.WORKER_LABORER;
            case "fantasy_knights", "fantasy_knights_hostiles", "fantasy_factions", "villagerpatrols" ->
                    KNOWN_FANTASY_FACTIONS.getOrDefault(actorPath, MobCompatSubRole.FACTION_KNIGHT);
            case "millager" -> KNOWN_MILLAGERS.getOrDefault(actorPath, MobCompatSubRole.MILLAGER_INFANTRY);
            default -> null;
        };
    }

    private static MobCompatSubRole classifyRibbit(String hint) {
        String h = stripNamespace(hint);
        return switch (h) {
            case "gardener" -> MobCompatSubRole.RIBBIT_GARDENER;
            case "sorcerer" -> MobCompatSubRole.RIBBIT_SORCERER;
            case "fisherman" -> MobCompatSubRole.RIBBIT_FISHERMAN;
            case "merchant" -> MobCompatSubRole.RIBBIT_MERCHANT;
            default -> MobCompatSubRole.RIBBIT_NITWIT;
        };
    }

    private static MobCompatSubRole classifySeaDweller(String actorPath, String hint) {
        if (!hint.isEmpty()) {
            switch (hint) {
                case "1", "worker", "pelagic" -> {
                    return MobCompatSubRole.MERMORPH_PELAGIC;
                }
                case "2", "cavern" -> {
                    return MobCompatSubRole.MERMORPH_CAVERN;
                }
                case "3", "blacksmith" -> {
                    return MobCompatSubRole.MERMORPH_BLACKSMITH;
                }
                case "4", "collector" -> {
                    return MobCompatSubRole.MERMORPH_COLLECTOR;
                }
                case "5", "6", "coral", "coral_orange", "coral_yellow" -> {
                    return MobCompatSubRole.MERMORPH_CORAL;
                }
                case "7", "hunter" -> {
                    return MobCompatSubRole.MERMORPH_HUNTER;
                }
                case "8", "polar" -> {
                    return MobCompatSubRole.MERMORPH_POLAR;
                }
                case "9", "river" -> {
                    return MobCompatSubRole.MERMORPH_RIVER;
                }
                case "10", "architect" -> {
                    return MobCompatSubRole.MERMORPH_ARCHITECT;
                }
                case "11", "farmer" -> {
                    return MobCompatSubRole.MERMORPH_FARMER;
                }
                case "12", "axolotl", "axolotl_farmer" -> {
                    return MobCompatSubRole.MERMORPH_AXOLOTL;
                }
                default -> {
                    // Fall through to entity path match.
                }
            }
        }
        return KNOWN_SEA_DWELLERS.get(actorPath);
    }

    private static MobCompatSubRole classifyUnknownIllager(String actorPath, String hint) {
        String text = (actorPath + " " + hint).trim();
        if (containsAny(text, "fire", "flame", "pyro", "ignit", "blaze", "ember", "inferno")) {
            return MobCompatSubRole.ILLAGER_PYROMANCER;
        }
        if (containsAny(text, "ice", "frost", "snow", "cryo", "freez", "glacier", "chill")) {
            return MobCompatSubRole.ILLAGER_CRYOMANCER;
        }
        if (containsAny(text, "necro", "soul", "spirit", "bone", "grave", "death", "lich", "wraith")) {
            return MobCompatSubRole.ILLAGER_NECROMANCER;
        }
        if (containsAny(text, "alchem", "potion", "brew", "apothec", "poison", "plague")) {
            return MobCompatSubRole.ILLAGER_ALCHEMIST;
        }
        if (containsAny(text, "illusion", "trick", "mirage", "phantasm", "decei")) {
            return MobCompatSubRole.ILLAGER_ILLUSIONIST;
        }
        if (containsAny(text, "archiv", "scholar", "book", "scribe", "librar", "sage")) {
            return MobCompatSubRole.ILLAGER_SCHOLAR;
        }
        if (containsAny(text, "engineer", "tinker", "bomb", "grief", "demol", "sapper", "mechan")) {
            return MobCompatSubRole.ILLAGER_ENGINEER;
        }
        if (containsAny(text, "evok", "invok", "sorcer", "conjur", "wizard", "warlock", "enchant",
                "summon", "magi", "spell", "mage", "caller")) {
            return MobCompatSubRole.ILLAGER_CONJURER;
        }
        if (containsAny(text, "knight", "guard", "shield", "bash", "legion", "inquisit", "paladin",
                "warden", "heavy", "armour", "armor")) {
            return MobCompatSubRole.ILLAGER_HEAVY;
        }
        if (containsAny(text, "vindic", "axe", "berserk", "marauder", "executioner", "warrior",
                "spear", "blade", "sword", "skirmish", "brute", "mountaineer")) {
            return MobCompatSubRole.ILLAGER_BRUTE;
        }
        return MobCompatSubRole.PILLAGER;
    }

    private static boolean containsAny(String haystack, String... needles) {
        if (haystack == null || haystack.isEmpty()) {
            return false;
        }
        for (String n : needles) {
            if (haystack.contains(n)) {
                return true;
            }
        }
        return false;
    }

    private static String norm(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    private static String namespaceOf(String rl) {
        int colon = rl.indexOf(':');
        return colon <= 0 ? "" : rl.substring(0, colon);
    }

    private static String stripNamespace(String rl) {
        int colon = rl.indexOf(':');
        return colon < 0 ? rl : rl.substring(colon + 1);
    }
}
