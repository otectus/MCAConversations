# Architecture (`2.0.0`)

*(Applies to **Forge `1.20.1` (`2.0.0+`)** and **NeoForge `1.21.1` (`2.0.0+`)**.)*

**MCA: Conversations `2.0.0`** builds a modular, budgeted social simulation cleanly on top of the `1.8.x` conversation, identity, disposition, and Living Histories engine without altering MCA Reborn's authoritative simulation or requiring static bytecode links to MCA or optional mods.

---

## Package topology

- **Public Extension API (`dev.otectus.mcaconversations.api.v1`)**: Standalone artifact (`apiJar`, verified leak-free by `verifyApiJar` and `ApiBoundaryIsolationTest`) containing `McaConversationsApi`, `28` immutable model records + `13` model enums (`model/*`), `5` event types (`event/*`), and `26` SPI interfaces + `SocialExtensionRegistry` (`spi/*`). See [Public API & Events](PUBLIC_API.md).
- **Social World Domain (`dev.otectus.mcaconversations.social`)**:
  - `personality`: 15-axis `PersonalityDimension` (`[-1.0, 1.0]`) and deterministic `PersonalityVector.derive(...)`.
  - `emotion`: Lazy, cause-backed `EmotionEngine` across `14` half-life decayed `EmotionalState`s synced with MCA panic/grief and `StateTracker`, persisted in `data/mcaconversations_emotions.dat`.
  - `relationship`: `10`-axis `RelationshipDimension`, `17` coexisting `RelationshipRole`s, `CourtshipStage`, anti-grind scaling (`computeGainMultiplier`), and `conversations_relationship_v2` / `conversations_role_v2` conditions persisted in `data/mcaconversations_relationships_v2.dat`, with MCA Reborn remaining authoritative over hearts, marriage, and blood ties.
  - `memory`: Provenance-strict `SocialMemoryService` (`19` `MemoryCategory`s, `SHORT_TERM` / `RECURRING` / `LONG_TERM`, deceased memorial archival) persisted in `data/mcaconversations_social_memory.dat`.
  - `conflict` & `ambition`: Cause-backed `ConflictService` (`4` severities, `evaluateApologyPure`) and `AmbitionManager` (`data/mcaconversations_ambitions.dat`, keeping aspirations separate from `WORLD_CONFIRMED_REALIZED`).
  - `network`: Bounded sparse NPC-to-NPC graph (`SocialNetworkSavedData` in `data/mcaconversations_social_network.dat`, `12` soft / `24` hard edge caps) ticked off-screen-safely via `NpcSocialPulse`.
  - `invitation`, `correspondence`, `information`, `activity`, `journal`, `clock`, `institution`, `economy`, `standing`, `progression`, `exploration`, `tradition`, `chronicle`: Unified across `data/mcaconversations_social_life.dat` (`SocialLifeSavedData`), `data/mcaconversations_social_clock.dat` (`SocialClockSavedData`), and `data/mcaconversations_site_institutions.dat` (`SiteInstitutionSavedData`), driving `SocialClockGovernor`, `SuccessionService`, `InvitationCandidateScorer` & `PlayerQuietPreferences`, 7-state `SocialActivityOrchestrator` (`14` built-in adapters), `ShareReservationCoordinator`, `SixAudienceStandingResolver`, `ReturnSummaryService`, and `SocialJournalService`.
  - `dialogue`, `flow`, `initiative`, `group`, `event`, `migration`, `budget`: Multi-turn `SocialDialogueCatalog` (Runecraft v2 conditions & absent-provider auto-hiding), `DialoguePriorityArbitrator` + `FactMentionTracker`, `ConversationTurnContext`, `InterruptedConversationCache`, `SocialInitiativeEngine`, `GroupConversationManager` (subject-scoped debate & mediation meals), `SocialEventBus`, `SocialMigrationManager`, `ClientActionIdempotencyBuffer`, and `SocialBudgets`.
  - **Zero-Static-Link Ecosystem & Heartstead Layers (`compat/ecosystem`, `compat/heartstead`, `social/heartstead`, `client/heartstead`)**: Reflection/MethodHandle facade (`IntegrationRegistry`) probing Quests, Kingdoms, Reputation, Crime, Townstead, Heartstead (`pueblovivo`, persisted watermarks in `data/mcaconversations_heartstead_bridge.dat`), Runic (`runicskills`, `runicclasses`, `runic_races`, `runic_gods`, `rpg_lore`), all `6` Immersive Crafting mods (`immersive_smithing`, `immersive_tanning`, `immersive_jewelry`, `immersive_enchanting`, `immersive_brewing`, `immersive_wool`), Effective Instruments, and `CONTRACT_ONLY` companion SPIs. Enforced by bytecode scanners (`NoMcaStaticLinkTest`, `NoTownsteadStaticLinkTest`, `NoHeartsteadStaticLinkTest`, `NoCapitalsStaticLinkTest`, `NoKingdomsStaticLinkTest`, `NoOptionalEcosystemStaticLinkTest`).
