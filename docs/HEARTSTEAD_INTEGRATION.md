# Heartstead (`pueblovivo`) Integration Reference

## Tested combinations for Conversations 2.1.4

Heartstead 1.27.2 reached gameplay on Forge with MCA 7.7.7 and on NeoForge with MCA 7.7.36-beta.3 and Patchouli 93. On NeoForge, Heartstead 1.27.2 references `net.conczin.mca.client.model.VillagerEntityModelMCA`, which MCA 7.8.6 no longer provides. This pair fails during client startup. Use matching versions across the whole modpack and back up worlds before changing MCA.

> Introduced in **MCA: Conversations `2.0.3`** and maintained through **`2.1.3`** (`network_protocol = 13`) across **Forge `1.20.1`** and **NeoForge `1.21.1`**. Heartstead remains a **100% optional** dependency compiled with zero static bytecode references (`NoHeartsteadStaticLinkTest`).

---

## 1. Real-JAR Compatibility Audit

Heartstead (CurseForge Project ID **`1819425`**) ships under loader mod ID **`pueblovivo`** and root package **`com.delirium.pueblovivo`**. All bindings in `HeartsteadBinding` and mixins under `mixin/` / `mixin/client/` were verified directly against downloaded official releases:

| Platform | Heartstead Jar | Probe Task & Result | Bound Capabilities | MCA Package Variant | Client Mixin & Bridge Probe |
|---|---|---|---|---|---|
| **1.20.1 Forge** | `heartstead-1.27.2-forge.jar` | `heartsteadProbeTest` -> **PASS** (`FULL`) | `15 / 15` server capabilities | `forge.net.conczin.mca` | `HeartsteadClientMixinProbeTest` **PASS** |
| **1.20.1 Forge** | `heartstead-1.27.0-forge.jar` | `heartsteadProbeTest` -> **PASS** (`PARTIAL`) | `14 / 15` (`READ_SETTINGS` absent; `Ajustes` added post-1.27.0) | `forge.net.conczin.mca` | `HeartsteadClientMixinProbeTest` **PASS** |
| **1.21.1 NeoForge** | `heartstead-1.27.2-neoforge.jar` | `heartsteadProbeTest` -> **PASS** (`FULL`) | `15 / 15` server capabilities | `net.conczin.mca` | `HeartsteadClientMixinProbeTest` **PASS** |
| **1.21.1 NeoForge** | `heartstead-1.27.0-neoforge.jar` | `heartsteadProbeTest` -> **PASS** (`PARTIAL`) | `14 / 15` (`READ_SETTINGS` absent) | `net.conczin.mca` | `HeartsteadClientMixinProbeTest` **PASS** |

---

## 2. Authoritative Simulation Ownership & Coordination

Every overlapping domain has a single authoritative owner to prevent duplicate rewards, circular event dispatch, conflicting AI orders, or competing UI layers.

