# MCA: Conversations

**Deeper, less repetitive villager conversations for Minecraft Comes Alive: Reborn.**

Your MCA villagers already have families, jobs, and hearts. *MCA: Conversations* gives them
something to **say** about all of it — how their day actually went, whether they like their work,
the neighbors, their fears, their regrets, the gossip going around the village, shared outings, and
letters when you travel far from home. Fewer canned one-liners, more the sense that you're talking
to someone who remembers you.

It's a lightweight add-on: no AI, no text generation, no servers phoned home. Just a lot of
hand-written dialogue wired into MCA's own conversation system, gated by your relationship and
what you've talked about before.

---

## New in 2.1.3 (Protocol `13`)

- **Townstead animation compatibility (`0.7.6`–`0.8.2` Forge / `0.7.7`–`0.8.2` NeoForge):** Fixed conversation gestures interfering with Townstead's villager animations and poses across all `McaAnimationBridge.apply*` overloads and `0.8.2`'s bend/rig residue cleanup.
- **MCA Reborn & Townstead startup hardening:** Tightened exact JVM descriptors and fail-closed probe checks across MCA and Townstead mixins to prevent startup crashes across different mod versions.

## New in 2.1.2 (Protocol `13`)

- **Living Social Journal overhaul:** Added live People search, filters (**All**, **Friends**, **Family**, **In Memory**), sorting (**Recent**, **Name**, **Relationship**), **Quiet Nights**, invitation cancellation, timed read-dwell marking, organic journal disclosures/thank-you/catch-up/condolence letters, six-audience **Standing** summaries (**Commons**, **Guild**, **Merchant**, **Guard**, **Civic**, **Faith**), and localized return-summary cards.
- **MCA: Kingdoms `0.6.2+` governance expansion:** Added the **Espionage** tab, **Consult War Room Map** shortcut, **Kingdom & Civic** info drawer, overhead governance attention signals, and scrollable Kingdom Affairs overlay.
- **Dialogue, promised supplies & ecosystem hardening:** Expanded 36 profession packs with 61 interactive follow-up scenes, completed European Portuguese (`pt_pt`) personality voice overlays across all 21 namespaces, fulfilled explicitly promised everyday supply items cleanly through MCA's gift path, demoted positive roles when villagers turn hostile, and hardened Townstead `0.7.6`–`0.8.2`, MCA Reborn `7.7.6` / `7.8.5`, MobCompat canonical actor identity, and sibling APIs (`Quests 2.0.6`, `Reputation 0.7.3`, `Crime 1.0.6`).

## New in 2.1.0 (Protocol `11`)

- **MCA: Kingdoms `0.6.0+` Conversational Governance:** Added conditional sidebar governance tabs (**Local Affairs**, **Politics**, **Diplomacy**, **Treasury**, **Justice**, **Defence**, plus **Work**) in `CINEMATIC` dialogue, a compact **Kingdom Affairs** overlay in other styles, private EN/PT chat governance routing requiring explicit option numbers to commit, reflective handoffs to Kingdoms' Task Hub and War Room, and 7 `kingdom_audience` branching topics (`87` catalog topics total).

## New in 2.0.4