- **Presentation & Networking Isolation (`network` & `client`)**: `ConversationsNetwork` (Protocol **`10`**, including revisioned paginated `SocialJournalSyncS2CPacket` and `SocialRunecraftSyncS2CPacket`) contains zero `net.minecraft.client` imports (`PresentationIsolationTest`), dispatching S2C packets to physical client handlers via `ChoicePacketSink`, `PresentationPacketSink`, and `SocialPacketSink`.

---

## Conversation lifecycle & flow

### 1. Initiation & ownership
- **GUI Interaction**: Right-clicking an MCA villager opens `InteractScreen`; `InteractScreenChoiceMixin` claims client screen ownership while `McaBridge` registers the server-side `ConversationSession` handle (`ConversationPresence`) stamped with a unique `ServerEpoch`.
- **Chat Mode & Initiative**: Players type in normal chat (`ChatModeDispatcher`) or receive calm, non-intrusive greetings via `SocialInitiativeEngine` (`9` `InitiativeReason`s; gated by `isPlayerSafeAndAvailable` so open menus, item use, existing dialogues, and combat within `200` ticks are never interrupted).
- **Group Conversations (`GroupConversationManager`)**: Supports up to `4` NPCs and `4` players (`SocialBudgets.GROUP_MAX_NPCS` / `GROUP_MAX_PLAYERS`), separating public vs. `privateSession` rooms and driving tone-aware NPC-to-NPC turns (`tense_rival`, `warm_friend`, `collegial`, `polite_neutral`).

### 2. Multi-turn context, phases, attitudes & resumption
- **`ConversationTurnContext`**: Tracks the active `ConversationPhase` across all **12 phases** (`GREETING`, `INTRODUCTION`, `SMALL_TALK`, `EXPLORATION`, `NEGOTIATION`, `STORYTELLING`, `CONCERN`, `CONFLICT`, `INVITATION`, `ACTIVITY`, `FAREWELL`, `INTERRUPTED`), active node IDs, and discussed topic IDs so villagers never re-greet mid-conversation.
- **`PlayerAttitude` (`7` stances)**: Authored replies carry `FRIENDLY`, `RESERVED`, `HUMOROUS`, `SYMPATHETIC`, `FORMAL`, `CURIOUS`, or `CONFRONTATIONAL` stances.
- **`SocialDialogueCatalog` DAG guarantees**: At startup and `/reload`, `SocialDialogueCatalog.parseAndValidate` verifies every `entry_node` and `next` reference and runs DFS 3-color cycle detection (`cyclic_node_reference`), refusing corrupt graphs without breaking valid packs.
- **`InterruptedConversationCache`**: Briefly caches resumable `ConversationTurnContext` state for `RESUME_TTL_TICKS = 12,000` (half an in-game day; max `1,024` entries) so minor interruptions resume instead of cold-restarting.

### 3. Context snapshot evaluation (`ContextSources` — 20 sources)
Evaluated lazily on conversation start and turn refreshes (never ticked across idle villagers). Runs `20` `ConversationContextSource`s in fixed order with failure containment (a failing source marks only its own fields unavailable):
`VanillaContextSource`, `McaContextSource`, `VillageContextSource`, `HistoryContextSource`, `IdentityContextSource`, `CapitalContextSource`, `ReputationContextSource`, `CrimeContextSource`, `MobCompatContextSource`, `CivicContextSource`, `RealmContextSource`, `TownsteadContextSource`, `SocialIdentityContextSource`, `EmotionalContextSource`, `MemoryContextSource`, `RelationshipContextSource`, `InformationContextSource`, `SocialLifeContextSource`, `EcosystemContextSource`, and `HeartsteadContextSource`.

### 4. Termination, lease guard & camera restoration
- **Graceful Exit**: Pressing `Esc`, clicking Leave/Done, or choosing a terminal node runs `InteractScreenChoiceMixin#mcaconversations$releaseScreen`, clearing client choice state, sending `ConversationCloseC2S`, and calling `ConversationCameraController.release()`.
- **Presence Lease Guard (`ConversationPresenceTracker`)**: Sends `ConversationPresenceC2S` every `20` ticks **only** while `ClientChoiceMessages.isOwnedDialogueScreen(minecraft.screen)` is true, preventing pause menus or crashed clients from extending server holds past `guiLeaseTicks` (`100` ticks).
- **Cinematic Camera Isolation (`ConversationCameraController` & `CameraCinematicMixin`)**: Hooks `Camera#setup` tail when `dialogueMenuStyle = CINEMATIC` and `[camera] cinematicCameraEnabled = true`. Uses `ClipContext.Block.VISUAL` ray casting to pull inward near solid blocks, yields automatically to Townstead screens (`cinematicYieldToTownstead = true`), `MotionMode.OFF`, and player hurt frames, and resets cleanly on logout (`ClientPlayerNetworkEvent.LoggingOut`) or dimension/respawn clone (`ClientPlayerNetworkEvent.Clone`).

