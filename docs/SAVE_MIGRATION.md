# Save Migration & Recovery (`2.0.0`)

## Upgrading journals and rewards to 2.1.4

Back up the world as usual. Keep both the overworld's `data/mcaconversations_social_life.dat` and its `data/mcaconversations_journal_<uuid>.dat` files. The filenames use the original player UUID without hyphens. The server keeps up to 256 player journals in memory and finds older files directly by UUID, even when the previous archive list omitted a player. It writes a replacement through a temporary file before releasing the in-memory journal.

Legacy note lists remain readable. Shards can now carry the owner and journal metadata. When legacy disclosures overlap, the current entry wins and explicitly pruned villagers stay removed. A missing file with no remaining copy cannot be recovered. Keep the original if the log reports an unreadable or mismatched archive.

The relationship record now stores per-topic reward deadlines in `dialogue_until` using world days and stable actor and player IDs. Earlier releases kept these timers in memory, so there is no historical deadline to import. Reopening a topic during its cooldown does not renew the deadline or pay again.

*(Applies to **Forge `1.20.1` (`2.0.0+`)** and **NeoForge `1.21.1` (`2.0.0+`)**.)*

**MCA: Conversations `2.0.0`** upgrades existing `1.8.x` worlds non-destructively while keeping MCA Reborn's hearts, marriages, blood relations, and legacy stores intact.

---

## Upgrading `1.8.x` worlds to `2.0.0`

### Existing `1.8.x` stores (preserved intact)

All existing `1.8.x` overworld `SavedData` stores load directly without breaking or wiping existing state:
- `data/mcaconversations_identity.dat` (`VillagerIdentitySavedData`)
- `data/mcaconversations_dispositions.dat` (`DispositionSavedData`)
- `data/mcaconversations_progress.dat` (`ProgressSavedData`)
- `data/mcaconversations_gossip.dat` (`GossipSavedData`)
- `data/mcaconversations_history.dat` (`ConversationHistorySavedData`)
- `data/mcaconversations_culture.dat` (`VillageCultureSavedData`)
- `data/mcaconversations_court.dat` (`CourtMemorySavedData`)
- `data/mcaconversations_attention.dat` (`AttentionSavedData`)

### Schema v1 → v2 identity upgrade (`SocialMigrationManager`)

- `VillagerIdentityRecord` (`schemaVersion = 2`) keeps all v1 anchors (`profileSeed`, `interests`, `values`, `comfort`, `aversion`, `workStyle`, `socialStyle`, `disclosureStyle`, `originMotif`, `formativeEvent`, `formerProfession`, `lastLifeChangeDay`) untouched.
- `SocialMigrationManager.migrateIdentityTagV1ToV2(CompoundTag)` upgrades v1 profile compounds idempotently to `v = 2`, initializing empty v2 containers (`hobbies`, `familiar_locations`, `institutional_attitudes`, `personality_overrides`) without rerolling `profileSeed` or existing traits.
- `SocialMigrationManager.verifyOrMigrateAll(server)` runs automatically during `ServerStartedEvent` (and manually via `/conversations social20 migrate`) and verifies/migrates all `1.8.x` and `2.0.0` stores (`VillagerIdentitySavedData`, `DispositionSavedData`, `CourtMemorySavedData`, `SocialClockSavedData`, `SocialMemorySavedData` via `migrateAllRecordsToV200()`, `SocialNetworkSavedData`, `RelationshipSavedData`, `SocialLifeSavedData`, `AmbitionSavedData`, and `SiteInstitutionSavedData`), tagging unattributed legacy records with `UNKNOWN_LEGACY`, redirecting legacy topic/site IDs via `AliasRedirectTable`, and preserving foreign companion-mod NBT keys (`preserveForeignKeys`).

### New `2.0.0+` core & optional bridge stores (lazy initialization)

The `2.0.0+` `SavedData` files under `<world>/data/` initialize lazily on first use:
- `mcaconversations_relationships_v2.dat` (`RelationshipSavedData` — 10-axis relationships, `FavorLedger`, `RecipeNote`, `PlayHabitTag`, and 17 coexisting roles)
- `mcaconversations_social_memory.dat` (`SocialMemorySavedData` — 5-tier provenance-strict memories, turning points, promises, secondhand accounts, `PublicRecordRef`, and `deceasedMemorials`)
- `mcaconversations_emotions.dat` (`EmotionSavedData` — cause-backed half-life emotional state)
- `mcaconversations_ambitions.dat` (`AmbitionSavedData` — event-driven aspirations & commitment conflicts)
- `mcaconversations_social_network.dat` (`SocialNetworkSavedData` — sparse NPC-to-NPC graph with `epistemicTrust` and up to 4 `SubjectStanceConflict`s)
- `mcaconversations_social_life.dat` (`SocialLifeSavedData` — invitations, letters with attachments/late pivots, `InformationLedger` + `CorrectionEvent`s, introductions, `PlayerQuietPreferences`, `ClientActionIdempotencyBuffer`, `CulturalClueService`, return-summary dismissals, disclosed player Social Journals with automatic `2.0.2`/`2.0.3` Known Villagers recovery on login and lazy unloaded-entity retry, `StateChangeNoticeLedger` delivered-revision tracking, and canonical-UUID `mcaconversations:unlock_topic` persistence)
- `mcaconversations_journal_<uuid>.dat` (`PlayerJournalArchiveSavedData`, `2.0.4+` — durable per-player overflow archive automatically created when a server exceeds 256 hot Social Journal players)
- `mcaconversations_social_clock.dat` (`SocialClockSavedData` — business day & active-simulation clock)
- `mcaconversations_site_institutions.dat` (`SiteInstitutionSavedData` — decoupled site leases, signature menus, consenting contracts, and handover ledgers)
- Optional bridge stores created only when the corresponding optional mod is active: `mcaconversations_townstead_state.dat`, `mcaconversations_townstead_chronicles.dat`, `mcaconversations_heartstead_bridge.dat`, `mcaconversations_romantic_bridge.dat`, `mcaconversations_social_expansion_bridge.dat`, and `mcaconversations_native_supernatural_memory.dat`.

