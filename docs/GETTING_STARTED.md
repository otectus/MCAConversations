# Getting started

**MCA: Conversations** deepens **Minecraft Comes Alive: Reborn** without changing how you play Minecraft or adding any AI/LLM connections. Every line, memory, and check runs deterministically inside the game:

- **Your reply is what matters.** Asking a villager how their day went opens a short branching exchange instead of paying hearts for a click. Hearts and hidden trust move based on how you respond.
- **Type or click.** You can talk through the conversation menu or just type in normal chat (`Hey Coralia! How's your day going?`). Both frontends use the exact same dialogue engine.
- **Villagers remember and grow.** Friendships require real exchanges over separate days, villagers carry ongoing situations and promises across visits, news travels through the village, and villagers gesture or show subtle overhead bubbles when they have something new to tell you.

This mod registers **no new blocks, items, or entities** — you can add it to an existing MCA world without generating new chunks.

---

## Requirements and supported platforms

Install **MCA: Conversations** on **both the client and the server** in multiplayer. Forge `1.20.1` and NeoForge `1.21.1` ship as separate loader-specific jars with full gameplay and protocol parity:

| Minecraft | Loader & Java | Latest Release | Network Protocol | Required Dependencies | Optional Integrations Supported |
|---|---|---|---|---|---|
| **1.20.1** | **Forge** `47.x+` (built `47.4.10`, verified on `47.4.23`, **Java 17**), `mcaconversations-2.1.4.jar` | `2.1.4` | `13` | **MCA Reborn** `[7.6,8)` (built on `7.7.7+1.20.1`, verified `7.6.20`–`7.7.7`; Architectury API needed only if running MCA `7.6.x`) | MCA: Quests (`2.0.6` / `[0.8,)`), MCA: Reputation (`0.7.3` / `[0.2,)`), MCA Capitals `[1.3,)`, MCA: Kingdoms `[0.1,)` / `0.6.2+`, MCA: Crime (`1.0.6` / `[0.7,)`), MCA: Mob Compatibility (`0.3.4+` / `0.4.3+`), **Heartstead** (`pueblovivo` `1.27.2` / `1.27.0`), Townstead `[0.7.5,0.9)` (`0.7.6`–`0.8.3`), Vampirism & Werewolves, MCA: Romantic Expansion & MCA Social Expansion, Shoulder Surfing Reloaded, Runic Skills/Classes/Races/Gods & RPG Lore, Immersive Crafting series (`smithing`, `tanning`, `jewelry`, `enchanting`, `brewing`, `wool`), Effective Instruments, Serene Seasons, Emotecraft |
| **1.21.1** | **NeoForge** `21.1.234+` (built `21.1.268`, **Java 21**), `mcaconversations-neoforge-2.1.4+1.21.1.jar` | `2.1.4` | `13` | **MCA Reborn** `[7.7.13,8)` (built on `7.8.6+1.21.1`, verified `7.7.13`–`7.8.6+1.21.1`; no Architectury required) | Full parity with Forge `1.20.1`: **MCA: Kingdoms `0.6.2+`** conversational governance, [Heartstead version constraints](HEARTSTEAD_INTEGRATION.md), Townstead `0.7.6`–`0.8.3`, MCA: Quests `2.0.6`, MCA: Reputation `0.7.3`, MCA Capitals `1.3.5+`, MCA: Crime `1.0.6`, MCA: Mob Compatibility `0.4.3+`, Vampirism & Werewolves, MCA: Romantic Expansion (`1.1.5`) & MCA Social Expansion (`1.0.1`), Shoulder Surfing Reloaded, Runic & Immersive Crafting bridges, Ambient Needs Strip, 3-tab Villager Info Drawer, and shader-safe speech bubbles |

