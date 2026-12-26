# Configuration

## Upgrading to 2.1.4

Update the server and clients together. Existing TOML files need no edits. Protocol 13 keeps the same packet layout. Activity buttons carry the displayed session UUID and progress step. The choice argument uses `<step>:<choice>` and Stop uses `<step>`. The server rejects old unscoped controls. Open the current activity to get fresh buttons.

MCA: Conversations uses Forge (`ForgeConfigSpec` on **Forge `1.20.1`**) and NeoForge (`ModConfigSpec` on **NeoForge `1.21.1`**) TOML configuration specs with identical filenames, sections, keys, defaults, and value ranges on both loaders (**release `2.1.3`**, Protocol **`13`**).

## Config files and scopes

| File | Location | Scope & Sync | Applies When |
|---|---|---|---|
| **Common** | `config/mcaconversations-common.toml` | Per installation; **not** synced over the network | Feature switches, integrations (`[townstead]`, `[capitals]`, `[mobcompat]`, `[heartstead]`, `[romantic_expansion]`, `[social_expansion]`, `[vampirism]`, `[werewolves]`), gossip timings, expression/attention server policies, debug flags |
| **Server** | `<world>/serverconfig/mcaconversations-server.toml` | Per world; **synced automatically to every client** on connect | Gameplay balance: chat radii, heart economy caps, distance limits & holds, social band thresholds, disposition multipliers, villager initiative limits, exhausted topic hiding, history caps, and `[social20]` budgets |
| **Client** | `config/mcaconversations-client.toml` | Per player; client only | Card style, Townstead dialogue menu host, motion, shortcuts, UI sounds, portrait, line reveal, history drawer size, TTS speech, gesture amplitude, overhead bubbles, `[camera]`, `[emotions]`, `[kingdoms]`, `[heartstead]`, `[romantic_expansion]`, `[social_expansion]`, `[accessibility]`, and `[journal]` |

> [!TIP]
> **Modpacks and dedicated servers:** To give every newly created world the same server settings automatically, place your preconfigured `mcaconversations-server.toml` inside your instance's `defaultconfigs/` folder. Most runtime toggles take effect immediately for the next interaction or sweep; options that gate datapack/content loading (`enableTopics`, `dynamic`, etc.) are safest to adjust before server start or followed by `/reload`.

---

## Common config (`mcaconversations-common.toml`)

### `[features]`

| Key | Default | Values / Range | Effect |
|---|---|---|---|
| `hubEntryMode` | `ADDITIVE` | `ADDITIVE`, `REPLACE`, `HIDDEN` | `ADDITIVE`: keeps MCA's **Chat** button and adds **Let's have a proper chat**. `REPLACE`: redirects MCA's **Chat** button to the hub and hides the extra button. `HIDDEN`: hides the hub button while keeping Chat Mode, gossip, and histories active |
| `keepDialogueGuiOpen` | `true` | `true` / `false` | Keeps the Conversations GUI open after clicking native MCA dialogue buttons (`Chat`, `Rumors`, `Tell joke`, `Hug`, etc.) and in-GUI actions, showing villager replies inside the GUI instead of closing out to chat. `Trade`, `Inventory`, `Pick up`, *(2.0.3)* `Go home`, and `Other` (`mcamobcompat_other`) always leave the GUI |
| `enableTopics` | `true` | `true` / `false` | Master toggle for converted branching topics; `false` forces legacy one-line fallback results |
| `enableStates` | `true` | `true` / `false` | Enables short-lived mood flags (`grateful`, `grieving`, `elated`, `annoyed`, `smitten`, `proud`) |
| `enableTemplates` | `true` | `true` / `false` | Enables dynamic template substitutions (gift item names, villager/spouse/village names); `false` uses neutral fallbacks |
| `enableGossip` | `true` | `true` / `false` | Enables village gossip detection and telling; `false` makes `news` report a quiet week |
| `enableQuests` | `true` | `true` / `false` | Enables **MCA: Quests** integration when installed |
| `enableCrime` | `true` | `true` / `false` | Enables **MCA: Crime** integration when installed *(1.8.0+)* |
| `enableBranching` | `true` | `true` / `false` | Enables multi-turn branching exchanges; `false` collapses topics back to single-line legacy payouts |

### `[gift]`

| Key | Default | Range | Effect |
|---|---|---|---|
| `giftMemoryPerPlayerCap` | `16` | `1`–`256` | Number of recent accepted gifts remembered per player (oldest dropped first) |
| `gratitudeWindowTicks` | `24000` | `1200`–`168000` | Duration (game ticks) a villager stays `grateful` after an accepted gift (`24000` = 1 MC day) |

### `[states]`

| Key | Default | Range | Effect |
|---|---|---|---|
| `stateGriefWindowTicks` | `48000` | `1200`–`168000` | How long village residents stay `grieving` after a resident death |
| `stateElatedWindowTicks` | `24000` | `1200`–`168000` | How long residents stay `elated` after a birth or marriage |
| `stateAnnoyedWindowTicks` | `12000` | `1200`–`168000` | How long a villager stays `annoyed` at a player who struck or insulted them |
| `stateSmittenWindowTicks` | `24000` | `1200`–`168000` | How long a villager stays `smitten` after a gift given at high affection |
| `stateProudWindowTicks` | `24000` | `1200`–`168000` | How long a villager stays `proud` after you complete a quest for them |
| `stateSmittenMinHearts` | `100` | `1`–`1000` | Minimum hearts at gift time required for a gift to also set `smitten` |

### `[world]`

| Key | Default | Range | Effect |
|---|---|---|---|
| `enableWeatherLines` | `true` | `true` / `false` | Enables `conversations_weather` and `weather` template values (`world` feature flag) |
| `enableSeasonLines` | `true` | `true` / `false` | Enables `conversations_season` and `season` template values (`seasons` feature flag) |
| `enableHolidayLines` | `true` | `true` / `false` | Enables `conversations_holiday` and `holiday` template values (`holidays` feature flag) |
| `seasonYearLengthDays` | `96` | `4`–`4096` | Full year length in MC days (split into 4 quarters starting with spring on day `0`); `96` matches Serene Seasons' default 24-day seasons |

