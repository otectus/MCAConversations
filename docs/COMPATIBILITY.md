# Compatibility and integrations

## MCA Reborn and loader requirements

MCA: Conversations resolves MCA Reborn classes reflectively by name at runtime (`McaBinding`) rather than statically linking against one package root, allowing a single jar to span MCA's package migrations (`forge.net.mca.*` / `forge.net.conczin.mca.*` on Forge; `net.conczin.mca.*` on NeoForge; `fabric.net.mca.*` on Fabric).

| Version / Loader | Mod Version | Required MCA Reborn | Other Hard Dependencies | Notes |
|---|---|---|---|---|
| **1.20.1 Forge** | `2.0.0` | `[7.6,8)` (built on `7.7.0-beta.2`, verified on `7.6.20`–`7.7.2`) | Forge `47.x+` (built `47.4.10`) | **Do not use MCA `7.7.0-beta.1`** (broken upstream refmap). **Architectury API** is only needed if you run MCA `7.6.x`; MCA `7.7+` dropped it, and MCA: Conversations never depends on it |
| **1.21.1 NeoForge** | `2.0.0` | `[7.7.13,8)` (built on `7.8.2+1.21.1`, verified on `7.7.13`–`7.8.2+1.21.1`) | NeoForge `21.1.234+` (`21.1.268`) | `1.8.4+` handles MCA `7.8.0-beta.1`'s `InteractTask.followPlayer` signature and `mca:grieve` brain activity; `2.0.0` achieves full parity with Forge `2.0.0` and binds all optional `2.0.0` MCA members on `7.8.1` / `7.8.2` |
| **26.2 Fabric** | `1.6.4` | `>=8.1.11` | Fabric Loader `0.19.5+`, Fabric API, **Forge Config API Port** `>=26.2.1` | Protocol `3` configuration-phase handshake. Automatically migrates existing Forge `1.20.1` / NeoForge `1.21.1` world stores and player data (see below) |
| **1.20.1 Fabric** | `1.2.1` | `>=7.6.0 <8.0.0` (built on `7.6.20`) | Fabric Loader `>=0.16.14`, Fabric API `>=0.92.0`, **Forge Config API Port** `>=8.0.3` (plus Architectury API for MCA `7.6`) | Earlier `1.2.1` feature set. Do not pair with MCA `7.7.0-beta.2` on `1.20.1` Fabric (its `ClassTweaker v1` access widener requires a newer Fabric Loader) |

---

## Multiplayer sync and protocol versions

**Client and server must both install MCA: Conversations** at a matching network protocol:

| Port | Protocol | Behavior on Mismatch |
|---|---|---|
| Forge `1.20.1` (`2.0.0`) & NeoForge `1.21.1` (`2.0.0`) | `7` | Connection refused on mismatch (`ConversationsNetwork.PROTOCOL`; `CustomPacketPayload` registrar on NeoForge) |
| Forge `1.20.1` (`1.8.3`–`1.8.7`) & NeoForge `1.21.1` (`1.8.3`–`1.8.7`) | `6` | Connection refused by Forge/NeoForge channel version check |
| Fabric `26.2` (`1.6.4`) | `3` | Mandatory configuration-phase handshake disconnects mismatched or missing clients with both versions named |
| Fabric `1.20.1` (`1.2.1`) | `1` | Channel version `1` |

- Gameplay rules (`<world>/serverconfig/mcaconversations-server.toml`) are authoritative on the server and synced automatically to clients on join.
- Public chat replies (`chatModePublicReplies = true`) and public gesture events are resolved once server-side so every player in range sees the exact same line and gesture; private/confidant lines and private dialogue gestures are sent only to the participating player.

### Migrating a Forge/NeoForge world to Fabric `26.2`