- **Comprehensive Dialogue Overhaul (EN / PT-BR / PT-PT) & Redrawn Icons:** Rewrote all 37 profession packs, 72 branching topic packs, 6 personality voice families, 21 personality overlays, 1,002 MobCompat entries, and Social 2.0/letter/journal/chronicle writing for natural, expressive dialogue, and redrew all 160 Cinematic icons, 8 status icons, and 15 conversation signals while preserving resource-pack paths and sprite coordinates.
- **Townstead Character Ownership, Privacy & Wellbeing:** Townstead Personas, story participants, and costumed villagers keep Townstead's dialogue exclusively; villager family names respect Townstead discovery rules; promises pause while Townstead owns a villager; village news persists across restarts; letters/invitations honor Townstead ownership per player; and thirsty villagers gain a **Life here** wellbeing check-in when Townstead thirst is enabled.
- **Social Journal Recovery, Pagination & Archival (Protocol `10`):** Spoken conversations and accepted gifts always record Known Villagers on the server regardless of client UI toggles, existing `2.0.2`/`2.0.3` saves automatically recover previously met villagers on login, and Social Journal sync now uses monotonic revisioned pagination (`MAX_ENCODED_BYTES = 24,576`) with per-player overflow archival beyond 256 hot players plus `/conversations journal inspect`.
- **Actionable Village News & Crowd Coordination:** Eliminated repeated *"You showed up right on time..."* choruses by counting `STATE_CHANGE` notices against `maxInitiativesPerVillagerPlayerDay`, deduplicating public village events across witnesses in `StateChangeNoticeLedger`, and rotating single-speaker crowd selection cleanly.
- **MCA: Mob Compatibility `0.4.3`, Quests Interop & Unified Portraits:** Added **Fantasy Knights & Factions** (`fantasy_factions_ways`) and **Millager** (`millager_watch`) topics/voices/sub-roles (`14` MobCompat topics / `80` catalog topics total), speaker-constrained `mcaconversations:talk_about`, persisted `mcaconversations:unlock_topic`, and shared head-centered `SpeakerPortraitRenderer` framing so short, tall, sleeping, crouching, and non-human rigs render cleanly in Cinematic and Choice screens.

## New in 2.0.3

- **Heartstead (`pueblovivo`) Deep Integration (Optional):** Full reflection-only compatibility with Heartstead `1.27.2` (and `1.27.0`), unifying CINEMATIC dialogue, Aerial View / skill tree / mission access, needs & bounded moodlets, Townstead priority coordination, chat/gift deduplication, restaurants, pets & zoos, settlement progression, 8 branching topics, 6 shared outing adapters, and `/conversations compat heartstead`.
- **Cinematic Feature Parity & Crisp Sprites:** Adds an **Ambient Needs Strip** and a 3-tab scrollable **Villager Info Drawer** (`Overview`, `Genes`, `Needs & World`) to `CINEMATIC` style showing MCA genetics, traits, family, village, Townstead hunger/thirst/fatigue/temperature, Heartstead emotions/skills/tastes/RPG info, and dynamic `townstead_more` actions, with crisp aspect-preserving icons across all conversation screens.
- **Default-On Overhead Speech Bubbles & Chat Suppression:** Moves villager chat lines into shader-safe parchment speech bubbles overhead while keeping Chat Mode choices and TTS working cleanly.
- **Quest Filtering, Activity Gating & Screen Fixes:** Adds optional `"quest"` filtering on `conversations_quest_completed`, defers initiative while villagers participate in external activities, fixes chore/location reply crashes in non-Cinematic styles, keeps conversations open across quest/crime child screens, and exits cleanly on **Go Home** and MCA: Mob Compatibility's **Other** button.

## New in 2.0.1

### ✨ Expressive emotional dialogue across every surface
Villager lines now carry **14 emotional tones** (*happy, angry, sad, scared, whisper, yell, frozen,
burning, nervous, flirty, mysterious, drunk, sleepy, excited*) with subtle per-glyph animations
(*wave, bounce, shake, tremble, impact, droop, shiver, flicker, sway, hush*), WCAG-AA contrast-checked
palettes across parchment, dark cards, and overhead bubbles, and emotion-paced typewriter cadence
with natural punctuation pauses.

- **Zero raw `<tag>` leakage anywhere.** Inline and sidecar emotion tags are cleanly parsed or
  stripped across the Cinematic screen, Responsive/Minimal cards, native MCA `InteractScreen`, chat
  and proximity chat, overhead bubbles, recent-lines history, narration, and online TTS — even when
  emotional formatting is turned off.