### `[gossip]`

| Key | Default | Range | Effect |
|---|---|---|---|
| `gossipScanIntervalTicks` | `600` | `100`–`24000` | Maintenance period (ticks) across which gossip scans, rumour hops, store prunes, and court polls are staggered |
| `gossipRetentionDays` | `7` | `1`–`64` | MC days a gossip event remains tellable before expiring |
| `maxEventsPerVillage` | `32` | `4`–`256` | Maximum stored gossip events per village |
| `detectMarriage` | `true` | `true` / `false` | Detect resident marriages |
| `detectDivorce` | `true` | `true` / `false` | Detect resident divorces |
| `detectDeath` | `true` | `true` / `false` | Detect resident deaths |
| `detectBirth` | `true` | `true` / `false` | Detect resident births |
| `detectArrival` | `true` | `true` / `false` | Detect villagers moving into a village via residency-set diffing |
| `detectDeparture` | `true` | `true` / `false` | Detect villagers moving away permanently (excluding deaths) |

### `[rpg]` & `[conversation]`

| Section & Key | Default | Values | Effect |
|---|---|---|---|
| `[rpg] enableDispositions` | `true` | `true` / `false` | Master toggle for the 6-axis disposition vector; `false` uses baselines and a hearts-only check formula |
| `[rpg] enableChecks` | `true` | `true` / `false` | Master toggle for dialogue checks; `false` triggers each stance's plain fallback result |
| `[rpg] enableCheckTiers` | `true` | `true` / `false` | `true`: 4 tiers (`crit`/`success`/`partial`/`rebuff`). `false`: binary (`crit`→`success`, `partial`→`rebuff`) |
| `[rpg] debugRpg` | `false` | `true` / `false` | Logs disposition reads/writes, check inputs, tier selection, and seeds |
| `[conversation] debugBranching` | `false` | `true` / `false` | Logs topic/node transitions, decision IDs, budgets, and arc/milestone moves |

### `[chat]`

| Key | Default | Range / Values | Effect |
|---|---|---|---|
| `enableChatMode` | `true` | `true` / `false` | Master toggle for Chat Mode |
| `chatModeDefaultOn` | `true` | `true` / `false` | Whether players start opted in before running `/conversations chat on` |
| `chatModeLookConeDegrees` | `25.0` | `0.0`–`90.0` | Half-angle of the look-at targeting cone (`0` disables look targeting) |
| `chatModeMaxResponders` | `2` | `1`–`5` | Maximum villagers answering a single unaddressed ambient message |
| `chatModeMinScore` | `0.55` | `0.0`–`1.0` | Minimum intent confidence score for addressed messages |
| `chatModeAmbientMinScore` | `0.75` | `0.0`–`1.0` | Stricter intent confidence score for unaddressed ambient messages |
| `chatModeReplyDelayTicks` | `15` | `0`–`100` | Base delay (ticks) before a villager's chat reply appears |
| `chatModeCooldownTicks` | `40` | `0`–`1200` | Minimum ticks per player between processed chat messages |
| `chatModePublicReplies` | `true` | `true` / `false` | `true`: nearby players within addressed radius see ordinary replies. `false`: whisper-only |
| `chatModeShowHeartChanges` | `true` | `true` / `false` | Appends a subtle heart-change indicator to chat replies for the speaking player |
| `chatModeMessageFormat` | `"%1$s: %2$s"` | String | Formatting template (`%1$s` = villager name, `%2$s` = line) |
| `chatModeMuteTicks` | `6000` | `200`–`72000` | Duration (ticks) of a `"stop talking"` mute per villager–player pair |
| `chatModeInsultDetection` | `true` | `true` / `false` | Maps obvious insults to an in-character rebuke and `annoyed` state |
| `chatModeLocalChat` | `false` | `true` / `false` | **Experimental:** restricts opted-in players' chat to `chatModeAddressedRadius` as unsigned local text |
| `chatModeGreetOnApproach` | `true` | `true` / `false` | Allows passing approach greetings for opted-in players |
| `chatModeTypingAttention` | `true` | `true` / `false` | Nearby villagers pause and face players whose chat input box is open |

### `[townstead]` *(1.8.0+; API v1 toggles 1.8.2+)*

| Key | Default | Values / Range | Effect |
|---|---|---|---|
| `enabled` | `true` | `true` / `false` | Master toggle for **Townstead** integration |
| `contentEnabled` | `true` | `true` / `false` | Enables the *Life here* category (8 topics) and `townstead.*` context fields |
| `contextConditionsEnabled` | `true` | `true` / `false` | Enables `conversations_townstead*` conditions |
| `contextCheckFitEnabled` | `true` | `true` / `false` | Enables `townstead_fit` modifiers on dialogue checks |
| `reactionsEnabled` | `true` | `true` / `false` | Fires Townstead reactions on `conversations_townstead_react` (and derived outcomes under `TOWNSTEAD_LEGACY`) |
| `emotionEffectsEnabled` | `true` | `true` / `false` | Supplies Conversations emotion tags inside Townstead's RPG typewriter |
| `scheduleRespectEnabled` | `true` | `true` / `false` | Respects Townstead shifts for greetings, ambient chat, and holds |
| `typedChatDialogueTrackingEnabled` | `true` | `true` / `false` | Notifies Townstead when typed-chat conversations open/close |
| `giftNeedObservationEnabled` | `true` | `true` / `false` | Re-reads Townstead needs 1 tick after a gift before claiming relief |
| `gossipEnabled` | `true` | `true` / `false` | Emits gossip for Townstead crises, collapses, recoveries, promotions, skills, life stages, birthdays, buildings, and spirit shifts |
| `customPersonalityProfilesEnabled` | `true` | `true` / `false` | Resolves Townstead custom personalities before falling back to their MCA base |
| `workTopicsEnabled` | `true` | `true` / `false` | *(Townstead 0.8.0+)* Discusses worksite production orders and paused states |
| `hangoutContextEnabled` | `true` | `true` / `false` | *(Townstead 0.8.0+)* Lets hangout status/venue shape dialogue |
| `cultureTopicsEnabled` | `true` | `true` / `false` | *(Townstead 0.8.0+)* Connects settlement cultures to `village_culture` |
| `thermalDialogueEnabled` | `true` | `true` / `false` | *(Townstead 0.8.0+)* Cold and heat check-ins from Townstead body-temperature bands |
| `chronicleImportsEnabled` | `true` | `true` / `false` | *(Townstead 0.8.0+)* Colors lines with stories a villager knows from Chronicles |
| `chroniclePublicationsEnabled` | `true` | `true` / `false` | *(Townstead 0.8.0+)* Publishes kept promises and reconciliations to Chronicles |
| `calendarSource` | `AUTO` | `AUTO`, `TOWNSTEAD`, `SERENE_SEASONS`, `BUILTIN` | Selects a single season/calendar source |
| `useLegacyHolidayFallbackWithTownstead` | `false` | `true` / `false` | Falls back to Conversations' fixed holiday cycle when Townstead has no matching `townstead_holidays` entry |
| `maxCheckFit` | `8` | `0`–`14` | Clamp on `townstead_fit` check bonus/penalty |
| `contextCacheTicks` | `20` | `1`–`100` | Reuse cache lifetime for chat scans (dialogue evaluation always caches 1 tick) |
| `needCrisisCooldownDays` | `2` | `0`–`60` | Days before the same villager can generate another need-crisis gossip item |
| `buildingRemovalConfirmScans` | `2` | `1`–`10` | Consecutive scans agreeing a building vanished before emitting removal gossip |
| `debug` | `false` | `true` / `false` | Verbose logging for Townstead binding, reactions, gifts, and Chronicles |

