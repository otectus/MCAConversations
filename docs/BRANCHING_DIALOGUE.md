# Branching dialogue and topics

MCA: Conversations turns villager conversation from single-click heart payouts into short, multi-turn exchanges. Instead of clicking a topic to receive random points immediately, the villager answers first and **your reply** determines how the exchange lands.

![Villager Akaki presenting numbered branching response choices inside the live MCA Conversations card](/screenshots/docs/mca-conversations/villager-branching-dialogue-choices.webp "Multi-turn branching responses where your chosen reply shapes hearts, trust, and memories.")

---

## Opening the Conversations hub

The `hubEntryMode` option in `config/mcaconversations-common.toml` controls how the hub appears on MCA's interaction screen:

| `hubEntryMode` | Behavior |
|---|---|
| `ADDITIVE` *(default)* | Leaves MCA's **Chat** button unchanged and adds **Let's have a proper chat** as its own button. Both menus are available side by side. |
| `REPLACE` | Redirects MCA's **Chat** button (and any datapack button routing to `chat`) straight to the Conversations hub and hides the duplicate button. |
| `HIDDEN` | Leaves MCA's **Chat** untouched and hides the Conversations hub button. Chat Mode, living histories, gossip, gestures, and bubbles still run. |

None of these modes alters MCA's own built-in AI chat if you have it enabled in MCA.

---

## Hub categories and topic catalog

