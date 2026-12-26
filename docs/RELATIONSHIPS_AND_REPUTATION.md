# Relationships, reputation, and crime

In **MCA: Conversations**, hearts remain MCA Reborn's single visible number — no extra stat bars or raw persuasion percentages appear on screen. Underneath, villagers track lived familiarity, hidden dispositions, family perspectives, short-lived moods, and (when optional add-ons are installed) public reputation and legal standing.

---

## Relationship bands: lived friendship

Since `1.8.0`, how close a villager treats you depends on **separate days of real conversation** and **familiarity**, not hearts alone. Handing someone a stack of gifts on day one earns gratitude, not instant intimacy.

| Band | Default Requirements | What It Changes |
|---|---|---|
| `stranger` | Default for anyone you have not built time with | Villager does not know your name (`%1$s` withheld), greets briefly (`chatmode.hail.stranger`), and keeps personal topics guarded |
| `acquaintance` | Familiarity `8+` and real exchanges on **`2` separate days** (hearts may be `0`) | Recognizes you as a regular; may use your name in greetings |
| `friend` | `60+` hearts, familiarity `20+`, **`4` separate days**, and trust ≥ personality resting baseline | Warmer greetings, higher greeting frequency, personal topics open more readily |
| `confidant` | `80+` hearts, familiarity `40+`, **`8` separate days**, and trust ≥ baseline + `10` | Deepest personal topics, secrets, and confidant greetings (delivered privately) |
| `partner` | Married to this player | Unlocks the **Us** spouse branch (`firstmet`, `happy`, `future`, `worries`) and spouse greetings; counts as at least `confidant` for depth gates |
| `family` | Player is this villager's parent, child, or sibling in MCA's family tree | Unlocks perspective-aware **Family** topics (`ask_parent`, `checkin_child`, `memories`) and family greetings; counts as at least `confidant` |
| `tense` | Negative hearts, or an unrepaired conversational rupture | Guarded greetings (no wave, no name), restricted trust routes until repaired |
| `hostile` | `-50` hearts or lower | Cold brush-offs (`chatmode.hail_cold`), no waving, minimal greeting chance (`×0.1`) |

### What counts as a "contact day"

A **contact day** advances (at most once per in-game day per villager–player pair) only when you:
- Receive a real reply to a Conversations question or catalog starter (in GUI or Chat Mode), **or**
- Give a gift that the villager accepts (including MCA special-case gifts such as rings, bouquets, cakes, or divorce papers, and explicitly promised everyday supply items fulfilled via `CommitmentObserver` in `2.1.2+`).

Social villager interactions (`trade`, `hire`, `adopt`, `apologize`, `divorce`, etc.) also register the villager as a known contact in your Social Journal (`2.1.2+`), while merely opening the hub, browsing categories, pressing Back, passing greetings, or keeping a window open do **not** farm contact days.

### Existing worlds and upgrades

When `legacyRelationshipMigration = true` (default), if you add MCA: Conversations to an older MCA save or upgrade a world from before `1.8.0`, any villager who already has positive hearts with you or is family keeps an appropriate relationship band once at your first exchange — so old friends and spouses do not suddenly treat you like a stranger. Brand-new worlds never import legacy bands.

---

## Hidden disposition vector

For each `(villager, player)` pair, the server tracks six internal axes in `data/mcaconversations_dispositions.dat` (governed by `[rpg]`):

| Axis | Range | Drift Half-Life | What Moves It |
|---|---|---|---|
| `trust` | `-100..100` | ~7 MC days (`168,000` ticks) | Confiding, kept promises; lost quickly through betrayal or boundary-pushing |
| `respect` | `-100..100` | ~5 MC days (`120,000` ticks) | Candor, competence, standing your ground |
| `warmth` | `-100..100` | ~4 MC days (`96,000` ticks) | Kindness, empathy, company, comfort |
| `attraction` | `-100..100` | ~5 MC days (`120,000` ticks) | **Romance-gated**: strictly unreadable and unmodifiable unless the villager is an adult eligible for romance with this player |
| `tension` | `0..100` | ~2 MC days (`48,000` ticks) | Recent friction or dismissiveness; fades so one bad exchange is not permanent |
| `familiarity` | `0..100` | Never decays | Slow, time-earned shared history |

