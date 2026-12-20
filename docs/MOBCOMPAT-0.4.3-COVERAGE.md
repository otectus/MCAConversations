# MCA: Mob Compatibility 0.4.3 Integration & Roster Coverage (`MCAConversations 2.0.4`)

This document is the checked-in coverage matrix for **MCA: Conversations 2.0.4** across **Forge 1.20.1** and **NeoForge 1.21.1**, verified directly against upstream mod JAR metadata and bytecode.

## Verified Upstream Build Metadata

| Family | Display Name | Mod ID | Forge 1.20.1 Verified Artifact | NeoForge 1.21.1 Verified Artifact | 1.21.1 vs 1.21.11 Note |
|---|---|---|---|---|---|
| **F1** | Fantasy Knights & Factions (Modrinth `zPjzMzn9`) | `villagerpatrols` | `villagerpatrols-1.0.3.jar` (`34` entity types) | `villagerpatrols-1.0.3b.jar` (`34` entity types) | Verified on `1.21.1` (`1.0.3b`); `1.21.11` builds are distinct and out of scope for `1.21.1`. |
| **M1** | Millager (Village Defenders) | `millager` | `millager-forge-1.20.1-0.7.7.jar` (`13` entity types + `1` profession) | `millager-neoforge-1.21.1-0.7.7.jar` (`13` entity types + `1` profession) | Verified on `1.21.1` (`0.7.7`); `1.21.11` is not applicable. |

### Companion Dependency Status

- **MCA: Conversations 2.0.4** ships the complete consumer-side support for both families: `MobCompatSpecies.FANTASY_FACTION` & `MobCompatSpecies.MILLAGER`, 19 sub-roles, explicit non-NPC exclusions, `mobcompat.*` context keys, `fantasy_factions_ways` & `millager_watch` branching topics (including *The Broken Standard* and *The Second Watch* scenes), EN/PT-BR/PT-PT voices/mannerisms/root greetings, `[mobcompat]` per-family/exclusion config toggles, unified portrait/speaker resolution, and Quests `talk_about`/`unlock_topic` speaker-constrained interop.
- **MCA: Mob Compatibility 0.4.3** (`mcamobcompat-forge-0.4.3+1.20.1.jar` and `mcamobcompat-neoforge-0.4.3+1.21.1.jar`) verified live on both dedicated servers with active adapters `mcamobcompat:fantasy_knights`, `mcamobcompat:fantasy_knights_hostiles`, and `mcamobcompat:millager`.
- **MCA: Quests 2.0.3** (`mcaquests-2.0.3.jar`) verified live on both loaders mounting `mcaquests/mobcompat_quests` (`280` quests) and binding Conversations' `mcaconversations:talk_about` and `mcaconversations:unlock_topic` extensions; standalone quest datapacks specifically authored for *The Broken Standard* or *The Second Watch* remain outside Conversations' repository scope. When any optional mod is absent, Conversations cleanly disables the corresponding topics/voices with zero static linkage and zero errors.

---

## F1 · Fantasy Knights & Factions (`villagerpatrols`, 34 Registry Rows)

All 31 humanoid entity types map to `MobCompatSpecies.FANTASY_FACTION`, adapters `mcamobcompat:fantasy_knights` (allied/neutral) / `mcamobcompat:fantasy_knights_hostiles` (opposing), topic `fantasy_factions_ways`, and portrait target `MobCompatClientBridge.portraitTargetOf` (honoring native vs MCA appearance policy). The 3 non-NPC objects/projectiles are unconditionally excluded even if an adapter ID is provided.

