# Living histories, gestures, and bubbles

Since `1.4.0` (expanded across `1.8.0`–`1.8.3`, `2.0.0`, and `2.1.2`/`2.1.3`), villagers are more than static dialogue trees. They carry seeded personal identities (plus 2.0 hobbies and 15-axis personality vectors), provenance-strict memories across three retention tiers, ongoing situations, trackable promises (including everyday craft/supply gift fulfillment), village-wide traditions, travelling rumours, native gestures, and overhead attention and speech bubbles.

---

## Stable villager identities

Every villager receives a small set of personal anchors generated **once** from the **world seed + villager UUID** (when `[dynamic] identityEnabled = true`) and persisted in `data/mcaconversations_identity.dat` (`VillagerIdentityRecord`, `schemaVersion = 2` in `2.0.0+`):

- **2 Interests** and **2 Values** (from `identity_tokens/base.json`)
- **Up to 2 Hobbies** *(2.0.0+, `IdentityFamily.HOBBY` `"hobby"`, cap `2`)* — `10` bundled tokens in `data/mcaconversations/identity_tokens/hobbies.json` (`whittling`, `stargazing`, `sketching`, `fishing`, `beekeeping`, `baking`, `herbal_pressing`, `choral_singing`, `board_games`, `collecting_trinkets`), bringing the shipped identity catalog from `63` tokens (`8` families) to **`73` tokens (`9` families)**
- **1 Comfort** and **1 Aversion**
- **3 Behavioral styles**: Work style, Social style, and Disclosure style
- **1 Origin motif** (plus optional former profession and formative event)
- **v2 Extended Identity Fields (`2.0.0+`)**: `culturalBackground`, `religiousInterest`, `institutionalAttitudes`, `familiarLocations` (capped at `16`), and `personalityOverrides` — appended without altering v1 `profileSeed` or existing v1 anchors

Because the seed depends only on the world and villager UUID, two players visiting the same villager meet the exact same person, and restarting a server never rerolls who they are. Sensitive bans ensure traits never stereotype a profession or mood (for example, `sensitive` villagers are not forced into fragile anchors).

### 15-axis `PersonalityVector` (`2.0.0+`)

`PersonalityVector.derive(mcaPersonality, seed, identityRecord)` computes a continuous `[-1.0, 1.0]` profile across **15 `PersonalityDimension` traits**:
`sociability`, `reservedness`, `curiosity`, `empathy`, `confidence`, `humor`, `patience`, `ambition`, `generosity`, `suspicion`, `formality`, `loyalty`, `risk_tolerance`, `traditionalism`, and `expressiveness`.

This vector modulates `greetingWillingness()`, apology de-escalation thresholds (`ConflictService.evaluateApologyPure`), `min_personality` dialogue gates (`SocialDialogueCatalog`), and initial ambition derivation (`AmbitionManager`).

---

## Provenance-strict personal memory (`SocialMemoryService`, `2.0.0+`)

Stored in `data/mcaconversations_social_memory.dat` (`SocialMemorySavedData`), `SocialMemoryService` records grounded experiences across **19 `MemoryCategory` values** (`FIRST_MEETING`, `MEANINGFUL_CONVERSATION`, `GIFT`, `SHARED_ACTIVITY`, `ACT_OF_KINDNESS`, `ASSISTANCE`, `COMMISSION`, `PROMISE`, `AGREEMENT`, `DISAGREEMENT`, `APOLOGY`, `BETRAYAL`, `DISCOVERY`, `DANGER`, `CELEBRATION`, `FAMILY_MILESTONE`, `PERSONAL_ACHIEVEMENT`, `QUEST_OUTCOME`, `LONG_ABSENCE`).

- **Strict provenance guard (`isValidProvenance`)**: Rejects blank/null provenance strings, `"fabricated"` markers, `SHARED_ACTIVITY` records missing `otherParticipantId`, and `QUEST_OUTCOME` records missing both `externalReference` and `topicOrTag`. Villagers only reference memories recorded from genuine events.
- **Three retention tiers** (durations scaled by `[social20] memoryRetentionMultiplier`):
  1. **`SHORT_TERM`** (`16` per pair cap, decays after `14` MC days): routine encounters and minor talks; matching `(otherParticipantId, category, topicOrTag)` keys consolidate instead of duplicating.
  2. **`RECURRING`** (`24` per pair cap, decays after `60` MC days): repeated shared pastimes, recurring commissions, and ongoing mentorship (`SHARED_ACTIVITY`, `ASSISTANCE`, `COMMISSION`, `QUEST_OUTCOME` below `0.55F` significance).
  3. **`LONG_TERM`** (`64` per villager cap, no automatic expiry decay): major milestones (`emotionalSignificance >= 0.70F`, `FAMILY_MILESTONE`, `BETRAYAL`, `APOLOGY`, `PERSONAL_ACHIEVEMENT`).
