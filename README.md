# MCA: Conversations

![Minecraft](https://img.shields.io/badge/Minecraft-1.20.1%20%7C%201.21.1-green)
![Loaders](https://img.shields.io/badge/Loaders-Forge%2047.x%20%7C%20NeoForge%2021.1.x-orange)
![Release](https://img.shields.io/badge/Release-2.1.3%20(Protocol%2013)-blue)
![Requires](https://img.shields.io/badge/Requires-MCA%20Reborn%207.6%20%E2%80%93%207.8-blue)
![License](https://img.shields.io/badge/License-GPL--3.0-lightgrey)

Deeper, less repetitive villager conversations for **Minecraft Comes Alive: Reborn** on **Forge `1.20.1`** and **NeoForge `1.21.1`**.

## Documentation

Start with the [documentation hub](docs/README.md) or [Getting Started](docs/GETTING_STARTED.md) for player guides, multi-version/loader setup, [commands](docs/COMMANDS.md), [configuration](docs/CONFIGURATION.md), [compatibility](docs/COMPATIBILITY.md), [pack authoring](docs/PACK_AUTHORS.md), and the [FAQ](docs/FAQ.md).

## Features (2.1.3)

- **Townstead Animation Bridge Fix (`TownsteadAnimationBridgeMixin`, `TownsteadPoseRoute`, Protocol `13`).** Updated the Townstead animation bridge hooks to match all `McaAnimationBridge.apply*` overloads and added a post-`BendStateRegistry.clearEntity` pre-sources snapshot alongside Townstead `0.8.2`'s `clearStaleBend`/`clearRigResidue` detection so conversation gestures yield cleanly to Townstead's own villager animations and poses across Townstead `0.7.6`–`0.8.2` (Forge `1.20.1`) and `0.7.7`–`0.8.2` (NeoForge `1.21.1`).
- **MCA Reborn & Townstead Mixin Signature Hardening (`MixinTargetPlugin`, `DialoguesMixin`, `TownsteadRpgDialogueScreenMixin`, `@Pseudo` MCA/Townstead mixins).** Pinned `DialoguesMixin`'s `apply` hooks and MCA/Townstead `@Pseudo` mixin selectors to exact JVM descriptors, hardened `MixinTargetPlugin`'s `followShape` / `hasButtonPressedMethod` / legacy Townstead probes to fail closed on mismatches, and added `@Final` alignment on `TownsteadRpgDialogueScreenMixin` to prevent startup crashes across mod versions.

## Features (2.1.2)

- **Living Social Journal Overhaul, Six-Audience Standing & Promised Supply Fulfillment (Protocol `13`).** Upgrades the Social Journal with live People search, filters (**All**, **Friends**, **Family**, **In Memory**), sorting (**Recent**, **Name**, **Relationship**), three-collection pagination inside a measured 24,576-byte wire cap with monotonic `requestId` correlation, timed read-dwell marking, quiet-hours controls, organic journal disclosures/return letters/condolences (`OrganicSocialDirector`), live six-audience standing summaries with settlement context, localized return-summary cards, hostile/negative-heart relationship role demotion, and promised everyday supply-item gift fulfillment (`CommitmentObserver`).
- **Expanded Profession Work Scenes, `pt_pt` Overlays & Kingdoms `0.6.2+` Governance Expansion.** Expands 36 profession packs with 61 interactive follow-up work scenes and clearer supply/deadline commitment prompts, adds European Portuguese (`pt_pt`) voice overlays across all 21 personality namespaces, and adds the Kingdoms **Espionage** tab, **Consult War Room Map** shortcut, **Kingdom & Civic** info drawer, overhead governance attention signals, scrollable Compact Kingdoms Overlay, and live council-debate/warfare SPI providers.
- **Townstead `0.8.2` / `0.7.6`, MCA Reborn `7.7.6+1.20.1` & Companion Mod Hardening.** (Townstead `0.8.2` itself needs MCA `7.7.5+1.20.1`; see [Compatibility](docs/COMPATIBILITY.md).) Coordinates Talk ownership (`TalkOwnershipCoordinator`, `InteractScreenLegacyTalkMixin`), scoped route grants, `RpgDialogueScreen` input/numbering/`F1` HUD restoration (`RpgDialogueHudCoordinator`), `ScreenEvent.Closing` child-screen restoration, tri-state `DispatchResult` native MCA safety, connection/session-scoped Kingdoms handoffs, canonical MobCompat actor identity (`CanonicalActorIds`), Heartstead wear-part sync, `/conversations client trace on|off|dump`, and updated sibling APIs (`MCA: Reputation 0.7.3`, `MCA: Crime 1.0.6`, `MCA: Quests 2.0.6`).

## Features (2.1.0)

- **MCA: Kingdoms `0.6.0+` Conversational Governance Companion (Protocol `11`).** Strict reflection-only integration via `KingdomAudienceBridge` (`contractVersion == 1`, zero static Kingdoms bytecode links) adding conditional sidebar governance tabs (**Local Affairs**, **Politics**, **Diplomacy**, **Treasury**, **Justice**, **Defence**, plus **Work** entries) with original medieval icons in `CINEMATIC` dialogue, a compact **Kingdom Affairs** overlay in `RESPONSIVE`/`MINIMAL`/`MCA_ORIGINAL` styles, reflective specialist handoffs to Kingdoms' Task Hub and War Room (`ClientChoiceMessages.registerChildScreen`), private EN/PT chat governance routing requiring explicit option numbers to commit, 7 `kingdom_audience`-gated branching topic packs (`87` catalog topics total), client display-only `[kingdoms]` toggles, and Cinematic SPI fixes (`hideWhenEmpty`, subtitles/disabled reasons, clickable highlighted confirmations, proven-identity deduplication). Degrades cleanly when Kingdoms is absent, Standalone, older than `0.6.0`, or Living Realms is disabled.

## Features (2.0.4)

- **Comprehensive Dialogue Overhaul (EN / PT-BR / PT-PT) & Redrawn Icons.** Rewrote all 37 profession packs, 72 branching topic packs, 6 personality voice families, 21 personality overlays, 1,002 MobCompat entries, and Social 2.0/letter/journal/chronicle text for natural conversational writing, and redrew all 160 Cinematic icons, 8 status icons, and 15 conversation signals while preserving existing resource-pack paths and coordinates.
- **Townstead Character Ownership, Privacy & Wellbeing.** Townstead Personas, story participants, and costumed villagers stay exclusively with Townstead; family names respect Townstead discovery rules; promises pause while Townstead owns a villager; village news persists across restarts; letters/invitations check Townstead ownership per player (including unloaded villagers); and thirsty villagers gain a **Life here** wellbeing check-in when Townstead thirst is active.
- **Social Journal Recovery, Pagination & Archival (Protocol `10`).** Spoken conversations and accepted gifts always record Known Villagers on the server regardless of client UI toggles; existing `2.0.2`/`2.0.3` saves recover previously met villagers automatically; journal sync uses monotonic revisioned pagination (`MAX_ENCODED_BYTES = 24,576`) with durable per-player overflow archival (`mcaconversations_journal_<uuid>`) beyond 256 hot players and `/conversations journal inspect`.
- **Actionable Village News & Crowd Coordination.** `STATE_CHANGE` initiatives require a fresh actionable episode, count against `maxInitiativesPerVillagerPlayerDay`, deduplicate public village events across witnesses via `StateChangeNoticeLedger`, and rotate single-speaker crowd selection cleanly.
- **MCA: Mob Compatibility `0.4.3`, Quests Interop & Unified Portraits.** Adds **Fantasy Knights & Factions** (`fantasy_factions_ways`) and **Millager** (`millager_watch`) coverage (`14` MobCompat topics / `80` catalog topics total; see [MobCompat 0.4.3 Coverage](docs/MOBCOMPAT-0.4.3-COVERAGE.md)), `mobcompat_subrole` / `mobcompat_adapter` gates, speaker-constrained `mcaconversations:talk_about`, `SocialLifeSavedData`-persisted `mcaconversations:unlock_topic`, and head-centered `SpeakerPortraitRenderer` framing across Cinematic and Choice screens.

## Features (2.0.3)

- **Heartstead (`pueblovivo`) deep optional integration.** Reflectively integrates Heartstead `1.27.2` / `1.27.0` (zero static bytecode links) across needs, bounded moodlets, personality facets, NPC social bonds, settlements, restaurants/cafés/taverns, pets & zoos, villager favors (non-overlapping with `MCA: Quests`), and RPG/troops, with configurable dialogue UI, camera, overhead bubble, and animation ownership plus 8 Heartstead branching topics (`conversations.cat.heartstead`), 4 social20 dialogues, 6 shared outing adapters, and `/conversations compat heartstead`. See [Heartstead Integration](docs/HEARTSTEAD_INTEGRATION.md).
- **Cinematic feature parity & crisp sprites.** Adds an **Ambient Needs Strip** and a 3-tab scrollable
  **Villager Info Drawer** (`Overview`, `Genes`, `Needs & World`) to `CINEMATIC` mode exposing MCA
  genetics, traits, family, village, Townstead hunger/thirst/fatigue/temperature, Heartstead emotions/skills/tastes/RPG info, and dynamic
  `townstead_more` / Heartstead actions (`en_us`, `pt_br`, `pt_pt`), alongside undistorted icon/nine-slice sprite
  rendering across all styles and the Social Journal plus explicit `iconWidth`/`iconHeight` SPI overloads.
- **Default-on overhead speech bubbles & three-tier chat suppression.** Intercepts MCA, Townstead, Heartstead, and
  add-on villager lines into shader-safe parchment speech bubbles while keeping Chat Mode choices and TTS
  intact.
- **Per-quest filtering, activity gating & screen stability.** Adds optional `"quest"` filtering on
  `conversations_quest_completed`, defers initiatives while villagers are busy in external activities, fixes
  chore/location reply crashes in non-Cinematic styles, and exits the dialogue GUI cleanly on **Go Home**
  and **Other** (`mcamobcompat_other`).

## Features (1.8.7)

- **Portuguese localization & Chat Mode parity (`pt_br` + `pt_pt`).** Scoped personality-overlay
  translation widening strictly to keys covered by this mod's 21 personality overlays so native MCA
  lines stay in Brazilian Portuguese (`pt_br`), added complete European Portuguese (`pt_pt`) base UI,
  dialogue, Townstead, and Chronicle translations, added Portuguese Chat Mode and dynamic hub
  matching across all intent packs with accent-folded normalization, and cleaned up English/Portuguese
  translation issues.

## Features (1.8.6)

- **Hardened multiplayer, dimension, and modpack compatibility.** Dimension-isolated village cultures,
  residency, and court news; 14-day revival grace window before pruning dead villagers (`MCACorpses` /
  Staff of Life); raw HIGH-priority chat capture compatible with `LocalizedChat`; complete
  `MobCompatPersons` hostile exclusions; and currency-tag acceptance (`#runecraft:coins`,
  `#numismaticoverhaul:coins`, `#forge:coins`, `#c:coins`) alongside coin-neutral prose.
- **Smoother Chat Mode & presentation.** Global Chat Mode starters for every `chat_required` topic
  (including `capitals.*`, `place`, `guild_contact`, and `realm_court`), `Back.` always sorted last,
  accurate gesture animation timing and Townstead bubble positioning, and quiet `attentionBubbles = false`
  menu/chat fallback without unnecessary background packets.

## Features (1.8.3)

- **Villagers gesture.** When a villager's line actually reaches you — a reply, a greeting, a
  farewell, thanks for a gift that helped — they may nod, wave, shrug or put a hand to their chest,
  chosen from what the line means, never from its words. Gestures are short, cosmetic and drawn by
  this mod alone (no Emotecraft needed); a villager holding a tool only nods, nobody gestures in
  danger, and a private conversation's gesture is seen by you alone. Reduced motion plays a smaller
  version, and each client can turn them off.
- **Something on their mind.** A small bubble over a villager who has something new for you: a
  conversation you left open, a promise come due, news you have not heard, or — with Townstead — a
  need they are struggling with. It appears only when the conversation it leads to can open right now,
  disappears once you have heard it, and *Something on your mind?* in the menu opens it. Remind me
  later, mute a villager or a category, and set the bubbles' size, opacity, distance and contrast.
- **Optional, off by default:** a villager's chat line can show briefly in their bubble (a client
  setting, also in the card's settings), and with Emotecraft on the server a villager who knows you can
  answer your wave or clap (a server setting). Neither changes anything but what you see.
- **With Townstead,** Townstead's own poses keep priority, and an explicit Townstead reaction still
  plays through Townstead when the moment is public.
- **For pack authors,** gestures, their clips and the signals are all data: three new datapack
  sections, an `expression` field on beats, a `conversations_expression` action, and resource-pack
  clips and icons. See [DATAPACK.md](DATAPACK.md).
- **Network protocol 6.** Client and server must both run 1.8.3.

## Features (1.8.2)

- **Townstead 0.8.0, through its public API.** On Townstead 0.8.0 Conversations reads only Townstead's
  versioned public API; on 0.7.x it keeps the 1.8.0 integration. Villagers can now feel the cold and
  the heat, talk about how their training is going and what is on the order board, set off to meet
  friends or sit with them at a hangout, speak of their settlement's customs and how well it is run, and
  mention what they have heard — each only where Townstead says it is true, and a fact Townstead cannot
  supply is left unsaid rather than guessed.
- **The world's Switchboard decides.** A Townstead system a world switches off takes its topics, fields
  and conditions with it, and nothing else; Conversations keeps working.
- **Two players, two answers.** Townstead's relationship and held-item context is now read for the
  player in the conversation, not for whoever stands nearby, and two dimensions' villages of the same
  number no longer share news.
- **Townstead's Personas stay Townstead's.** An authored Persona keeps its own screen, menus and
  stories; Conversations offers it nothing generic, by any route, and never reveals a family name
  Townstead has not told you.
- **Townstead's own screen numbers its choices** at your display preference, and number keys work there
  only when your shortcut preference allows.

## Features (1.8.1)

- **A first meeting sounds like one.** A villager who has never met you says a plain hello rather
  than greeting you by name like an old friend; someone you have met says "hello again"; a regular,
  a friend, a confidant, a spouse, a relative and somebody you have fallen out with each get a
  greeting of their own, in their own personality's voice.
- **Friendship has to be lived.** How close a villager treats you now needs separate days of actually
  talking and the familiarity you have built, not just hearts — and being their parent, child or
  sibling finally counts as family. Worlds from before this version, and MCA worlds adding
  Conversations for the first time, keep the friendships they had.
- **Walking through the village is quieter.** Friends greet you more often than strangers, one
  greeting at a time, and a villager who says hello as you pass keeps walking unless you answer.
- **Nobody knows your name before you have met.** Strangers greet and see you off without it, a
  respected stranger gets courtesy and nothing presumed, and partners and family have greetings of
  their own — your child greets you as a parent, your parent as their grown child. Every personality
  voices all of these greetings in character.
- **Townstead villagers live their Townstead lives in conversation.** With Townstead installed, a
  *Life here* category of eight topics — how they are keeping, their day, their trade, the years,
  their people, their places, what the village is becoming, the calendar — answers to their real
  needs, shift, trade level, building, village spirit and calendar. Villagers at work or worn out put
  off long talks in chat, collapsed ones do not greet you, a gift only counts as having helped when it did,
  the village gossips about crises, promotions, birthdays and new buildings, and a reply can play a
  heart-neutral reaction (with Emotecraft). Without Townstead, none of it appears.

## Features (1.7.3)

- **Topics that belong to a kingdom.** With MCA: Kingdoms installed, a topic can be offered only to
  villagers of the right kingdom, judged by where they live or where they came from, and only while
  the player stands well enough with its faction. The restriction holds on every way into a
  conversation — the dialogue screen, a numbered reply, typed chat, the dynamic hub, a crafted packet —
  and a gate Kingdoms cannot answer hides what it guards.
- **Guild contacts.** A villager appointed to speak for a guild can explain what the guild does and
  put in a request for an introduction or for its commissions. Kingdoms decides; the villager relays
  its answer to you alone and never repeats where an introduction leads.

## Features (1.7.2)

- **Villagers remark on what they know you for.** With MCA: Reputation 0.6.0, a villager who has
  heard that you stood your ground, or that somebody got hurt, can say so — filtered through what
  *that villager* knows, and never mistaken for liking you.
- **An apology is paid for once.** A conversation deed is recorded against the decision and the exact
  grievance it answers, not against whoever you said it to, and a fuller apology supersedes a partial
  one instead of stacking on it.

## Features (1.7.1)

- **Villagers stay put and face you** for the whole of a discussion, including minutes of reading,
  and are handed straight back to their schedule when it ends.
- **Sixteen blocks to keep talking**, with a second's grace out to twenty-four; nothing can be *done*
  from out of range, and opening a conversation still takes MCA's ordinary reach.
- **An attack ends the conversation for good**, and the villager is free to flee; a guard still
  fights back unless the server asks otherwise.
- **Another player can take the villager over** cleanly: the first player's window closes saying so,
  and nothing from it can reach the new conversation. The choice channel is protocol 4, so update
  client and server together.

## Features (1.7.0)

- **The restrained card is now the one you get.** New installations default to
  `dialogueMenuStyle = MINIMAL` and `motionMode = REDUCED`: the same numbered menu and the same
  input, drawn as one flat panel with a hairline above the answers, a plain numeral, and a focus
  mark in the row's gutter that moves no text. The full card is unchanged and one setting away.
  Upgrading changes nothing — an existing `mcaconversations-client.toml` already states both keys,
  and a stored `RESPONSIVE` or `FULL` is read as a choice, not as an old default.
- **Reduced motion means reduced motion.** Under `REDUCED` the only animation left is a short fade
  when the menu genuinely opens and closes. Focus, selection, expanding a clipped answer and turning
  the page are immediate. The entrance belongs to the menu rather than to each question, so a pause
  between two turns of a conversation is the card waiting, not the card closing and reopening.
  As before, this governs Conversations' own effects; Townstead keeps its own screen, camera and
  typewriter.

- **The card can show its own working.** Two overlays open inside the response viewport without
  moving anything: `H` lists the lines this client actually received and the responses it sent, each
  with its real outcome, bounded and forgotten when you disconnect; `P` changes the menu style,
  motion, reveal, interface sounds and control hints in place, and says plainly when the legacy
  `numberedResponses = false` switch is overriding the style you configured. Neither can select a
  response, and neither claims Townstead's own screen.
- **An offered topic that cannot be opened says why.** Ask a villager about something their own menu
  was showing you and you get a sentence — they are working, you already talked about it today, they
  are not ready — instead of silence. The sentence is a description of a refusal that already
  happened, never permission: selecting a topic still goes through the server's ordinary gate, and
  nothing you have not been shown is ever mentioned.

## Features (1.5.0)

- **The speaker has a face.** The villager you are talking to is framed in the card header, so the
  line you are reading has someone attached to it. MCA keeps ownership of the identity, profession
  and mood it already displays; the card adds a face and nothing else.
- **The card is a vanilla screen.** The panel and its recessed list body are flat translucent
  backing fills, capped by the two shading gradients vanilla puts at the ends of a list, and the two
  things that genuinely are buttons — the number badge and the page controls — are nine-sliced out of
  the button strip in `widgets.png`. A resource pack that reskins vanilla menus reskins those with
  it, and the card has no colour scheme of its own to fall out of step with the rest of the game.
- **An optional reveal.** `questionRevealMode = FAST` lets the villager's line appear a few
  characters at a time. It is off by default, skipped when motion is off, and any input finishes it.
- The portrait is dropped rather than shrunk on narrow or short screens, so the reading width is
  never traded for it. Network protocol remains 2.

## Features (1.4.4)

- **A conversation card with deliberate visual hierarchy** — villager names anchor the prompt in
  bold yellow, the rows sit in a recessed list body, and the focused response takes vanilla's
  selection frame with a highlighted number badge and a fixed hitbox.
- **Motion that explains state and then stops** — new offers rise into place, rows enter in a short
  cascade, focus eases, selection presses and locks, and page changes shift only a few pixels. Full,
  reduced, and disabled motion profiles keep every focus and lock cue functional. The motion settings
  govern Conversations' own card effects only; where Townstead owns the dialogue screen, its camera,
  typewriter and screen behaviour stay Townstead's and are not changed by them.
- **Short screens and custom fonts are first-class** — every vertical measurement follows the active
  font, pages contain at most nine shortcuts and only as many rows as fit, clickable page arrows
  agree with wheel and keyboard paging, and an oversized response is clipped with a full-text hover.
- **Keyboard and mouse no longer fight** — a stationary pointer cannot restore an old hover after an
  arrow key moves focus; actual pointer movement or a click immediately returns pointer control.
- **One visual language across frontends** — chat names and entire quick-reply lines share the same
  speaker emphasis, while Townstead keeps its native RPG screen and receives only matching, five-tick-faded
  number badges. Network protocol 2 and all server-owned dialogue outcomes are unchanged.

## Features (1.4.3)

- **Conversations finally have room to breathe** — the base MCA interaction screen now uses a
  responsive choice card instead of the fixed 170-pixel popup. Questions and answers form a clear
  vertical hierarchy, long responses wrap, each full row is clickable, and menus page at nine
  responses rather than overlapping the villager or falling off the screen.
- **Use the input that is comfortable** — click a response, press its top-row or Numpad number, move
  with Up/Down and confirm with Enter or Space, or use Home/End and Page Up/Page Down on larger menus.
  Focus has a visible border, scrolling belongs to the open conversation instead of changing the
  hotbar, and the first input locks the offer so a double-click or held key cannot apply it twice.
- **Chat choices are complete and readable** — quick replies are one per line and no longer stop at
  five; the bundled six- and eight-response menus show every response. Bare multi-digit replies such
  as `10` remain supported, while ordinary sentences containing numbers remain ordinary speech.
  With an empty chat box open, `1`–`9` can select directly without broadcasting the digit.
- **The number is presentation; the offer is authority** — protocol 2 synchronizes a revisioned,
  bounded projection of MCA's exact constraint-filtered answer order. The client sends only a
  revision and absolute index; the server re-resolves the answer, villager, distance, interaction,
  expiry, and constraints, then consumes it before running MCA's existing answer path.
- **Townstead keeps owning its RPG screen** — when Townstead is installed, its existing wrapped,
  scrollable hub/submenu/Back model receives visible number badges and digit activation. Its camera,
  typewriter, mouse, arrows, Enter behavior, and native selection routine remain intact.

## Features (1.4.1)

> **Since 1.4.1, a villager is somebody in particular.**

- **Two farmers stop being one farmer (new)** — every villager now carries a small set of stable
  anchors: two things they are interested in, two things they value, a comfort, an aversion, and a
  way of working, of being sociable, and of opening up. They are generated once from the world seed
  and the villager's own id, and never rerolled — not on a restart, not when they move, not when a
  different player talks to them. Two players meet the same person.
- **Situations that are actually going on (new)** — a librarian has *a specific damaged book*: hers,
  with a specific kind of damage, and it stays hers until it is dealt with. Ask about her work and
  she tells you what is wrong with it. Come back and it has dried, or it has not. Two librarians in
  one village are worrying about two different volumes.
- **Promises the game can check (new)** — "I can bring you wool" is only ever offered when something
  in the running game can actually watch for wool arriving. If nothing can, the button says what it
  honestly means instead. No villager will ever thank you for something you did not do, or accuse
  you of breaking a promise nothing was watching.
- **She does not always agree with you (new)** — advise the librarian to save the ink and let the
  pages warp, and whether she takes it depends on what she values. When she pushes back she names
  the reason, and you can hold your ground or hand the judgement back to the person who actually
  knows books.
- **You cannot shop for a different subject (new)** — closing the screen and reopening it gets you
  the same conversation. What she raises is decided once, from the world and your shared history,
  and reopening a window is not a reroll.
- **Seven more things to ask about (new)** — what she enjoys, what she will not do, how her days
  run, where she came from, which corner of the village is hers, what she makes of you, and what the
  two of you have been through. That last one is adult-only and needs time on the clock, because
  there has to be a history before there is a topic.
- **A village that is somewhere in particular (new)** — every village draws six things once and
  keeps them: a tradition, a public value, a shared work worry, a landmark, a festival, and an
  argument currently going on. Residents do not all agree about them — whether somebody is glad of
  the frost supper depends on who they already are — and two players walking in from opposite
  directions find the same place.
- **News that travels, and can be corrected (new)** — a thing one villager knows can reach the
  villager next to them. It loses confidence with every telling and never gains detail, a confidence
  does not become ordinary by being repeated, and what you said about yourself never travels unless
  you made it public. Because the event keeps its identity through the whole chain, setting the
  record straight later corrects the actual event rather than one villager's copy of it.
- **Villagers who know when not to talk to you (new)** — what a villager may start on its own is
  budgeted and gated: at most one greeting per villager per day, nothing at all from somebody asleep,
  fighting, panicking or busy with another player, and a "stop talking" that is honoured before
  anything else is even considered. Greetings are raised by `GreetOnApproach`, as one line that costs
  nothing against the day's initiative allowance. `InitiativePlanner` raises everything else
  unprompted: a promise that has come due, a rupture between the two of them that has not been
  acknowledged, a thread the villager left open and is ready to pick back up, and their own situation
  having changed since they last spoke — plus, with MCA: Reputation or MCA: Capitals installed, the
  village having just changed its mind about the player, or this villager's own place at court having
  changed. Each of those can open a decision page and spends the day's one allowance, except a changed
  situation, which is gated the same way but never counts against that cap. All of it is gated by the
  same busy/asleep/muted checks as a greeting.
- **Somebody else can join in (new, off by default)** — in chat mode, a second villager may
  corroborate something public, differ about a preference, add a detail only their trade would know,
  remember a family event differently, or tell the first one that it is not theirs to tell. Three
  speakers, fixed turn order, and every line has to answer the one before it.

## Features (1.1.0)

> Asking a question is not what earns affection — answering one is.

- **Your reply is what shapes the relationship** — asking a villager how their day went used
  to hand you hearts for the click. It doesn't any more. Now they *answer*, and **you** choose what
  to say back, and that is what lands. Sit with someone's bad day and offer to take something off
  their hands, and you've earned something. Tell them everyone has bad days and then double down
  when they bristle, and you've lost it — and apologising settles the air without buying the hearts
  back, because a slight isn't undone by saying sorry. **All 28 catalogued topics are converted** —
  from the weather and what's for supper up through fears, regrets, secrets, and the spouse and
  family topics — and no topic pays hearts for being clicked any more.
- **Conversations that remember (new)** — tell a villager you'll stand with them and they hold you
  to it a week later, by name. Get them to crack all the way open about what frightens them and
  they answer differently ever after, because they know you remember. Press them after they've said
  no and that is permanent: the topic opens warily from then on, and the only way back is an honest
  apology that doesn't erase it.
- **The same conversation by typing (new)** — every one of those choices is reachable in chat, in
  your own words. When a villager puts a decision to you, the options come with it, numbered, so you
  can answer `2` if you'd rather pick than phrase. While you're mid-decision, an idle "how's the
  weather" can't be mistaken for your answer.

## Features (1.0.0)

- **Chat mode** — talk to villagers by just *typing*. `Hey Coralia! How's your day going?` in
  the vanilla chat box gets an answer in chat, in her voice, through the **same dialogue engine** as
  the GUI — identical heart gates, cooldowns, moods, dialogue checks, memories, and gossip. No
  AI/LLM: matching is deterministic, datapack-driven (keywords + phrases with typo tolerance,
  synonyms, negation awareness), and unit-tested. Address villagers by name, by looking at them, or
  just keep talking — your conversation partner stays "sticky" for follow-ups. Multi-turn depth
  works too: open up their fears, then answer *"You could face it — I'd stand with you."*
- **A living village** — villagers *may* greet you as you pass (a personality-weighted daily
  coin flip — the peppy farmer usually says hi, the introverted librarian rarely; villagers who dislike you
  brush you off instead). Open the chat box and nearby villagers stop and turn to you expectantly;
  your conversation partner stays put, facing you, until a while after the conversation lapses —
  and still flees danger. Say *"bye"* or *"stop talking"* and they respect it, per villager.
  Shout a question in the square and the villagers it applies to answer, staggered. Optional
  radius-local chat (`chatModeLocalChat`, off by default, EXPERIMENTAL) keeps conversations
  neighborhood-scale.
- **A relationship deeper than hearts** — every villager quietly tracks how much they *trust*
  and *respect* you, how *warm* they feel around you, recent *tension*, and how long you've known
  each other. Hearts stay MCA's one visible number — the vector never shows and never grants
  hearts; it decides which replies open up and how they land. It drifts back toward the villager's
  personality baseline over days, is capped against farming, and is per-player.
- **Dialogue checks** — the deepest stances resolve like a CRPG check with four outcomes:
  a *crit* opens the villager further than asked, a *success* lands, a *partial* half-lands, a
  *rebuff* misfires in character (and always exits gracefully). Outcomes come from the relationship,
  hearts, mood, and a **seeded** roll — closing and re-opening the screen never re-rolls; coming
  back tomorrow might. Piloted on the fears topic: try *"You could face it. I'd stand with you."*
- **Chat, replaced** — MCA's own "Chat" button now opens the Conversations hub: how their day
  *actually* went, whether they like their work, food, the neighbors, their life story, dreams,
  fears, feelings, regrets, and secrets. (Reachable via `hubEntryMode`; see CONFIG.md.)
- **Category menu** — the hub opens on six clean categories (Chit-Chat, Profession, Village,
  Events, Personal, Relationships) instead of one long list; pick one to see its starters, with
  "Something else." to step back. Categories with nothing to offer are hidden — Relationships
  only appears for spouses and family.
- **Personalized per villager** — work talk is profession-aware (hand-written lines for all
  vanilla trades plus every profession mod in the pack: MCA, More Villagers, Ars Nouveau, Chef's
  Delight, Ice and Fire, Vampirism, Werewolves — and a self-personalizing generic line for any
  other mod's professions); food talk respects MCA traits (vegetarian, lactose intolerance, ...);
  children and teens answer in their own voice. **Every personality has a flavored overlay** — all 16 of MCA 7.7's, plus MCA 7.6's
  `athletic` and the four 7.6 spellings (`witty`/`shy`/`lazy`/`grumpy`) kept as aliases of their
  7.7 successors, so a villager keeps its voice across an MCA upgrade. 21 overlay namespaces in all. Each covers the
  high-traffic lines (greetings, check-ins, day/work/village, the topic openers, deflects, gossip and
  the personality-voiced chat-mode deflections), each with 2–3 variants — a crabby villager and a
  peppy one answer the same question in visibly different words. **New in 1.2.0:** the overlays reach
  the first *reply* as well as the opener, so accepting sympathy, accepting help, being promised
  support and being asked again days later all sound like the villager saying them — not like one
  narrator speaking for everyone after the first sentence

## Requirements

| Minecraft | Loader & Java | Published Release | Network Protocol | Required MCA Reborn |
|---|---|---|---|---|
| **1.20.1** | **Forge** `[47,)` (built `47.4.10`, **Java 17**) | **`2.1.3`** (`mcaconversations-2.1.3.jar`) | **`13`** | `[7.6,8)` — `2.1.4` is built on `7.7.7+1.20.1`, probed across `7.6.20`–`7.7.7+1.20.1` |
| **1.21.1** | **NeoForge** `[21.1.234,21.2)` (built `21.1.268`, **Java 21**) | **`2.1.3`** (`mcaconversations-neoforge-2.1.3-1.21.1.jar`) | **`13`** | `[7.7.13,8)` — `2.1.4` is built on `7.8.6+1.21.1`, probed across `7.7.13`–`7.8.6+1.21.1` |

In multiplayer, **both client and server** must install MCA: Conversations at matching **Protocol `13`** (`2.1.2`–`2.1.3`).

> **Architectury is not declared as a dependency of this mod.** MCA `7.6` on Forge `1.20.1` requires it and declares it itself; MCA `7.7+` (Forge `1.20.1`) and MCA `7.7.13+` (NeoForge `1.21.1`) dropped it entirely. Conversations has never referenced Architectury.

> **MCA `7.7.0-beta.1` on Forge `1.20.1` does not work — with or without this mod.** That build ships a truncated `forge-mca.refmap.json`, so MCA's own `MixinLivingEntity` fails to apply in a production runtime. Use **`7.7.0-beta.2`** or newer (or `7.6.20`–`7.6.26`).

> **Using Townstead?** Each Townstead release names the exact MCA Reborn builds it accepts. The latest, `0.8.3`, takes MCA `7.7.5`–`7.7.7+1.20.1` on Forge `1.20.1` and `7.8.3`–`7.8.6+1.21.1` on NeoForge `1.21.1`; Townstead `0.8.2` takes only **MCA `7.7.5+1.20.1`** on Forge `1.20.1` or **MCA `7.8.3+1.21.1` / `7.8.4+1.21.1`** on NeoForge `1.21.1`.

### Languages

**English (`en_us`)**, **Brazilian Portuguese (`pt_br`)**, and **European Portuguese (`pt_pt`)** are all
complete across UI strings, the Social Journal, the full base dialogue pool, all **21 personality
overlays** (`mca_dialogue_*`, expanded to `pt_pt` in `2.1.2`), age voices, Townstead emotions,
Chronicle entries, and Chat Mode vocabulary (**`49,071`** key/value entries per locale across **`23`**
namespaces, including **`1,922`** keys in `mcaconversations`). MCA gates per-personality dialogue to
`en_us`/`ru_ru`; a narrow client-only hook widens that gate to the locales this mod ships complete
overlays for and scopes that widening strictly to overlay-covered keys so native MCA lines never lose
their localization, while preserving MCA's voice-pack and online-TTS restrictions untouched.

Optional: **MCA: Quests** `[0.8,)` (`2.0.6`), **MCA: Reputation** `[0.2,)` (`0.7.3` — public standing, six-audience summaries, and speaker-filtered deed remarks), **MCA Capitals** `[1.3,)` (sovereigns, heirs, houses, and court news), **MCA: Kingdoms** `[0.1,)` / `0.6.2+` (kingdom-gated topics, guild contacts, `realm_court`, and `0.6.0+`/`0.6.2+` conversational governance + Espionage & War Room), **MCA: Crime** `[0.7,)` (`1.0.6` — wanted/heat/jail conditions, witnesses, voiced guards, and Cinematic Crime actions), **MCA: Mob Compatibility** `0.3.4+` / `0.4.3+` (14 species families including Fantasy Knights & Factions and Millager, 14 topics, surrender/redemption dialogue, canonical actor identity, and hostile exclusions — see [docs/MOBCOMPAT-0.4.3-COVERAGE.md](docs/MOBCOMPAT-0.4.3-COVERAGE.md)), **Heartstead (`pueblovivo`)** `1.27.0` / `1.27.2` (needs/moodlets, CINEMATIC actions, 8 topics, 6 outing adapters — see [docs/HEARTSTEAD_INTEGRATION.md](docs/HEARTSTEAD_INTEGRATION.md)), **Townstead** `[0.7.5,0.9)` (`0.7.6`–`0.8.2` — *Life here* category, Persona/story/costume ownership, Switchboard, Chronicles, animation bridge, and dialogue menu toggle — see [docs/TOWNSTEAD.md](docs/TOWNSTEAD.md)), **Vampirism & Werewolves** (supernatural topics & native NPC dialogue), **MCA: Romantic Expansion** (`1.0.6` Forge / `1.1.5` NeoForge) & **MCA Social Expansion** (`1.0.1`), **Shoulder Surfing Reloaded**, **Runic Skills/Classes/Races/Gods & RPG Lore**, **Immersive Crafting** (`immersive_smithing`, `immersive_tanning`, `immersive_jewelry`, `immersive_enchanting`, `immersive_brewing`, `immersive_wool`), **Effective Instruments**, **Serene Seasons**, and **Emotecraft** (needed only for optional `playerEmoteResponses` or legacy Townstead reactions, not built-in villager gestures) — all soft dependencies; the mod works fully without any of them.

## How it works

MCA's dialogue system loads datapack JSON from any namespace and merges same-named questions, so
most of Conversations is data: `data/mcaconversations/dialogues/*.json` adds new questions and extends MCA's
`main`/`greet`, alongside 16 owned datapack sections (`conversation_catalog`, `social_dialogues`, `chat_intents`, Living Histories templates, and cosmetic expression/attention rules). The Java side registers custom dialogue conditions/actions
(`conversations_gossip`, `conversations_disposition`, `conversations_check`, `conversations_say`, ...) into
MCA's public registries and resolves MCA Reborn and optional companion mods reflectively (`McaBinding` and `compat/*`). `mcaconversations.mixins.json` lists **`35`** mixins on Forge `1.20.1` (`14` common + `21` client) and **`36`** mixins on NeoForge `1.21.1` (`15` common — adding `PlayerLegacyDataMixin` for `ForgeCaps` migration — + `21` client), gated by `MixinTargetPlugin` and soft-failing on missed injection points (`injectors.defaultRequire = 0`, except `PlayerLegacyDataMixin` on NeoForge). Chat mode's matcher is a second *frontend* to the same engine: free text resolves to the exact `(question, answer)` a GUI click would send, so parity is structural, not re-implemented; its intents live in `data/<any-namespace>/chat_intents/*.json` and are fully datapack-extensible.

On the client, `client.dialogue` and `client.dialogue.cinematic` render the interaction-screen interface across four configurable styles — **`CINEMATIC`** (default), **`RESPONSIVE`**, **`MINIMAL`**, and **`MCA_ORIGINAL`** (`DialogueMenuStyle`) — with head-centered portraits (`SpeakerPortraitRenderer`), expressive emotion markup (`client.dialogue.emotion`), paging, mouse and keyboard navigation, narrator announcements (`DialogueChoiceNarrator`), optional text reveal (`OFF` / `NORMAL` / `FAST`), and the Living Social Journal (`client.journal`, `J`), alongside `client.expression` (relocated `anim-core` gestures), `client.attention` (overhead speech and attention bubbles), `client.camera` (Cinematic & Shoulder Surfing framing), `client.kingdoms` (Kingdom Affairs overlay), `client.heartstead`, and `client.townstead` (Townstead `0.7.6`–`0.8.2` coordination).

The relationship stores live in versioned world save data and **never override MCA hearts**: MCA's hearts remain the only authoritative, visible relationship number, and every heart change still flows through MCA's own dialogue actions. See [docs/PACK_AUTHORS.md](docs/PACK_AUTHORS.md) / [DATAPACK.md](DATAPACK.md) for the datapack vocabulary, [docs/CONFIGURATION.md](docs/CONFIGURATION.md) / [CONFIG.md](CONFIG.md) for configuration, and [docs/PUBLIC_API.md](docs/PUBLIC_API.md) for the standalone `api.v1` extension jar.

## Status

Actively maintained (**`2.1.3`** published on CurseForge for **Forge `1.20.1`** and **NeoForge `1.21.1`**). Pure logic (gossip log, diffing, templates, content lint, social stores, API isolation) and real-JAR reflection binding probes are unit-tested; note that on Forge `1.20.1`, MCA Reborn does not load under a ForgeGradle dev runtime (its bundled mixins only resolve against SRG names), so Forge MCA integration is verified in a production-style instance (while NeoForge `1.21.1` runs official Mojang names natively in dev `runClient`/`runServer`). See [CHANGELOG.md](CHANGELOG.md) for release history.

## What is verified

CI runs the unit/lint suites and the real-jar binding probes (`McaBindingProbeTest` and friends)
against the MCA versions in `gradle.properties`/`mca_probe_versions`. It does not run the game.
In-game production checks — a real client and dedicated server on the supported loaders — are tracked alongside release notes in [CHANGELOG.md](CHANGELOG.md); a
passing CI run is not a claim that any of those checks were performed. Optional radius-local chat
(`chatModeLocalChat`, off by default) is experimental for the same reason: its production check
(finding F05) has not yet been exercised in a running game.

## License

GPL-3.0-only, matching MCA Reborn, whose internals this mod links against.

The jar embeds anim-core 0.4.0 (MIT), relocated; see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

