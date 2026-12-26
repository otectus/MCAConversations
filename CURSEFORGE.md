# MCA: Conversations

**Deeper, less repetitive villager conversations for Minecraft Comes Alive: Reborn.**

Your MCA villagers already have families, jobs, and hearts. *MCA: Conversations* gives them
something to **say** about all of it — how their day actually went, whether they like their work,
the neighbors, their fears, their regrets, and the gossip going around the village. Fewer canned
one-liners, more the sense that you're talking to someone who remembers you.

It's a lightweight add-on: no AI, no text generation, no servers phoned home. Just a lot of
hand-written dialogue wired into MCA's own conversation system, gated by your relationship and
what you've talked about before.

---

## New in 2.1.3 (Protocol `13`)

- **Townstead animation compatibility (`0.7.7`–`0.8.2`):** Fixed conversation gestures interfering with Townstead's villager animations and poses across all `McaAnimationBridge.apply*` overloads and `0.8.2`'s bend/rig residue cleanup.
- **MCA Reborn & Townstead startup hardening:** Tightened exact JVM descriptors and fail-closed probe checks across MCA and Townstead mixins to prevent startup crashes across different mod versions.

## New in 2.1.2 (Protocol `13`)

- **Living Social Journal overhaul & crisp blur-free rendering:** Added live People search, filters (**All**, **Friends**, **Family**, **In Memory**), sorting (**Recent**, **Name**, **Relationship**), **Quiet Nights**, invitation cancellation, timed read-dwell marking, crisp NeoForge `1.21.1` rendering above the screen blur pass, organic journal disclosures/thank-you/catch-up/condolence letters, six-audience **Standing** summaries, and localized return-summary cards.
- **MCA: Kingdoms `0.6.2+` governance expansion:** Added the **Espionage** tab, **Consult War Room Map** shortcut, **Kingdom & Civic** info drawer, overhead governance attention signals, and scrollable Kingdom Affairs overlay.
- **Dialogue, promised supplies & ecosystem hardening:** Expanded 36 profession packs with 61 interactive follow-up scenes, completed European Portuguese (`pt_pt`) personality voice overlays across all 21 namespaces, fulfilled explicitly promised everyday supply items cleanly through MCA's gift path, demoted positive roles when villagers turn hostile, and hardened Townstead `0.7.6`–`0.8.2`, MCA Reborn `7.8.5+1.21.1`, MobCompat canonical actor identity, and sibling APIs (`Quests 2.0.6`, `Reputation 0.7.3`, `Crime 1.0.6`).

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

## New in 1.8.7

- **Portuguese (`pt_br` & `pt_pt`) dialogue and Chat Mode fixes.** Fixed native MCA lines falling back to English when playing in **Português (Brasil)** (`pt_br`) by scoping personality-overlay lookup widening strictly to keys covered by MCA: Conversations, added complete **Português (Portugal)** (`pt_pt`) base UI/dialogue translations, added Portuguese Chat Mode recognition across every topic and hub prompt, and cleaned up English/Portuguese wording issues.

## New in 1.8.6

- **Multi-dimension & revival safety.** Villages in different dimensions no longer collide on gossip residency, court news, or culture, and a revived villager (`MCACorpses` / Staff of Life) keeps their memories and dispositions during a 14-day grace period.
- **Modpack, chat, & Kingdoms parity.** Brings MCA: Kingdoms `realm_court` petitions/audiences/favours/work (`0.4.0+`) to NeoForge 1.21.1 alongside coin-tag promise equivalence (`#runecraft:coins`, `#numismaticoverhaul:coins`, `#forge:coins`, `#c:coins`), coin-neutral prose, `LocalizedChat` / proximity-chat support, and full `MCA: Mob Compatibility` hostile-raider exclusion.
- **Smoother Chat Mode & presentation.** Every `chat_required` topic (including `capitals.*`, `realm_court`, `guild_contact`, and `place`) responds directly in Chat Mode, animations and Townstead overhead bubbles stay properly aligned, and disabling overhead bubbles avoids unnecessary packets while keeping the menu indicator accurate.

## New in 1.8.4

