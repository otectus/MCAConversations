# Getting started

**MCA: Conversations** deepens **Minecraft Comes Alive: Reborn** without changing how you play Minecraft or adding any AI/LLM connections. Every line, memory, and check runs deterministically inside the game:

- **Your reply is what matters.** Asking a villager how their day went opens a short branching exchange instead of paying hearts for a click. Hearts and hidden trust move based on how you respond.
- **Type or click.** You can talk through the conversation menu or just type in normal chat (`Hey Coralia! How's your day going?`). Both frontends use the exact same dialogue engine.
- **Villagers remember and grow.** Friendships require real exchanges over separate days, villagers carry ongoing situations and promises across visits, news travels through the village, and villagers gesture or show subtle overhead bubbles when they have something new to tell you.

This mod registers **no new blocks, items, or entities** — you can add it to an existing MCA world without generating new chunks.

---

## Requirements and supported platforms

Install **MCA: Conversations** on **both the client and the server** in multiplayer. Different Minecraft versions and mod loaders are maintained as separate jars with different protocol versions and feature levels:

| Minecraft | Loader | Latest Mod Version | Network Protocol | Required Dependencies | Optional Integrations Supported |
|---|---|---|---|---|---|
| **1.20.1** | **Forge** (`47.x+`, built `47.4.10`, Java 17) | `2.0.4` | `10` | **MCA Reborn** `[7.6,8)` (Architectury API needed only if running MCA `7.6.x`) | MCA: Quests (`2.0.3` / `[0.8,)`), MCA: Reputation (`0.7.2` / `[0.2,)`), MCA: Capitals `[1.3,)`, MCA: Kingdoms `[0.1,)` / `ultima_kingdoms`, MCA: Crime (`1.0.1` / `[0.7,)`), MCA: Mob Compatibility (`0.3.4+` / `0.4.3`), MCA: Activities, **Heartstead** (`pueblovivo` `1.27.2` / `1.27.0`), Townstead `[0.7.5,0.9)`, Vampirism & Werewolves, MCA: Romantic Expansion & Social Expansion, Runic Skills/Classes/Races/Gods & RPG Lore, Immersive Crafting series (`smithing`, `tanning`, `jewelry`, `enchanting`, `brewing`, `wool`), Effective Instruments, Serene Seasons, Emotecraft |
| **1.21.1** | **NeoForge** (`21.1.234+`, built `21.1.268`, Java 21) | `2.0.4` | `10` | **MCA Reborn** `[7.7.13,8)` (verified up to `7.8.2+1.21.1`; no Architectury required) | Same optional integrations as Forge `1.20.1` (including **Heartstead** `1.27.2` / `1.27.0`, Townstead `0.7.6`/`0.8.1`/`0.8.2`, MCA: Quests `2.0.3`, MCA: Reputation `0.7.2`, MCA: Crime `1.0.1`, MCA: Mob Compatibility `0.4.3`, MCA: Activities, Vampirism & Werewolves, Romantic & Social Expansion, Ambient Needs Strip, 3-tab Villager Info Drawer, and shader-safe speech bubbles) |
| **26.2** *(in-repo Fabric port)* | **Fabric** (`0.19.5+`, Java 25) | `1.6.4` | `3` | **Fabric API** (`0.160.0+26.2`), **MCA Reborn** `>=8.1.11`, **Forge Config API Port** `>=26.2.1` | MCA: Quests, MCA: Reputation, Serene Seasons (+ GlitchCore); Townstead/Capitals bridges are present but inert until those mods release for Fabric 26.2. Feature parity is at the `1.6.3` level (no `1.7.x` UI overlays, `1.8.0` social bands/Townstead/Crime, `1.8.3` gestures/bubbles, or `2.0.0` Living Social World yet) |
| **1.20.1** | **Fabric** (`0.16.14+`, Java 17) | `1.2.1` | `1` | **Fabric API** `>=0.92.0`, **MCA Reborn** `>=7.6.0 <8.0.0` (tested on `7.6.20` + Architectury API), **Forge Config API Port** `>=8.0.3` | MCA: Quests `>=0.8.0`, MCA: Reputation `>=0.2.0`, Serene Seasons. Feature parity is at the `1.2.1` level (branching dialogue, dispositions/checks, chat mode, gossip, moods, professions, weather/seasons/holidays; no Living Histories, server config split, gestures, bubbles, or `2.0.0` systems) |