| Domain | Authoritative Owner | Conversations Role & Policy |
|---|---|---|
| **MCA Hearts, Marriage, Family & Romance Eligibility** | **MCA Reborn** | Read-only compliance; Conversations enforces `McaCompat.isRomanceEligible` and adult/relationship checks before offering romantic Heartstead outings or topics |
| **Physical Hunger & Energy** | **Townstead** (when active under `AUTO` / `PREFER_TOWNSTEAD`), otherwise **Heartstead** | Heartstead `Townstead.activo()` yields hunger/energy (`nec[0..1]`) to Townstead; `HeartsteadProviderPolicy` keeps Conversations aligned (`TOWNSTEAD_PRIMARY_HEARTSTEAD_SOCIAL` in `AUTO`) |
| **Social, Fun, Comfort & Moodlets** | **Heartstead** | Read into `HeartsteadContextSource`, Cinematic strip/drawer, and `HeartsteadEmotionSync`; dialogue writes bounded moodlets only (`[-2, +2]`, cooled per `moodletCooldownTicks`), never refilling physical hunger/energy |
| **Daily Schedule Slots vs. Active Activities** | **Townstead** (shift/schedule slot under `AUTO`) / **Heartstead** (active physical activity & routine) | `BusyState` respects Heartstead sleep (`Vil.asleep`), combat/guard orders, and non-interruptible activities; conversations yield without globally freezing AI |
| **Branching Dialogue, Chat Mode & Player Social Memory** | **MCA: Conversations** | Owns multi-turn branching, Chat Mode (`Talk.onChat` deduplicated via `HeartsteadTalkMixin`), 10-axis `RelationshipRecord`, and 5-tier provenance-backed `SocialMemoryService` |
| **NPC-to-NPC Bonds & Spontaneous Encounters** | **Heartstead** | Exposed via `HeartsteadContextSource` (`heartstead.best_friend`, `rival`, `bond_count`) and ingested once per digest change via `HeartsteadBridgeSavedData`; `HeartsteadGroupBridge` coordinates group scenes |
| **Restaurants, Cafés, Bakeries, Taverns, Pets & Zoos** | **Heartstead** | Heartstead owns order/payment/food/pet/zoo simulation; `HeartsteadActivityAdapters` delegates physical movement/participation and records shared memories once on normal completion |
| **Settlement Tiers, Living Houses & Clans** | **Heartstead** | Read-only awareness into topics, ambitions, village gossip, and settlement rank milestones |
| **Favors/Quests vs. MCA: Quests** | **Heartstead** owns favors; **MCA: Quests** owns its own quests | `HeartsteadCinematicExtension` routes favor clicks to Heartstead's UI without converting Heartstead favors into duplicate `MCA: Quests` entries; `avoid_mca_quests_overlap` avoids prompt clutter |
| **RPG Classes, Skills & Troop Orders** | **Heartstead** | Heartstead owns skill-point costs, recruitment, and orders; `BusyState` prevents interrupting villagers on attack/defend orders |
| **External Activity Coexistence** | Active external activity provider | `BusyState` defers duplicate `HeartsteadActivityAdapters` outings when a villager is already engaged in an external activity |
| **Legal Status & Public Reputation** | **MCA: Crime** / **MCA: Reputation** | Kept separate and preserved intact |

---

## 3. Subsystem Coverage Matrix

