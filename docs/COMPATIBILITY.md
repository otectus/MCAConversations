# Compatibility and integrations

## MCA Reborn and loader requirements

MCA: Conversations resolves MCA Reborn classes reflectively by name at runtime (`McaBinding`) rather than statically linking against one package root, allowing a single jar to span MCA's package migrations (`forge.net.mca.*` / `forge.net.conczin.mca.*` on Forge; `net.conczin.mca.*` on NeoForge; `fabric.net.mca.*` on Fabric).

| Version / Loader | Mod Version | Required MCA Reborn | Other Hard Dependencies | Notes |
|---|---|---|---|---|
| **1.20.1 Forge** | `2.1.2` | `[7.6,8)` (built on `7.7.6+1.20.1`, verified on `7.6.20`–`7.7.6`) | Forge `47.x+` (built `47.4.10`, verified on `47.4.23`) | **Do not use MCA `7.7.0-beta.1`** (broken upstream refmap). **Architectury API** is only needed if you run MCA `7.6.x`; MCA `7.7+` dropped it, and MCA: Conversations never depends on it. Full `2.1.2` functional parity with NeoForge `1.21.1` (Protocol `13`, Social Journal search/filter/sort/six-audience standing, promised supply fulfillment, Townstead `0.8.2` / `0.7.6` stability hardening, Kingdoms `0.6.2+` governance companion) |
| **1.21.1 NeoForge** | `2.1.2` | `[7.7.13,8)` (built on `7.8.5+1.21.1`, verified on `7.7.13`–`7.8.5+1.21.1`) | NeoForge `21.1.234+` (`21.1.268`) | `2.1.2` probes MCA `7.7.13` through `7.8.5+1.21.1` via `META-INF/neoforge.mods.toml`, resolves Townstead `0.8.2` / `0.7.6` Talk ownership, `RpgDialogueScreen` `F1`/DialogueLog/numbering, `ScreenEvent.Closing` child restore, NeoForge 1.21.1 Social Journal blur (`J01`), Protocol `13` three-collection filterable journal pagination & six-audience standing (`J02`), tri-state effect safety (`C06`), and Kingdoms `0.6.2+` governance/Espionage handoffs (`C07`) |
| **26.2 Fabric** *(in-repo port)* | `1.6.4` | `>=8.1.11` | Fabric Loader `0.19.5+`, Fabric API, **Forge Config API Port** `>=26.2.1` | Protocol `3` configuration-phase handshake. Automatically migrates existing Forge `1.20.1` / NeoForge `1.21.1` world stores and player data (see below) |
| **1.20.1 Fabric** | `1.2.1` | `>=7.6.0 <8.0.0` (built on `7.6.20`) | Fabric Loader `>=0.16.14`, Fabric API `>=0.92.0`, **Forge Config API Port** `>=8.0.3` (plus Architectury API for MCA `7.6`) | Earlier `1.2.1` feature set. Do not pair with MCA `7.7.0-beta.2` on `1.20.1` Fabric (its `ClassTweaker v1` access widener requires a newer Fabric Loader) |

---

## Multiplayer sync and protocol versions

**Client and server must both install MCA: Conversations** at a matching network protocol:

| Port | Protocol | Behavior on Mismatch |
|---|---|---|
| Forge `1.20.1` (`2.1.2`) & NeoForge `1.21.1` (`2.1.2`) | `13` | Connection refused on mismatch (`ConversationsNetwork.PROTOCOL` / `CustomPacketPayload` registrar). Protocol `13` upgrades `SocialJournalSyncS2CPacket` and `SocialRunecraftSyncS2CPacket` with monotonic `requestId` correlation, three-collection (`notes`, `invitations`, `letters`) pagination + People search/filter/sort inside the measured 24,576-byte wire cap, settlement-aware six-audience standing summaries, and localized return-summary cards |
| Forge `1.20.1` (`2.1.0`) & NeoForge `1.21.1` (`2.1.0`) | `11` | Connection refused on mismatch. Protocol `11` added `DynamicAudience*` payloads for MCA: Kingdoms `0.6.0+` conversational governance |
| Forge `1.20.1` (`2.0.4`) & NeoForge `1.21.1` (`2.0.4`) | `10` | Connection refused on mismatch (`ConversationsNetwork.PROTOCOL` / `CustomPacketPayload` registrar). Protocol `10` added monotonic revisioned, count+UTF-8-byte-bounded Social Journal pagination |
| Forge `1.20.1` (`2.0.3`) & NeoForge `1.21.1` (`2.0.3`) | `9` | Connection refused on mismatch. Protocol 9 replaced `TownsteadSpecialActionsS2C` with a scoped, expiring interaction route and added `InteractionRouteQueryC2S`; protocol 8 also added the `NativeNpcDialogue*` packets |
| Forge `1.20.1` (`2.0.0`–`2.0.2`) & NeoForge `1.21.1` (`2.0.0`–`2.0.2`) | `7` | Connection refused on mismatch |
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