| Entity Registry ID | Classification | Sub-Role (`MobCompatSubRole`) | Role Label Key | Default Alignment / Permission | Voice & Root Pool | Topics | Portrait Source | Exclusion / Notes |
|---|---|---|---|---|---|---|---|---|
| `villagerpatrols:knight` | Included | `faction_knight` | `mcaconversations.mobcompat.role.faction_knight` | Allied (`friendly`/`neutral` per player) | `fantasy_faction` | `fantasy_factions_ways` | Unified `portraitTargetOf` | Patrol infantry |
| `villagerpatrols:knight_shield` | Included | `faction_knight` | `mcaconversations.mobcompat.role.faction_knight` | Allied (`friendly`/`neutral` per player) | `fantasy_faction` | `fantasy_factions_ways` | Unified `portraitTargetOf` | Shield bearer |
| `villagerpatrols:knight_leader` | Included | `faction_knight_leader` | `mcaconversations.mobcompat.role.faction_knight_leader` | Allied (quest-giver eligible) | `role.faction_knight_leader` -> `fantasy_faction` | `fantasy_factions_ways` | Unified `portraitTargetOf` | Featured officer voice |
| `villagerpatrols:village_guard` | Included | `faction_village_guard` | `mcaconversations.mobcompat.role.faction_village_guard` | Allied (law enforcement) | `fantasy_faction` | `fantasy_factions_ways` | Unified `portraitTargetOf` | Local patrol guard |
| `villagerpatrols:village_guard_leader` | Included | `faction_village_guard` | `mcaconversations.mobcompat.role.faction_village_guard` | Allied (law enforcement) | `fantasy_faction` | `fantasy_factions_ways` | Unified `portraitTargetOf` | Guard captain |
| `villagerpatrols:male_healer` | Included | `faction_healer` | `mcaconversations.mobcompat.role.faction_healer` | Allied (civilian/support) | `fantasy_faction` | `fantasy_factions_ways` | Unified `portraitTargetOf` | Camp healer |
| `villagerpatrols:female_healer` | Included | `faction_healer` | `mcaconversations.mobcompat.role.faction_healer` | Allied (civilian/support) | `fantasy_faction` | `fantasy_factions_ways` | Unified `portraitTargetOf` | Camp healer |
| `villagerpatrols:male_wizard` | Included | `faction_wizard` | `mcaconversations.mobcompat.role.faction_wizard` | Allied / Neutral | `fantasy_faction` | `fantasy_factions_ways` | Unified `portraitTargetOf` | Camp mage |
| `villagerpatrols:female_wizard` | Included | `faction_wizard` | `mcaconversations.mobcompat.role.faction_wizard` | Allied / Neutral | `fantasy_faction` | `fantasy_factions_ways` | Unified `portraitTargetOf` | Camp mage |
| `villagerpatrols:elf` | Included | `faction_elf` | `mcaconversations.mobcompat.role.faction_elf` | Neutral (per player) | `fantasy_faction` | `fantasy_factions_ways` | Unified `portraitTargetOf` | Forest scout/kin |
| `villagerpatrols:dwarf` | Included | `faction_dwarf` | `mcaconversations.mobcompat.role.faction_dwarf` | Neutral (per player) | `fantasy_faction` | `fantasy_factions_ways` | Unified `portraitTargetOf` | Faction dwarf |
| `villagerpatrols:male_villager` | Included | `faction_traveler` | `mcaconversations.mobcompat.role.faction_traveler` | Neutral (civilian) | `fantasy_faction` | `fantasy_factions_ways` | Unified `portraitTargetOf` | Road traveler |
| `villagerpatrols:female_villager` | Included | `faction_traveler` | `mcaconversations.mobcompat.role.faction_traveler` | Neutral (civilian) | `fantasy_faction` | `fantasy_factions_ways` | Unified `portraitTargetOf` | Road traveler |
| `villagerpatrols:evil_knight` | Included | `faction_evil_knight` | `mcaconversations.mobcompat.role.faction_evil_knight` | Opposing (hostile unless surrendered/allied) | `fantasy_faction` (guarded/hostile) | `fantasy_factions_ways`, `surrender_parley` | Unified `portraitTargetOf` | Hostile gated by `maySocialize` |
| `villagerpatrols:evil_knight_shield` | Included | `faction_evil_knight` | `mcaconversations.mobcompat.role.faction_evil_knight` | Opposing (hostile unless surrendered/allied) | `fantasy_faction` (guarded/hostile) | `fantasy_factions_ways`, `surrender_parley` | Unified `portraitTargetOf` | Hostile gated by `maySocialize` |
| `villagerpatrols:evil_knight_leader` | Included | `faction_evil_knight` | `mcaconversations.mobcompat.role.faction_evil_knight` | Opposing (hostile unless surrendered/allied) | `fantasy_faction` (guarded/hostile) | `fantasy_factions_ways`, `surrender_parley` | Unified `portraitTargetOf` | Hostile gated by `maySocialize` |
| `villagerpatrols:bandit` | Included | `faction_bandit` | `mcaconversations.mobcompat.role.faction_bandit` | Opposing (hostile unless surrendered) | `fantasy_faction` (guarded/hostile) | `fantasy_factions_ways`, `surrender_parley` | Unified `portraitTargetOf` | Outlaw highwayman |
| `villagerpatrols:orc` | Included | `faction_orc` | `mcaconversations.mobcompat.role.faction_orc` | Opposing (hostile unless surrendered) | `fantasy_faction` (guarded/hostile) | `fantasy_factions_ways`, `surrender_parley` | Unified `portraitTargetOf` | Hostile raider |
| `villagerpatrols:evil_wizard` | Included | `faction_outlaw_mage` | `mcaconversations.mobcompat.role.faction_outlaw_mage` | Opposing (hostile unless surrendered) | `fantasy_faction` (guarded/hostile) | `fantasy_factions_ways`, `surrender_parley` | Unified `portraitTargetOf` | Hostile caster |
| `villagerpatrols:vampire` | Included | `faction_outlaw_mage` | `mcaconversations.mobcompat.role.faction_outlaw_mage` | Opposing (hostile unless surrendered) | `fantasy_faction` (guarded/hostile) | `fantasy_factions_ways`, `surrender_parley` | Unified `portraitTargetOf` | Hostile night faction |
| `villagerpatrols:male_vampire_villager` | Included | `faction_outlaw_mage` | `mcaconversations.mobcompat.role.faction_outlaw_mage` | Opposing (hostile unless surrendered) | `fantasy_faction` (guarded/hostile) | `fantasy_factions_ways`, `surrender_parley` | Unified `portraitTargetOf` | Hostile night faction |
| `villagerpatrols:female_vampire_villager` | Included | `faction_outlaw_mage` | `mcaconversations.mobcompat.role.faction_outlaw_mage` | Opposing (hostile unless surrendered) | `fantasy_faction` (guarded/hostile) | `fantasy_factions_ways`, `surrender_parley` | Unified `portraitTargetOf` | Hostile night faction |
| `villagerpatrols:shadow` | Included | `faction_outlaw_mage` | `mcaconversations.mobcompat.role.faction_outlaw_mage` | Opposing (hostile unless surrendered) | `fantasy_faction` (guarded/hostile) | `fantasy_factions_ways`, `surrender_parley` | Unified `portraitTargetOf` | Hostile shadow entity |
| `villagerpatrols:human_pillager` | Included | `faction_illager_mercenary` | `mcaconversations.mobcompat.role.faction_illager_mercenary` | Opposing (hostile unless surrendered) | `fantasy_faction` (guarded/hostile) | `fantasy_factions_ways`, `surrender_parley` | Unified `portraitTargetOf` | Human raider variant |
| `villagerpatrols:human_vindicator` | Included | `faction_illager_mercenary` | `mcaconversations.mobcompat.role.faction_illager_mercenary` | Opposing (hostile unless surrendered) | `fantasy_faction` (guarded/hostile) | `fantasy_factions_ways`, `surrender_parley` | Unified `portraitTargetOf` | Human raider variant |
| `villagerpatrols:human_evoker` | Included | `faction_illager_mercenary` | `mcaconversations.mobcompat.role.faction_illager_mercenary` | Opposing (hostile unless surrendered) | `fantasy_faction` (guarded/hostile) | `fantasy_factions_ways`, `surrender_parley` | Unified `portraitTargetOf` | Human raider variant |
| `villagerpatrols:human_swordsman` | Included | `faction_illager_mercenary` | `mcaconversations.mobcompat.role.faction_illager_mercenary` | Opposing (hostile unless surrendered) | `fantasy_faction` (guarded/hostile) | `fantasy_factions_ways`, `surrender_parley` | Unified `portraitTargetOf` | Human raider variant |
| `villagerpatrols:human_archer` | Included | `faction_illager_mercenary` | `mcaconversations.mobcompat.role.faction_illager_mercenary` | Opposing (hostile unless surrendered) | `fantasy_faction` (guarded/hostile) | `fantasy_factions_ways`, `surrender_parley` | Unified `portraitTargetOf` | Human raider variant |
| `villagerpatrols:human_horseman` | Included | `faction_illager_mercenary` | `mcaconversations.mobcompat.role.faction_illager_mercenary` | Opposing (hostile unless surrendered) | `fantasy_faction` (guarded/hostile) | `fantasy_factions_ways`, `surrender_parley` | Unified `portraitTargetOf` | Mounted rider (sitting offset compensated) |
| `villagerpatrols:human_ravager_rider` | Included | `faction_illager_mercenary` | `mcaconversations.mobcompat.role.faction_illager_mercenary` | Opposing (hostile unless surrendered) | `fantasy_faction` (guarded/hostile) | `fantasy_factions_ways`, `surrender_parley` | Unified `portraitTargetOf` | Mounted rider (sitting offset compensated) |
| `villagerpatrols:human_witch` | Included | `faction_illager_mercenary` | `mcaconversations.mobcompat.role.faction_illager_mercenary` | Opposing (hostile unless surrendered) | `fantasy_faction` (guarded/hostile) | `fantasy_factions_ways`, `surrender_parley` | Unified `portraitTargetOf` | Human raider variant |
| `villagerpatrols:camping_seat` | **Excluded** | — | — | None | None | None | None | **Excluded**: non-NPC seat entity |
| `villagerpatrols:wizard_magic_projectile` | **Excluded** | — | — | None | None | None | None | **Excluded**: spell projectile |
| `villagerpatrols:shadow_rider_spawn` | **Excluded** | — | — | None | None | None | None | **Excluded**: spawn helper entity |