| Heartstead Subsystem | Target Classes (`com.delirium.pueblovivo.*`) | Conversations Integration Module | Capabilities (`HeartsteadCapability`) | Primary Automated Tests |
|---|---|---|---|---|
| **Core & Settings** | `Api`, `L`, `Ajustes`, `social.Vil` | `HeartsteadBinding`, `ReflectiveHeartsteadBridge`, `Heartstead` | Base + `READ_SETTINGS` | `HeartsteadBindingProbeTest`, `NoHeartsteadStaticLinkTest` |
| **Needs & Moodlets** | `life.Rutina`, `Rutina$N`, `Rutina$Animo`, `Emotion`, `life.Townstead` | `HeartsteadEmotionSync`, `HeartsteadContextSource`, `HeartsteadActions` | `READ_NEEDS`, `WRITE_MOOD_AND_REACTIONS` | `HeartsteadConditionsTest`, `HeartsteadRelationshipAndEmotionTest`, `HeartsteadProviderPolicyTest` |
| **Identity & Personality** | `social.Tastes`, `social.Skills`, `social.Mind` | `HeartsteadPersonalityBridge`, `Identity`, `PersonalityVector.withModifiers` | `READ_IDENTITY`, `READ_MEMORIES` | `HeartsteadRelationshipAndEmotionTest` |
| **Schedules & AI Control** | `life.Life`, `life.Activity`, `life.Director`, `life.Rutina` | `BusyState`, `HeartsteadEventIngest`, `HeartsteadActivityAdapters` | `READ_SCHEDULE`, `WRITE_ACTIVITY_CONTROL` | `HeartsteadConditionsTest`, `HeartsteadActivityCoexistenceTest` |
| **Social Bonds & Gossip** | `social.Social`, `social.Bond`, `social.Relations`, `social.Rel`, `life.Encounter` | `HeartsteadContextSource`, `HeartsteadEventIngest`, `HeartsteadGroupBridge`, `HeartsteadActions` | `READ_RELATIONSHIPS`, `WRITE_SOCIAL_ACTIONS` | `HeartsteadEventIngestTest`, `HeartsteadRelationshipAndEmotionTest` |
| **Chat & Gift Deduplication** | `life.Talk#onChat`, `life.Gifts#onGift` | `HeartsteadTalkMixin`, `HeartsteadGiftsMixin`, `HeartsteadChatCoordination`, `BreedableRelationshipMixin` | Mixin + runtime coordination | `HeartsteadDialogueUiCoordinationTest` |
| **Businesses & Restaurants** | `life.Locales`, `Locales$Saved`, `Locales$Local`, `life.Actions` | `HeartsteadBusinessView`, `HeartsteadActivityAdapters` (`ID_DINE_OUT`), `heartstead_restaurants_food` | `READ_BUSINESSES`, `WRITE_ACTIVITY_CONTROL` | `HeartsteadBindingProbeTest`, `HeartsteadContentContractTest` |
| **Pets & Zoos** | `life.Home`, `life.Pets`, `life.PetLife`, `life.Zoo`, `life.ZooVisit` | `HeartsteadPetZooView`, `HeartsteadActivityAdapters` (`ID_PETS_ZOO`), `heartstead_pets_zoo` | `READ_PETS_ZOO`, `WRITE_ACTIVITY_CONTROL` | `HeartsteadActivityCoexistenceTest`, `HeartsteadContentContractTest` |
| **Settlements & Houses** | `life.HouseInfo`, `life.Perks`, `nation.Nation`, `nation.Tier`, `nation.Clan` | `HeartsteadSettlementView`, `HeartsteadEventIngest` (rank milestones), `heartstead_settlement_village` | `READ_SETTLEMENTS` | `HeartsteadEventIngestTest`, `HeartsteadPerformanceBenchmarkTest` |
| **Favors / Quests** | `life.Misiones`, `Misiones$Datos`, `Misiones$Mision`, `client.misiones.*` | `HeartsteadQuestView`, `HeartsteadCinematicExtension`, `heartstead_favors_quests` | `READ_QUESTS`, `WRITE_QUESTS`, `CLIENT_UI_COORDINATION` | `HeartsteadBindingProbeTest`, `HeartsteadClientMixinProbeTest` |
| **RPG & Military** | `rpg.Rpg`, `rpg.Skills`, `client.rpg.*` | `HeartsteadRpgView`, `BusyState`, `HeartsteadCinematicExtension`, `heartstead_rpg_military` | `READ_RPG`, `CLIENT_UI_COORDINATION` | `HeartsteadBindingProbeTest`, `HeartsteadClientMixinProbeTest` |
| **Dialogue UI & Aerial View** | `client.DialogueUi`, `client.aerial.AerialCam/Screen`, `client.ui.Sheet` | `HeartsteadInteractGuardMixin` (p900), `InteractScreenChoiceMixin` (p1100), `HeartsteadDialogueUiMixin`, `HeartsteadClientBridge`, `ConversationCameraController`, `HeartsteadCinematicExtension` | `CLIENT_UI_COORDINATION` | `HeartsteadClientMixinProbeTest`, `HeartsteadDialogueUiCoordinationTest` |
| **Speech Bubbles** | `client.Bubbles`, `client.ClientState` | `HeartsteadBubblesMixin`, `AttentionRenderer` (`CONVERSATIONS` / `HEARTSTEAD` / `COEXIST_STACKED`) | `CLIENT_SPEECH_BUBBLES` | `HeartsteadClientMixinProbeTest`, `HeartsteadDialogueUiCoordinationTest` |
| **Animations, Faces & Voices** | `client.Animator`, `client.Voice`, `life.Life#gesture/emote` | `HeartsteadAnimatorMixin`, `HeartsteadVoiceMixin`, `HeartsteadPoseRoute`, `McaPoseAdapter`, `ExpressionDirector` | `CLIENT_EXPRESSION_SYNC` | `HeartsteadClientMixinProbeTest`, `HeartsteadDialogueUiCoordinationTest` |

