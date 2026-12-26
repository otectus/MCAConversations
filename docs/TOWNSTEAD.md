# Townstead integration

MCA: Conversations reads Townstead optionally and by reflection only; no Townstead class is linked at
compile time. This page covers who owns a villager's interaction when Townstead `0.8.x` is installed.
Topics, context fields and conditions are documented in [DATAPACK.md](../DATAPACK.md), and the
supported version range and dialogue-menu setting in [COMPATIBILITY.md](COMPATIBILITY.md).

## Installation kinds

At setup Conversations classifies what is installed, from class presence only:

| Kind | Meaning | Behaviour |
|---|---|---|
| `absent` | Townstead not loaded | Every villager is generic |
| `legacy` | `0.7.x`, no `api.v1` and no Persona classes | Legacy facade; no Personas exist, every villager is generic |
| `modern` | `api.v1` present (`0.8.0+`) | API v1 adapter plus exact-signature ownership probes |
| `broken` | Persona classes present but `api.v1` will not load, or the entry point fails to link | Nothing is bound and no villager is treated as generic |

Persona recognition stays on when `townsteadEnabled = false`: that switch turns off Townstead
*content* (topics, fields, conditions), but it does not turn off the check for whether a villager is
someone else's character.

## The interaction policy

One server-side decision (`compat/policy/InteractionPolicy`) answers, for a player and a villager,
whether Conversations may act generically. It is evaluated in this order:

1. The villager is gone, dead, in another level or read off the server thread: **defer**.
2. Townstead says the villager cannot talk (a transformed werewolf): **silent**.
3. Townstead absent or legacy: **generic**.
4. The villager joined the level this tick or has not ticked yet: **defer** (Townstead registers a
   Persona only after inserting its entity).
5. Recognition failed or is unbound on a modern install: **defer**.
6. A Persona: **native**.
7. A costume host: **native**. If the costume probe fails: **defer**.
8. A story is offered to this player or running with this villager: **native**. If the story probe fails: **defer**.
9. Otherwise: **generic**.

Only a generic decision allows follow-ups, public references to the villager, or effects. A
positive Persona reading is cached for 200 ticks. A negative reading, and every story reading, is
reused only within the game tick it was taken in. Joining or leaving a level clears what was read
about that villager.

## Where it is enforced

- **Opening and answering**: MCA's Chat page redirect, the native dialogue submission, graphical
  session start and the offer record all check the policy first. When a villager is owned, MCA's own
  page is left in place and nothing is recorded.
- **Typed chat and ambient speech**: the villager finder, greetings, group interjections and attention
  prompts skip owned villagers. Every queued line is checked again when it is delivered.
- **Live discussions**: the per-tick lifecycle sweep ends a graphical discussion, and with it the
  stationary hold, as soon as its villager stops being generic. A villager that is still loading is
  allowed through.
- **Village records**: gossip is not recorded about owned villagers, and stories about a loaded owned
  villager are not told. Chronicle publication and Conversations' own gift effects are skipped for
  owned villagers. Letters and invitations follow their own decision, below, which also covers
  villagers that are not loaded.
- **Names**: every displayed villager name goes through Townstead's per-player mask. Text anyone can read
  goes through its public mask. If a mask is unavailable or fails, a neutral "someone" is shown, never
  the raw name. A chat line is sent to bystanders only when the public mask leaves it unchanged.

## Client grants, Talk ownership, and screen lifecycle (protocol 9–13; hardened in 2.1.2)

The client never decides ownership. When MCA's interaction screen opens, `TalkOwnershipCoordinator`
opens a fresh host token and `TownsteadSpecialActionsClient.queryForNewOpen(...)` invalidates any
prior grant (including same-UUID reopens on the same tick) before sending `InteractionRouteQueryC2S`.
The server answers with `TownsteadSpecialActionsS2C`: a route for that exact villager (dimension,
UUID and entity id), with a request id, epoch, revision, generation and a time-to-live of at most
40 ticks. The answer carries no Persona or story information.