### `[capitals]` *(1.6.0+)*

| Key | Default | Range / Values | Effect |
|---|---|---|---|
| `enabled` | `true` | `true` / `false` | Master toggle for **MCA Capitals** integration |
| `topicsEnabled` | `true` | `true` / `false` | Enables `crown`, `court`, `house`, and `realm` topics |
| `newsEnabled` | `true` | `true` / `false` | Converts capital chronicle entries and court changes into gossip |
| `newsPollSeconds` | `30` | `5`–`600` | Seconds between capital chronicle polls |
| `newsMaxPerPoll` | `3` | `1`–`20` | Maximum chronicle entries converted into gossip per poll |
| `diplomacyTalkEnabled` | `true` | `true` / `false` | Enables war, truce, and alliance context fields/talk |
| `roleRemarkEnabled` | `true` | `true` / `false` | Lets villagers whose court title changed remark on it once |
| `roleRemarkDays` | `7` | `1`–`60` | Days a title change counts as fresh |
| `contextCacheTicks` | `200` | `0`–`6000` | Ticks to cache villager-to-capital lookups |
| `debug` | `false` | `true` / `false` | Verbose logging for Capitals lookups |

### `[mobcompat]` *(Mob Compatibility integration)*

| Key | Default | Values | Effect |
|---|---|---|---|
| `enabled` | `true` | `true` / `false` | Master toggle for **MCA: Mob Compatibility** integration |
| `speciesVoices` | `true` | `true` / `false` | Remaps chat-mode speech to species/role dialogue pools |
| `speciesMannerisms` | `true` | `true` / `false` | Wraps selected lines in register-aware species mannerisms |
| `speciesTopics` | `true` | `true` / `false` | Enables `conversations.cat.mobcompat` and species/role topics |
| `speciesBehavior` | `true` | `true` / `false` | Applies species cadence, latency, disposition, and gesture tendencies |
| `rootGreetings` | `true` | `true` / `false` | Enables species-, role-, surrender-, and redemption-aware root dialogue greetings |
| `surrenderDialogue` | `true` | `true` / `false` | Enables MobCompat `0.4.1+` surrender/betrayal/redemption speech, `surrender_parley`, `redeemed_life`, and in-dialogue redemption |
| `surrenderGossip` | `true` | `true` / `false` | Seeds surrender/betrayed/redeemed gossip and triggers witness barks/opinions |
| `surrenderMemories` | `true` | `true` / `false` | Records lasting MCA memories, `SocialMemory` turning points, relationship/disposition shifts, and emotion causes |
| `fantasyFactionsTopics` | `true` | `true` / `false` | *(2.0.4+)* Enables the `fantasy_factions_ways` topic for Fantasy Knights & Factions actors (`villagerpatrols`) |
| `millagerTopics` | `true` | `true` / `false` | *(2.0.4+)* Enables the `millager_watch` topic for Millager actors (`millager`) |
| `fantasyFactionsVoices` | `true` | `true` / `false` | *(2.0.4+)* Remaps chat-mode speech and mannerisms for Fantasy Knights & Factions actors |
| `millagerVoices` | `true` | `true` / `false` | *(2.0.4+)* Remaps chat-mode speech and mannerisms for Millager actors |
| `excludedActorTypes` | `[]` | list of entity IDs | *(2.0.4+)* Additional entity type IDs (`namespace:path`) excluded from MobCompat socialization alongside built-in non-NPC exclusions |

### `[heartstead]` *(2.0.3, optional Heartstead / `pueblovivo` integration)*

See [Heartstead Integration Reference](HEARTSTEAD_INTEGRATION.md) for the complete 22-key Common `[heartstead]` table (`enabled`, `needsSync`, `moodWriteback`, `personalityFacets`, `relationshipSync`, `memoryIngest`, `scheduleAwareness`, `activitiesAndInvitations`, `npcGroupCoordination`, `businessesEnabled`, `petsZooEnabled`, `settlementsEnabled`, `questsEnabled`, `rpgEnabled`, `chatDeduplication`, `giftDeduplication`, `townsteadPolicy = "AUTO"`, `sweepBatchSize = 16`, `actionCooldownTicks = 2400`, `moodletCooldownTicks = 2400`, `autonomousFrequencyScale = 1.0`, `debugLogging = false`).