---

## 4. Configuration (`[heartstead]`)

### Common (`config/mcaconversations-common.toml` -> `[heartstead]`)

| Key | Default | Values / Range | Purpose |
|---|---|---|---|
| `enabled` | `true` | `true` / `false` | Master switch; `false` disables all Heartstead reads, writes, topics, and UI hooks cleanly |
| `needsSync` | `true` | `true` / `false` | Sync needs (`hunger`, `energy`, `social`, `fun`, `comfort`) and moodlets into Emotions & context |
| `moodWriteback` | `true` | `true` / `false` | Allow bounded moodlet writebacks from dialogue responses (never refills hunger or energy) |
| `personalityFacets` | `true` | `true` / `false` | Apply bounded `[-0.25, +0.25]` transient modifiers (`HeartsteadPersonalityBridge`) without altering disk seeds |
| `relationshipSync` | `true` | `true` / `false` | Expose Heartstead NPC ties and support bounded apology reconciliation |
| `memoryIngest` | `true` | `true` / `false` | Ingest verified Heartstead life events, rank milestones, RPG levels, and favors via `HeartsteadBridgeSavedData` |
| `scheduleAwareness` | `true` | `true` / `false` | Respect sleep, uninterruptible Heartstead activities, and active combat orders in `BusyState` |
| `activitiesAndInvitations` | `true` | `true` / `false` | Register the 6 `HeartsteadActivityAdapters` outings |
| `npcGroupCoordination` | `true` | `true` / `false` | Coordinate group scenes and avoid duplicate autonomous triggers (`HeartsteadGroupBridge`) |
| `businessesEnabled` | `true` | `true` / `false` | Expose restaurant/café/bakery/tavern context and dining topic |
| `petsZooEnabled` | `true` | `true` / `false` | Expose pet care and zoo habitat context, outings, and topic |
| `settlementsEnabled` | `true` | `true` / `false` | Expose living houses, settlement tier, clan, and rank milestones |
| `questsEnabled` | `true` | `true` / `false` | Expose Heartstead favors in UI, context, and `heartstead_favors_quests` topic |
| `rpgEnabled` | `true` | `true` / `false` | Expose RPG classes, skill trees, levels, and soldier orders |
| `chatDeduplication` | `true` | `true` / `false` | Suppress duplicate `Talk.onChat` replies/hearts when Conversations Chat Mode claimed the message |
| `giftDeduplication` | `true` | `true` / `false` | Correlate `Gifts.onGift` with `BreedableRelationshipMixin` so gift memories are not duplicated |
| `townsteadPolicy` | `AUTO` | `AUTO`, `PREFER_TOWNSTEAD`, `PREFER_HEARTSTEAD`, `SEPARATE` | Provider ownership policy when both Townstead and Heartstead are installed |
| `sweepBatchSize` | `16` | `4`–`64` | Max loaded nearby villagers inspected per staggered 40-tick sweep |
| `actionCooldownTicks` | `2400` | `200`–`24000` | Per-pair server cooldown between `conversations_heartstead_action` / social mutations |
| `moodletCooldownTicks` | `2400` | `200`–`24000` | Per-villager cooldown between `conversations_heartstead_moodlet` writebacks |
| `autonomousFrequencyScale` | `1.0` | `0.0`–`2.0` | Scaling factor for Heartstead-driven social initiatives and outing suggestions |
| `debugLogging` | `false` | `true` / `false` | Verbose integration diagnostics in server logs |