**Works with MCA 7.8.0-beta.1.** That MCA build changed how a villager follows you, and 1.8.3 crashed the world as
villagers loaded. 1.8.4 holds a villager still while you talk on both the old and the new MCA, and reads grief and
dialogue variants the way MCA 7.8 does. Nothing else changes; a 1.8.3 client can join a 1.8.4 server.

## New in 1.8.3

**Villagers gesture.** When a villager's line actually reaches you, they may nod, wave, shrug or put a
hand to their chest — a reply, a greeting, a farewell, thanks for a gift that helped — chosen from what
the line means, never from its words. It is all drawn by this mod, so no Emotecraft is needed. A
villager with a tool in hand only nods, nobody gestures in danger, a private conversation stays private,
and reduced motion plays a smaller version.

**Something on their mind.** A small bubble over a villager tells you they have something new for you:
a conversation you left open, a promise come due, news, or with Townstead a need they are struggling
with. It only shows when that conversation can really open, it is gone once you have heard it, and
*Something on your mind?* in the menu takes you straight there. Remind me later and muting a villager or
a category are in the dialogue settings; size, opacity, distance and high contrast are in the client
config.

**Optional, off by default.** Show a villager's chat line for a few seconds in their bubble (turn it on in
the dialogue settings), and, with Emotecraft on the server, let a villager who knows you wave back when
you wave or clap along when you clap (a server setting). Both are cosmetic only.

Client and server both need 1.8.3.


## New in 1.8.0

### 🤝 Strangers are strangers, friends have to be made

A villager meeting you for the first time now sounds like it: a plain hello, no name they were never
told, and a polite goodbye. Someone you have met says "hello again". Friendship takes separate days
of real conversation as well as hearts; your spouse, parents, children and siblings greet you as
family; and if the village thinks well of you, a stranger is courteous without pretending to know
what you did. Every personality voices all of it in character, and old worlds keep the friendships
they already had.

### 🏡 Townstead villagers talk about their lives (with Townstead)

Ask how they are keeping and a hungry villager says so; ask about their day and one on shift keeps
working while they talk. A new **Life here** category covers wellbeing, daily rhythm, their trade,
the years, their people, their places, what the village is becoming and the calendar. Villagers at
work put off long talks in chat, a gift only counts as having helped when it really did, the village gossips
about crises, promotions, birthdays and new buildings, and with Emotecraft a good reply can earn a
wave, a clap or a tear. Without Townstead none of this appears.

With **Townstead 0.8.0** (1.8.2) villagers also feel the cold and the heat, talk about their training and
what is on the order board, head off to meet friends at a hangout, speak of their settlement's customs
and how well it is run, and pass on what they have heard — only where Townstead says it is so. A system
your world switches off in Townstead's World Setup takes its talk with it, and Townstead's own Personas
keep their stories to themselves. (On NeoForge this needs a Townstead 0.8.0 build for 1.21.1.)

---

## What it does

### 💬 It's a conversation, not a vending machine *(new in 1.1.0)*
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

All 28 topics are converted — from the weather and what's for supper up through fears, regrets,
secrets, and the topics you only get with a spouse or your own children. Nothing pays you hearts
just for asking any more, and one config toggle puts it all back the old way.

### 🕯️ They hold you to what you said *(new in 1.1.0)*
Get a villager to tell you what really frightens them and it isn't a one-off scene. Days later
they'll bring it up themselves, ask you what you think would help, and later still tell you how it's
going. Promise you'll stand with them and they remember the promise — by name, out loud, a week
on. Say honestly that you can't promise that, and they remember *that* instead, and respect it.

Push them after they've told you no, though, and it's permanent. The topic opens warily from then
on, the warm route closes, and the only way back is an apology that doesn't pretend it never
happened.

### 🗣️ Just talk to them
Skip the menus entirely: type **`Hey Coralia! How's your day going?`** in normal chat and Coralia
answers — in chat, in her own voice, through the exact same dialogue engine as the GUI (same heart
gates, same memories, same moods, same gossip). No AI and no text generation: matching is
old-fashioned, deterministic keyword-and-phrase scoring with typo tolerance, and every line is
hand-written.

