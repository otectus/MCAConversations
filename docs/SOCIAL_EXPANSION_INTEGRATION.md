# MCA Social Expansion (`mcasocial`) Integration Reference

> Shipped in **MCA: Conversations `2.0.3`** (`network_protocol = 8`, public API `v1`) across **Forge `1.20.1`** and **NeoForge `1.21.1`**. MCA Social Expansion remains a **100% optional** integration compiled with zero static bytecode references (`NoExpansionStaticLinkTest`, `verifyApiJar`).

---

## 1. Real-JAR Compatibility Audit

MCA Social Expansion (CurseForge Project ID **`1471285`**) ships under loader mod ID **`mcasocial`** and package **`com.joelj.mcasocial`**. All reflection/`MethodHandle` members in `SocialExpansionBinding` and `SocialExpansionClientBridge` were verified directly against official CurseForge binaries:

| Platform | Target JAR | CF File ID | SHA-256 | Mutually Supported MCA | Real-JAR Probe Outcome |
|---|---|---|---|---|---|
| **1.20.1 Forge** (Java 17) | `mca-se-1.20.1-v1.0.1.jar` | `9728931` | `f281086a3ceb9a1c623ddb9f6ffb3e96e97c28113a7889781109331abfecca2b` | `7.7.1+–7.7.5+1.20.1` *(Social Expansion declares `>=7.7.1-alpha.1`)* | `socialExpansionProbeTest` -> **BOUND** (`9/9` caps, `18` client classes) |
| **1.21.1 NeoForge** (Java 21) | `mca-se-NeoForge-1.21.1-v1.0.1.jar` | `9728952` | `82811b9fda48dc581a931700b4e530f49c10528f5b0023ff0cd815df2eab07cd` | `7.7.36-beta.3–7.8.2+1.21.1` (`7.8.2+1.21.1` tested) | `socialExpansionProbeTest` -> **BOUND** (`9/9` caps, `18` client classes) |

---

## 2. Authoritative Simulation Ownership & Bidirectional Rules

Notice that `mcasocial` `1.0.1` also lists `mcaconversations`, `mcaquests`, and `townstead` as optional integrations and natively dispatches social actions, spontaneous messaging, gifts, discovery, contact forgetting, and UI screens:

| Domain | Authoritative Owner | Conversations Coordination Rule |
|---|---|---|
| **Contacts, Interfaces (Phone, Letter, Crystal, Magic Mirror, Grimoire), Discovery, Fatigue, Tension, Conflict & Inbox** | **MCA Social Expansion (`mcasocial`)** | Read-only snapshot access (`SocialExpansionBinding`, Forge Capabilities / NeoForge `SocialAccess`). Never auto-registers contacts, never opens screens without a held device & live contact, and never alters `mcasocial` saves |
| **Social Device Entity Right-Click** | **MCA Social Expansion** | `ConversationsEvents.onObserveVillagerInteract` explicitly passes through whenever the player holds a Social Expansion device (`PrivateItemGuard.isSocialDeviceItem` / `SocialDevices.isDevice`) so one right-click produces one native contact flow |
| **In-Person Continuity, Apology/Reconcile Dialogue Routing & Contextual Shortcut** | **MCA: Conversations** + **`SocialActionService` / `SocialRelationshipService`** | In-person dialogue reads truly finished exchanges (`delivered && replied && responseDelivered`), gates preferences by `knowledgeLevel` & `observedGiftCategories`, and delegates `attempt_apology`/`attempt_reconcile` through `SocialActionService.perform(..., FACE_TO_FACE)` + `SocialRelationshipService.changed` once per click |
| **Messages & Correspondence** | Kept distinct | Social Expansion's inbox and Conversations' `CorrespondenceManager` stay separate; `VillagerChatParser` leaves `chat.mcasocial.*` / `gui.mcasocial.*` / `mcasocial.*` intact without creating NPC speech bubbles |
| **Deletion, Death & Revival** | **MCA Social Expansion (`ContactRosterService`)** | `SocialExpansionEventIngest` detects absent/forgotten contacts and `isDeceased` rosters during bounded online-player sweeps and purges ONLY `(player, villager)` Social Expansion bridge state, `socialexp.*` journal notes, and `mcaconversations:social_expansion` memories (`SocialExpansionLifecycleTest`), keeping unrelated Conversations memories and other players' contacts intact |