### `[vampirism]` and `[werewolves]` *(2.0.3+, optional Vampirism / Werewolves integrations)*

Both sections live in `config/mcaconversations-common.toml` (`McaConversationsConfig`), default to harmless no-ops when the corresponding mod is absent, and expose the same four keys:

| Key | Default | Values | Effect |
|---|---|---|---|
| `enabled` | `true` | `true` / `false` | Master toggle for Vampirism (`[vampirism]`) or Werewolves (`[werewolves]`) reflective binding |
| `topicsEnabled` | `true` | `true` / `false` | Enables branching topics (`vampirism_night_routine`, `vampirism_hunter_watch`, `vampirism_village_shadow`; `werewolves_after_the_change`) and supernatural scene context |
| `nativeNpcDialogueEnabled` | `true` | `true` / `false` | Enables scoped server-authoritative dialogue (`NativeNpcDialogueService`) for eligible native Hunters, non-hostile Vampires, and human-form Werewolves while keeping native trainer/task/basic menus and hostile exclusions intact |
| `debugLogging` | `false` | `true` / `false` | Logs reflective binding, identity resolution, and session invalidation details |

### `[romantic_expansion]` and `[social_expansion]` *(2.0.3+, optional)*

Both Common sections live in `config/mcaconversations-common.toml` (`McaConversationsConfig`) and disable cleanly without altering either expansion's native gameplay. See [Romantic Expansion Integration](ROMANTIC_EXPANSION_INTEGRATION.md) and [Social Expansion Integration](SOCIAL_EXPANSION_INTEGRATION.md).

| Section & Key | Default | Values / Range | Effect |
|---|---|---|---|
| `[romantic_expansion] enabled` | `true` | `true` / `false` | Master toggle for MCA: Romantic Expansion reflective integration |
| `[romantic_expansion] dialogueTopics` | `true` | `true` / `false` | Enables engagement, wedding, umbrella, family, and separation villager topics |
| `[romantic_expansion] confidantMemory` | `true` | `true` / `false` | Enables private per-confidant disclosures, follow-ups, and rainy-day umbrella recalls |
| `[romantic_expansion] quietDuringPairedActivity` | `true` | `true` / `false` | Suppresses NPC initiatives during shared umbrella or carry interactions |
| `[romantic_expansion] debugLogging` | `false` | `true` / `false` | Logs binding/reconciliation events without private payloads |
| `[social_expansion] enabled` | `true` | `true` / `false` | Master toggle for MCA Social Expansion reflective integration |
| `[social_expansion] dialogueContinuity` | `true` | `true` / `false` | Surfaces finished exchanges, reunions, check-ins, and discovered favorites in dialogue |
| `[social_expansion] conflictIntegration` | `true` | `true` / `false` | Delegates in-person apology/reconcile dialogue steps to `SocialActionService` once |
| `[social_expansion] contextualContactRoute` | `true` | `true` / `false` | Permits one validated contextual shortcut when holding a social device |
| `[social_expansion] syncIntervalTicks` | `40` | `20`–`200` | Server ticks between bounded online-player snapshot sweeps |
| `[social_expansion] debugLogging` | `false` | `true` / `false` | Logs binding, exchange ingest, and forgotten-contact purge diagnostics |

### `[dynamic]`, `[history]`, `[group]`, and `[debug]` *(1.4.0+)*

| Section & Key | Default | Values / Range | Effect |
|---|---|---|---|
| `[dynamic] enabled` | `true` | `true` / `false` | Master switch for Living Histories; `false` uses static routes only |
| `[dynamic] identityEnabled` | `true` | `true` / `false` | Generates deterministic per-villager identity anchors |
| `[dynamic] episodesEnabled` | `true` | `true` / `false` | Enables stateful episodes and trackable promises |
| `[dynamic] socialOpinionsEnabled` | `true` | `true` / `false` | Enables caused neighbor opinions and observed social roles |
| `[dynamic] villageCultureEnabled` | `true` | `true` / `false` | Enables 6 seeded village-culture tokens per village |
| `[dynamic] firstLoadGracefulFallback` | `true` | `true` / `false` | *(2.0.0+)* When an external datapack fails validation on initial server startup (before any valid bundle committed), quarantines only the offending external pack(s) and boots with bundled and valid packs instead of disabling all dialogue until `/reload` |
| `[dynamic] debugDirector` | `false` | `true` / `false` | Logs scene scoring, winners, and drop reasons |
| `[history] enabled` | `true` | `true` / `false` | Persists `data/mcaconversations_history.dat` |
| `[group] enabled` | `false` | `true` / `false` | Allows up to `maxSpeakers` nearby villagers to interject in Chat Mode |
| `[group] maxSpeakers` | `3` | `2`–`3` | Maximum speakers in a group exchange |
| `[debug] debugLogging` | `false` | `true` / `false` | Verbose logging for gifts, gossip, and conditions |

### `[expressions]` and `[attention]` *(1.8.3+, Forge/NeoForge)*

