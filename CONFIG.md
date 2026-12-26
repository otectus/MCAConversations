# MCA: Conversations — Configuration

Three files, generated on first run:

| File | Scope | Holds |
|---|---|---|
| `config/mcaconversations-common.toml` | per installation, not synchronised | feature switches and debug flags |
| `<world>/serverconfig/mcaconversations-server.toml` | per world, **synchronised to every client** | gameplay values: hearing distance, the heart economy, disposition movement, villager initiative, history caps |
| `config/mcaconversations-client.toml` | per player, client only | presentation |

### Moved in 1.5.0

The values in the third column used to live in `mcaconversations-common.toml`. A common file is
loaded on both sides of a connection and synchronised on neither, so a client and a server could
disagree about how far a villager hears, how many hearts a day a conversation may pay, or how often
a villager may speak first — none of which is a decision a client gets to make. They now live in a
server file, which Forge stores per world and sends to every client on connect.

**If you had customised any of them**, copy your value into the new
`<world>/serverconfig/mcaconversations-server.toml`. The old entries are ignored and can be deleted;
nothing breaks if you leave them there. Everything you did not customise keeps the same default, so
an untouched install behaves identically. Where a section below spans two files, a note under its
heading says which of its options went where.

## `[display]` (client)

These options affect only the local player's dialogue presentation.

Since 1.7.0 the defaults are `dialogueMenuStyle = MINIMAL` and `motionMode = REDUCED`: the same
numbered menu, drawn flat, with motion limited to a fade when it opens and closes. The richer
presentation is unchanged and one setting away (`dialogueMenuStyle = "RESPONSIVE"`,
`motionMode = "FULL"`).

**Upgrading changes nothing you have already set.** Forge writes every option into
`mcaconversations-client.toml` the first time it saves the file, so an existing installation states
these keys explicitly and keeps its own values — a stored `RESPONSIVE` or `FULL` is treated as a
choice, never as a leftover default. Only a key that is absent from the file (a new installation, or
one you have trimmed by hand) picks up the new default.