---

## 3. Capabilities (`SocialExpansionCapability`, `9 / 9`)

| Capability | Loader Binding Detail | Purpose |
|---|---|---|
| `CONTACTS_CAPABILITY` | Forge `SocialContactsCapability.SOCIAL_CONTACTS` (lazy field read) / NeoForge `SocialAccess.contacts(Player)` | Per-player contact list, preferred interface, spontaneous inbox |
| `ENTITY_DATA_CAPABILITY` | Forge `SocialCapability.SOCIAL_CAPABILITY` / NeoForge `SocialAccess.data(Entity)` | Parameter type matching `SocialActionService.perform` |
| `DISCOVERY_READ` | `SocialContact` (`knowledgeLevel`, `favoriteGiftCategory`, `likedGiftCategory`, `dislikedGiftCategory`, `observedGiftCategories`) | Enforces `knowledgeLevel >= 2` or observed favorite discovery gate |
| `MEMORY_AND_TENSION_READ` | `SocialMemory` (`tension`, `apologyAccepted`, cooldown timestamps), `RelationshipHistory`, `Moment` (`RECONCILIATION`, `REUNION`, `FAVORITE_GIFT`), `RelationshipMilestones` | Drives continuity, strained repair eligibility, and reunion/reconciliation check-ins |
| `SPONTANEOUS_READ` | `SpontaneousSocialMessage` (`id`, `contactUuid`, `interfaceType`, `delivered`, `replied`, `responseDelivered`) | Distinguishes delivered messages from completed exchanges (`delivered && replied && responseDelivered`) |
| `ROSTER_DECEASED` | `ContactRosterService.isDeceased(MinecraftServer, UUID)` | Blocks deleted/deceased contacts until explicitly revived & re-added |
| `DEVICE_DETECTION` | `SocialDevices.isDevice(ItemStack)`, `SocialDevices.type(ItemStack)` | Validates held smartphone, letter, crystal, magic mirror, or grimoire |
| `CONFLICT_ACTION_ROUTE` | `SocialActionService.inspectRole`, `SocialActionService.perform`, `SocialRelationshipService.changed`, `InteractionChannel.FACE_TO_FACE` | Executes native apology/reconcile step once through `mcasocial` handlers |
| `CONTACT_SCREEN_OPEN` | `GiftPreferenceProfile.ensure`, `OpenSocialScreenPacket.<init>(17)`, `ModMessages.sendToPlayer` (`CustomPacketPayload` on 1.21.1), `RequestOpenContactPacket`, 18 `CLIENT_SCREEN_CLASSES` | Opens native contact UI only when device is held & contact is live; yields `CINEMATIC` camera on all 18 screens (`SocialExpansionClientBridge`) |

---

## 4. Authored Playable Dialogue & CINEMATIC Integration

- **Topics (`src/content/topics/`, `"social_expansion": true`)**:
  - `social_expansion_correspondence` — Continuing a completed remote exchange by channel (phone, letter, crystal, mirror, grimoire), reunion check-in, and discovered favorite taste conversation.
  - `social_expansion_repair` — Acknowledging native tension in person, delegating genuine apology or reconciliation steps to `SocialActionService` with native cooldown respect, and later post-reconciliation check-ins.
- **CINEMATIC Extension (`SocialExpansionCinematicExtension`)**: Offers one contextual **Open Contact** header action only when the player physically holds a valid Social Expansion device and `[social_expansion]` config permits it (`socialExpansionShowContextualAction`).
- **Social 2.0 Pack**: `data/mcaconversations/social_dialogues/13_social_expansion.json`.
- **Persistence**: Per-pair ingestion/checkin watermarks live in `<world>/data/mcaconversations_social_expansion_bridge.dat` (`SocialExpansionBridgeSavedData`, caps: `256` players x `256` pairs). Pre-existing completed messages seed silently on first load.

---

## 5. Configuration (`[social_expansion]`)