| Section & Key | Default | Values / Range | Effect |
|---|---|---|---|
| `[expressions] enabled` | `true` | `true` / `false` | Master toggle for native villager gestures |
| `[expressions] backend` | `NATIVE` | `NATIVE`, `TOWNSTEAD_LEGACY`, `NONE` | `NATIVE`: bundled `anim-core` gestures (Townstead poses keep priority). `TOWNSTEAD_LEGACY`: pre-1.8.3 public Townstead reactions only. `NONE`: off |
| `[expressions] outcomeExpressions` | `FOLLOW_LEGACY_SWITCH` | `FOLLOW_LEGACY_SWITCH`, `ON`, `OFF` | Controls reply, greeting, and farewell gestures (`FOLLOW_LEGACY_SWITCH` reads `[townstead] reactionsEnabled`) |
| `[expressions] intensity` | `RESTRAINED` | `RESTRAINED`, `EXPRESSIVE` | `EXPRESSIVE` unlocks larger gesture variants for warm, outgoing personalities |
| `[expressions] ambientExpressions` | `true` | `true` / `false` | Allows greetings, farewells, gift gratitude, and invitations to gesture |
| `[expressions] directedCooldownTicks` | `40` | `0`–`1200` | Minimum ticks between two reply gestures from one villager |
| `[expressions] ambientCooldownTicks` | `120` | `0`–`6000` | Minimum ticks between two ambient gestures from one villager |
| `[expressions] invitationCooldownTicks` | `600` | `200`–`24000` | Minimum ticks between two attention-invitation gestures toward the same player |
| `[expressions] ambientBudgetPerMinute` | `6` | `0`–`60` | Maximum ambient gestures shown to one player per `1200` ticks across all villagers |
| `[expressions] playerEmoteResponses` | `false` | `true` / `false` | Lets idle acquaintances/friends answer a player's server Emotecraft emote |
| `[expressions] playerEmoteRadius` | `8` | `2`–`16` | Radius (blocks) within which a villager may answer an Emotecraft emote |
| `[expressions] playerEmoteCooldownTicks` | `100` | `20`–`1200` | Minimum ticks between player emotes considered by villagers |
| `[expressions] debug` | `false` | `true` / `false` | Logs each started gesture |
| `[attention] enabled` | `true` | `true` / `false` | Master toggle for server-evaluated overhead attention signals |
| `[attention] interestDistance` | `16` | `4`–`48` | Radius (blocks) around each player evaluated for attention bubbles |
| `[attention] snoozeTicks` | `6000` | `200`–`72000` | Default duration of *Remind me later* (`6000` = 5 minutes) |
| `[attention] unresolvedReminders` | `false` | `true` / `false` | Keeps a quiet non-new bubble after a matter is heard while still unresolved |
| `[attention] invitations` | `true` | `true` / `false` | Allows a brief "over here" gesture when a player looks near a villager with a new signal |
| `[attention] debug` | `false` | `true` / `false` | Logs attention candidate decisions |

---

## Server config (`<world>/serverconfig/mcaconversations-server.toml`)

Synced to every client on connect.

### `[chat]`

| Key | Default | Range | Effect |
|---|---|---|---|
| `chatModeRadius` | `12.0` | `1.0`–`64.0` | Ambient hearing radius (blocks) for unaddressed chat |
| `chatModeAddressedRadius` | `24.0` | `1.0`–`96.0` | Hearing radius (blocks) when named or sticky |
| `chatModeStickinessTicks` | `600` | `0`–`72000` | How long the last conversation partner stays sticky (`0` disables) |
| `chatModeGreetChance` | `0.35` | `0.0`–`1.0` | Daily base chance for approach greetings (scaled by personality & relationship band) |
| `chatModeAttentionTicks` | `600` | `0`–`72000` | How long a chat partner stands facing you after the last line (`0` disables) |

### `[conversation]`

| Key | Default | Values / Range | Effect |
|---|---|---|---|
| `conversationHeartMultiplier` | `1.0` | `0.0`–`4.0` | Global scale on conversation heart deltas (`0.0` makes dialogue heart-neutral) |
| `conversationDailyPositiveCap` | `8` | `0`–`100` | Daily positive heart cap per villager–player pair |
| `conversationDailyNegativeCap` | `10` | `0`–`100` | Daily negative heart loss cap per villager–player pair |
| `strongerNegativeOutcomes` | `false` | `true` / `false` | Doubles authored negative deltas before caps |
| `conversationSessionTimeoutTicks` | `1200` | `200`–`24000` | Inactivity timeout (ticks) before a session and its per-conversation budget reset |
| `continueDistance` | `16.0` | `1.0`–`64.0` | Distance (blocks) within which an already-open GUI dialogue continues |
| `immediateCloseDistance` | `24.0` | `1.0`–`128.0` | Distance (blocks) past which the dialogue closes immediately with no grace |
| `distanceGraceTicks` | `20` | `0`–`1200` | Grace ticks allowed between `continueDistance` and `immediateCloseDistance` |
| `guiLeaseTicks` | `100` | `0`–`24000` | Lease timeout (ticks) if a client GUI vanishes without closing (`0` disables) |
| `holdVillagerDuringInteraction` | `true` | `true` / `false` | Holds the villager still and facing you during an open GUI dialogue |
| `attackReopenDelayTicks` | `100` | `0`–`24000` | Ticks after an attack before that villager will talk again |
| `attackedBehavior` | `NATIVE_COMBAT` | `NATIVE_COMBAT`, `RETREAT` | `NATIVE_COMBAT` lets guards fight back; `RETREAT` breaks away regardless of profession |
| `interruptOnImmediateDanger` | `true` | `true` / `false` | Ends dialogue immediately when the villager faces danger |

### `[social]` *(1.8.0+)*

| Key | Default | Range | Effect |
|---|---|---|---|
| `relationshipAwareDialogue` | `true` | `true` / `false` | Requires familiarity and contact days alongside hearts for bands |
| `legacyRelationshipMigration` | `true` | `true` / `false` | Preserves existing positive-heart/family friendships once on pre-1.8.0 or older MCA worlds |
| `acquaintanceFamiliarity` | `8` | `0`–`100` | Familiarity needed for `acquaintance` |
| `acquaintanceDays` | `2` | `1`–`365` | Separate contact days needed for `acquaintance` |
| `friendHearts` | `60` | `1`–`100` | Hearts needed for `friend` |
| `friendFamiliarity` | `20` | `0`–`100` | Familiarity needed for `friend` |
| `friendDays` | `4` | `1`–`365` | Separate contact days needed for `friend` |
| `confidantHearts` | `80` | `1`–`100` | Hearts needed for `confidant` |
| `confidantFamiliarity` | `40` | `0`–`100` | Familiarity needed for `confidant` |
| `confidantDays` | `8` | `1`–`365` | Separate contact days needed for `confidant` |
| `confidantTrustMargin` | `10` | `0`–`100` | Trust above resting baseline required for `confidant` |
| `ambientPlayerCooldownTicks` | `200` | `0`–`24000` | Shared per-recipient cooldown (ticks; `200` = 10s) enforced across ordinary passing greetings and unsolicited social initiatives in the world (`chatModeGreetChance` rolls once per game day per villager) |