Since **`2.1.2`**, `CanonicalActorIds` resolves **MCA: Mob Compatibility** proxy entities onto their canonical character UUID across Social Journal notes, relationships, quest completion counts, and busy/death hooks so bridged actors do not split social records.

> [!TIP]
> Always take a backup of `<world>/` before upgrading a modpack or migrating across loaders.

---

## Cross-loader player data migration

### Forge `1.20.1` → NeoForge `1.21.1` (`ForgeCapsMigration`)

On **Forge `1.20.1`**, per-player `gift_memory` (`mcaconversations:gift_memory`) and `chat_mode` (`mcaconversations:chat_mode`) are stored inside Forge's root `ForgeCaps` player NBT compound. **NeoForge `1.21.1`** stores them as NeoForge data attachments (`neoforge:attachments`, registered in `ConversationsAttachments`).

When you load a Forge `1.20.1` world/player `.dat` under **NeoForge `1.21.1`**:
1. `PlayerLegacyDataMixin` invokes `ForgeCapsMigration.apply(player, tag)` during `readAdditionalSaveData`.
2. Because NeoForge loads `neoforge:attachments` before `readAdditionalSaveData`, `ForgeCapsMigration` checks `target.hasData(...)` first — **existing NeoForge attachment data always wins** so a lingering `ForgeCaps` compound never rolls back newer NeoForge progress.
3. If an attachment is absent and `ForgeCaps` holds `mcaconversations:gift_memory` or `mcaconversations:chat_mode`, the data is copied key-for-key once and logged (`Migrated Forge capability ...`). On the next save, vanilla/NeoForge drops the unknown `ForgeCaps` root cleanly.

---

## Removing optional companion mods

All optional integrations (`MCA: Quests`, `MCA: Kingdoms`, `MCA: Reputation`, `MCA: Crime`, `MCA Capitals`, `Townstead`, `Heartstead`, `MCA: Mob Compatibility`, `Vampirism`, `Werewolves`, `MCA: Romantic Expansion`, `MCA Social Expansion`, `Runic*`, `Immersive*`, `Effective Instruments`, `Emotecraft`, `Serene Seasons`) bind via reflection or `api.v1` SPIs with zero static links (`NoOptionalEcosystemStaticLinkTest`):
- Removing any optional mod leaves core Conversations `SavedData` intact and prevents crashes.
- Run `/conversations social20 integrations` to verify each bridge's live status (`ACTIVE`, `DEGRADED`, `ABSENT`, or `CONTRACT_ONLY`).

---

## Deceased NPC cleanup and memorial archival

When an MCA villager dies, Conversations schedules deferred pruning with a **14-MC-day revival grace period** (`GossipSavedData.DEATH_PRUNE_GRACE_TICKS`) so revivals (e.g., via MCA Staff of Life or corpse mods) lose no state. Once that grace period expires without the villager returning alive, `ConversationsEvents.pruneExpiredDeaths` invokes:
- `SocialMemorySavedData.archiveMemorialAndRemoveVillager(deadId)` — removes transient villager memory lists and archives up to `12` `LONG_TERM` or high-significance (`>= 0.60F`) memories into `deceasedMemorials` (capped at `2,048` archived villagers).
- `SocialLifeSavedData.onVillagerRemoved(deadId)` — transitions open invitations involving `deadId` to `InvitationState.CANCELLED` and marks player Social Journal entries `deceased = true` (*In Memory*) without leaving dangling invites.
- `SocialNetworkSavedData.removeVillager(deadId)` and `GroupConversationManager.leaveOrRemove(deadId)` — removes sparse graph edges and leaves any active group session.
- `SocialActivityOrchestrator.onVillagerRemoved(deadId)` — cancels any active hosted activity/game session.
- `EmotionSavedData.removeVillager(deadId)`, `RelationshipSavedData.removeVillager(deadId)`, and `AmbitionSavedData.removeVillager(deadId)`, plus legacy disposition/progress/history/court stores.

---

## Operator recovery and diagnostics

All `2.0.0` recovery commands require operator permission level `2` (`Social20Command`):
- `/conversations social20 migrate` — runs `SocialMigrationManager.verifyOrMigrateAll(server)` and reports identity/upgrade counts and cleanliness.
- `/conversations social20 repair` — prunes expired records from `InformationLedger` and transitions overdue open invitations via `InvitationManager.tickExpiry`.
- `/conversations social20 terminate` — safely closes active GUI, Chat Mode, group (`GroupConversationManager`), and shared-activity (`SocialActivityOrchestrator`) sessions for the executing player to clear any stuck lock.
- `/conversations social20 export-diagnostics` — writes a bounded text snapshot to `logs/mcaconversations-social20-diagnostics.txt`.

---

## Related guides

- [Commands](COMMANDS.md) — Full `/conversations social20` command reference
- [Compatibility and Integrations](COMPATIBILITY.md) — Optional mods and protocol sync
- [Architecture (2.0.0)](ARCHITECTURE.md) — Persistence layout and death/session teardown