- **Townstead-safe coexistence.** When Townstead's optional RPG dialogue screen owns focus,
  Conversations defers cleanly to it so there is never double parsing, double animation, or duplicate
  typewriter effects.
- **Customizable & client-only.** Tune toggles, animation intensity, duration, typewriter pacing, and
  chat formatting in `[emotions]` (`mcaconversations-client.toml`) or directly inside the in-game
  Presentation (`P`) drawer; respects `FULL` / `REDUCED` / `OFF` motion, and resource packs can layer
  custom styles via `emotion_profiles/*.json`.
- **Protocol 7 compatible.** `2.0.1` clients and servers stay fully compatible with `2.0.0`.

---

## New in 2.0.0

### 🎭 Cinematic RPG dialogue screen & live Quests / Crime menus
- **Handcrafted `CINEMATIC` presentation (new default).** Talk to villagers through a parchment
  dialogue bubble with an overlapping live bust portrait, speaker nameplate and profession pill, a
  dynamic category sidebar with **160 custom RPG pixel-art icons**, scrollable choices, in-place
  utility drawers, and collision-safe over-the-shoulder camera framing (automatically yielding to
  Townstead or turning off whenever you like). Prefer a flatter card or vanilla MCA? Switch anytime
  in-game with **`P`** between `CINEMATIC`, `RESPONSIVE`, `MINIMAL`, and `MCA_ORIGINAL`.
- **Live Quests & Crime inside conversation.** With **MCA: Quests** or **MCA: Crime** installed,
  available/active/ready quests (with status/difficulty badges and item previews) and lawful or
  criminal actions appear directly in your conversation categories and return you cleanly to the
  conversation when you step back.

### 📖 The Social Journal, Invitations, Shared Activities & Letters
- **Restrained Social Journal (`J` or `/conversations journal`).** A two-pane parchment journal with
  five tabs — **Known Individuals**, **Invitations**, **Correspondence**, **Standing**, and **Return
  Summaries**. No hidden stat bars: relationships appear in natural descriptions (*Acquaintance*,
  *Friend*, *Trusted Confidant*, *Mentor*), each person's page records only the interests, ambitions,
  and shared memories they actually shared with you, and deceased companions stay remembered as
  *[In Memory]*.
- **No-guilt invitations & shared activity adapters:** Villagers can invite you to dinners, walks, campfire evenings, fishing trips, sunset watches, workshops, and ceremonies — declining or postponing (`+2` days) carries **zero penalty**. The shared activity engine registers 12 built-in activity adapters plus `chess` and `dice` (and 6 Heartstead outing adapters when Heartstead is installed), recording shared memories only on verified completion.
- **Distant correspondence.** Travel away from close friends or family and they may write to you
  across distances — even while their chunks are unloaded — paced at up to 2 letters per day, with
  optional attachments and warm replies.

### 🌍 A Living Social World (Protocol 7)
- **Deeper individuals & 10-axis relationships.** Villagers now gain persistent **schema v2
  identity** (adding hobbies, cultural background, familiar places, and a **15-axis personality
  vector**), **14 half-life contextual emotions**, **10 relationship dimensions** alongside MCA
  hearts, **17 coexisting roles** (friendship never auto-promotes into romance), anti-grind
  diminishing returns, and boundary-respecting conflict apologies.
- **Provenance-strict memory & epistemic rumors.** Five-tier memory (*short-term, recurring,
  long-term, turning points, secondhand*) refuses to fabricate events and preserves memorials when a
  villager dies. Rumors and public news lose reliability across hops and support real corrections.
- **Autonomous NPC social web & succession.** Villagers maintain a sparse, bounded NPC-to-NPC social
  network with rivalries, favors, introductions, and site-succession stories (such
  as *The Last Shift at the Lantern*).
