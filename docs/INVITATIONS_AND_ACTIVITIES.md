# Journal, Invitations, Correspondence & Shared Activities

*(Available on **Forge `1.20.1` `2.0.0+`** and **NeoForge `1.21.1` `2.0.0+`**.)*

**MCA: Conversations `2.0.0+`** (expanded in **`2.1.2`–`2.1.3`**, Protocol **`13`**) expands villager life beyond dialogue menus into ongoing invitations, shared pastime and game adapters, long-distance letters from unloaded friends, a Living Social Journal with search/filtering/sorting and six-audience standing, and an epistemic information ledger — all backed by `data/mcaconversations_social_life.dat` (`SocialLifeSavedData`).

---

## The Social Journal (`J` or `/conversations journal`)

Press **`J`** (`key.mcaconversations.open_journal`, under category **MCA: Conversations**) or run `/conversations journal` (or `/conversations journal open <0..4>`) to open `SocialJournalScreen`. You can switch between the **5 tabs** (`1` People, `2` Invitations, `3` Letters, `4` Standing, `5` Summary), search People by name/profession/settlement, filter (**All**, **Friends**, **Family**, **In Memory**), sort (**Recent**, **Name**, **Relationship**), toggle personal **Quiet Nights**, and browse paginated entries with `<` / `>` (or `Left` / `Right` arrows). Server administrators can toggle the system via `[social20] enableSocialJournal = true`, and each player controls client UI visibility via `[journal] socialJournalEnabled = true`.

> [!NOTE]
> Both **MCA: Conversations `2.0.0+`** and **MCA: Quests** bind **`J`** by default. Hovering the Social Journal header plaque shows a keybind conflict hint whenever `J` is bound to another mod. Rebind either key in Options → Controls → Key Binds (or open the journal via `/conversations journal`).

### Strict privacy, organic disclosures, and restrained presentation

`SocialJournalService` and `OrganicSocialDirector` (`2.1.2+`) record only facts a villager actually shared with you (`DisclosedNpcNote`), synced in monotonic `requestId`-correlated three-collection pages within a measured `24,576`-byte wire cap:
- **No hidden meters or stats**: Relationships appear as natural prose labels (`stranger`, `acquaintance`, `neighbor`, `friend`, `close_friend`, `confidant`, `mentor`, `apprentice`, `business_associate`, `rival`, `adversary`, `family_member`, `romantic_partner`), never raw persuasion scores or hidden personality vectors. Hostile or negative-heart villagers demote positive roles so they never appear as friends.
- **Organic disclosures**: Talking about interests, dreams, family, or memories, exchanging gifts, and reaching relationship milestones (`friend`, `close_friend`, `confidant`, `engaged`, `married`) automatically record disclosed villager notes, bounded invitations, thank-you letters, login catch-up/family letters after 4+ days away, and condolence notes when a known contact dies — honoring quiet preferences and daily caps.
- **Disclosed information only**: Each villager entry displays their name, profession, last known settlement, shared memories, and **only** the personal interests, family details, or life ambitions they chose to disclose to you.
- **Six-audience Standing & Return Summaries**: The **Standing** tab presents live six-audience standing summaries (**Commons**, **Guild**, **Merchant**, **Guard**, **Civic**, **Faith**) derived from MCA village reputation, relationships, and installed companion mods with settlement context, while the **Summary** tab shows dismissible localized return-summary cards.
- **Deceased companions**: When a known villager passes permanently beyond the 14-day revival grace window, their journal note stays visible marked **`[In Memory]`** rather than disappearing abruptly or leaving broken invites behind.

---

## Invitations and commitments (`InvitationManager`)

Villagers can invite you to outings and appointments across **`14` `InvitationKind` types**:
`dinner`, `family_visit`, `wedding`, `apprenticeship_discussion`, `merchant_meeting`, `tavern_evening`, `fishing_trip`, `sunset_watch`, `campfire_gathering`, `workshop_tour`, `walk`, `ceremony`, `craft_commission`, and `private_talk`.

Each invitation progresses through `InvitationState` (`PENDING`, `ACCEPTED`, `POSTPONED`, `DECLINED`, `CANCELLED`, `EXPIRED`, `COMPLETED`, `MISSED_STRICT`) with explicit safeguards against punishing players for saying no:

| Outcome / Action | Effect | Notes |
|---|---|---|
| **Decline** (`DECLINED`) | **Zero penalty** | Saying no to an invitation never lowers trust, affection, or reliability |
| **Postpone** (`POSTPONED`) | **Zero penalty**; extends window by `+2` MC days (`+48,000` ticks) | Gives you breathing room when busy with building, mining, or quests |
| **Expire unaccepted** (`EXPIRED`) | **Zero penalty** | Casual or unaccepted invitations expire quietly once past their window or `expiryDay` |
| **Fulfill** (`COMPLETED`) | `+0.08F` `reliability` (`+0.04F` for casual), `+0.04F` `trust`, `+0.05F` `familiarity` | Emits `SocialEventType.COMMITMENT_FULFILLED` |
| **Cancel strict commitment in window** (`CANCELLED`) | `-0.02F` `reliability` | Applies only when `strictCommitment == true`, state was `ACCEPTED`, and `nowTick >= windowStartTick` |
| **Miss accepted strict commitment** (`MISSED_STRICT`) | `-0.04F` `reliability` | Applies only when an explicitly `ACCEPTED` `strictCommitment` passes `windowEndTick` or `expiryDay` |

### Managing invitations & multiplayer ownership checks

In the Social Journal's **Invitations** tab, you can **Accept**, **Postpone** (`+2` MC days), **Decline**, or **Cancel** an open invitation. `InvitationManager.respond(...)` and `SocialJournalActionC2SPacket` verify `participantIds().contains(player.getUUID())` and `state.isOpen()`, rejecting spoofed third-party acceptances, declines, cancellations, or replays. Custom invitation kinds registered via `InvitationTypeProvider` also run `canAccept(player, invitation)` before accepting.

---

## Shared activities and social games (`SocialActivityOrchestrator`)

Enabled by `[social20] enableSharedActivities = true`, villagers can join you in shared pastimes and turn-based games (up to `MAX_ACTIVE_SESSIONS = 128` concurrent sessions server-wide, timing out cleanly after `SESSION_IDLE_TIMEOUT_TICKS = 6,000` / 5 minutes of inactivity).

![Villager interaction card showing Rock Paper Scissors and shared dialogue mini-activity actions](/screenshots/docs/mca-conversations/villager-rock-paper-scissors-activity.webp "Interactive conversation activities and context-sensitive responses replace bare buttons.")

### 12 built-in shared activities (`BuiltInActivityKind`)

| Activity ID | Default Target Steps | Participants |
|---|---|---|
| `mcaconversations:sit_together` | `2` | `1`–`4` |
| `mcaconversations:share_meal` | `2` | `1`–`4` |
| `mcaconversations:short_walk` | `3` | `1`–`4` |
| `mcaconversations:campfire_chat` | `2` | `1`–`4` |
| `mcaconversations:visit_gathering_place` | `2` | `1`–`4` |
| `mcaconversations:watch_sun` | `2` | `1`–`4` |
| `mcaconversations:exchange_stories` | `3` | `1`–`4` |
| `mcaconversations:informal_celebration` | `3` | `1`–`4` |
| `mcaconversations:fishing` | `3` *(requires location)* | `1`–`4` |
| `mcaconversations:hunting_tracking` | `3` *(requires location)* | `1`–`4` |
| `mcaconversations:cooking` | `2` | `1`–`4` |
| `mcaconversations:tavern_drinks` | `2` | `1`–`4` |

### 2 built-in social game adapters (`SocialGameAdapter`)

Registered alongside the 12 built-in activity adapters on `SocialActivityOrchestrator` (`SocialExtensionRegistry`) for structured multi-step play and companion/API orchestration:

- **`mcaconversations:chess`** (`1`–`2` participants, `3` target steps): Turn-based move notation (`submitMove`) supporting resignation (`"resign"`).
- **`mcaconversations:dice`** (`1`–`4` participants, `2` target steps): Deterministic seeded roll (`1`–`6`) per session, step, and player UUID, announcing roll narration and winner on completion.
- Companion mods (such as **Heartstead**, which wires 6 outing adapters via `HeartsteadActivityAdapters`, or third-party add-ons implementing `SocialActivityAdapter` / `SocialGameAdapter`) can register and drive additional shared activities and games through `SocialExtensionRegistry`. Inspect registered adapters and live sessions via `/conversations social20 activities`.

### Anti-fabrication guarantee

`SocialActivityOrchestrator.finish(...)` records a `MemoryCategory.SHARED_ACTIVITY` memory (`0.68F` emotional significance, `0.65F` relationship relevance), grants warmth/trust/familiarity (`+0.08F` familiarity, `+0.06F` affection, `+0.04F` trust), and emits `SHARED_ACTIVITY_COMPLETED` **only** when `completedNormally && playerParticipated && progressSteps >= targetSteps`. Cancelled, timed-out, or zero-step sessions never fabricate shared memories. Active sessions tear down automatically on player logout or villager death/removal.