---

## Social event architecture (`SocialEventBus`)

`SocialEventBus` decouples social systems from external listeners (`INTERNAL_SUBSCRIBERS`, `SocialExtensionRegistry#eventListeners()`, and `SocialEventPostedEvent` on the Forge/NeoForge event bus) behind five explicit safety limits (`SocialBudgets`):

| Guard / Limit | Value | Purpose |
|---|---|---|
| `MAX_EVENT_QUEUE_CAPACITY` | `512` | Drops overflow safely and increments `eventsOverflowed` |
| `EVENT_DEDUPE_WINDOW` | `1024` | Deduplicates by `eventId` or `payload["idempotency_key"]` |
| `MAX_EVENT_DRAIN_PER_TICK` | `32` | Default drain cap per server tick (`[social20] socialEventBudgetPerTick`) |
| `MAX_EVENT_RECURSION_DEPTH` | `4` | Stops re-entrant listener cascades |
| `MAX_CROSS_MOD_HOPS` | `12` | Rejects runaway cross-mod event ping-pong |

Eighteen `SocialEventType` constants represent significant social transitions (`INDIVIDUALS_INTRODUCED`, `CONVERSATION_INITIATED`, `MEANINGFUL_TOPIC_DISCUSSED`, `FRIENDSHIP_MILESTONE_REACHED`, `PERSONAL_MEMORY_RECORDED`, `TRUST_CHANGED`, `SOCIAL_CONFLICT_OCCURRED`, `APOLOGY_ACCEPTED`, `RELATIONSHIP_RECONCILED`, `INVITATION_ISSUED`, `INVITATION_ACCEPTED`, `INVITATION_DECLINED`, `COMMITMENT_FULFILLED`, `SHARED_ACTIVITY_COMPLETED`, `PERSONAL_MILESTONE_ACHIEVED`, `CORRESPONDENCE_SENT`, `INFORMATION_LEARNED`, `NEWS_COMMUNICATED`), each tagged with explicit `SocialEventVisibility` (`PUBLIC`, `LOCAL_SETTLEMENT`, `PARTICIPANTS_ONLY`, or `PRIVATE`).

---

## Runtime tick & scalability model

All server-tick work in `ConversationsEvents.onServerTick` runs inside explicit budgets with zero global entity scans and zero forced chunk loads. Under `PerfCounters.Section.SOCIAL_SYSTEMS`:

| Cadence | Handler | Budget / Behavior |
|---|---|---|
| **Every tick (`1t`)** | `SocialEventBus.drain(server)` | Drains up to `32` (`socialEventBudgetPerTick`) queued social events with recursion `<= 4` & hops `<= 12` |
| **Every `20` ticks (`1s`)** | `SocialActivityOrchestrator.tickSessions` & `CorrespondenceManager.tickDeliveries` | Times out idle sessions (`6,000t`) and delivers due correspondence |
| **Every `100` ticks (`5s`, phase `20`)** | `InvitationManager.tickExpiry` | Transitions overdue casual invitations (`EXPIRED`) and missed accepted strict commitments (`MISSED_STRICT`) |
| **Every `200` ticks (`10s`)** | `NpcSocialPulse.tick` | Advances sparse NPC-to-NPC bonds around one sampled online player (`<= 8` residents, soft cap `12` / hard cap `24`) |
| **Every `200` ticks (`10s`, phase `40`)** | `pruneExpiredInformation` & `InformationLedger.propagateSweep` | Prunes expired information and propagates up to `8` settlement-scoped hops (`familiarity >= 0.20F`, non-private) |

Use `/conversations perf status`, `/conversations social20 perf`, and `/conversations social20 events` in-game to inspect live microsecond distributions (`p50` / `p95` / `max`), edge counts, and event bus counters.

---

## Related guides

- [Public API & Events](PUBLIC_API.md) — `api.v1`, SPI interfaces, and `SocialEventPostedEvent`
- [Save Migration (2.0.0)](SAVE_MIGRATION.md) — Persistence stores, schema v1→v2 upgrade, and deceased NPC cleanup
- [Configuration](CONFIGURATION.md) — `[social20]` budgets and `[camera]` presentation controls
