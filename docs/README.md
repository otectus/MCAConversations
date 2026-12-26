# MCA: Conversations documentation

**MCA: Conversations** (`mcaconversations`) is an add-on for **Minecraft Comes Alive: Reborn** on **Forge `1.20.1`** and **NeoForge `1.21.1`** (latest release **`2.1.3`**, network protocol **`13`**) that replaces one-line dialogue clicks with branching topics, multi-turn social dialogue DAGs, deterministic typed-chat conversations, multidimensional lived relationships, persistent villager identities and memories, shared activities, invitations, distant correspondence, village gossip, native gestures, and overhead speech and attention bubbles.

## For players

Read these roughly in order the first time; each guide stands on its own afterward.

| Page | What it covers |
|---|---|
| [Getting started](GETTING_STARTED.md) | Supported Minecraft versions and loaders (`2.1.3` on Forge `1.20.1` & NeoForge `1.21.1`, Protocol `13`), dependencies, Social Journal (`J`) & card controls, and your first 10 minutes |
| [Branching dialogue and topics](BRANCHING_DIALOGUE.md) | The Conversations hub, all `87` catalog topics (including Kingdoms governance, Heartstead, MobCompat, and supernatural topics), `57` `social_dialogues` themes across `13` packs, `12` phases, `7` attitudes, initiative, and `CINEMATIC` cards |
| [Chat mode and living villages](CHAT_MODE.md) | Talking to villagers in normal chat (`en_us`, `pt_br`, `pt_pt`), addressing rules, approach greetings, movement holds, `GroupConversationManager`, spoken-line bubbles, and speech TTS |
| [Relationships, reputation, and crime](RELATIONSHIPS_AND_REPUTATION.md) | Social bands, 6-axis dispositions, 10-axis `RelationshipRecord`, `17` roles, `7` courtship stages, 14-state half-life emotions, conflict recovery, ambitions, sparse NPC graph, Reputation, and Crime |
| [Living histories, gestures, and bubbles](LIVING_HISTORIES.md) | `73` identity tokens across `9` families (with hobbies), 15-axis personality vectors, 3-tier provenance-strict memory, episodes, promised supply fulfillment, gestures, and attention bubbles |
| [Journal, invitations & activities](INVITATIONS_AND_ACTIVITIES.md) | The Living Social Journal (`J`) with search/filters/sorting and 6-audience standing, `14` non-punitive invitation kinds, `12` built-in activity adapters plus chess/dice, distant letters, and the epistemic `InformationLedger` |
| [FAQ and troubleshooting](FAQ.md) | Common questions (`CINEMATIC` framing, `J` keybind conflict, Social Journal privacy, Quiet Nights, non-punitive invites), loader/Protocol `13` notes, and bug-report checklist |

## For server owners, pack makers, and mod developers

| Page | What it covers |
|---|---|
| [Commands](COMMANDS.md) | Every `/conversations` player, client-diagnostic, operator, compatibility, and `/conversations social20` command with permissions and arguments |
| [Configuration](CONFIGURATION.md) | Common, server (`[social20]`), and client (`[camera]`, `[emotions]`, `[kingdoms]`, `[accessibility]`, `[journal]`) TOML files, `defaultconfigs/`, sync rules, and all defaults/ranges |
| [Compatibility and integrations](COMPATIBILITY.md) | MCA Reborn versions, Protocol `13` sync, world migration, and integrations with **MCA: Kingdoms `0.6.0+` / `0.6.2+` conversational governance**, Heartstead (`pueblovivo`), Townstead (`0.7.6`–`0.8.3`), Quests, Reputation, Capitals, Crime, Mob Compatibility (`0.4.3`), Vampirism/Werewolves, Romantic & Social Expansion, Runic, Immersive Crafting, Effective Instruments, Emotecraft, and Serene Seasons |
| [Townstead integration](TOWNSTEAD.md) | Townstead `0.7.x` and `0.8.x` (`api.v1`) interaction policy, Persona/story/costume ownership, scoped route grants, name masking, and promise suspension |
| [MobCompat 0.4.3 coverage matrix](MOBCOMPAT-0.4.3-COVERAGE.md) | Complete MCA: Mob Compatibility `0.4.3` species, Fantasy Knights & Factions / Millager sub-role, non-NPC exclusion, and portrait coverage matrix |
| [Heartstead integration reference](HEARTSTEAD_INTEGRATION.md) | Real-JAR compatibility audit (`1.27.2`/`1.27.0`), simulation ownership, UI/bubble/camera/animation coordination, `[heartstead]` config keys, datapack hooks, diagnostics, and manual test scenarios |
| [Romantic Expansion integration](ROMANTIC_EXPANSION_INTEGRATION.md) | Reflection-only `mcaromanticexpansion` (`1.0.6` Forge / `1.1.5` NeoForge) confidant disclosures, private item guards, camera yielding, and `[romantic_expansion]` reference |
| [Social Expansion integration](SOCIAL_EXPANSION_INTEGRATION.md) | Reflection-only `mcasocial` (`1.0.1`) remote exchange continuity, strained repair delegation, contact purge isolation, and `[social_expansion]` reference |
| [Pack authors](PACK_AUTHORS.md) | All `16` owned datapack sections, `social_dialogues` authoring, Draft-2020-12 JSON schemas, `v2` conditions, sample packs `01`–`15`, and resource-pack emotion profiles |
| [Public API & events](PUBLIC_API.md) | Standalone `apiJar` artifact, `McaConversationsApi`, `26` `SocialExtensionRegistry` SPIs, and the bounded `SocialEventBus` / `SocialEventPostedEvent` |
| [Save migration (2.0.0)](SAVE_MIGRATION.md) | Non-destructive `1.8.x` → `2.x` store upgrades, `ForgeCaps` → NeoForge player migration, optional mod removal, deceased memorials, and recovery commands |
| [Architecture (2.0.0)](ARCHITECTURE.md) | Modular social package topology, 12-phase conversation lifecycle, `23` context sources, bounded event bus safety caps, and server tick cadences |