If you load an existing `1.20.1` Forge or `1.21.1` NeoForge save under **Fabric `26.2`**:
- All eight world stores (`mcaconversations_gossip.dat`, `_dispositions.dat`, `_progress.dat`, `_identity.dat`, `_history.dat`, `_history_backup.dat`, `_culture.dat`, `_court.dat`) import once into `<world>/data/mcaconversations/*.dat` (leaving the old files intact and recording imported stems in `legacy_imports.dat`).
- Player `gift_memory` and `chat_mode` migrate once from `ForgeCaps` or `neoforge:attachments` into Fabric attachments.
- **Back up your world first:** once Fabric `26.2` saves a player `.dat` file, the legacy `ForgeCaps` / `neoforge:attachments` root is stripped by vanilla/Fabric saving, so you cannot safely roll that player file backward without a backup.

---

## Optional mod integrations

All optional integrations load lazily and fail gracefully — removing any of them leaves no broken dialogue lines or missing-class crashes.

### Townstead (`[0.7.5,0.9)`, verified on `0.7.6` & `0.8.1`)

- **Dual adapter**: Automatically binds Townstead `0.8.0+`'s public `api.v1` when present, or falls back to the `0.7.x` reflective facade on older builds.
- **World Switchboard respected (`0.8.0+`)**: Disabling a Townstead system (`shifts`, `careers`, `work`, `hangouts`, `roots`, `spirit`, `calendar`, `cultures`, `chronicles`) disables only the matching *Life here* topics, context fields, and conditions.
- **What Townstead adds**:
  - The **Life here** (`conversations.cat.townstead`) category with 8 topics: `wellbeing` (including thermal cold/heat check-ins), `daily_rhythm` (shifts and hangouts), `mastery` (training, tiers, work orders), `age_and_life`, `roots`, `home_and_place`, `community`, and `calendar`.
  - Working/collapsed schedule respect in Chat Mode, 1-tick post-gift need relief checks, custom personality profile lookup, `townstead_fit` dialogue check modifiers (clamped to `maxCheckFit`), and Townstead gossip events.
  - Numbered choice support (`numericResponseShortcuts`) and emotion tags inside Townstead's RPG dialogue screen.
  - Chronicle story belief coloring and one-time Chronicle milestone publications (`mcaconversations:promise_kept`, `mcaconversations:reconciled`).
  - **Persona protection**: Authored Townstead Personas retain their own screens and stories untouched; Conversations withholds generic topics/chat and masks undisclosed family names.

### MCA: Quests (`[0.8,)`, verified on `2.0.0`)