### Client (`config/mcaconversations-client.toml` -> `[heartstead]`)

| Key | Default | Values | Purpose |
|---|---|---|---|
| `interactionOwnership` | `UNIFIED_CONVERSATIONS` | `UNIFIED_CONVERSATIONS`, `HEARTSTEAD_NATIVE`, `SEPARATE_MENUS`, `COMPAT_NO_UI_REPLACEMENT` | Controls GUI ownership between Conversations and Heartstead's native `DialogueUi` |
| `speechBubbleOwner` | `CONVERSATIONS` | `CONVERSATIONS`, `HEARTSTEAD`, `COEXIST_STACKED` | Owns world-space speech bubbles (`COEXIST_STACKED` offsets Conversations bubbles by `+0.30` blocks above active Heartstead bubbles) |
| `animationOwner` | `COORDINATED` | `COORDINATED`, `HEARTSTEAD_PRIORITY`, `CONVERSATIONS_PRIORITY` | Coordinates Heartstead `Animator` poses with `VillagerExpressionController` / `McaPoseAdapter` |
| `syncFacialExpressions` | `true` | `true` / `false` | Mirrors Conversations emotions and speaking cues into Heartstead facial expressions |
| `suppressDuplicateVoices` | `true` | `true` / `false` | Suppresses duplicate Heartstead `Voice.blip` / `Voice.say` playback while Conversations owns the active UI |
| `showInNeedsStrip` | `true` | `true` / `false` | Shows active Heartstead activity/emotion chips in the CINEMATIC Ambient Needs Strip (without duplicating Townstead schedule/needs) |
| `showInInfoDrawer` | `true` | `true` / `false` | Populates Heartstead skills, likes/dislikes, RPG role, thought item, and recent memory in the CINEMATIC Info Drawer |
| `yieldCameraToAerial` | `true` | `true` / `false` | Yields `ConversationCameraController` whenever Heartstead's Aerial View or gesture camera is active |

---

## 5. Datapack, Content & Extension Reference