- **No first-frame flash or Talk race (`C01`/`C04`)**: While a route query is in flight on modern
  Townstead `0.8.x`, `TalkOwnershipCoordinator` withholds Conversations presentation, HUD hiding,
  and cinematic camera framing until a generic route is confirmed (never running `maybeAutoOpenDialogue`
  during `render()`). If `CINEMATIC` Talk is awaiting choices, it renders a non-interactive loading
  state. A villager's line without a question ends the wait and is shown as an answer; only a request
  with no reply at all turns into a localized retry prompt, and held opening inputs must release before any
  choice can arm or fire (`ConfirmationArming`).
- **Legacy Townstead `0.7.6` (`InteractScreenLegacyTalkMixin`)**: When Townstead is installed
  without `TownsteadConfig.isRpgDialogueEnabled()`, `MixinTargetPlugin` enables a narrow priority-900
  guard on `InteractScreen.buttonPressed` targeting both Forge MCA roots (`forge.net.mca` and
  `forge.net.conczin.mca`) to mirror MCA's `gui.button.talk` initialization when the player prefers
  `MCA: Conversations`, leaving `Townstead RPG` mode intact.
- **Scoped renewals & revocation floor (`C02`)**: Renewals for the same open host (`queryRenewal`)
  keep the live grant while maintaining a bounded 4-entry in-flight ring for slow links. An
  unsolicited revocation (`request == 0`) can never grant, validates epoch, dimension, incarnation,
  session, and revision, advances the revision floor even while a query is in flight, and
  permanently blocks delayed lower-revision replies. All state clears on disconnect or world change.
- **`RpgDialogueScreen` lifecycle & `F1` HUD (`C03`)**: `TownsteadRpgDialogueScreenMixin` (using
  SRG method aliases on Forge 1.20.1) binds pending generic transitions without ever taking over
  native Persona/story/costume screens, preserves same-villager utterance ledgers, guards digit
  shortcuts while Townstead's `DialogueLog` or an `EditBox` has focus, restricts `TownsteadClientV1`
  numbering overrides strictly to Conversations-granted generic screens, checks `selectChoice`'s
  boolean return, and restores pre-existing `F1` (`options.hideGui`) cleanly on close.
- **Child screen restoration (`C05`)**: `TownsteadDialogueGuiOverride` tracks the exact opened child
  screen via `ScreenEvent.Closing` and defers restoration via `Minecraft.tell(...)`, restoring the
  suspended parent only when connection, dimension, entity runtimeId **and** UUID, alive/range/
  `canTalk`, route, session, monotonic timeout, and absence of a replacement screen all verify.

## Letters and invitations

`compat/policy/CorrespondencePolicy.contact(server, sender, recipient)` is the one server-side decision
for correspondence and invitations. It answers allow, block or defer for a sender UUID, loaded or not,
and the actual recipient. It keeps three kinds of evidence apart:

| Evidence | Read from | Scope | Effect |
|---|---|---|---|
| Persona membership | `persona_registry`: `PersonaInstances.get(server).isPersona(uuid)` | global | a match blocks; a negative answer clears membership only |
| Story ownership | `story_candidate`: `StoryService.activeGivers(player)` for the online recipient | that recipient | a match blocks; a failed read defers |
| Costume evidence | a loaded costume host, through the interaction policy | loaded entity | a host blocks |

A loaded sender is decided by the interaction policy for that recipient (or with no viewer when the
recipient is offline, which then defers). For a sender that is not loaded:

1. Registry match: block. Registry unreadable or off the server thread: defer.
2. The sender was discarded while loaded and has not been seen since: defer (see below).
3. Recipient offline: defer until they are online. The story read needs the player, and one player's
   answer is never reused for another.
4. The sender is in the recipient's `activeGivers`: block. The read failed: defer.
5. Townstead attaches story offers by conditions on the live villager, so an empty `activeGivers` is not
   proof of no offer. The sender is allowed only when the `stories` system is verifiably off; otherwise
   it defers until the sender is loaded and the full check can run.