- **Six-audience standing, craft provenance & ecosystem bridges.** Villagers recognize standing
  across six audiences, separate maker/courier/installer credit, inspect authentic crafted provenance
  from the **Immersive Crafting** series, and bind reflectively (zero static links) with **Runic
  Skills/Classes/Races/Gods/Lore** and **Effective Instruments**.
- **Safe `1.8.x` upgrade & Public API (`api.v1`).** Existing `1.8.x` saves migrate non-destructively
  on server start, and companion mods can integrate through the standalone `api.jar` and
  `SocialEventBus`. **Client and server both need `2.0.0+` (Protocol 7).**

---

## Earlier milestones, in brief

- **1.8.6 – 1.8.7 — Portuguese & modpack hardening.** Fixed `pt_br` native MCA dialogue fallback,
  added complete `pt_pt` base translations and Portuguese Chat Mode recognition, isolated villages by
  dimension, added a 14-day revival grace period (`MCACorpses` / Staff of Life), accepted modpack
  coin tags (`#runecraft:coins`, `#numismaticoverhaul:coins`, `#forge:coins`, `#c:coins`), supported
  `LocalizedChat` / proximity chat, and kept `MCA: Mob Compatibility` hostile raiders out of
  conversation.
- **1.8.3 – 1.8.4 — gestures, attention bubbles & realm petitions.** Built-in cosmetic villager
  gestures (no Emotecraft needed), per-player overhead "something on their mind" bubbles, optional
  spoken-line bubbles and Emotecraft wave-backs, and `realm_court` petitions/work with **MCA:
  Kingdoms** `0.4.0+`.
- **1.8.0 – 1.8.2 — strangers vs. friends & Townstead.** First meetings sound like strangers,
  friendship takes real contact days alongside hearts, and **Townstead** (`0.7.5+` / `0.8.0+` API v1)
  unlocks the *Life here* category (wellbeing, thermal comfort, shifts, trades, hangouts, cultures,
  calendar, and Chronicles) while respecting Townstead's Switchboard and Personas.
- **1.5.0 – 1.7.3 — living histories, holds & companion mods.** Unprompted villager initiatives,
  verifiable promises, repetition suppression, villagers staying put and facing you while talking
  (up to 16 blocks), `H` recent-lines history and `P` in-place settings, plus **MCA Capitals**,
  **MCA: Reputation**, and **MCA: Kingdoms** guild contacts.

---

## What it does

### 💬 It's a conversation, not a vending machine
Asking a villager how their day went used to hand you hearts for the click. Not any more. Now they
**answer** — and you choose what to say back, and *that* is what counts.

Find someone having a rotten day and you can sit with it, ask what happened, offer to take
something off their hands — or tell them everyone has bad days and watch their face close. Apologise
afterwards and the air clears, but the hearts don't come back: being dismissive isn't undone by
saying sorry.

There's no correct button. Crack a joke on a bad day and the playful blacksmith laughs; the gloomy
one asks you not to. Offer the busy farmer a faster way to do her job and she'll either thank you
for being blunt or add it to the list of things she's apparently doing wrong — depending entirely on
who she is.

Every topic in the hub works this way, from the weather and what's for supper up through fears,
regrets, secrets, and the topics you only get with a spouse or your own children. Nothing pays you
hearts just for asking, and one config toggle puts it all back the old way.

### 🕯️ They hold you to what you said — and bring things up themselves
Get a villager to tell you what really frightens them and it isn't a one-off scene. Days later
they'll bring it up themselves, ask you what you think would help, and later still tell you how it's
going. Promise you'll stand with them or bring them supplies and the running game watches for it on
MCA's own accepted-gift path; they remember the promise — by name, out loud, a week on. Say honestly
that you can't promise that, and they remember *that* instead, and respect it.

Walk past someone who is owed something, has an open thread, or has real news since you last spoke,
and they may open with it (or show a small overhead bubble you can open via *Something on your
mind?*). Push them after they've told you no, though, and it's permanent: the warm route closes, and
the only way back is an apology that doesn't pretend it never happened.