> [!WARNING]
> **Avoid MCA Reborn `7.7.0-beta.1` on Forge 1.20.1.** That upstream build ships a truncated refmap and crashes in production whether MCA: Conversations is installed or not. Use **MCA `7.7.0-beta.2+`** (up to `7.7.7+1.20.1`) or **`7.6.20`–`7.6.26`**.
>
> **If you also install Townstead:** each Townstead release names the exact MCA Reborn builds it accepts. The latest, `0.8.3`, takes MCA `7.7.5`–`7.7.7+1.20.1` on Forge `1.20.1` and `7.8.3`–`7.8.6+1.21.1` on NeoForge `1.21.1`. Townstead `0.8.2` takes only **MCA `7.7.5+1.20.1`** on Forge `1.20.1` or **MCA `7.8.3+1.21.1` / `7.8.4+1.21.1`** on NeoForge `1.21.1`; with a newer MCA, update Townstead to `0.8.3`.

See [Compatibility and integrations](COMPATIBILITY.md) for full details on client/server sync, version pairings, and save migration from Forge `1.20.1` to NeoForge `1.21.1`.

---

## Controls and shortcuts

MCA: Conversations registers **`7`** keybinds in Minecraft's Controls menu (under category **MCA: Conversations**, `key.categories.mcaconversations`):

- **`J`** (`key.mcaconversations.open_journal`): Opens the **Social Journal** (known villagers with live search/filters/sorting, invitations, correspondence, six-audience standing, and return summaries). Rebindable in Options → Controls → Key Binds, or via `/conversations journal` (and `/conversations journal open <0..4>`).
- **`CinematicDialogueKeybinds` (`6` GUI bindings)**: **Select** (`E`, `key.mcaconversations.cinematic_select`), **Back / Category** (`Q`, `key.mcaconversations.cinematic_back`), **Navigate Up** (`Up`, `key.mcaconversations.cinematic_nav_up`), **Navigate Down** (`Down`, `key.mcaconversations.cinematic_nav_down`), **Previous Category** (`Left`, `key.mcaconversations.cinematic_cat_prev`), and **Next Category** (`Right`, `key.mcaconversations.cinematic_cat_next`).

> [!NOTE]
> **Default `J` keybind conflict with MCA: Quests:** Both MCA: Conversations (`2.0.0+`) and MCA: Quests bind **`J`** by default (Social Journal vs. HUD pin toggle). If you install both mods together, rebind one of them in Options → Controls → Key Binds (or use `/conversations journal`).

All other shortcuts operate directly inside the conversation card, the Social Journal, or the vanilla chat box:

| Where | Input | Action |
|---|---|---|
| **In-game** *(2.0.0+)* | `J` *(rebindable)* | Open the **Social Journal** (`key.mcaconversations.open_journal`) |
| **Social Journal** *(2.0.0+)* | `1`–`5`, `Left` / `Right` | Switch between People, Invitations, Letters, Standing, and Summary tabs, or cycle pages/entries |
| **Dialogue card (`CINEMATIC`)** *(2.0.0+)* | `E` / `Q`, `Up` / `Down`, `Left` / `Right` | Rebindable `CinematicDialogueKeybinds`: select option, go back, navigate options, and switch categories |
| **Dialogue card** (`CINEMATIC` / `RESPONSIVE` / `MINIMAL`) | `1`–`9` (top row or Numpad) | Select the visible response numbered `1`–`9` (when `numericResponseShortcuts` is on) |
| **Dialogue card** | `Up` / `Down` | Move focus up/down, or scroll when reading the question or an expanded clipped response |
| **Dialogue card** | `Enter` or `Space` | Confirm the focused response |
| **Dialogue card** | `Page Up` / `Page Down`, Mouse Wheel | Turn pages on menus with more than 9 options (or scroll inside reading mode) |
| **Dialogue card** | `Home` / `End` | Jump to the first or last item/line in the active region |
| **Dialogue card** | `Tab` / `Shift+Tab` | Cycle keyboard focus between Question, Responses, and Page controls |
| **Dialogue card** | `R` | Expand or collapse a clipped long response so you can scroll and read it in full |
| **Dialogue card** | `H` | Open/close the **Recent Lines** history drawer (shows lines delivered and responses sent this session) |
| **Dialogue card** | `P` | Open/close the **Presentation** settings drawer (style, dialogue menu host, motion, line reveal, emotions, UI volume, hints, gestures, bubbles) |
| **Dialogue card** | `Esc` | Leave reading mode, close an open drawer (`H`/`P`), or close the conversation screen |
| **Vanilla Chat Box** | `1`–`9` (with an **empty** chat input) | Select a numbered choice offered in Chat Mode without broadcasting the digit (when `chatNumericShortcuts` is on) |
| **Townstead RPG Screen** (`0.8.0+`) | `1`–`9` (top row or Numpad) | Select numbered choices on Townstead's own dialogue screen when `Townstead RPG` is active (respects `numericResponseShortcuts`) |