Absent Townstead and the 0.7.x facade always allow, as before 2.0.3. A modern installation whose
binding broke never uses that answer: anything it cannot read defers.

**Where it is asked.** At composition, before a physical carrier (`CorrespondenceDeliveryAdapter`) is
handed the letter; per participant when an invitation is issued; at every delivery pass; before a
reply or a late-letter answer changes anything; before an invitation is accepted or completed; and
when a strict invitation expires (a participant the issuer may not deal with is not penalised, and with
none left the expiry is neutral). A letter that is refused or deferred at composition is not stored,
spends no daily slot and reaches no carrier. A letter already in transit stays in transit, unchanged,
and is asked about again on the next delivery pass (once a second), so it arrives once the evidence
allows: after its recipient logs in, after a failed lookup recovers, or after a Persona is dismissed.
It is never duplicated. A carrier is told only this mod's subject key, never free text.

**What the journal is sent.** Saved letters are never rewritten. The sender label is the reader's
masked stored name only when Persona membership is a confirmed no; otherwise it is the neutral
"someone". Subjects and bodies that are this mod's own keys pass unchanged. Free text (older records,
other producers) is masked for the reader and replaced by a neutral "A letter" / withheld body when
the sender is hidden or masking fails; the settlement is masked or dropped. Tokens never leave the
server. An invitation whose issuer is blocked for this reader is not shown, and its settlement is
masked. On an installation that can have Personas, return-summary cards skip letters still in transit;
they always skip any whose sender is hidden. Attachments
on an existing letter stay claimable once, by their recipient.

**Costume hosts.** `WildCostume.revert` turns a villager into a costumed mob under a new UUID and
discards the villager entity. The old UUID is neither gone nor an ordinary absent friend, and its
costume tag lives on the mob, which is unreadable while unloaded. So an MCA villager discarded while
a modern Townstead is installed is recorded in the persistent state (`villager_presence`), and its mail
waits until it is seen again under its own UUID, when the record is cleared. A loaded host is
protected through the interaction policy, independently.

## Gift relief

Traced on MCA 7.7.1 and Townstead 0.8.2 (Forge), with the same event shape on 0.8.0, both 0.8.1 builds
and 0.8.2 NeoForge:

1. MCA `BreedableRelationship.acceptGift` checks that the villager's inventory has room, sends MCA's own
   response line, adds gift saturation, changes mood and hearts, and moves `stack.split(1)` into the
   villager's inventory with `SimpleContainer.addItem`. There the item merges with any identical stack
   already held, and its origin is lost.
2. `mixin/BreedableRelationshipMixin` runs just before that split and calls `GiftTracker.recordAcceptedGift`.
   For a villager the interaction policy allows, that credits contact (recognition only), settles a
   `gift_tag_received` promise, and, when states or templates are enabled, records the last gift and sets
   the player-scoped `grateful` state (and `smitten` for an eligible adult). These are the ordinary thanks for an accepted gift and stay.
3. `GiftNeedObservation.onAccepted` is where donor relief would start. It returns at once, because
   `donorReliefProvable()` is false, so the one-tick reread and the refuel correlation never run.
4. Townstead consumes from the villager's inventory in its own tasks: `RefuelTask`, `HydrateYoungTask`
   and `CareForYoungTask` (a parent feeding a child), serving plates, hangout drinks, thermal supply,
   and vanilla eating on the villager through Townstead's `VillagerEatSafetyMixin`. `VillagerConsumptionManager` posts `VillagerRefueledEvent`
   for the entity that ate (the child, when a child is fed), with the item and before/after needs, but
   no giver and no gift identity.