- **Deceased memorial retention**: When a deceased villager passes the 14-day revival grace period, `SocialMemorySavedData.archiveMemorialAndRemoveVillager` preserves up to `12` `LONG_TERM` or high-significance (`>= 0.60F`) records inside `deceasedMemorials` (max `2,048` villagers) while freeing transient live state.

See [Journal, Invitations & Activities](INVITATIONS_AND_ACTIVITIES.md) for the player-facing Social Journal (`J`), shared activities, invitations, correspondence, and the epistemic `InformationLedger`.

---

## Episodes, shared threads, and promises

### Concrete situations (`episode_templates/`)

Villagers can hold active, persistent situations (stored in `data/mcaconversations_history.dat` up to `activeEpisodeCap = 6` active and `resolvedEpisodeCap = 24` resolved per villager) — such as a librarian dealing with a specific damp or mouldy volume (`ledger`, `atlas`, or `herbal`), seeded once per villager rather than changing every day. In `2.1.2+`, 36 profession packs include 61 interactive follow-up response scenes (`active`, `blocked`, `succeeded`, `failed`).

Episodes progress through strict, irreversible states:
`planned` → `active` / `blocked` → `succeeded` / `failed` / `abandoned` → `remembered`.

### Shared threads and villager initiative

When a conversation opens an ongoing thread (`thread_templates/`), the villager tracks its status (`open`, `waiting_on_world`, `waiting_on_player`, `ready_to_resume`, `resolved`, `lapsed`, `ruptured`). When you revisit them:
- Up to `dynamicTopicSlots` (**3** by default) context leads appear at the top of the hub (*Resume...*, *Continue...*, *What's on your mind?*, *Ask about...*).
- Passing by a villager who has a due promise, an unacknowledged rupture, a ready continuation, or a fresh actionable episode (`StateChangeNoticeLedger`) may trigger an unprompted opening (`InitiativePlanner`), capped at `maxInitiativesPerVillagerPlayerDay` (**1** per pair per day by default, with a `300`-tick minimum cooldown) and never interrupting villagers who are asleep, fighting, panicking, busy with another player, owned by Townstead, or muted with *"stop talking"*.

### Observable commitments (promises)

Villagers never ask for a promise the running game cannot verify (`commitment_templates/`):

| Resolver | How the Game Checks It |
|---|---|
| `gift_tag_received` | Fires when you give the villager an item matching the promised ID or tag through MCA's gift path. Since **`2.1.2`**, `CommitmentObserver` and `BreedableRelationshipMixin` intercept MCA's `giveGift` when you hold an item explicitly promised to that villager, so everyday craft and supply items rejected by MCA's default gift registry (feathers, bone meal, sticks, planks, paper, torches, string, glass, quartz, lanterns, etc.) fulfill the promise and record gratitude cleanly without affecting gifts to other villagers or MCA: Quests deliveries |
| `quest_state` | Settles from **MCA: Quests** completion/failure events |
| `visit_after_day` | Evaluates the next time you meet that villager after the due day |
| `conversation_choice` | Settles when a specific dialogue choice is made |
| `kingdoms_commitment` | *(Forge `1.20.1` `1.8.4+` & NeoForge `1.21.1` `1.8.6+`)* Checks **MCA: Kingdoms `0.4.0+`** court/work commitment status (`PENDING` / `KEPT` / `BROKEN` / `VOID`) |
| `manual_neutral` | Recorded as something you said; never judged kept or broken |

Promises are judged when you meet again — not while you are logged out, and paused automatically if Townstead temporarily takes over the villager (`2.0.4+`) — and give a **3-day late grace period** (counting as late rather than broken) before failing.

---

## Village culture and neighbor opinions

### Village culture (`village_culture/`)

Each village deterministically draws **one token from each of six families** (`tradition`, `value`, `work_concern`, `landmark`, `festival`, `debate` — `24` base tokens plus `6` Townstead-aware tokens):

- Two players walking into a village from opposite sides discover the same local customs and debates.
- Individual villagers do not share a hive mind: each token declares which identity anchors `endorsed_by` or `questioned_by` react to it, so some residents celebrate a festival while crowd-averse neighbors complain about it.
- On a village merge, the surviving village keeps its six tokens and preserves resolution for the absorbed ID.

### Neighbor opinions and social roles

When `socialOpinionsEnabled = true`, villagers maintain **caused** opinions (`reliability`, `warmth`, `respect`, `trust`, `fairness`, `skill`) and **observed social roles** (`coworker`, `supply_dependency`, `mentor`, `apprentice`, `cared_for`, `trusted_neighbour`, `customer`, `avoided`, `beneficiary`, `recurring_disagreement`, `shared_event`) toward specific named neighbors up to `socialEdgeCapPerVillager` (`16`). Opinions always carry a cause rather than random drama.

---

## Village gossip and rumour spread

The gossip sweep (`gossipScanIntervalTicks = 600` / 30s, spread across maintenance ticks) records village events up to `maxEventsPerVillage` (`32`, retained for `gossipRetentionDays = 7` MC days):

- **MCA village events**: Marriages, divorces, deaths, births, new arrivals (residency-set diffing), and departures (moved away, distinct from death).
- **Optional mod events**: Completed **MCA: Quests** tasks, **Townstead** crises/collapses/recoveries/promotions/skills/life stages/birthdays/buildings/village spirit, **MCA Capitals** chronicle/court title news, and **MCA: Mob Compatibility** outlaw surrender/betrayal/redemption events. Every gossip log is scoped by **village ID and dimension** (`1.8.2+`), so Nether and Overworld villages never mix news.

Stories can also **propagate** from one villager to another near online players (at most 4 stories per server pass):
- **3-hop limit** from the original witness/participant (`may_not_share` never spreads).
- **Confidence drops** one step per hop and **salience drops by `15` per hop** (stopping below `10`).
- **Privacy travels with the story**: Confidential stories never turn into public gossip, anonymous sharing strips participant names from the copy, and personal player claims never spread unless you made them `public`.
- **Corrections**: Because an episode keeps its original event ID across hops, setting the record straight (`op: "correct"`) clears distortion and updates the truth rather than leaving stale copies untouched.

---

## Gestures and attention signals (`1.8.3+`)

*(Available on **Forge 1.20.1 `1.8.3+`** and **NeoForge 1.21.1 `1.8.3+`**.)*

### Native villager gestures

When a villager's line is **actually delivered** to you (a GUI reply, a chat reply, a greeting, a farewell, or gift gratitude), the villager plays a short keyframe animation — nodding, waving, shrugging, explaining, bowing, or placing a hand to their chest — chosen from the **meaning** of the line rather than text scanning.

- **No Emotecraft required**: Playback uses an embedded, relocated copy of `anim-core` (`NATIVE` backend).
- **Context-aware & safe**: Villagers holding a tool in hand only nod (never hiding tools), nobody gestures in danger or while hard-busy, romantic gestures only play for eligible adults without an active rupture, and **private dialogue gestures are shown to you alone**.
- **Motion & Townstead friendly (`2.1.3` hardened)**: Under `REDUCED` motion (`FOLLOW_MOTION` default), gestures play at `70%` amplitude (`0.7`); `OFF` disables them. With **Townstead** (`0.7.6`–`0.8.2` on Forge `1.20.1`, `0.7.7`–`0.8.2` on NeoForge `1.21.1`), `TownsteadAnimationBridgeMixin` and `TownsteadPoseRoute` ensure villager gestures yield cleanly to Townstead's own poses without residue, and explicit `conversations_townstead_react` directives still run through Townstead for public lines.
- **Optional Emotecraft responses (`playerEmoteResponses = false`)**: When enabled on the server with Emotecraft installed on the server, an idle acquaintance (or closer) within `playerEmoteRadius` (`8` blocks) can answer your built-in **Waving** or **Clap** emote (or custom datapack UUIDs) with a nod, wave, or clap.

### Attention signals (`attentionBubbles = true`)

A small overhead icon bubble appears above villagers within `bubbleDistance` (`12` blocks client, `16` blocks server) who have something **new and currently openable** for you (including `2.1.2+` **MCA: Kingdoms `0.6.2+`** overhead governance prompts for waiting court petitions, sealed office offers, council and covert briefings, and unclaimed job rewards):

- **15 distinct symbol categories**: `warning`, `follow_up`, `romance`, `friendship`, `family`, `gratitude`, `concern`, `food`, `drink`, `rest`, `temperature`, `quest`, `work`, `news`, `general`.
- **No false promises**: The bubble only appears if the target conversation can actually open right now under every hub/age/relationship gate.
- **Disappears once heard**: Novelty is tracked per `(player, villager, source)` in `data/mcaconversations_attention.dat` and consumed when the matching line is delivered (not when you merely click a menu button). Worlds upgrading to `1.8.3+` start with an empty ledger so an established village does not flood with old bubbles.
- **Easy snoozing and muting**: Open the **Presentation (`P`)** drawer while talking to a villager to click **Remind me later** (snoozes for `snoozeTicks = 6000` / 5 min), **Hide this villager's signals**, or **Hide signals like this** (adds the category to `mutedCategories`), or customize `bubbleScale`, `bubbleOpacity`, `maxVisibleBubbles`, and `highContrast` in `mcaconversations-client.toml`.
- **Spoken-line bubbles (`spokenLineBubbles = true`)**: Enabled by default (`2.0.3+`; also toggled in the `P` settings pane). Shows all MCA villager messages (from MCA: Conversations, MCA Reborn, Townstead, Heartstead, and other MCA add-ons) in overhead speech bubbles (`spokenLineTicks = 120` / 6 seconds base, range `40`–`400`, extending gently for longer lines) instead of chat.
