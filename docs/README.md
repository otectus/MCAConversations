# MCA: Conversations documentation

**MCA: Conversations** (`mcaconversations`) is an add-on for **Minecraft Comes Alive: Reborn** that replaces one-line dialogue clicks with branching topics, multi-turn social dialogue DAGs, deterministic typed-chat conversations, multidimensional lived relationships, persistent villager identities and memories, shared activities, invitations, distant correspondence, village gossip, native gestures, and overhead attention bubbles.

## For players

Read these roughly in order the first time; each guide stands on its own afterward.

| Page | What it covers |
|---|---|
| [Getting started](GETTING_STARTED.md) | Supported Minecraft versions and loaders (`2.1.0` on Forge `1.20.1` & NeoForge `1.21.1`), dependencies, Journal (`J`) & card controls, and your first 10 minutes |
| [Branching dialogue and topics](BRANCHING_DIALOGUE.md) | The Conversations hub, 87 catalog topics (including 7 `kingdom_audience` topics), 51 `social_dialogues` themes across 11 packs, 12 phases, 7 attitudes, initiative, and `CINEMATIC` cards |
| [Chat mode and living villages](CHAT_MODE.md) | Talking to villagers in normal chat, addressing rules, approach greetings, movement holds, `GroupConversationManager`, and speech TTS |
| [Relationships, reputation, and crime](RELATIONSHIPS_AND_REPUTATION.md) | Social bands, 6-axis dispositions, 10-axis `RelationshipRecord`, 17 roles, 14-state half-life emotions, conflict recovery, ambitions, sparse NPC graph, Reputation, and Crime |
| [Living histories, gestures, and bubbles](LIVING_HISTORIES.md) | 73 identity tokens across 9 families (with hobbies), 15-axis personality vectors, 3-tier provenance-strict memory, episodes, promises, gestures, and attention bubbles |
| [Journal, invitations & activities](INVITATIONS_AND_ACTIVITIES.md) | The restrained Social Journal (`J`), 14 non-punitive invitation kinds, 12 shared activities plus chess/dice, distant letters, and the epistemic `InformationLedger` |
| [FAQ and troubleshooting](FAQ.md) | Common questions (`CINEMATIC` framing, `J` keybind conflict, Social Journal privacy, non-punitive invites), loader/protocol notes, and bug-report checklist |

## For server owners, pack makers, and mod developers

| Page | What it covers |
|---|---|
| [Commands](COMMANDS.md) | Every `/conversations` player, client-diagnostic, operator, and `/conversations social20` command with permissions and arguments |
| [Configuration](CONFIGURATION.md) | Common, server (`[social20]`), and client (`[camera]`, `[accessibility]`, `[journal]`) TOML files, `defaultconfigs/`, sync rules, and all defaults/ranges |
| [Compatibility and integrations](COMPATIBILITY.md) | MCA Reborn versions, Protocol `11` sync, world migration, and integrations with **MCA: Kingdoms `0.6.0+` conversational governance**, Heartstead (`pueblovivo`), Townstead, Quests, Reputation, Capitals, Crime, Mob Compatibility (`0.4.3`), Vampirism/Werewolves, Romantic & Social Expansion, Runic, Immersive Crafting, Effective Instruments, Emotecraft, and Serene Seasons |
| [MobCompat 0.4.3 coverage matrix](MOBCOMPAT-0.4.3-COVERAGE.md) | Complete MCA: Mob Compatibility `0.4.3` species, Fantasy Knights & Factions / Millager sub-role, non-NPC exclusion, and portrait coverage matrix |
| [Heartstead integration reference](HEARTSTEAD_INTEGRATION.md) | Real-JAR compatibility audit (`1.27.2`/`1.27.0`), simulation ownership, UI/bubble/camera/animation coordination, `[heartstead]` config keys, datapack hooks, diagnostics, and manual test scenarios |
| [Pack authors](PACK_AUTHORS.md) | All 16 datapack sections, `social_dialogues` authoring, 6 Draft-2020-12 JSON schemas, `v2` conditions, sample packs `01`–`15`, and resource-pack layouts |
| [Public API & events](PUBLIC_API.md) | Standalone `apiJar` artifact, `McaConversationsApi`, 26 `SocialExtensionRegistry` SPIs, and the bounded `SocialEventBus` / `SocialEventPostedEvent` |
| [Save migration (2.0.0)](SAVE_MIGRATION.md) | Non-destructive `1.8.x` → `2.0.0` store upgrades, `ForgeCaps` → NeoForge player migration, optional mod removal, deceased memorials, and recovery commands |
| [Architecture (2.0.0)](ARCHITECTURE.md) | Modular social package topology, 12-phase conversation lifecycle, 20 context sources, bounded event bus safety caps, and server tick cadences |
