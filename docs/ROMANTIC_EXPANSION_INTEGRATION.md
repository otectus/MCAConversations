# MCA: Romantic Expansion (`mcaromanticexpansion`) Integration Reference

> Shipped as part of **MCA: Conversations `2.0.3`** (`network_protocol = 8`, public API `v1`) across **Forge `1.20.1`** and **NeoForge `1.21.1`**. MCA: Romantic Expansion remains a **100% optional** dependency compiled with zero static bytecode references (`NoExpansionStaticLinkTest`, `verifyApiJar`).

---

## 1. Real-JAR Compatibility Audit

MCA: Romantic Expansion (CurseForge Project ID **`1533463`**) ships under loader mod ID **`mcaromanticexpansion`** and package **`com.xiaoshi2022.mcaromanticexpansion`**. All reflection/`MethodHandle` targets in `RomanticExpansionBinding`, `RomanticExpansionEventObserver`, and `RomanticExpansionClientBridge` were verified directly against official CurseForge release binaries:

| Platform | Target JAR | CF File ID | SHA-256 | Mutually Supported MCA | Real-JAR Probe Outcome |
|---|---|---|---|---|---|
| **1.20.1 Forge** (Java 17) | `mcaromanticexpansion-1.0.6-1.20.1.jar` | `9095924` | `2223a87e944f607be56475cb5fa05387c81aed41d35f4eafa09fb53b1b56712f` | `7.6.x–7.7.5+1.20.1` (`7.7.0-beta.2+` tested) | `romanticExpansionProbeTest` -> **BOUND** (`9/9` caps, `9` client classes) |
| **1.21.1 NeoForge** (Java 21) | `mcaromanticexpansion-1.1.5-1.21.1.jar` | `9095937` | `f9848ec22c72cfb9c0defe006ff64eea803698b0e9af6ef75ab8987004dfab19` | `7.7.13–7.8.2+1.21.1` (`7.8.2+1.21.1` tested) | `romanticExpansionProbeTest` -> **BOUND** (`9/9` caps, `9` client classes) |

---

## 2. Authoritative Simulation Ownership & Event Rules

| Domain | Authoritative Owner | Conversations Rule |
|---|---|---|
| **Family Tree, Spouse Identity, Marriage State, Kinship, Hearts, NPC Romance Eligibility** | **MCA Reborn** | `McaCompat.playerPartner` and `McaCompat.isRomanceEligible` resolve the exact partner UUID (`isFamilyNodePlayer`, `PlayerSaveData.getIfPresent`) and enforce close/blood-kinship & age prohibitions |
| **Bouquet, Proposal Requests, Ceremony/Ring Flow, Affection Points, Shared Umbrella, Carry, Family Settings** | **Romantic Expansion** | Operated natively by `mcaromanticexpansion`. Conversations never intercepts proposal screens, never bypasses item/ring/cooldown checks, and never converts affection into MCA villager hearts |
| **Branching Confidant Dialogue, Private Disclosures & Milestones** | **MCA: Conversations** | `RomanticExpansionEventObserver` subscribes at `EventPriority.LOWEST` (`receiveCanceled = false`), defers mutations on `MinecraftServer`, and re-reads authoritative MCA state in `RomanticExpansionReconciler` |
| **Cross-Provider Invitations & Dates** | **Conversations `InvitationManager`** | Server re-validates `McaCompat.isRomanceEligible`; separation immediately cancels stale romantic/wedding invitations without applying a reliability penalty |
| **Heartstead, Townstead, Quests, Activities, MobCompat Coexistence** | **Each respective owner** | `InitiativeGate` and `SocialInitiativeEngine` suppress NPC initiatives while a player is in a shared umbrella or carry interaction (`quietDuringPairedActivity`) |

---

## 3. Capabilities, Lifecycle & Privacy Guarantees

### Capabilities (`RomanticExpansionCapability`, `9 / 9`)