| Scope & Key | Default | Values / Range | Effect |
|---|---|---|---|
| **Common** `enabled` | `true` | `true` / `false` | Master bridge switch; `false` cleanly disables integration while keeping `mcasocial` intact |
| **Common** `dialogueContinuity` | `true` | `true` / `false` | Exposes completed exchange follow-ups, reunions, check-ins, and discovered favorites |
| **Common** `conflictIntegration` | `true` | `true` / `false` | Enables strained repair dialogue delegating native apology/reconcile actions once |
| **Common** `contextualContactRoute` | `true` | `true` / `false` | Permits contextual native contact screen routing when a social device is held |
| **Common** `syncIntervalTicks` | `40` | `20`–`200` | Interval between bounded online-player sweeps (exchanges, reconciliations, forgotten/deceased purges) |
| **Common** `debugLogging` | `false` | `true` / `false` | Logs binding/ingestion/purge counts without private inbox contents |
| **Client** `showContextualAction` | `true` | `true` / `false` | Shows contextual native contact action in `CINEMATIC` UI when holding a social device |
| **Client** `yieldCameraToScreens` | `true` | `true` / `false` | Yields Conversations cinematic camera/focus when any `mcasocial` client screen is open |

---

## 6. Datapack Conditions, Actions, Context & Diagnostics

- **Condition**: `conversations_social_expansion` (`{"state": "<state>", "expected": true}`) — states: `available`, `is_contact`, `has_completed_exchange`, `exchange_channel_phone`, `exchange_channel_letter`, `exchange_channel_crystal`, `exchange_channel_mirror`, `exchange_channel_grimoire`, `has_tension`, `can_apologize`, `can_reconcile`, `apology_accepted`, `reconciled_checkin_ready`, `has_discovered_favorite`, `is_favorite_contact`, `has_reunion_moment`, `not_locked_out`.
- **Action**: `conversations_social_expansion_action` (`{"action": "<action>"}`) — actions: `mark_exchange_continued`, `attempt_apology`, `attempt_reconcile`, `mark_reconciled_checkin_done`, `open_contact_device`.
- **Context Keys (`SocialExpansionContextSource`)**: `social_expansion.is_contact`, `social_expansion.channel`, `social_expansion.completed_exchange`, `social_expansion.tension`, `social_expansion.can_apologize`, `social_expansion.can_reconcile`, `social_expansion.apology_accepted`, `social_expansion.reconciled_checkin_ready`, `social_expansion.has_reunion`, `social_expansion.discovered_favorite`.
- **Template Variables**: `social_exp_channel` (`SOCIAL_EXP_CHANNEL`), `social_exp_discovered_favorite` (`SOCIAL_EXP_DISCOVERED_FAVORITE`).
- **Commands**: `/conversations compat socialexpansion status` (level `0`), `/conversations compat socialexpansion probe` (level `2`), `/conversations compat namespace`, `/conversations client diagnose`.

---

## 7. Known Upstreams & Manual Live-Multiplayer Checklist *(Unexecuted in Automated Suite)*

- Forge `1.0.1` declares `mca >= 7.7.1-alpha.1`; NeoForge `1.0.1` declares `mca >= 7.7.36-beta.3`. Keep MCA Reborn within those ranges when testing with `mcasocial`.
- Real-JAR probes (`socialExpansionProbeTest`), static-link isolation (`NoExpansionStaticLinkTest`, `verifyApiJar`), content generation/lint checks, and NeoForge 1.21.1 headless `runServer` boot + `/conversations compat socialexpansion status/probe` + `/reload` + shutdown checks executed and passed. Live client/server multiplayer tests remain unexecuted:
  1. Right-click an eligible villager with all 5 devices (Smartphone, Letter, Crystal, Magic Mirror, Grimoire) -> verify single native contact flow and intact device conversion/settings.
  2. Receive a remote message without replying yet -> verify "About your last letter/message" stays absent until reply & response delivery complete; verify remote messages stay out of NPC speech bubbles.
  3. Trigger native conflict/tension -> acknowledge tension in person and route apology + reconciliation once through `SocialActionService`, confirming cooldown enforcement and later check-in availability.
  4. Delete Contact across interfaces and run `/mcasocial forget` (including with a pending delayed reply arriving afterward) -> verify derived Social Expansion state/memories purge without restoring the contact, while another player's contact bond and unrelated Conversations memories remain intact.