### 🗣️ Just talk to them
Skip the menus entirely: type **`Hey Coralia! How's your day going?`** in normal chat and Coralia
answers — in chat, in her own voice, through the exact same dialogue engine as the GUI (same heart
gates, same memories, same moods, same gossip). No AI and no text generation: matching is
old-fashioned, deterministic keyword-and-phrase scoring with typo and accent tolerance (in English
and Portuguese), and every line is hand-written.

- **Call them by name** (`Hey Hanna!`, even typo'd), **look at them**, or just keep talking — your
  conversation partner sticks with you for follow-ups.
- **The village feels alive**: villagers greet you as you pass (friends more warmly than strangers,
  never pretending a stranger knows your name). Open the chat box and nearby villagers stop and turn
  to you; whoever you're talking with stays put, facing you, until a little while after the
  conversation ends. Shout *"How's everyone doing?"* in the square and whoever it applies to answers.
- **They respect your boundaries**: say *"bye"* to end it, *"stop talking"* to mute that villager
  for a while, *"never mind"* to change the subject. Insult one and they'll take it personally.
- Multi-turn depth works in chat too: when a villager puts a real choice to you, the options come
  numbered — answer in your own words, or just type `2`. While you're mid-decision an idle *"nice
  weather"* won't be mistaken for your answer.
- Everything is a config toggle (whole feature, greetings, attention, local chat, thresholds), it's
  per-player opt-out (`/conversations chat off`), and modpacks can add their own topics and synonyms
  via datapack.

### 🗂️ The Conversations hub
Alongside MCA's vanilla **Chat** button, *"Let's have a proper chat."* opens a clean **Conversations
hub** (or switch `[features] hubEntryMode` to `REPLACE` to put the hub directly on MCA's Chat
button, or `HIDDEN` to use Chat Mode only).

The hub is organized into tidy categories instead of one endless list:

- **Chit-Chat** — how their day went, the food, the weather, the season, and how their days run
- **Profession** — how they feel about their work, and what they could use a hand with
- **Village** — the place, the people, the rumors, your standing, and the neighbours
- **Events** — news, what they've noticed, and what the two of you have been through
- **Personal** — their life story, hopes, dreams, fears, feelings, regrets, secrets, interests,
  values, where they came from, and what they make of you
- **Relationships** — dedicated talk for spouses and family (hidden from strangers)
- **Life here** *(with Townstead)* — wellbeing, thermal comfort, shifts, mastery, roots, community,
  and the calendar
- **Quests** / **Crime** *(in Cinematic mode with MCA: Quests / MCA: Crime)* — live quests and lawful
  or criminal actions right inside the conversation menu

Empty categories simply don't show up, and topics you can't open yet explain why in character.

### 🧠 They remember what you asked — and what you decided
Villagers keep a per-player memory of your conversations, your decisions, and your shared
experiences. Ask the same thing too soon and they'll gently call it out. Come back much later and
they'll *revisit* it on their own — *"I've been chewing on what you asked me…"* Line pools rotate
without repeating back-to-back, and reopening a screen never rerolls what they raise or how a check
lands.

### ❤️ Conversations that earn their depth
Not everyone spills their guts to a stranger.

- **Casual topics** (their day, work, food, the neighbors) are open to anyone.
- **Personal topics** (life story, dreams, fears) open up at **25+ hearts**.
- **Intimate topics** (feelings, regrets) need **60+ hearts** *and* a prior heart-to-heart — unless
  you're married to them.
- **Secrets** only come out once they've confided in you before.

Below the bar, villagers deflect — in character, not with an error.

### 🤝 A relationship deeper than hearts
MCA hearts stay your one visible measure, while every villager quietly tracks **ten continuous social
dimensions** (familiarity, trust, respect, affection, gratitude, professional confidence,
reliability, resentment, rivalry, and romance) alongside **17 coexisting roles** (*Acquaintance,
Neighbor, Friend, Close Friend, Confidant, Mentor, Apprentice, Colleague, Rival, Family, Partner*…).
Friendship takes real contact days as well as hearts and never auto-promotes into romance. Push too
hard too early and doors stay politely shut; be someone's rock over time and watch what opens.
Anti-grind diminishing returns reward genuine variety over spamming the same button.

### 🎲 Conversations with real stakes
The deepest stances resolve like a tabletop check with four ways to land. A **crit** opens the
villager up further than you asked; a **success** lands as intended; a **partial** half-lands; a
**rebuff** misfires — in character, with a graceful way out, and sometimes a little lingering tension.
The outcome comes from your relationship, your hearts, their mood — and a dash of luck that is
**seeded**: closing and reopening the dialogue never re-rolls a bad answer. Come back tomorrow and
try again.

### 🧑‍🌾 Personalized to each villager
Nobody sounds like a template:

- **Two farmers are not one farmer.** Every villager carries stable seeded anchors — interests,
  values, hobbies, cultural background, familiar places, comforts, aversions, work/social style, and
  a **15-axis personality vector** — drawn once from the world seed and the villager's own ID so two
  players meet the same person.
- **Situations that are actually going on.** A librarian has *a specific damaged book*: hers, with a
  specific kind of damage, and it stays hers until it's dealt with. Two librarians in one village
  worry about two different volumes.
- **Profession-aware work talk** with hand-written packs for every vanilla trade *and* the
  professions added by popular mods — MCA's own roles, More Villagers, Ars Nouveau, Chef's Delight,
  Ice and Fire, Vampirism, Werewolves: **37 packs in all**. Any *other* mod's profession still gets a
  graceful self-personalizing line.
- **Food talk that respects MCA traits** — vegetarians, the lactose intolerant, and more answer
  differently.
- **Kids and teens answer in their own voice** — never with adult follow-ups.
- **Every MCA personality has its own voice.** All 16 of MCA 7.7's, plus the 7.6 spellings kept as
  aliases so a villager keeps its voice across an MCA upgrade — **21 personality overlays** in all.
- **Built-in gestures & expressive text.** Villagers nod, wave, shrug, or press a hand to their chest
  when a line reaches you (no Emotecraft required), and their lines display subtle emotional color,
  cadence, and motion matched to how they feel.

### 🎭 Passing moods & contextual emotions
Something just happened, and it shows. A villager turns **grateful** or **smitten** after a gift,
**proud** or **annoyed** after a quest, **annoyed** if you hit them — and a whole village goes
**grieving** after a death or **elated** after a birth or wedding nearby. Fourteen half-life decaying
emotional states color their lines and expression, then naturally settle back toward calm.

### 🌦️ They notice the weather, the season, and the day
Villagers remark on the sky above them — a clear day, the rain, a rolling storm — and speak to the
**time of year** and **festival days** (the spring bloom, midsummer, the harvest festival,
midwinter). Run **Serene Seasons** or **Townstead** and the season tracks it automatically; without
them, the season follows the world calendar.

### 🗣️ Village gossip that travels — and can be corrected
Villagers notice **marriages, divorces, births, deaths, arrivals, and departures** (plus Townstead
and Capitals events when installed) and share the news — with names — once per player. News travels
across the village's NPC social network, loses confidence with every telling, never leaks private
confidences, and keeps its identity down the chain so setting the record straight corrects the actual
event rather than one villager's copy.

### 💍 Spouse & family talk
Married partners, parents, children, and siblings get their own perspective-aware greetings and
branches — *Are you happy? Remember when we met? What about our future? Is anything weighing on you?*

---

## Requirements

| | |
|---|---|
| **Minecraft & Loaders** | **Forge `1.20.1`** (`47.x+`, Java 17, `mcaconversations-2.1.3.jar`) · **NeoForge `1.21.1`** (`21.1.234+`, Java 21, `mcaconversations-neoforge-2.1.3-1.21.1.jar`) |
| **Required** | [MCA Reborn](https://www.curseforge.com/minecraft/mc-mods/minecraft-comes-alive-reborn) — **`[7.6,8)`** on Forge `1.20.1` (verified `7.6.20`–`7.7.7+1.20.1`; **not** `7.7.0-beta.1`), **`[7.7.13,8)`** on NeoForge `1.21.1` (verified `7.7.13`–`7.8.6+1.21.1`). If pairing with **Townstead `0.8.3`**, use MCA `7.7.5`–`7.7.7+1.20.1` (Forge) or `7.8.3`–`7.8.6+1.21.1` (NeoForge); Townstead `0.8.2` needs MCA `7.7.5+1.20.1` or `7.8.3`–`7.8.4+1.21.1` |
| **Only if MCA needs it** | [Architectury API](https://www.curseforge.com/minecraft/mc-mods/architectury-api) — required only by MCA `7.6` on Forge `1.20.1`; dropped by MCA `7.7+` and NeoForge `1.21.1`. This mod never asks for it |
| **Multiplayer** | Both client and server must install MCA: Conversations at a matching protocol (**Protocol `13`** for `2.1.2`–`2.1.3`) |
| **Optional** | **MCA: Quests** `[0.8,)` (`2.0.6`) — quest-aware dialogue, live `Quests` category in Cinematic mode, speaker-constrained `talk_about` objective, and persisted `unlock_topic` reward |
| **Optional** | **MCA: Reputation** `[0.2,)` (`0.7.3`) — public standing, six-audience summaries, and villagers telling each other what you've done |
| **Optional** | **MCA Capitals** `[1.3,)` — capitals talk about their sovereign, heirs, houses, and court |
| **Optional** | **MCA: Kingdoms** `[0.1,)` (`0.6.2+`, formerly Ultima Kingdoms) — kingdom-specific topics, guild contacts, `realm_court` petitions/work (`0.4.0+`), and `0.6.0+` / `0.6.2+` conversational governance tabs (including Espionage & War Room) |
| **Optional** | **MCA: Crime** `[0.7,)` (`1.0.6`) — wanted/heat/jail awareness, witnesses, guard challenges, and live `Crime` actions in Cinematic mode |
| **Optional** | **MCA: Mob Compatibility** `0.3.4+` / `0.4.1+` / `0.4.3+` — 14 species families (including Fantasy Knights & Factions and Millager + 19 sub-roles), 14 MobCompat topics, surrender/redemption dialogue, canonical actor identity, and hostile/non-NPC exclusions |
| **Optional** | **Heartstead (`pueblovivo`)** `1.27.0` / `1.27.2` — unified CINEMATIC actions, needs/moodlets, personality facets, restaurants, pets/zoos, settlements, 8 branching topics, and 6 outing adapters |
| **Optional** | **Vampirism & Werewolves** — zero-static-link native NPC dialogue packs (`hunter`, `vampire`, `werewolf_human`) and 4 supernatural branching topics |
| **Optional** | **MCA: Romantic Expansion & MCA Social Expansion** — reflection-only relationship, vow/umbrella, and remote-correspondence integration |
| **Optional** | **Townstead** `[0.7.5,0.9)` (`0.7.6`–`0.8.3`) — *Life here* topics, needs, shifts, trades, calendar, Chronicles, village spirit (via `api.v1` on `0.8.0+`), Persona/story/costume ownership, animation bridge coordination, numbered choices, and dialogue menu toggle |
| **Optional** | **Runic Mods, Immersive Crafting & Effective Instruments** — zero-static-link reflective support for Runic Skills/Classes/Races/Gods/Lore, all 6 Immersive Crafting mods (`immersive_smithing`, `immersive_tanning`, `immersive_jewelry`, `immersive_enchanting`, `immersive_brewing`, `immersive_wool`) item provenance, and Effective Instruments API hooks |
| **Optional** | **Shoulder Surfing Reloaded** — automatic temporary first-person transition during framed dialogue with exact perspective restore |
| **Optional** | **Serene Seasons** — villagers track the real season (Townstead or built-in calendar fallback otherwise) |
| **Optional** | **Emotecraft** — not needed for built-in villager gestures; only used if you enable villagers waving/clapping back at your Emotecraft emotes (`playerEmoteResponses = true`) or legacy Townstead reactions |

**Languages:** English (`en_us`), Brazilian Portuguese (`pt_br`), and European Portuguese (`pt_pt`) are
all complete across menus, the Social Journal, dialogue, all 21 personality overlays, Townstead
emotions, Chronicle entries, and Chat Mode (**`49,071`** key/value entries per locale across **`23`**
namespaces, including **`1,922`** keys in `mcaconversations`).

> This is an **add-on** — MCA Reborn must be installed for it to do anything. Every optional mod above
> is a soft dependency: install any, all, or none of them, or remove them later without breaking saves.

---

## Configuration

Three files, generated on first run:

| File | Scope | Holds |
|---|---|---|
| `config/mcaconversations-common.toml` | per installation | feature switches, optional-mod toggles, gossip timings, gesture/attention server policies, `firstLoadGracefulFallback`, and debug flags |
| `<world>/serverconfig/mcaconversations-server.toml` | per world, synchronised to every client | gameplay values: hearing distance, heart economy, social thresholds, disposition movement/decay, `[social20]` initiatives/invitations/correspondence/activities/event budgets, and history caps |
| `config/mcaconversations-client.toml` | per player, client only | presentation: `CINEMATIC` / `RESPONSIVE` / `MINIMAL` / `MCA_ORIGINAL` card styles, `[camera]` framing, `[emotions]` typography/animations/typewriter pacing, `[journal]` (`J`), motion, sound, gestures, overhead bubbles, and numbered responses |

You can keep MCA's vanilla Chat alongside the hub (`ADDITIVE`), replace it (`REPLACE`), or hide the
hub (`HIDDEN`). Topics, moods, templated lines, weather and season lines, village gossip, checks,
four-tier outcomes, gestures, camera framing, emotional text effects, and 2.0.0 social-life features
all switch on and off independently — disabled features degrade cleanly without breaking
mid-conversation. Full details are in the project's `CONFIG.md` and `docs/CONFIGURATION.md`.

> **Upgrading from `1.8.x`?** Existing `1.8.x` world data migrates non-destructively on startup (back
> up your world first as good practice). If you play with **MCA: Quests**, both mods bind **`J`** by
> default — rebind one in Controls or open the Social Journal with `/conversations journal`.

---

## For datapack, resource-pack & mod authors

- **Datapacks:** Almost all dialogue and multi-turn `social_dialogues` are data-driven, with
  draft-2020-12 JSON schemas and **15 ready-to-inspect sample packs** in `datapack_samples/`. Add
  topics, branching arcs, shared activities, custom gestures, or Chat Mode synonyms without touching
  Java. See `DATAPACK.md` and `docs/PACK_AUTHORS.md`.
- **Resource packs:** Customize emotional text colors, styles, and motion profiles via
  `assets/<namespace>/emotion_profiles/*.json`, or reskin the Cinematic UI panels and icons.
- **Companion mods (`api.v1`):** Compile against the clean standalone `mcaconversations-<version>-api.jar`
  to query social identity/emotions/relationships/memories, subscribe to `SocialEventPostedEvent`, or
  register custom SPI providers (topics, activities, games, mail carriers, standing, craft provenance,
  or Cinematic menu extensions) with zero static MCA coupling. See `docs/PUBLIC_API.md`.

---

## Status & license

Actively developed; feedback and bug reports welcome. Licensed **GPL-3.0-only**, matching
MCA Reborn.