- **Hub Category**: `conversations.cat.heartstead` (auto-hidden by `QuestionMixin` and `TopicGate` when `pueblovivo` is absent or disabled).
- **8 Topic Packs (`src/content/topics/heartstead_*.json`, `"heartstead": true`)**: `heartstead_needs_moods`, `heartstead_daily_life`, `heartstead_relationships_romance`, `heartstead_restaurants_food`, `heartstead_pets_zoo`, `heartstead_settlement_village`, `heartstead_favors_quests`, `heartstead_rpg_military`.
- **Chat Intents**: `data/mcaconversations/chat_intents/heartstead.json` with `en_us`, `pt_br`, and `pt_pt` recognition phrases.
- **Social 2.0 Pack**: `data/mcaconversations/social_dialogues/11_heartstead_living_village.json` (`heartstead_shared_dining`, `heartstead_zoo_companionship`, `heartstead_village_milestone`, `heartstead_watch_comradeship`), hidden whenever `heartstead` integration is inactive.
- **Dialogue Conditions (`HeartsteadConditions.TYPES`, 10 types)**: `conversations_heartstead_need`, `conversations_heartstead_mood`, `conversations_heartstead_activity`, `conversations_heartstead_social`, `conversations_heartstead_business`, `conversations_heartstead_pet_zoo`, `conversations_heartstead_settlement`, `conversations_heartstead_quest`, `conversations_heartstead_rpg`, `conversations_heartstead_capability`.
- **Dialogue Actions (`HeartsteadActions.TYPES`, 5 types)**: `conversations_heartstead_action`, `conversations_heartstead_moodlet`, `conversations_heartstead_order`, `conversations_heartstead_react`, `conversations_heartstead_reconcile`.
- **Context Keys (`HeartsteadContextSource`, 41 keys)**: `heartstead.present`, `needs_owner`, `schedule_owner`, `hunger`, `energy`, `social`, `fun`, `comfort`, `lowest_need`, `mood`, `top_moodlet`, `activity`, `routine_slot`, `urgent`, `temperament`, `hobby`, `favorite_food`, `top_skill`, `best_friend`, `rival`, `bond_count`, `recent_gossip`, `is_chef`, `venue_name`, `venue_type`, `venue_count`, `has_pet`, `pet_name`, `zoo_count`, `favorite_animal`, `village_rank`, `prosperity`, `house_quality`, `building_count`, `has_quest`, `quest_state`, `quest_title`, `is_combatant`, `rpg_class`, `rpg_level`, `troop_order`.
- **Template Variables (`TemplateVariable`, 15 vars)**: `heartstead_mood`, `heartstead_moodlet`, `heartstead_lowest_need`, `heartstead_activity`, `heartstead_favorite_food`, `heartstead_hobby`, `heartstead_top_skill`, `heartstead_friend`, `heartstead_rival`, `heartstead_venue`, `heartstead_pet`, `heartstead_village_rank`, `heartstead_quest_title`, `heartstead_rpg_class`, `heartstead_rpg_level`.
- **Shared Activity Adapters (`HeartsteadActivityAdapters`)**: `mcaconversations:heartstead_dine_out`, `mcaconversations:heartstead_fishing_outing`, `mcaconversations:heartstead_stroll`, `mcaconversations:heartstead_visit_pets_zoo`, `mcaconversations:heartstead_hobby_session`, `mcaconversations:heartstead_romantic_date`.
- **Persistence**: Watermark/deduplication state lives in `<world>/data/mcaconversations_heartstead_bridge.dat` (`HeartsteadBridgeSavedData`, `SCHEMA_VERSION = 1`, LRU cap `4096` villagers).

---

## 6. Diagnostics & CLI Verification

- **`/conversations compat heartstead status`** (level `0`): Bound version, adapter, MCA root, capability count, UI/bubble/animation ownership, Townstead coordination policy/authority, live cache stats, and deduplication counters.
- **`/conversations compat heartstead probe`** (level `2`): Per-capability bound/missing breakdown and unresolved manifest members.
- **`/conversations compat heartstead snapshot`** (level `2`): Full live `HeartsteadSnapshot` for the nearest villager within 12 blocks.
- **`/conversations compat heartstead explain <question> <answer>`** (level `2`): Dry-run evaluator for Heartstead conditions and actions on a dialogue node.
- **`/conversations client diagnose`**: Reports `heartstead`, `heartsteadBridge`, `heartsteadOwnership`, `heartsteadBubbles`, `heartsteadAnim`, and `heartsteadPose`.
- **Real-JAR Probe Task**:
  ```bash
  /home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <repo> heartsteadProbeTest -PheartsteadJar=/path/to/heartstead-<version>-<loader>.jar
  ```

---

## 7. Known Limitations & Upstream Cooperation Notes

- **No public Heartstead API or event bus**: Heartstead `1.27.x` currently ships package-private classes (`com.delirium.pueblovivo.*`) with Spanish identifiers (`Rutina`, `Animo`, `Misiones`, `Locales`, `Ajustes`) and no formal event bus or Javadoc contract. Conversations binds all symbols via `MethodHandles` (`HeartsteadBinding`) and uses a bounded 40-tick incremental sweep (`HeartsteadEventIngest`) for state transitions.
- **Settings availability on `1.27.0`**: `Ajustes` does not exist in Heartstead `1.27.0`; `READ_SETTINGS` cleanly degrades (`PARTIAL`, `14/15` caps) and defaults sub-features safely.
- **Client `Sheet.CACHE` timing**: Heartstead's rich client info sheet (`Sheet`) populates lazily when requested from client networking (`Sheet.request(entityId)`) rather than pushing automatically on entity load.
- **Requested upstream Heartstead API additions**:
  1. A small read-only public snapshot interface (`VillagerLifeView`, `NeedsView`, `BusinessView`, `QuestView`) under an explicit API package.
  2. Server-side NeoForge/Forge event hooks for completed restaurant meals, favor acceptance/completion, zoo visits, settlement rank-ups, and NPC social arguments so zero-polling ingestion can replace the 40-tick sweep.
  3. An explicit UI/bubble/camera ownership negotiation interface and stable ASCII identifiers for emotions, moodlets, tastes, skills, and social actions.