| Capability | Target Class / Members | Purpose |
|---|---|---|
| `API_VERSION` | `RomanticExpansionAPI.getAPIVersion()` | Reports Expansion API version in diagnostics |
| `RELATIONSHIP_MANAGER` | `IRelationshipManager` (`isMarried`, `isEngaged`, `getPartnerUUID`, `isPregnant`, `isInSharedUmbrella`, `getSharedUmbrellaPartner`, `isSameGenderMarriageAllowed`) | Authoritative partner UUID/umbrella/pregnancy queries alongside MCA |
| `AFFECTION_MANAGER` | `IAffectionManager.getAffection(Player, Player)` | Directed `A -> B` and `B -> A` affection (unavailable `-1` when offline/unbound; never cross-equated) |
| `SHARED_UMBRELLA` | `SharedUmbrellaManager` (`isInSharedUmbrella`, `getSharedUmbrellaPartner`, `getSharedUmbrellaDuration`) | Coalesces sustained shared umbrella sessions into one daily episode |
| `CARRY_STATE` | `CarryRuntime` (`isCarrier`, `isCarried`) + client `CarryClientState` | Suppresses NPC interruptions and yields camera/focus cleanly while carried |
| `PREGNANCY_AND_CONFIG` | `PregnancyManager.isInPregnancyPeriod`, `MarriageConfig` (`isPregnancyRequireMarriage`, `isSameGenderMarriageAllowedForPlayer`) | Honors global & per-player family rules before family-news reactions |
| `COOLDOWN_READ` | `RomanticExpansionAPI.isOnCooldown`, `getRemainingCooldown` | Read-only cooldown inspection |
| `EVENT_SUBSCRIPTION` | `ProposalSentEvent`, `ProposalRespondedEvent`, `MarriageChangedEvent`, `AffectionChangedEvent`, `RomanticEventTriggeredEvent`, `SharedUmbrellaRequestEvent`, `SharedUmbrellaEstablishedEvent` | All events verified present on both loaders; listener subscribes at `LOWEST` non-canceled |
| `CLIENT_UI_COORDINATION` | `CLIENT_SCREEN_CLASSES` (9 screens/states under `com.xiaoshi2022.mcaromanticexpansion.client.gui.*`) | Cleanly yields `ConversationCameraController` focus/camera on client screens or carry |

### Privacy, Payload Safety & Lifecycle Controls

- **Upstream `IRelationshipManager.isEngaged` Bug Guard**: Upstream `isEngaged(Player)` checks `isEngaged() || isMarried()` in MCA, which can misclassify NPC marriages. Conversations therefore checks `McaCompat.playerPartner(player)` first (`marriedToPlayer`, `engagedWithPlayer`, `marriedToVillager`, `engagedWithVillager`).
- **Private Items (`PrivateItemGuard`, `GiftTracker`)**: Love letters (`mcaromanticexpansion:love_letter`), concealed letter tags (`ConcealedLoveLetter`, `ReplyMessage`, `Written`+`Message`/`SenderUUID`/`RecipientUUID`), gift boxes (`mcaromanticexpansion:gift_box`, `HasGift`, `GiftMessage`, `GiftItemId`), player bouquets, engagement rings, and wedding rings are excluded from Conversations gift memory, commitment tracking, journal text, and speech parsing.
- **System Key Interception (`VillagerChatParser`)**: Denied key prefixes (`mcaromanticexpansion.`, `message.mcaromanticexpansion.`, `tooltip.mcaromanticexpansion.`, `event.mcaromanticexpansion.`, `command.mcaromanticexpansion.`, `hud.mcaromanticexpansion.`) and `ClickEvent` subtrees are bypassed untouched.
- **Per-(Player, Villager) Confidant Isolation (`RomanticExpansionBridgeSavedData`)**: Persists occurrences and confidants in `<world>/data/mcaconversations_romantic_bridge.dat` (bounded caps: `256` players, `64` confidants/player, `64` tx markers). Telling Villager A about an engagement or umbrella walk never informs Villager B (`uninformed_villager`). Listening vs advice preference, wedding follow-ups (`marriageOccurrence++` on genuine remarriage), and rainy-day umbrella recalls (`FOND` / `MISHAP`) stay scoped to that confidant and never enter public gossip.
- **Pre-existing Save Seeding**: Populated pre-2.0.3 marriages seed silently (`seeded = true`) with zero retroactive celebrations or duplicate rewards.

---

## 4. Authored Playable Dialogue

- **Topics (`src/content/topics/`, `"romantic_expansion": true`)**:
  - `romantic_engagement_and_vows` — Engagement news, bouquet reflection, listening vs advice preference, post-wedding follow-up by an earlier confidant, open post-wedding share, family news, and neutral separation support.
  - `romantic_shared_umbrella` — Confiding how a confirmed shared-umbrella walk went (fond memory vs funny mishap) and single-shot rainy-day recall by that confidant.
- **Social 2.0 Pack**: `data/mcaconversations/social_dialogues/12_romantic_expansion.json` (gated on `required_integrations: ["romantic_expansion"]`).
- **Locales**: `en_us`, `pt_br`, and `pt_pt` across `mcaconversations` and `mca_dialogue`, regenerated via `generateConversationContent` and `generateVoiceOverlays`.

---

## 5. Configuration (`[romantic_expansion]`)