> [!WARNING]
> **Avoid MCA Reborn `7.7.0-beta.1` on Forge 1.20.1.** That upstream build ships a truncated refmap and crashes in production whether MCA: Conversations is installed or not. Use **MCA `7.7.0-beta.2+`** or **`7.6.20`–`7.6.26`**.
>
> On **Fabric 1.20.1**, use **MCA `7.6.20`** (with Architectury API) rather than `7.7.0-beta.2`, whose `ClassTweaker v1` access widener requires a newer Fabric Loader/Loom and Java toolchain than 1.20.1's Java 17 target.

See [Compatibility and integrations](COMPATIBILITY.md) for full details on client/server sync, protocol checks, and Fabric 26.2 save migration.

---

## Controls and shortcuts

Since `2.0.0` (Forge `1.20.1` and NeoForge `1.21.1`), MCA: Conversations registers **7** keybinds in Minecraft's Controls menu (under category **MCA: Conversations**, `key.categories.mcaconversations`):

- **`J`** (`key.mcaconversations.open_journal`): Opens the **Social Journal** (known villagers, disclosed notes, invitations, correspondence, public standing, and return summary). Rebindable in Options → Controls → Key Binds, or via `/conversations journal`.
- **`CinematicDialogueKeybinds` (`6` GUI bindings)**: **Select** (`E`, `key.mcaconversations.cinematic_select`), **Back / Category** (`Q`, `key.mcaconversations.cinematic_back`), **Navigate Up** (`Up`, `key.mcaconversations.cinematic_nav_up`), **Navigate Down** (`Down`, `key.mcaconversations.cinematic_nav_down`), **Previous Category** (`Left`, `key.mcaconversations.cinematic_cat_prev`), and **Next Category** (`Right`, `key.mcaconversations.cinematic_cat_next`).

> [!NOTE]
> **Default `J` keybind conflict with MCA: Quests:** Both MCA: Conversations (`2.0.0+`) and MCA: Quests bind **`J`** by default (Social Journal vs. HUD pin toggle). If you install both mods together, rebind one of them in Options → Controls → Key Binds (or use `/conversations journal`).

All other shortcuts operate directly inside the conversation card, the Social Journal, or the vanilla chat box:

| Where | Input | Action |
|---|---|---|
| **In-game** *(2.0.0+)* | `J` *(rebindable)* | Open the **Social Journal** (`key.mcaconversations.open_journal`) |
| **Social Journal** *(2.0.0+)* | `1`–`5`, `Left` / `Right` | Switch between People, Invitations, Letters, Standing, and Summary tabs, or cycle entries |
| **Dialogue card (`CINEMATIC`)** *(2.0.0+)* | `E` / `Q`, `Up` / `Down`, `Left` / `Right` | Rebindable `CinematicDialogueKeybinds`: select option, go back, navigate options, and switch categories |
| **Dialogue card** (`CINEMATIC` / `RESPONSIVE` / `MINIMAL`) | `1`–`9` (top row or Numpad) | Select the visible response numbered `1`–`9` (when `numericResponseShortcuts` is on) |
| **Dialogue card** | `Up` / `Down` | Move focus up/down, or scroll when reading the question or an expanded clipped response |
| **Dialogue card** | `Enter` or `Space` | Confirm the focused response |
| **Dialogue card** | `Page Up` / `Page Down`, Mouse Wheel | Turn pages on menus with more than 9 options (or scroll inside reading mode) |
| **Dialogue card** | `Home` / `End` | Jump to the first or last item/line in the active region |
| **Dialogue card** | `Tab` / `Shift+Tab` | Cycle keyboard focus between Question, Responses, and Page controls |
| **Dialogue card** | `R` | Expand or collapse a clipped long response so you can scroll and read it in full |
| **Dialogue card** | `H` | Open/close the **Recent Lines** history drawer (shows lines delivered and responses sent this session) |
| **Dialogue card** | `P` | Open/close the **Presentation** settings drawer (style, motion, line reveal, UI volume, hints, gestures, bubbles) |
| **Dialogue card** | `Esc` | Leave reading mode, close an open drawer (`H`/`P`), or close the conversation screen |
| **Vanilla Chat Box** | `1`–`9` (with an **empty** chat input) | Select a numbered choice offered in Chat Mode without broadcasting the digit (when `chatNumericShortcuts` is on) |
| **Townstead RPG Screen** (`0.8.0+`) | `1`–`9` (top row or Numpad) | Select numbered choices on Townstead's own dialogue screen (respects `numericResponseShortcuts`) |

