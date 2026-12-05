# Living histories, gestures, and bubbles

Since `1.4.0` (and expanded in `1.8.0`–`1.8.3`), villagers are more than static dialogue trees. They carry seeded personal identities, ongoing situations, trackable promises, village-wide traditions, travelling rumours, native gestures, and overhead attention bubbles.

---

## Stable villager identities

Every villager receives a small set of personal anchors generated **once** from the **world seed + villager UUID** (when `[dynamic] identityEnabled = true`):

- **2 Interests** and **2 Values** (from `identity_tokens/`, `63` base tokens)
- **1 Comfort** and **1 Aversion**
- **3 Behavioral styles**: Work style, Social style, and Disclosure style
- **1 Origin motif** (plus optional former profession and formative event)

Because the seed depends only on the world and villager UUID, two players visiting the same villager meet the exact same person, and restarting a server never rerolls who they are. Sensitive bans ensure traits never stereotype a profession or mood (for example, `sensitive` villagers are not forced into fragile anchors).

---

## Episodes, shared threads, and promises

### Concrete situations (`episode_templates/`)

Villagers can hold active, persistent situations (stored in `data/mcaconversations_history.dat` up to `activeEpisodeCap = 6` active and `resolvedEpisodeCap = 24` resolved per villager) — such as a librarian dealing with a specific damp or mouldy volume (`ledger`, `atlas`, or `herbal`), seeded once per villager rather than changing every day.

Episodes progress through strict, irreversible states:
`planned` → `active` / `blocked` → `succeeded` / `failed` / `abandoned` → `remembered`.

### Shared threads and villager initiative

When a conversation opens an ongoing thread (`thread_templates/`), the villager tracks its status (`open`, `waiting_on_world`, `waiting_on_player`, `ready_to_resume`, `resolved`, `lapsed`, `ruptured`). When you revisit them:
- Up to `dynamicTopicSlots` (**3** by default) context leads appear at the top of the hub (*Continue...*, *What's on your mind?*, *Ask about...*).
- Passing by a villager who has a due promise, an unacknowledged rupture, a ready continuation, or a changed situation may trigger an unprompted opening (`InitiativePlanner`), capped at `maxInitiativesPerVillagerPlayerDay` (**1** per pair per day by default, with a `300`-tick minimum cooldown) and never interrupting villagers who are asleep, fighting, panicking, busy with another player, or muted with *"stop talking"*.

### Observable commitments (promises)

Villagers never ask for a promise the running game cannot verify (`commitment_templates/`):

| Resolver | How the Game Checks It |
|---|---|
| `gift_tag_received` | Fires when you actually give the villager an item matching the promised ID or tag through MCA's gift path |
| `quest_state` | Settles from **MCA: Quests** completion/failure events |
| `visit_after_day` | Evaluates the next time you meet that villager after the due day |
| `conversation_choice` | Settles when a specific dialogue choice is made |
| `kingdoms_commitment` *(Forge `1.8.4`)* | Checks **MCA: Kingdoms `0.4.0+`** court/work commitment status (`PENDING` / `KEPT` / `BROKEN` / `VOID`) |
| `manual_neutral` | Recorded as something you said; never judged kept or broken |

Promises are judged when you meet again — not while you are logged out — and give a **3-day late grace period** (counting as late rather than broken) before failing.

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
- **Optional mod events**: Completed **MCA: Quests** tasks, **Townstead** crises/collapses/recoveries/promotions/skills/life stages/birthdays/buildings/village spirit, and **MCA Capitals** chronicle/court title news. Every gossip log is scoped by **village ID and dimension** (`1.8.2+`), so Nether and Overworld villages never mix news.

Stories can also **propagate** from one villager to another near online players (at most 4 stories per server pass):
- **3-hop limit** from the original witness/participant (`may_not_share` never spreads).
- **Confidence drops** one step per hop and **salience drops by `15` per hop** (stopping below `10`).
- **Privacy travels with the story**: Confidential stories never turn into public gossip, anonymous sharing strips participant names from the copy, and personal player claims never spread unless you made them `public`.
- **Corrections**: Because an episode keeps its original event ID across hops, setting the record straight (`op: "correct"`) clears distortion and updates the truth rather than leaving stale copies untouched.

---

## Gestures and attention signals (`1.8.3`)

*(Available on **Forge 1.20.1 `1.8.3+`** and **NeoForge 1.21.1 `1.8.3+`**.)*

### Native villager gestures

When a villager's line is **actually delivered** to you (a GUI reply, a chat reply, a greeting, a farewell, or gift gratitude), the villager plays a short keyframe animation — nodding, waving, shrugging, explaining, bowing, or placing a hand to their chest — chosen from the **meaning** of the line rather than text scanning.

- **No Emotecraft required**: Playback uses an embedded, relocated copy of `anim-core` (`NATIVE` backend).
- **Context-aware & safe**: Villagers holding a tool in hand only nod (never hiding tools), nobody gestures in danger or while hard-busy, romantic gestures only play for eligible adults without an active rupture, and **private dialogue gestures are shown to you alone**.
- **Motion & Townstead friendly**: Under `REDUCED` motion (`FOLLOW_MOTION` default), gestures play at `70%` amplitude (`0.7`); `OFF` disables them. With **Townstead**, Townstead's own poses keep priority and explicit `conversations_townstead_react` directives still run through Townstead for public lines.
- **Optional Emotecraft responses (`playerEmoteResponses = false`)**: When enabled on the server with Emotecraft installed on the server, an idle acquaintance (or closer) within `playerEmoteRadius` (`8` blocks) can answer your built-in **Waving** or **Clap** emote (or custom datapack UUIDs) with a nod, wave, or clap.

### Attention signals (`attentionBubbles = true`)

A small overhead icon bubble appears above villagers within `bubbleDistance` (`12` blocks client, `16` blocks server) who have something **new and currently openable** for you:

- **15 distinct symbol categories**: `warning`, `follow_up`, `romance`, `friendship`, `family`, `gratitude`, `concern`, `food`, `drink`, `rest`, `temperature`, `quest`, `work`, `news`, `general`.
- **No false promises**: The bubble only appears if the target conversation can actually open right now under every hub/age/relationship gate.
- **Disappears once heard**: Novelty is tracked per `(player, villager, source)` in `data/mcaconversations_attention.dat` and consumed when the matching line is delivered (not when you merely click a menu button). Worlds upgrading to `1.8.3+` start with an empty ledger so an established village does not flood with old bubbles.
- **Easy snoozing and muting**: Open the **Presentation (`P`)** drawer while talking to a villager to click **Remind me later** (snoozes for `snoozeTicks = 6000` / 5 min), **Hide this villager's signals**, or **Hide signals like this** (adds the category to `mutedCategories`), or customize `bubbleScale`, `bubbleOpacity`, `maxVisibleBubbles`, and `highContrast` in `mcaconversations-client.toml`.
- **Spoken-line bubbles (`spokenLineBubbles = false`)**: Optional client toggle (also in the `P` settings pane) that temporarily shows up to 3 lines of a villager's typed-chat message in their overhead bubble (`spokenLineTicks = 120` / 6 seconds).