---

## M1 · Millager (`millager`, 13 Entity Rows + 1 Profession)

All 8 garrison soldier types + villager profession `millager:commander` map to `MobCompatSpecies.MILLAGER`, adapter `mcamobcompat:millager`, topic `millager_watch`. Shared-ID rogue outpost variants with `hostile` standing dynamically override `hostileRole=true` and `factionAlignment=opposing` per player. The 5 constructs and projectiles are unconditionally excluded.

| Entity / Profession ID | Classification | Sub-Role (`MobCompatSubRole`) | Role Label Key | Default Alignment / Permission | Voice & Root Pool | Topics | Portrait Source | Exclusion / Notes |
|---|---|---|---|---|---|---|---|---|
| `millager:archer` | Included | `millager_archer` | `mcaconversations.mobcompat.role.millager_archer` | Allied (hostile override for rogue outpost) | `millager` | `millager_watch` | Unified `portraitTargetOf` | Wall/roof archer |
| `millager:breacher` | Included | `millager_infantry` | `mcaconversations.mobcompat.role.millager_infantry` | Allied (hostile override for rogue outpost) | `millager` | `millager_watch` | Unified `portraitTargetOf` | Shield breaker |
| `millager:doctor` | Included | `millager_doctor` | `mcaconversations.mobcompat.role.millager_doctor` | Allied (medic/support) | `role.millager_doctor` -> `millager` | `millager_watch` | Unified `portraitTargetOf` | Featured medic voice; references construct reserves without personifying `bee_golem` |
| `millager:lancer` | Included | `millager_lancer` | `mcaconversations.mobcompat.role.millager_lancer` | Allied (mounted cavalry) | `role.millager_lancer` -> `millager` | `millager_watch` | Unified `portraitTargetOf` | Featured cavalry voice; sitting offset compensated |
| `millager:mauler` | Included | `millager_infantry` | `mcaconversations.mobcompat.role.millager_infantry` | Allied (hostile override for rogue outpost) | `millager` | `millager_watch` | Unified `portraitTargetOf` | Heavy melee |
| `millager:rioter` | Included | `millager_infantry` | `mcaconversations.mobcompat.role.millager_infantry` | Allied (hostile override for rogue outpost) | `millager` | `millager_watch` | Unified `portraitTargetOf` | Shield infantry |
| `millager:scouter` | Included | `millager_scouter` | `mcaconversations.mobcompat.role.millager_scouter` | Allied (hostile override for rogue outpost) | `millager` | `millager_watch` | Unified `portraitTargetOf` | Perimeter scout |
| `millager:swordmaster` | Included | `millager_infantry` | `mcaconversations.mobcompat.role.millager_infantry` | Allied (hostile override for rogue outpost) | `millager` | `millager_watch` | Unified `portraitTargetOf` | Elite melee |
| `minecraft:villager` (prof `millager:commander`) | Included | `millager_commander` | `mcaconversations.mobcompat.role.millager_commander` | Allied (quest-giver eligible) | `millager` | `millager_watch` | Unified `portraitTargetOf` | Garrison commander profession |
| `millager:bee_golem` | **Excluded** | — | — | None | None | None | None | **Excluded**: non-humanoid construct |
| `millager:explosive_arrow` | **Excluded** | — | — | None | None | None | None | **Excluded**: projectile |
| `millager:molotov_cocktail` | **Excluded** | — | — | None | None | None | None | **Excluded**: projectile |
| `millager:molotov_cocktail_plus` | **Excluded** | — | — | None | None | None | None | **Excluded**: projectile |
| `millager:tnt_projectile` | **Excluded** | — | — | None | None | None | None | **Excluded**: projectile |
