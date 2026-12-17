# Public Extension API (`api.v1`) & Events

*(Available on **Forge `1.20.1` `2.0.0+`** and **NeoForge `1.21.1` `2.0.0+`**.)*

**MCA: Conversations `2.0.0`** exposes a versioned, bytecode-isolated public Java API and Service Provider Interface (SPI) layer under `dev.otectus.mcaconversations.api.v1.*` (`McaConversationsApi.API_VERSION = 1`), allowing companion mods to query social state, subscribe to social events, and extend conversations without statically linking MCA Reborn or internal Conversations packages.

---

## Standalone API artifact & isolation contract

Both loaders build and verify a clean API-only JAR containing **only** `dev.otectus.mcaconversations.api/**` classes:

| Platform | API Artifact Name | Event Bus for `SocialEventPostedEvent` |
|---|---|---|
| **Forge `1.20.1`** | `mcaconversations-<version>-api.jar` | `net.minecraftforge.common.MinecraftForge.EVENT_BUS` |
| **NeoForge `1.21.1`** | `mcaconversations-neoforge-<version>-api.jar` | `net.neoforged.neoforge.common.NeoForge.EVENT_BUS` |

Running `./gradlew apiJar verifyApiJar` compiles the API artifact and enforces zero references to internal `mcaconversations` packages, `net.minecraft.client.*`, MCA Reborn packages (`forge.net.mca.*`, `net.conczin.mca.*`, `net.mca.*`), or sibling mods (also guarded by `ApiBoundaryIsolationTest`).

---

## Query and contribution entrypoint (`McaConversationsApi`)

All methods on `dev.otectus.mcaconversations.api.v1.McaConversationsApi` safely **fail closed** (`Optional.empty()`, `List.of()`, or `false`) via `NoopBackend` when no world backend is installed (such as client-only contexts or before `ServerStartedEvent`):

- `apiVersion()` → `1` (`API_VERSION`)
- `isAvailable()` → `true` once core `CoreApiBackend` is installed on server startup
- `extensions()` → returns `SocialExtensionRegistry.instance()`

### Read-only query methods

| Method | Return Type | Notes |
|---|---|---|
| `queryIdentity(ServerLevel, UUID villagerId)` | `Optional<SocialIdentityView>` | Schema v2 anchors, hobbies, cultural background, familiar locations, and 15-axis `PersonalityVectorView` |
| `queryEmotion(ServerLevel, UUID villagerId)` | `Optional<EmotionalStateView>` | Lazily evaluated dominant emotion, intensity, cause key, active map, and MCA panic/grief flags |
| `queryRelationship(ServerLevel, UUID villagerId, UUID playerId)` | `Optional<RelationshipView>` | MCA hearts/state plus all 10 social dimensions, active role set, courtship stage, and counts |
| `queryMemories(ServerLevel, UUID villagerId, Optional<UUID> playerId, int limit)` | `List<MemoryView>` | Provenance-backed memories sorted by tier, significance, and day (falls back to `deceasedMemorials` when archived) |
| `queryNpcRelations(ServerLevel, UUID villagerId)` | `List<NpcRelationView>` | Sparse NPC-to-NPC edges (`familiarity`, `trust`, `respect`, `rivalry`, `gratitude`, roles, `dormant`) |
| `queryInvitations(ServerLevel, UUID playerId)` | `List<InvitationView>` | All invitations/commitments involving `playerId` |
| `queryActivitySession(ServerLevel, UUID sessionId)` | `Optional<ActivitySessionView>` | Live or completed activity session progress and `playerParticipated` flag |
| `queryInformation(ServerLevel, Optional<Integer> settlementId, Optional<UUID> holderVillagerId, int limit)` | `List<InformationView>` | Non-expired epistemic ledger records (`privateRecord` omitted unless `holderVillagerId` is specified) |
| `queryJournalSummary(ServerLevel, UUID playerId)` | `Optional<SocialJournalSummaryView>` | Restrained counts of disclosed contacts, pending invites, unread letters, and milestones |

### Validated write / publication methods

- `publishExternalEvent(MinecraftServer, SocialEventView)` → `boolean`: Enqueues an event onto the bounded `SocialEventBus` (subject to hop limit, recursion guard, dedupe window, and queue capacity).
- `contributeExternalMemory(ServerLevel, MemoryView)` → `boolean`: Records a personal memory after `SocialMemoryService.isValidProvenance` validation (rejects blank/`"fabricated"` provenance, `SHARED_ACTIVITY` without `otherParticipantId`, or `QUEST_OUTCOME` without reference/tag).
- `contributeInformation(ServerLevel, InformationView)` → `boolean`: Records provenance-tracked news with explicit `EpistemicLevel`, finite `[0.0, 1.0]` reliability, and optional settlement/privacy scope.

### Immutable API view models (`api.v1.model.*`)