### Townstead (`[0.7.5,0.9)`, verified on `0.7.6`, `0.8.1`, & `0.8.2`)

- **Mutually Supported Version Pairings (2.1.2):**
  - **NeoForge `1.21.1` + Townstead `0.8.2+1.21.1`:** Requires **MCA Reborn `7.8.3+1.21.1`–`7.8.5+1.21.1`** (Townstead `0.8.2` declares `mca = "[7.8.3,)"` and FML cleanly rejects MCA `7.8.2` or older).
  - **NeoForge `1.21.1` + Townstead `0.7.6+1.21.1`:** Pair with **MCA Reborn `7.7.36-beta.3+1.21.1`** and **Patchouli `1.21.1-93-NEOFORGE`** (mandatory dependency of Townstead `0.7.6`). `InteractScreenLegacyTalkMixin` (priority `900`) applies automatically when `TownsteadConfig.isRpgDialogueEnabled()` is absent so `MCA: Conversations` mode opens cleanly without conflicting with `Townstead RPG` mode.
  - **Forge `1.20.1` + Townstead `0.8.2+1.20.1`:** Pair with **MCA Reborn `7.7.5+1.20.1` or `7.7.6+1.20.1`** (`forge.net.conczin.mca.*`).
  - **Forge `1.20.1` + Townstead `0.7.6+1.20.1`:** Pair with **MCA Reborn `7.6.20`–`7.6.26+1.20.1`**, **Architectury API `9.2.14`**, and **Patchouli `1.20.1-85-FORGE`**. *Upstream note:* Townstead `0.7.6+1.20.1` statically links both `forge.net.mca.*` and Architectury's `RegistrySupplier` even though its `mods.toml` leaves its MCA upper bound open (`[7.6.0,)`), so pairing Townstead `0.7.6+1.20.1` with MCA `7.7.1+` (`forge.net.conczin.mca.*`, including `7.7.6`) or without Architectury causes an upstream `NoClassDefFoundError` in Townstead regardless of Conversations.
  - **Townstead absent or `[dialogue] useRpgDialogue = false`:** MCA: Conversations runs standalone with zero Townstead requirement, and saved `overrideTownsteadDialogueGui = false` preferences fall back cleanly to MCA: Conversations with a status notice.