---

## Your first 10 minutes

![Atmospheric cinematic camera framing an MCA villager beside top dialogue tabs and mood stats](/screenshots/docs/mca-conversations/cinematic-dialogue-hub.webp "Cinematic conversation view pairing live NPC framing with grouped Social 2.0 tabs.")

1. **Meet a villager properly.** Right-click any MCA villager and click **Let's have a proper chat** (in default `ADDITIVE` mode, MCA's original **Chat** button remains right next to it; set `hubEntryMode = "REPLACE"` in [Configuration](CONFIGURATION.md) if you want **Chat** to open the Conversations hub directly).
2. **Browse the categories.** Pick a category such as **Just wanted to chat.** or **About your work**. Note that a villager you have never met does not yet know your name, and personal or intimate topics stay guarded until you build hearts, familiarity, and separate days of conversation.
3. **Choose what to say back.** After the villager answers, pick how you respond — offer sympathy, ask a question, joke, or step back (`Something else.` / leave options are always available). Your reply is what shapes hearts and hidden trust, respect, and warmth.
4. **Watch for gestures and overhead bubbles.** Villagers nod, wave, shrug, or lay a hand on their chest when their reply lands, spoken villager lines appear in overhead speech bubbles by default (`spokenLineBubbles = true`), and a small icon bubble appears above villagers who have a continuation, due promise, village news, governance alert, or urgent need for you. Click **Got something on your mind?** at the top of the hub to jump straight into it.
5. **Try talking in normal chat.** Walk near a villager and type a message in the vanilla chat box — for example, `Hey <VillagerName>! How's your day going?` or look at them and ask `What do you do for work?` (English, Brazilian Portuguese, and European Portuguese are all recognized). When they put a decision to you, numbered options appear in chat; either reply in your own words or press `T` then a number `1`–`9`.
6. **Tune presentation in place.** New installations default to **`CINEMATIC`** style (`ConversationCameraController` + `CameraCinematicMixin`, using collision-safe `ClipContext.Block.VISUAL` ray clipping and yielding automatically to Townstead RPG screens, Shoulder Surfing Reloaded, and `MotionMode.OFF`). Press **`P`** inside any dialogue card (or run `/conversations client settings`) to switch anytime between **`CINEMATIC`**, **`RESPONSIVE`** (`Current` with portrait), **`MINIMAL`** (flat panel), or **`MCA_ORIGINAL`**, choose between **MCA: Conversations** and **Townstead RPG** dialogue menus, adjust **Motion** (`Reduced`, `Full`, `Off`) and emotional text effects, or toggle overhead bubbles and gestures.
7. **Open your Social Journal (`J`) and return on later days.** Press **`J`** (or run `/conversations journal`) to search and filter villagers you have met, review only the personal details they chose to share with you, manage invitations (Accept, Postpone `+2` days, Cancel, or Decline with zero penalty on casual outings), read distant correspondence, check your six-audience public standing, or toggle **Quiet Nights**. See [Journal, Invitations & Activities](INVITATIONS_AND_ACTIVITIES.md).