All returned views (`28` immutable Java `record`s + `13` enums) are defensive value types including core state views (`ActivitySessionView`, `EmotionalStateView`, `InformationView`, `InvitationView`, `MemoryView`, `NpcRelationView`, `PersonalityVectorView`, `RelationshipView`, `SocialIdentityView`, `SocialIntroductionView`, `SocialJournalSummaryView`), companion/economic records (`ActivityMicroChoice`, `ActivityOutcomeArtifact`, `AudienceStandingView`, `ContractOfferCard`, `CouncilDebateView`, `DeliverySettledReceipt`, `ItemProvenanceRecord`, `MarketPriceState`, `MarketQuantitySnapshot`, `PublicRecordRef`, `SubjectStanceConflict`, `WarfareStatusView`), and `CINEMATIC` UI specs (`CinematicCategorySpec`, `CinematicExtensionContext`, `CinematicHeaderActionSpec`, `CinematicNotificationSpec`, `CinematicOptionSpec`), paired with `13` enums (`ActivityLifecycleState`, `ContractFailureKind`, `DialoguePriorityTier`, `EpistemicLevel`, `LetterLifecycleState`, `MemoryArchetype`, `MemoryCategory`, `MemoryTier`, `NpcBondBaseline`, `PromiseState`, `SkillVerbDiscipline`, `StandingAudience`, `VisibilityScope`).

---

## Extension SPIs (`SocialExtensionRegistry.instance()`)

Companion mods register providers during `FMLCommonSetupEvent` or server startup via `McaConversationsApi.extensions()` (`SocialExtensionRegistry.instance()`). Conversations ships **26 SPI interfaces**:

### Core social & dialogue SPIs

| SPI Interface | Registration Method | Purpose |
|---|---|---|
| `SocialContextProvider` | `registerContextProvider(...)` | Supplies key-value conversational context tokens (`collectContext(level, villagerId, player)`) without static coupling |
| `SocialTopicProvider` | `registerTopicProvider(...)` | Proposes dynamic `TopicProposal` entries conditioned on `EmotionalStateView` and `RelationshipView` |
| `SocialEventListener` | `registerEventListener(...)` | Receives drained `SocialEventView` records on the server tick |
| `MemoryContributor` | `registerMemoryContributor(...)` | Supplies provenance-verified `MemoryView` entries for a villager–player pair |
| `RelationshipConditionProvider` | `registerRelationshipCondition(...)` | Evaluates custom dialogue predicates against `RelationshipView` and params |
| `InformationSourceProvider` | `registerInformationProvider(...)` | Injects provenance-tracked local/world `InformationView` records per settlement or listener |
| `ValidatedConsequenceHandler` | `registerConsequenceHandler(...)` | Executes server-validated external consequences (`ConsequenceResult(applied, reasonCode)`) |
| `CustomDialogueActionProvider` | `registerCustomDialogueAction(...)` | Executes custom server-side dialogue result actions |

### Invitations, activities & correspondence SPIs

| SPI Interface | Registration Method | Purpose |
|---|---|---|
| `InvitationTypeProvider` | `registerInvitationType(...)` | Defines custom invitation types (`InvitationSpec`) and optional `canAccept(player, invitation)` checks |
| `SocialActivityAdapter` | `registerActivityAdapter(...)` | Orchestrates custom shared activities (`ActivitySpec`, `canStart`, `onStep`, `onComplete`) while Conversations owns relationships and memories |
| `SocialGameAdapter` | `registerGameAdapter(...)` | Extends `SocialActivityAdapter` with turn-based `submitMove(level, session, player, moveNotation)` (`GameMoveResult`) |
| `CorrespondenceDeliveryAdapter` | `registerCorrespondenceAdapter(...)` | Lets physical mail/carrier mods handle `dispatchLetter(...)` (`DeliveryReceipt`), falling back to inbox delivery if unhandled |

### Companion domain contract SPIs

These contracts power `/conversations social20 integrations` (`CONTRACT_ONLY` until an external provider registers):