---

## Distant correspondence (`CorrespondenceManager`)

When you travel away from settlements, close friends and family can send letters to your Social Journal (`Letters` tab):

- **10 `LetterKind` categories**: `friendly_letter`, `family_update`, `invitation_letter`, `thank_you`, `professional_inquiry`, `distant_news`, `personal_announcement`, `reconnect_request`, `condolences`, and `congratulations`.
- **Unloaded friend support without forced chunk loads**: `composeForUnloadedFriend(...)` reads persisted `VillagerIdentitySavedData`, `RelationshipSavedData`, and `SocialMemoryService` directly when a player has been away at least `RECONNECT_ABSENCE_DAYS` (`5` MC days) from an eligible friend, close friend, family member, or familiar contact (`familiarity >= 0.35F`). Absences of `10+` days switch automatically to `reconnect_request`.
- **Anti-spam daily cap & delivery pacing**: Enforces `SocialBudgets.CORRESPONDENCE_PER_PLAYER_DAY_CAP` (`2` letters per player per MC day; also governed by `[social20] correspondenceDailyCap`), with a default delivery delay of `1,200` ticks (`60` seconds). If an external mail mod registers a `CorrespondenceDeliveryAdapter` that handles physical delivery (`handledPhysically == true`), Conversations delegates physical dispatch while tracking correspondence state.
- **Reading, attachments, and replying**: Viewing an unread letter in the Journal marks it read after a brief read dwell (`LETTER_MARK_READ`), optional item attachments can be claimed once (`LETTER_CLAIM_ATTACHMENT`), and sending a reply (`warm_thanks`) marks `playerReplyKey`, nudges `familiarity` (`+0.04F`) and `affection` (`+0.03F`), and records a verified `MEANINGFUL_CONVERSATION` memory.

---

## Epistemic information ledger (`InformationLedger`)

Enabled by `[social20] enableRumorPropagation = true`, the `InformationLedger` tracks what villagers know and **how reliably** they know it across **`8` `EpistemicLevel` reliability tiers**:

1. `PERSONALLY_WITNESSED`
2. `DIRECTLY_COMMUNICATED`
3. `OFFICIAL_ANNOUNCEMENT`
4. `RELIABLE_REPORT`
5. `SECONDHAND_ACCOUNT`
6. `RUMOR`
7. `PERSONAL_OPINION`
8. `UNCONFIRMED_SUSPICION`

### Privacy, settlement isolation, and reliability decay

- **Private records never leak**: Entries marked `privateRecord == true` are skipped during `propagateSweep` and omitted from public `InformationLedger.query(...)` calls unless querying a specific holder.
- **Settlement containment**: Entries carrying a `settlementId` do **not** propagate across sparse NPC edges into villagers from another settlement unless explicitly tagged `"dissemination": "regional"` or `"official_broadcast": "true"`.
- **Bounded epistemic degradation**: Every `200` ticks, `propagateSweep` shares up to `SocialBudgets.RUMOR_PROPAGATION_PER_SWEEP` (`8`) hops across active, non-dormant NPC edges with `familiarity >= 0.20F` (capped at `InformationRecord.MAX_HOLDERS_PER_RECORD`). First-hand and reliable tiers (`PERSONALLY_WITNESSED`, `DIRECTLY_COMMUNICATED`, `RELIABLE_REPORT`) step down to `SECONDHAND_ACCOUNT` (`×0.90F` reliability); `SECONDHAND_ACCOUNT` and `RUMOR` step down to `RUMOR` (`×0.85F`); `OFFICIAL_ANNOUNCEMENT` remains `OFFICIAL_ANNOUNCEMENT` (`×0.98F`), floored at `0.10F`. A rumor can never promote itself into first-hand witness fact.

---

## Related guides

- [Getting Started](GETTING_STARTED.md) — Keybinds and first 10 minutes
- [Living Histories, Gestures, and Bubbles](LIVING_HISTORIES.md) — Identities, hobbies, and 3-tier provenance-strict memory
- [Configuration](CONFIGURATION.md) — `[social20]` and `[journal]` settings
- [Public API & Events](PUBLIC_API.md) — `InvitationTypeProvider`, `SocialActivityAdapter`, `SocialGameAdapter`, and `CorrespondenceDeliveryAdapter`