So nothing can say who helped. A later improvement, even of the same item one tick later, may be a
scheduled meal, another player's identical gift, an older stack, or passive recovery. The relief
memories `mcaconversations.gift.relieved_hunger`, `.relieved_thirst` and `.helped_recovery` and the
grateful reaction tied to them are never written; no bundled dialogue or datapack reads them. If proof
ever exists, attribution still requires one donor's gift of that exact item awaiting on the villager
that ate, inside 200 ticks, with a real rise: identical gifts from two donors, unrelated meals and a
child fed from the recipient's inventory credit nobody.

## Diagnostics

`/conversations compat townstead status` reports the installation kind, ownership probe binding, event
subscriptions, capabilities withdrawn after a linkage failure, and generic routes refused by reason. For
an owned villager, `topics`, `snapshot` and `explain` report only that generic topics are withheld.

## Effects and promises

Every effect Conversations commits itself is checked again at the moment it is committed
(`compat/policy/EffectGuard`): affection, a reply's settlement, expressions and reactions, and promise
settlement on a gift, a meeting or a quest outcome. A villager Townstead owns receives none of them.

A promise's deadline does not run while Townstead owns the villager. When a player's meeting with the
villager is withheld, each running promise between them is paused with the days it had left. When they
next meet generically, the promise resumes with that many days counted from then, before anything is
judged. A villager that stays Townstead's keeps the player's promises outstanding, and none is ever
broken.

## Persistent state

`data/mcaconversations_townstead_state.dat` in the overworld (`compat/state/`) holds three bounded
collections:

| Collection | Holds | Cap |
|---|---|---|
| `transitions` | the last baseline per partition (dimension, kind, subject, village, object) and a sequence that advances once per real change | 4,096 |
| `seen` | SHA-256 claims of announced events, kept for the gossip retention period, so a replayed Townstead callback is never told twice | 8,192 |
| `suspended` | paused promises: obligation, player, villager, dimension, days left, pause day | 4,096 |

Villagers discarded while loaded (see Letters and invitations) are `transitions` rows of kind
`villager_presence`; they share that cap, and one is removed when its villager is seen again.

It stores no Townstead data, names, story content or display text, and it loads without Townstead
installed. Removing Townstead does not reset it. Malformed rows are dropped and counted. A file
written by a newer format is kept unchanged and never rewritten. When a collection is full, new news
is skipped and a new pause is refused: a live entry is never evicted. A promise that cannot be paused
is left outstanding, not judged. The status command prints the counts.

## Needs and features

`compat/NeedSample` reads each need as one of known-and-enabled, disabled, unavailable or malformed,
with its source and the Townstead generation it was read in. Only a known, enabled reading supports a
claim, and two readings are compared only when both came from the same source, scale and generation.
`compat/FeatureGate` answers allow, off, unknown or unsupported for a world system, a capability or a
need. The answer is unknown when the Switchboard cannot be read or a capability was withdrawn, and a
legacy install with no Switchboard keeps its defaults. Care prompts and gift-relief comparisons use
both.

## Binding health

`TownsteadBridge.bindingHealth` is an immutable snapshot of:

- the declared, resolved and usable capabilities;
- capabilities withdrawn after a permanent failure;
- the last event subscription pass;
- each failing call site, with its exception class (never the message), count and first tick.

The status command prints it.

## Not covered

- No inspected Townstead build provides an authoritative relief proof, so donor-specific relief stays
  disabled.
- `persona_registry` and `story_candidate` are exact-signature reads of Townstead internals
  (`PersonaInstances`, `StoryService`), isolated in the v1 adapter. Townstead's public API v1 has no
  UUID protection lookup on 0.8.0 to 0.8.3. A failure withdraws the capability, and the decision defers.
- With the `stories` system on, a letter or invitation from a villager that is not loaded waits until
  that villager is loaded: a story offer can only be read on the live villager.
- A villager discarded for some reason other than a costume revert (a conversion, a command) also
  waits; if it never returns, its mail stays in transit, kept but undelivered.
- A physical carrier that already took a letter cannot be recalled; only the journal copy is held.
- Nothing here has been run in a game; the decision and its call sites are unit-tested.