The hub groups **`87` cataloged topics** (the 50 core and Townstead/Capitals/Kingdoms topics plus **14** MCA: Mob Compatibility topics, **8** Heartstead topics, **4** Vampirism & Werewolves topics, **4** Romantic & Social Expansion topics, and **7** MCA: Kingdoms `0.6.0+` conversational governance topics) into clean categories instead of one flat list. Empty or ineligible categories hide automatically (for example, **Talk about us and family.** only appears for spouses and family members, **How's town life?** only appears when Townstead is installed, and **Village Life (Heartstead)** only appears when Heartstead `pueblovivo` is installed).

| Hub Entry / Sub-Menu | Button Prompt | Topics Included |
|---|---|---|
| **Something on your mind?** (`attention`) | *"Got something on your mind?"* | Jumps straight into whatever active continuation, due promise, village news, governance notice, or Townstead need this villager's current [attention bubble](LIVING_HISTORIES.md#gestures-and-attention-signals-183) represents (hidden when none is active or for babies) |
| **Chit-Chat** (`conversations.cat.chitchat`) | *"Just wanted to chat."* | `day`, `food`, `routine`, `season`, `weather` |
| **Profession** (`conversations.cat.profession`) | *"About your work"* | `work`, `work_offer` (hidden for babies/toddlers) |
| **Village** (`conversations.cat.village`) | *"Ask about the village"* | `village`, `people`, `neighbour`, `place`, `rumors`, `standing` · + `crown`, `court`, `house`, `realm` (MCA Capitals) · + `guild_contact`, `realm_court`, `kingdom_local_affairs`, `kingdom_politics_staffing`, `kingdom_public_concerns`, `kingdom_diplomacy`, `kingdom_treasury`, `kingdom_justice`, `kingdom_defence` (MCA: Kingdoms) · + `vampirism_hunter_watch`, `vampirism_village_shadow` (Vampirism) |
| **Events** (`conversations.cat.events`) | *"Any news around here?"* | `news`, `noticed`, `shared_history` (hidden for babies/toddlers) |
| **Personal** (`conversations.cat.personal`) | *"Ask something personal"* | `interests`, `origin`, `player`, `values`, `dreams`, `fears`, `hopes`, `life`, `feelings`, `regrets`, `secret` · + `vampirism_night_routine` (Vampirism), `werewolves_after_the_change` (Werewolves), `romantic_engagement_and_vows`, `romantic_shared_umbrella` (Romantic Expansion), `social_expansion_correspondence`, `social_expansion_repair` (Social Expansion) |
| **Relationships** (`conversations.cat.relationships`) | *"Talk about us and family."* | `their_children` (when the villager has children) · **Spouse sub-menu (`conversations.us`)**: `firstmet`, `happy`, `future`, `worries` · **Family sub-menu (`conversations.family`)**: `ask_parent` (when you are the child), `checkin_child` (when you are the parent), `memories` |
| **Life here** (`conversations.cat.townstead`) | *"How's town life?"* | *(Townstead installed, teens/adults)* `wellbeing`, `daily_rhythm`, `mastery`, `age_and_life`, `roots`, `home_and_place`, `community`, `calendar` |
| **Village Life** (`conversations.cat.heartstead`) | *"Village life & bonds"* | *(Heartstead `pueblovivo` installed, teens/adults)* `heartstead_needs_moods`, `heartstead_daily_life`, `heartstead_relationships_romance`, `heartstead_restaurants_food`, `heartstead_pets_zoo`, `heartstead_settlement_village`, `heartstead_favors_quests`, `heartstead_rpg_military` |
| **Kindred & Folk** (`conversations.cat.mobcompat`) | *"Ask about their folk"* | *(MCA: Mob Compatibility installed, teens/adults)* `illager_ways`, `witch_craft`, `ribbit_ways`, `dwarf_ways`, `goblin_ways`, `kobold_ways`, `sea_dweller_ways`, `wanderer_ways`, `arcane_ways`, `service_ways`, `fantasy_factions_ways`, `millager_watch`, `surrender_parley`, `redeemed_life` |
| **Greeting sub-topic** (`greet`) | — | `checkin` (greeting follow-up available to all non-baby ages) |

Above the fixed categories, **up to 3 dynamic slots** (`dynamicTopicSlots`) can appear when the Living Histories director or `InterruptedConversationCache` (`2.1.2+`) has a high-priority contextual lead or interrupted thread to resume for this villager and player (*Resume...*, *Continue...*, *What's on your mind?*, *Ask about...*). In `CINEMATIC` mode, optional companion extensions also contribute conditional tabs (**Quests** with MCA: Quests, **Crime** with MCA: Crime, and **Local Affairs / Politics / Diplomacy / Treasury / Justice / Defence / Espionage / Work** with MCA: Kingdoms `0.6.0+` / `0.6.2+`).

### Complete topic reference (`87` topics)

| Topic | Category | Depth Class | Ages | Repeatable | Notes / Gates |
|---|---|---|---|---|---|
| `day` | Chit-Chat | `quick` | toddler, child, teen, adult | Yes | Mood, time of day, rough/good day branches |
| `food` | Chit-Chat | `quick` | toddler, child, teen, adult | No | Respects MCA traits (vegetarian, lactose intolerance, etc.) |
| `routine` | Chit-Chat | `quick` | teen, adult | No | Daily habits and work/rest rhythm |
| `season` | Chit-Chat | `quick` | toddler, child, teen, adult | Yes | Tracks Serene Seasons, Townstead calendar, or world calendar |
| `weather` | Chit-Chat | `quick` | toddler, child, teen, adult | Yes | Clear sky, rain, or thunderstorm |
| `work` | Profession | `standard` | child, teen, adult | No | Hand-written lines for 37 profession profiles (with 61 interactive follow-up response scenes in `2.1.2+`) + generic modded fallback; `work` arc (max stage 2) |
| `work_offer` | Profession | `service` | adult | Yes | Trade requests and supply/deadline service commitments |
| `village` | Village | `standard` | toddler, child, teen, adult | No | Home village opinion and culture; `village` arc (max stage 2) |
| `people` | Village | `standard` | child, teen, adult | No | Neighbors and community life; `people` arc (max stage 2) |
| `neighbour` | Village | `standard` | child, teen, adult | No | Specific neighbor scenes and opinions; `neighbour` arc (max stage 2) |
| `place` | Village | `quick` | teen, adult | No | Village landmarks and spots |
| `rumors` | Village | `standard` | adult | Yes | Travelling village rumours; `rumors` arc (max stage 2) |
| `standing` | Village | `standard` | child, teen, adult | Yes | Public standing and Reputation profile remarks/apologies; `standing` arc (max stage 2) |
| `crown` | Village | `quick` | teen, adult | Yes | **MCA Capitals**: sovereign and crown |
| `court` | Village | `quick` | teen, adult | Yes | **MCA Capitals**: court offices and standing |
| `house` | Village | `quick` | teen, adult | Yes | **MCA Capitals**: noble houses |
| `realm` | Village | `quick` | teen, adult | Yes | **MCA Capitals**: diplomacy, wars, and alliances |
| `guild_contact` | Village | `quick` | adult | Yes | **MCA: Kingdoms**: `civic_contact` villagers offer guild introductions/commissions |
| `realm_court` | Village | `quick` | adult | Yes | **MCA: Kingdoms `0.4.0+`**: `realm_contact` villagers relay petitions, audiences, favours, and realm work |
| `kingdom_local_affairs`, `kingdom_politics_staffing`, `kingdom_public_concerns`, `kingdom_diplomacy`, `kingdom_treasury`, `kingdom_justice`, `kingdom_defence` | Village | `quick` | adult | Yes | **MCA: Kingdoms `0.6.0+`** (`7` topics): gated on `kingdom_audience` |
| `news` | Events | `standard` | child, teen, adult | Yes | Gossip about marriages, divorces, births, deaths, arrivals, departures, quests, Townstead, and Capitals; `news` arc (max stage 2) |
| `noticed` | Events | `standard` | adult | Yes | Moods, changes, and things the villager noticed; `noticed` arc (max stage 2) |
| `shared_history` | Events | `quick` | adult | Yes | Reflecting on shared history and past threads/episodes |
| `interests` | Personal | `quick` | teen, adult | No | Draws on the villager's seeded interest anchors (records disclosed interests in the Social Journal in `2.1.2+`) |
| `origin` | Personal | `quick` | teen, adult | No | Draws on the villager's origin motif |
| `player` | Personal | `quick` | teen, adult | No | What the villager makes of you |
| `values` | Personal | `quick` | adult | No | What matters most to this villager |
| `dreams` | Personal | `deep` | toddler, child, teen, adult | No | `dreams` arc (max stage 2), `dreams.support` exclusive (`pledged`/`honest`) |
| `fears` | Personal | `deep` | toddler, child, teen, adult | No | `fears` arc (max stage 3), milestones (`fears.revelation`, `fears.scar`), `fears.support` exclusive (`pledged`/`stepped_back`) |
| `hopes` | Personal | `deep` | toddler, child, teen, adult | No | `hopes` arc (max stage 2), `hopes.named` milestone |
| `life` | Personal | `deep` | toddler, child, teen, adult | No | `life` arc (max stage 2), `life.chapter` milestone |
| `feelings` | Personal | `relationship` | toddler, child, teen, adult | No | `feelings` arc (max stage 2); gated by closeness |
| `regrets` | Personal | `deep` | adult | No | `regrets` arc (max stage 2), `regrets.stance` exclusive (`forgave`/`listened`) |
| `secret` | Personal | `deep` | adult | No | `secret` arc (max stage 2), `secret.entrusted` milestone, `secret.promise` exclusive (`kept`/`declined`) |
| `vampirism_night_routine`, `vampirism_hunter_watch`, `vampirism_village_shadow` | Personal / Village | `quick` | teen, adult | Yes | **Vampirism** (`3` topics, `2.0.3+`): gated on `vampirism` |
| `werewolves_after_the_change` | Personal | `quick` | teen, adult | Yes | **Werewolves** (`2.0.3+`): gated on `werewolves` |
| `romantic_engagement_and_vows`, `romantic_shared_umbrella` | Personal | `quick` | adult | Yes | **MCA: Romantic Expansion** (`2` topics, `2.0.3+`): private confidant engagement, vow, and rainy-umbrella branches |
| `social_expansion_correspondence`, `social_expansion_repair` | Personal | `quick` | teen, adult | Yes | **MCA Social Expansion** (`2` topics, `2.0.3+`): remote exchange continuity and in-person strained repair |
| `their_children` | Relationships | `relationship` | adult | Yes | Requires speaker to have children (`family: {"has": "children"}`); `family` arc |
| `firstmet` | Relationships (`us`) | `relationship` | adult | No | Spouse topic; `us` arc |
| `happy` | Relationships (`us`) | `relationship` | adult | No | Spouse topic; `us` arc |
| `future` | Relationships (`us`) | `relationship` | adult | No | Spouse topic; `us` arc |
| `worries` | Relationships (`us`) | `relationship` | adult | No | Spouse topic; `us` arc |
| `ask_parent` | Relationships (`family`) | `relationship` | toddler, child, teen, adult | No | Only when the player is the villager's child (`player_role: "child"`) |
| `checkin_child` | Relationships (`family`) | `relationship` | toddler, child, teen, adult | Yes | Only when the player is the villager's parent (`player_role: "parent"`) |
| `memories` | Relationships (`family`) | `relationship` | toddler, child, teen, adult | No | Family shared memories (`family` arc) |
| `wellbeing` | Life here (Townstead) | `quick` | teen, adult | Yes | Hunger, thirst (`2.0.4+` when Townstead simulates thirst), fatigue, collapse, thermal cold/heat |
| `daily_rhythm` | Life here (Townstead) | `quick` | teen, adult | Yes | Shifts, schedules, and hangout visits (`shifts` system) |
| `mastery` | Life here (Townstead) | `quick` | teen, adult | No | Trade progression, skills, and work orders (`careers`/`work`) |
| `age_and_life` | Life here (Townstead) | `quick` | teen, adult | No | Townstead life stages and apparent age |
| `roots` | Life here (Townstead) | `quick` | teen, adult | No | Species, ancestry, and lineage (`roots` system) |
| `home_and_place` | Life here (Townstead) | `quick` | teen, adult | No | Registered building they are in and settlement attachment |
| `community` | Life here (Townstead) | `quick` | teen, adult | No | Village spirit, settlement culture, governance, and Chronicles |
| `calendar` | Life here (Townstead) | `quick` | teen, adult | Yes | Townstead calendar date, month, weekday, and mapped holidays |
| `heartstead_needs_moods` .. `heartstead_rpg_military` | Village Life (Heartstead) | `quick` | teen, adult | Yes | **Heartstead (`pueblovivo`)** (`8` topics, `2.0.3+`): needs/moodlets, daily routine, bonds, dining/venues, pets & zoo, settlement tier, favors, and RPG/troops (`heartstead: true`) |
| `illager_ways` .. `millager_watch`, `surrender_parley`, `redeemed_life` | Kindred & Folk (MobCompat) | `quick` | teen, adult | Yes | **MCA: Mob Compatibility** (`14` topics: `12` species/role packs including `fantasy_factions_ways` & `millager_watch` in `2.0.4+`, plus `2` surrender/redemption packs) |
| `checkin` | Greet | `quick` | toddler, child, teen, adult | Yes | Quick check-in reachable from MCA's `greet` menu |

> [!NOTE]
> By default (`hideExhaustedTopics = true` in the server config), once you finish a **non-repeatable** topic with a specific villager (receiving at least one real reply inside the topic and exiting cleanly through dialogue), it hides from that villager's menu for you so the list stays focused on fresh topics. Leaving on the opening screen, closing with `Esc`, or walking away does not mark a topic exhausted, and `repeatable` topics never hide.

---

## Replies, heart budgets, and topic pools

### Heart economy and anti-farming guards

Every heart change from branching dialogue goes through a guarded ledger (`conversations_affection_apply`) rather than paying out on the opener click:

| Depth Class | Gain Cap per Conversation | Loss Cap per Conversation | Minimum Decisions on Normal Paths |
|---|---|---|---|
| `quick` | `+2` | `-3` | 2 |
| `standard` | `+4` | `-5` | 2 |
| `deep` | `+8` | `-10` | 3 |
| `relationship` | `+8` | `-10` | 3 |
| `service` | `+2` | `-2` | 1 |

On top of the per-conversation budget:
- **Daily caps** apply per villager, per player, per Minecraft day (`conversationDailyPositiveCap = 8` gain, `conversationDailyNegativeCap = 10` loss, tracked separately so antagonizing a villager never creates extra room to farm positive hearts back).
- **Same-day repeat diminishing returns**: repeating the same `daily_repeat` decision on the same day yields **full → half → nothing** (`once_per_day` pays once per day; `once` milestones pay once ever).
- **Global scale and negatives**: `conversationHeartMultiplier` (`1.0` default) scales deltas (`0.0` makes conversations heart-neutral while keeping dispositions, arcs, and scenes active), and `strongerNegativeOutcomes = true` doubles authored negative deltas before caps. Note that MCA itself doubles negative heart changes on `SENSITIVE` villagers inside its own `rewardHearts` path after this mod's caps.
- **Classic fallback**: setting `enableBranching = false` or `enableTopics = false` makes every topic play its legacy one-line reply and return directly to its category.

### Topic pools, personalization, and voices

MCA: Conversations avoids repetitive lines through layered pools and overlays:

- **Seeded non-repeating line pools**: Almost every villager line has 3 variants (or 2 for precision-targeted lines such as profession/trait/tier results). Instead of rolling at random with immediate repeats, the server picks deterministically from variants not yet used for that villager, player, and line — so closing and reopening a screen never rerolls the line, and bystanders overhearing a public reply hear the exact same wording.
- **Personality overlays and 6 voice families**: All **16 MCA 7.7 personalities** (`confident`, `peppy`, `friendly`, `flirty`, `playful`, `gloomy`, `sensitive`, `greedy`, `odd`, `crabby`, `extroverted`, `introverted`, `relaxed`, `anxious`, `peaceful`, `upbeat`) plus MCA 7.6's `athletic` and legacy spellings (`witty`→`upbeat`, `shy`→`introverted`, `lazy`→`relaxed`, `grumpy`→`crabby`) are covered across **21 overlay namespaces** (`mca_dialogue_<personality>`), grouped into 6 distinct voice families (`plainspoken`, `bright`, `warm`, `quiet`, `tender`, `settled`).
- **37 profession work-talk profiles**: Hand-written lines (expanded in `2.1.2` with 61 interactive follow-up response scenes across `active`, `blocked`, `succeeded`, and `failed` states) cover all vanilla trades, MCA roles (`guard`, `archer`, `adventurer`, `mercenary`, `cultist`, `outlaw`), More Villagers (8), Chef's Delight (2), Ars Nouveau (`shady_wizard`), Ice and Fire (`scribe`), Vampirism (3), and Werewolves (`werewolf_expert`). Any other mod's profession falls back cleanly to a localized template using `profession_name`.
- **Age, traits, weather, seasons, and holidays**: Toddlers, children, and teens speak in distinct age voices (and adult-only deep/romantic routes never expose adult follow-ups to children); food talk respects MCA traits like vegetarian or lactose intolerance; weather (`clear`, `rain`, `storm`), seasons (`spring`, `summer`, `autumn`, `winter` via Townstead, Serene Seasons, or world calendar), and calendar festivals (`spring_bloom`, `midsummer`, `harvest_festival`, `midwinter`) dynamically flavor lines.
- **Complete `en_us`, `pt_br`, and `pt_pt` localization**: English (`en_us`), Brazilian Portuguese (`pt_br`), and (`2.1.2+`) European Portuguese (`pt_pt`) ship translations across UI strings, the base `mca_dialogue` pool, all 21 `mca_dialogue_*` personality overlay files, Townstead emotions, Chronicle entries, and chat-mode intents.

---

## 2.0.0+ Social Dialogue System (`social_dialogues`)

Alongside the `87` MCA catalog topics, **MCA: Conversations `2.0.0+`** includes `SocialDialogueCatalog` (`data/<ns>/social_dialogues/*.json`), a declarative multi-turn DAG dialogue schema validated at startup and `/reload` (cyclic graphs and dangling `next` targets are rejected cleanly).

### 57 built-in themes across 13 modular packs

The server checks MCA courtship eligibility again on each romantic reply. After a successful pack reload, reopen the conversation for updated choices. Reading a topic again during its reward cooldown does not pay twice.

The four Lantern stories require the Lantern site record. `SuccessionService.beginLanternRetirement` records Nell and Tamsin by UUID while Nell holds the counter. Only a recorded regular can give the toast. The new lease belongs to the active successor after the handover. A matching name or profession alone cannot unlock a scene.

Bundled under `data/mcaconversations/social_dialogues/` with complete `en_us`, `pt_br`, and `pt_pt` translations:

| Pack File | Themes | Included Topic IDs |
|---|---|---|
| `01_first_meetings_and_everyday.json` | 5 | `social20_first_meeting`, `social20_everyday_life`, `social20_personal_interests`, `social20_advice_practical`, `social20_long_absence` |
| `02_professions_and_mentorship.json` | 5 | `social20_professions_craft`, `social20_personal_ambitions`, `social20_professional_mentorship`, `social20_significant_accomplishments`, `social20_life_changes` |
| `03_friendship_family_and_courtship.json` | 4 | `social20_friendship_bond`, `social20_family_life`, `social20_shared_memories`, `social20_romantic_courtship` |
| `04_community_celebrations_and_travel.json` | 5 | `social20_community_developments`, `social20_celebrations`, `social20_travel_stories`, `social20_religious_discussion`, `social20_local_news` |
| `05_conflict_apology_and_reconciliation.json` | 3 | `social20_disagreements`, `social20_apologies`, `social20_reconciliation` |
| `06_invitations_activities_and_correspondence.json` | 4 | `social20_invitations`, `social20_shared_activities`, `social20_group_conversations`, `social20_correspondence` |
| `07_lantern_succession.json` | 4 | `social20_lantern_nell_retirement`, `social20_lantern_tamsin_decision`, `social20_lantern_regular_toast`, `social20_lantern_counter_new_lease` |
| `08_runecraft_stories.json` | 5 | `social20_runecraft_market_ledger`, `social20_runecraft_guarantor_vouch`, `social20_runecraft_craft_provenance`, `social20_runecraft_scholar_discovery`, `social20_runecraft_hearth_tradition` |
| `09_mobcompat_species.json` | 12 | `social20_mobcompat_illager_parley`, `social20_mobcompat_witch_cauldron`, `social20_mobcompat_ribbit_chorus`, `social20_mobcompat_dwarf_goblin_rivalry`, `social20_mobcompat_goblin_scheming`, `social20_mobcompat_kobold_appraisal`, `social20_mobcompat_seadweller_tide`, `social20_mobcompat_wanderer_atlas`, `social20_mobcompat_wizard_theory`, `social20_mobcompat_service_rest`, `social20_mobcompat_fantasy_factions_banner`, `social20_mobcompat_millager_watch` |
| `10_mobcompat_surrender_redemption.json` | 2 | `social20_mobcompat_surrender_reckoning`, `social20_mobcompat_redeemed_hearth` |
| `11_heartstead_living_village.json` | 4 | `heartstead_shared_dining`, `heartstead_zoo_companionship`, `heartstead_village_milestone`, `heartstead_watch_comradeship` |
| `12_romantic_expansion.json` | 2 | `romantic_engagement_confide`, `romantic_rainy_companionship` |
| `13_social_expansion.json` | 2 | `socialexp_distant_contact`, `socialexp_repair_bridge` |

### Conversation phases, player attitudes, resumption, and initiative

- **12 `ConversationPhase`s (`ConversationTurnContext`)**: Tracks where a multi-turn exchange stands across `GREETING`, `INTRODUCTION`, `SMALL_TALK`, `EXPLORATION`, `NEGOTIATION`, `STORYTELLING`, `CONCERN`, `CONFLICT`, `INVITATION`, `ACTIVITY`, `FAREWELL`, and `INTERRUPTED`, preventing mid-conversation re-greetings and enabling contextual follow-ups.
- **7 `PlayerAttitude`s**: Every authored response carries a conversational stance (`FRIENDLY`, `RESERVED`, `HUMOROUS`, `SYMPATHETIC`, `FORMAL`, `CURIOUS`, `CONFRONTATIONAL`) that shapes follow-up phrasing, emotional resonance, and multidimensional relationship deltas without numeric persuasion meters.
- **Interrupted thread resumption (`InterruptedConversationCache`)**: If a live discussion is briefly interrupted (for instance by distance or higher-priority villager behavior), `InterruptedConversationCache` preserves `ConversationTurnContext` for up to `12,000` ticks (half an in-game day; capped at `1,024` entries) and (`2.1.2+`) surfaces interrupted conversations at the top of the dialogue hub within the resume window (expiring cleanly across clock/dimension resets).
- **Non-intrusive `SocialInitiativeEngine`**: Evaluates `9` `InitiativeReason`s (`FRIENDLY_GREETING`, `WELCOME_BACK_ABSENCE`, `APPRECIATION`, `SHARE_NEWS`, `EXPRESS_CONCERN`, `CELEBRATION`, `INVITATION_OFFER`, `ASK_ADVICE`, `INTRODUCTION`) only when `isPlayerSafeAndAvailable` holds (player alive, awake, not spectating, no container menu open, not using an item, not in an existing dialogue, and no recent combat within `200` ticks or nearby targeting mobs). Choosing `ACCEPT`, `POSTPONE` (`1,200` ticks cooldown), `DECLINE` (`6,000` ticks), or `IGNORE` (`2,400` ticks) imposes **zero** relationship penalty.

---

## Response card presentation and utilities

Inside MCA's interaction screen, MCA: Conversations replaces MCA's small 170px popup with a responsive choice card (configurable per client):

- **Four menu styles** (`dialogueMenuStyle`):
  - **`CINEMATIC`** *(default since `2.0.0`)*: Presents a handcrafted medieval-RPG parchment dialogue box with an overlapping live bust portrait (`SpeakerPortraitRenderer`), speaker nameplate, compact **Ambient Needs Strip**, 3-tab scrollable **Villager Info Drawer** (`Overview`, `Genes`, `Needs & World` — including a **Kingdom & Civic** section when MCA: Kingdoms `0.6.2+` is active), dynamic category sidebar with `160` pixel-art icons, and smooth over-the-shoulder speaker framing (`ConversationCameraController` + `CameraCinematicMixin`, subtle FOV delta `-10.0` by default). Uses `ClipContext.Block.VISUAL` ray clipping so walls pull the camera inward cleanly, integrates with **Shoulder Surfing Reloaded**, and **automatically yields** to Townstead RPG screens (`cinematicYieldToTownstead = true`), `MotionMode.OFF`, hurt frames, or `[camera] cinematicCameraEnabled = false`.
  - **`RESPONSIVE`** (*Current*): The full vanilla-styled card framing a live villager portrait in the header (automatically hidden on very narrow/short screens), button-strip number badges, and state-driven motion without camera framing.
  - **`MINIMAL`**: A clean flat panel with a hairline above the answers, plain numerals, a 2-pixel left-gutter focus mark that shifts no text, and no portrait artwork.
  - **`MCA_ORIGINAL`**: Restores MCA Reborn's native dialogue screen (also triggered if legacy `numberedResponses = false`; switch back anytime via `/conversations client settings`, Mod Menu config, or `mcaconversations-client.toml`).
- **Distance, holds, and interruption (`1.7.1+`)**: Villagers stand still and face you while a GUI dialogue is open (`holdVillagerDuringInteraction = true`). You can walk up to `continueDistance` (`16.0` blocks) while talking, with a 1-second (`20` tick) grace band out to `immediateCloseDistance` (`24.0` blocks). Attacking a villager or putting them in immediate danger ends the conversation immediately so they can flee or fight back, and a second player talking to the same villager cleanly takes over while notifying the first player's screen.
- **Built-in card drawers & Townstead menu selection**:
  - Press **`H`** (or click the history button) to view **Recent Lines** received and responses sent during this connection, including whether each response was *accepted* or *refused* and why.
  - Press **`P`** (or click the settings button, or run `/conversations client settings`) to change style, **Dialogue menu** (`MCA: Conversations` vs `Townstead RPG`), motion (`REDUCED` default, `FULL`, `OFF`), line reveal (`OFF`, `NORMAL`, or `FAST`), emotional dialogue typography & animations (`[emotions]`), UI volume, control hints, gestures, attention bubbles, and spoken-line bubbles in place — or snooze/mute the current villager's attention signal.
  - When **Townstead** is installed, `[display] overrideTownsteadDialogueGui` defaults to `true` (`Dialogue menu: MCA: Conversations`), while Townstead Personas, story participants, and `CostumeTalk` always stay exclusively with Townstead. Switching **Dialogue menu** to `Townstead RPG` (`overrideTownsteadDialogueGui = false`, or `/conversations client menu townstead`) hands ordinary Talk to Townstead's `RpgDialogueScreen` with matching choice numbers and emotion tags.