---

## Your first 10 minutes

![Atmospheric cinematic camera framing an MCA villager beside top dialogue tabs and mood stats](/screenshots/docs/mca-conversations/cinematic-dialogue-hub.webp "Cinematic conversation view pairing live NPC framing with grouped Social 2.0 tabs.")

1. **Meet a villager properly.** Right-click any MCA villager and click **Let's have a proper chat** (in default `ADDITIVE` mode, MCA's original **Chat** button remains right next to it; set `hubEntryMode = "REPLACE"` in [Configuration](CONFIGURATION.md) if you want **Chat** to open the Conversations hub directly).
2. **Browse the categories.** Pick a category such as **Just wanted to chat.** or **About your work**. Note that a villager you have never met does not yet know your name, and personal or intimate topics stay guarded until you build hearts, familiarity, and separate days of conversation.
3. **Choose what to say back.** After the villager answers, pick how you respond — offer sympathy, ask a question, joke, or step back (`Something else.` / leave options are always available). Your reply is what shapes hearts and hidden trust, respect, and warmth.
4. **Watch for gestures and overhead bubbles** *(1.8.3+ Forge/NeoForge)*. Villagers nod, wave, shrug, or lay a hand on their chest when their reply lands, and a small icon bubble appears above villagers who have a continuation, due promise, village news, or urgent need for you. Click **Got something on your mind?** at the top of the hub to jump straight into it.
5. **Try talking in normal chat.** Walk near a villager and type a message in the vanilla chat box — for example, `Hey <VillagerName>! How's your day going?` or look at them and ask `What do you do for work?`. When they put a decision to you, numbered options appear in chat; either reply in your own words or press `T` then a number `1`–`9`.
6. **Tune presentation in place.** Since `2.0.0`, new installations default to **`CINEMATIC`** style (`ConversationCameraController` + `CameraCinematicMixin`, using collision-safe `ClipContext.Block.VISUAL` ray clipping and yielding automatically to Townstead RPG screens and `MotionMode.OFF`). Press `P` inside any dialogue card to switch anytime between **`CINEMATIC`**, **`RESPONSIVE`** (`Current` with portrait), **`MINIMAL`** (flat panel), or **`MCA_ORIGINAL`**, adjust **Motion** (`Reduced`, `Full`, `Off`), or toggle overhead bubbles and gestures.
7. **Open your Social Journal (`J`) and return on later days.** Press **`J`** (or run `/conversations journal`) to review what villagers have actually shared with you, manage invitations (Accept, Postpone `+2` days, or Decline with zero penalty), and read distant correspondence. Friendship bands (`Acquaintance`, `Friend`, `Confidant`) count separate in-game days of real conversation alongside hearts and familiarity, and ongoing situations, shared activities, or promises develop when you return. See [Journal, Invitations & Activities](INVITATIONS_AND_ACTIVITIES.md).
