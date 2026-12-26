# MCA: Conversations — Datapack & Dialogue JSON Reference

Conversations's dialogue is ordinary MCA Reborn dialogue JSON, loaded by MCA itself from
`data/<any-namespace>/dialogues/<question>.json`. Datapack authors can extend or override it, and
can use this mod's custom conditions/actions in their own packs. Everything below is verified
against the packaged MCA Reborn jars — 7.7.0-beta.2 (the build this mod is compiled against)
and 7.6.20 (still supported at runtime).

## How MCA loads dialogue (the parts that matter)

- Every `data/*/dialogues/<name>.json` containing an `"answers"` array is loaded; the **question
  name is the file basename** (namespace-independent, so new questions should carry a unique
  prefix — this mod uses `conversations.*`).
- If two packs define the same question name, their **answers lists merge** (both sets of answers
  kept). Top-level flags (`auto`, `silent`) come from whichever file loads last — extension files
  must mirror the original's flags (our `main.json` carries `"silent": true` to match MCA's).
- Answer buttons label from lang key `dialogue.<question>.<answer>`; question prompts from
  `dialogue.<question>`; said lines from `dialogue.<say-key>`, all supporting random `/1`, `/2`, …
  variants (client-side pooling) and per-personality overlay namespaces
  (`assets/mca_dialogue_<personality>/lang/`).
- **Personality overlay keys MUST be prefixed with the personality id**, e.g.
  `odd.dialogue.conversations`, never `dialogue.conversations`. MCA's client resolver
  (`DialogueType.applyFallback` → `getPrefixedPhrase`) only ever looks up
  `<personality>.[<dialogueType>.]<key>`, so an unprefixed key is never treated as a personality
  line. Worse, Minecraft translation keys are **global across asset namespaces**: unprefixed keys in
  several overlays collide, and whichever resource pack loads last silently becomes every villager's
  voice. The base fallback pool in `assets/mca_dialogue/lang/` stays unprefixed — that is what the
  prefixed keys fall back to.
- Per-personality dialogue is gated client-side by `MCAClient.useExpandedPersonalityTranslations()`:
  off when an `MCAVoices` pack is active, when online TTS is enabled, or when the language is
  outside MCA's list. This mod widens the **language** part only for locales it ships complete
  personality overlays for (`en_us`, `pt_br`, `pt_pt` in `OverlayLocales.WITH_PERSONALITY_OVERLAYS`), and
  scopes that widening strictly to keys covered by those overlays (`DialogueTypeOverlayScopeMixin` /
  `DialogueTypeGatedOverlayScopeMixin` via `OverlayLocales.activeKeyHasOverlay()`), so native MCA
  dialogue falls back to base translations cleanly while shipped overlays work for all three locales.
  Add-on packs registering custom personalities can expose overlay prefixes via
  `OverlayLocales.registerOverlayPrefix(String)`.
- Within a result, each entry of `"conditions"` contributes `chance × conditionValue` to the
  result's score on top of `baseChance`; unknown condition keys are skipped with a log warning.
  Multiple condition keys inside one `{...}` entry are ANDed.
- **Negative sinks are the reliable gate**: a condition like
  `{"chance": -1000, "hearts_max": 24}` kills a result outright when hearts ≤ 24.
- **MCA parses condition values strictly at load, with NO error containment.** An invalid enum
  value (e.g. a bad `current_chore`) throws out of `Dialogues.apply` and **crashes the game during
  world creation / any datapack reload**. Valid values (MCA 7.6.26):
  - `current_chore`: `none, prospect, harvest, chop, hunt, fish`
  - `mood`: `depressed, sad, unhappy, passive, fine, happy, overjoyed` (string-compared — a bad
    value silently never matches rather than crashing)
  - `age_group`: `baby, toddler, child, teen, adult` · `rank`: `outlaw, peasant, merchant, noble,
    mayor, monarch`
  - **`personality`: do not use MCA's native condition.** MCA 7.7 renamed four personalities and
    turned `athletic` into a trait, and the native parser throws on an id the running MCA does not
    know — which aborts the datapack reload and the world load. Any single value is therefore a
    crash on one MCA version or the other. Use this mod's parse-safe **`conversations_personality`**
    instead: it never throws, and it resolves legacy ids to their successors so one authored value
    works on both. Accepts a string or an array.
    Canonical (MCA 7.7): `confident, peppy, friendly, flirty, playful, gloomy, sensitive, greedy,
    odd, crabby, extroverted, introverted, relaxed, anxious, peaceful, upbeat`.
    Legacy ids that still resolve: `witty`→`upbeat`, `shy`→`introverted`, `lazy`→`relaxed`,
    `grumpy`→`crabby`; `athletic` matches only itself (MCA 7.6 worlds).
  This mod's own `conversations_*` keys are **parse-safe**: malformed JSON logs an ERROR and the entry
  degrades to a no-op action / never-matching condition instead of crashing the reload.

### Three engine rules that decide how you author a result (verified in 7.6.20 and 7.7.0-beta.2)

These are not obvious from the JSON, and getting any of them wrong produces content that looks fine
and behaves strangely. All three are enforced by `ConversationGraphLintTest`.

1. **Actions run in JSON key order, and `say` must come after `next`.** The interact screen holds one
   speech slot and `setLastPhrase` *replaces* it. The `next` action writes the destination question's
   prompt into that slot; a `say` authored **before** `next` is therefore overwritten and the player
   never reads it. The order to write is: state actions (`conversations_session`,
   `conversations_progress_apply`, `conversations_affection_apply`, `conversations_disposition_apply`,
   `conversations_record`, `remember`) → `next` → `say`. A corollary: a question's own
   `dialogue.<question>` prompt is a **fallback**, shown only when a result arrives with no line of
   its own.

2. **When every result of an answer scores ≤ 0, MCA picks the LAST one.** `Dialogues.selectAnswer`
   walks the results subtracting each clamped weight and breaks when the running total goes negative;
   if nothing has positive weight the loop simply runs off the end. So the final element of a
   `results` array is the implicit safety net — put the fallback there, never first.

3. **An `auto` question must have exactly one answer.** `Actions.next` calls `getRandomAnswer()` on an
   auto question, and answers *merge across datapacks*, so a second answer turns the node into a coin
   flip that a third-party pack can introduce without touching your file.

## MCA's LongTermMemory (what `memory`/`remember` really do)

MCA stores an **expiry game-time** per memory id, per villager:

- `"remember": {"id": X, "var": "player"}` → remembered ~forever.
- `"remember": {"id": X, "var": "player", "time": 48000}` → expires 48000 ticks (2 MC days) later.
- `"var": "player"` suffixes the id with `.<playerUuid>` (per-player scoping).
- The `memory` **condition** computes `clamp(ticksRemaining / dividend + add, 0, max)`
  (defaults `1 / 0 / 1`), which yields two clean idioms:

| Idiom | JSON | Value |
|---|---|---|
| **has** (unexpired memory exists) | `{"memory": {"id": X, "var": "player"}}` | 1 |
| **lacks** (missing or expired) | `{"memory": {"id": X, "var": "player", "dividend": -1.0, "add": 1.0}}` | 1 |

Conversations's per-topic grammar combines them: a permanent `mcaconversations.topic.<t>` flag ("ever
asked"), an expiring `mcaconversations.cooldown.<t>` flag ("asked recently"), and results for
first-time / asked-again / revisit built from has/lacks gates plus negative sinks.

**Memory id namespace** (all ids this mod writes): `mcaconversations.topic.*`, `mcaconversations.cooldown.*`,
`mcaconversations.state.*` (`grateful`, `smitten`, `proud`, `annoyed` — player-scoped; `grieving`, `elated`
— ambient/unscoped), `mcaconversations.unlock.*` (`opened_up`, `confided`), `mcaconversations.greet.today`,
`mcaconversations.gossip.<eventUuid>`, `mcaconversations.quest.done.*` / `mcaconversations.quest.failed.*`.
Third-party packs building on these flags may read them freely; write your own ids under your own prefix.

**Conversation states** are short-lived moods left by an event, gated with a plain `memory` condition —
`{"memory": {"id": "mcaconversations.state.grieving"}}` (ambient) or `{"memory": {"id":
"mcaconversations.state.proud", "var": "player"}}` (player-scoped). They are set by: gifts (`grateful`,
`smitten`), player strikes (`annoyed`), quest complete/fail (`proud`/`annoyed`, needs MCA: Quests), and
village death/birth/marriage (`grieving`/`elated`). Durations are configurable; requires `enableStates`.

## Custom conditions (usable in any dialogue/gift JSON once this mod is installed)

| Key | Value | Meaning |
|---|---|---|
| `conversations_enabled` | any closed `FeatureId` name (31 total — see list below) | 1 when that config feature is on, else 0 |
| `conversations_disabled` | same | inverse — pair with a large negative `chance` as a kill-switch |
| `conversations_gossip` | `{"types": ["marriage","divorce","death","birth","arrival","departure","quest","coronation","royal_marriage","royal_birth","royal_death","appointment","disgrace","war","peace","alliance","capital_founded","court_news","outlaw_surrendered","outlaw_redeemed","surrender_betrayed"]?, "max_age": <ticks>?}` | 1 when the villager's home village has an event matching the filter that this villager hasn't told this player (defaults: all types, 72000 ticks) |
| `conversations_weather` | `{"is": "clear" \| "rain" \| "storm"}` | 1 when the current sky in the villager's level matches (storm outranks rain outranks clear); 0 when `enableWeatherLines` is off |
| `conversations_season` | `{"is": "spring" \| "summer" \| "autumn" \| "winter"}` | 1 when the current season matches — read from Serene Seasons if installed, else the calendar season from the world day; 0 when `enableSeasonLines` is off |
| `conversations_holiday` | `{"is": "spring_bloom" \| "midsummer" \| "harvest_festival" \| "midwinter" \| "none"}` | 1 when the current calendar festival matches (`none` = an ordinary day); 0 when `enableHolidayLines` is off |
| `conversations_personality` | `"odd"` or `["odd","playful"]` | 1 when the villager's personality is one of these. **Use this instead of MCA's native `personality`** — that one throws on an id the running MCA does not know and takes the datapack reload (and world load) down with it. This one never throws, and resolves 7.6 ids to their 7.7 successors so one authored value works on both MCA versions |
| `conversations_disposition` | `{"axis": "trust" \| "respect" \| "warmth" \| "attraction" \| "tension" \| "familiarity", "min"?, "max"?}` | 1 while the decayed disposition axis lies in the inclusive range (bounds default to the axis limits). **Never matches** when `enableDispositions` is off (author a fallback result) or on `attraction` for a romance-ineligible target |
| `conversations_session` | `{"topic"?: "day", "branch"?: "rough"}` | 1 while the live session is inside that topic and/or branch. Lets sibling branches share one node instead of duplicating the branch into the node name |
| `conversations_budget` | `{"axis": "positive"\|"negative"\|"repeats", "min"?, "max"?, "decision"?}` | 1 while today's affection ledger for this villager and player is in range. `repeats` counts one decision and requires `decision`; the other two are daily totals and must not name one |
| `conversations_check` | `{"id": "<topic.stance>", "tier": "crit" \| "success" \| "partial" \| "rebuff", "axis", "difficulty": 0–100, "stance"?, "arc"?}` | 1 when the seeded check resolver lands on this result's declared tier — see *Dialogue checks* below. All tier results of a stance share id/axis/difficulty/stance/arc. Optional `stance` names a stance family so the villager's interiority profile can make that kind of remark land better or worse on them; optional `arc` names the ordered progression the check belongs to, so the seeded roll changes when the relationship genuinely moves on |
| `conversations_progress` | `{"arc","min"?,"max"?}` / `{"milestone","has"?}` / `{"exclusive","is"}` | 1 when the durable ledger agrees: arc stage in range, milestone set (or deliberately absent with `"has": false`), or this side of an exclusive choice taken (`"is": "none"` for undecided). Exactly one of the three keys |
| `conversations_reputation` | `{"min"?, "max"?, "min_tier"?, "max_tier"?, "has_title"?}` | 1 when the player's public standing with this villager's village satisfies every stated bound. Needs MCA: Reputation; 0 without it |
| `conversations_reputation_incident` | `{"types"?, "statuses"?, "tags"?, "known_to_speaker"?, "max_age"?}` | 1 when a matching deed exists in that village's ledger — and, with `known_to_speaker`, only when *this* villager knows of it. Needs MCA: Reputation; 0 without it |
| `conversations_reputation_profile` | `{"scope"?, "recognition"?, "facets"?, "allow_partial_history"?}` | 1 when the player's **public profile** satisfies every clause: what they are known for, and how widely. Needs MCA: Reputation 0.6.0 with profiles enabled and profile content published; 0 otherwise. See below |
| `conversations_kingdom` | a kingdom gate object | 1 when the gate passes for this villager and player. Branch-level: lets a common topic say something different to, or about, one kingdom without hiding the topic. Needs MCA: Kingdoms; see *Kingdom gates and civic contacts* below |
| `conversations_family` | `{"has": "children" \| "parents" \| "siblings"}` | 1 when MCA's family tree records at least one such relative of the villager, loaded or not. About the speaker's own family, whoever the player is; 0 when the tree cannot be read. Since 1.8.0 |
| `conversations_mobcompat` | `true` / `false`, `"<species>"`, or `{ "present"?, "species"?, "subrole"?, "standing"?, "hostile_role"?, "native_trader"?, "aquatic"?, "subterranean"?, "surrender_stage"?, "surrender_cause"?, "ever_surrendered"?, "redeemed"?, "min_betrayals"?, "max_betrayals"?, "triggering_player_only"?, "not"? }` | 1 when the speaking entity matches the MCA: Mob Compatibility profile & `0.4.1+` surrender/redemption filters; 0 when MobCompat is absent or does not match |

`conversations_enabled`/`conversations_disabled` resolve through one closed registry, `FeatureId`
(`src/main/java/dev/otectus/mcaconversations/FeatureId.java`) — `topics`, `states`, `templates`,
`gossip`, `quests`, `crime`, `world`, `seasons`, `holidays`, `dispositions`, `checks`, `branching`,
`chat`, `townstead`, `expressions`, `attention`, `capitals`, `capital_topics`, `capital_news`,
`capital_diplomacy`, `dynamic`, `identity`, `episodes`, `history`, `social_opinions`,
`village_culture`, `group`, `mobcompat`, `mobcompat_topics`, `mobcompat_root`, `mobcompat_surrender`. Each constant may also carry
historical alias spellings that resolve to it; none of the current ids has one. **An id neither
`FeatureId.parse` nor an alias recognises is not "enabled" — it is an invalid reference.** Both
conditions score 0 on it (`compat/mca/ConversationsMcaRegistrar#parseFeature`), and the mistake is
reported once at WARN, naming the raw id (`McaConversationsConfig.warnUnknownFeature`, capped at 64
distinct unknown ids per run).

## Custom actions