- **Dual adapter**: Automatically binds Townstead `0.8.0+`'s public `api.v1` when present, or falls back to the `0.7.x` reflective facade on older builds (including both `clearStaleResidue` and `0.8.2`'s `clearHostResidue` on `McaAnimationBridge`).
- **World Switchboard respected (`0.8.0+`)**: Disabling a Townstead system (`shifts`, `careers`, `work`, `hangouts`, `roots`, `spirit`, `calendar`, `cultures`, `chronicles`) disables only the matching *Life here* topics, context fields, and conditions.
- **What Townstead adds**:
  - The **Life here** (`conversations.cat.townstead`) category with 8 topics: `wellbeing` (including thermal cold/heat and `2.0.4` thirst check-ins when Townstead thirst is active), `daily_rhythm` (shifts and hangouts), `mastery` (training, tiers, work orders), `age_and_life`, `roots`, `home_and_place`, `community`, and `calendar`.
  - Working/collapsed schedule respect in Chat Mode, transformed-werewolf speech/greet/group silence guards (`Townstead.canTalk`), 1-tick post-gift need relief checks, custom personality profile lookup, `townstead_fit` dialogue check modifiers (clamped to `maxCheckFit`), and Townstead gossip events.
  - Numbered choice support (`numericResponseShortcuts`) and filtered Townstead-native emotion tags inside Townstead's RPG dialogue screen (`TownsteadEmotionTagOverridesMixin`), plus bypassing `VillagerChatInterceptor` TTS suppression and `VillagerMessage*` markup stripping whenever Townstead's `RpgDialogueScreen` is open (any phase, including typewriter reveal and `CostumeTalk`).
  - **Dialogue menu selection (`2.0.3`, `[display] overrideTownsteadDialogueGui`)**: `overrideTownsteadDialogueGui` (`true` default for new installs, explicit values preserved) is the single client-local source of truth behind the **Dialogue menu** toggle (`MCA: Conversations` vs `Townstead RPG`) in Presentation settings (`P`), NeoForge/Forge Mod Config (`ConversationsClientSettingsScreen`), and `/conversations client settings|menu`. Setting `Townstead RPG` (`false`) yields ordinary MCA Talk and Townstead's Talk keybind (`R`) to Townstead's real `RpgDialogueScreen` when Townstead is installed, supported, and its `[dialogue] useRpgDialogue` is `true`, falling back gracefully with an explanatory status if unavailable. Townstead `CostumeTalk` (e.g., `[vampirism]` spawn replacements) and Townstead's own story and Persona dialogue stay Townstead's in both modes; the Career Tree link is offered only when the server grants it for that villager (`TownsteadSpecialActionsS2C`, `townstead_more`, zero-reroll return).
  - **Persona, story and costume ownership (`2.0.3`–`2.0.4`, protocol `9`–`10`)**: Townstead `0.8.x` authored characters (Personas), villagers offering or playing a Townstead story, and costume hosts belong to Townstead. The server decides per player and per villager (`compat/policy/InteractionPolicy`) and Conversations then leaves those villagers alone everywhere: no generic Chat page, typed chat, greetings, group interjections, attention prompts, gossip, letters, invitations or gift effects, and a discussion already open ends if ownership changes. A villager whose status cannot be read yet (just spawned, or a failed probe) is treated as owned until it can. Names pass through Townstead's name masks, so a Persona's told-only family name is never shown to a player who was not told it; a line that would reveal one is not overheard by bystanders. In `2.0.4`, promises pause while Townstead owns a villager, village news persists across restarts, and remote letters/invitations check Townstead ownership per player (including unloaded villagers) and mask hidden senders in older journal letters. See [Townstead integration](TOWNSTEAD.md).

### Vampirism & Werewolves (`2.0.3+`, optional)

- **Zero static links (`NoVampirismStaticLinkTest`, `NoWerewolvesStaticLinkTest`, `vampirismProbeTest`, `werewolvesProbeTest`)**: Binds Vampirism (`VReference`, `IFactionRegistry`, `VampirePlayer`, `TotemHelper`, native Hunter/Vampire entity types) and Werewolves (`WerewolfTransformable`, `WerewolfForm`, `WerewolfPlayer`, `HumanWerewolfEntity`) reflectively on both NeoForge `1.21.1` (verified against `Vampirism-1.21-1.10.13.jar` + `Werewolves-1.21-2.0.3.3.jar`) and Forge `1.20.1` (`Vampirism-1.20.1-1.10.17.jar` + `Werewolves-1.20.1-2.0.2.7.jar`). Neither Townstead nor MCA: Mob Compatibility is required.
- **Truthful speaker/viewer separation (`SupernaturalIdentityResolver`, `SupernaturalContextSource`)**: Distinguishes MCA villagers with supernatural state, MCA: Mob Compatibility backing people, Townstead `WildCostume` replacements (`CostumeTalk`), native service NPCs (`HunterTrainerEntity`, `DummyHunterTrainerEntity`, `ITaskMasterEntity`, `ConvertedVillagerEntity`, level 0–3 `BasicHunterEntity` opening `HunterBasicMenu`), hostile mobs, and eligible native conversation NPCs without inventing fake MCA identities or exposing disguised player factions or latent/unrevealed infections.
- **Playable topics + standalone native NPC dialogue (`NativeNpcDialogueService`, `MobInteractMixin`, `NativeNpcDialogueScreen`)**: Ships 4 bilingual (`en_us`/`pt_br`/`pt_pt`) branching topics (`vampirism_night_routine`, `vampirism_hunter_watch`, `vampirism_village_shadow`, `werewolves_after_the_change`) plus scoped server-authoritative dialogue packs (`hunter.json`, `vampire.json`, `werewolf_human.json`) with per-viewer eligibility, revision-locked single execution, and live invalidation if a target turns hostile or transforms mid-conversation. Transformed Townstead werewolves (`!Townstead.canTalk`) and beast-form werewolves suppress all ordinary dialogue, greetings, attention bubbles, and group talk cleanly until reversion.

### Heartstead (`pueblovivo`, verified on `1.27.2` & `1.27.0`, Forge `1.20.1` & NeoForge `1.21.1`)