### `[rpg]`, `[dynamic]`, `[topics]`, and `[history]`

| Section & Key | Default | Range / Values | Effect |
|---|---|---|---|
| `[rpg] dispositionGainMultiplier` | `1.0` | `0.0`–`4.0` | Scale on disposition gains/losses (`0` freezes the vector) |
| `[rpg] dispositionDecayMultiplier` | `1.0` | `0.0`–`4.0` | Scale on drift toward personality baseline (`0` disables decay) |
| `[rpg] dispositionDailyAxisCap` | `8` | `1`–`50` | Daily movement cap per axis per villager–player pair |
| `[rpg] dispositionStaleDays` | `0` | `0`–`365` | Prune records untouched for this many days (`0` prunes on villager death only) |
| `[dynamic] maxInitiativesPerVillagerPlayerDay` | `1` | `0`–`8` | Unprompted initiatives per villager–player pair per day (`0` disables; since `2.0.4`, `STATE_CHANGE` notices count against this cap and are persisted in `StateChangeNoticeLedger`; only `ACUTE` escapes the daily cap) |
| `[dynamic] initiativeCooldownTicks` | `300` | `20`–`24000` | Real-time floor (ticks) between unprompted initiatives |
| `[dynamic] dynamicTopicSlots` | `3` | `0`–`3` | Number of contextual entries shown above the fixed hub categories |
| `[topics] hideExhaustedTopics` | `true` | `true` / `false` | Hides non-repeatable catalog topics once discussed to completion |
| `[history] episodeRetentionDays` | `32` | `1`–`365` | Days resolved episodes remain callable before compression |
| `[history] activeEpisodeCap` | `6` | `1`–`32` | Maximum simultaneous active/blocked episodes per villager |
| `[history] resolvedEpisodeCap` | `24` | `1`–`128` | Maximum resolved episodes kept per villager |
| `[history] openThreadCapPerPair` | `8` | `1`–`32` | Maximum open threads kept per villager–player pair |
| `[history] commitmentCapPerPair` | `8` | `1`–`32` | Maximum tracked promises kept per villager–player pair |
| `[history] playerClaimCapPerPair` | `16` | `1`–`64` | Maximum player self-claims remembered per villager–player pair |
| `[history] socialEdgeCapPerVillager` | `16` | `1`–`64` | Maximum caused neighbor opinions (and observed roles) per villager |
| `[history] topicRecencyCapPerPair` | `32` | `4`–`128` | Stored entries per repetition-suppression level |

### `[social20]` *(2.0.0+, Forge 1.20.1 & NeoForge 1.21.1)*

| Key | Default | Values / Range | Effect |
|---|---|---|---|
| `enableSocialJournal` | `true` | `true` / `false` | *(2.1.2+)* Server-authoritative switch enabling the Social Journal, `/conversations journal`, and journal sync |
| `enableSocialInitiative` | `true` | `true` / `false` | Allows NPCs to gently initiate greetings, news, and invitations when calm and the player is available |
| `invitationFrequencyMultiplier` | `1.0` | `0.0`–`4.0` | Scale on NPC-issued social invitations (`0.0` silences unsolicited invitations) |
| `emotionDecayMultiplier` | `1.0` | `0.1`–`4.0` | Scale on emotional state half-life decay rates toward mundane contentment |
| `memoryRetentionMultiplier` | `1.0` | `0.25`–`4.0` | Scale on personal memory retention duration before decay/consolidation |
| `enableNpcToNpcRelationships` | `true` | `true` / `false` | Allows staggered autonomous NPC-to-NPC social development (`NpcSocialPulse`) |
| `relationshipProgressionMultiplier` | `1.0` | `0.0`–`4.0` | Scale on multidimensional relationship growth |
| `enableSharedActivities` | `true` | `true` / `false` | Allows shared activities and structured social games (`chess`, `dice`) |
| `enableRumorPropagation` | `true` | `true` / `false` | Allows settlement-contained propagation of public news and rumors |
| `correspondenceDailyCap` | `2` | `0`–`16` | Maximum letters delivered per player per Minecraft day |
| `enableGroupConversations` | `true` | `true` / `false` | Allows bounded multi-participant conversations (`<=4` NPCs, `<=4` players) |
| `enableOffscreenSocialDevelopment` | `true` | `true` / `false` | Allows lightweight offscreen correspondence and abstract progression without loading chunks |
| `socialEventBudgetPerTick` | `32` | `4`–`256` | Maximum queued `SocialEventBus` events drained per server tick |
| `pauseSocialClocksWhenServerEmpty` | `true` | `true` / `false` | Pauses ambient/offscreen social clock advancement when zero players are online so idle servers never accumulate backlogs |
| `allowBackgroundCivicAdvancement` | `false` | `true` / `false` | Allows bounded civic clock progression even while the server has zero online players |
| `personalGraceDays` | `3` | `1`–`30` | Active player days of personal grace before missed social commitments trigger gentle follow-up reminders |
| `backpressureDeferThresholdMicros` | `2500` | `200`–`50000` | Microseconds per `SOCIAL_SYSTEMS` pass above which non-urgent ambient rumor sweeps are deferred |
| `backpressureShedThresholdMicros` | `5000` | `500`–`100000` | Microseconds per `SOCIAL_SYSTEMS` pass above which decorative NPC social pulses are shed while preserving interactive actions and transfers |

---

## Client config (`mcaconversations-client.toml`)

![Client presentation settings dialog switching between Classic and Cinematic conversation hubs](/screenshots/docs/mca-conversations/conversation-presentation-settings.webp "Toggle Cinematic framing, HUD layout styles, and voice subtitle preferences in client settings.")

### `[display]`

