# Performance & Scalability Report — MCA: Conversations 2.0.0

## Architectural Budgets (`SocialBudgets`)

To guarantee server responsiveness in large Runecraft RPG modpacks with hundreds of villagers across multiple settlements:
- **Zero Per-Tick Global Entity Scans**: Contextual dialogue, personality vectors, and emotional decay evaluate lazily on interaction (`EmotionEngine`) or on staggered `MaintenanceSchedule` sweeps.
- **Off-Screen Chunk Safety**:Correspondence for distant NPCs (`CorrespondenceManager`) and sparse bond updates (`NpcSocialPulse`) read persistent `SavedData` without loading chunks or spawning entities.
- **Strict Collection Caps**:
  - `SocialEventBus`: `512` queue cap, `1024`-entry dedupe ring, `32` events drained per tick, max nesting depth `4`, max cross-mod hops `12`.
  - `SocialNetworkSavedData`: `12` soft / `24` hard edge cap per NPC (sparse undirected adjacency).
  - `SocialMemorySavedData`: `16` short-term / `24` recurring per pair, `64` long-term per NPC.
  - `CorrespondenceManager`: `2` letters per player per in-game day.
  - `InformationLedger`: `8` propagations per sweep, private & settlement boundaries enforced.
  - `GroupConversationManager`: max `4` NPCs / `4` players per group.

## Measured Automated Benchmark (`SocialPerformanceBenchmarkTest`)

Executed via `/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh /home/otectus/Projects/MCAConversations test --tests "dev.otectus.mcaconversations.social.*" --info` after Milestone VI implementation:

| Workload | Measured Result | Average / Unit |
|---|---|---|
| **500 Villager `SocialDialogueCatalog.selectBest` Evaluations** | `4.330 ms` total | `0.0087 ms` (`~8.7 µs`) per villager |
| **512-Event `SocialEventBus` Publish + Budgeted Drain** | `1.492 ms` total | `~2.9 µs` per event |
| **500 Villager / 3,000-Edge Full NBT Save (`Network` + `Relationships` + `Memories`)** | `9.999 ms` total | `~20 µs` per villager |
| Uncompressed In-Memory NBT Size (`500` NPCs, `3,000` edges, `500` pair rels, `500` memories) | `4,795,612 B` total (`net=3,066,159 B`, `rel=843,167 B`, `mem=886,286 B`) | Compressed seamlessly on disk by Forge `SavedData` |

*120-Day Multi-Settlement Regression (`LivingSocialWorldSimulationTest`)*: Simulated `200` villagers across `4` settlements over `120` Minecraft days deterministically; verified every NPC remained `<= 24` edges, daily letter caps stayed `<= 2`, and zero settlement-0 crime/local reports leaked into other settlements.