- **Zero static links (`NoHeartsteadStaticLinkTest`, `heartsteadProbeTest`)**: Uses `HeartsteadBinding` `MethodHandle`s and `@Pseudo` mixins gated cleanly by `MixinTargetPlugin`. Real-JAR probes pass on `heartstead-1.27.2` (`FULL`, `15/15` server capabilities + all client targets) and degrade safely on `heartstead-1.27.0` (`PARTIAL`, `14/15`, `READ_SETTINGS` absent). *(Fabric `1.27.2` targets Fabric `1.21.1`, while `MCAConversations_Fabric` is `1.20.1` / `26.2`, so no matching Fabric pair exists.)*
- **Single-authoritative coordination with Townstead, MCA: Quests, and MCA: Activities**: Coordinates under `heartstead.townsteadPolicy` (`AUTO` default), deduplicates Chat Mode (`Talk.onChat`) and gifts (`Gifts.onGift`), integrates CINEMATIC interaction ownership (`UNIFIED_CONVERSATIONS` / `HEARTSTEAD_NATIVE` / `SEPARATE_MENUS` / `COMPAT_NO_UI_REPLACEMENT`), yields camera to Aerial View, and exposes 8 branching topics + 6 shared outing adapters. See the dedicated [Heartstead integration reference](HEARTSTEAD_INTEGRATION.md).

### MCA: Romantic Expansion (`mcaromanticexpansion`, verified on Forge `1.0.6` & NeoForge `1.1.5`)

- **Zero static links (`NoExpansionStaticLinkTest`, `romanticExpansionProbeTest`, `verifyApiJar`)**: Binds `RomanticExpansionAPI`, `IAffectionManager`, `IRelationshipManager`, `SharedUmbrellaManager`, `CarryRuntime`, `PregnancyManager`, `MarriageConfig`, cooldowns, all 7 events, and 9 client screen/state classes reflectively on Forge `1.20.1` (`mcaromanticexpansion-1.0.6-1.20.1.jar`, CF `9095924`, `BOUND`, `9/9` caps) and NeoForge `1.21.1` (`mcaromanticexpansion-1.1.5-1.21.1.jar`, CF `9095937`, `BOUND`, `9/9` caps).
- **Authoritative MCA partner separation & confidant privacy**: Keeps MCA Reborn authoritative for spouse/kinship/eligibility (`McaCompat.playerPartner`), subscribes at `EventPriority.LOWEST` non-canceled, isolates private confidant disclosures per `(player, villager)` in `mcaconversations_romantic_bridge.dat`, excludes private love letters and wrapped gift boxes from gift/chat tracking (`PrivateItemGuard`), yields camera & NPC initiatives during shared umbrella/carry interactions, and ships `romantic_engagement_and_vows` + `romantic_shared_umbrella` + `12_romantic_expansion.json`. See the dedicated [Romantic Expansion integration reference](ROMANTIC_EXPANSION_INTEGRATION.md).

### MCA Social Expansion (`mcasocial`, verified on `1.0.1`, Forge `1.20.1` & NeoForge `1.21.1`)

- **Zero static links (`NoExpansionStaticLinkTest`, `socialExpansionProbeTest`, `verifyApiJar`)**: Binds Forge Capabilities / NeoForge `SocialAccess`, `ISocialContacts`, `SocialContact`, `SocialMemory`, `RelationshipHistory`, `SpontaneousSocialMessage`, `ContactRosterService`, `SocialDevices`, `SocialActionService`, `SocialRelationshipService`, `GiftPreferenceProfile`, messaging packets, and all 18 client screen classes on Forge `1.20.1` (`mca-se-1.20.1-v1.0.1.jar`, CF `9728931`, `BOUND`, `9/9` caps) and NeoForge `1.21.1` (`mca-se-NeoForge-1.21.1-v1.0.1.jar`, CF `9728952`, `BOUND`, `9/9` caps). Requires MCA `>=7.7.1-alpha.1` on Forge or `>=7.7.36-beta.3` on NeoForge when `mcasocial` is present; standalone Conversations remains unchanged without it.
- **Independent device, continuity, repair & purge rules**: Passes social-device right-clicks straight through to `mcasocial` once, separates remote inbox traffic from villager speech/correspondence, surfaces only truly completed exchanges and discovered favorites, routes in-person apology/reconciliation steps through `SocialActionService` + `SocialRelationshipService`, exposes one device-checked contextual shortcut (`SocialExpansionCinematicExtension`), purges derived pair data cleanly on Delete Contact / `/mcasocial forget` / death while preserving unrelated memories & other players' bonds, and ships `social_expansion_correspondence` + `social_expansion_repair` + `13_social_expansion.json`. See the dedicated [Social Expansion integration reference](SOCIAL_EXPANSION_INTEGRATION.md).