| Key | Default | Values / Range | Effect |
|---|---|---|---|
| `numberedResponses` | `true` | `true` / `false` | Legacy switch: when `false`, the effective dialogue style is always `MCA_ORIGINAL` regardless of `dialogueMenuStyle` (keeps 1.5.1 behavior for players who opted out of custom cards) |
| `dialogueMenuStyle` | `CINEMATIC` | `CINEMATIC`, `RESPONSIVE`, `MINIMAL`, `MCA_ORIGINAL` | Dialogue card appearance (`CINEMATIC` default since `2.0.0` with smooth over-the-shoulder speaker framing; `MINIMAL` flat card; `RESPONSIVE` full card with portrait; `MCA_ORIGINAL` native MCA screen). Configurable in `P` Presentation settings, `/conversations client settings`, Mod Config, or `mcaconversations-client.toml` |
| `numericResponseShortcuts` | `true` | `true` / `false` | Enables `1`–`9` selection inside dialogue screens (and Townstead `0.8.0+`) |
| `chatNumericShortcuts` | `true` | `true` / `false` | Enables `1`–`9` selection in an empty vanilla chat box during Chat Mode |
| `showResponseControlHints` | `true` | `true` / `false` | Shows the keyboard/paging hint strip below responses |
| `motionMode` | `REDUCED` | `FULL`, `REDUCED`, `OFF` | Animation profile (`REDUCED` fade only; `FULL` state-driven motion; `OFF` disables all card animations) |
| `uiSoundVolume` | `0.65` | `0.0`–`1.0` | Volume multiplier for card focus, paging, and confirmation sounds |
| `speakerNameAccent` | `true` | `true` / `false` | Highlights unambiguous speaking villager names in bold accent color |
| `showSpeakerPortrait` | `true` | `true` / `false` | Shows live villager portrait in `RESPONSIVE` style when screen size permits (`MINIMAL` omits it) |
| `questionRevealMode` | `OFF` | `OFF`, `NORMAL`, `FAST` | Gradually reveals villager dialogue text (`OFF` shows at once; `NORMAL` uses a steady narrative cadence; `FAST` reveals over a few ticks; ignored when `motionMode = OFF` or under `MCA_ORIGINAL`) |
| `deliveredHistoryEntries` | `64` | `0`–`256` | In-memory capacity of the `H` Recent Lines drawer (`0` disables drawer; cleared on disconnect) |
| `overrideTownsteadDialogueGui` | `true` | `true` / `false` | Client-only **Dialogue menu** setting (`MCA: Conversations` = `true`, `Townstead RPG` = `false`); configurable in Presentation (`P`), Mod Config (`ConversationsClientSettingsScreen`), and `/conversations client settings\|menu`. Preserves Townstead gameplay/actions, `CostumeTalk`, and `[dialogue] useRpgDialogue` fallback notice *(2.0.1+; UI selector `2.0.3+`)* |

### `[speech]`, `[expressions]`, and `[signals]`

| Section & Key | Default | Values / Range | Effect |
|---|---|---|---|
| `[speech] chatModeSpeech` | `false` | `true` / `false` | Sends Chat Mode lines to MCA Reborn's online TTS speech manager *(1.8.0+)* |
| `[expressions] villagerGestures` | `FOLLOW_MOTION` | `FOLLOW_MOTION`, `ON`, `OFF` | Client gesture amplitude (`FOLLOW_MOTION` = `1.0` on `FULL`, `0.7` on `REDUCED`, `0.0` on `OFF`) *(1.8.3+)* |
| `[signals] attentionBubbles` | `true` | `true` / `false` | Renders overhead attention bubbles *(1.8.3+)* |
| `[signals] bubbleDistance` | `12` | `4`–`32` | Maximum render distance (blocks) for bubbles *(1.8.3+)* |
| `[signals] maxVisibleBubbles` | `8` | `0`–`16` | Maximum bubbles drawn simultaneously (`0` draws none) *(1.8.3+)* |
| `[signals] bubbleScale` | `1.0` | `0.5`–`2.0` | Size multiplier for bubbles *(1.8.3+)* |
| `[signals] bubbleOpacity` | `1.0` | `0.2`–`1.0` | Opacity multiplier for bubbles *(1.8.3+)* |
| `[signals] highContrast` | `false` | `true` / `false` | Uses the high-contrast white bubble frame *(1.8.3+)* |
| `[signals] mutedCategories` | `[]` | List of category IDs | Hides specific signal categories (`warning`, `follow_up`, `romance`, `friendship`, `family`, `gratitude`, `concern`, `food`, `drink`, `rest`, `temperature`, `quest`, `work`, `news`, `general`) *(1.8.3+)* |
| `[signals] spokenLineBubbles` | `true` | `true` / `false` | Displays ALL MCA villager messages (MCA: Conversations, MCA Reborn, Townstead, Heartstead, and other add-ons) in overhead speech bubbles instead of chat *(default `true` since 2.0.3)* |
| `[signals] spokenLineTicks` | `120` | `40`–`400` | Base display duration (ticks; `120` = 6 seconds) for spoken-line bubbles (longer lines extend automatically for readability) *(1.8.3+)* |

### `[camera]`, `[accessibility]`, and `[journal]` *(2.0.0+, Forge 1.20.1 & NeoForge 1.21.1)*

| Section & Key | Default | Values / Range | Effect |
|---|---|---|---|
| `[camera] cinematicCameraEnabled` | `true` | `true` / `false` | Enables smooth over-the-shoulder/speaker framing when `dialogueMenuStyle = CINEMATIC` (respects `MotionMode.OFF` and pulls in on walls) |
| `[camera] cinematicFovOffset` | `-10.0` | `-25.0`–`0.0` | Subtle FOV delta applied while cinematic framing is active |
| `[camera] cinematicSmoothness` | `0.18` | `0.05`–`1.0` | Camera interpolation smoothing factor per frame |
| `[camera] cinematicYieldToTownstead` | `true` | `true` / `false` | Automatically yields cinematic camera control whenever a Townstead screen owns focus |
| `[camera] cinematicHideHud` | `true` | `true` / `false` | Hides the crosshair and distracting HUD bars while the `CINEMATIC` dialogue interface is open |
| `[camera] cinematicAutoOpenDialogue` | `true` | `true` / `false` | Automatically opens the villager's conversation choices when entering `CINEMATIC` mode |
| `[camera] cinematicShowPortrait` | `true` | `true` / `false` | Shows the live villager bust portrait beside the speaker nameplate in `CINEMATIC` mode |
| `[accessibility] dialogueScale` | `1.0` | `0.75`–`1.5` | Scale multiplier for conversation overlays where adjustable |
| `[accessibility] textSpeedMultiplier` | `1.0` | `0.5`–`3.0` | Multiplier for question text reveal speed when `questionRevealMode` is `NORMAL` or `FAST` |
| `[journal] socialJournalEnabled` | `true` | `true` / `false` | Client UI visibility toggle for opening the restrained Social Journal (default key `J`, or `/conversations journal`); never suppresses server-side Known Villagers recording or existing-save recovery |