- Registers the `mcaconversations:talk_about` objective (triggered when a topic's cooldown is first written, not on repeat clicks) and `mcaconversations:unlock_topic` reward.
- Adds 4 dialogue conditions (`conversations_quest_available`, `_active`, `_ready`, `_completed`), `conversations_quest_open`, and the `quest_state` commitment resolver.
- Villagers react to active/finished quests, gain the `proud` mood on completion, speak quest prompts in their MCA personality voice, and seed quest gossip.

### MCA: Reputation (`[0.2,)` / `0.6.0+`, verified on `0.6.6`)

- Integrates `conversations_reputation`, `conversations_reputation_incident`, and (`0.6.0+`) `conversations_reputation_profile` + `standing.*` context fields (`speaker_knows_player`, `speaker_recognition_tier`, `speaker_known_for`).
- Enables courteous `respected_stranger` greetings when respected in a village, speaker-filtered remarks about what that villager actually heard you did, and deduplicated deed/apology recording via `conversations_reputation_signal`.

### MCA: Kingdoms (`[0.1,)`, formerly `ultima_kingdoms`)

- Supports `kingdom_gate` topic restrictions, `conversations_kingdom` branch conditions, and `civic_contact` / `conversations_civic` guild introductions and commission requests (`guild_contact`).
- **Forge `1.20.1` (`1.8.4+`) & NeoForge `1.21.1` (`1.8.6+`) + Kingdoms `0.4.0+`**: Adds `realm_contact`, the `realm_court` topic (petitions, audiences, favours, realm work), `conversations_realm`, and the `kingdoms_commitment` resolver.

### MCA Capitals (`[1.3,)`, verified on `1.3.5` on `1.21.1` & `1.3.6` on `1.20.1`)

- Adds `crown`, `court`, `house`, and `realm` topics for capital villages, reads `capital.*` context fields (sovereign, heir, house, court title, alliances/wars, mourning), turns capital chronicle entries and title changes into gossip, and prompts one-time title-change remarks. Read-only (`Capitals` owns all decrees and actions).

### MCA: Crime (`1.8.0+`, verified on `0.9.7`)

- Adds `conversations_crime_wanted`, `conversations_crime_band` (`lawful` / `neutral` / `outlaw`), `conversations_crime_jailed`, `conversations_crime_heat`, and `crime.*` context fields.
- Guards/archers voice legal challenges in personality; crime witnesses record `mcaconversations.crime.saw.<id>`.

### MCA: Mob Compatibility (`0.3.4+`, Forge `1.20.1` & NeoForge `1.21.1`)

- Respects the `mcamobcompat_hostile` scoreboard tag so hidden MCA person entities backing Pillagers, Witches, and Illagers never greet players, reply in chat, join group scenes, spread rumours, signal bubbles, or answer emotes. Guards, recruits, workers, and traders remain unaffected.

### Emotecraft and Serene Seasons

- **Emotecraft**: Not required for MCA: Conversations' `1.8.3` native gestures (`NATIVE` uses embedded `anim-core`). Needed only if you want Townstead to play Emotecraft reaction animations or want villagers to answer your Emotecraft waves/claps (`playerEmoteResponses = true`, requires Emotecraft on the server).
- **Serene Seasons**: Used automatically when present (under `calendarSource = AUTO` or `SERENE_SEASONS`) for season detection; otherwise falls back cleanly to Townstead's calendar or Conversations' `seasonYearLengthDays` cycle. On Fabric `26.2`, Serene Seasons requires GlitchCore.

### Built-in modded profession support

Hand-written work-talk profiles (`37` total) ship out of the box for **MCA Reborn** (`guard`, `archer`, `adventurer`, `mercenary`, `cultist`, `outlaw`), **More Villagers** (`8` roles), **Chef's Delight** (`2` roles), **Ars Nouveau** (`shady_wizard`), **Ice and Fire** (`scribe`), **Vampirism** (`3` roles), and **Werewolves** (`werewolf_expert`). All other modded professions automatically use a localized generic template (`profession_name`).

### 2.0.0 Reflection-Only Ecosystem Integrations (`compat.ecosystem`)

Optional companion integrations use reflective lookup and `SocialExtensionRegistry` SPI contracts with zero static bytecode references (`NoOptionalEcosystemStaticLinkTest`):
- **Runic Skills, Classes, Races, Gods, and RPG Lore** (`RunicEcosystemBridge`): Reads optional progression, lineage, devotion, and codex state reflectively without locking a player's social identity to a starting class.
- **Immersive Crafting Series** (`ImmersiveCraftingBridge` — exact 6 mod IDs: `immersive_smithing`, `immersive_tanning`, `immersive_jewelry`, `immersive_enchanting`, `immersive_brewing`, and `immersive_wool`): Probes each mod's public API reflectively and inspects genuine item provenance NBT tags (`immersive_smithing`, `immersive_tanning`, `immersive_jewelry`, `immersive_brewing`, `CraftQuality`, `Quality`, `ImmersiveQuality`, `MakersMark`, `CrafterName`) without inventing provenance.
- **Effective Instruments** (`EffectiveInstrumentsBridge`): Probes `EffectiveInstrumentsAPI` reflectively for performance reaction context.
- **Future Companion Contracts (`CONTRACT_ONLY` until installed)**: `mca_activities`, `mca_commerce`, `mca_guilds`, `mca_traditions`, `runic_chronicles`, and `runecraft_core` report `CONTRACT_ONLY` via `/conversations social20 integrations` until an external provider registers cleanly on `SocialExtensionRegistry.instance()`. See [Public API & Events](PUBLIC_API.md) and [Save Migration (2.0.0)](SAVE_MIGRATION.md) for companion integration contracts and upgrade steps.