### Shoulder Surfing Reloaded (`shouldersurfing`, optional)

- **Zero static links**: Resolves Shoulder Surfing v5 (`IShoulderSurfing`, `api.client.Perspective`) and v4 (`ShoulderSurfing`, `api.model.Perspective`) reflectively via `ShoulderSurfingBridge` (`mods` without it and dedicated servers load normally).
- **Automatic temporary first person**: When Shoulder Surfing is actively in `SHOULDER_SURFING` view and an affected dialogue camera activates (`CINEMATIC` `ConversationCameraController` or Townstead `RpgDialogueScreen`), `DialoguePerspectiveCoordinator` and `DialogueShoulderSurfingHandler` switch cleanly to `FIRST_PERSON` via `changePerspective` before the first framed frame and hold a single continuous perspective across replies, submenus, child screens, and NPC handoffs.
- **Exact restoration & yielding**: Waits until zoom-out blending completes before restoring `SHOULDER_SURFING` with your original shoulder side, offset, distance, and controls intact (without persisting config); respects near-wall automatic first person, yields immediately if you manually change perspective or disconnect/change worlds, leaves text-only chat and vanilla perspectives alone, and safely suppresses conflicting `CINEMATIC` framing if a future version lacks `changePerspective`.

### MCA: Quests (`[0.8,)`, verified on `2.0.6`)