---

## 8. Manual In-Game Validation Checklist *(Not Executed in Automated Run)*

All bytecode isolation, content contracts, config contracts, real-JAR binding probes, and mixin target checks ran automatically in Gradle. Live in-game Minecraft client/server sessions remain **unexecuted manual verification scenarios**:

1. **`MCA + Conversations` (Standalone Baseline)**: Confirm no `heartstead` category renders in hub, zero `pueblovivo` log warnings, and normal Conversations behavior is unchanged.
2. **`MCA + Heartstead` (Reference Baseline)**: Confirm Heartstead's bottom dialogue box, `AerialScreen`, favors, and bubbles operate normally to establish baseline behavior.
3. **`MCA + Conversations + Heartstead`**:
   - Right-click an adult villager across `CINEMATIC`, `RESPONSIVE`, `MINIMAL`, `MCA_ORIGINAL`, and typed Chat Mode; verify `UNIFIED_CONVERSATIONS` renders Conversations UI with Heartstead actions/quests/RPG options and switching to `HEARTSTEAD_NATIVE` yields cleanly.
   - Enter Heartstead's Aerial View, Villager Sheet, Skill Tree, and Missions screens; verify `ConversationCameraController` yields and restores cleanly on exit with no mouse/keyboard lockup.
   - Trigger `conversations_heartstead_moodlet` and verify `actionCooldownTicks`/`moodletCooldownTicks` block infinite farming and hunger/energy never refill from speech.
   - Test Chat Mode overlapping `Talk.onChat` and gifting overlapping `Gifts.onGift`; verify zero double replies and single memory attribution.
   - Run a shared dine-out, pet/zoo, or fishing outing (`HeartsteadActivityAdapters`) and verify completion records one `SHARED_ACTIVITY` memory without duplicating rewards.
4. **`MCA + Conversations + Townstead`**: Verify Townstead topics, shifts, needs strip, and `overrideTownsteadDialogueGui` remain unchanged.
5. **`MCA + Conversations + Heartstead + Townstead`**: Verify `AUTO` policy assigns hunger/energy/shift to Townstead and social/fun/comfort/activities to Heartstead without duplicate strip chips, duplicate bubbles, or conflicting poses.
6. **Complete Ecosystem + Heartstead**: Install alongside `MCA: Quests`, `MCA: Reputation`, `MCA: Crime`, `MCA: Kingdoms`, `MCA: Mob Compatibility`, and `Shoulder Surfing Reloaded`; verify quests, crime actions, external activity yields, and camera handoffs coexist cleanly.
7. **Upgrade on Existing World**: Install Heartstead into an established Conversations world; verify MCA hearts, marriages, `VillagerIdentityRecord` seeds, memories, and ambitions remain intact while `mcaconversations_heartstead_bridge.dat` initializes cleanly.
8. **Removal from Existing World**: Remove Heartstead from a previously integrated world; confirm world loads without errors, readable past memories remain intact, and Hub hides `conversations.cat.heartstead`.
9. **Unsupported Heartstead JAR**: Pair with an altered or stripped Heartstead jar (or toggle `heartstead.enabled = false`) and run `/conversations compat heartstead status` & `probe` to confirm safe capability degradation without crashing startup.