### `[emotions]` *(2.0.1+, client-only — exposed in the in-game Presentation drawer)*

| Key | Default | Values / Range | Effect |
|---|---|---|---|
| `emotionalDialogueEnabled` | `true` | `true` / `false` | Enables emotional color, typography, and emphasis formatting across dialogue screens, chat, and bubbles; disabling never exposes raw `<tag>` markup |
| `emotionAnimationsEnabled` | `true` | `true` / `false` | Enables subtle per-glyph animations inside dialogue screens and `FULL`-motion spoken-line bubbles |
| `emotionAnimationIntensity` | `1.0` | `0.0`–`1.5` | Amplitude multiplier for emotional animations (`motionMode = REDUCED` further dampens amplitude to 40%; `OFF` suppresses motion) |
| `emotionAnimationDurationSeconds` | `6.0` | `0.0`–`60.0` | Maximum animation duration (seconds) per line before settling smoothly (`0.0` = continuous until the line closes) |
| `emotionTypewriterPacing` | `true` | `true` / `false` | Enables per-emotion speed, deterministic jitter, and punctuation pauses during typewriter reveal |
| `emotionChatFormatting` | `true` | `true` / `false` | Applies restrained static emotion styling to villager lines in chat and proximity chat |

### `[heartstead]` *(2.0.3, client-only — `mcaconversations-client.toml`)*

| Key | Default | Values | Effect |
|---|---|---|---|
| `interactionOwnership` | `UNIFIED_CONVERSATIONS` | `UNIFIED_CONVERSATIONS`, `HEARTSTEAD_NATIVE`, `SEPARATE_MENUS`, `COMPAT_NO_UI_REPLACEMENT` | Selects GUI ownership when Heartstead is installed (`UNIFIED_CONVERSATIONS` embeds Heartstead social actions, favors, skills, and Aerial View access inside `CINEMATIC` UI) |
| `speechBubbleOwner` | `CONVERSATIONS` | `CONVERSATIONS`, `HEARTSTEAD`, `COEXIST_STACKED` | Selects overhead speech bubble owner (`COEXIST_STACKED` offsets Conversations bubbles `+0.30` blocks above active Heartstead bubbles) |
| `animationOwner` | `COORDINATED` | `COORDINATED`, `HEARTSTEAD_PRIORITY`, `CONVERSATIONS_PRIORITY` | Arbitrates Heartstead `Animator` poses and Conversations gestures |
| `syncFacialExpressions` | `true` | `true` / `false` | Mirrors Conversations emotions and speaking lip-sync into Heartstead face textures |
| `suppressDuplicateVoices` | `true` | `true` / `false` | Suppresses duplicate Heartstead `Voice.blip`/`say` playback when Conversations owns dialogue UI |
| `showInNeedsStrip` | `true` | `true` / `false` | Shows active Heartstead activity/emotion chips in the CINEMATIC Ambient Needs Strip |
| `showInInfoDrawer` | `true` | `true` / `false` | Displays Heartstead skills, tastes, RPG role, thought item, and memory in the CINEMATIC Info Drawer |
| `yieldCameraToAerial` | `true` | `true` / `false` | Yields `CINEMATIC` camera framing when Heartstead's Aerial View or gesture camera is active |

### `[romantic_expansion]` and `[social_expansion]` *(2.0.3+, client-only — `mcaconversations-client.toml`)*

| Section & Key | Default | Values | Effect |
|---|---|---|---|
| `[romantic_expansion] yieldHudAndCamera` | `true` | `true` / `false` | Yields Conversations cinematic camera, focus, and HUD cleanly while a Romantic Expansion GUI or carry state is active |
| `[social_expansion] showContextualAction` | `true` | `true` / `false` | Shows one contextual header button in `CINEMATIC` dialogue to open the native Social Expansion contact screen when holding a device |
| `[social_expansion] yieldCameraToScreens` | `true` | `true` / `false` | Yields Conversations cinematic camera and focus cleanly whenever a Social Expansion screen is open |

### `[kingdoms]` *(2.1.0+, display-only client toggles — `mcaconversations-client.toml`)*

These client preferences control display only; server permissions, office eligibility, and conversational governance access are always enforced server-side by MCA: Kingdoms (`config/mcakingdoms-common.toml` `[conversation]`).

| Key | Default | Values | Effect |
|---|---|---|---|
| `showKingdomsCategories` | `true` | `true` / `false` | Displays conditional MCA: Kingdoms `0.6.0+` / `0.6.2+` governance tabs (`Local Affairs`, `Politics`, `Diplomacy`, `Treasury`, `Justice`, `Defence`, `Espionage`) in `CINEMATIC` dialogue and the compact **Kingdom Affairs** overlay in `RESPONSIVE` / `MINIMAL` / `MCA_ORIGINAL` styles |
| `showKingdomsBadges` | `true` | `true` / `false` | Displays unread/action badges on conditional MCA: Kingdoms governance tabs and options |

### Client diagnostic JVM properties *(2.1.2+)*

| Property | Default | Effect |
|---|---|---|
| `-Dmcaconversations.diag.trace=true` | `false` | Starts the bounded zero-PII client dialogue state trace (`DialogueTraceLog`) at launch; can also be toggled at runtime with `/conversations client trace on\|off\|dump` |
| `-Dmcaconversations.diag.text=true` | `false` | Includes raw utterance text lines in `/conversations client diagnose` output (omitted by default) |