| SPI Interface | Registration Method | Contract Status Key | Purpose |
|---|---|---|---|
| `CommerceSocialProvider` | `registerCommerceProvider(...)` | `mca_commerce` | Merchant/trade history (`CommerceContext`) |
| `GuildSocialProvider` | `registerGuildProvider(...)` | `mca_guilds` | Guild membership, mentor/apprentice rank, rivalries (`GuildContext`) |
| `TraditionSocialProvider` | `registerTraditionProvider(...)` | `mca_traditions` | Active settlement celebrations, seasonal rites, upcoming ceremonies (`TraditionContext`) |
| `WorldChronicleBridge` | `registerWorldChronicleBridge(...)` | `runic_chronicles` | Records historic social events + fetches recent world chronicles |
| `PackPolicyProvider` | `registerPackPolicyProvider(...)` | `runecraft_core` | Supplies pack-level `PolicyOverrides` (initiative/relationship multipliers, greeting and feature overrides) |
| `PublicRecordResolverSpi` | `registerPublicRecordResolver(...)` | *domain-owned* | Dereferences `PublicRecordRef` entries to live external records (`ResolvedPublicRecord`) |
| `EconomicReceiptSpi` | `registerEconomicReceiptProvider(...)` | *commerce/quests* | Supplies `DeliverySettledReceipt`, `ContractOfferCard`, and `ContractFailureKind` |
| `MarketExplanationSpi` | `registerMarketExplanationProvider(...)` | *commerce* | Supplies `MarketPriceState` cause codes and `MarketQuantitySnapshot` supply levels |
| `CivicCouncilDebateSpi` | `registerCivicCouncilDebateProvider(...)` | *kingdoms* | Supplies active `CouncilDebateView` motions per settlement |
| `WarfareStatusSpi` | `registerWarfareStatusProvider(...)` | *kingdoms* | Supplies settlement-scoped `WarfareStatusView` threat and contested-route data |
| `AudienceStandingSpi` | `registerAudienceStandingProvider(...)` | *reputation/guilds* | Supplies standing for each of the `6` `StandingAudience` axes (`AudienceStandingView`) |
| `CraftProvenanceSpi` | `registerCraftProvenanceProvider(...)` | *crafting/lore* | Supplies verified `ItemProvenanceRecord` tags (maker, courier, installer, authenticity) |
| `SkillVerbSpi` | `registerSkillVerbProvider(...)` | *skills/runic* | Exposes `SkillVerbDiscipline` levels and unlocked conversational verb tags |

### Cinematic UI extension models & SPI (`2.0.3`)

`CinematicGuiExtensionSpi` (registered via `registerCinematicGuiExtension(...)`) lets companion mods add custom categories, contextual options, header action buttons, supplemental panels, and notifications to the `CINEMATIC` dialogue UI without touching internal classes. `CinematicHeaderActionSpec` and `CinematicOptionSpec` expose backward-compatible overloads carrying explicit `iconWidth` and `iconHeight` parameters alongside `textureWidth` and `textureHeight` (defaulting to `16x16` when omitted) so companion extensions can supply aspect-exact header and option sprites without distortion.

---

## Bounded `SocialEventBus` & `SocialEventPostedEvent`

Significant social transitions enqueue `SocialEventView` records onto `SocialEventBus`, which drains them each server tick inside strict safety budgets (`SocialBudgets`) and dispatches to:
1. Internal core subscribers (such as `CommitmentObserver::onSocialEvent`),
2. Registered `SocialEventListener` SPI providers, and
3. The loader event bus (`MinecraftForge.EVENT_BUS` on Forge `1.20.1` / `NeoForge.EVENT_BUS` on NeoForge `1.21.1`) as `SocialEventPostedEvent(server, socialEvent)`.

### Event safety caps (`SocialBudgets`)

| Constant | Default / Cap | Guard Behavior |
|---|---|---|
| `MAX_EVENT_QUEUE_CAPACITY` | `512` | Excess events drop safely and increment `eventsOverflowed` |
| `EVENT_DEDUPE_WINDOW` | `1024` | Deduplicates recent events by `eventId` or `payload["idempotency_key"]` |
| `MAX_EVENT_DRAIN_PER_TICK` | `32` | Drains at most `32` events/tick (server config `[social20] socialEventBudgetPerTick`, default `32`, range `4`–`256`) |
| `MAX_EVENT_RECURSION_DEPTH` | `4` | Blocks re-entrant listener cascades |
| `MAX_CROSS_MOD_HOPS` | `12` | Rejects runaway cross-mod event ping-pong |

### 19 `SocialEventType` values & 4 visibility tiers

`INDIVIDUALS_INTRODUCED`, `CONVERSATION_INITIATED`, `MEANINGFUL_TOPIC_DISCUSSED`, `FRIENDSHIP_MILESTONE_REACHED`, `PERSONAL_MEMORY_RECORDED`, `TRUST_CHANGED`, `SOCIAL_CONFLICT_OCCURRED`, `APOLOGY_ACCEPTED`, `RELATIONSHIP_RECONCILED`, `INVITATION_ISSUED`, `INVITATION_ACCEPTED`, `INVITATION_DECLINED`, `COMMITMENT_FULFILLED`, `SHARED_ACTIVITY_COMPLETED`, `PERSONAL_MILESTONE_ACHIEVED`, `CORRESPONDENCE_SENT`, `INFORMATION_LEARNED`, `NEWS_COMMUNICATED`, `CORRECTION_ISSUED`.

Every `SocialEventView` declares an explicit `SocialEventVisibility` (`PUBLIC`, `LOCAL_SETTLEMENT`, `PARTICIPANTS_ONLY`, or `PRIVATE`). Companion listeners must respect `PRIVATE` and `PARTICIPANTS_ONLY` scopes and never broadcast them settlement-wide.

---

## Related guides

- [Compatibility and Integrations](COMPATIBILITY.md) — Optional ecosystem bridges and protocol checks
- [Architecture (2.0.0)](ARCHITECTURE.md) — Internal package layout and tick cadences
- [Commands](COMMANDS.md) — `/conversations social20 integrations` and `/conversations social20 events`