| Key | Value | Effect |
|---|---|---|
| `conversations_record` | one `{"id", "var"?, "time"?}` or an array of them | extra `remember` writes (JSON keys can't repeat, so use this when a result needs several) |
| `conversations_say` | `{"phrase": "<key>", "vars": ["villager_name", ...]?}` | says `dialogue.<phrase>` in the dialogue screen with template args |
| `conversations_gossip_say` | `{"types"?, "max_age"?, "phrase_prefix"?}` | tells the next untold event (same query rules as the condition) using `dialogue.<prefix>.<type>` (default prefix `conversations.gossip`), then marks it told for this villager+player |
| `conversations_disposition_apply` | `{"topic": "<topic.stance>", "deltas": {"<axis>": ±N}}` | moves disposition axes through the farming guards (per-axis \|delta\| ≤ 10 at parse; per-day cap and same-day repeat diminishing at apply). No-op when `enableDispositions` is off; `attraction` deltas are dropped for romance-ineligible targets |
| `conversations_session` | `{"op": "begin"\|"branch"\|"end", "topic"?, "budget"?, "branch"?}` | frames a topic on the shared conversation session. `begin` resets the per-conversation heart budget (depth class from the catalog unless `budget` overrides it); `branch` records which way an opener went; `end` closes the topic. Carries no reward of its own |
| `conversations_affection_apply` | `{"decision": "<topic.stage.stance>", "delta": ±1..8, "budget"?, "policy"?}` | **the only way branching content may move hearts.** See below |
| `conversations_progress_apply` | one object or an array of `{"arc",…}` / `{"milestone"}` / `{"exclusive","member"}` | moves durable narrative state. See below |
| `conversations_reputation_signal` | `{"incident", "decision"?, "visibility"?, "binds"?, "bind_types"?, "bind_max_age"?, "supersedes"?, "supersede_window"?}` | records an authored conversation outcome as a public deed in MCA: Reputation, exactly once. No-op without that mod. See below |
| `conversations_civic` | `"introduction"` or `"commissions"` | asks MCA: Kingdoms, on behalf of this player and through this villager, for a guild introduction or the guild's commissions, and tells only this player the reason Kingdoms gives. Kingdoms re-checks everything itself. See *Kingdom gates and civic contacts* below |
| `conversations_realm` | `"petition:<kind>"`, `"redeem_favor:<kind>"`, `"audience"` or `"accept_job"` | *(1.8.4)* asks MCA: Kingdoms, for this player and through this villager, to run one realm action, keyed per player, villager, action and day. The player is told Kingdoms' reason, and a returned commitment is remembered as a `kingdoms_commitment` promise. As a **condition**, `{"action": …}`, `{"court": true}`, `{"role": "ruler"\|"official"\|"resident"}` or `{"favour": true}`; it scores 0 without MCA: Kingdoms |
| `conversations_expression` | `"<semantic>"`, `"<ns:profile>"`, `{"semantic": …}` or `{"profile": …}` (exactly one) | *(1.8.3)* asks for a native gesture on this reply. Recorded only, first request wins, and it plays when the reply's line is delivered. Ignored outside a reply. See *Gestures and attention signals* below |
| `conversations_open_attention` | `true` | *(1.8.3)* opens the conversation the villager's current attention signal routes to, or says `dialogue.conversations.attention.stale` when there no longer is one. Only the bundled `attention` hub answer needs it |
| `conversations_mobcompat_redeem` | `true` | Calls `MobCompatibilityAPI.redeemFromDialogue` to redeem a calmly surrendered MobCompat `0.4.1+` character atomically inside dialogue (consuming the configured redemption item on commit and speaking missing-item / retaliating / unavailable feedback when refused) |

### Branching conversations (v1.1.0)

A converted topic stops being one click that pays out and becomes a short authored exchange: the
villager answers, **you** choose what to say back, and your reply is what moves hearts. Three pieces
of vocabulary do the work, and the runtime guards them so authored content cannot create an exploit
by accident.

**`conversations_affection_apply` — the only guarded route to a heart change.**

```json
"conversations_affection_apply": {
  "decision": "day.rough.empathize",
  "delta": 1,
  "budget": "quick",
  "policy": "daily_repeat"
}
```

- `decision` is a **stable id** that keys anti-farming, debug output and tests. Never reuse one for a
  semantically different choice; lint rejects the same id on two unrelated answers.
- `delta` is clamped to ±8 at parse.
- `budget` is the depth class whose per-conversation cap applies — `quick` (+2/−3), `standard`
  (+4/−5), `deep`/`relationship` (+8/−10), `service` (+2/−2). Omit it and the live session's class
  (from the catalog) is used.
- `policy` is `daily_repeat` (full → half → nothing for a repeat of the same decision the same day),
  `once_per_day`, or `once` (a milestone outcome, once ever). It defaults to `daily_repeat` so a pack
  that omits it still behaves safely; this mod's own lint requires it explicitly.

Every application runs: duplicate-transaction refusal → replay policy → per-conversation budget →
per-day budget → MCA's own `rewardHearts`. Note that MCA itself doubles a **negative** delta for a
`SENSITIVE` villager inside `rewardHearts`, after our caps — the budget bounds what the mod grants,
and MCA's personality rule may still amplify a granted loss.

**`conversations_progress_apply` — durable narrative state.** One object, or an array when a result
needs several (JSON keys cannot repeat):

```json
"conversations_progress_apply": [
  {"arc": "fears", "op": "advance", "to": 1},
  {"milestone": "fears.revelation"}
]
```

- `arc` with `op` `advance` / `regress` / `hold`. **An advance moves at most one stage per call**, and
  never past the `max_stage` the catalog declares — the runtime enforces both, not just lint.
- `milestone` fires exactly once, ever, for this villager and player.
- `exclusive` + `member` records one side of a mutually exclusive choice; the first side taken decides
  the group for good.

Expiring boundary and cooldown state needs no new action — `conversations_record` with a `time`
already does it.

**The conversation catalog** (`data/<namespace>/conversation_catalog/*.json`) is the machine-readable
claim that a topic exists. It is not a second dialogue engine; MCA's JSON stays authoritative. It
exists so lint can check that every shipped topic really became a conversation, and so arc, milestone
and exclusive ids are declared in exactly one place a typo cannot slip past.

Files merge in sorted resource-location order (`ConversationCatalogLoader`), so the result is the same
on every machine regardless of pack-stack iteration order. A topic id is meant to be declared in
exactly one place — a pack overrides a shipped topic by replacing that topic's file, not by redeclaring
the id in a second file — so a collision is reported as a warning naming both source files and the
file that actually won (last in sorted order), rather than silently picked by map order:

```json
{"topics": {"day": {
  "entry": {"question": "conversations.cat.chitchat", "answer": "day"},
  "depth": "quick",
  "return_question": "conversations.cat.chitchat",
  "ages": ["toddler", "child", "teen", "adult"],
  "required_stance_families": ["empathy", "curiosity", "practical_help", "dismissal", "exit"],
  "chat_required": true
}}}
```

`ages` is an allow-list from `conversation/AgeGroup.java`'s four authorable values — `toddler`,
`child`, `teen`, `adult` (`baby` and `unknown` exist in the enum for a runtime read but can never be
authored or satisfy an allow-list). It is enforced, together with the optional `kingdom_gate` and
`civic_contact` fields below, by one composite gate, `conversation/TopicGate`, on every entry path a
topic-carrying question/answer can reach: the dialogue screen's answer list (`mixin/QuestionMixin`),
a dialogue-screen submission (`mixin/InteractionDialogueMessageMixin`, alongside
`conversation/ConversationGuard`'s offer-replay checks), the numbered-choice packet
(`conversation/ChoiceSelectionService`), free-text chat matching and typed hub shortcuts
(`chat/GatePreview`, `chat/ChatModeDispatcher`), and the dynamic hub's slots (`hub/DynamicHub`).
Only entries the catalog knows are gated — an answer with no catalog row is left exactly as MCA
offered it. An unreadable villager age never satisfies the list.

A dialogue-screen submission is taken through this mod's own one-shot executor whenever its
question/answer pair is a catalog starter, whatever namespace the question belongs to — so a starter
merged into MCA's `greet` or into a pack's own category page (`pastimes.cat` in sample 02) cannot be
submitted past the gate by a crafted packet.

Two optional catalog fields restrict a topic by what an optional mod knows:

| Field | Value | Meaning |
|---|---|---|
| `kingdom_gate` | a kingdom gate object (see *Kingdom gates and civic contacts* below) | The starter is offered only while the gate passes for this villager and player. Needs MCA: Kingdoms; without it the topic is hidden unless the gate is an inline predicate with `"when_unknown": "allow"` |
| `civic_contact` | `true` | The starter is offered only when MCA: Kingdoms reports the villager in front of you as a civic contact visible to you. Without MCA: Kingdoms the topic never appears |
| `realm_contact` | `true` | *(1.8.4)* The starter is offered only when the villager in front of you serves an MCA: Kingdoms realm that hears you (you are no outlaw there). Without MCA: Kingdoms 0.4.0 the topic never appears |

A third optional field is about the player rather than a mod:

| Field | Value | Meaning |
|---|---|---|
| `repeatable` | `true` | Never hidden by the `topics.hideExhaustedTopics` server option. Set it on a topic whose lines come from what is happening now (news, weather, a check-in) rather than a story that can be told once. Without it, a topic disappears from a villager's list for a player once that pair has discussed it to the end: the villager answered at least one real reply inside the topic and the player then left through the dialogue rather than by closing the screen |

A topic pack under `src/content/topics/` declares all three at its top level; the generator mirrors them
into the topic's catalog row, and a malformed `kingdom_gate` fails generation and, in a datapack, is
refused at reload like any other malformed catalog entry, leaving the previous content in force.

Two more optional catalog fields (1.8.0) say whose family a topic is about. They are written in the
catalog row itself — the topic-pack generator does not mirror them — and `TopicGate` enforces them on
the same entry paths, beside the age allow-list:

| Field | Value | Meaning |
|---|---|---|
| `player_role` | `"parent"` \| `"child"` \| `"sibling"` \| `"spouse"` | What the **player** is to the speaker for this topic. The starter is offered only when MCA's family tree agrees: `checkin_child` is `parent` (the player checking in on their own child) and `ask_parent` is `child`. A pair whose roles cannot be read opens no such topic |
| `family` | `{"has": "children" \| "parents" \| "siblings"}` | Something the speaker's own family must include, whoever the player is. `their_children` needs `{"has": "children"}`. Read the same way as the `conversations_family` condition |

A `player_role` is also a promise about the lines. `FamilyPerspectiveTest` walks every `next` page
reachable from the topic's starter and fails the build when a reached beat's `context` declares a
different `player_role`, or when one line or page is reached from two perspectives. Each run writes
what it walked to `build/reports/conversations/family-perspective.md`.

Stance families are the shared vocabulary for *what kind of thing the player just said*: `empathy`,
`curiosity`, `candor`, `encouragement`, `practical_help`, `humor`, `respectful_disagreement`,
`self_disclosure`, `restraint`, `challenge`, `flirtation`, `dismissal`, `boundary_push`, `exit`.
Every topic must require `exit` — a node with no graceful way out fails lint.

**Interiority** (`data/<namespace>/interiority/*.json`) gives each personality resting disposition
baselines and a bias for or against each stance family. Baselines clamp to ±15 and stance bias to
±12, which is less than one check-tier margin: personality colours an outcome, it never decides one.
Profiles are per personality, so nothing is rolled or stored per villager.

```json
{"profiles": {"friendly": {
  "baselines":   {"warmth": 8, "trust": 4},
  "stance_bias": {"empathy": 8, "practical_help": 5, "dismissal": -10}
}}}
```

### Template variables (`conversations_say` / gossip lines)

MCA prepends the player's (spouse-aware) name as **`%1$s`** in every dialogue line; template vars
fill `%2$s`, `%3$s`, … in the order listed. Unresolvable vars fall back to neutral text
("someone", "the village", ...) — a line never breaks.

| Var | Resolves to |
|---|---|
| `villager_name` | the speaking villager's name |
| `spouse_name` | their spouse's name |
| `village_name` | their home village's name |
| `last_gift_item` | the display name of the last gift this player gave this villager |
| `time_of_day` | "this morning" / "today" / "this evening" / "tonight" |
| `profession_name` | the villager's localized profession display name (any mod's professions, client-side localized) |
| `weather` | "the clear sky" / "the rain" / "the storm" (current sky in the villager's level) |
| `season` | "spring" / "the height of summer" / "autumn" / "the depths of winter" (Serene Seasons if installed, else calendar) |
| `holiday` | "the spring bloom" / "midsummer" / "the harvest festival" / "midwinter" / "an ordinary day" |
| `capital_name` | the capital's name (the MCA village name of the village it is seated at) |
| `sovereign_name` | the reigning sovereign's name |
| `sovereign_title` | "King" or "Queen", by the sovereign's gender |
| `heir_name` | the named heir's name, or a neutral fallback when the succession is unsettled |
| `house_name` | the speaker's house name |
| `house_words` | the speaker's house words |
| `villager_title` | the speaker's own court title, localized (e.g. "Hand of the King"), or a neutral fallback when they have no office |
| `rival_capital_name` | a capital this one is at war with |
| `ally_capital_name` | a capital this one is allied with |
| `civic_organization` | the localized public name of the guild this villager is a contact for (MCA: Kingdoms), or "the guild" |
| `mobcompat_species_name` | the MobCompat character's localized species archetype name (`illager`, `witch`, `ribbit`, `dwarf`, `goblin`, `kobold`, `sea_dweller`, `wanderer`, `arcane`, `guard`, `recruit`, `worker`) |
| `mobcompat_role_title` | the character's localized sub-role title (`pillager`, `evoker`, `dwarf_king`, `kobold_pirate`, etc.) |
| `mobcompat_homeland` | the localized homeland/origin label for that species |
| `mobcompat_redemption_item` | localized display name of MobCompat `0.4.1+` `[surrender] redemptionItem` (`"Emerald"` by default) |
| `mobcompat_former_role` | localized former outlaw sub-role label for surrendered/redeemed MobCompat characters |

Gossip lines receive `%2$s` = subject A's name (e.g., a capital's village name), `%3$s` = subject B's name or event detail. For capital events: %3$s is the rendered chronicle line for court news; the new sovereign's or heir's name for coronations and royal births; for royal deaths the departed sovereign's name (or a chronicle line when the event came from the chronicle rather than the mourning-flag diff); a rival capital's name for wars and alliances. Empty only for deaths, births, arrivals, and departures (single-villager events not involving capitals).

### Capital context fields (MCA Capitals integration)

Available only when MCA Capitals is installed and the `[capitals]` master switch is on. Usable as condition fields in `conversations_context`: `{"field": "capital.name", "is": "..."}` etc.

| Field | Type | Values | Meaning |
|---|---|---|---|
| `capital.present` | boolean | — | Whether this villager belongs to a capital at all |
| `capital.name` | string | capital village name | The capital's name (its MCA village name) |
| `capital.state` | string | `pending`, `founded`, `active`, `unknown` | The capital's establishment state |
| `capital.title` | string | 22 lowercase title ids | This villager's court title, or none if they have no office |
| `capital.title_rank` | integer | 0–21 | Numeric rank of the title (for breadth comparisons) |
| `capital.office` | string | `none`, `master_of_laws`, `ambassador` | Special court offices held at this capital |
| `capital.crown_standing` | string | `friend`, `enemy`, `neutral`, `unknown` | This villager's standing with the crown |
| `capital.royal_household` | boolean | — | Whether this villager is part of the royal family |
| `capital.royal_guard` | boolean | — | Whether this villager is or was a royal guard |
| `capital.disgraced` | boolean | — | Whether this villager has been disgraced |
| `capital.house` | string | house name | The noble house this villager belongs to (if any) |
| `capital.house_tier` | string | `noble`, `great`, `royal` | The tier of their house |
| `capital.at_war` | boolean | — | Whether the capital is currently at war (only when diplomacy talk enabled) |
| `capital.allied` | boolean | — | Whether the capital has active alliances (only when diplomacy talk enabled) |
| `capital.mourning` | boolean | — | Whether the capital is mourning a death in the royal line |
| `capital.sovereign_is_player` | boolean | — | Whether some player (not necessarily this one) holds the throne |
| `capital.player_is_sovereign` | boolean | — | Whether the player in this conversation is the reigning sovereign |
| `capital.player_allegiance` | string | `same`, `foreign`, `none` | This villager's allegiance relative to the player's capital |
| `capital.heir_named` | boolean | — | Whether a clear heir has been designated |
| `capital.title_changed` | boolean | — | Whether this villager's title just changed (within `roleRemarkDays`) |
| `capital.previous_title` | string | former title id | The title they held before this one (when changed) |

### Public-profile conditions (MCA: Reputation 0.6.0)

A public profile is what a village can **say** about a player, which is a different question from how
much it likes them: `recognition` is how widely they are known, `facets` are what they are known for.
An infamous murderer and a revered hero can carry the same recognition, and recognition alone never
authorises familiarity — hearts, relationship bands and romance eligibility are untouched by anything
here.

```json
{
  "chance": 40,
  "conversations_reputation_profile": {
    "scope": "speaker",
    "recognition": { "min": 15, "max": 900, "min_tier": "recognized" },
    "facets": {
      "mcareputation:bravery": { "min": 10, "min_evidence": 1 },
      "mcareputation:violence": { "max": 0, "allow_unobserved": true }
    },
    "allow_partial_history": false
  }
}
```

| Key | Default | Meaning |
|---|---|---|
| `scope` | `speaker` | `speaker` asks what **this villager** knows the player for, filtered through what they have actually heard. `community` asks what the village as a whole can say |
| `recognition.min` / `recognition.max` | — | Inclusive bounds on the recognition value. `"max": 0` asks for a stranger with a provably clean record |
| `recognition.min_tier` | — | The lowest acceptable recognition tier id (MCA: Reputation ships `unknown`, `noticed`, `recognized`, `well_known`, `renowned`, `famous`) |
| `facets` | — | Up to sixteen facet clauses, keyed by facet id (MCA: Reputation ships `mcareputation:` `reliability`, `bravery`, `compassion`, `lawfulness`, `generosity`, `mercy`, `violence`). Each takes `min`, `max`, `min_evidence` and `allow_unobserved`; at least one of `min`/`max` is required |
| `facets.<id>.min_evidence` | `1` | How many live deeds must stand behind the value. A facet with nothing behind it describes nobody |
| `facets.<id>.allow_unobserved` | `false` | The named escape hatch for "no contrary evidence is known". Without it, a facet nobody has ever observed does **not** satisfy an upper bound |
| `allow_partial_history` | `false` | Whether a clause that depends on complete history may answer on a save whose history is not complete (an old world migrated into profiles). Clauses resting on an upper bound or on `allow_unobserved` are the ones this protects |

Semantics worth authoring against:

- **Every clause is ANDed**, and an unknown facet or tier id **fails closed**: a typo cannot open a
  gate.
- **"Cannot say" is not "no".** With MCA: Reputation absent, profiles switched off, no profile content
  published, a query the mod rejects, or — for `"scope": "speaker"` — a villager whose community
  cannot be resolved, the condition scores `0` so your own fallback branch runs. A speaker-scoped
  question is **never** answered from the village's profile.
- **A genuine zero is a real answer.** A villager who has heard nothing about the player scores `0` on
  a `min` clause because there is no evidence, not because the question failed.

### Reputation context fields (MCA: Reputation 0.6.0 profiles)

The same facts as plain context fields, usable in `conversations_context` and in a
`conversation_scenes/` condition: `{"field": "standing.speaker_known_for", "has": "mcareputation:bravery", "unknown": "fail"}`.
All three read UNAVAILABLE without MCA: Reputation or without its profile layer, so a scene gated on
one hides itself instead of firing on a false.

| Field | Type | Values | Meaning |
|---|---|---|---|
| `standing.speaker_knows_player` | boolean | — | Whether this villager knows of any public deed of the player's at all. The gate to open with |
| `standing.speaker_recognition_tier` | string | `unknown`, `noticed`, `recognized`, `well_known`, `renowned`, `famous` | The recognition tier this villager's own knowledge puts the player in; UNKNOWN when they know of nothing that would place them |
| `standing.speaker_known_for` | set of strings | facet ids, e.g. `mcareputation:bravery` | At most three facets this villager would describe the player by. Use `has` / `has_all` |

Two shipped scenes use them (`src/content/topics/standing.json`): `known_for_courage` and
`known_for_violence`, each gated on `standing.speaker_knows_player` plus one facet.

### `conversations_reputation_signal` (records a deed)

```json
{
  "conversations_reputation_signal": {
    "incident": "mcareputation:public_apology",
    "visibility": "village",
    "decision": "standing.amends.public_apology",
    "binds": "known_incident",
    "bind_types": ["mcareputation:villager_assaulted"],
    "bind_max_age": 168000,
    "supersedes": "standing.amends.grudging_apology",
    "supersede_window": 168000
  }
}
```

The action names an **incident definition** and never a score delta: how much an apology is worth is
MCA: Reputation's decision, not a pack's.

| Key | Default | Meaning |
|---|---|---|
| `incident` | required | The incident definition to record |
| `visibility` | the definition's own | MCA: Reputation's visibility name. A misspelling records nothing rather than inheriting the public default |
| `decision` | the incident id | The authored decision — the apology *stage*. Part of the deed's identity |
| `binds` | `none` | `known_incident` binds the deed to the exact eligible grievance **this villager knows about**, which is what makes one apology payable once while leaving a second, unrelated grievance addressable. With nothing eligible known, nothing is recorded |
| `bind_types` | any | Incident types eligible to be bound. Only valid alongside `binds` |
| `bind_max_age` | no limit | How far back, in ticks, an eligible incident may lie |
| `supersedes` | — | An earlier decision whose deed this one **replaces** rather than stacks on, so a fuller apology after a partial one totals one figure |
| `supersede_window` | `168000` | How far back, in ticks, the superseded deed may lie |

The deed's identity is `decision` plus the bound incident, and it deliberately does **not** name the
villager: repeating the same apology to a different resident is the same deed, and a replay after a
reconnect recovers the first answer instead of paying again.

### Kingdom gates and civic contacts (MCA: Kingdoms, optional)

MCA: Kingdoms (formerly Ultima Kingdoms) groups MCA villages into kingdoms and runs guilds with
appointed villager contacts. Conversations reads both through a reflection-only bridge
(`compat/KingdomBridge`, `compat/CivicBridge`, `compat/RealmBridge`); no Kingdoms class is ever
linked, which `NoKingdomsStaticLinkTest` enforces. MCA: Kingdoms remains entirely optional, and content
that does not ask about it is unaffected by whether it is installed.

**A kingdom gate** is the same object in three places: a catalog row's `kingdom_gate`, a topic pack's
top-level `kingdom_gate`, and the `conversations_kingdom` result condition. Its schema ships at
`assets/mcaconversations/schemas/kingdom_gate.schema.json`.

```json
{
  "subject": "giver_residence",
  "include": ["ultima_kingdoms:lunari"],
  "exclude": [],
  "when_unknown": "deny",
  "standing": { "scope": "effective", "min": 20 }
}
```

| Key | Default | Meaning |
|---|---|---|
| `subject` | `giver_residence` | Whose kingdom is asked about: `giver_residence` (where the villager lives — right for what a resident culturally knows), `giver_origin` (where they came from — heritage and homesickness), `giver_location`, `player_location`, or `explicit_settlement` |
| `include` / `exclude` | `[]` | Kingdom ids. An empty `include` admits every kingdom not excluded. Ids must be canonical resource ids and may not repeat |
| `when_unknown` | `deny` | What an unresolved answer means — a villager with no residence, a settlement whose kingdom was removed. `deny` keeps restricted content restricted; `allow` is the only way an inline gate can pass without MCA: Kingdoms installed at all |
| `settlement_id` | — | A settlement UUID. Required exactly when `subject` is `explicit_settlement` |
| `gate` | — | A named gate registered by MCA: Kingdoms, used **instead of** `subject`/`include`/`exclude`/`when_unknown`; mixing the two is refused |
| `standing` | — | Also require the player's standing, evaluated by Kingdoms' faction facade: `scope` (`local`, `faction`, `effective`, `either`, `both`; default `effective`), optional `kingdom`, and at least one of `min`/`max`. With a named `gate`, `standing.kingdom` is required |

Semantics worth authoring against:

- **Explicit restrictions fail closed.** Without MCA: Kingdoms, or with its gate API unbound, a
  gate passes only if it is an inline predicate with `"when_unknown": "allow"` and no `standing`. A
  call into Kingdoms that fails at runtime fails the gate whatever `when_unknown` says, and is logged
  once. A standing clause needs Kingdoms' faction facade; without it the clause fails.
- **Unknown fields and malformed ids are refused**, never ignored — a misspelled key cannot quietly
  turn a restricted topic into a global one.
- **Topic gate versus branch condition.** `kingdom_gate` hides a whole topic before it is offered, on
  every entry path. `conversations_kingdom` scores one result of a topic everybody can open. Use the
  first for "only Lunari residents talk about the moon festival", the second for "a Madera-born
  resident of Lunari talks differently about home".

**A civic contact** is a villager MCA: Kingdoms has appointed to speak for a guild. A topic marked
`"civic_contact": true` is offered only when Kingdoms reports the villager in front of you as a contact
**visible to you** — qualification, destinations and service effects stay Kingdoms'. The shipped
`guild_contact` topic (Village category, adults) is the reference: it explains what the guild can do
for you and dispatches a request, and it moves no hearts, dispositions or opinions, because a public
institutional qualification is not warmth.

In a topic pack, a reply takes `"civic_action": "introduction"` or `"commissions"`, which compiles to
the `conversations_civic` action. The action re-asks Ultima with the actual player and speaker, sends
**only that player** the reason Ultima returns, and never reads the destination Ultima chose: a guild's
private destination cannot reach dialogue state, chat, bystanders or generated text. With Ultima
absent the action replies `mcaconversations.civic.unavailable`.

Civic context fields, written only by `context/CivicContextSource`, all UNAVAILABLE without Ultima
Kingdoms. When Ultima is present and the speaker is not a contact, `civic.contact` is `false` and every
other field is UNKNOWN.

| Field | Type | Meaning |
|---|---|---|
| `civic.contact` | boolean | The speaker is a civic contact visible to this player |
| `civic.organization` | string | The guild's resource id |
| `civic.organization_name_key` | string | The translation key Ultima supplies for the guild's public name — never a settlement name |
| `civic.role` | string | The speaker's role in the guild |
| `civic.services_available` | boolean | Whether Ultima reports this contact's services as available right now |
| `civic.introduction_qualified` / `civic.commission_qualified` | boolean | Whether this player currently qualifies for each service |
| `civic.introduction_reasons` / `civic.commission_reasons` | list of strings | Ultima's reason keys for the current qualification answer (at most eight each) |
| `civic.state_revision` / `civic.policy_revision` | long | Ultima's revision counters, for scene conditions that must notice a change |

### MCA: Crime conditions and context fields (MCA: Crime, optional, 1.8.0)

Four conditions that score 1 when MCA: Crime is installed, `enableCrime` is on and the player's legal
state matches, and 0 otherwise — so a pack written for the full suite still loads without Crime and
its fallback branch fires:

| Condition | Arguments | Meaning |
|---|---|---|
| `conversations_crime_wanted` | `{"wanted": true}` (default `true`) | MCA: Crime holds a warrant on the player (or, with `false`, does not). |
| `conversations_crime_band` | `{"band": "outlaw"}` — one of `lawful`, `neutral`, `outlaw`; required | The player's band, in the legal words rather than Crime's colours. |
| `conversations_crime_jailed` | `{"jailed": true}` (default `true`) | The player is serving a sentence right now (or is not). |
| `conversations_crime_heat` | `{"min": 25}` (default `1`) | The player's Heat is at least `min`. |

A bad argument (an unknown band, a negative minimum) makes the condition never match rather than
failing the dialogue file. Context fields, every one UNAVAILABLE without Crime: `crime.wanted`*,
`crime.band`*, `crime.jailed`* and `crime.speaker_is_law` (the speaker is a guard or an archer, whose
lines about a warrant differ from a farmer's). Starred fields are volatile. A villager Crime names as
a witness to a crime gets the permanent, player-scoped memory `mcaconversations.crime.saw.<crime id>`,
usable like any other memory id. Gossip is deliberately not seeded from Crime: with MCA: Reputation
installed, Crime's incidents already reach villagers as Reputation gossip candidates, and a second
telling in a second voice is the duplication §30.4 forbids.

## MCA: Mob Compatibility (optional, `0.3.4+` / `0.4.1+` / `0.4.3+`)

When MobCompat is absent, `mobcompat.*` context fields are unavailable, every MobCompat topic/branch
self-hides via `conversations_mobcompat` and catalog `mobcompat_species` / `mobcompat_subrole` /
`mobcompat_adapter` / `mobcompat_surrender_state` gates, and standard villagers behave identically.
See [docs/MOBCOMPAT-0.4.3-COVERAGE.md](docs/MOBCOMPAT-0.4.3-COVERAGE.md) for the complete verified
entity matrix covering **Fantasy Knights & Factions** (`villagerpatrols`, 34 rows) and **Millager**
(`millager`, 13 entity rows + 1 profession).

- **Context fields (`ContextKeys`, owned by `MobCompatContextSource`):**
  `mobcompat.present`, `mobcompat.species`, `mobcompat.subrole`, `mobcompat.standing`*,
  `mobcompat.hostile_role`, `mobcompat.native_trader`, `mobcompat.aquatic`,
  `mobcompat.subterranean`, `mobcompat.adapter`, `mobcompat.surrender_stage`*,
  `mobcompat.surrender_cause`, `mobcompat.ever_surrendered`, `mobcompat.betrayal_count`*,
  `mobcompat.redeemed`*, `mobcompat.trigger_player`*, `mobcompat.canonical_uuid`,
  `mobcompat.generation`, `mobcompat.civilian`, `mobcompat.quest_giver`,
  `mobcompat.temporary`, `mobcompat.faction_alignment` (starred fields are volatile).
- **Topic catalog gates (`conversation_catalog/topics.json`):**
  - `mobcompat_species`: array of `MobCompatSpecies` IDs (all 14 species including `fantasy_faction`, `millager`) restricting when a topic appears under `conversations.cat.mobcompat`.
  - `mobcompat_subrole`: optional array of `MobCompatSubRole` IDs (e.g. `["faction_knight_leader", "millager_doctor"]`) restricting a topic to specific sub-roles.
  - `mobcompat_adapter`: optional array of adapter IDs (e.g. `["mcamobcompat:fantasy_knights", "mcamobcompat:fantasy_knights_hostiles", "mcamobcompat:millager"]`).
  - `mobcompat_surrender_state`: array of allowed states (`calmly_surrendered`, `surrendered`, `retaliating`, `redeemed`, `ever_surrendered`, `betrayed`, `triggered_by_player`, `none`) restricting topics such as `surrender_parley` and `redeemed_life`.
- **Quests interop (`mcaconversations:talk_about` & `mcaconversations:unlock_topic`, 2.0.4+):**
  - `mcaconversations:talk_about` keeps legacy unrestricted topic matching when optional speaker fields are omitted, and accepts additive server-validated constraints: `speaker_uuid`, `speaker_role`, `speaker_species`, `speaker_adapter`, and `require_quest_giver`.
  - `mcaconversations:unlock_topic` accepts optional `character_uuid` and persists the player-scoped topic unlock both to the resolved MCA identity memory and to `SocialLifeSavedData` under the canonical character UUID so unloaded/remote turn-ins never drop unlocks.

```json
// Example: role-gated topic entry (conversation_catalog/topics.json)
"captain_briefing": {
  "category": "mobcompat",
  "mobcompat_species": ["fantasy_faction"],
  "mobcompat_subrole": ["faction_knight_leader"],
  "mobcompat_adapter": ["mcamobcompat:fantasy_knights"]
}

// Example: speaker-constrained quest objective + durable topic unlock reward (MCA: Quests)
{
  "objectives": [
    {
      "type": "mcaconversations:talk_about",
      "topic": "fantasy_factions_ways",
      "count": 1,
      "speaker_species": "fantasy_faction",
      "speaker_role": "faction_knight_leader",
      "require_quest_giver": true
    }
  ],
  "rewards": [
    {
      "type": "mcaconversations:unlock_topic",
      "topic": "captain_briefing"
    }
  ]
}
```
- **Surrender & Redemption gossip & memories (`0.4.1+`):** `MobCompatEventObserver` + `MobCompatSurrenderDirector` seed `outlaw_surrendered`, `outlaw_redeemed`, and `surrender_betrayed` gossip, emit witness barks + `SocialOpinionRecord` evaluations, and record permanent MCA/`SocialMemory` encounters.

## MCA: Romantic Expansion & Social Expansion (optional, `2.0.3+`)

Both integrations register cleanly via unconditional condition/action IDs (`0.0f` / no-op when absent or disabled), keeping datapacks reload-safe even when either third-party mod is uninstalled:

- **Romantic Expansion (`mcaromanticexpansion`)**:
  - **Catalog flag**: `"romantic_expansion": true` in `topics.json`.
  - **Condition**: `"conversations_romantic_state": {"state": "<state>", "expected": true}` (`available`, `engaged_to_player`, `married_to_player`, `recently_separated`, `had_bouquet`, `had_shared_umbrella`, `had_romantic_event`, `pregnant`, `confidant_knows_engagement`, `confidant_prefers_listen`, `confidant_prefers_advice`, `confidant_can_follow_up_wedding`, `confidant_knows_umbrella`, `confidant_umbrella_fond`, `confidant_umbrella_mishap`, `confidant_can_recall_rainy_umbrella`, `uninformed_villager`). All `confidant_*` states are strictly scoped per `(player, villager)` and never leak private facts across villagers.
  - **Action**: `"conversations_romantic_record": {"action": "<action>"}` (`confide_engagement`, `prefer_listen`, `prefer_advice`, `share_wedding_news`, `mark_wedding_followup`, `share_umbrella_fond`, `share_umbrella_mishap`, `mark_umbrella_rain_recall`, `confide_bouquet`, `confide_separation`, `share_family_news`).
  - **Context keys (`RomanticExpansionContextSource`) & templates**: `romantic.present`, `romantic.engaged_to_player`*, `romantic.married_to_player`*, `romantic.separated_recently`*, `romantic.partner_is_player`*, `romantic.in_shared_umbrella`*, `romantic.carrying`*, `romantic.pregnant`*, and confidant-scoped `romantic.confidant_*`* keys; template vars `romantic_partner_name` (`ROMANTIC_PARTNER_NAME`) and `romantic_gesture_kind` (`ROMANTIC_GESTURE_KIND`).
- **Social Expansion (`mcasocial`)**:
  - **Catalog flag**: `"social_expansion": true` in `topics.json`.
  - **Condition**: `"conversations_social_expansion": {"state": "<state>", "expected": true}` (`available`, `is_contact`, `has_completed_exchange`, `exchange_channel_phone`, `exchange_channel_letter`, `exchange_channel_crystal`, `exchange_channel_mirror`, `exchange_channel_grimoire`, `has_tension`, `can_apologize`, `can_reconcile`, `apology_accepted`, `reconciled_checkin_ready`, `has_discovered_favorite`, `is_favorite_contact`, `has_reunion_moment`, `not_locked_out`).
  - **Action**: `"conversations_social_expansion_action": {"action": "<action>"}` (`mark_exchange_continued`, `attempt_apology`, `attempt_reconcile`, `mark_reconciled_checkin_done`, `open_contact_device`).
  - **Context keys (`SocialExpansionContextSource`) & templates**: `social_expansion.is_contact`*, `social_expansion.channel`*, `social_expansion.completed_exchange`*, `social_expansion.tension`*, `social_expansion.can_apologize`*, `social_expansion.can_reconcile`*, `social_expansion.apology_accepted`*, `social_expansion.reconciled_checkin_ready`*, `social_expansion.has_reunion`*, `social_expansion.discovered_favorite`*; template vars `social_exp_channel` (`SOCIAL_EXP_CHANNEL`) and `social_exp_discovered_favorite` (`SOCIAL_EXP_DISCOVERED_FAVORITE`).
- **Runnable sample pack**: See `docs/samples/expansions_pack/` (with `pack_format: 15` on `1.20.1`, `48` on `1.21.1`) for Social 2.0 `"required_integrations"` and parse-safe dialogue gate examples.

## Townstead (optional, 1.8.0; API v1 since 1.8.2)

Everything here reads Townstead and never writes it; without Townstead installed every condition is
false, every field is unavailable, every template value uses its fallback and nothing is offered.
Switches are under `[townstead]` in `CONFIG.md`; `/conversations compat townstead
status|topics|probe|snapshot|explain` shows what bound, why a topic is or is not offered, and what a
given answer would see.

**Two generations.** Townstead 0.8.0 publishes a versioned public API (`api.v1`); with it, Conversations
binds that API only and gains the API v1 capabilities, fields and topics marked *(0.8.0+)* below. With
an older Townstead (0.7.x) the legacy facade is bound as in 1.8.0, and everything marked *(0.8.0+)* is
unavailable — never guessed. Capability ids for `conversations_townstead_available`: the fourteen 1.8.0
ones (`read_villager`, `read_needs`, `read_schedule`, `read_calendar`, `read_building`, `read_root`,
`read_personality`, `read_skills`, `read_spirit`, `read_context_tags`, `fire_reaction`,
`mark_heart_change`, `track_dialogue`, `reaction_lock`), and *(0.8.0+)* `read_dynamic_needs`,
`read_settings`, `viewer_context_tags`, `read_career`, `read_work`, `read_hangouts`, `read_village`,
`read_politics`, `read_chronicles`, `publish_chronicle`, `events`, `story_policy`, and *(2.0.3+, 0.8.0+)*
`persona_name_mask`, `persona_public_mask`, `story_candidate`, `story_scene` (Townstead 0.8.1+ only),
`costume_host`, `career_tree_link`, `persona_registry` (Persona membership by UUID, for villagers that
are not loaded). `story_policy` now means Persona recognition only; the two name
masks are separate ids, so a missing mask never hides a working recognition. A bound capability
says the method contract resolved; whether the matching system runs is the world's Switchboard.

**The world's Switchboard.** *(0.8.0+)* A field or condition that belongs to a Townstead system the
world switched off is not read: it compares false, `exists` is false, and its context field is
unavailable. The groups are: `schedule.*` (`shifts`), `profession.*` and the `career` source
(`careers`), the `work` source (`work`), the `hangout` source (`hangouts`), `origin` (`roots`),
`spirit` (`spirit`), the calendar (`calendar`), `village.culture` (`cultures`). Topics that exist only
to discuss one system disappear with it: *daily rhythm* (`shifts`), *mastery* (`careers`), *roots*
(`roots`), *community* (`spirit`), *calendar* (`calendar`).

**Viewer-scoped tags.** `conversations_townstead_tags` and `townstead_fit` read Townstead's context tags
as the answering player sees them: on 0.8.0 the player-relationship and held-item tags
(`near_player_*`, `being_watched_by_player`, `player_holding*`) are computed for that player alone. On
0.7.x, where Townstead derives them from whoever stands nearby, those tags are left out of every
condition and check rather than borrowed from another player.

**Personas.** *(0.8.0+)* A villager Townstead recognises as one of its authored Personas keeps its own
screen, menus, greetings and stories: Conversations hides its hub entry and every one of its topics for
that villager, refuses typed chat, ambient replies and greetings with it, and refuses any selection
packet for it on the server. A Persona's family name that Townstead keeps untold is masked, per player,
in template names (`%villager_name%`, `%spouse_name%`) and in gossip told to that player. Townstead
0.8.0's API has no Persona or story policy of its own, so recognition uses a narrow fallback pinned to
exact method signatures; without it, `status` says Persona protection is unavailable.

### Conditions

All five are registered on every install, so a pack using them loads everywhere. A malformed body is
refused, never read as true.

| Condition | Body | True when |
|---|---|---|
| `conversations_townstead_available` | `"read_needs"`, a list, or `{"all": [...], "any": [...]}` of capability ids | those Townstead capabilities bound. An unknown id never matches |
| `conversations_townstead` | `{"source", "path", "op", "value"?, "allow_bare"?}` | one allow-listed field compares true (table below) |
| `conversations_townstead_tags` | `{"all": [...], "any": [...], "none": [...]}` | Townstead's own context tags for the villager satisfy all three; no tags known matches nothing |
| `conversations_townstead_spirit` | `classification` (`settlement`, `single`, `blend`, `mixed`), `min_tier`, `max_tier`, `primary`, `secondary`, `spirit` + `min_points`/`max_points`/`min_share`/`max_share`, `min_buildings` | the villager's village spirit matches every clause given |
| `conversations_townstead_skill` | `{"has": "ns:id"}`, `{"any": [...]}`, `{"all": [...]}` | the villager has learned those skills (ids exact and namespaced) |

`conversations_townstead` sources and paths — `op` is one of `exists`, `missing`, `eq`, `ne`, `lt`,
`lte`, `gt`, `gte`, `contains` (strings, sets, maps), `in`, `not_in`, `matches_id`, checked against the
field's type when the pack loads:

| Source | Paths |
|---|---|
| `villager` | `needs.hunger`, `needs.thirst`, `needs.fatigue`, `needs.energy` (int); `needs.collapsed`, `needs.in_crisis`, `needs.thirst_active`, `needs.known` (bool); `needs.hunger_state`, `needs.thirst_state`, `needs.fatigue_state`, `needs.primary` (string); *(0.8.0+)* `needs.temperature`, `needs.thermal` (string), `needs.thermal_crisis`, `needs.hunger_enabled`, `needs.thirst_enabled`, `needs.energy_enabled`, `needs.temperature_enabled` (bool); `schedule.activity`, `schedule.planned`, `schedule.template` (string), `schedule.on_schedule`, `schedule.custom` (bool), `schedule.hour` (int); `life.root`, `life.stage`, `life.age_description` (string), `life.age_days`, `life.apparent_age` (int), `life.senior`, `life.ageless`, `life.immortal` (bool); `profession.id` (string), `profession.employed` (bool), `profession.tier` (int; `profession.level` is the same number under its 1.8.0 name), `profession.xp` (int), `profession.skills` (set); `personality.id`, `personality.base` (string), `personality.custom` (bool); `heritage` (map), `heritage.dominant` (string), `genes.carried` (map), `genes.expressed` (set) |
| `calendar` | `profile`, `season` (string); `year`, `month`, `day`, `day_of_year`, `weekday`, `world_day` (int) — month and day are 1-based, weekday 0-based, season may be empty |
| `building` | `present` (bool), `type`, `family` (string), `level`, `size` (int) — the registered building the villager stands in |
| `origin` | `id`, `species`, `ancestry`, `lineage` (string) |
| `spirit` | `tier`, `total`, `buildings` (int), `classification`, `primary`, `secondary` (string), `points` (map) |
| `career` *(0.8.0+)* | `training` (`training`, `mastered`, `untracked`, `none`), `level_name`, `vocation` (string); `progressive`, `at_max_tier` (bool); `tier`, `max_tier` (int — missing for a trade with no progression track, never `1`); `acquired`, `history`, `skills` (set) |
| `work` *(0.8.0+)* | `state` (`active`, `paused`, `idle`, `unassigned`), `product` (the top unpaused order's output id) (string); `assigned` (bool) — read-only, and only what Townstead's work API establishes: no progress count, no blocked-work reason |
| `hangout` *(0.8.0+)* | `state` (`none`, `traveling`, `present`, `complete`, `interrupted`), `venue` (string); `visiting` (bool) |
| `village` *(0.8.0+)* | `culture` (a culture id Townstead's registry knows; the settlement's, never the villager's own) (string); `resident`, `player_founded` (bool) — the village is the villager's home by dimension and id |

The need bands are Townstead's own: hunger `starving`/`famished`/`hungry`/`adequate`/`well_fed`,
thirst `dehydrated`/`parched`/`thirsty`/`hydrated`/`quenched`, fatigue
`exhausted`/`drowsy`/`tired`/`rested`; `needs.primary` is `none`, `hunger`, `thirst`, `fatigue`,
`collapsed` or *(0.8.0+)* `temperature`. A need Townstead could not read is unknown, never healthy:
its fields are missing and `needs.known` is false. On 0.7.x a thirst Townstead does not simulate reads
`quenched`, as before; on 0.8.0 a need switched off for the villager reads `disabled` in its `*_state`
field, distinct from unknown. Temperature is Townstead's own band — `freezing`, `cold`, `chilly`,
`comfortable`, `warm`, `hot`, `sweltering` — never a "higher is healthier" number; `needs.thermal` is
`cold`, `hot` or `comfortable`. With per-need readings, `needs.primary` and `needs.in_crisis` ignore
switched-off needs, count heat and cold crises, and put collapse first, then any crisis, then the
deepest ordinary deficit (ties: hunger, thirst, fatigue, temperature). Root and life-stage suppression
of a need is not published by Townstead 0.8.0, so no shipped line claims to know it. Genes and
heritage are queryable, but no shipped line or gossip speaks them.

### Check term

A `conversations_check` may add `"townstead_fit": {"good_if_any": [tags], "good": 6, "bad_if_any":
[tags], "bad": -6}`. The term is clamped to `maxCheckFit` and is exactly 0 without Townstead.

### Context fields

`townstead.present`, `townstead.activity`*, `townstead.need`*, `townstead.need_crisis`*,
`townstead.hunger`*, `townstead.thirst`*, `townstead.fatigue`* (the bands above),
`townstead.life_stage`, `townstead.age` (`child`, `young`, `adult`, `senior`, `ageless`),
`townstead.profession_level`, `townstead.skills`, `townstead.building`* (building family, `none`
outside one), `townstead.species`, `townstead.spirit_tier`, `townstead.spirit`,
`townstead.spirit_kind`, `townstead.month`, `townstead.weekday`. *(0.8.0+)* `townstead.temperature`*
(the band, or `disabled`), `townstead.thermal`* (`cold`, `hot`, `comfortable`),
`townstead.profession_tier` and `townstead.max_tier` (unknown for a trade with no track),
`townstead.training` (`training`, `mastered`, `untracked`, `none`), `townstead.work`* (`active`,
`paused`, `idle`, `unassigned`), `townstead.hangout`* and `townstead.venue`*, `townstead.culture`,
`townstead.legitimacy` (`resented` … `beloved`, only where Townstead itself governs, MCA: Kingdoms is
not installed and MCA: Capitals is absent or its `[capitals] enabled` switch is off), and `townstead.heard`* (`none`, `some`, `many`: how much the
villager has heard, from Townstead's belief side — wording only, never a gate on anything mechanical).
Each is unavailable when its feature switch or Townstead system is off, and unknown when Townstead
could not say. Starred fields are volatile.

### Template values

`%townstead_root%`, `_species`, `_ancestry`, `_lineage`, `_life_stage`, `_apparent_age`,
`_age_description`, `_personality`, `_profession_tier`, `_profession_xp`, `_need_state`,
`_schedule_activity`, `_schedule_template`, `_calendar_date`, `_calendar_month`, `_calendar_weekday`,
`_season`, `_building`, `_spirit_readout`, `_spirit_tier`, `_primary_spirit`, `_secondary_spirit`,
`_heritage_summary`, and *(0.8.0+)* `_work_product` (the top unpaused order's item, by its own name)
and `_venue` — each with a neutral `mcaconversations.fallback.townstead_*` line. Buildings, spirits and
trade levels render through Townstead's and MCA's own translations; `%townstead_profession_tier%` uses
Townstead's own rank name for the track's tier, however long the track (Novice to Master, then
"Master II" and on), and resolves to nothing for a trade with no track.

### Village culture and Townstead cultures (`village_culture/`)

*(0.8.0+)* A village-culture token may carry `"townstead_cultures": ["ns:id", …]`: it is then drawn only
for a village whose registered Townstead culture is one of those ids, and a village that already drew
it keeps it — but it is hidden (never rerolled or replaced) while the settlement's culture no longer
matches. An id that is not namespaced makes the token malformed, and the catalog refuses it like any
other malformed token. Townstead 0.8.0 ships no authored cultures of its own, so no bundled token is
mapped; packs that add cultures map their own.

### Chronicles (`chronicle_event/`)

*(0.8.0+)* Conversations publishes two committed milestones to Townstead's Chronicles, at most once
each, under external trigger keys: `mcaconversations:promise_kept` (a promise settled as kept) and
`mcaconversations:reconciled` (a rupture between a villager and a player repaired). Their templates are
`data/mcaconversations/chronicle_event/promise_kept.json` and `reconciled.json` (roles `subject`, the
villager, and `player`); a pack may override or add templates for the same keys. Headlines are
`chronicle.mcaconversations.*`, in the mod's lang files and in `data/mcaconversations/lang/` for
dedicated servers. Townstead counts a trigger before it tries to tell a story, so an empty result is
never retried. Conversations does not import Chronicle records as gossip: births, marriages, deaths,
promotions, skills, life stages, crises, buildings and spirit each keep one owner (see *Gossip* above),
and crime and reputation incidents stay with MCA: Crime and MCA: Reputation.

### Calendar and festivals (`townstead_holidays/`)

`calendarSource` picks one season source: in `AUTO`, Townstead's calendar when it reports a season,
then Serene Seasons, then the built-in cycle. Festivals on a Townstead calendar come from
`data/<ns>/townstead_holidays/*.json`:

```json
{"holidays": {"midsummer": {"profile": "townstead_calendar:default", "month": 6, "day": 21, "span": 2,
                            "holiday": "midsummer"}}}
```

Key by `profile` (exact, or `"*"`) and either `month` + `day` or `day_of_year`; `span` defaults to 1;
`holiday` must be `spring_bloom`, `midsummer`, `harvest_festival` or `midwinter`. An exact profile
outranks `"*"`. A day no mapping names is no festival, unless `useLegacyHolidayFallbackWithTownstead`.
Mappings ship for `townstead_calendar:default`, `:tfc`, `:serene` and `:ecliptic`. A malformed entry
refuses the reload like any other section.

### Custom personalities

An interiority profile keyed by a namespaced id (`"mypack:reserved_scholar"`) is that custom
personality's own. For a villager Townstead describes, the lookup is the exact custom profile, then
the MCA personality the custom one is based on, then MCA's reading, then neutral
(`customPersonalityProfilesEnabled`). Ids under `mca` or `minecraft` reduce to the bare MCA voice.

### Reactions (`conversations_townstead_react`)

```json
"conversations_townstead_react": "warm"
"conversations_townstead_react": {"reaction": "mypack:bow", "semantic": "respect"}
```

Queues a heart-neutral Townstead reaction for this reply. Each reply settles once, after all its
actions run: Townstead is told the measured heart change, then at most one reaction plays — the first
requested, or one derived from the reply's check tier, outcome and stance. Thirteen ship under
`data/mcaconversations/townstead/reactions/conversation_<semantic>.json` (`greeting`, `warm`,
`amused`, `acknowledge`, `grateful`, `disclosure`, `boundary`, `awkward`, `rebuff`, `hurt`, `repair`,
`farewell`, `news`), all `hearts: 0`, no triggers, no mirroring, Emotecraft built-in emotes only.
They fire with tags `mcaconversations:topic/…`, `stance/…`, `outcome/crit|success|partial|rebuff`,
`frontend/gui|chat`, `heart/increased|decreased|unchanged` and `semantic/…`. Townstead can only play
a reaction through Emotecraft; without it nothing plays.

*(1.8.3)* The reaction now waits for the reply's line to be delivered, like a gesture, and goes to
Townstead only when that line is public: Townstead broadcasts every reaction it plays, so a
participant-only line keeps the reaction's semantic and plays it as this mod's own gesture, seen by
that player alone. When Townstead declines, that is final. When Townstead or its reactions are off,
the semantic plays natively. A reaction requested outside any reply still goes straight to Townstead,
as before. Derived reactions (no directive) are no longer sent to Townstead at all under the default
`[expressions] backend = "NATIVE"`; `"TOWNSTEAD_LEGACY"` restores that for public lines, except `hurt`,
whose bundled reaction plays a crying clip and is kept for explicit directives. The private-line and
unavailable cases above play natively only under `NATIVE`.

### Gifts

An accepted gift sets the player-scoped `grateful` state as before. The relief memories
`mcaconversations.gift.relieved_hunger`, `.relieved_thirst` and `.helped_recovery` are not written:
no inspected Townstead build can say whose gift, if anyone's, improved a need (see `docs/TOWNSTEAD.md`,
Gift relief). A condition on them never matches.

### Gossip

Ten event types — `need_crisis`, `collapse`, `recovery`, `profession_tier_up`, `skill_learned`,
`life_stage_changed`, `birthday`, `building_registered`, `building_removed`,
`spirit_identity_changed` — told through `dialogue.<prefix>.<type>` like every other gossip, with
lines for every shipped prefix. An event may carry `a_key`/`b_key` attributes naming a translation for
a subject that is a thing (a building, a spirit), rendered with the cached name as fallback.

*(0.8.0+)* With Townstead's event feed, a transition is news the moment it happens instead of at the
next sweep, and the sweep stays as reconciliation. Both read and write one record of what was seen, so
one promotion is one headline whichever saw it first, and every event-driven item carries an `origin`
attribute kept in the save, so a restart never replays it. Each kind of news has one owner: promotions
`VillagerTierChangedEvent` (a work completion that crossed a tier, or the Chronicle record of it, is not
told again), skills, life stages, buildings (an upgrade is never removal plus arrival) and spirit their
own events, crises and collapses theirs (a `townstead:cured` crisis is never an emergency); recovery is
still told by the sweep once every need is comfortable, because Townstead's recovery event covers
collapse only. Births, marriages and deaths stay MCA's. A first sight still only seeds.

Gossip is kept per village **and dimension** from 1.8.2: an event carries its village's dimension, and
the Nether's village 3 never hears the overworld's village 3's news. Events saved before 1.8.2 name no
dimension and keep matching their village id anywhere, as they did; Townstead village observations
saved before 1.8.2 re-seed silently on the next sweep.

### Life here

The hub category `conversations.cat.townstead` holds eight topics (`wellbeing`, `daily_rhythm`,
`mastery`, `age_and_life`, `roots`, `home_and_place`, `community`, `calendar`). A catalog topic with
`"townstead": true` (a strict boolean) is offered only while Townstead's content is live, and the
category itself is hidden with it. Scenes that read `townstead.*` fields declare
`"integrations": ["townstead"]`.

*(0.8.0+)* The bundled topics gained scenes for the new facts, each falling back to the topic's opener
when its field is unavailable: *wellbeing* checks in on a villager who is cold or too hot; *mastery*
asks how training is going, congratulates a villager at the top of their own track, gives a trade with
no ranks useful talk without promising a promotion, and asks what is on the order board (or why the
work is paused, without inventing a reason); *daily rhythm* knows a villager on the way to friends from
one already sitting with them; *community* speaks of the settlement's customs, of how well it is
governed where Townstead governs, and of what is being said around the village — restrained, never a
retelling of the event itself.

### Emotion tags & resource-pack profiles (`2.0.1+`)

`assets/mcaconversations/townstead_emotions/<locale>.json` (layered with optional `assets/mcaconversations/dialogue_emotions/<locale>.json`) maps a translation key to a tagged version of its line (`<sleepy>…</sleepy>`, `<whisper>`, `<sad>`, `<happy>`, `<angry>`, etc.). Inline markup in localized dialogue strings is also parsed directly on Conversations cards (`CINEMATIC`, `RESPONSIVE`, `MINIMAL`), MCA's native `InteractScreen`, static chat/proximity chat, and spoken-line bubbles, while TTS, history, and accessibility narration receive clean stripped text.

Resource packs can customize colors, typography, typewriter timing, and glyph motion or register new emotion tags via `assets/<namespace>/emotion_profiles/*.json` (layered over built-in `defaults.json`). See [`docs/PACK_AUTHORS.md`](docs/PACK_AUTHORS.md) for the full JSON schema and built-in IDs (`happy`, `angry`, `sad`, `scared`, `whisper`, `yell`, `frozen`, `burning`, `nervous`, `flirty`, `mysterious`, `drunk`, `sleepy`, `excited`, `normal`). Note: only the 14 Townstead-native tags are passed into Townstead's `EmotionTagOverrides` hook; other custom pack tags remain handled safely inside Conversations.

## The disposition vector & dialogue checks (v0.7.0)

### The vector

Each (villager, player) pair carries six bounded, internal axes, persisted in
`data/mcaconversations_dispositions.dat` (versioned; a pre-0.7.0 world simply reads baselines until
the first write). **Hearts remain MCA's sole authoritative, visible relationship economy** — the
vector never shows as a number, never grants hearts, and only decides which results open and how
lines are voiced. Heart changes stay MCA-native `positive`/`negative` fields with the usual
one-time/cooldown guards.

| Axis | Range | Decay half-life | Built / spent by |
|---|---|---|---|
| `trust` | −100..100 | ~7 MC days | confiding, honored commitments; lost fast by betrayal |
| `respect` | −100..100 | ~5 days | candor, competence, facing things |
| `warmth` | −100..100 | ~4 days | kindness, company, comfort |
| `attraction` | −100..100 | ~5 days | **romance-gated**: adults who are unmarried or married to this player; structurally unreachable otherwise |
| `tension` | 0..100 | ~2 days | recent friction; fades so one bad talk isn't a scar |
| `familiarity` | 0..100 | never | shared history; slow, time-earned, never decays |

All axes except `familiarity` drift back toward the personality baseline (exponential, computed
lazily — no tick cost). Writes are farming-guarded: per-axis daily movement cap
(`dispositionDailyAxisCap`), and repeating the same `topic` the same day yields full → half →
quarter → nothing (losses included — tension can't be rage-farmed).

### Checks

A **checked stance** is one answer whose results each declare a tier via `conversations_check`.
The resolver computes, deterministically per click:

```
score = axis value (decayed)            // hearts/2 capped ±50 instead, when dispositions are off
      + hearts/4 (capped ±25)           // hearts always matter — checks refine MCA's economy
      + mood adjust (depressed −12 … overjoyed +6; grieving −12, annoyed −8, grateful +4, smitten +6)
      + seeded roll (−10..+10)
tier  = crit at difficulty+15 · success at difficulty · partial at difficulty−15 · rebuff below
```

The roll is **seeded** from villager UUID + player UUID + check id + arc stage + a half-day time
bucket — re-opening the screen can never re-roll a rebuff into a crit; coming back later can.
With `enableCheckTiers` off, crit collapses into success and partial into rebuff. With
`enableChecks` off, no tier matches and the stance's authored fallback result fires.

### The canonical checked-stance shape

MCA's result selection is **weighted-random over positive totals, not highest-wins** — so a checked
answer must guarantee that *exactly one result has positive weight in every state* (the
`checkedAnswerStatesResolveToExactlyOneResult` lint proves this for every shipped answer, simulating
all toggle/tier/gate combinations). The shape that achieves it:

```jsonc
{ "name": "challenge", "results": [
  { // guard: fires alone below the gate, cost-free (no rebuff-farming below threshold)
    "baseChance": 0,
    "conditions": [ { "chance": 100, "conversations_disposition": { "axis": "trust", "max": 34 } } ],
    "actions": { "next": "conversations.fears", "say": "conversations.fears.challenge.guard" } },
  { // one result per tier: crit / success / partial / rebuff
    "baseChance": 0,
    "conditions": [
      { "chance": 1000, "conversations_check": { "id": "fears.challenge", "tier": "crit", "axis": "trust", "difficulty": 45 } },
      { "chance": -1000, "conversations_disposition": { "axis": "trust", "max": 34 } },  // dead below the gate
      { "chance": -2000, "conversations_disabled": "checks" } ],                          // dead when checks off
    "actions": { "next": "conversations.cat.personal", "say": "conversations.fears.challenge.crit",
      "positive": 6,
      "conversations_disposition_apply": { "topic": "fears.challenge", "deltas": { "respect": 6, "trust": 3 } } } },
  { // plain fallback: fires only when the check subsystem is disabled (0.6.0-style single outcome)
    "baseChance": 3,
    "conditions": [
      { "chance": -2000, "conversations_enabled": "checks" },
      { "chance": -1000, "conversations_disposition": { "axis": "trust", "max": 34 } } ],
    "actions": { "next": "conversations.cat.personal", "say": "conversations.fears.challenge.success", "positive": 4 } }
] }
```

Rules the lint enforces: every check id defines **all four tiers** with identical axis/difficulty;
every checked answer has the checks-disabled fallback; tier results always keep a live `next` and a
say (rebuffs exit gracefully, never dead-end); guard replies are cost-free; disposition ranges are
parser-valid and inside axis bounds; one disposition range per axis per answer.

Button labels stay **in-character words** ("You could face it. I'd stand with you."), written honest
at any relationship level — below the gate the villager's guard reply is the honest, lower-stakes
outcome. Never label a stance mechanically ("Persuade"), never show a number.

### What turns off when

| Config | Off-state behavior |
|---|---|
| `enableDispositions` | vector reads return baselines; `conversations_disposition` never matches (fallbacks fire); applies are no-ops; checks run on hearts alone |
| `enableChecks` | no tier ever matches; each checked stance's plain fallback result fires |
| `enableCheckTiers` | binary: crit→success, partial→rebuff |
| all three off | exactly the 0.6.0 experience |

## The category hub (v0.3.0)

The `conversations` hub no longer lists starters directly — it shows **category buttons**, each a
side-effect-free hop into a category page (`conversations.cat.<id>` question) that holds the actual
starters. Structure:

```
conversations (hub)                        — 6 category buttons + "Never mind." (→ main)
├── conversations.cat.chitchat             — day, food
├── conversations.cat.profession           — work            (→ conversations.work auto question)
├── conversations.cat.village              — village, people
├── conversations.cat.events               — news
├── conversations.cat.personal             — life, dreams, fears, feelings, regrets, secret
│                                       (→ conversations.dreams / .fears / .feelings follow-ups)
└── conversations.cat.relationships        — us, family      (→ conversations.us / .family follow-ups)
```

Rules the content lints enforce (`ContentLintTest`):

- **Hub answers are pure navigation**: exactly one result whose only action is
  `{"next": "conversations.cat.<id>"}` (`back` → `main`). Side effects (say/hearts/memories) belong on
  starters inside the pages.
- **Every category page has a `back` answer** hopping to `conversations` (label
  `dialogue.conversations.cat.<id>.back`); starters' results return to their own category page
  (`next: "conversations.cat.<id>"`), not the hub.
- **Empty categories hide via answer-level `constraints`** on the hub button. Constraints are
  AND-only (`containsAll`), so a category's gate must be a token implied by *every* starter it
  fronts — `relationships` uses `"family"` (MCA's `family` includes the spouse, covering both the
  spouse-gated `us` and the `family,!spouse` starter). When starters have heterogeneous gates,
  leave the category ungated and rely on per-result deflects (this mod's existing idiom —
  chit-chat/village/personal pages are never empty, their gating is result-level).
- **No answer name may collide with a question name**: answer `a` of question `q` labels from
  `dialogue.q.a`, the same key question `q.a` would use as its header. (That's why the hub button
  for relationships isn't named `family` — `conversations.family` exists as a follow-up.)

**`constraints` is MCA's own closed vocabulary, not this mod's.** The tokens MCA's `Constraint`
registry actually has, checked in as `NativeConstraintTokens.BASE`
(`src/test/java/dev/otectus/mcaconversations/content/NativeConstraintTokens.java`, cross-checked
against real MCA jars by `ConstraintVocabularyProbeTest`): `family`, `baby`, `toddler`, `teen`,
`adult`, `spouse`, `engaged`, `promised`, `kids`, `parent`, `cleric`, `adventurer`, `mercenary`,
`outlawed`, `trader`, `peasant`, `noble`, `mayor`, `monarch`, `orphan`, `following`, `staying`,
`village_has_space`, `has_village`, `hit_by` — each also valid negated with a `!` prefix. **`child` is
not one of them.** MCA silently drops a token it does not recognise rather than rejecting it, so
`"constraints": ["!child"]` constrains nothing at all; age gating below the small-kid line is the
catalog's `ages` allow-list (see "the conversation catalog" above), enforced by `TopicAgeGate`, never
a constraint. Content lint (`ContentLintTest`) fails the build on any shipped constraint token
outside this list.

**Adding a category** = one hub answer + one `conversations.cat.<id>.json` + two lang keys
(`dialogue.conversations.<id>` button label, `dialogue.conversations.cat.<id>` page header) + a back answer
and its label. **Adding a starter to a category** = merge an answer into `conversations.cat.<id>`
(same-basename merge, no top-level flags on category files) with a
`dialogue.conversations.cat.<id>.<answer>` label.

**Uncategorized fallback:** third-party answers merged into question `conversations` still work — they
appear on the hub *after* the category buttons (MCA appends merged answers). Their
`next: "conversations"` returns land on the hub, one level up. This is the intended migration path for
packs written against the pre-0.3.0 flat hub; opt into a category by merging into
`conversations.cat.<id>` instead.

## Hub entry (`hubEntryMode`)

While `hubEntryMode = REPLACE`, **every** `next: "chat"` hop — MCA's Chat button,
or any third-party datapack's — resolves to the `conversations` hub instead (the redirect intercepts the
exact question name `chat` at MCA's `Dialogues.getQuestion`; `chat.topic`/`chat.fail` and all other
names pass through). Datapack answers merged into question `chat` are unreachable while the toggle
is on. If the `conversations` question is missing (e.g. a datapack removed it), Chat falls back to
vanilla MCA behavior automatically.

Header note: MCA builds the dialogue-screen header from the raw `next` string, so entering the hub
via Chat displays lang key `dialogue.chat` (we provide its pool; personality overlays each carry a
flavored entry line). Returning to the hub from a category page (`next: "conversations"`) uses
`dialogue.conversations`, and each category page's header is `dialogue.conversations.cat.<id>`. Datapacks can
override any of these pools to re-text entry vs. return vs. per-category headers independently.

Since 1.0.0 the **default is `ADDITIVE`**, not `REPLACE`: MCA's Chat answer is left alone and this
mod ships its own `data/mcaconversations/dialogues/main.json`, which merges a `conversations` answer
into MCA's `main` question. Both entries exist and neither hides the other. `REPLACE` restores the
0.2.0–0.9.x routing described above (and hides the separate button, so there is only one way in);
`HIDDEN` removes the button without touching MCA's Chat.

None of the three modes affects MCA's own **AI chat**, which is driven by naming a villager in
normal chat (`ServerGamePacketListenerImpl.handleChat`) and never routes through `Dialogues`.

A third-party pack can add its own menu entry the same way:

```json
{ "silent": true, "answers": [ { "name": "conversations",
    "results": [ { "baseChance": 1, "actions": { "next": "conversations" } } ] } ] }
```

(plus a lang entry `dialogue.main.conversations` for the button label). Note the `"silent": true`:
MCA keeps the top-level flags of whichever same-named file loads last, and that order is undefined,
so an extension file must mirror the original question's flags.

## Semantic contracts (`conversation_beats/`)

MCA decides which buttons to show from the **answer's** own constraints. It never looks at which
villager line led there. So if two lines need different replies, no condition anywhere can stop the
wrong button appearing — the lines have to open different questions. A beat contract is how that
becomes something the build can check.

A **beat** is one `say` pool paired with the `next` question it opens, treated as a single authored
unit:

```json
{
  "beats": {
    "work.armorer.identity": {
      "topic": "work",
      "say": "conversations.work.prof.armorer",
      "response_question": "conversations.topic.work.armorer.respond",
      "npc_act": "explain",
      "subject": "work.armorer.identity",
      "polarity": "positive",
      "openness": "permits_followup",
      "facts": ["work:armorer"],
      "allowed_stances": ["curiosity", "encouragement", "challenge", "exit"],
      "forbidden_stances": ["flirtation", "dismissal", "empathy", "practical_help"],
      "context": {"ages": ["adult"], "profession": "minecraft:armorer"},
      "callback": {"fact": "work.armorer.issue", "value": "repeated_split", "expires_after": 168000}
    }
  }
}
```

- `npc_act` — what the line *does*: `report`, `explain`, `disclose`, `disclose_problem`, `complain`,
  `celebrate`, `ask`, `invite`, `reminisce`, `request_help`, `offer_work`, `accept`, `qualify`,
  `resist`, `deflect`, and the four ruptures `refuse`, `hurt`, `set_boundary`, `dismiss`.
- `polarity` — `positive`, `neutral`, `mixed`, `negative`, `acute`. `acute` is grief, fear and fresh
  harm: humour and flirtation are never appropriate there, however playful the villager is.
- `openness` — `invites_followup`, `permits_followup`, `guarded`, `closes_subject`,
  `ends_conversation`. A page may not be opened both by a line inviting more and a line closing the
  subject; lint splits them.
- `facts` — written `type:value`, and shared by **every variant** of the pool. MCA picks the variant
  on the client and the server never learns which one, so a claim only one variant makes is a claim
  no reply may answer.
- `allowed_stances` / `forbidden_stances` — which player stances make sense afterwards. Must include
  `exit`: every page needs a door.
- `outcome` — present when the beat is the villager *reacting* to a player line: `accepted`,
  `appreciated`, `engaged`, `qualified`, `misunderstood`, `resisted`, and the ruptures `rebuffed`,
  `hurt`, `boundary_closed`, `conversation_ended`. A rupture may only open apology, clarification,
  respect for the boundary, or the door.
- `context` — where the beat may play: `ages`, `relationships` (bands), `profession`, `states`,
  `integrations`, and since 1.8.0 `player_role`, in the catalog's vocabulary. A beat on a family
  topic declares its topic's `player_role`; see *the conversation catalog* above.

A **reply** is one button, bound to its exact `question/answer`:

```json
{
  "replies": {
    "conversations.topic.work.armorer.respond/value": {
      "stance": "encouragement",
      "responds_to": ["work.armorer.identity"],
      "requires_facts": ["work:armorer"],
      "introduces_facts": [],
      "tone": "plain",
      "outcomes": ["appreciated"],
      "exit": false
    }
  }
}
```

`responds_to` accepts exact beat ids, `subject:work.armorer.*` patterns, or `*`. `requires_facts` is
what the wording takes for granted — it is why "I'll bring you some" cannot be offered on a route
where nothing established a *some*. `tone` is how the button sounds (`gentle`, `plain`, `playful`,
`blunt`, `hostile`, `intimate`) as distinct from what it wants, so a gentle wording cannot hide a
hostile consequence.

Results name their beat through the session action, which grants and speaks nothing:

```json
"conversations_session": {"op": "turn", "beat": "work.armorer.identity"}
```

An unknown beat id is logged and ignored rather than thrown, so a pack that names a beat it forgot
to ship loses its breadcrumbs, not the player's conversation.

## Extending profession work-talk

`data/mcaconversations/dialogues/conversations.work.json` is an `auto` question whose results are scored per
profession — third-party packs can merge additional profession results into it (same-basename
merge) with `{"chance": 100, "profession": "yourmod:yourprofession"}` and their own say keys.
Conditions naming professions from uninstalled mods never match and never crash. Professions with
no hand-written result fall through to the generic templated line (`profession_name` var), which is
the deliberate coherent fallback for a trade this mod has never heard of.

**A profession this mod ships routes to its own page** — `conversations.topic.work.<path>.respond` —
and a pack adding a profession should do the same rather than merging into another trade's page.
Declare what the trade is in `data/<namespace>/profession_profiles/*.json`:

```json
{
  "profiles": {
    "yourmod:chandler": {
      "archetype": "craft",
      "owner": "yourmod",
      "display_fallback": "chandler",
      "subjects": ["current_task", "craft", "risk", "village_value", "learning", "aspiration",
                   "tallow", "wicks"],
      "materials": ["tallow", "wick", "mould"],
      "risks": ["fire", "shortage"],
      "beneficiaries": ["every_household"],
      "callback_types": ["order_placed", "player_help"],
      "season_affinity": false,
      "weather_affinity": false
    }
  }
}
```

- `archetype` — `cultivation`, `food`, `craft`, `knowledge`, `defense`, `exploration`, `occult`,
  `untraded`. Archetypes exist so trades can share routing, condition shapes and callback plumbing.
  They may never share villager lines: a mason and a woodworker both build things that outlive them,
  and that is worth a shared schema, not a shared sentence.
- `subjects` — at least six, because a trade with fewer becomes one line and a shrug.
- `callback_types` — at least two, because a trade that remembers nothing cannot have a second
  conversation.
- `owner` — the mod that supplies the profession, or `base`. An optional profession whose mod is
  absent simply never matches; it must not look like a missing base profession.

**Keep one mod's professions in files named after that mod.** The loaders merge every file in a
directory, so which file a profile, beat or intent sits in changes nothing at runtime — and changes
everything when the owning mod renames a profession. This mod ships its optional trades that way and
the build enforces it: `profession_profiles/<owner>.json`, `conversation_beats/work_<owner>.json`,
`conversation_beats/terminal_work_<owner>.json` and `chat_intents/profession_<owner>.json` hold that
owner's professions and nothing else, while the dialogue pages are already one file each and named
after the trade. A pack adding professions from someone else's mod should follow the same split, so
that removing one mod's support means deleting files rather than editing shared ones.

No optional profession may appear in `mods.toml`. A declared dependency — even `mandatory=false` —
is a claim about a mod that is not needed to load, and a profession condition naming an absent mod
simply never matches.

## Relationship bands (`conversations_relationship`)

Dialogue asks how close two people are by name, never by heart number. Since 1.8.0 the band is
decided in one place, `conversation/SocialPolicy`, from hearts **and** from evidence that the two
actually know each other: separate days with a real exchange, and the disposition vector's
familiarity and trust. The thresholds are server settings (`[social]` in `CONFIG.md`).

```json
{"chance": 100, "conversations_relationship": {"at_least": "friend"}}
{"chance": 100, "conversations_relationship": ["stranger", "tense", "hostile"]}
{"chance": 100, "conversations_relationship": {"at_least": "friend", "not": ["partner"]}}
```

- Bands on the warmth line, with their default evidence:

  | Band | Needs |
  |---|---|
  | `stranger` | nothing — the default |
  | `acquaintance` | familiarity 8 and a real exchange on 2 separate days; hearts may be zero |
  | `friend` | 60 hearts, familiarity 20, 4 separate days, trust not below the villager's resting trust |
  | `confidant` | 80 hearts, familiarity 40, 8 separate days, trust 10 above the resting trust |

  Hearts alone never climb this ladder: a generous gift to somebody met once earns gratitude, not a
  confidant.
- Roles: `partner` (married to this player) and `family` (the player is the villager's parent, child
  or sibling in MCA's family tree, matched by UUID). `tense` (negative hearts, or an unrepaired
  rupture between them) and `hostile` (−50 hearts or below) for a relationship that has gone wrong.
- Precedence: hostile, then tense, then partner, then family, then the warmth line. A spouse in the
  middle of a quarrel is `tense` — and still a spouse, which `player.is_spouse` keeps saying.
- `at_least` counts `partner` and `family` as at least `confidant` — a spouse or a relative may hear
  anything a confidant may. The ruptured bands are never "at least" anything.
- **Upgraded worlds.** In a world that predates the social model — a history file written before
  1.8.0, or no history file at all until the world was already one in-game day old (an MCA world
  adding this mod, or one that ran with history off) — a pair with positive hearts or a family role
  keeps the heart-based band it always had, so an old friend is not reintroduced as a stranger. Which
  kind of world it is gets written into the history file when that file is created, and never
  recomputed. For a pair, the decision is recorded once, at its first exchange, and never revisited —
  hearts earned later cannot make a pair retroactively "legacy". Nothing is invented: no meeting,
  date or visit count. Zero-heart pairs stay strangers, and a brand-new world imports nothing.
  `legacyRelationshipMigration = false` turns the import off.
- Degraded modes: with `relationshipAwareDialogue` off, or the history store unreadable, bands fall
  back to hearts, roles and ruptures alone. With the disposition vector off, familiarity is read as
  four per contact day and the trust clauses are skipped.
- It fails soft: an unreadable relationship resolves to `stranger`, the band that discloses least.

A "contact day" is a game day on which the player got a real reply — a reply to one of this mod's
questions or a catalog starter executed, on either frontend — or the villager accepted a gift from
them. Opening the hub, choosing a category, pressing back, greetings, reading and heartbeats never
count, and at most one day is counted per game day. Familiarity itself still moves only through
authored `conversations_disposition_apply` deltas under the daily axis cap, so nothing pays twice.

The same facts, as context fields (owned by `context/McaContextSource`):

| Field | Type | Meaning |
|---|---|---|
| `player.relationship_band` | string | The band above |
| `player.is_spouse` / `player.is_family` | boolean | Roles, independent of the band; `is_family` is true for a relative the villager is currently quarrelling with |
| `player.is_parent` / `player.is_child` / `player.is_sibling` | boolean | The player is this villager's parent, child or sibling |
| `social.contact` | string | `unmet` or `recognized` — whether this villager has actually met the player |
| `social.contact_days` | integer | Separate days with a real exchange; UNAVAILABLE without the history store |
| `social.attitude` | string | `hostile`, `guarded`, `neutral`, `cordial`, `warm` or `affectionate` |

### Greetings, farewells and names

Chat mode's hello and goodbye are chosen by `chat/GreetingPolicy` from the same facts:

| Pool | Used for |
|---|---|
| `chatmode.hail.stranger` | never met |
| `chatmode.hail.respected_stranger` | never met, but MCA: Reputation's respect bias for this villager's community is positive — courtesy, and no claim of any deed |
| `chatmode.hail.recognized` | met, nothing more (a stranger they have met) |
| `chatmode.hail.acquaintance` | acquaintance — a regular; may use the player's name, and claims no affection |
| `chatmode.hail.friend` | friend; may use the player's name |
| `chatmode.hail.confidant` | confidant; may use the player's name. Delivered to the player alone, and never romantic |
| `chatmode.hail.partner` | spouse; may use the player's name |
| `chatmode.hail.family.parent` | the player is the villager's parent — their child, of any age, greeting them; never uses the player's name |
| `chatmode.hail.family.child` / `chatmode.hail.family.sibling` | the player is the villager's child / sibling; may use the player's name |
| `chatmode.hail.guarded` | tense — a recorded rupture, or negative hearts above the hostile line; careful rather than curt, and never uses the player's name |
| `chatmode.hail_cold` | hostile; never uses the player's name |
| `chatmode.hail` | chosen for nobody since 1.8.0, when friends and confidants stopped sharing it; kept name-free for older packs and callers |
| `chatmode.farewell.stranger` | goodbye to somebody never met: no name |
| `chatmode.farewell.guarded` / `chatmode.farewell.hostile` | goodbye from a tense / hostile villager: no name, no "come back soon", no wave |
| `chatmode.farewell.family.parent` | the player is the villager's parent — their child, of any age, seeing them off; never uses the player's name |
| `chatmode.farewell` | goodbye to anybody else the villager knows; may use the player's name |

A toddler speaks each family's `.toddler` variant, greets a respected stranger with the plain
stranger lines and greets any relative with `chatmode.hail.family.parent.toddler`. Every personality
overlay voices the acquaintance, friend, confidant, partner, family, respected-stranger and guarded
greetings and the guarded, hostile and child's goodbyes with exactly as many lines as the base pool;
none of them uses a gendered word for the player, and none outside the spouse's and the family's
calls the player "darling" or asks for a kiss (`GreetingVoiceLintTest`). A guarded or hostile
villager does not wave, coming or going. **A line a never-met villager
can say may not use the player's name (`%1$s`)** — MCA passes the name to every line, which does not
mean the villager was told it. A pair can be at odds without having met (the player struck a
villager they never spoke to), so the guarded and hostile greetings count as never-met surfaces. The
stranger pools, the guarded and hostile greetings and goodbyes, `chatmode.hail`, the chat deflections, the hub and
category prompts and this mod's additions to MCA's greet pools are held to that in every personality
by `StrangerSafeSurfaceLintTest`; `src/test/resources/social_surface_manifest.json` lists every
surface, its producer, policy, fallback and test.

### Declaring what a scene assumes (`social`)

A scene's `context` may carry a `social` block. Each part becomes an ordinary context condition, so
a scene whose assumptions do not hold is not a candidate at all:

```json
"context": {"social": {"contact": ["recognized"], "attitudes": ["warm", "affectionate"],
                       "claims": ["personal_friendship"], "requires_known_player_name": true}}
```

| Key | Means |
|---|---|
| `contact` | `unmet` / `recognized` — `social.contact` must be one of these |
| `attitudes` | `social.attitude` must be one of these |
| `requires_known_player_name` | the scene uses the player's name, so the villager must have met them (or be family) |
| `claims` | what the lines assert: `prior_meeting` (met), `personal_friendship` (warm or affectionate), `romantic_relationship` (spouse), `family_tie` (family), `unresolved_rupture` (a recorded rupture), `shared_episode` (the scene must bind an `episode_kind`) |

An unknown key, contact, attitude or claim is never ignored: the scene is refused, and the reload
with it, like any other malformed entry. In
`src/content/topics` packs the block goes on the scene itself; the compiler also refuses any scene
line that uses `%1$s` without `requires_known_player_name`, and any funnel line that does at all,
because a topic's funnel reaches everybody.

A scene without the block is not refused: packs written before 1.8.0 keep working exactly as they
did. It is simply unaudited — nothing knows whether its lines suit a stranger — and this mod says so
rather than guessing from the prose. `/conversations social audit` counts such scenes from packs
other than this mod's own, pack by pack, naming the first eight of each, and the reload diagnostics
(logged at debug level) carry one `social_contract_absent` note per pack. To clear a scene from the list, give it a `social` block that states what it assumes;
a scene that assumes nothing about the pair can say so with `"social": {"contact": ["unmet", "recognized"]}`.

## Personality overlays and voice families

MCA resolves a villager's line by looking for `<personality>.dialogue.<key>` before
`dialogue.<key>`, so an overlay is a complete replacement line for one personality. This mod ships
one overlay namespace per personality — `assets/mca_dialogue_<personality>/lang/` — covering the
MCA 7.7 roster, the 7.6 spellings that were renamed, and `athletic`.

**Overlays are authored per voice family, not per personality.** Six families —
`plainspoken`, `bright`, `warm`, `quiet`, `tender`, `settled` — group the sixteen personalities by
*how* they say a hard thing rather than by temperament adjectives, and one authored line is expanded
into every member namespace. `VoiceFamily` is the source of truth for the mapping and the build
fails if a personality belongs to none or to two. Writing sixteen versions of one sentence produces
sixteen paraphrases, which the paraphrase lint rejects and a player notices; six approaches are a
real distinction.

Where a pool already has per-personality lines, those are finer-grained than a family line and are
kept: the build tops such pools up rather than overwriting them.

**Signature beats must be covered in full.** `SignatureBeat` derives, from the beat contracts, the
lines where personality has to be audible: a trade's identity and craft openers, any beat whose
speech act or outcome is a rupture, deep-topic disclosures, invitations, and callbacks. Every one of
those pools must exist in every personality namespace at the base pool's full variant count — an
overlay with fewer variants lets MCA ask for an index the personality never wrote, and the villager
falls back mid-pool. A signature pool with no coverage fails the build unless it is listed in
`src/test/resources/signature_overlay_debt.txt`.

Two rules that catch the common mistakes: an overlay key must have a base line to override, and a
single-line base pool is written without a `/1` suffix — so its overlay must be written bare too.

## Chat-mode intents (`chat_intents/`, chat-mode feature)

When `enableChatMode` is on, free-typed chat is matched to dialogue answers by intents loaded from
`data/<any-namespace>/chat_intents/*.json` — a real reload listener, so `/reload` picks up changes and
third-party datapacks can add or override intents without touching this mod's files.

**File shape** (both blocks optional — a synonyms-only file is a valid "synonym pack"):

```json
{
  "synonyms": {
    "work": ["job", "trade", "profession"]
  },
  "intents": {
    "profession.work": {
      "question": "conversations.cat.profession",
      "answer": "work",
      "keywords": { "work": 1.5, "craft": 0.8 },
      "requiresAny": ["work"],
      "phrases": ["what do you do", "your job"],
      "antiKeywords": ["overwork"],
      "context": null,
      "category": "topics"
    },
    "chatmode.greeting": { "system": "greet", "keywords": { "hello": 1.5 } }
  }
}
```

Rules the loader enforces (one malformed intent is skipped with a log line; the reload never fails):

- **Exactly one** of `question`+`answer` (drives the engine like a GUI click) or `system`
  (`greet` / `farewell` / `mute` / `drop` / `insult` — dispatcher behaviors).
- ≥ 1 keyword or phrase; keyword weights in `(0, 10]`.
- `synonyms` blocks **merge across all files and namespaces** (pass 1, before any intent parses), so a
  pack that only broadens vocabulary — e.g. `{"synonyms": {"rumor": ["tea", "goss"]}}` — needs no
  intents of its own. First writer wins per alias; conflicts are logged and lint-checked.
- Intent **ids** merge last-wins across datapacks (same as MCA's dialogue merge), so a pack can
  re-keyword a shipped intent by redefining its id.
- `context` scopes an intent to an open sub-question (`conversations.fears` etc.): it only scores
  while the player's session has that question open, with a scoring bonus and threshold relief.
- Keywords and phrases are authored as surface words; the loader stems and synonym-canonicalizes them
  with the same normalizer the player's message goes through — write `"fears"`, match `"afraid"`.
- Answer-level `constraints` in the dialogue file (e.g. `spouse`) are enforced automatically at match
  time; do not duplicate them in the intent.

Build-time lint (`ChatIntentLintTest`) verifies shipped intents bind to real dialogue answers, carry
enough evidence, and don't collide.

## Content-authoring checklist (a topic is not converted until all of this is true)

Work through this before opening a PR that converts a topic. Most of it is lint-enforced; the items
that are not are the ones worth being honest with yourself about.

**Shape**

- [ ] The topic has a row in `conversation_catalog/topics.json`, with a depth class, the ages it is
      reachable by, and `exit` among its required stance families.
- [ ] Every beat's `subject` names what the villager is talking about, and the topic reaches the
      subject-family count its depth class asks for — or its shortfall shrinks in
      `topic_depth_debt.txt`.
- [ ] The opener routes into a `conversations.topic.<topic>.*` node and grants **nothing** — no
      hearts, no vector, no progress. First-seen and cooldown memories are fine; those are bookkeeping.
- [ ] Every normal adult path offers at least the decisions its depth class requires (Quick 2,
      Standard 2, Deep and Relationship 3), and no path exceeds five.
- [ ] Every node offers 2–5 answers and at least one consequence-free way out.
- [ ] Every *non-ideal* opener result — cooldown, low hearts, missing context, no quest — also leads
      to a choice. A shorter, warier exchange is fine; silently returning to the menu is not.
- [ ] Toddlers babble or get the reduced grammar; children and teens get age-appropriate lines, not
      adult lines behind a different opener.

**Consequence**

- [ ] Hearts move only through `conversations_affection_apply`, never native `positive`/`negative`.
- [ ] Every affection action declares a stable `decision` id and an explicit `policy`.
- [ ] No single path can exceed its depth class's budget in either direction.
- [ ] At least one plausible path can gain affection and at least one can lose it.
- [ ] There is no universally correct button: at least one stance's outcome depends on personality,
      mood or relationship rather than being right for everyone.
- [ ] Anything durable (arc, milestone, exclusive choice) is declared in the catalog **and** read
      back somewhere. State nothing reads is state that should not be stored.
- [ ] An arc advances at most one stage per conversation.
- [ ] A crossed boundary changes the relationship; it never removes all access to the villager.

**Both frontends**

- [ ] Every non-exit answer has a context-scoped chat intent bound to its exact question, with
      several natural paraphrases.
- [ ] At least three test utterances per stance in `IntentMatcherTest`, and they pass in context.
- [ ] The intent's keyword set is distinct from every other intent's.
- [ ] `ChatCoverageTest` is green: no reply button without an intent, no intent without a button.

**Words**

- [ ] `en_us`, `pt_br`, and (for base namespaces) `pt_pt` land in the same change, with matching keys and placeholders (`LocaleParityTest`).
- [ ] Every `say` key has its variant pool. The floor `ContentLintTest.sayKeyPoolsMeetTheVariantFloor`
      actually enforces is **3 lines**, relaxed to **2** for the precision-targeted pools:
      `conversations.work.prof.*`, `conversations.food.trait.*`, and any key ending `.child`,
      `.teen`, `.crit`, `.success`, `.partial`, `.rebuff` or `.guard`. The single exception is
      `conversations.food.trait.sirben`, where one line is the joke.
- [ ] Button labels are what the **player says** — never "Persuade", never "+2 Warmth", never a
      success chance — and are never personality-flavoured.
- [ ] A player label and its reply pool reference only detail that appears in **every** variant
      of the line they answer. "Well, the cat clearly won." answered a rough-day opener whose
      other two variants were a sticking door and a dropped egg, so it was a non-sequitur two
      times in three. If the pools disagree, write to what they share.
- [ ] Each result authors its actions in the order: state → `next` → `say`.
- [ ] A rebuff tier never routes into a close node whose answers assume the stance landed.
      `fears.open.comfort.rebuff` used to arrive at a page offering "Thank you for trusting me
      with that." Author a rebuff-aware close instead; `rebuffTiersDoNotRouteToLandedCloseNodes`
      enforces it.
- [ ] Every member of an `exclusive_groups` entry is read back by some `conversations_progress`
      condition, and so is having taken neither side. The idiom is one result per member plus a
      last result that sinks `-2000` on *all* of them - not an explicit `{"is": "none"}` scoring
      1 beside a member scoring 100, which leaves MCA a 1-in-101 chance of the wrong line.
- [ ] The node's own prompt reads acceptably on its own, even though it is only a fallback.
- [ ] Nothing in the new lines pushes a marked word past 2% of the corpus or an exact sentence
      past twelve copies. If a farewell already exists twelve times, write a different one.

**Then**

- [ ] `./gradlew test` is green, including the migration ledger — delete the topic's row from
      `LEGACY_REWARDED_STARTERS`, because the debt is paid.
- [ ] Add the topic's interesting paths to `TopicPathSimulationTest`. Its coverage half walks every
      catalogued topic automatically; the hand-written scenarios are for beats worth naming.

## Subjects, and the depth a topic owes

A beat's `subject` is **what the villager is actually talking about**, not which page the line lives
on. It is the field the session stores for the whole exchange, the one the trace exporter prints, and
the one `TopicDepthTest` counts — so a topic whose every beat says `village.home` is measured as one
conversation in several costumes, however many beats it has.

Name it after the content. The village topic carries `village.praise`, `village.criticism`,
`village.fault`, `village.help`, `village.insult`, `village.belonging`, `village.season`,
`village.home`, `village.repeat`, `village.no_home`, `village.toddler` and `village.young`, because
those are twelve different things to talk about. If two beats would honestly carry the same subject,
they should — the count is a measurement, not a target to game.

Each depth class owes a number of subject families, from spec §8.1:

| Depth class | Subject families | Disclosure levels | Also |
|---|---:|---:|---|
| `quick` | 2 | 2 | at least 2 decisions on normal paths |
| `standard` | 10 | 3 | state-sensitive revisits |
| `deep` | 4 | 4 | explicit boundaries and a durable callback |
| `relationship` | 4 | 2 | relationship-state entry families |
| `service` | 2 | 2 | need and terms established before acceptance |

A topic below its floor must be named in `src/test/resources/topic_depth_debt.txt` with the number
it is short by. That ledger is a ceiling, not a note: falling further behind fails the build, and so
does reaching the target while still listed. It can only shrink. It is currently empty.

## Wildcard reply contracts (`responds_to: ["*"]`)

Most reply contracts name the beats they answer. The gossip-driven pages cannot: their opener is not
a `say` key at all but `conversations_gossip_say`, which chooses a line by event type at runtime, so
there is no single inbound beat to name. Those buttons declare `"responds_to": ["*"]` — legal after
any line that opens their page — which for a page whose opener is chosen at runtime is the truth
rather than a shrug.

Use it only for that case. Everywhere else, naming the inbound beats is what makes the lint able to
tell you that a button no longer answers the line above it.

## Verbal tics

Two habits are invisible while writing and unmistakable while playing, and no paraphrase check can
see either, because each individual line is fine:

- **A catchphrase.** A marked word creeping to the front of everything. "Aye" once opened 3.7% of the
  English corpus. `VerbalTicLintTest` caps any word that is not an ordinary sentence opener at **2%**
  of a locale's villager lines, with a per-locale list of what counts as ordinary — Portuguese gets a
  Portuguese list, not a translated English one.
- **One goodbye for everybody.** "Right you are." once stood fifty times. No exact sentence of two
  words or more may stand more than **twelve** times.

Both caps skip button labels, and the lint asks the dialogue files which keys are labels rather than
guessing from the key's shape. A label reading the same on every page is an affordance; two answers
with different consequences sharing one is the actual bug, and `answerLabelsAreUniqueWithinATopic`
catches that.

## Living histories

1.4.0 adds a layer *above* the dialogue graph. It does not replace anything: every route in this
document still works, and with `dynamic.enabled = false` the mod selects exactly what 1.4.0 selected.
What the layer adds is the ability for a scene to be chosen because of who this villager is, what is
currently happening to them, and what the two of you have already said.

Four new data directories, all merged across namespaces like everything else here.

### `identity_tokens/` — the stable anchors a villager can be generated with

```json
{
  "tokens": {
    "animals": {
      "family": "interest",
      "weight": 12,
      "ages": ["teen", "adult"],
      "favour_archetypes": ["cultivation"],
      "never_with_personalities": [],
      "conflicts": ["crowds"]
    }
  },
  "aliases": {"beasts": "animals"}
}
```

Families and their caps: `interest` (2), `value` (2), `comfort` (1), `aversion` (1), `work_style` (1),
`social_style` (1), `disclosure_style` (1), `origin_motif` (1).

Three different mechanisms, and they are not interchangeable:

| Field | Kind | Meaning |
|---|---|---|
| `ages`, `professions`, `archetypes` | **gate** | non-empty means *only these* |
| `favour_archetypes`, `favour_personalities` | **weight** | +8 to the selection weight; a thumb on the scale, never a rail |
| `never_with_professions`, `never_with_personalities` | **ban** | may never be generated for these |
| `conflicts` | **exclusion** | symmetric; one villager may not hold both |

Bans exist for one reason: a profile must never infer a sensitive identity from a job or a mood. A
cleric is not automatically devout in a particular way, an outlaw is not automatically cruel, and a
"sensitive" villager is not fragile. `VillagerIdentityGeneratorTest` asserts this over the shipped
catalog rather than trusting it.

`aliases` is how a token is renamed without rerolling anybody: existing profiles keep the string they
were generated with and the catalog resolves it forward.

A profile is generated once, from a seed made of the **world seed and the villager UUID only** — not
the day, not their position, not their name, and not the player asking. Two players meet the same
person; a restart changes nothing; rebalancing weights later leaves existing villagers alone.

### `episode_templates/` — the shape of a situation

```json
{
  "episodes": {
    "work.damaged_volume": {
      "subject": "work.librarian.damaged_volume",
      "professions": ["minecraft:librarian"],
      "initial_state": "blocked",
      "states": ["blocked", "active", "succeeded", "failed", "abandoned", "remembered"],
      "transitions": ["blocked->active", "active->succeeded", "active->failed"],
      "required_slots": ["volume", "damage"],
      "slot_options": {
        "volume": ["ledger", "atlas", "herbal"],
        "damage": ["damp", "mould"]
      },
      "privacy": "ordinary",
      "knowledge": "participant",
      "share": "may_describe_anonymously",
      "salience": 55,
      "due_after_days": 6,
      "expires_after_days": 24
    }
  }
}
```

States are `planned`, `active`, `blocked`, `succeeded`, `failed`, `abandoned`, `remembered`. A
template may **narrow** the machine and never widen it; declaring `succeeded->active` is refused at
load, because a legal-looking transition table that contradicts the state machine would let a
resolved project become unresolved again through data.

#### Provenance: how a villager knows a thing

`privacy` no longer stands alone. Every episode carries the four fields section 16.3 of the plan asks
for, and three of them are authorable:

| Field | Values | Default |
|---|---|---|
| `knowledge` | `witnessed`, `participant`, `family`, `coworker`, `told_by`, `public_notice`, `unknown_rumor` | `participant` |
| `privacy` | `public`, `ordinary`, `discreet`, `confidential`, `speaker_only` | `ordinary` |
| `share` | `may_name`, `may_describe_anonymously`, `may_not_share` | implied by `privacy` |
| `distortion` | `none`, `omitted_detail`, `mistaken_interpretation` | `none` |

Confidence is derived rather than declared, because the source is what a footing can honestly rest
on: a `public_notice` supports certainty, `told_by` supports "likely", and an `unknown_rumor` cannot
be held more firmly than "uncertain" no matter what a pack writes. Declaring a firmer confidence than
the source can bear is not an error — the value is simply lowered, and the line hedges.

`share` may be **narrower** than the privacy level implies and never wider, so a confidence cannot be
laundered by relabelling what may be done with it. What it governs is passing a thing on to a third
party; it never stops the person a thing happened to from speaking about their own life.

`distortion` is the one field nothing in the runtime ever sets. Propagation weakens confidence and
adds hedging; it does not invent detail. A villager's account is wrong only where an author has said
so, which is what keeps two villagers able to disagree about what a public event *meant* without
either of them contradicting the event log about what it *was*.

Saves written before this release are read as they were: their loose `source`, `privacy` and
`confidence` fields become a well-formed bundle, with permission derived from the privacy level they
already recorded.

`slot_options` are pools, and the pick is seeded on world + villager + kind — **not** the day. The
book a librarian is worrying about is hers and stays hers until it is resolved; a daily roll would be
combinatorial variety pretending to be a life.

Every slot token needs a lang key at `mcaconversations.slot.<token>` in every locale, and it should
render as a **complete noun phrase carrying its own article**. Write the sentence around it so
nothing agrees with the noun — `"%2$s came back from the damp"` translates; `"The %2$s is damp"` does
not.

### `thread_templates/` — what a pair is in the middle of

```json
{
  "threads": {
    "work.librarian.damaged_volume": {
      "topic": "work",
      "subject": "work.librarian.damaged_volume",
      "episode_kind": "work.damaged_volume",
      "resume_scenes": ["work.librarian.damaged_volume.recovered"],
      "cooldown_days": 1,
      "expires_after_days": 20,
      "privacy": "ordinary"
    }
  }
}
```

`resume_scenes` is required. Coming back to a subject is an authored moment, not a restored screen: on
return the player gets a line written for having been away, not the stale button page they left open.
A thread with no way back could only ever be dropped, so the parser refuses one.

Statuses: `open`, `waiting_on_world`, `waiting_on_player`, `ready_to_resume`, `resolved`, `lapsed`,
`ruptured`. A rupture and an outstanding obligation are never lapsed by a timer.

### `commitment_templates/` — a promise the game can check

```json
{
  "commitments": {
    "work.librarian.bring_absorbent": {
      "resolver": "gift_tag_received",
      "target": "registry_id:minecraft:wool",
      "due_after_days": 3,
      "made_by": "player",
      "thread": "work.librarian.damaged_volume"
    }
  }
}
```

Resolvers: `gift_tag_received`, `quest_state` (matching MCA: Quests completion/failure events),
`visit_after_day`, `conversation_choice`, `manual_neutral`. `event_observed` is reserved but unavailable: no generic event observer is installed. It never judges a promise kept or broken. Gift, visit and quest observers settle player-made promises only.

**A promise must name a resolver, and a judging resolver must name a target.** This is enforced at
parse and again by `SceneCatalogLintTest`. If nothing in the running game can observe the thing, the
button has to be worded as willingness — "I'll see what I can find" — or declared `manual_neutral`,
which is remembered as something that was said and never judged kept or broken.

### `conversation_scenes/` — when a route is the right one

```json
{
  "scenes": {
    "work.librarian.damaged_volume.blocked": {
      "purpose": "topic:work",
      "shape": "problem_solve",
      "profile": {"profession": "minecraft:librarian", "subjects_any": ["damaged_volume"]},
      "context": {
        "episode_kind": "work.damaged_volume",
        "episode_state": ["blocked"],
        "required_slots": {"volume": "localized_token", "damage": "localized_token"},
        "conditions": [{"field": "weather.state", "is": "rain", "unknown": "neutral"}],
        "identity": [{"family": "value", "any_of": ["precision"]}]
      },
      "selection": {
        "base_priority": 28,
        "identity_values": ["precision", "duty"],
        "cooldown_days": 1,
        "max_mentions_per_7_days": 2
      },
      "route": {
        "question": "conversations.scene.work.librarian.damaged_volume.respond",
        "opening_beat": "work.librarian.damaged_volume.blocked"
      },
      "episode": {"thread": "work.librarian.damaged_volume"},
      "fallback": "work.librarian.current_task.evergreen"
    }
  }
}
```

A scene is **not dialogue**. It names a question and an opening beat that already exist and are
already contracted; everything else is the rule for when that route is the right one.

**Purposes** (each costs interruption time; interruptions are one per villager per day unless the player initiates):
- `topic:<id>` — a topic unprompted scene (general purpose)
- `greeting` — proximity greeting when the player enters range
- `state_change` — villager moved to a new state (moods, relationships)
- `due_commitment` — a promise just came due
- `acute` — sudden grief, fear, or injury
- `shared_event` — a village event the villager wants to tell the player (cost: 4)
- `opinion_request` — villager asks the player for their thoughts on something
- `repair` — after a rupture or conflict
- `standing_remark` (MCA: Reputation) — the player's standing with the village just changed tiers (cost: 3)
- `court_remark` (MCA: Capitals) — this villager's court title just changed (cost: 3; only with MCA Capitals loaded)
- `low_stakes` — a comfort, an origin motif, an easy conversation (cost: 8)
- `resume` — picking a subject back up after time has passed (cost: 2)

Shapes — `problem_solve`, `reminisce`, `debate`, `teach_back`, `confide`, `celebrate`, `repair`,
`plan`, `observe` — drive repetition suppression. Two scenes sharing no ids at all can still be the
same conversation, and the shape is what lets the director notice.

Slot types: `localized_token`, `registry_id`, `person`, `location_token`, `number_band`, `date`,
`flag`. A `person` slot is stored as a UUID and re-resolved at render time, so a neighbour who has
died or moved renders as the neutral fallback rather than being named as though still present.

**`slots_used` and `vars_used`** (both optional, informational fields, purely for documentation):
- `slots_used` — array of slot ids from `required_slots` that this scene actually uses in its dialogue lines. The compiler tracks which slots are read to verify this is exhaustive and no scenario is dead code.
- `vars_used` — array of template variable names (e.g., `capital_name`, `season`, `profession_name`) that the scene's say pool expects. Valid values: all vars listed in the *Template variables* section above, plus capital variables (`capital_name`, `sovereign_name`, `sovereign_title`, `heir_name`, `house_name`, `house_words`, `villager_title`, `rival_capital_name`, `ally_capital_name`) and Townstead variables. No enforcement: purely informational for content authors.

**`fallback` is followed, as of 1.4.1.** It names the less specific scene to degrade to when this one
cannot be told — its episode moved on, a slot has nothing to bind, its cap is spent. The director
walks the chain nearest hop first, at most four hops, and re-checks the full eligibility stack at
every hop: a degrade is never a way past a gate. Four rules the loader enforces, because the field is
now load-bearing rather than advisory:

- the target must exist, and must not be the scene itself;
- the chain must not close a loop;
- the target must share this scene's purpose **and** topic — a work scene degrades to a more general
  work scene, never to one about the weather;
- a chain longer than four hops is walked for four and then abandoned to the static route, which is
  the honest answer once the scene has little to do with what the player asked.

**`max_mentions_per_7_days` is enforced, as of 1.4.1.** It counts mentions across the seven day
labels `today-6 … today`, so a cap of 2 or 3 now behaves as written; before 1.4.1 only a cap of 1
could ever be reached. It is a hard gate, like `cooldown_days`, not a score.

**Scenes are indexed by profession.** A scene naming professions is filed once per profession, and a
lookup merges the villager's own leaf with the leaf of scenes naming none. A single leaf is bounded
at 128 scenes; overflow is logged at error and named scene by scene, and the scenes past the bound
are not selectable. If a pack files more than 128 scenes under one `purpose/topic` for one
profession, split it — the log line names the first id that was dropped.

### Reaching a scene from a dialogue file

The director freezes one plan when the player opens a topic. A route reads it, never re-selects:

```json
{
  "baseChance": 0,
  "conditions": [
    {"chance": 900,  "conversations_scene": {"is": "work.librarian.damaged_volume.blocked"}},
    {"chance": -5000, "conversations_scene": {"is": "work.librarian.damaged_volume.blocked", "not": true}},
    {"chance": -2000, "conversations_disabled": "dynamic"}
  ],
  "actions": {
    "conversations_session": {"op": "begin", "topic": "work", "budget": "standard",
                              "beat": "work.librarian.damaged_volume.blocked"},
    "next": "conversations.scene.work.librarian.damaged_volume.respond",
    "conversations_say": {"phrase": "conversations.scene.work.librarian.damaged_volume.blocked",
                          "slots": ["volume", "damage"]}
  }
}
```

The negated condition is load-bearing. MCA scores every candidate result and picks a winner, so
without a large sink a dynamic route could win on base chance and speak a line whose slots were never
bound.

`conversations_say` gained a `slots` list. Slots fill the positional args **after** the vars, in
declaration order — `"vars": ["villager_name"], "slots": ["volume"]` puts the villager at `%2$s` and
the volume at `%3$s`, in every language.

### New conditions

| Condition | Shape | Notes |
|---|---|---|
| `conversations_profile` | `{family, any_of, not?}` or `{has_former_profession}` | An unprofiled villager is always a non-match, so this can only ever *add* a route |
| `conversations_context` | `{field, is/any_of/has/min/max, not?, unknown}` | `unknown` is **required thinking**: `fail`, `neutral`, `fallback` or `error`. "Not raining" and "nothing could tell me" are different facts |
| `conversations_episode` | `{kind, state?, overdue?, min_salience?, not?}` | The condition that lets one page say "still stuck" only while it is |
| `conversations_thread` | `{template, status?, ready?, not?}` | |
| `conversations_commitment` | `{id, state?, due?, not?}` | Uses the state the promise *is in today*, so a deadline that passed while the server was down reads correctly without writing anything |
| `conversations_claim` | `{type, is?, disputed?, not?}` | |
| `conversations_opinion` | `{axis, min?, max?, not?}` | Axes: reliability, warmth, respect, trust, fairness, skill |
| `conversations_role` | `{role, min_days?, not?}` | Does this villager hold an observed role towards anybody, and for how long |
| `conversations_culture` | `{token?, family?, stance?, not?}` | What this village keeps, and what this resident makes of it |
| `conversations_recent` | `{level, id, within_days, not?}` | Levels: `scene`, `subject`, `shape`, `topic` |
| `conversations_exchange` | `{subject?, stance?, outcome?, within_days?, not?}` | What was *decided* about a subject, not merely when it came up. Defaults to a 30-day window. Naming none of the three discriminators is invalid, and a misspelt stance or outcome is invalid rather than ignored |
| `conversations_scene` | `{is, not?}` | Reads the frozen plan; never selects |

#### `conversations_exchange` — writing a callback that names the decision

`conversations_recent` answers *how long since this came up*. `conversations_exchange` answers *and
what did we settle on*, which is the difference between "as I was saying" and "you told me to save
the ink".

One decision is kept per subject, per villager, per player — up to 16 subjects. Re-deciding a subject
overwrites it: the villager remembers the mind the player ended up with, not every mind they passed
through. A decision records the `StanceFamily` behind the button the player pressed and the
`OutcomeFamily` of the beat the villager moved to in response, so both halves are what actually
happened rather than anything a result asserted about itself.

```json
{"chance": 40, "conversations_exchange": {
  "subject": "work.ink", "stance": "practical_help", "outcome": "accepted", "within_days": 14}}
```

The three discriminators intersect, so the right subject with the wrong stance does not match. Ask
broadly by naming one (`{"stance": "respectful_disagreement"}` — did they push back about anything
lately) or exactly by naming all three. Naming none is refused at parse time: a condition matching
any decision at all would fire for every player who has ever finished a conversation.

### New actions

| Action | Shape |
|---|---|
| `conversations_episode` | `{op: open\|advance\|witness\|correct, kind, state?, slots?}` |
| `conversations_thread` | `{op: open\|advance\|resolve\|lapse\|rupture\|played, template, status?, obligation?, cooldown_days?}` |
| `conversations_commitment` | `{op: make\|resolve, id, outcome?}` |
| `conversations_claim` | `{op: record\|clarify, type, value?, source}` |
| `conversations_opinion` | `{axis, target, delta, cause, privacy?, expires_days?}` |
| `conversations_role` | `{role, target, cause, expires_days?, withdraw?}` |

Every one instantiates an **authored template**, never a shape. A result cannot invent an episode kind
or an unregistered promise from JSON, which is what keeps runtime state and authored content in step.

`conversations_claim` requires `source` — the `question/answer` that introduced it. Without provenance
there is no claim: the safety of storing anything a player said rests entirely on being able to point
at the button they clicked. Free-form typed text may *select* a claim; it may never *become* one.

`conversations_opinion` requires a `cause` and resolves its `target` from a bound `person` slot on the
frozen plan rather than from the JSON. An opinion with no cause could only produce "I don't like
them", which is generic drama; and a directive naming a UUID could not have been authored, because
that villager did not exist when the pack was written.

#### Rumours, and what happens to one on the way

A story a villager knows can reach the villager next to them. The event id survives every hop, which
is the point: a correction later addresses the same event rather than one villager's copy of it, and
`{"op": "correct"}` on `conversations_episode` is how a scene sets an account straight. A correction
changes the *footing* — the villager now holds it as certain and any authored distortion is cleared —
and never the source, because being told the truth does not mean they were there after all.

Every rule on propagation is a refusal:

| Rule | Effect |
|---|---|
| Share permission | `may_not_share` never moves at all |
| Chain length | three hops from the person it happened to, then it stops |
| Confidence | falls one step per hop, and hedging appears in the wording |
| Salience | falls by 15 per hop; below 10 nobody brings it up |
| Privacy | travels with the fact; a confidence does not become ordinary by being repeated |
| Naming | where the holder may describe but not name, the participants are **dropped from the copy** |
| Player claims | what a player said about themselves never travels unless it is `public` |
| Distortion | never introduced; the copy is faithful |

Dropping the names rather than hiding them is deliberate. A name kept in a record and merely not
spoken is one authoring mistake away from being spoken.

Player permission has exactly one representation, and it is the privacy level. A player saying "you
can tell people" makes the fact public; a flag beside the privacy level would allow the contradiction
of a confidential fact that may nonetheless be repeated.

Propagation runs on the existing low-frequency village sweep, among villagers near an online player,
and moves at most four stories per pass across the whole server. The bound on where is not only a
performance concession: a rumour spreading through empty chunks would be a simulation nobody could
have witnessed, and the first a player heard of it would be a villager referring to something that had
never happened in front of anyone.

#### Observed social roles

Kinship is **not** here. MCA's family tree is authoritative for parents, children, siblings,
grandparents and partners, and the mod does not keep a second copy of it. `conversations_role` records
the relationships nothing else does:

| Role | Lasts |
|---|---|
| `coworker`, `supply_dependency`, `mentor`, `apprentice`, `cared_for` | until withdrawn |
| `trusted_neighbour` | 90 days |
| `customer` | 60 days |
| `avoided` | 60 days |
| `beneficiary` | 45 days |
| `recurring_disagreement` | 30 days |
| `shared_event` | 21 days |

The lifetime belongs to the *kind* of relationship rather than to whichever code path noticed it, so a
single argument fades and a mentorship does not. Seeing a role again refreshes its lapse date and
keeps its original day, which is what lets a line say "for years now" and be right —
`conversations_role` with `min_days` is the condition that checks it.

A role that lasts until withdrawn has to be endable, so the action takes `withdraw: true`; that is the
only form that does not need a `cause`, because it is the end of one. Everything else about the
directive follows `conversations_opinion`: the cause is required, and the target comes from a bound
`person` slot rather than the JSON.

Roles are directional and the mirror is never created automatically. That a smith counts the farmer a
supplier is not evidence that the farmer counts the smith a customer, and asserting it from one side's
account would be inventing the other side.

### `village_culture/` — what a village is like

```json
{
  "tokens": {
    "first_frost_supper": {
      "family": "festival",
      "weight": 12,
      "endorsed_by": ["hospitality", "crowded_table"],
      "questioned_by": ["crowds", "privacy"]
    }
  },
  "aliases": {"frost_supper": "first_frost_supper"}
}
```

Six families, and a village draws exactly one token from each: `tradition`, `value`, `work_concern`,
`landmark`, `festival`, `debate`. The draw is seeded on the world seed and the village id and nothing
else — not the day, not the population, not who is asking — so two players arriving from opposite
directions find the same place, and a server restart does not rewrite what the village believes about
itself. Generation happens once and is persisted; a pack that later adds ten festivals leaves existing
villages exactly as they were.

A village is all six families or none. A partial culture would hand every scene binding a landmark a
hole to handle, so if a pack cannot fill a family the honest answer is that this install has no
village culture at all.

`endorsed_by` and `questioned_by` name **identity** token ids, which is what stops a culture from
being a hive mind. The festival belongs to the village; whether a given resident is glad of it comes
from who that resident already is. A villager who values hospitality endorses the frost supper; one
who is averse to crowds has a reservation about it; most residents ignore it, which is not a failure
state — most people have no view about most of what their village believes. A token listed in both
sets is refused at load, because the tie would be settled by iteration order.

`conversations_culture` asks both questions. `token` gates a line that names the split oak; `family`
with `stance` gates a line that argues with whatever this village keeps in that family. Given both,
both must hold — otherwise a page fires for a villager who questions a festival their village does not
actually keep. A villager with no home village matches nothing, before negation: a wanderer has no
culture, and "does not endorse" would assert something about a village that is not theirs.

Every token needs a lang key at `mcaconversations.culture.<id>` in every locale, written as a phrase
that can be dropped into a sentence — `"the first frost supper"`, `"whether to wall the village"`.

On a village merge the surviving village keeps its own six tokens and records that it took the other
one in, so the absorbed id keeps resolving. Blending two cultures would leave every resident of both
waking up somewhere that had never existed.

### Semantic contracts v2

Beats gained an optional `frame` and replies an optional set of move fields. Both are opt-in: every
contract written before this release behaves exactly as it did.

```json
"frame": {
  "predicate": "work_problem",
  "temporal": "current",
  "epistemic": "observed",
  "privacy": "ordinary",
  "obligations": ["decide", "clarify", "promise"],
  "referents": {"volume": "slot:volume"},
  "slots": ["volume", "damage"],
  "episode_states": ["blocked"],
  "shape": "problem_solve"
}
```

```json
"answers_obligation": ["promise"],
"targets_frame": "work_problem",
"uses_referents": ["volume"],
"commitment": "work.librarian.bring_absorbent",
"move": "boundary",
"epistemic_move": "ask_source",
"privacy_move": "keep_private",
"temporal_move": "ask_next"
```

The build then enforces four things v1 could not see:

1. every non-exit reply either fulfils an obligation the inbound beat declared or performs a declared
   topic move (`bridge`, `boundary`, `reciprocate`, `exit`);
2. a page whose beat asks a question must contain a reply that answers it;
3. every referent a reply presupposes is introduced by **every** beat that can open its page;
4. a beat's tense never contradicts the episode states it plays in — no "still" on a finished thing.

A `reported` or `rumoured` frame must name a source referent, so a rumour cannot be spoken as an
observation.

## Gestures and attention signals (1.8.3)

Two presentation layers sit on top of dialogue. A **gesture** is a short native animation a villager
plays when one of their lines actually reaches you. An **attention signal** is a small bubble over a
villager who has something new for you, opened through the hub's *Something on your mind?* answer.
The server decides both and the client draws them; neither moves a heart, writes a memory or changes a
line. They are authored in three datapack sections and a client asset set, and the three sections are
**cosmetic**: a malformed entry is skipped with one problem line in the reload report, never a
refused reload, so a broken gesture can cost a gesture and nothing else.

Every entry is one file whose `id` must equal its path (`data/mypack/conversation_expressions/bow.json`
is `mypack:bow`), with `"schema_version": 1` and no unknown fields. A file with `"enabled": false`
removes the entry of that id from lower packs (a tombstone); a higher pack overrides a lower one by
shipping the same path. `comment` is allowed everywhere and ignored. A rule naming a profile that does
not exist is dropped; a fallback chain that loops is dropped whole; a fallback naming nothing is
unlinked.

### When a gesture plays

A gesture belongs to a delivered line, never to a click: nothing plays when a reply settles, only when
its line is shown in the dialogue screen or spoken in chat after its typing delay, and a line that is
never delivered gestures nothing. The occurrences are `dialogue_delivered` (a reply), `greeting_delivered`
and `farewell_delivered` (a chat greeting or farewell that waves), `state_transition` (today only a gift
Townstead confirmed relieved a need), `attention_invitation` (below) and `player_emote_observed` (a
player's own Emotecraft emote, also below; off unless the server turns it on). A reply whose check failed
plays nothing, and a reply whose line is not delivered within 200 ticks of settling plays nothing.
Reply, greeting, farewell and gift gestures follow `[expressions] outcomeExpressions`, and greetings,
farewells, gift gratitude and invitations also `ambientExpressions`.

For a reply the gesture is resolved in this order, and nothing reads the sentence: the beat's
`expression` metadata, then a `conversations_expression` on the reply, then the semantic the reply
settled on (the one Townstead reactions are derived from: check tier, outcome and stance). Then the
highest-priority rule for the occurrence whose `when` matches (ties to the id) is the only rule
consulted; its `chance` is rolled once from the event's own seed; a weighted choice avoids the last
two profiles that villager played; and the fallback chain runs until a profile whose hands are free,
which may play while walking if the villager is walking, and which is not romantic outside an eligible
romantic context (an adult speaker, a spouse-role relationship, no rupture). A tool in the hand gets a
nod, never a hidden tool.

The villager must be alive, within 48 blocks of you, not a baby, not hard-busy, out of a danger
lockout and not mid-Townstead-reaction. Each villager waits between gestures by group (replies 40
ticks, ambient 120, and a reply also holds off that villager's ambient ones), an invitation toward the
same player waits 600, and each player is shown at most 6 ambient gestures per 1,200 ticks across all
villagers; all are in `[expressions]` in the common config. One gesture per villager at a time: a reply
outranks a greeting, farewell or state change, which outrank an invitation; a higher-ranked occurrence
replaces what is playing, and anything else waits only if the current gesture ends within 10 ticks,
one at a time.

**Audience is inherited from the line.** A public line's gesture is sent to the participant and every
player within the chat-mode overhearing radius (`chatModeAddressedRadius`, at most 32 blocks) whose
client draws gestures; a participant-only line's gesture is sent to that one player and nobody else
sees it. A rule may narrow (`"audience": "participant_only"`) but can never make a private gesture
public.

### Expression rules (`data/<ns>/conversation_expressions/<path>.json`)

```json
{
  "schema_version": 1,
  "id": "mypack:reply_grateful",
  "trigger": "dialogue_delivered",
  "when": {"semantic": "grateful", "submission_succeeded": true, "utterance_kind": "npc_line"},
  "priority": 60,
  "chance": 1.0,
  "choices": [{"profile": "mcaconversations:grateful", "weight": 3},
              {"profile": "mcaconversations:acknowledge", "weight": 1}]
}
```

| Field | Value |
|---|---|
| `trigger` | required: `dialogue_delivered`, `greeting_delivered`, `farewell_delivered`, `state_transition`, `attention_invitation`, `player_emote_observed` |
| `when` | all optional and conjunctive: `semantic` (string or array of the thirteen semantics), `submission_succeeded`, `utterance_kind` (only `npc_line`), `band` (relationship band keys), `romantic` (bool), `intensity` (`restrained`/`expressive`, the server's `[expressions] intensity`), `personality`, `personality_not`, `player_emote` (≤ 32 entries each). `player_emote` is a UUID or array of UUIDs of Emotecraft emotes: **required** for `player_emote_observed` and refused on every other trigger, and a `player_emote_observed` rule may not also name a `semantic` |
| `priority` | 0–100, default 50 |
| `audience` | `inherit_utterance` (default) or `participant_only` |
| `chance` | 0.0–1.0, default 1.0 |
| `cooldown_group` | `directed_expression`, `ambient_expression` or `invitation`; defaults by trigger (replies directed, the rest ambient, invitations their own) |
| `cooldown_ticks` | 0–24,000; overrides the group's configured cooldown for this rule |
| `choices` | 1–8 of `{"profile": "<ns:id>", "weight": 1..100}` |

The bundled rules give each of the thirteen semantics a reply gesture, with expressive variants for
`amused`, `grateful` and `warm` and romantic ones for `warm`; familiar and reserved greetings and
farewells; gift gratitude; and four answers to players' emotes (`player_wave_familiar`, `player_wave`,
`player_clap`, `player_clap_reserved`), which do nothing until a server turns them on.

#### Villagers answering a player's emote (`player_emote_observed`)

With `[expressions] playerEmoteResponses = true` in the common config (off by default) and
[Emotecraft](https://modrinth.com/mod/emotecraft) installed **on the server**, a villager who knows a
player may answer an emote that player plays nearby. The bundled rules map Emotecraft's own built-in
emotes by their UUIDs: *Waving* (`33b912f8-0aa0-45e6-a2d4-9b5677e6f35c`) gets a wave back from a friend,
confidant, partner or relative and a nod from an acquaintance or a reserved personality; *Clap*
(`96506a5e-a69c-4a18-9add-d43dfd272fa6`) gets a clap, or a nod from a reserved personality or with full
hands. To answer another emote, ship a rule naming its UUID (Emotecraft writes it into the emote's
`.json` as `"uuid"`):

```json
{
  "schema_version": 1,
  "id": "mypack:player_point",
  "trigger": "player_emote_observed",
  "when": {"player_emote": ["931b2bda-a25e-4e55-957a-88c46f5e9a7b"], "band": ["friend", "confidant"]},
  "priority": 50,
  "choices": [{"profile": "mcaconversations:acknowledge"}]
}
```

What a rule cannot change: the emote must come from Emotecraft's server, which names the player by
their own connection — a client cannot ask a villager to react, and an emote is never recognised by its
name. An emote another mod or a command forced on a player is ignored. The player must be visible
(alive, not a spectator, invisible or asleep) and not in a conversation, and each player's emotes are
considered at most once per `playerEmoteCooldownTicks` (100). One villager answers at most: the one the
player faces, then the nearest, within `playerEmoteRadius` blocks (8). It must be an acquaintance or
closer (never a stranger, never in a quarrel), in nobody's conversation, past every gesture gate above,
and able to see the player. The answer is public, an ambient gesture with the ambient cooldown and the
player's ambient budget, and is this mod's own gesture rather than an Emotecraft emote, so nobody can
answer it in turn. It changes no hearts, quests, reputation or needs.
`/conversations expressions status` says whether the observer is listening, and why not when it is not.

### Expression profiles (`data/<ns>/conversation_expression_profiles/<path>.json`)

The logical gesture the server reasons about, independent of the clip that draws it:

| Field | Value |
|---|---|
| `clip` | required; the clip id the client manifest maps (informational on the server) |
| `bones` | required, 1–6 of `head`, `torso`, `right_arm`, `left_arm`, `right_leg`, `left_leg`. This build's client poses `head`, `right_arm` and `left_arm`; the others are accepted and reserved, and legs are masked out while the villager walks |
| `max_duration_ticks` | required, 1–120. Nothing outlasts six seconds, whatever a pack says |
| `blend_in_ticks` / `blend_out_ticks` | 0–20 each, default 4 / 5; together no longer than the duration |
| `fallback_profile` | optional; what plays instead when this one cannot |
| `requires_free_hands` | optional array of `right`, `left`, `both` |
| `allow_movement` | default `true`; `false` skips the profile on a walking villager |
| `intensity` | `restrained` (default) or `expressive` |
| `requires_romantic_context` | default `false`; `true` plays only in an eligible romantic context, however it was chosen, and falls back otherwise |
| `rig` | only `mca_humanoid` |
| `root_motion`, `repeat` | accepted only as `false` and `"once"`: a gesture never moves the villager and never loops |

The bundled profiles are generated from `src/content/expressions/` by `generateConversationContent`,
which also writes their clips and the client manifest.

### The client side: manifest, clips, icons

`assets/<ns>/expressions/manifest.json` (`"schema_version": 1`, an object `profiles`) maps each of
*its own namespace's* profiles to a clip. An entry has exactly one of `clip` (a clip id, read from
`assets/<ns>/expressions/clips/<path>.json`) or `emotecraft_uuid` (a clip from the player's own
Emotecraft collection, `emotes/` in the game directory, with an optional `emotecraft_sha256`).
`sha256` pins the clip's bytes when the clip comes from the same pack as the manifest; a
higher-priority resource pack that ships the same clip path has substituted it on purpose, and that is
logged rather than refused. `source`, `author`, `license`, `references`, `modifications`,
`attribution`, `duration_ticks` and `comment` are provenance for review and ignored at runtime. A
resource pack swaps every bundled gesture by shipping the same manifest path, or one clip by shipping
the same clip path.

Clips are Emotecraft-format JSON (the bundled ones are format version 3), at most 256 KiB each and
512 per client. Only rotations are sampled: position tracks, bend tracks and the `body` root are
reported once and ignored. The bundled clips key only `head`, `rightArm` and `leftArm`, start their
first key within ticks 3–5 and return to rest by their own end. A clip that fails to parse or match its hash costs that one profile;
the server's fallback chain usually covers it.

Signal icons are `assets/mcaconversations/textures/gui/conversation_signals/<category>.png` plus
`frame.png` and `frame_contrast.png`, and the menu card draws the same art through the bitmap font
`assets/mcaconversations/font/signals.json` (private-use code points from U+E100, in a fixed order a
test holds). A resource pack restyles both by shipping the same paths.

### Attention rules (`data/<ns>/conversation_attention/<path>.json`)

A signal is one thing a villager would say to you if you asked, which this pair has not heard yet.
Providers propose it, a rule decides whether and how it shows, and the conversation it routes to must
be open right now under the same gates the hub uses — if you could not start that conversation, there
is no bubble.

```json
{
  "schema_version": 1,
  "id": "mypack:need_hunger",
  "provider": "mcaconversations:townstead_need",
  "opportunity": "hunger",
  "category": "mcaconversations:food",
  "priority": 60,
  "preview_disclosure": "category",
  "requirements": {"available_route": true},
  "urgency": 2
}
```

| Field | Value |
|---|---|
| `provider` | required: `mcaconversations:continuation` (a ready shared thread), `promise_due`, `undisclosed_situation` (always shown generic), `known_situation`, `arc_followup`, `townstead_need` |
| `opportunity` | optional narrowing within the provider: a hub domain for `known_situation` (`work`, `family`, `village`, `personal`, `everyday`), an arc id for `arc_followup`, `hunger`/`thirst`/`fatigue`/`temperature` for `townstead_need` |
| `category` | required: `mcaconversations:warning`, `follow_up`, `romance`, `friendship`, `family`, `gratitude`, `concern`, `food`, `drink`, `rest`, `temperature`, `quest`, `work`, `news`, `general` |
| `priority` | 0–100, default 50; ranks within a category class |
| `preview_disclosure` | `generic` (default), `category` or `known_subject`; the narrower of the rule and the provider wins. In this build `known_subject` shows what `category` shows; no subject text is ever sent |
| `requirements` | `adult_speaker`, `romantic_eligibility` (bools); `available_route` may only be `true`. A `romance` category forces both |
| `snooze_ticks` | 0–72,000; overrides the configured *remind me later* length for this rule |
| `invitation_profile` | optional profile played toward a player looking at the villager within 8 blocks and not already in a conversation, when the signal is new, `[attention] invitations` allows and the invitation cooldown has passed |
| `urgency` | 0–3, default 1; orders the client's cull |
| `audience`, `novelty`, `consume_on` | accepted only as `eligible_player`, `source_semantic_revision`, `matching_line_delivered` |

Novelty is remembered per player, villager and source in `data/mcaconversations_attention.dat`. A
signal is consumed when the matching line is delivered to you, not when the bubble is clicked (a
situation told on a public line is consumed for the players who overheard it too), and it returns only
when its source moves on. *Remind me later* and *stop
showing this villager's signals* are per player. Labels are `gui.mcaconversations.signal.<category>`
(`gui.mcaconversations.signal.generic` for a generic preview); the hub card's text is a fixed
translation and never names the subject.

### Directives and beat metadata

`conversations_expression` on a reply asks for a gesture explicitly: a semantic (`"grateful"`) or a
profile id (`"mypack:bow"`), bare or as `{"semantic": …}` / `{"profile": …}`. A profile id wins outright
over the rules; a semantic goes through them. A beat contract may carry the same thing as
`"expression": "<semantic or ns:profile>"`, which outranks the directive. Authored topics in
`src/content/topics/` take it on a reaction as `"expression"` and the compiler copies it into the beat.

### Overriding and removing bundled presentation

- **No gestures:** `[expressions] enabled = false` (common) or `[expressions] villagerGestures = "OFF"`
  (client).
- **One rule:** ship `data/mcaconversations/conversation_expressions/<same path>.json` with your own
  body, or `{"schema_version": 1, "id": "mcaconversations:<path>", "enabled": false}` to remove it.
- **One signal kind:** the same, under `conversation_attention/`.
- **One clip:** a resource pack with `assets/mcaconversations/expressions/clips/<path>.json`.

`datapack_samples/11-gestures-and-signals/` overrides one rule, retargets one signal and removes one
rule.

## Social 2.0 & 2.1.4 Datapack Extensions

### Declarative multi-turn social dialogues (`data/<ns>/social_dialogues/*.json`)

Datapacks can author multi-turn branching conversations directly under
`data/<namespace>/social_dialogues/*.json` without wiring MCA question files. Entries are loaded and
validated by `SocialDialogueCatalog` and executed server-side by `SocialDialogueRunner` over the
Protocol 13 native dialogue UI transport (with full revision/distance/alive guards, back-navigation,
relationship dimension deltas, cause-backed emotions, and verified social memories).

A file holds one `topics` object, and each key in it is a topic id:

<!-- social-dialogue-example -->
```json
{
  "topics": {
    "example_harvest_help": {
      "domain": "village",
      "weight": 12,
      "cooldown_days": 2,
      "entry_node": "start",
      "conditions": {
        "min_familiarity": 0.2,
        "max_resentment": 0.3,
        "professions": ["farmer"]
      },
      "nodes": {
        "start": {
          "phrase": "example.harvest.start",
          "responses": [
            {
              "id": "offer_help",
              "label": "example.harvest.r.help",
              "attitude": "friendly",
              "next": "thanks",
              "deltas": { "trust": 0.04, "familiarity": 0.03 },
              "emotion": "happiness",
              "memory": "meaningful_conversation"
            },
            {
              "id": "not_today",
              "label": "example.harvest.r.not_today",
              "attitude": "reserved",
              "end": true
            }
          ]
        },
        "thanks": {
          "phrase": "example.harvest.thanks",
          "responses": [
            { "id": "bye", "label": "example.harvest.r.bye", "end": true }
          ]
        }
      }
    }
  }
}
```

- **Topic fields:** `domain` (`work` | `village` | `personal` | `everyday` | `family`),
  `schema_version`, `weight`, `cooldown_days`, `conditions`, `entry_node` (default `start`), `nodes`
  (required), plus optional `priority_tier` (`DialoguePriorityTier`) and `preserve_warm_greeting`
  (bool).
- **`conditions` fields** (all optional): `min_trust`, `min_familiarity`, `min_respect`,
  `max_resentment`, `min_personality` (`{"<dimension>": f}`), the lists `emotions`, `roles`,
  `hobbies`, `interests`, `professions`, `ages`, `cultures`, `required_integrations` and
  `cultural_clue_or_root`, and `epistemic_requirement`, `audience_standing_check`,
  `skill_verb_gate` and `item_provenance_check`.
- **Node fields:** `phrase` (required translation key), `responses`, and optional `context_vars`
  (list of template variables resolved into the prompt).
- **Response fields:** `label` (required translation key), `id`, `attitude`, `next` (node id),
  `deltas` (`{"<relationship dimension>": f}`), `emotion`, `memory`, and `end` (bool). A response
  without `next` ends the conversation. Nodes may not lead back to an earlier node; the player's
  **Back** button covers that.
- **Effects apply once:** only the first answer to each node changes anything, and `cooldown_days`
  starts with it, so going back or reopening the topic cannot repeat a reward.
- **Triggers:** Eligible topics are proposed automatically in the Dynamic Hub (`DynamicHub`), can be
  invoked explicitly from MCA dialogue via `"conversations_social_dialogue": "<topic_id>"` (or
  `true` to auto-select the highest-fit eligible topic), or opened directly via
  `/conversations social20 dialogue open [topic]`.

### Additional registered conditions and actions (2.1.4)

| Key | Kind | Value & behavior |
|---|---|---|
| `conversations_relationship_v2` | condition | `{"min": {"<dim>": f}, "max": {"<dim>": f}}` over `RelationshipDimension` (`trust`, `familiarity`, `affection`, `respect`, `reliability`, `resentment`, `rivalry`, `romantic_interest`, `professional_confidence`, `familial_bond`). Fail-closed: empty objects or unknown dimensions are rejected at parse. |
| `conversations_role_v2` | condition | `"<role>"` or `{"any_of": [...], "not": [...]}` over `RelationshipRole`. Fail-closed on empty objects or unknown roles. |
| `conversations_custom_condition` | condition | `{"id": "<ns:id>", "params": {...}}` delegating to SPI `RelationshipConditionProvider`. |
| `conversations_custom_action` | action | `{"id": "<ns:id>", "params": {...}}` delegating to SPI `CustomDialogueActionProvider`. |
| `conversations_consequence` | action | `{"id": "<ns:id>", "params": {...}}` delegating to SPI `ValidatedConsequenceHandler`. |
| `conversations_social_dialogue` | action | `"<topic_id>"`, `true`, or `{"topic": "<topic_id>"}` launching `SocialDialogueRunner`. |

### Catalog, interiority, reload safety & ecosystem variables

- **`TopicEntry` (`conversation_catalog/*.json`):** Optional `"hub_domain"` (`work` | `village` |
  `personal` | `everyday` | `family`) routes custom topics into the Dynamic Hub without editing Java.
  Optional `"sub_gate"` (`heartstead:*`, `vampirism:*`, `social_expansion:repair`) attaches scoped
  optional-mod sub-gates cleanly. Custom catalog-declared questions are automatically protected by
  `ConversationGuard` while keeping native MCA questions (`main`, `greet`, `chat`, `joke`, `story`,
  `rumor`, `flirt`, `hug`, `kiss`) unguarded.
- **`InteriorityProfile` (`interiority/*.json`):** Optional `"voice_family"` (`plainspoken`,
  `bright`, `warm`, `quiet`, `tender`, `settled`) overrides `VoiceFamily.of(...)`, and optional
  `"personality_vector"` applies bounded `[-0.50..+0.50]` deltas per `PersonalityDimension` inside
  `PersonalityVector.derive(...)`.
- **First-load graceful fallback:** `[conversation] firstLoadGracefulFallback` (default `true`)
  falls back to the bundled baseline content if a broken third-party datapack fails validation during
  initial server boot, instead of leaving villagers without dialogue until `/reload`.
- **Ecosystem template variables & context keys:** Seven Runecraft/ecosystem variables are available
  to `conversations_say` / templates: `eco_runic_deity`, `eco_runic_race`, `eco_craft_recognition`,
  `eco_skill_verbs`, `eco_market_cause`, `eco_warfare_status`, and `eco_council_debate` (alongside
  pre-registered `mcaconversations:eco_*` `conversations_context` keys).

## Generated reports

`./gradlew build` leaves eight documents in `build/libs/reports/`, all generated and all asserted
deterministic so they can be diffed against the previous release:

| File | What it is |
|---|---|
| `adjacency.md` | Every question node, every line that can open it, every button, every reaction and every onward page. This is the reading material for the §13.4 human review. |
| `adjacency.pt_br.md` | The same document rendered through the Portuguese lang file. Key parity is satisfied by a key existing; this is how you find out whether the Portuguese conversation reads. |
| `coverage.md` | The counts: contracts, per-topic depth against each topic's own target, personality overlay coverage, chat intents, profession profiles, locale key totals. |
| `uncontracted-routes.txt` | Every `say → next` route with no beat contract. Currently empty, and the ledger that keeps it that way is `src/test/resources/legacy_unverified_routes.txt`. |
| `scenes.md` | Every scene, what gates it, what it needs bound, and where it routes. Plus the index bucket sizes, which is where a performance problem would show up first. |
| `identity-coverage.md` | The token catalog: every token, its family, weight, gates, favours, bans and conflicts, and the alias table. |
| `threads.md` | Every episode, thread and promise lifecycle, including which resolver each promise is checked by. |
| `memory-schema.md` | What gets written to a world, the configured and hard caps on every collection, which provider owns each context field, and the shape cooldowns. |

## Debug commands for bug reports

The tracing tools stay in the shipped jar. A conversation bug is almost always "the wrong line
followed the right one", and that is very hard to report without them.

| Command | Permission | What it does |
|---|---|---|
| `/conversations chat debug <message>` | op | Scores `<message>` against every live intent and prints the ranking, the winning binding, and why anything close lost. This is how you find out whether a phrase failed to match or matched the wrong button. |
| `/conversations chat debug-ask <question> <answer>` | op | Drives the villager you are looking at straight to a `(question, answer)` pair and surfaces the reply in chat. Reproduces a specific adjacency without playing to it. |
| `/conversations chat status` | any | Whether chat mode is on for the server and for you. |
| `/conversations gossip list` / `clear` | op | The gossip log the news and rumours topics read from. |
| `/conversations compat townstead status` | op | What the Townstead binding actually resolved. |
| `/conversations compat romantic status` / `probe` | any / op | Romantic Expansion load/API status, active capabilities, event/dedup counters, and live binding probe. |
| `/conversations compat socialexpansion status` / `probe` | any / op | Social Expansion load status, active capabilities, ingested exchanges/steps/purges, and live binding probe. |
| `/conversations mobcompat status` | any | MobCompat load/binding status, `[mobcompat]` config flags (including F1/M1 toggles and excluded types), and event observer state. |
| `/conversations mobcompat inspect` | op | Looked-at MobCompat character canonical UUID, actor UUID, generation, classification, standing, civilian/quest-giver flags, surrender/redemption state, tendencies, and voice sample. |
| `/conversations journal inspect` | op | Prints Social Journal note count, revision, recovery status, pending unloaded refs, last contact trace, and delivered state-change notice ledger size for the player. |
| `/conversations attention inspect` | op | Prints villager attention focus, last initiative gate/cooldown/suppression trace, and active pending state-change follow-up state. |
| `/conversations profile inspect` | op | The stable profile of the nearest villager: their interests, values, comfort, aversion, styles and origin, plus the seed they were generated from. |
| `/conversations profile tokens` | op | The whole identity catalog, by family. |
| `/conversations history inspect` | op | Every episode, opinion, observed role, thread, promise and claim the nearest villager holds; what their village keeps and what they make of it; the dynamic hub entries they would offer you; and what they share with you. |
| `/conversations history forget confirm` | op | Drops one villager's profile and history. Narrow on purpose: MCA hearts, memories, arcs and disposition are untouched, and there is deliberately no wipe-everything command. |
| `/conversations scene plan` | op | Why the scene you are in was chosen: candidate counts, every non-zero score term, the rejected finalists with the first reason each was dropped, the bound slots and where each came from. |
| `/conversations scene candidates <topic>` | op | The same, as a dry run for a topic you have not opened. Does not store a plan, so inspecting cannot change what the next real conversation says. |
| `/conversations context snapshot` | op | Every context field and its value, `~` marking the volatile ones. |
| `/conversations context capabilities` | op | The MCA binding status and what each context provider managed to supply. |

When reporting a bad adjacency, the useful pair is the node id and the button name from
`build/libs/reports/adjacency.md` plus the output of `debug-ask` on them.

## Migration notes for pack authors

Nothing here breaks a third-party pack that only uses MCA's own dialogue vocabulary. These are the
conventions this mod's own content now follows, and which its lints will hold a contributed topic to.

- **Heart numbers are gone from branching content.** `hearts`, `hearts_min` and `hearts_max` still
  work — they are MCA's conditions, not ours — but our content asks `conversations_relationship` for
  a *band* instead: `stranger`, `acquaintance`, `friend`, `confidant`, `partner`, `family`, `tense`,
  `hostile`. The band thresholds were chosen so the old gates survive exactly: `hearts_max: 24` is
  `stranger`, `hearts_max: 59` is at-most-`acquaintance`, `hearts_min: 0` is
  at-least-`acquaintance`. `RelationshipBandLintTest` fails a raw heart number in our dialogue files,
  and `migrationPreservedBehaviour` walks −100…120 hearts asserting the equivalence. Since 1.8.0
  that equivalence holds for the heart-based bands an upgraded world's legacy pairs keep; a pair that
  first meets under the social model also needs contact days and familiarity to climb.
- **Never use MCA's native `personality` condition.** It throws on an unknown id and takes the whole
  datapack reload down with it, and the id set changed between supported MCA versions. Use
  `conversations_personality`, which accepts a string or an array and scores zero on an id it does
  not know. `contentNeverUsesMcasCrashProneNativePersonalityCondition` enforces this.
- **Optional-mod professions live in that mod's own file.** A profession from Ars Nouveau, Farmer's
  Delight, Ice and Fire, More Villagers, Vampirism or Werewolves is authored in `work_<owner>.json`,
  and no optional mod appears in `mods.toml`. `OptionalProfessionIsolationTest` fails a mixed file,
  so an install without that mod loads exactly the content it can use.
- **Beat `subject` ids were renamed** in the 1.2.0 depth pass, from per-topic blanket names to what
  each beat is about. Only reply contracts using `subject:` patterns in `responds_to` read them, and
  the corpus uses exactly one such pattern; if your pack matches on a subject id, check it against
  the current names.
- **Every reply button needs a chat intent.** `ChatCoverageTest` fails a non-exit answer with no
  intent, and an intent naming a button that no longer exists. Menus (`conversations`,
  `conversations.cat.*`, `conversations.family`, `conversations.us`) and `back` are exempt: chat mode
  jumps straight to a question-and-answer pair rather than walking the menus, and "never mind" is the
  way out.
- **The family topics were re-homed in 1.8.0.** `checkin_child` and `ask_parent` were partly written
  from the wrong side, so their pages moved to the topic whose speaker they fit. Topic ids, starters and
  cooldown memories (`mcaconversations.cooldown.checkin_child`, `.ask_parent`) are unchanged. A pack
  that overrides one of these pages should check it against this list:
  - `conversations.topic.checkin_child.respond` and `.followup` keep their ids but are now the
    player's own child answering, at four ages. Their old parent-voice answers moved to the new
    `their_children` topic: `listen`/`praise`/`dismiss` to `conversations.topic.their_children.respond`,
    and `guide`/`play_along`/`scold` to `conversations.topic.their_children.followup`.
  - `conversations.topic.checkin_child.rebuffed.followup` is now
    `conversations.topic.their_children.rebuffed.followup`, and `conversations.topic.family.scolded.close`
    is reached from `their_children`.
  - `conversations.topic.ask_parent.pride` and `.event` are now `conversations.topic.checkin_child.pride`
    and `.event`, offered from `checkin_child.followup`. `ask_parent.followup` closes on the new
    `conversations.topic.ask_parent.close`.
  - New pages: `conversations.topic.checkin_child.grown.followup` and `.grown.close` (a grown child),
    and `conversations.topic.their_children.respond`, `.followup`, `.close` and `.rebuffed.followup`.
    `their_children` starts from `conversations.cat.relationships`, with its own cooldown memory
    `mcaconversations.cooldown.their_children`.
  - Lines moved with their pages: `family.child.listen`/`praise`/`dismiss`/`guide`/`play_along`/`scold`/`leave`
    became `their_children.*`, `checkin_child.rebuffed.*` became `their_children.rebuffed.*`, and
    `ask_parent.pride*`/`ask_parent.event*` became `checkin_child.pride*`/`checkin_child.event*`.
  - Beat files `checkin_child_close.json` and `repair_checkin_child_rebuffed_followup.json` are gone;
    their beats are in `interior_their_children.json`. The chat intents `checkin_child.hurt.*`,
    `checkin_child.followup.*` and `checkin_child.rebuffed.*` became `their_children.*`, and
    `ask_parent.pride*`/`ask_parent.event*` became `checkin_child.pride*`/`checkin_child.event*`.

- **Townstead reactions follow the line (1.8.3).** A `conversations_townstead_react` on a reply now
  plays when the reply's line is delivered, and only through Townstead when that line is public; see
  *Reactions* above. Reactions derived without a directive became native gestures. A pack that relied
  on a derived Townstead reaction sets `[expressions] backend = "TOWNSTEAD_LEGACY"` or adds the
  directive.

## Conventions for content that degrades gracefully

- Every result that uses a `conversations_*` action should carry a
  `{"chance": -2000, "conversations_disabled": "<feature>"}` sink (or an alternative plain-MCA result
  must exist on the same answer) so disabling a feature falls back instead of going silent.
- Don't add answers to MCA's `auto` questions (`root`, `chat`, `rumors`) — auto questions pick a
  random answer, so merging in a new one changes MCA's own behavior odds.
- Extension files must mirror the original question's top-level flags (see `main.json`).


### Stabilization behavior

See [Compatibility and integrations](docs/COMPATIBILITY.md) and [CONFIG.md](CONFIG.md) for response-offer validation, bounded reward accounting, promise observers, language authoring, and pack behavior. A full replay ledger returns `HISTORY_CAPACITY` and grants no affection; daily decisions do not consume lifetime one-shot entries.

Authored topic pools normally require three bilingual variants. An explicit `min_variants` of 1 or 2 is reserved for deliberately infrequent scenes and their precise reactions; source lint rejects it on high-frequency scenes. The compiler carries this policy into beat metadata for independent resource validation. It does not change runtime selection weights or bypass cooldowns.