- **Call them by name** (`Hey Hanna!`, even typo'd), **look at them**, or just keep talking — your
  conversation partner sticks with you for follow-ups.
- **The village feels alive**: some villagers greet you as you pass (the peppy ones more than the
  introverted ones — and villagers who dislike you brush you off). Open the chat box and nearby villagers
  stop and turn to you; whoever you're talking with stays put, facing you, until a little while
  after the conversation ends. Shout *"How's everyone doing?"* in the square and whoever it applies
  to answers.
- **They respect your boundaries**: say *"bye"* to end it, *"stop talking"* to mute that villager
  for a while, *"never mind"* to change the subject. Insult one and they'll take it personally.
- Multi-turn depth works in chat too: get a villager to open up about their fears, then answer
  *"You could face it — I'd stand with you."*
- When a villager puts a real choice to you, the options come with their reply, numbered — answer in
  your own words, or just type `2`. While you're mid-decision an idle *"nice weather"* won't be
  mistaken for your answer.
- Everything is a config toggle (whole feature, greetings, attention, local chat, thresholds), it's
  per-player opt-out (`/conversations chat off`), and modpacks can add their own topics and synonyms
  via datapack.

### 💬 The Chat button, reimagined
MCA's existing **"Chat"** button now opens a clean **Conversations hub** instead of a random
one-liner. Pick a category and dig in — or click *"Never mind."* to step back out. (Prefer vanilla
Chat? One config toggle restores it.)

The hub is organized into six tidy categories instead of one endless list:

- **Chit-Chat** — how their day went, the food, the weather, and the season
- **Profession** — how they feel about their work
- **Village** — the place, the people, and the rumors going around
- **Events** — news and gossip going around
- **Personal** — their life story, hopes, dreams, fears, feelings, regrets, and secrets
- **Relationships** — dedicated talk for spouses and family (hidden from strangers)

Empty categories simply don't show up.

### 🧠 They remember what you asked
Villagers keep a per-player memory of your conversations (persisted with the villager, using MCA's
own long-term memory). Ask the same thing too soon and they'll gently call it out. Come back much
later and they'll *revisit* it on their own — *"I've been chewing on what you asked me…"*

### ❤️ Conversations that earn their depth
Not everyone spills their guts to a stranger.

- **Casual topics** (their day, work, food, the neighbors) are open to anyone.
- **Personal topics** (life story, dreams, fears) open up at **25+ hearts**.
- **Intimate topics** (feelings, regrets) need **60+ hearts** *and* a prior heart-to-heart — unless
  you're married to them.
- **Secrets** only come out once they've confided in you before.

Below the bar, villagers deflect — in character, not with an error.

### 🤝 A relationship deeper than hearts
Every villager now quietly keeps track of more than a number: how much they **trust** you, whether
they **respect** you, how **warm** they feel around you, any recent **tension** between you, and how
long you've simply **known** each other. None of it shows as a score — hearts stay MCA's one visible
measure — but all of it shows in what they're willing to say. Push too hard too early and doors stay
politely shut; be someone's rock for a week and watch what opens. Left alone, feelings drift back
toward what that villager's personality resting state is — grudges soften, and banked goodwill from
one great day doesn't last forever either. It's per-player, farming-proof, and persists with the world.

### 🎲 Conversations with real stakes
The deepest stances resolve like a tabletop check with four ways to land. A **crit** opens the
villager up further than you asked; a **success** lands as intended; a **partial** half-lands; a
**rebuff** misfires — in character, with a graceful way out, and sometimes a little lingering tension.
The outcome comes from your relationship, your hearts, their mood — and a dash of luck that is
**seeded**: closing and reopening the dialogue never re-rolls a bad answer. Come back tomorrow and
try again. First stances to use it, on the fears topic: *"You could face it. I'd stand with you."*
and *"Tell me the rest of it."*

### 🧑‍🌾 Personalized to each villager
Nobody sounds like a template:

- **Profession-aware work talk** with hand-written lines for every vanilla trade *and* the
  professions added by popular mods — MCA's own roles, More Villagers, Ars Nouveau, Chef's Delight,
  Ice and Fire, Vampirism, Werewolves. Any *other* mod's profession still gets a graceful
  self-personalizing line.
- **Food talk that respects MCA traits** — vegetarians, the lactose intolerant, and more answer
  differently.
- **Kids and teens answer in their own voice** — never with adult follow-ups.
- **All 13 MCA personalities** now get flavored overlays across the **20 most-heard topics**, each
  with two or three variants — the gloomy villager, the peppy one, and the greedy one answer the same
  question in genuinely different voices, and asking twice rarely gives you the same words back.

### 🎭 Passing moods
Something just happened, and it shows. A villager turns **grateful** or **smitten** after a gift,
**proud** or **annoyed** after a quest, **annoyed** if you hit them — and a whole village goes
**grieving** after a death or **elated** after a birth or wedding nearby. The mood colors their lines
for a while, then fades.

### 🌦️ They notice the weather, the season, and the day
Villagers remark on the sky above them — a clear day, the rain, a rolling storm — so a chat in a
thunderstorm doesn't sound like a chat in the sun. They also speak to the **time of year** and to
**festival days** — the spring bloom, midsummer, the harvest festival, midwinter. Run **Serene Seasons**
and the season tracks it exactly; without it, the season is read from the world calendar.

### 🚪 They notice who comes and goes
Beyond marriages and deaths, villagers now notice neighbours **moving into** the village and **leaving**
it for good — fresh faces and empty doorways both become news worth passing on.

### 🎁 Gifts they're grateful for
Give a villager a gift they like and they'll stay grateful for about a day. Married partners will
even thank you for the *specific item* — *"Still smiling about that poppy, if I'm honest."*

### 🗣️ Village gossip
Villagers notice **marriages, divorces, births, deaths, arrivals, and departures** happening around
them and share the news — with names — exactly once per player. Ask *"Anything happen around here
lately?"* in Events, or *"Any rumors going around?"* in Village, and see what's going around. And now
**every personality breaks the news in its own voice** — the gloomy one, the greedy one and the peppy
one report the same wedding very differently.

### 💍 Spouse & family talk
Married partners and family get their own branches — *Are you happy? Remember when we met? What
about our future? Is anything weighing on you?*

---

## Requirements

**Languages:** English (`en_us`), Brazilian Portuguese (`pt_br`), and European Portuguese (`pt_pt`) are
all complete across menus, the Social Journal, dialogue, all 21 personality overlays, Townstead
emotions, Chronicle entries, and Chat Mode (**`49,071`** key/value entries per locale across **`23`**
namespaces, including **`1,922`** keys in `mcaconversations`).

| | |
|---|---|
| **Minecraft** | `1.21.1` |
| **Mod loader** | NeoForge `[21.1.234,21.2)` (built `21.1.268`) |
| **Java** | 21 |
| **Required** | [MCA Reborn](https://www.curseforge.com/minecraft/mc-mods/minecraft-comes-alive-reborn) `[7.7.13,8)` for NeoForge (probed across `7.7.13`–`7.8.6+1.21.1`). If pairing with **Townstead `0.8.3+1.21.1`**, use MCA `7.8.3`–`7.8.6+1.21.1`; Townstead `0.8.2+1.21.1` needs `7.8.3+1.21.1` or `7.8.4+1.21.1` |
| **Multiplayer** | Both client and server must install MCA: Conversations at a matching protocol (**Protocol `13`** for `2.1.2`–`2.1.3`) |
| **Optional** | **MCA: Quests** `[0.8,)` (`2.0.6`) — quest-aware dialogue, live `Quests` category in Cinematic mode, speaker-constrained `talk_about` objective, and persisted `unlock_topic` reward |
| **Optional** | **MCA: Reputation** `[0.2,)` (`0.7.3`) — public standing, six-audience summaries, and villagers telling each other what you've done |
| **Optional** | **MCA Capitals** `[1.3,)` (`1.3.5+`) — capitals talk about their sovereign, heirs, houses and court |
| **Optional** | **MCA: Kingdoms** `[0.1,)` (`0.6.2+`, formerly Ultima Kingdoms) — kingdom-specific topics, guild contacts, `realm_court` petitions/work (`0.4.0+`), and `0.6.0+` / `0.6.2+` conversational governance (including Espionage & War Room) |
| **Optional** | **MCA: Crime** `[0.7,)` (`1.0.6`) — wanted/heat/jail awareness, witnesses, guard challenges, and live `Crime` actions in Cinematic mode |
| **Optional** | **MCA: Mob Compatibility** `0.3.4+` / `0.4.1+` / `0.4.3+` — 14 species families (including Fantasy Knights & Factions and Millager + 19 sub-roles), 14 MobCompat topics, surrender/redemption dialogue, canonical actor identity, and hostile/non-NPC exclusions |
| **Optional** | **Heartstead (`pueblovivo`)** `1.27.0` / `1.27.2` — unified CINEMATIC actions, needs/moodlets, personality facets, restaurants, pets/zoos, settlements, 8 branching topics, and 6 outing adapters |
| **Optional** | **Vampirism & Werewolves** — zero-static-link native NPC dialogue packs (`hunter`, `vampire`, `werewolf_human`) and 4 supernatural branching topics |
| **Optional** | **MCA: Romantic Expansion & MCA Social Expansion** — reflection-only relationship, vow/umbrella, and remote-correspondence integration |
| **Optional** | **Townstead** `[0.7.5,0.9)` (`0.7.6`–`0.8.3`) — *Life here* topics, needs, schedules, trades, calendar, Chronicles, village spirit (via `api.v1` on `0.8.0+`), Persona/story/costume ownership, animation bridge coordination, numbered choices, and dialogue menu toggle |
| **Optional** | **Runic Mods, Immersive Crafting, Effective Instruments & Shoulder Surfing Reloaded** — zero-static-link reflective bridges |
| **Optional** | **Serene Seasons** — villagers track the real season when installed (calendar fallback otherwise) |

> This is an **add-on** — MCA Reborn must be installed for it to do anything. Every optional mod above is a soft dependency: install any, all, or none of them.

> **Not the same file as the `1.20.1` download.** Use `mcaconversations-neoforge-2.1.3-1.21.1.jar` for NeoForge `1.21.1` and `mcaconversations-2.1.3.jar` for Forge `1.20.1`. Architectury is not required on either loader.

> **Back up your world before upgrading from 1.20.1.** Conversations imports your remembered gifts and chat-mode choice automatically on first load, and world data files keep compatible names and contents (multi-dimension `1.8.6` stores automatically migrate pre-1.8.6 Overworld records).

---

## Optional: MCA: Quests integration

If you also run **MCA: Quests**, villagers become quest-aware in conversation: they'll mention work that needs doing, react to quests you have active or ready to turn in, and the whole village hears about a finished quest as fresh gossip. Everything degrades cleanly if Quests isn't installed — *MCA: Conversations* works fully on its own.

---

## Configuration

Three files, generated on first run:

- **`config/mcaconversations-common.toml`** — server/common features, topic toggles, relationships, gossip, initiatives, and optional mod bridges (`[townstead]`, `[heartstead]`, `[mobcompat]`, `[vampirism]`, `[werewolves]`, `[romantic_expansion]`, `[social_expansion]`, etc.).
- **`config/mcaconversations-client.toml`** — dialogue style (`CINEMATIC`, `RESPONSIVE`, `MINIMAL`, `MCA_ORIGINAL`), `[emotions]` typography & animations, `[signals]` overhead speech bubbles, `[journal]` UI visibility, and Townstead dialogue menu preference (`overrideTownsteadDialogueGui`).
- **`<world>/serverconfig/mcaconversations-server.toml`** — per-world overrides for Chat Mode, RPG economy caps, and history limits.

Disabled features degrade to graceful fallback lines rather than breaking mid-conversation.

---

## For datapack & modpack authors

Almost all of the dialogue is **data**, not code. MCA merges same-named questions across namespaces,
so packs can add topics, extend the hub, or plug into a category without touching Java. The Java side
only registers a handful of custom dialogue conditions and actions into MCA's public registries. See
the project's `DATAPACK.md` for the full JSON vocabulary.

---

## Status & license

Actively developed (**`2.1.3`**); feedback and bug reports welcome. Licensed **GPL-3.0-only**, matching
MCA Reborn.