- Registers the `mcaconversations:talk_about` objective (triggered when a topic's cooldown is first written, not on repeat clicks; `2.0.4+` adds additive server-validated speaker constraints `speaker_uuid`, `speaker_role`, `speaker_species`, `speaker_adapter`, and `require_quest_giver`, plus live reach/quest-giver authorization checks and event deduplication) and `mcaconversations:unlock_topic` reward (`2.0.4+` accepts optional `character_uuid` and persists unlocks to `SocialLifeSavedData` under the canonical character UUID so unloaded/remote turn-ins never drop unlocks).
- Adds 4 dialogue conditions (`conversations_quest_available`, `_active`, `_ready`, `_completed` with optional `"quest"` filter), `conversations_quest_open`, and the `quest_state` commitment resolver.
- Villagers react to active/finished quests, gain the `proud` mood on completion, speak quest prompts in their MCA personality voice, and seed quest gossip.

### MCA: Reputation (`[0.2,)` / `0.6.0+`, verified on `0.7.3`)

- Integrates `conversations_reputation`, `conversations_reputation_incident`, and (`0.6.0+`) `conversations_reputation_profile` + `standing.*` context fields (`speaker_knows_player`, `speaker_recognition_tier`, `speaker_known_for`).
- Enables courteous `respected_stranger` greetings when respected in a village, speaker-filtered remarks about what that villager actually heard you did, and deduplicated deed/apology recording via `conversations_reputation_signal`.

### MCA: Kingdoms (`[0.1,)`, formerly `ultima_kingdoms`)

- Supports `kingdom_gate` topic restrictions, `conversations_kingdom` branch conditions, and `civic_contact` / `conversations_civic` guild introductions and commission requests (`guild_contact`).
- **Forge `1.20.1` (`1.8.4+`) & NeoForge `1.21.1` (`1.8.6+`) + Kingdoms `0.4.0+`**: Adds `realm_contact`, the `realm_court` topic (petitions, audiences, favours, realm work), `conversations_realm`, and the `kingdoms_commitment` resolver.

### MCA Capitals (`[1.3,)`, verified on `1.3.5` on `1.21.1` & `1.3.6` on `1.20.1`)

- Adds `crown`, `court`, `house`, and `realm` topics for capital villages, reads `capital.*` context fields (sovereign, heir, house, court title, alliances/wars, mourning), turns capital chronicle entries and title changes into gossip, and prompts one-time title-change remarks. Read-only (`Capitals` owns all decrees and actions).

### MCA: Crime (`1.8.0+`, verified on `1.0.6`)

- Adds `conversations_crime_wanted`, `conversations_crime_band` (`lawful` / `neutral` / `outlaw`), `conversations_crime_jailed`, `conversations_crime_heat`, and `crime.*` context fields.
- Guards/archers voice legal challenges in personality; crime witnesses record `mcaconversations.crime.saw.<id>`.

### MCA: Mob Compatibility (`0.3.4+` / `0.4.1+` / `0.4.3+`, Forge `1.20.1` & NeoForge `1.21.1`)

- **Zero static links**: Resolves `MobCompatibilityAPI` and MobCompat events reflectively (`MobCompatBridge`, `MobCompatEventObserver`). Removing MobCompat leaves standard villager dialogue and content untouched, and MobCompat's own features continue working independently if Conversations is absent.
- **Species & role voice layer**: Shapes speech mannerisms (`MobCompatMannerisms`), chat-mode voice remapping (`MobCompatVoice`), greetings/reply cadence/disposition scaling (`MobCompatTendencies`), root dialogue greetings (`MobCompatRootDialogue`), role badges (`MobCompatClientRoleBridge`), unified head-centered portraits (`SpeakerPortraitRenderer` via `MobCompatClientBridge.portraitTargetOf`), and the dedicated `conversations.cat.mobcompat` category with **14** MobCompat topics (**12** species/role topics: `illager_ways`, `witch_craft`, `ribbit_ways`, `dwarf_ways`, `goblin_ways`, `kobold_ways`, `sea_dweller_ways`, `wanderer_ways`, `arcane_ways`, `service_ways`, `fantasy_factions_ways`, `millager_watch`; plus **2** surrender/redemption topics: `surrender_parley`, `redeemed_life`) and `09_mobcompat_species.json`. In `2.0.4`, coverage expands to **14 species families** and **19 sub-roles** including **Fantasy Knights & Factions** (`villagerpatrols`) and **Millager** (`millager`), explicit non-NPC exclusions (`excludedActorTypes`), and `RELEASED` resident handling; see [MobCompat 0.4.3 Coverage](MOBCOMPAT-0.4.3-COVERAGE.md).
- **Hostile exclusion & calmly surrendered parley**: Active hostile persons (`mcamobcompat_hostile`) are excluded from ordinary villager chatter, group scenes, rumours, bubbles, and emote replies; with MobCompat `0.4.1+`, calmly surrendered characters can open MCA parley (`surrender_parley`) and atomic in-dialogue redemption (`offer_redemption` -> `conversations_mobcompat_redeem`).
- **Surrender & Redemption social continuity**: Listens for surrender, truce-betrayal, and redemption events to deliver contextual speech (`MobCompatSurrenderStance`, `MobCompatSurrenderDirector`), open `redeemed_life` & `10_mobcompat_surrender_redemption.json` follow-ups, store lasting MCA/`SocialMemory` encounters, adjust relationships/dispositions/emotions, emit village gossip (`outlaw_surrendered`, `outlaw_redeemed`, `surrender_betrayed`), and trigger nearby villager witness barks & opinions.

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
- **MCA: Kingdoms `0.6.0+` / `0.6.2+` Conversational Governance (`2.1.0+`, protocol `11`–`13`)**: Reflection-only binding via `KingdomAudienceBridge` to `dev.otectus.mcakingdoms.api.conversation.KingdomAudienceApi` (`contractVersion == 1`). Contributes conditional **Local Affairs**, **Politics**, **Diplomacy**, **Treasury**, **Justice**, **Defence**, **Espionage**, and **Work** tabs in `CINEMATIC` mode, a scrollable compact **Kingdom Affairs** overlay in `RESPONSIVE`/`MINIMAL`/`MCA_ORIGINAL` modes, overhead governance attention signals, private addressed EN/PT chat routing (requiring explicit option numbers `1`–`99` to commit), and reflective specialist handoffs to Kingdoms' Task Hub / War Room with `ClientChoiceMessages.registerChildScreen` return. Automatically respects Kingdoms Standalone, disabled Living Realms, and server `[conversation] access` (`FULL` / `READ_ONLY` / `OFF`), and leaves ordinary dialogue completely untouched when Kingdoms is absent.
- **Future Companion Contracts (`CONTRACT_ONLY` until installed)**: `mca_activities`, `mca_commerce`, `mca_guilds`, `mca_traditions`, `runic_chronicles`, and `runecraft_core` report `CONTRACT_ONLY` via `/conversations social20 integrations` until an external provider registers cleanly on `SocialExtensionRegistry.instance()`. See [Public API & Events](PUBLIC_API.md) and [Save Migration (2.0.0)](SAVE_MIGRATION.md) for companion integration contracts and upgrade steps.