| Option | Default | Meaning |
|---|---|---|
| `dialogueMenuStyle` | `MINIMAL` (`RESPONSIVE` before 1.7.0) | `MINIMAL` uses the same numbered menu drawn as flat rectangles: one panel, a hairline above the answers, a plain numeral, a stationary focus mark in the row's gutter, and no portrait or badge artwork. `RESPONSIVE` uses the full card with animations and a live speaker portrait. `MCA_ORIGINAL` leaves the dialogue UI entirely to MCA Reborn |
| `numberedResponses` | `true` | Legacy compatibility switch from 1.4.x/1.5.1. When `false`, always uses `MCA_ORIGINAL` regardless of `dialogueMenuStyle`. New installations should normally leave this `true` |
| `numericResponseShortcuts` | `true` | Allow number keys (1–9) to select visible dialogue choices. Disabled automatically when the dialogue style is `MCA_ORIGINAL` |
| `chatNumericShortcuts` | `true` | Let unmodified digits select a pending chat response when the chat input is empty |
| `showResponseControlHints` | `true` | Show keyboard and paging hints below the response list (for `RESPONSIVE` and `MINIMAL` only) |
| `motionMode` | `REDUCED` (`FULL` before 1.7.0) | Conversation motion: `REDUCED` fades the card in when it opens and out when it closes and changes everything else immediately, `FULL` uses short state-driven animation, `OFF` disables every dialogue animation instantly (including question reveal). `OFF` is the canonical way to disable all animation |
| `uiSoundVolume` | `0.65` | Volume multiplier for response focus, page turn, and confirmation sounds. Set to `0.0` to disable all UI sounds |
| `speakerNameAccent` | `true` | Render the speaking villager's name in bold and accent color when that makes the speaker unambiguous (`RESPONSIVE` and `MINIMAL` only) |
| `showSpeakerPortrait` | `true` | Show the speaking villager's portrait in the dialogue card header where the style supports it. The `MINIMAL` style intentionally omits the portrait; `RESPONSIVE` shows it when this is enabled and space allows; `MCA_ORIGINAL` follows MCA's own behavior |
| `questionRevealMode` | `OFF` | How the villager's line appears: `OFF` shows it at once; `FAST` reveals it over a few ticks (ignored when `motionMode` is `OFF` and in `MCA_ORIGINAL` mode). Any input completes the reveal instantly |
| `deliveredHistoryEntries` | `64` | How many delivered lines and sent responses the card's history drawer keeps in memory. The drawer is collapsed by default, holds only what this client actually received, is cleared on disconnect and world change, and is never written to disk or exported. `0` disables the drawer |
| `overrideTownsteadDialogueGui` | `true` | *(2.0.1+, UI selector `Dialogue menu` in `2.0.3+`)* Single client source of truth for **Dialogue menu**: `true` = **MCA: Conversations** (overrides Townstead's RPG dialogue screen cleanly at the presentation layer without touching `townstead-client.toml`), `false` = **Townstead RPG** (yields ordinary villager dialogue — both MCA Talk and Townstead's Talk key `R` — to Townstead's `RpgDialogueScreen` whenever Townstead is installed, supported, and its `[dialogue] useRpgDialogue` is `true`; otherwise falls back safely with a clear localized reason while keeping `false` saved). Also configurable via Conversation Settings (`F9`), Presentation settings (`P`), NeoForge/Forge Mod Config (`ConversationsClientSettingsScreen`), and `/conversations client settings|menu`. Townstead `CostumeTalk` and special interactions run unmodified in either mode |
| `showNativeSettingsButton` | `true` | *(2.1.4+)* Shows a small, collision-avoiding **Settings** button on native MCA villager interaction screens when the effective style is `MCA_ORIGINAL` (including when forced by `numberedResponses = false`), opening an in-place presentation drawer without replacing native MCA dialogue rendering or hiding the HUD. Regardless of this toggle, `F9` (`Conversation Settings`), `P` on `InteractScreen`, Mod Config, and `/conversations client settings|style` remain available |

#### The two card utilities

The response card carries two small overlays, opened from the buttons at the left of the footer strip
or with `H` and `P`. Both are drawn inside the response viewport, so the panel, the villager's line
and the footer stay exactly where they were; neither can submit a response, and while one is open no
key or click reaches the answer list at all. `Back`, `Esc`, `Backspace` and `Tab` close the overlay
and return the keyboard to the region it came from.

- **`H` — recent lines.** Lines delivered to the dialogue screen and synchronized responses sent
  during this connection: the speaker and their line, and your own response with its truthful status (*sent*, *accepted*, or *refused* with the
  reason the server gave). One utterance is one entry however many surfaces it appeared on. Bounded
  by `deliveredHistoryEntries` and cleared when the connection ends.
- **`P` — presentation.** `dialogueMenuStyle`, `motionMode`, `questionRevealMode`, `uiSoundVolume`
  and `showResponseControlHints`, changed with `Left`/`Right` and written straight to
  `mcaconversations-client.toml`. When `numberedResponses = false` the style row states both the
  configured style and the `MCA_ORIGINAL` it is being overridden to. `Reset to recommended` lists
  what it would change and applies it only when chosen a second time. With Townstead installed the
  pane says so: Townstead draws its own dialogue screen and these settings do not change it.

#### Support: getting the exact MCA Reborn dialogue interface

To use MCA Reborn's native dialogue menu instead of the Conversations card:

```toml
dialogueMenuStyle = "MCA_ORIGINAL"
```

Existing users with `numberedResponses = false` from 1.5.1 automatically get this behavior.

#### Support: keeping the new interface but removing animations

To use either `RESPONSIVE` or `MINIMAL` without any animation:

```toml
motionMode = "OFF"
```

#### Interaction between `numberedResponses` and `dialogueMenuStyle`

When `numberedResponses = false`, the effective dialogue style is always `MCA_ORIGINAL`, even if `dialogueMenuStyle` is set to `CINEMATIC`, `RESPONSIVE`, or `MINIMAL`. This preserves compatibility for users who explicitly disabled numbered responses in 1.5.1 to restore MCA's native interface.

Since **2.1.4**, explicitly selecting a custom style (`CINEMATIC`, `RESPONSIVE`, or `MINIMAL`) in Conversation Settings (`F9`), the `P` drawer (including on `MCA_ORIGINAL`), Mod Config, **Restore Cinematic**, or `/conversations client style <style|restore>` automatically re-enables `numberedResponses = true` so your chosen style takes effect immediately without editing `mcaconversations-client.toml`. Selecting `MCA_ORIGINAL` sets `dialogueMenuStyle = "MCA_ORIGINAL"` directly without forcing a permanent legacy override.

#### Ignored settings by style

**When using `MCA_ORIGINAL`:**

The following options are ignored because MCA Reborn owns the dialogue presentation and input:
- `motionMode`
- `showResponseControlHints`
- `showSpeakerPortrait`
- `questionRevealMode`
- `speakerNameAccent` (applied only by the Conversations renderer)
- `numericResponseShortcuts` (GUI numeric shortcuts)

Chat numeric shortcuts remain controlled by `chatNumericShortcuts`.

**When using `MINIMAL`:**

The live villager portrait is intentionally omitted regardless of `showSpeakerPortrait`. When `motionMode = FULL`, `MINIMAL` uses a restrained motion profile with no row cascade, no focus pop-out or lift, and no selection press movement, while entrance and page transitions keep a short 2-pixel slide. Other motion modes behave identically in both styles.

Focus never moves anything under `MINIMAL`: the focused row is a fill plus a two-pixel mark in its
own left gutter, the whole row is the click target, and the numeral and answer text keep the same
coordinates focused or not. Confirming a choice adds a white outline, so the two states differ by
more than a shade of grey.

#### What each motion mode animates

Scope: these are the effects MCA: Conversations draws on its own card. Where another mod owns the
dialogue screen — Townstead in particular — its screen, camera work and typewriter are its own and
are not governed by `motionMode`.

| Event | `FULL` | `REDUCED` | `OFF` |
|---|---|---|---|
| Opening the menu | short entrance (a fade, plus a few pixels of movement under `RESPONSIVE`) | one brief fade | immediate |
| A new question in the same conversation | text and answers replaced in place; under `RESPONSIVE` the rows still cascade in | immediate, panel does not move or re-fade | immediate |
| Moving focus | short eased transition | immediate | immediate |
| Selecting an answer | press and settle under `RESPONSIVE`; a colour change under `MINIMAL` | immediate | immediate |
| Expanding a clipped answer | immediate | immediate | immediate |
| Turning the answer page | short slide | immediate | immediate |
| Revealing the villager's line | `questionRevealMode`, off by default | `questionRevealMode`, off by default | never |
| Closing the menu | short fade out | the same fade out | immediate |

The entrance belongs to the menu, not to each question: a pause between two turns of a conversation
is the server thinking, and the card waits rather than closing and opening again.

#### Resource pack behavior

**`RESPONSIVE`** draws the card body as a flat, translucent dark backing that resource packs do not change. Number badges and page buttons are drawn from the vanilla `widgets.png` texture and follow resource packs that retexture it. The selection frames and scrollbar are flat colours that resource packs do not change.

**`MINIMAL`** uses flat primitives and is mostly independent of GUI textures. It still honors the active font, language, and text styling from resource packs.

**`MCA_ORIGINAL`** displays whatever MCA Reborn and the active resource pack normally render for dialogue.

## `[speech]` (client)

| Option | Default | Meaning |
|---|---|---|
| `chatModeSpeech` | `false` | Hand chat-mode villager lines (typed conversations, greetings) to MCA Reborn's own speech, once each, exactly as MCA speaks a line in its interaction screen. With the MCA Voices resource pack they stay silent, because it has no recordings for these lines; with MCA's online text-to-speech they are spoken. Option blocks and heart feedback are never spoken. New in 1.8.0 |

Off by default because it costs requests. A nearby player who overhears a public reply hears it
spoken too, and each listening client sends its own request to an online backend. Lines in the
interaction screen do not depend on this option: since 1.8.0 MCA's speech is given the sentence this
mod delivered there, rather than whichever pooled line MCA resolved last.

## `[expressions]` and `[signals]` (client) — 1.8.3

What this client draws of villager gestures and attention signals. None of it changes what the server
decides, and turning either off tells the server, which then stops sending it to this client.

| Option | Default | Meaning |
|---|---|---|
| `[expressions] villagerGestures` | `FOLLOW_MOTION` | `FOLLOW_MOTION` follows `[display] motionMode`: `FULL` plays gestures as authored, `REDUCED` (the default motion) plays a smaller version, `OFF` plays none. `ON` and `OFF` decide regardless of motion. `motionMode` itself is never changed by this |
| `[signals] attentionBubbles` | `true` | Draw the bubbles over villagers who have something new for you. The conversation menu still marks the matching entry when this is off |
| `[signals] bubbleDistance` | `12` | Blocks within which bubbles are drawn (4–32); they fade over the last two. Server interest distance and entity tracking limit it further |
| `[signals] maxVisibleBubbles` | `8` | Most bubbles at once (0–16). The villager you look at or talk to comes first, then urgency, then distance |
| `[signals] bubbleScale` | `1.0` | Size (0.5–2.0) |
| `[signals] bubbleOpacity` | `1.0` | Opacity (0.2–1.0) |
| `[signals] highContrast` | `false` | The white, heavy-outlined bubble frame |
| `[signals] mutedCategories` | `[]` | Categories never drawn on this client: `warning`, `follow_up`, `romance`, `friendship`, `family`, `gratitude`, `concern`, `food`, `drink`, `rest`, `temperature`, `quest`, `work`, `news`, `general` |
| `[signals] spokenLineBubbles` | `true` | Displays ALL MCA villager messages (MCA: Conversations, MCA Reborn, Townstead, and other add-ons) as overhead speech bubbles instead of chat, while keeping interactive Chat Mode options, player chat, and system notices in chat; dialogue GUI lines stay on screen without duplicating to chat. Bubble lines wrap up to eight rows, scale duration gently for long replies, adapt dark-chat colors for parchment contrast, and are never narrated or re-spoken |
| `[signals] spokenLineTicks` | `240` | Base duration a spoken-line bubble stays (40–1200 client ticks); messages over 40 characters automatically extend up to +360 ticks (+18s), and fade out over the last 20 ticks under `FULL` and `REDUCED` motion |
| `[signals] bubbleAvoidCeiling` | `true` | Automatically detects when overhead blocks or overhangs obscure a villager's speech or attention bubble and shifts the bubble off to the villager's clearest side for readability indoors and under low roofs |

## `[emotions]` (client) — 2.0.1

Expressive typography, WCAG-checked colors, per-glyph motion, and emotion-aware typewriter cadence for inline `<emotion>` tags and sidecars. Purely client-side and cosmetic: disabling visual effects strips tags cleanly so literal markup never appears in UI, chat, history, bubbles, TTS, or narration.

| Option | Default | Range | Meaning |
|---|---|---|---|
| `emotionalDialogueEnabled` | `true` | | Master toggle for emotional colors, emphasis, and animation across Conversations, native MCA, chat, and bubbles. When `false`, markup is still parsed and stripped cleanly |
| `emotionAnimationsEnabled` | `true` | | Enable per-glyph emotional text motion inside dialogue screens and full-motion spoken bubbles |
| `emotionAnimationIntensity` | `1.0` | `0.0`–`1.5` | Multiplier on glyph displacement amplitudes (`motionMode = REDUCED` scales further to 40%; `OFF` stops motion cleanly) |
| `emotionAnimationDurationSeconds` | `6.0` | `0.0`–`60.0` | Maximum seconds looping glyph animations play per line before smoothly settling (`0.0` keeps persistent motion active continuously) |
| `emotionTypewriterPacing` | `true` | | Modulate reveal cadence with per-emotion speed, deterministic jitter, and punctuation pauses (respects `questionRevealMode` and `motionMode`) |
| `emotionChatFormatting` | `true` | | Apply static emotion styling (colors/italic/underline/bold without motion) to villager lines in chat and proximity chat |

The card's settings pane carries the everyday switches — villager gestures, attention bubbles, spoken lines in bubbles — and,
while you are talking to a villager who is showing you a signal, *remind me later* (hides that signal
for the server's snooze interval; it stays new), *hide this villager's signals* (until
`/conversations attention clear-snooze`) and *hide signals like this* (adds the category to
`mutedCategories`). All three are cosmetic and change nothing about the villager or the conversation.

## `[features]`

| Option | Default | Effect when disabled |
|---|---|---|
| `enableTopics` | `true` | Every converted topic falls back to its legacy one-line result and returns to its category — the branching trees are not entered at all. Distinct from `enableBranching`, which keeps the topics but disables the trees behind them |
| `enableStates` | `true` | conversation states (grateful, grieving, elated, annoyed, smitten, proud) are neither recorded nor referenced |
| `enableTemplates` | `true` | templated lines render with neutral fallbacks ("someone", "the village") |
| `enableGossip` | `true` | no events are detected or told; the "news" topic answers "quiet week" |
| `enableQuests` | `true` | MCA: Quests integration is inert: the four `conversations_quest_*` conditions score 0, quest lines aren't voiced, and finished quests seed no gossip. Only ever active when the `mcaquests` mod is installed. Note that `conversations_quest_available` is always about the villager in front of you, so `scope` does not apply to it |
| `enableCrime` | `true` | MCA: Crime integration is inert: the four `conversations_crime_*` conditions score 0, the `crime.*` context fields read UNAVAILABLE, witnesses write no memory and Crime's guard lines are not voiced. Only ever active when the `mcacrime` mod is installed (1.8.0). |
| `enableWeatherLines` | `true` | weather-aware lines are off; the `conversations_weather` condition and the `world` feature flag score as disabled |
| `enableBranching` | `true` | converted topics fall back to their 1.0.0 one-line result and return to the category, payout and all. Nothing is ever left as an empty page: each starter carries an explicit legacy fallback |
| `keepDialogueGuiOpen` | `true` | native MCA dialogue buttons (`Chat`, `Rumors`, `Tell joke`, `Hug`, etc.) and non-container actions revert to MCA's default behavior of closing the GUI screen and printing replies only in chat. `Trade`, `Inventory`, `Pick up`, *(2.0.3)* `Go home`, and `Other` (`mcamobcompat_other`) always leave the GUI |

### `hubEntryMode` (default `ADDITIVE`)

How the Conversations hub is reached from MCA's villager **interaction screen**. Replaces the old
boolean `replaceChatWithConversations`, which had no setting for "both work".

| Mode | MCA's Chat answer | Conversations button |
|---|---|---|
| `ADDITIVE` *(default)* | unchanged | visible, as its own entry |
| `REPLACE` | opens the Conversations hub | hidden, so there is only one way in |
| `HIDDEN` | unchanged | hidden |

This is **not** chat mode. `enableChatMode` is about talking to villagers in normal chat with
natural language; `hubEntryMode` only decides which button opens the hub inside MCA's GUI. They are
independent — chat mode works in all three modes.

**No mode affects MCA's own AI chat**, which is triggered by naming a villager in normal chat and
never routes through the dialogue system this mod hooks.

**Upgrading:** the old key is gone and existing configs land on `ADDITIVE`, a superset of both
previous settings. Set `hubEntryMode = "REPLACE"` (old `true`) or `"HIDDEN"` (old `false`) to
reproduce the old behaviour exactly.

Feature toggles act through the `conversations_enabled`/`conversations_disabled` dialogue conditions and
server-side early-outs — content degrades to fallback lines rather than disappearing mid-tree.

An id neither condition recognises does not count as enabled or as a working kill-switch: it resolves
to no feature at all, so both `conversations_enabled` and `conversations_disabled` score 0 on it.
Content that names a misspelled id is therefore invalidated rather than switched on, and the mistake
is logged once at WARN naming the raw id (`FeatureId`, `McaConversationsConfig.warnUnknownFeature`;
see DATAPACK.md for the full id list).

## `[dynamic]` — living histories

> `maxInitiativesPerVillagerPlayerDay`, `initiativeCooldownTicks` and `dynamicTopicSlots` live in the **server** file; the switches and `debugDirector` live in the **common** file.

Every switch here has an off state that reproduces the static conversation exactly. The layer is
additive: with `enabled = false` the complete hand-authored corpus is selected by the same static
routers it always was, and
nothing new is read, written or generated.

| Option | Default | Effect |
|---|---|---|
| `enabled` | `true` | Master switch. Off means no scene is ever planned, every `conversations_scene` condition scores 0, and every dynamic route takes its sink. |
| `identityEnabled` | `true` | Two interests, two values, a comfort, an aversion and three styles per villager, generated once from the world seed and their UUID and never rerolled. Off means no profile is generated or persisted and selection is identity-neutral. |
| `episodesEnabled` | `true` | Villagers carry concrete situations between conversations with states that change. Off means only evergreen scenes are selected and no promise is ever created. |
| `socialOpinionsEnabled` | `true` | Bounded, *caused* social knowledge: opinions of named neighbours and the observed roles they hold — coworker, mentor, customer, someone avoided. Never a resident-by-resident graph: an edge needs a family tie, shared work or an observed event. |
| `villageCultureEnabled` | `true` | Shared village tokens residents can agree or disagree about. |
| `maxInitiativesPerVillagerPlayerDay` | `1` | How often one villager may raise an unprompted initiative per player per day. Only an emergency (`ACUTE`) escapes this daily cap; village news / state changes (`STATE_CHANGE`), due promises, repairs, and remarks are all rationed by it, persist per-player notice revisions across restarts so crowds never repeat the same news, and wait out both `initiativeCooldownTicks` and the shared per-player `ambientPlayerCooldownTicks`. `0` disables villager initiative entirely. |
| `initiativeCooldownTicks` | `300` | Real-time floor between two unprompted lines from the same villager to the same player, whatever the daily budget still allows (300 = 15 s). This is the backstop that stops a villager talking at somebody standing next to them; the daily budget is what keeps the day quiet. Range 20–24000. |
| `dynamicTopicSlots` | `3` | Context-specific entries above the six fixed hub categories. `0` keeps the six fixed categories alone. |
| `debugDirector` | `false` | Log why each scene was chosen. Verbose; for authoring. |

## `[topics]`

Server file. Which catalog topics a villager still offers a player.

| Key | Default | Meaning |
|---|---|---|
| `hideExhaustedTopics` | `true` | Hide a catalog topic from a villager's list once **this player** has discussed it with **this villager** to the end. "To the end" means the villager answered at least one real reply inside the topic and the player then left it through the dialogue — the leave answer, or an answer that returns to the category. Leaving on the opening page, closing the screen, walking away, disconnecting, or being brushed off by a guarded villager does not count. Tracked per player and per villager: other villagers still offer the topic, and other players still get it from this villager. Completion is always recorded, so switching this back on hides topics finished while it was off. Topics flagged `repeatable` in the conversation catalog (check-ins, news, rumours, what they noticed, weather, season, the day, shared history, work offers, standing and the Capitals and Townstead topics) are never hidden. When a category has nothing left the villager says so once and the page keeps its Back entry. The record lives in the progress ledger (`data/mcaconversations_progress.dat`), so it goes with the villager on death and follows `rpg.dispositionStaleDays` pruning like milestones do. |

## `[history]`

> `enabled` lives in the **common** file; every cap below it lives in the **server** file.

| Option | Default | Effect |
|---|---|---|
| `enabled` | `true` | Persist episodes, threads, promises, claims and opinions to `data/mcaconversations_history.dat`. Off means nothing new is written and the existing arcs, milestones, affection budgets and disposition vectors are untouched. |
| `episodeRetentionDays` | `32` | Days a resolved episode stays callable before it is compressed and pruned. |
| `activeEpisodeCap` | `6` | Simultaneous live episodes per villager. Over the cap the least salient is *abandoned* — a state a scene can speak from — never silently deleted. |
| `resolvedEpisodeCap` | `24` | Resolved episodes kept as remembered history. |
| `openThreadCapPerPair` | `8` | Storage bound, not a menu size: only the highest-priority item in each category is ever offered. |
| `commitmentCapPerPair` | `8` | An outstanding promise is never evicted to make room. |
| `playerClaimCapPerPair` | `16` | Things the player has told one villager about themselves. |
| `socialEdgeCapPerVillager` | `16` | Opinions one villager may hold about named neighbours, and separately the observed roles they may hold. |
| `topicRecencyCapPerPair` | `32` | Entries per repetition-suppression level. |

Every cap is clamped to a hard ceiling the store enforces whatever the file says, so a mis-set value
can make the mod remember *less* but never make a save grow without bound. The configured and hard
numbers are both printed in `reports/memory-schema.md`.

## `[group]`

| Option | Default | Effect |
|---|---|---|
| `enabled` | `false` | Allow a second and third villager to join with a contracted interjection. Off by default: group scenes are chat-only for now, and every interjection must answer the beat just spoken and rest on a footing its speaker actually has. Five shapes exist and nothing else is allowed — corroborate something public, differ about a preference, add a detail from the same trade, remember a family event differently, or say that a thing is not yours to tell. |
| `maxSpeakers` | `3` | Hard cap including the lead villager. |

## `[gift]`

| Option | Default | Range | Meaning |
|---|---|---|---|
| `giftMemoryPerPlayerCap` | 16 | 1–256 | most recent gifts remembered per player (one per villager, oldest dropped) |
| `gratitudeWindowTicks` | 24000 | 1200–168000 | how long a villager stays "grateful" after an accepted gift |

## `[states]`

Conversation states are short-lived moods an event leaves on a villager that colour its dialogue for a
while. Each value is a duration in game ticks (24000 = 1 MC day); all require `enableStates`. Dialogue
gates on them with a plain `{"memory": {"id": "mcaconversations.state.<name>"}}` condition.

| Option | Default | Range | Meaning |
|---|---|---|---|
| `stateGriefWindowTicks` | 48000 | 1200–168000 | residents stay "grieving" after a death in their village |
| `stateElatedWindowTicks` | 24000 | 1200–168000 | residents stay "elated" after a birth or marriage in their village |
| `stateAnnoyedWindowTicks` | 12000 | 1200–168000 | a villager stays "annoyed" at a player who struck it |
| `stateSmittenWindowTicks` | 24000 | 1200–168000 | a villager stays "smitten" after a gift given while very fond |
| `stateProudWindowTicks` | 24000 | 1200–168000 | a villager stays "proud" of a player who completed a quest for it (needs MCA: Quests) |
| `stateSmittenMinHearts` | 100 | 1–1000 | minimum hearts at gift time for the gift to also make the villager "smitten" |

## `[world]`

| Option | Default | Meaning |
|---|---|---|
| `enableWeatherLines` | `true` | enable weather-aware lines: the `weather` template variable and the `conversations_weather` dialogue condition (buckets: `clear`, `rain`, `storm`) |
| `enableSeasonLines` | `true` | enable season-aware lines: the `season` template variable and the `conversations_season` condition (buckets: `spring`, `summer`, `autumn`, `winter`). Read from **Serene Seasons** when installed, else derived from the world day |
| `enableHolidayLines` | `true` | enable festival-day lines: the `holiday` template variable and the `conversations_holiday` condition (buckets: `spring_bloom`, `midsummer`, `harvest_festival`, `midwinter`, `none`). Always calendar-based |
| `seasonYearLengthDays` | 96 | length of a year in MC days for the calendar season/holiday dates (four equal quarters from spring at day 0); range 4–4096. Default 96 matches Serene Seasons' default 24-day seasons |

## `[gossip]`

| Option | Default | Range | Meaning |
|---|---|---|---|
| `gossipScanIntervalTicks` | 600 | 100–24000 | ticks between village relationship scans (600 = 30 s) |
| `gossipRetentionDays` | 7 | 1–64 | MC days an event stays tellable |
| `maxEventsPerVillage` | 32 | 4–256 | retained events per village (oldest dropped) |
| `detectMarriage` / `detectDivorce` / `detectDeath` / `detectBirth` | `true` | | per-event-type detection toggles |
| `detectArrival` / `detectDeparture` | `true` | | notice villagers moving into / away from a village (residency-set diffing) |

Scan cost: one nearest village per online player per interval, deduplicated. Relationship detection reads
loaded residents only; arrival/departure reads the village's stored residency set (load-independent) and
diffs it against a persisted snapshot — both negligible on `/forge tps`.

**`gossipScanIntervalTicks` sets the period of all of this mod's maintenance (1.8.0).** Until 1.8.0
the gossip scan, the three store prunes, the rumour sweep, the session sweep and the court poll all ran
on the same tick. They are now spread across the interval: gossip at its start, the session sweep an
eighth of the way in, rumours at a quarter, the disposition and progress prunes at half, the history
prune at three quarters, and the court poll seven ticks after its own interval begins. The
greeting scan and the Townstead dialogue sweep keep their 40-tick period, but the players are spread
across those 40 ticks by their UUID instead of all being scanned on one. Each piece is bounded and
resumes where it stopped:

- a relationship scan observes at most 128 loaded residents of a village and carries on with the rest
  at the next scan, so a village that fits in one batch — nearly all of them — is observed whole every
  scan, as before;
- the disposition and progress prunes examine 64 villagers per run, and start a new pass at most once
  per in-game hour;
- the history prune examines 64 villagers per run, and starts a new pass only when the in-game day has
  changed.

The work and the expiry rules are the same, and the pacing never discards durable history. On a large
store an expired record can wait a few minutes longer to be removed, because it is reached in
batches. No option was added. `/conversations perf status` reports what each piece
costs per tick over the last minute (p50, p95, max) and how many items the bounded sweeps examined;
`/conversations perf reset` clears it.

## `[rpg]`

> The three `enable*` toggles and `debugRpg` live in the **common** file; the four `disposition*` numbers live in the **server** file.

The 0.7.0+ RPG layer: an internal per-(villager, player) **disposition vector** (trust, respect,
warmth, attraction, tension, familiarity) that gates and voices dialogue, and **dialogue checks**
with crit/success/partial/rebuff outcomes. Hearts remain MCA's only visible relationship number —
the vector never grants hearts. Every toggle degrades to a documented simpler behavior; everything
off is exactly the 0.6.0 experience. See DATAPACK.md → *The disposition vector & dialogue checks*.

| Option | Default | Range | Meaning / off-state |
|---|---|---|---|
| `enableDispositions` | `true` | | master toggle for the vector. Off: no vector state is read or written, disposition-gated results never match (their authored fallbacks fire), checks run on a hearts-only formula |
| `enableChecks` | `true` | | master toggle for dialogue checks. Off: checked stances resolve through their plain fallback result (0.6.0-style single outcome) |
| `enableCheckTiers` | `true` | | four-tier outcomes. Off: binary — crit collapses into success, partial into rebuff |
| `dispositionGainMultiplier` | 1.0 | 0.0–4.0 | scale on all disposition gains and losses (0 freezes the vector) |
| `dispositionDecayMultiplier` | 1.0 | 0.0–4.0 | scale on drift back toward the personality baseline (0 = never drifts) |
| `dispositionDailyAxisCap` | 8 | 1–50 | per-axis, per-MC-day cap on total disposition movement (anti-farming) |
| `dispositionStaleDays` | 0 | 0–365 | prune records untouched this many MC days (0 = only prune on villager death) |
| `debugRpg` | `false` | | INFO-level logs for disposition reads/writes, check inputs, tier selection |

## `[conversation]`

> Everything here except `debugBranching` lives in the **server** file.

The branching-conversation economy. Hearts move on what you **say back** — never on asking,
navigating, or leaving. Every conversation-sourced heart change passes through a guarded ledger:
the authored delta is scaled by the multiplier, clamped by the depth class's per-conversation
budget, clamped again by the per-day budget, diminished on repeat, and applied at most once per
transaction. These caps stay active even with the disposition vector switched off.

| Option | Default | Meaning |
|---|---|---|
| `conversationHeartMultiplier` | `1.0` | Scale on every conversation heart change, both directions. `0.0` makes conversation heart-neutral while the trees, vector and arcs still run |
| `conversationDailyPositiveCap` | `8` | Per-villager, per-player, per-MC-day ceiling on hearts **gained** from conversation |
| `conversationDailyNegativeCap` | `10` | Per-day floor on hearts **lost**, as a positive number. Counted separately, so antagonising a villager never manufactures room to earn more back |
| `strongerNegativeOutcomes` | `false` | Double authored negatives before the caps, for players who want dismissiveness to bite harder |
| `conversationSessionTimeoutTicks` | `1200` | How long a conversation survives without activity before its per-conversation budget resets (1200 = 60 s). Sessions never persist across a restart; arcs, milestones and daily budgets do |
| `debugBranching` | `false` | Verbose logging: topic and node transitions, decision ids, check inputs and tier, requested vs applied hearts, vector deltas, arc and milestone moves |

Per-conversation budgets come from the topic's depth class rather than a config knob, so an
operator has four numbers to reason about instead of forty:

| Depth class | Gain per conversation | Loss per conversation |
|---|---:|---:|
| Quick (weather, food, the day) | +2 | −3 |
| Standard (work, village, news) | +4 | −5 |
| Deep / Relationship (fears, secrets, family) | +8 | −10 |
| Service (a work offer) | +2 | −2 |

One honest wrinkle: MCA itself doubles a **negative** heart change for a `SENSITIVE` villager,
inside its own reward path and therefore after these caps. The budget bounds what this mod grants;
MCA's personality rule can still amplify a granted loss.

### How long a discussion lasts (1.7.1)

These are about the discussion itself rather than the hearts it pays: how far apart you may stand,
and how the server tells a player who is reading from a client that has stopped being there. All of
them live in the **server** file. The *continued* distance is not MCA's reach: opening a
conversation still needs an ordinary interaction, so raising it lets you walk further while talking
and never lets anybody start talking from further away. Chat mode keeps its own hearing radii in
`[chat]`; they are a separate question and are unaffected by these.

| Option | Default | Range | Meaning |
|---|---|---|---|
| `continueDistance` | `16.0` | 1.0-64.0 | How far apart you may be and go on talking, in three dimensions. Standing exactly this far apart is still in range. Was a fixed 8 blocks before 1.7.1 |
| `immediateCloseDistance` | `24.0` | 1.0-128.0 | Past this the conversation ends at once, with no grace. A value below `continueDistance` is raised to it, which simply removes the grace band |
| `distanceGraceTicks` | `20` | 0-1200 | How long you may stand between the two distances before the conversation ends (20 = 1 s). The window stays readable, but no answer or topic change may run from out there, and walking back inside clears the timer. `0` ends it the moment you separate |
| `guiLeaseTicks` | `100` | 0-24000 | How long a dialogue window may go without reporting itself before the villager is released (100 = 5 s). This is what frees a villager from a crashed client or a window that vanished; an open window renews it continuously, so reading for minutes never expires it. `0` switches the lease off |
| `holdVillagerDuringInteraction` | `true` |  | Hold a villager still and facing you while you are talking. Off gives up only the movement hold; every lifecycle rule still applies |
| `attackReopenDelayTicks` | `100` | 0-24000 | How long after an attack before that villager will talk again (100 = 5 s). Ongoing danger keeps refusing regardless |
| `attackedBehavior` | `NATIVE_COMBAT` |  | What an attacked villager is free to do once the conversation has ended. `NATIVE_COMBAT` leaves MCA's own reaction alone, so a guard is still a guard; `RETREAT` asks even a combat profession to break away first |
| `interruptOnImmediateDanger` | `true` |  | End the conversation when the villager is in immediate danger, so they can flee rather than standing in a fight to finish a sentence |

The heartbeat cadence the lease is renewed on is an internal constant (20 ticks), deliberately not a
setting: it is an implementation detail of the window, and the lease above is the number that
decides anything.

## `[social]`

> Server file. New in 1.8.0.

How well a villager knows you. Hearts stay MCA's one visible relationship number; these settings
decide what a villager may **assume** about you, so a first meeting sounds like one and a friendship
has to be lived rather than bought. The full model — bands, roles, contact days and the upgraded-world
import — is in `DATAPACK.md` under *Relationship bands*.

| Option | Default | Range | Meaning |
|---|---|---|---|
| `relationshipAwareDialogue` | `true` | | Let familiarity and repeated meetings, not hearts alone, decide how close a villager treats you. Off keeps the older heart-only bands; family roles, ruptures and the stranger-safe greetings apply either way |
| `legacyRelationshipMigration` | `true` | | In a world that existed before this mod tracked relationships in it — upgraded from before 1.8.0, an MCA world adding this mod, or one that ran with history off — treat a villager who already had positive hearts with you, or is family, as someone you know. Settled once per pair, at the first exchange; nothing is invented, zero-heart pairs stay strangers, and a brand-new world never imports anything |
| `acquaintanceFamiliarity` / `acquaintanceDays` | `8` / `2` | 0–100 / 1–365 | Familiarity, and separate days with a real exchange, before a villager counts you as an acquaintance. No hearts are needed |
| `friendHearts` / `friendFamiliarity` / `friendDays` | `60` / `20` / `4` | 1–100 / 0–100 / 1–365 | What friendship needs, all together; trust must also be at least the villager's resting trust |
| `confidantHearts` / `confidantFamiliarity` / `confidantDays` | `80` / `40` / `8` | 1–100 / 0–100 / 1–365 | What confiding needs, all together |
| `confidantTrustMargin` | `10` | 0–100 | How far above their resting trust a villager must trust you to confide. Ignored while the disposition vector is off |
| `ambientPlayerCooldownTicks` | `200` | 0–24000 | After one villager greets you as you pass, how long before any other villager may (200 = 10 s). Each villager still greets you at most once a day |

The thresholds are normalised into a coherent ladder when read: a friend never needs less than an
acquaintance, nor a confidant less than a friend, so a mistyped value can loosen or tighten the
progression but never invert it.

Greeting frequency also follows the relationship, on top of `chatModeGreetChance` and the personality
weighting: a stranger ×0.35, someone you have met or an acquaintance ×0.7, a friend or closer ×1,
someone you are on bad terms with ×0.25, a hostile villager ×0.1.

## `[chat]`

> `chatModeRadius`, `chatModeAddressedRadius`, `chatModeStickinessTicks`, `chatModeGreetChance` and `chatModeAttentionTicks` live in the **server** file — they decide whether a villager answers at all. The rest lives in the **common** file.

Chat mode (since 0.8.0): talk to villagers by typing in the vanilla chat box; they answer in chat through
the same dialogue engine as the GUI. **On by default.** Per-player opt-out: `/conversations chat off`.
Ops can inspect matching live with `/conversations chat debug <message>`.

| Option | Default | Range | Meaning |
|---|---|---|---|
| `enableChatMode` | `true` | | master switch — off restores the exact pre-chat-mode experience |
| `chatModeDefaultOn` | `true` | | players are opted in before ever running `/conversations chat on` |
| `chatModeRadius` | `12.0` | 1–64 | ambient hearing radius (blocks) for unaddressed messages |
| `chatModeAddressedRadius` | `24.0` | 1–96 | radius when the villager is named or sticky ("calling out") |
| `chatModeStickinessTicks` | `600` | 0–72000 | how long the last conversation partner stays the default target |
| `chatModeLookConeDegrees` | `25.0` | 0–90 | half-angle of the look-at targeting cone (0 disables) |
| `chatModeMaxResponders` | `2` | 1–5 | max villagers answering one ambient message |
| `chatModeMinScore` | `0.55` | 0–1 | match-confidence threshold for addressed messages |
| `chatModeAmbientMinScore` | `0.75` | 0–1 | stricter threshold for ambient messages (raise on chatty servers) |
| `chatModeReplyDelayTicks` | `15` | 0–100 | base humanized reply delay (scaled by line length) |
| `chatModeCooldownTicks` | `40` | 0–1200 | per-player floor between processed messages (anti-spam) |
| `chatModePublicReplies` | `true` | | villager replies are shown to other players within the addressed radius (everyone in range reads the same wording — the line's variant is chosen once, server-side) |
| `chatModeShowHeartChanges` | `true` | | subtle `(+2 ♥)` feedback, once per exchange, speaker-only |
| `chatModeMessageFormat` | `%1$s: %2$s` | | chat line template (`%1$s` villager name, `%2$s` line) |
| `chatModeMuteTicks` | `6000` | 200–72000 | duration of a "stop talking" mute, per villager↔player pairing |
| `chatModeInsultDetection` | `true` | | obvious insults get an in-character rebuke + ANNOYED (never censors) |
| `chatModeLocalChat` | `false` | | **EXPERIMENTAL** — proximity/RP chat: opted-in players' chat becomes radius-local unsigned text and global chat effectively goes away for them (still logged to console). Default flipped to `false` in 0.8.1 — safe for solo/RP packs; on public servers understand the chat-signing and moderation implications first |
| `chatModeGreetOnApproach` | `true` | | villagers may greet a player entering the radius (once per villager/player/day) |
| `chatModeGreetChance` | `0.35` | 0–1 | daily greet chance, scaled by personality (outgoing ×1.5, reserved ×0.5); deterministic per day |
| `chatModeTypingAttention` | `true` | | nearby villagers stop and face a player whose chat box is open |
| `chatModeAttentionTicks` | `600` | 0–72000 | how long a conversation partner stays put facing you after the last exchange (0 disables) |

## `[townstead]`

The optional [Townstead](https://www.curseforge.com/minecraft/mc-mods/townstead) integration. **With
Townstead not installed, none of this does anything and nothing changes**: every Townstead dialogue
condition scores `0`, every Townstead template variable falls back to its neutral wording, no
Townstead class is ever loaded, and every existing seeded check resolves exactly as it does today.

Supported Townstead range: `[0.7.5,0.9)`. Verified by binding probes against the published jars of
`0.7.6` (legacy facade) and `0.8.0` (public API v1, with MCA `7.7.1-beta.5`, the build 0.8.0 pins);
`0.7.5`, `0.7.7` and any `0.8.x` after `0.8.0` are admitted by the range but were not probed for this
release. Conversations reads Townstead state and never writes it — needs, schedules, professions,
skills, roots, genes, the calendar, buildings, village spirit, work orders, hangouts and the
Switchboard all stay Townstead's to own. The things Conversations does tell Townstead are a measured
heart change, a typed-chat conversation opening and closing, an authored, heart-neutral reaction and,
on 0.8.0, a committed milestone (a kept promise, a reconciliation) as a Chronicle moment.

**Two adapters, one per runtime.** A Townstead that publishes its versioned API (`api.v1`, 0.8.0 and
later) is bound through that public API only; an older one through the 0.7.x facade adapter, as before.
The startup log line names which, Townstead's version, the API revision, and how many of that adapter's
capabilities bound (14 for the legacy facade, 26 for API v1), or lists the members that did not.
`/conversations compat townstead status` shows the same at any time, plus the world's Switchboard, the
event feed, dialogue ownership and Chronicle counters; `topics` explains why each *Life here* topic is or
is not offered to the villager in front of you (`probe`, `snapshot` and `explain` go deeper for operators).

**The world's Switchboard is respected.** On 0.8.0 a Townstead system a world switches off (careers,
work, shifts, hangouts, reactions, roots, cultures, chronicles, politics, spirit, calendar…) turns off
only what depends on it here — its topic, its context fields, its conditions — never the whole
integration, and a change takes effect for the next choice without a restart. The switches below are
combined with it: each feature runs only when both this file and the world allow it.

Townstead's own RPG dialogue screen gains numbered choices: drawn by Townstead itself on 0.8.0 (at
`numberedResponses`), and only selectable by number key when `numericResponseShortcuts` also allows it.
What each switch governs is described in [`DATAPACK.md`](DATAPACK.md) under *Townstead*.

| Option | Default | Range | Meaning |
|---|---|---|---|
| `enabled` | `true` | | master switch. Off, Conversations behaves exactly as though Townstead were absent |
| `contentEnabled` | `true` | | offer the *Life here* hub category and its eight topics (wellbeing, daily rhythm, work and mastery, age and life, roots, home and place, community, calendar), the Townstead-aware scenes in existing topics, and the `townstead.*` context fields |
| `contextConditionsEnabled` | `true` | | let the `conversations_townstead*` dialogue conditions read Townstead state. Off, they score `0` and authored fallback branches fire instead |
| `contextCheckFitEnabled` | `true` | | let an authored `townstead_fit` block colour a dialogue check. Off, the term is exactly `0` |
| `reactionsEnabled` | `true` | | fire Townstead reactions on conversation outcomes. Every bundled reaction is heart-neutral. **Townstead can only play a reaction through Emotecraft**, so without that mod this degrades to no reaction rather than to an error. Since 1.8.3 this governs explicit `conversations_townstead_react` directives and the `TOWNSTEAD_LEGACY` expression backend; this mod's own gestures follow it through `[expressions] outcomeExpressions` |
| `emotionEffectsEnabled` | `true` | | supply Conversations emotion tags inside Townstead's RPG dialogue typewriter. Client side only; never leaks markup into chat mode, system chat, TTS or base MCA UI |
| `scheduleRespectEnabled` | `true` | | let a villager's Townstead shift affect greetings, ambient replies, deep-topic availability and how firmly chat mode holds their attention. Off, a working villager is interrupted exactly as before |
| `typedChatDialogueTrackingEnabled` | `true` | | tell Townstead when a typed-chat conversation opens and closes, so its `in_dialogue_with_player` and `dialogue_just_ended` tags are true for chat mode as well as the RPG screen |
| `giftNeedObservationEnabled` | `true` | | after an accepted gift, re-read the villager's needs a tick later and only then let gratitude lines claim it helped. Conversations never fills a need itself |
| `gossipEnabled` | `true` | | let the existing village gossip sweep also notice Townstead changes: need crises and recoveries, profession progress, newly learned skills, life-stage and birthday milestones, buildings appearing and disappearing, and village spirit shifting |
| `customPersonalityProfilesEnabled` | `true` | | match a Townstead custom personality to its exact interiority profile before falling back to the MCA personality it is based on |
| `workTopicsEnabled` | `true` | | Townstead 0.8.0+: let a villager talk about the worksite they run and its orders — what they are making, whether the work is paused. Only what Townstead's read-only work API establishes is said: never a progress count or a missing ingredient. Also needs the world's `careers` and `work` systems |
| `hangoutContextEnabled` | `true` | | Townstead 0.8.0+: let a hangout visit (on the way, there, interrupted) shape what a villager says. Chat attention never stops a visiting villager or takes their seat whatever this switch says; that follows the world's `hangouts` system alone. Also needs the world's `hangouts` system |
| `cultureTopicsEnabled` | `true` | | Townstead 0.8.0+: let the settlement's registered Townstead culture inform village-culture talk and the `townstead_cultures` token mapping. The settlement's culture, never a villager's upbringing. Also needs the world's `cultures` system |
| `thermalDialogueEnabled` | `true` | | Townstead 0.8.0+: cold and heat check-ins from Townstead's own body-temperature band, for villagers whose temperature it simulates. Never claims a coat, fire, drink or building will help |
| `chronicleImportsEnabled` | `true` | | Townstead 0.8.0+: let what a villager has heard (Townstead's belief-side known stories) colour a line. Wording only: never satisfies anything that decides rewards, quests or crime. Read in the background in small pages; dialogue never waits for the archive. Also needs the world's `chronicles` system |
| `chroniclePublicationsEnabled` | `true` | | Townstead 0.8.0+: record a committed milestone — a kept promise, a repaired quarrel — as a Chronicle moment, at most once each, through the external templates this mod ships. Also needs the world's `chronicles` system |
| `calendarSource` | `AUTO` | `AUTO`, `TOWNSTEAD`, `SERENE_SEASONS`, `BUILTIN` | which mod decides the narrative date and season. `AUTO` prefers Townstead when healthy, then Serene Seasons, then the built-in calendar. Exactly one source ever answers, so two installed calendars cannot contradict each other in one conversation |
| `useLegacyHolidayFallbackWithTownstead` | `false` | | when Townstead owns the calendar and no `townstead_holidays` mapping matches today, fall back to the built-in fixed festival cycle. Off by default because that cycle is keyed to Conversations' own year length and would land on unrelated dates in a Townstead calendar |
| `maxCheckFit` | `8` | 0–14 | hard clamp on the `townstead_fit` dialogue-check term, in points. Kept below the 15-point tier margin so Townstead state can colour a borderline exchange without deciding one |
| `contextCacheTicks` | `20` | 1–100 | how long a Townstead context read is reused by the chat scans. Dialogue evaluation always caches for exactly one tick regardless, because MCA scores many candidate results for a single click |
| `needCrisisCooldownDays` | `2` | 0–60 | days before the same villager can produce another need-crisis rumour |
| `buildingRemovalConfirmScans` | `2` | 1–10 | how many consecutive sweeps must agree a known building is gone before that becomes news. Guards against a reload transient reading as a demolition |
| `debug` | `false` | | log every Townstead reaction attempt (played or declined, with its tags), every gift observation and every Chronicle publication |

Persona protection and duplicate prevention have no switch: they are correctness, not options. A
villager Townstead recognises as one of its authored Personas keeps its own screen, menus and stories,
and Conversations offers it nothing generic by any route (see *Townstead* in `DATAPACK.md`).

## `[expressions]` and `[attention]` (common) — 1.8.3

Server-side decisions: whether villagers gesture and signal at all, and how often. Clients can draw less,
never more.

| Option | Default | Meaning |
|---|---|---|
| `[expressions] enabled` | `true` | Master switch for villager gestures. Off sends no expression events; dialogue is unaffected |
| `[expressions] backend` | `NATIVE` | `NATIVE`: this mod plays its own gestures (no Emotecraft needed); Townstead's own poses keep priority, and an explicit `conversations_townstead_react` is still delegated to Townstead when the moment is public. `TOWNSTEAD_LEGACY`: the pre-1.8.3 routing — derived reactions go to Townstead for public moments only (never `hurt`, whose bundled reaction is a crying clip), nothing plays natively. `NONE`: no gestures from either |
| `[expressions] outcomeExpressions` | `FOLLOW_LEGACY_SWITCH` | Whether reply, greeting and farewell gestures play. `FOLLOW_LEGACY_SWITCH` plays them only while `[townstead] reactionsEnabled` is `true` — its default — so a server that switched the old reactions off is not switched back on under a new name. `ON` / `OFF` decide here |
| `[expressions] intensity` | `RESTRAINED` | `EXPRESSIVE` lets the shipped rules choose the fuller variants for warm, outgoing personalities; reserved personalities stay restrained either way |
| `[expressions] ambientExpressions` | `true` | Greetings, farewells, gift gratitude and attention invitations may gesture |
| `[expressions] directedCooldownTicks` | `40` | Minimum ticks between two reply gestures from one villager |
| `[expressions] ambientCooldownTicks` | `120` | Minimum ticks between two ambient gestures from one villager |
| `[expressions] invitationCooldownTicks` | `600` | Minimum ticks between two invitations from one villager toward the same player |
| `[expressions] ambientBudgetPerMinute` | `6` | Ambient gestures one player is shown per 1,200 ticks, across all villagers |
| `[expressions] playerEmoteResponses` | `false` | Let one idle villager who knows a player answer an Emotecraft emote that player plays nearby — a wave back or a nod, a clap — through the `player_emote_observed` rules (`DATAPACK.md`). Needs Emotecraft on the server; only emotes a rule names by UUID are answered, never one recognised by its name, and never one another mod forced on the player. An ambient gesture (the cooldown and budget above); cosmetic only. Without `backend = NATIVE`, `enabled` and `ambientExpressions` nothing answers |
| `[expressions] playerEmoteRadius` | `8` | Blocks (2–16) within which a villager may answer; it must also see the player |
| `[expressions] playerEmoteCooldownTicks` | `100` | Minimum ticks (20–1200) between two of one player's emotes that villagers consider at all |
| `[expressions] debug` | `false` | Log each started gesture |
| `[attention] enabled` | `true` | Master switch for attention signals. Off computes and sends nothing, and clears every client's bubbles |
| `[attention] interestDistance` | `16` | Blocks around each player within which villagers are considered (4–48). Never changes interaction reach |
| `[attention] snoozeTicks` | `6000` | Length of *remind me later* (five minutes at 20 TPS). A signal rule may set its own |
| `[attention] unresolvedReminders` | `false` | After a promise's or need's current line was heard, keep a quiet, non-new bubble while it is unresolved |
| `[attention] invitations` | `true` | Let a villager with an eligible signal make one modest "over here" toward a nearby player looking their way, at most once per invitation cooldown |
| `[attention] debug` | `false` | Log candidate decisions. `/conversations attention inspect` and `/conversations expressions status` show the counters either way |

**Upgrading.** A world created before 1.8.3 starts with an empty attention ledger and tracks from that
day: a thread, an arc stage or a promise that already existed is not new until it next changes, so an
established village does not open with a bubble over every resident. Existing conversation saves are
untouched; the ledger is its own file, `data/mcaconversations_attention.dat`.

**Troubleshooting.** No gestures: check `/conversations expressions status` (backend, `outcome gestures
on`, the counters' `suppressed_*` and `limited_*` reasons), then the client's `/conversations client
diagnose` line `gestures:` (amplitude 0 means motion or the gesture switch is off). No bubbles: check
`[attention] enabled`, the client's `attentionBubbles` and `mutedCategories`, and `/conversations
attention inspect` while looking at the villager, which lists every candidate with its rule, whether it
is new, and why its route is or is not available. Villagers never answer emotes: check
`playerEmoteResponses`, then the `emotes` line of `/conversations expressions status`, which says whether
Emotecraft's server emote event is bound (it is not without Emotecraft on the server) and counts the
emotes it received; the counters' `emote_*` entries name the gate each one stopped at.

## `[capitals]`

The optional [MCA: Capitals](https://www.curseforge.com/minecraft/mc-mods/mca-capitals) monarchy integration (requires MCA Capitals 1.3+ (tested against 1.3.6)). **With MCA Capitals not installed, none of this does anything and nothing changes**: every capital context field is unavailable, every capital topic self-hides, all capital news is not seeded, and no Capitals class is ever loaded. Conversations reads capital names, rosters, chronicles and court states and never writes them — all court actions stay Capitals' to own. The integration is purely read-only: capital data is queried on server-side to seed gossip and fill context, and court news is polled on its own cadence (via `capitalNewsPollSeconds`, hooked in event handlers).

Run `/conversations context capabilities` in game to see the live context fields this villager has access to.

| Option | Default | Range | Meaning |
|---|---|---|---|
| `enabled` | `true` | | master switch. Off, Conversations behaves exactly as though Capitals were absent |
| `topicsEnabled` | `true` | | offer the Capitals conversation topics (the crown, the court, houses, the realm) |
| `newsEnabled` | `true` | | turn new chronicle entries and court changes into village gossip, so a coronation or a declaration of war is something villagers bring up on their own |
| `newsPollSeconds` | `30` | 5–600 | how often the chronicle is checked for new entries, in seconds. Independent of the gossip sweep's own cadence; a capital's chronicle changes far less often than a village does |
| `newsMaxPerPoll` | `3` | 1–20 | how many chronicle entries one poll may turn into gossip. A capital that generated a burst of events while nobody was near should not flood the village with all of them |
| `diplomacyTalkEnabled` | `true` | | let villagers speak about wars, truces and alliances between capitals. Off, the `at_war` and `allied` context fields stay unavailable and only domestic court talk remains |
| `roleRemarkEnabled` | `true` | | let a villager whose title just changed remark on it when approached, once |
| `roleRemarkDays` | `7` | 1–60 | how many days a title change stays fresh enough to be worth remarking on |
| `contextCacheTicks` | `200` | 0–6000 | how long a resolved villager-to-capital lookup is reused, in ticks. 0 re-resolves every read, which is correct but scans the capital registry far more often |
| `debug` | `false` | | verbose logging for the Capitals binding and context reads |

## `[mobcompat]`

Optional [MCA: Mob Compatibility](docs/COMPATIBILITY.md) (`0.3.4+` / `0.4.1+` / `0.4.3+`) integration. **Without MobCompat installed, none of this runs and standard villager dialogue is unchanged.**

| Option | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Master toggle for MobCompat species, roles, and characters integration |
| `speciesVoices` | `true` | Remap chat-mode speech onto species and role dialogue pools across all 12 MobCompat archetypes |
| `speciesMannerisms` | `true` | Wrap selected non-species lines in register-aware species mannerisms |
| `speciesTopics` | `true` | Enable the MobCompat category (`conversations.cat.mobcompat`) and species/role topics |
| `speciesBehavior` | `true` | Apply species greeting cadence, reply latency, disposition scaling, and gesture restraint |
| `rootGreetings` | `true` | Use species-, role-, surrender-, and redemption-aware root dialogue greetings |
| `surrenderDialogue` | `true` | Enable contextual surrender/betrayal/redemption speech, `surrender_parley` & `redeemed_life` topics, and in-dialogue redemption (`0.4.1+`) |
| `surrenderGossip` | `true` | Seed village gossip (`outlaw_surrendered`, `outlaw_redeemed`, `surrender_betrayed`) and nearby villager witness barks/opinions (`0.4.1+`) |
| `surrenderMemories` | `true` | Record lasting MCA memories, `SocialMemory` turning points, relationship/disposition shifts, and emotional causes from surrender encounters (`0.4.1+`) |
| `fantasyFactionsTopics` | `true` | Enable Fantasy Knights & Factions (`villagerpatrols`) dialogue topics (`fantasy_factions_ways`) when MobCompat bridges them (`0.4.3+`) |
| `millagerTopics` | `true` | Enable Millager (`millager`) dialogue topics (`millager_watch`) when MobCompat bridges them (`0.4.3+`) |
| `fantasyFactionsVoices` | `true` | Enable Fantasy Knights & Factions voice pools and root greetings (`0.4.3+`) |
| `millagerVoices` | `true` | Enable Millager voice pools and root greetings (`0.4.3+`) |
| `excludedActorTypes` | `[]` | Optional list of native entity type IDs (e.g. `["villagerpatrols:orc", "millager:breacher"]`) excluded from Conversations MobCompat profiles and topics |

### `[mobcompat]` Pack & Server Configuration Examples

```toml
# 1. Disable one family while keeping all others (mcaconversations-common.toml)
[mobcompat]
fantasyFactionsTopics = false
fantasyFactionsVoices = false

# 2. Exclude specific native entity types from Conversations MobCompat profiles
[mobcompat]
excludedActorTypes = ["villagerpatrols:orc", "millager:breacher"]

# 3. Appearance-only / quiet server setup (keep vanilla MCA dialogue, disable unsolicited barks)
[mobcompat]
speciesVoices = false
speciesTopics = false
rootGreetings = false

[social]
enableSocialInitiative = false
```

### Quieting Unsolicited Interruptions — Options & Tradeoffs

| Goal | Config Option | Tradeoff |
|---|---|---|
| Stop all unsolicited village news & social initiatives | `enableSocialInitiative = false` (common) or `maxInitiativesPerVillagerPlayerDay = 0` (server) | Keeps player-opened menus and passive `MIND` follow-up slots intact; villagers simply stop hailing you first. |
| Slow down crowd chatter while keeping occasional greetings | Increase `ambientPlayerCooldownTicks` (e.g. `600` = 30s) and `initiativeCooldownTicks` (e.g. `1200` = 60s) | Preserves lively village news and greetings without back-to-back interruptions. |
| Personal per-player quiet mode | Social Journal quiet toggle (`QUIET_PREF_UPDATE`) | Silences initiatives for that player only without affecting other players on the server. |

## `[heartstead]`

Optional [Heartstead (`pueblovivo`)](docs/HEARTSTEAD_INTEGRATION.md) (`1.27.2` / `1.27.0`) integration. **Without Heartstead installed, none of this runs and standalone Conversations is unchanged.** See [Heartstead Integration Reference](docs/HEARTSTEAD_INTEGRATION.md) for all `22` Common `[heartstead]` settings (`enabled`, `needsSync`, `moodWriteback`, `personalityFacets`, `relationshipSync`, `memoryIngest`, `scheduleAwareness`, `activitiesAndInvitations`, `npcGroupCoordination`, `businessesEnabled`, `petsZooEnabled`, `settlementsEnabled`, `questsEnabled`, `rpgEnabled`, `chatDeduplication`, `giftDeduplication`, `townsteadPolicy = "AUTO"`, `sweepBatchSize = 16`, `actionCooldownTicks = 2400`, `moodletCooldownTicks = 2400`, `autonomousFrequencyScale = 1.0`, `debugLogging = false`) and all `8` Client `[heartstead]` presentation ownership toggles (`interactionOwnership`, `speechBubbleOwner`, `animationOwner`, `syncFacialExpressions`, `suppressDuplicateVoices`, `showInNeedsStrip`, `showInInfoDrawer`, `yieldCameraToAerial`).

## `[vampirism]`

Optional [Vampirism](docs/COMPATIBILITY.md#vampirism--werewolves-203) integration (`mcaconversations-common.toml`). With Vampirism absent, zero classes load and vanilla/MCA dialogue is unchanged.

| Option | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Master toggle for native Vampirism reflection binding (`VampirismCapability` / `VampirismBinding`) and supernatural context source |
| `topicsEnabled` | `true` | Enable contextual Vampirism branching topics (`vampirism_night_routine`, `vampirism_hunter_watch`, `vampirism_village_shadow`) and supernatural scene checks |
| `nativeNpcDialogueEnabled` | `true` | Enable scoped server-authoritative dialogue (`NativeNpcDialogueService`) for eligible native Vampirism NPCs (`BasicHunterEntity`, `AdvancedHunterEntity`, `BasicVampireEntity`, `AdvancedVampireEntity`) when vanilla/mod interaction returns `PASS`, while preserving native trainer/task/basic menus and hostile exclusions |
| `debugLogging` | `false` | Verbose diagnostic logging for Vampirism binding, identity resolution, and native NPC session checks |

## `[werewolves]`

Optional [Werewolves](docs/COMPATIBILITY.md#vampirism--werewolves-203) integration (`mcaconversations-common.toml`, requires Vampirism). With Werewolves absent, none of this runs.

| Option | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Master toggle for Werewolves capability binding (`WerewolvesCapability` / `WerewolvesBinding`) and form/talkability tracking |
| `topicsEnabled` | `true` | Enable the human-form werewolf branching topic (`werewolves_after_the_change`) and form context checks |
| `nativeNpcDialogueEnabled` | `true` | Enable scoped server-authoritative dialogue (`NativeNpcDialogueService`) for eligible `HumanWerewolfEntity` NPCs in human form; suppresses all offers/replies/greetings cleanly when transformed or hostile |
| `debugLogging` | `false` | Verbose diagnostic logging for Werewolves binding, form transitions, and session invalidation |

## `[romantic_expansion]`

Optional [MCA: Romantic Expansion (`mcaromanticexpansion`)](docs/ROMANTIC_EXPANSION_INTEGRATION.md) integration (`mcaconversations-common.toml` + `[romantic_expansion] yieldHudAndCamera` in `mcaconversations-client.toml`). Absent or disabled leaves all standalone Conversations flows unchanged.

| Option | Scope | Default | Meaning |
|---|---|---|---|
| `enabled` | common | `true` | Master toggle for Romantic Expansion reflective binding (`RomanticExpansionBridge`) |
| `dialogueTopics` | common | `true` | Enable engagement, wedding, umbrella, family, and separation topics (`romantic_engagement_and_vows`, `romantic_shared_umbrella`) |
| `confidantMemory` | common | `true` | Allow per-(player, villager) private confidant memories, listening preferences, and rainy-day recalls |
| `quietDuringPairedActivity` | common | `true` | Suppress NPC proactive initiatives while sharing an umbrella or participating in a carry interaction |
| `debugLogging` | common | `false` | Verbose diagnostic logging for binding, reconciliation, and event observation (never logs letter text) |
| `yieldHudAndCamera` | client | `true` | Yield Conversations cinematic camera, focus, and HUD cleanly while a Romantic Expansion screen or carry interaction is active |

## `[social_expansion]`

Optional [MCA Social Expansion (`mcasocial`)](docs/SOCIAL_EXPANSION_INTEGRATION.md) integration (`mcaconversations-common.toml` + client toggles in `mcaconversations-client.toml`). Absent or disabled leaves all native Social Expansion interfaces and standalone Conversations untouched.

| Option | Scope | Default | Meaning |
|---|---|---|---|
| `enabled` | common | `true` | Master toggle for Social Expansion reflective binding (`SocialExpansionBridge`) |
| `dialogueContinuity` | common | `true` | Enable finished-exchange continuity, reunions, check-ins, and discovered gift preferences in in-person dialogue |
| `conflictIntegration` | common | `true` | Delegate in-person apology/reconciliation dialogue steps once through `mcasocial`'s `SocialActionService` |
| `contextualContactRoute` | common | `true` | Enable one validated contextual shortcut to open a native contact screen when holding a social device |
| `syncIntervalTicks` | common | `40` | Server ticks (`20`–`200`) between bounded online-player contact/exchange/deletion sweeps |
| `debugLogging` | common | `false` | Verbose diagnostic logging for binding, ingestion, and Delete Contact / `/mcasocial forget` purges |
| `showContextualAction` | client | `true` | Show the contextual Open Contact button in `CINEMATIC` dialogue when holding a valid social device |
| `yieldCameraToScreens` | client | `true` | Yield Conversations cinematic camera and focus cleanly whenever a Social Expansion screen is open |

## `[debug]`

| Option | Default | Meaning |
|---|---|---|
| `debugLogging` | `false` | INFO-level logs for gift recording, gossip detection, and gossip telling |


### Session and replay behavior

An unanswered GUI page retains its response offer, context, and spent heart budget while it remains active. The chat inactivity timeout continues to apply to chat offers. Reopening the same active topic does not reset the per-conversation budget. Reconnecting starts a new transient session; durable daily and one-shot guards remain in saved data.

Optional API build overrides (`mcaQuestsApiPath`, `mcaReputationApiPath`) are Gradle properties, not in-game configuration options. See [Compatibility and integrations](docs/COMPATIBILITY.md) and [PACK_AUTHORS.md](docs/PACK_AUTHORS.md).

## 2.0.0 Presentation & Living Social World Options

### Client `[camera]`, `[accessibility]`, and `[journal]` (`mcaconversations-client.toml`)
- `display.dialogueMenuStyle` default is **`CINEMATIC`** in 2.0.0 (`CINEMATIC`, `RESPONSIVE`, `MINIMAL`, `MCA_ORIGINAL`); existing saved files retain their explicitly stored preference. `display.overrideTownsteadDialogueGui` (`true` default for new configs; UI **Dialogue menu**: `MCA: Conversations` vs `Townstead RPG`) selects presentation only (`true` overrides Townstead's RPG dialogue screen cleanly; `false` yields ordinary Talk routes to Townstead's `RpgDialogueScreen` when available and enabled).
- `[camera]`: `cinematicCameraEnabled` (`true`), `cinematicFovOffset` (`-10.0`, range `-25.0..0.0`), `cinematicSmoothness` (`0.18`, range `0.05..1.0`), `cinematicYieldToTownstead` (`true`).
- `[accessibility]`: `dialogueScale` (`1.0`, range `0.75..1.5`), `textSpeedMultiplier` (`1.0`, range `0.5..3.0`).
- `[journal]`: `socialJournalEnabled` (`true`, client UI visibility only — never suppresses server-side Known Villagers recording or existing-save recovery).

### Server `[social20]` (`<world>/serverconfig/mcaconversations-server.toml`)
| Option | Default | Range | Meaning |
|---|---|---|---|
| `enableSocialInitiative` | `true` | | Enable calm non-intrusive NPC greetings/approaches |
| `invitationFrequencyMultiplier` | `1.0` | `0.0..4.0` | Scales NPC-issued invitations |
| `emotionDecayMultiplier` | `1.0` | `0.1..4.0` | Scales emotional state half-life decay |
| `memoryRetentionMultiplier` | `1.0` | `0.25..4.0` | Scales short/recurring memory retention periods |
| `enableNpcToNpcRelationships` | `true` | | Enable staggered autonomous NPC-to-NPC social updates |
| `relationshipProgressionMultiplier` | `1.0` | `0.0..4.0` | Scales dimensional relationship progression |
| `enableSharedActivities` | `true` | | Enable built-in shared social activities and mini-games |
| `enableRumorPropagation` | `true` | | Enable settlement-scoped public news/rumor spread |
| `correspondenceDailyCap` | `2` | `0..16` | Maximum distant letters delivered per player per MC day |
| `enableGroupConversations` | `true` | | Enable multi-participant conversations (capped at 4 NPCs / 4 players) |
| `enableOffscreenSocialDevelopment` | `true` | | Enable lightweight offscreen social evolution & correspondence |
| `socialEventBudgetPerTick` | `32` | `4..256` | Max queued `SocialEventBus` events drained per server tick |