| Scope & Key | Default | Values | Effect |
|---|---|---|---|
| **Common** `enabled` | `true` | `true` / `false` | Master bridge switch; `false` disables integration without affecting Romantic Expansion itself |
| **Common** `dialogueTopics` | `true` | `true` / `false` | Enables villager dialogue topics and `conversations_romantic_state` checks |
| **Common** `confidantMemory` | `true` | `true` / `false` | Enables private confidant disclosures, wedding follow-ups, and rainy-day umbrella recalls |
| **Common** `quietDuringPairedActivity` | `true` | `true` / `false` | Suppresses NPC proactive initiatives during shared umbrella or carry |
| **Common** `debugLogging` | `false` | `true` / `false` | Logs binding/reconciliation events without private letter text |
| **Client** `yieldHudAndCamera` | `true` | `true` / `false` | Yields Conversations cinematic camera/focus on Romantic Expansion GUIs or carry states |

---

## 6. Datapack Conditions, Actions, Context & Diagnostics

- **Condition**: `conversations_romantic_state` (`{"state": "<state>", "expected": true}`) — states: `available`, `engaged_to_player`, `married_to_player`, `recently_separated`, `had_bouquet`, `had_shared_umbrella`, `had_romantic_event`, `pregnant`, `confidant_knows_engagement`, `confidant_prefers_listen`, `confidant_prefers_advice`, `confidant_can_follow_up_wedding`, `confidant_knows_umbrella`, `confidant_umbrella_fond`, `confidant_umbrella_mishap`, `confidant_can_recall_rainy_umbrella`, `uninformed_villager`.
- **Action**: `conversations_romantic_record` (`{"action": "<action>"}`) — server-validated proximity/liveness actions: `confide_engagement`, `prefer_listen`, `prefer_advice`, `share_wedding_news`, `mark_wedding_followup`, `share_umbrella_fond`, `share_umbrella_mishap`, `mark_umbrella_rain_recall`, `confide_bouquet`, `confide_separation`, `share_family_news`.
- **Context Keys (`RomanticExpansionContextSource`)**: `romantic.present`, `romantic.engaged_to_player`, `romantic.married_to_player`, `romantic.separated_recently`, `romantic.partner_is_player`, `romantic.in_shared_umbrella`, `romantic.carrying`, `romantic.pregnant`, plus confidant-scoped `romantic.confidant_*` keys (`RomanticExpansionLifecycleTest`).
- **Template Variables**: `romantic_partner_name` (`ROMANTIC_PARTNER_NAME`), `romantic_gesture_kind` (`ROMANTIC_GESTURE_KIND`).
- **Commands**: `/conversations compat romantic status` (level `0`), `/conversations compat romantic probe` (level `2`), `/conversations compat namespace`, `/conversations client diagnose`.

---

## 7. Known Upstreams & Manual Live-Multiplayer Checklist *(Unexecuted in Automated Suite)*

- On Forge `1.0.6-1.20.1` vs NeoForge `1.1.5-1.21.1`, `IRelationshipManager.isEngaged` shares MCA's engagement/marriage flag behavior; Conversations reads authoritative MCA partner state directly so NPC marriages never masquerade as player engagements.
- Real-JAR probes (`romanticExpansionProbeTest`), static-link isolation (`NoExpansionStaticLinkTest`, `verifyApiJar`), content generation/lint checks, and NeoForge 1.21.1 headless `runServer` boot + `/conversations compat romantic status/probe` + `/reload` + shutdown checks executed and passed. Live 2–3 player GUI multiplayer sessions (and Forge live `runServer` with both optional expansions loaded simultaneously) remain unexecuted manual verification tests:
  1. Player A & B exchange bouquet -> verify private bouquet cooldown preserved and no premature commitment recorded.
  2. Propose, cancel via external listener or missing ring, reject/expire -> confirm zero confidant engagement topics unlock.
  3. Confirm engagement -> Player A confides in Villager C choosing **listen** vs **advice** -> verify uninvolved Villager D has zero private knowledge and never addresses Player A as spouse.
  4. Exchange rings & marry -> return to Villager C across dialogue styles (`CINEMATIC`, `RESPONSIVE`, `MINIMAL`, `MCA_ORIGINAL`, Chat Mode) for the character-consistent wedding follow-up.
  5. Share an umbrella in rain -> log story (fond vs mishap) with Villager C -> verify repeat suppression until the next rainy day episode.
  6. Separate/divorce -> verify romantic invitations and stale engagement follow-ups cancel immediately while remarriage to the same partner advances `marriageOccurrence` cleanly.