- **Personal baselines**: Each personality starts at its own resting baseline (from `interiority/personalities.json`) and naturally drifts back toward it over days unless `dispositionDecayMultiplier = 0.0`.
- **Anti-farming**: Each axis is capped at `dispositionDailyAxisCap` (`8` points per MC day), and repeating the same topic on the same day decays (`full -> half -> quarter -> nothing`, losses included).
- **Optional fallback**: Setting `enableDispositions = false` reverts all checks to a hearts-only formula while keeping MCA's economy intact.

---

## Four-tier dialogue checks

Deep and high-stakes stances (such as challenging a villager's fears or probing a guarded subject) resolve through deterministic **dialogue checks** (`conversations_check`). The server calculates a score from:

```text
score = decayed disposition axis       (or hearts/2 capped ±50 if dispositions are off)
      + hearts / 4                     (capped ±25)
      + mood adjustment                (e.g., depressed -12, grieving -12, annoyed -8, grateful +4, smitten +6, overjoyed +6)
      + personality stance bias        (clamped ±12)
      + Townstead context fit          (when installed; clamped to maxCheckFit = 8)
      + seeded roll                    (-10..+10)
```

That score compares against the stance's difficulty to produce four possible outcomes:

- **Crit** (`difficulty + 15` or higher): Opens the villager up further than expected.
- **Success** (`difficulty` or higher): Lands as intended.
- **Partial** (`difficulty - 15` to `difficulty - 1`): Half-lands with a mixed or cautious answer.
- **Rebuff** (below `difficulty - 15`): Misfires in character and exits gracefully (sometimes adding a little tension).

Because the roll is **seeded** from the villager UUID, player UUID, check ID, arc stage, and a half-day time bucket, closing and reopening the menu **never rerolls** a failed check — come back on a later day or build more trust first. Server admins can collapse checks to binary (`enableCheckTiers = false`) or single-outcome fallbacks (`enableChecks = false`).

---

## Passing moods

Recent events leave temporary mood flags on villagers (`[states]`, enabled via `enableStates = true`):

| Mood Flag | Trigger | Default Duration | Scope |
|---|---|---|---|
| `grateful` | Accepted gift from player | 1 MC day (`24,000` ticks) | Per player |
| `smitten` | Accepted gift while at `stateSmittenMinHearts` (`100+` hearts) | 1 MC day (`24,000` ticks) | Per player |
| `proud` | Completed an **MCA: Quests** quest for this villager | 1 MC day (`24,000` ticks) | Per player |
| `annoyed` | Struck by player or insulted in Chat Mode | 0.5 MC day (`12,000` ticks) | Per player |
| `grieving` | A death occurred in this village | 2 MC days (`48,000` ticks) | Village-wide |
| `elated` | A birth or marriage occurred in this village | 1 MC day (`24,000` ticks) | Village-wide |

Gift gratitude also remembers up to `giftMemoryPerPlayerCap` (`16`) recent accepted gifts per player so villagers can refer to the item by name (`last_gift_item`).

---

## Ruptures, boundaries, and family perspectives

- **Permanent topic scars & ruptures**: Pressing a villager after they have already set a firm boundary (for instance in `fears`) leaves a lasting mark. The topic opens warily afterward until you make an honest apology — and even a sincere apology clears the air without buying back lost hearts.
- **Authoritative boundary**: MCA Reborn remains authoritative over numeric hearts, marriage, engagement, promise ribbons, and blood relations.
- **Role-locked family conversations**: `checkin_child` is offered only when **you are the villager's parent** (`player_role: "parent"`), `ask_parent` only when **you are their child** (`player_role: "child"`), and `their_children` only when the speaker actually has children in MCA's family tree. Child, teen, and adult voices match the speaker's actual age.

---

## 2.0.0+ Living social world: 10-axis bonds, emotions, conflict, ambitions, and NPC network

*(Available on **Forge 1.20.1 `2.0.0+`** and **NeoForge 1.21.1 `2.0.0+`**.)*

Alongside the 6-axis `1.x` disposition vector above, `2.0.0+` adds a multidimensional social layer scaled by `[social20] relationshipProgressionMultiplier`:

### 10-axis `RelationshipRecord`, 17 coexisting roles, and 7 courtship stages

Stored in `data/mcaconversations_relationships_v2.dat` (`RelationshipSavedData`), each `(villager, player)` pair tracks **10 continuous dimensions** (`RelationshipDimension`):

| Dimension | Range | Meaning |
|---|---|---|
| `familiarity` | `0.0..1.0` | Shared history and frequency of contact |
| `trust` | `-1.0..1.0` | Confidence in promises and personal confidences |
| `respect` | `-1.0..1.0` | Standing, competence, and candor |
| `affection` | `-1.0..1.0` | Personal fondness and warmth |
| `professional_confidence` | `0.0..1.0` | Vocational competence and trade trust |
| `gratitude` | `0.0..1.0` | Appreciation for help, gifts, and rescue |
| `resentment` | `0.0..1.0` | Accumulated unresolved hurt or grievance |
| `rivalry` | `0.0..1.0` | Competitive friction |
| `romantic_interest` | `0.0..1.0` | Strictly gated through `McaCompat.isRomanceEligible` (eligible adult NPCs) **and** explicit romantic actions only |
| `reliability` | `0.0..1.0` | Follow-through on accepted commitments and invitations |

Each pair can hold **multiple coexisting `RelationshipRole`s** simultaneously across **`17` roles** (`stranger`, `acquaintance`, `neighbor`, `friend`, `close_friend`, `confidant`, `rival`, `mentor`, `apprentice`, `colleague`, `business_associate`, `employer`, `employee`, `family_member`, `romantic_partner`, `former_partner`, `adversary`) plus **`7` `CourtshipStage`s** (`none`, `interested`, `courting`, `promised`, `engaged`, `partnered`, `former_partner`). Friendship is a complete end-state path and **never** auto-promotes into romance.

- **Negative-heart & resentment demotion (`2.1.2+`)**: When hearts drop negative or resentment climbs, positive roles (`acquaintance`, `friend`, etc.) demote cleanly and negative standing promotes `rival` / `adversary` so hostile villagers never appear as friends in the Social Journal.
- **Anti-grind protection (`RelationshipRecord.computeGainMultiplier`)**: Repeated daily gains decay after `3` and `6` daily gains (`1.0` → `0.50` → `0.15`), immediate category repetition is scaled by `0.35x`, and fresh daily categories (`varietyMask`) earn a `1.15x` variety bonus (capped at `1.20x`).

### 14-state half-life `EmotionEngine`

Stored lazily in `data/mcaconversations_emotions.dat` (`EmotionSavedData`), villagers evaluate active emotional causes on demand without per-tick global entity scans. Mundane days settle calmly to `contentment` (`0.20F`). Each `EmotionalState` decays exponentially by its half-life (scaled by `[social20] emotionDecayMultiplier`):

| Emotion | Valence | Half-Life (MC Days) | Notes / Syncing |
|---|---|---|---|
| `happiness` | Positive | `1.5` | Syncs to `StateTracker` (`ELATED`) |
| `excitement` | Positive | `0.75` | Syncs to `StateTracker` (`ELATED`) |
| `contentment` | Positive | `2.0` | Resting baseline on calm days |
| `pride` | Positive | `2.0` | Syncs to `StateTracker` (`PROUD`) |
| `relief` | Positive | `1.0` | Syncs to `StateTracker` (`ELATED`); triggered on reconciliation |
| `anticipation` | Neutral | `1.5` | Upcoming outings and invitations |
| `fatigue` | Negative | `0.75` | Exhaustion context |
| `stress` | Negative | `1.25` | Syncs to `StateTracker` (`ANNOYED`) |
| `frustration` | Negative | `1.0` | Syncs to `StateTracker` (`ANNOYED`) |
| `concern` | Negative | `1.5` | Also reads live low villager health (`< 50%`) |
| `grief` | Negative | `5.0` | Syncs to `StateTracker` (`GRIEVING`) & MCA `mca:grief` (`0.85F`) |
| `embarrassment` | Negative | `0.5` | Short-lived social awkwardness |
| `loneliness` | Negative | `2.5` | Feeds `ASK_ADVICE` initiative when high |
| `fear` | Negative | `0.5` | Reads live MCA `isPanicking` (`0.90F`) |

### Cause-backed conflicts (`ConflictService`) & life ambitions (`AmbitionManager`)

- **`ConflictService`**: Conflicts require concrete causes (`ConflictSeverity`: `MINOR_DISAGREEMENT`, `BROKEN_PROMISE`, `BETRAYAL`, `CRIMINAL_OFFENSE`); passive hostility drift never occurs. Apologies run through `ConflictService.evaluateApologyPure` (or `/conversations journal apologize` within `5` blocks, factoring personality `conflictDeescalation`, resentment, max severity, affection, and `withRestitution`), returning `RECONCILED`, `ACKNOWLEDGED_STILL_HURT`, or `REFUSED` (for uncompensated severe breaches).
- **`AmbitionManager`**: Stores per-villager aspirations in `data/mcaconversations_ambitions.dat` across `13` `AmbitionKind`s (`learn_profession`, `establish_business`, `seek_apprentice`, `save_for_home`, `improve_workshop`, `form_friendships`, `travel_settlement`, `pursue_religion`, `learn_magic`, `raise_family`, `retire`, `find_successor`, `reconnect_relatives`). Aspirations remain strictly separated from simulation reality: `Stage.WORLD_CONFIRMED_REALIZED` can only be set by `markWorldConfirmedRealized` with a non-blank verified proof string from an authoritative mod/simulation.

### Sparse NPC-to-NPC graph (`SocialNetworkSavedData` & `NpcSocialPulse`)

`data/mcaconversations_social_network.dat` stores normalized edges (`villagerA <= villagerB`) capped strictly at **`12` soft / `24` hard edges** per NPC (`SocialBudgets`). When `[social20] enableNpcToNpcRelationships = true`, `NpcSocialPulse` advances nearby loaded settlement bonds every `200` ticks in bounded batches of **`8` NPCs per sweep** without ever creating an all-pairs matrix or loading unloaded chunks.

---

## Reputation and crime awareness

### MCA: Reputation (`0.2+` / `0.6.0+` / `0.7.3`)

When **MCA: Reputation** is installed (optional):
- **Public standing, six-audience summaries & greetings**: Even if a villager has never met you personally, a positive community respect bias earns a courteous `respected_stranger` greeting without claiming personal friendship. In `2.1.2+`, `SixAudienceStandingResolver` combines MCA village reputation, relationships, and installed companion mods into live **Standing** tab summaries (**Commons**, **Guild**, **Merchant**, **Guard**, **Civic**, **Faith**) in your Social Journal.
- **Public profiles & facets (`0.6.0+`)**: In topics like **What do folks say about me?** (`standing`), villagers can remark on your recognition tier (`unknown`, `noticed`, `recognized`, `well_known`, `renowned`, `famous`) and up to three observed facets (`reliability`, `bravery`, `compassion`, `lawfulness`, `generosity`, `mercy`, `violence`). Everything is filtered through what **that individual villager** has actually heard — villagers never pretend to know deeds that have not reached them.
- **Deduplicated apologies**: Making amends (`conversations_reputation_signal`) binds to the exact decision and known grievance, so repeating the same apology across several villagers does not stack extra reputation payouts, and a fuller apology supersedes a partial one.

### MCA: Crime (`[0.7,)`, verified on `1.0.6`)

When **MCA: Crime** is installed (optional, `enableCrime = true`):
- Villagers read your legal status (`crime.wanted`, `crime.band` as `lawful` / `neutral` / `outlaw`, `crime.jailed`, and heat) and distinguish between ordinary citizens and law-enforcement villagers (`crime.speaker_is_law` for guards and archers), surfacing live lawful/criminal options in the `CINEMATIC` **Crime** category.
- Guards deliver challenges in their own MCA personality voice.
- Villagers identified by MCA: Crime as witnesses to an offense record a permanent player-scoped memory (`mcaconversations.crime.saw.<crime_id>`) so later dialogue can reflect what they saw.
