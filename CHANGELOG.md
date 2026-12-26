# Changelog

All notable changes to this project will be documented in this file. Format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/); versions follow SemVer.

## [2.1.4] - December 25th, 2026

### Added

- **Style-Independent Dialogue Settings, Native Recovery & Client Controls (`ConversationSettingsKeybind`, `NativeSettingsOverlay`, `ConversationsClientSettingsScreen`, `PresentationSettings`, `ClientDiagnosticsCommand`, `McaConversationsConfig`):**
  - Added a rebindable **Conversation Settings** keybind (`F9` by default under `Options -> Controls -> Key Binds -> MCA: Conversations`) that opens `ConversationsClientSettingsScreen` outside dialogue or from any active presentation style (`CINEMATIC`, `RESPONSIVE`, `MINIMAL`, or `MCA_ORIGINAL`) while respecting chat, text inputs, and active menus and preserving NeoForge 1.21.1's single-pass screen blur pipeline.
  - Added an unobtrusive, collision-avoiding **Settings** button and `P` in-place settings overlay (`NativeSettingsOverlay`, controlled by `[display] showNativeSettingsButton = true`) on native `MCA_ORIGINAL` `InteractScreen`s without replacing native MCA rendering or hiding the HUD, a one-click **Restore Cinematic** recovery button in `ConversationsClientSettingsScreen`, and player-facing local `/conversations client [help|settings|style <cinematic|current|minimal|mca_original|restore>|menu <conversations|townstead>]` commands (no operator permission required and never forwarded to servers).
  - Added player-accessible `/conversations quiet [status|dnd on|off|nights on|off]` and `/conversations attention status` commands (permission level `0`, self-only) for inspecting and controlling unsolicited villager speech and quiet hours, plus zero-PII source, purpose, canonical speaker, and delivery commit/drop trace fields in `InitiativeGate`.

- **Playable Shared Activities, Games & Invitations (`SharedActivityService`, `SocialActivityOrchestrator`, `InvitationManager`, `ActivityCommand`, `SocialJournalScreen`, `CinematicMenuModel`):**
  - Accepted invitations can now be kept: meet the villager and begin from the Social Journal, the chat button, the Cinematic menu, or `/conversations activity begin`. Finishing the activity completes the invitation once; stopping early costs nothing.
  - Chess and dice can be started from a nearby villager's journal page or `/conversations activity play chess|dice`, each once per villager and day. Chess now has an even chance of either side winning.
  - With Heartstead active, dinners, fishing trips, walks, and sunset watches start the matching Heartstead outing when available.
- **Performances Villagers Remember (`EffectiveInstrumentsBridge`):**
  - Villagers near a mobile Effective Instruments performance now react to it and remember it, more strongly beside a lit campfire.
- **Talk Diagnostics (`TalkCommand`, `ClientDiagnosticsCommand`):** Operators can use `/conversations talk status` and `/conversations talk inspect <villager>` to see whether the server can open conversations and what became of recent requests. `/conversations client diagnose` now lists the mod versions and how the last attempt to talk ended.

### Changed

- **MCA Reborn & Townstead Versions (`gradle.properties`, `build.yml`):** Built on MCA Reborn `7.7.7+1.20.1` (Forge) and `7.8.6+1.21.1` (NeoForge), and checked with Townstead `0.8.3` on both. Every build now also checks Townstead `0.8.3`, `0.8.2` and `0.7.6` from their published files.
- **Heartstead Invitation Frequency (`McaConversationsConfig`, `OrganicSocialDirector`):**
  - `[heartstead] autonomousFrequencyScale` now scales how often villagers offer invitations while Heartstead is active (`0.0` stops them), and the four `debugLogging` options that did nothing now log.
- **Unified Presentation Persistence & Targeted Commitment Prompt Clarity (`PresentationSettings`, `DynamicHub`, `LineVoice`, `src/content/professions/`):**
  - Unified all dialogue style and menu-host writes (`MCA: Conversations` vs `Townstead RPG`) through `PresentationSettings` (`UpdateResult` with automatic rollback if config persistence fails): explicitly choosing a custom card style clears a conflicting legacy `numberedResponses = false` override coherently, choosing `MCA_ORIGINAL` selects the explicit enum without forcing a permanent legacy override, and **Reset to recommended** preserves unrelated menu-host, TTS, expression, and HUD preferences.
  - Replaced generic `"Something on your mind?"` passive-notice hub entries with readable domain-specific `ASK` prompts gated on live unresolved episodes, routed typed `"what's on your mind?"` to active notice follow-ups first, added bounded per-recipient cross-NPC variant anti-repetition in `LineVoice`, and clarified required supply items and day deadlines across `6` profession commitment choices (`mca_guard`, `mca_mercenary`, `mca_outlaw`, `minecraft_librarian`, `minecraft_none`, `vampirism_vampire_expert`) in `en_us`, `pt_br`, and `pt_pt`.

### Fixed

- The Social Journal now finds earlier disclosures by player UUID even if the old archive list lost the entry. Large servers can rotate more than 2,305 players through the journal without losing anyone's history.
- Talk explains when an automatic opening is missing or broken. Once the pack is repaired, players can ask again from the same screen.
- Restored the two Romantic Expansion and two Social Expansion conversations. All 57 bundled social topics now load. Invalid packs report the offending field or reference, and a rejected dialogue reload leaves the previous conversations available.
- Reloading dialogue closes outdated choices. Courtship checks age, family, attraction and existing relationships again before applying a reply. Sincere romantic replies can now build interest. Named Lantern scenes follow the recorded cast and succession.
- Old game controls can no longer stop a later activity or replay a move. Resigning on the last turn awards nothing. A full server leaves existing games running and explains why another cannot start.
- Social dialogue reward cooldowns survive restarts. Talk diagnostics start fresh with each server.

- **"Retry conversation" That Never Went Away (`TalkOwnershipCoordinator`, `TalkOpening`, `CinematicMenuModel`):**
  - A villager who is busy, tired or fed up answers Talk with a line and offers no choices. The dialogue menu ignored that line, waited two seconds and showed only **Retry conversation**, every time you tried. It now shows what the villager said, with **Talk again** and **Close**. The other dialogue styles get MCA's own menu back instead of a line above an empty screen.
  - A request that nobody answers is now explained in the same window: the character will not talk, is gone, has no dialogue in MCA, the server's dialogue data is missing, or something failed on the server. Before, each of these ended in the same **Retry conversation**.
  - An answer that arrives after the wait has ended now opens the conversation instead of being thrown away, and the menu says whether a request got no answer, was never sent, or could not be sent because the villager's menu has no Talk option.
  - Automatic opening waits up to three seconds for MCA's Talk button instead of using up its only attempt on a menu that is still loading. A Talk request is counted when MCA's network message really leaves the client, not when its button was pressed.
- **Outlaw Greetings for Everyone (`MobCompatRootDialogue`):** The greetings meant for outlaws and other characters bridged by MCA: Mob Compatibility were chosen for almost every ordinary villager, with or without that mod, and crowded out MCA's own openings. Ordinary villagers greet you the way MCA intends again, which often means they say hello and wait for your greeting before the main menu appears.
- **Answers on MCA `7.8.6` (`McaHandles`, `InteractionDialogueMessageMixin`):** MCA `7.8.6` accepts an answer only to a question the villager has asked. Conversations now asks its questions through MCA, so its menus stay answerable, and it no longer lets an answer through that MCA would refuse.
- **Villagers Without an Age (`McaCompat`):** A grown villager to whom MCA has not assigned an age, such as one summoned with extra data on MCA `7.7` or older, now counts as an adult instead of being offered no topics.
- **Social Time After Time Changes & Empty Servers (`SocialClockGovernor`, `SocialClockSavedData`, `WorldClock`):**
  - Setting the time back no longer stops village news, letters, moods, and other daily social updates until the old day is reached again. Affected worlds recover on their own.
  - Dates players are shown, invitations, and time-away checks now follow the world calendar, so letters from friends arrive again on servers that often stand empty, and daily limits can no longer be passed by mixing two day counts.
- **Repeatable Conversation Rewards (`SocialDialogueRunner`):**
  - Each reply in a multi-turn conversation now changes a relationship only the first time, so using **Back** or reopening the topic cannot repeat its effects.
- **Heartstead Chat After an Old Conversation (`ChatModeSession`, `ChatModeDispatcher`):**
  - A past conversation no longer keeps Heartstead's villager chat quiet after the chat follow-up window has ended.
- **Integration Status & Documentation (`FutureSocialContracts`, `DATAPACK.md`, `docs/`):**
  - `/conversations social20` diagnostics no longer report an MCA: Activities provider that is not installed.
  - Corrected the social dialogue field names in the datapack guide, the version and protocol tables, and the MCA versions that work with Townstead `0.8.2` (`7.7.5+1.20.1`; `7.8.3+1.21.1` or `7.8.4+1.21.1`). Removed the claim that villagers hold mediation meals, which was never available.
- **Dialogue Session, Camera & HUD Release on Recovery Transitions (`ConversationsClientSettingsScreen`, `InteractScreenChoiceMixin`, `CinematicDialogueGui`):**
  - Closing an active dialogue into the full settings screen or switching effective dialogue style/menu host mid-session now cleanly releases active conversation holds, cinematic camera framing, Shoulder Surfing temporary first-person state, and HUD suppression while preserving pre-existing `F1` visibility and re-arming held-input guards (`StyleRecoveryTest`).
- **Proactive Greeting Crowd Arbitration, Hysteresis & Pre-Emission Delivery Revalidation (`GreetOnApproach`, `InitiativePlanner`, `InitiativeGate`, `ChatDelivery`, `DeliveryIntent`, `ChatModeScheduler`, `ChatModeDispatcher`):**
  - Unified `GreetOnApproach` onto `CanonicalActorIds` and the shared `InitiativeGate` cooldown, aborted immediately on failed reservation tokens, added `+2.5`-block exit-radius hysteresis (`scanEdgesWithHysteresis`) so pacing across an approach boundary cannot trigger greeting bursts, synchronized pair and recipient reservations atomically in `InitiativePlanner`, invoked drop cleanup on `ChatModeScheduler` cancellations, deferred `ChatModeDispatcher.proactiveGreet` sticky-partner mutations until actual delivery, and revalidated `DeliveryIntent` gates in `ChatDelivery` before `sendSystemMessage` so stale, replaced, out-of-range, or newly quieted queued lines never visibly speak or spend cooldowns (`InitiativeDeliveryTest`, `GreetOnApproachTest`).
- **Social Journal Disabled/Unavailable States, Keybind Conflict Indicator & Canonical Upgrade Merge (`SocialJournalScreen`, `SocialJournalActionC2SPacket`, `SocialJournalService`):**
  - Distinguished server-disabled (`[social20] enableSocialJournal = false`), client-disabled (`[journal] socialJournalEnabled = false`), and sync-unavailable Social Journal states from the `"You haven't gotten to know any villagers yet"` empty message, guarded `SocialJournalActionC2SPacket` `REQUEST_SYNC` when server-disabled, added a `[!]` keybind-conflict badge and tooltip in the journal header when `J` is shared with another mod (such as MCA: Quests), and verified canonical MobCompat proxy/character contact merging on legacy world upgrades (`SocialJournalRecoveryAndPaginationTest`).
- **Kingdom Affairs Modal Rendering Exclusivity, Input Isolation & Responsive Layout (`CompactKingdomsOverlay`, `CompactKingdomsLayout`, `InteractScreenChoiceMixin`, `InteractScreenChoiceEvents`, `InteractScreenChoiceHost`, `ClientDynamicAudienceState`, `CinematicDialogueGui`):**
  - Resolved the MCA villager interaction conflict where opening **Kingdom Affairs** left underlying MCA dialogue options, text (`DialogueChoiceRenderer` / MCA popups), widgets, tooltips, and controls painting over the panel and intercepting input; when Kingdom Affairs is open, `InteractScreenChoiceMixin` now cancels underlying `InteractScreen.render` at `HEAD`, clears hover/focus state, and renders `CompactKingdomsOverlay.renderExclusiveModal(...)` exclusively with a dimmed scrim and `GuiGraphics.flush()` framing.
  - Added `EventPriority.HIGH` `ScreenEvent` interception (`MouseButtonPressed`, `MouseScrolled`, `KeyPressed`, `KeyReleased`, `CharacterTyped`, `MouseButtonReleased`, `MouseDragged`) paired with direct mixin interception so clicks, scrolling, numeric shortcuts (`1`–`9` / numpad), utility shortcuts (`H`/`P`/`Space`), and inline text input (including in `CinematicDialogueGui`) never leak into underlying MCA dialogue or widgets, and closing via `Escape` or `X` restores the previous `InteractScreen` cleanly without duplicating widgets.
  - Added the pure `CompactKingdomsLayout` responsive layout engine (scissored scrollable speaker/status and options viewports, active-tab auto-scroll and clamping, `subtitle`/`badgeText`/disabled-reason rendering with post-scissor tooltips, collision-avoiding closed trigger placement against existing `InteractScreen` widgets), restored Kingdom Affairs trigger availability in `MCA_ORIGINAL` style and the native-overlay render path, preserved parent `InteractScreen` sessions across specialist handoffs (`WarRoomV2Screen` / `KingdomActionsScreen`), allowed equal-revision read-only `CHECK` status updates without clearing typed input, added `gui.mcaconversations.kingdoms.empty_category` across `en_us`/`pt_br`/`pt_pt`, and added unit (`CompactKingdomsOverlayTest`) and live packaged-client regression coverage.
- **MCA: Kingdoms Dynamic Governance & Realm Dialogue Localization Defense (`AudienceTextSanitizer`, `CinematicLabelResolver`, `ClientDynamicAudienceState`, `KingdomsCinematicExtension`, `CompactKingdomsOverlay`, `DynamicAudienceChatRouter`, `RealmDialogue`):**
  - Added side-safe `AudienceTextSanitizer` across cinematic dialogue, the compact Kingdom Affairs overlay, private governance chat routing, and `RealmDialogue` so standalone or embedded raw translation keys (such as `I'm afraid that won't work just yet—realm.mcakingdoms.petition.refused.no_hardship`, even when paired with older MCA: Kingdoms builds) resolve into natural, localized dialogue without exposing raw keys, ledger prefixes, or formatting errors on free text containing `%`.
  - Localized previously hardcoded dynamic governance input hints (`gui.mcaconversations.kingdoms.input_hint`, `gui.mcaconversations.kingdoms.input_short`) across `en_us`, `pt_br`, and `pt_pt`.
- **Social Journal Ambitions, Shared Recipe Notes & Dedicated-Server Fallbacks (`SocialActivityOrchestrator`, `RecipeNote`, `SocialJournalScreen`, `AudienceNames`, `MobCompatSurrenderDirector`, `TemplateContextFactory`, `en_us`, `pt_br`, `pt_pt`):**
  - Added all `13` missing `mcaconversations.ambition.*` translations for `AmbitionKind` across `en_us`, `pt_br`, and `pt_pt` (`2,005` validated base keys per locale).
  - Fixed cooking and shared-meal activities emitting `mcaconversations.recipe_note.*` instead of `mcaconversations.activity.recipe_note.*` and added automatic legacy NBT key normalization in `RecipeNote` so existing saves display localized recipe notes cleanly.
  - Hardened `SocialJournalScreen` (`localizeComponent` / `localizeOrFormat`) so missing keys never render raw, and added English fallbacks to `AudienceNames.neutral()`, `MobCompatSurrenderDirector`, and `TemplateContextFactory` profession tiers so dedicated-server text resolution never leaks raw translation keys.
  - Added automated regression validation in `LocalizationAuditTest` and `ClientDynamicAudienceStateTest`.

## [2.1.3] - December 23rd, 2026

### Fixed

- **Townstead Villager Animation Bridge Integration (`TownsteadAnimationBridgeMixin`, `TownsteadPoseRoute`):**
  - Fixed `TownsteadAnimationBridgeMixin` missing Townstead's 9-argument `McaAnimationBridge.apply(...)` implementation because Sponge Mixin's single-match `method = "apply"` selector stopped at the 7-argument wrapper; updated the bridge hooks to multi-match `apply*`.
  - Added a post-`BendStateRegistry.clearEntity(UUID)` pre-sources snapshot hook and updated `TownsteadPoseRoute` verification to recognize Townstead `0.8.2`'s `clearStaleBend`/`clearRigResidue` layout so villager conversation gestures yield cleanly to Townstead's own poses on Townstead `0.7.7`–`0.8.2`.
- **MCA Reborn & Townstead Mixin Signature Hardening (`MixinTargetPlugin`, `DialoguesMixin`, `TownsteadRpgDialogueScreenMixin`, and `@Pseudo` MCA/Townstead mixins):**
  - Tightened `MixinTargetPlugin.followShape` to fail closed on non-void instance `followPlayer` overloads, tightened `hasButtonPressedMethod` to require a unique non-static `void` single-object-argument method, and made legacy Townstead `InteractScreenLegacyTalkMixin` gating fail closed when target class bytes cannot be read.
  - Pinned `DialoguesMixin`'s `apply` hooks to the concrete `apply(Map, ResourceManager, ProfilerFiller)V` descriptor so Mixin cannot match `javac`'s synthetic `apply(Object, ...)V` bridge method.
  - Added `@Final` to `TownsteadRpgDialogueScreenMixin`'s `villagerUUID` shadow to match Townstead's `final` field, and qualified vanilla/JDK-typed MCA and Townstead mixin selectors with exact JVM descriptors to prevent overload-driven `InvalidInjectionException` failures.

## [2.1.2] - December 23rd, 2026

### Added

- **Social Journal Search, Filters, Sorting, Organic Disclosures & Six-Audience Standing (`SocialJournalScreen`, `SocialJournalService`, `OrganicSocialDirector`, `SixAudienceStandingResolver`, `ReturnSummaryService`, Protocol `13`):**
  - Added live **People** search, filters (**All**, **Friends**, **Family**, **In Memory**), sorting (**Recent**, **Name**, **Relationship**), letter read-dwell marking, invitation cancellation, per-player **Quiet Nights** toggle, keybind conflict hints, and server-side `[social20] enableSocialJournal` configuration (`McaConversationsConfig`).
  - Added organic journal progression (`OrganicSocialDirector`): talking about interests, dreams, family, or memories, exchanging gifts, and reaching relationship milestones (`friend`, `close_friend`, `confidant`, `engaged`, `married`) organically record disclosed notes, bounded friend invitations, thank-you letters, login catch-up/family letters after 4+ days away, and condolence notes when a known contact dies — honoring quiet preferences and daily caps.
  - Added live six-audience standing summaries (**Commons**, **Guild**, **Merchant**, **Guard**, **Civic**, **Faith**) derived from MCA village reputation, relationships, and installed companion mods with settlement context, plus localized return-summary cards replacing hardcoded English prose.
- **MCA: Kingdoms `0.6.2+` Espionage, War Room & Overhead Governance Signals (`KingdomAudienceBridge`, `KingdomsCinematicExtension`, `CompactKingdomsOverlay`, `DynamicAudienceChatRouter`, `AttentionProviders`, `KingdomsSocialBridge`):**
  - Added the **Espionage** sidebar category (expanded `224×32` `kingdoms_icons.png`), a **Consult War Room Map** handoff shortcut, a **Kingdom & Civic** section in the Villager Info Drawer (`Realm / Culture`, `Homeland`, `Civic Office`, `Settlement`), scrollable category tabs and option lists in `CompactKingdomsOverlay`, two-digit (`1`–`99`) and Espionage EN/PT chat intent routing, `CinematicCategorySpec.hasBadge`, and live `CivicCouncilDebateSpi` / `WarfareStatusSpi` registration.
  - Added overhead governance attention prompts (`conversation_attention/kingdoms_audience.json`) for waiting court petitions, sealed office offers, council and covert briefings, and unclaimed job rewards.
- **Expanded Profession Work Scenes & European Portuguese (`pt_pt`) Voice Overlays (`src/content/professions/`, `VoiceFamilyCompiler`):**
  - Expanded 36 vanilla, MCA, and modded profession packs with 61 interactive follow-up response scenes (`active`, `blocked`, `succeeded`, `failed`), clearer supply-item and deadline commitment prompts, and aligned supply/problem phrasing.
  - Added European Portuguese (`pt_pt.json`) personality voice overlays across all 21 `mca_dialogue_*` namespaces.
- **Opt-In Client Dialogue Tracing & Extended Diagnostics (`DialogueTraceLog`, `ClientDiagnosticsCommand`, `Social20Command`):**
  - Added `/conversations client trace on|off|dump` (and JVM flag `-Dmcaconversations.diag.trace=true`) recording bounded, zero-PII state transitions for Talk ownership, route grants, `RpgDialogueScreen` binding, child-screen restoration, and Kingdoms audience handoffs.
  - Extended `/conversations client diagnose` with active Talk ownership host state, scoped route grant status (`openToken`, `highWater`, pending count), `RpgDialogueScreen` binding status, and suspended child-screen restore state.
  - Extended `/conversations journal inspect` with total page counts across notes, invitations, and letters plus measured serialized wire bytes against the 24,576-byte cap.
- **Localized Cinematic Loading & Journal Strings (`en_us`, `pt_br`, `pt_pt`):**
  - Added localized strings for cinematic Talk loading/retry, Social Journal search/filter/sort/quiet-hours/family/interest/standing labels, Kingdoms Espionage & War Room prompts, and promised-gift delivery reactions.

### Changed

- **Updated Sibling & MCA Reborn Compatibility Targets:**
  - Updated NeoForge dev runtime and probe fleet to **MCA Reborn `7.8.5+1.21.1`** (probing `7.7.13` through `7.8.5+1.21.1` via `META-INF/neoforge.mods.toml` version metadata instead of filename substrings) with optional fallback binding for MCA's expanded personality gate and village reputation lookup.
  - Updated compile-time sibling APIs to **MCA: Reputation `0.7.3`**, **MCA: Crime `1.0.6`**, and **MCA: Quests `2.0.6`** (paired with **MCA: Kingdoms `0.6.2`**).
- **Network Protocol `13`:** Upgraded from `11` (`2.1.0`) for request-correlated three-collection paginated/filterable `SocialJournalSyncS2CPacket` and settlement-aware localized `SocialRunecraftSyncS2CPacket`. Clients and servers must both update to `2.1.2`.

### Fixed

- **Promised Supply Gift Fulfillment (`CommitmentObserver`, `BreedableRelationshipMixin`, `GiftTracker`):**
  - Intercepted MCA's `giveGift` when holding an item you explicitly promised to bring that villager so everyday craft and supply items rejected by MCA's default gift registry (such as feathers, bone meal, sticks, planks, paper, torches, string, glass, quartz, and lanterns) fulfill the commitment and record gratitude cleanly while leaving MCA: Quests deliveries and gifts to other villagers unchanged.
- **Relationship Roles, Contact Credit & Interrupted Conversation Resume (`RelationshipService`, `Relationships`, `DynamicHub`, `InterruptedConversationCache`, `InitiativePlanner`, `SocialInitiativeEngine`):**
  - Fixed hostile/negative-heart villagers remaining labeled `Acquaintance` or `Friend` by promoting negative hearts/resentment to `Rival` / `Adversary` and demoting positive roles when hearts drop.
  - Credited MCA special-case gifts (rings, bouquets, cakes, divorce papers) and social villager commands (`trade`, `hire`, `adopt`, `apologize`, `divorce`, etc.) as journal contacts.
  - Surfaced interrupted conversations at the top of the dialogue hub within the game-tick resume window (expiring cleanly across clock/dimension resets), arbitrated competing proactive remarks, and bounded per-player initiative caches.
- **MCA Reborn `7.8.5+1.21.1` & Townstead `0.8.2` / `0.7.6` Interoperability (`TalkOwnershipCoordinator`, `InteractScreenLegacyTalkMixin`, `RpgDialogueHudCoordinator`, `TownsteadSpecialActionsClient`, `TownsteadDialogueGuiOverride`, `TownsteadRpgDialogueScreenMixin`, `McaBindingProbeTest`):**
  - **C01 / C04 — Eliminated Talk Ownership Race, First-Frame Menu Flash, and Held-Click Auto-Selection:** Coordinated Talk ownership in `TalkOwnershipCoordinator` so opening an MCA villager waits cleanly on the active host's scoped route decision before rendering Conversations presentation, hiding HUD, or activating cinematic camera; removed mid-render `maybeAutoOpenDialogue`; replaced clickable-before-ready loading cards with a non-interactive loading state transitioning to a localized retry prompt; and required opening right-click/key inputs to release before arming or selecting any dialogue choice (`ConfirmationArming`).
  - **Legacy Townstead `0.7.6` Support:** Added `InteractScreenLegacyTalkMixin` (priority `900`, applied by `MixinTargetPlugin` only when Townstead is installed without `TownsteadConfig.isRpgDialogueEnabled()`) to mirror MCA's `gui.button.talk` initialization cleanly when the player prefers MCA: Conversations, while leaving `Townstead RPG` mode and Townstead `0.8.2` untouched.
  - **C02 — Scoped Route Grants & Revocation Revision Floor:** Separated fresh-open queries (`queryForNewOpen`, always invalidating prior grants even for the same UUID on the same tick) from same-open renewals (`queryRenewal`, preserving live grants with a bounded 4-entry in-flight ring), bound grants and pending queries to `(connection, openToken, dimension, subject, runtimeId, epoch, revision)`, and enforced strict validation + monotonic revision-floor advancement on unsolicited revocations (`request == 0`) so delayed lower-revision replies can never resurrect a revoked route.
  - **C03 — Townstead `RpgDialogueScreen` Lifecycle, Input, Numbering Scope & Pre-Existing `F1` HUD Preservation (`TownsteadRpgDialogueScreenMixin`, `RpgDialogueHudCoordinator`, `TownsteadClientV1`, `ClientChoiceMessages`):** Fixed `RpgDialogueScreen` binding when route replies arrive mid-session (without ever taking over native Persona/story/costume screens), preserved same-villager utterance ledgers across handoffs, guarded digit shortcuts when Townstead's `DialogueLog` overlay or an `EditBox` has focus, scoped `TownsteadClientV1` choice numbering strictly to Conversations-granted generic screens, inspected the boolean result of `selectChoice`, and preserved pre-existing `F1` (`options.hideGui`) across window resizes and nested screens.
  - **C05 — Reliable Child Screen Restoration (`TownsteadDialogueGuiOverride`):** Replaced polling-only child-screen tracking with `ScreenEvent.Closing` + deferred `Minecraft.tell` restoration gated on exact tracked child screen, monotonic `System.nanoTime()` timeout, active connection and dimension, matching entity `runtimeId` **and** `UUID` (guarding against entity ID reuse), alive/range/`canTalk`/route/session checks, and zero replacement screen open in the meantime.
  - **J01 — NeoForge 1.21.1 Social Journal Blur Fix (`SocialJournalScreen`):** Called `super.renderBackground(...)` once before drawing the journal panel and suppressed duplicate `renderBackground()` invocation inside trailing `super.render(...)` so NeoForge 1.21.1's screen blur pass no longer blurs the Social Journal text and controls.
  - **J02 — Social Journal Pagination, Wire Byte Budget, Request Correlation & Server Guarding (`SocialJournalSyncS2CPacket`, `SocialJournalActionC2SPacket`, `SocialJournalService`, `ClientSocialSink`):** Paginated **People**, **Invitations**, and **Letters** within a real measured `FriendlyByteBuf` budget (`<= 24,576` bytes, `MAX_PAGES = 256`), protected against oversized entries without dropping other contacts, prioritized open invitations and unread letters ahead of older history, bumped `journalRevision` on `putInvitation`/`putLetter`/`onVillagerRemoved`, correlated solicited page switches by monotonic `requestId` and `System.nanoTime()`, preserved cursors across actions, isolated caches per active connection, and added per-player sync/vouch rate limiting and guarantor vouch target authorization.
  - **C06 — No Duplicate Native MCA Effects on Exceptions (`McaHandles`, `NativeGuiIntegration`, `InteractionDialogueMessageMixin`, `InteractionDialogueInitMessageMixin`):** Introduced tri-state `DispatchResult` (`NOT_DISPATCHED`, `COMPLETED`, `FAILED_AFTER_ENTRY`) and isolated post-processing so exceptions after entering MCA never fall through to replay native effects, always release `GuiStayScope`, and execute clean recovery.
  - **C07 — MCA: Kingdoms Dynamic Audience State & Specialist Handoffs (`ClientDynamicAudienceState`):** Bound dynamic audience state to active connection and authorized `(sessionId, villagerId)` with disconnect/world-change cleanup, made equal-revision packets idempotent (preserving `inputBuffer`), dropped closed-session packets, added a bounded 2-second deferred promotion slot for early-arriving pages, and deduplicated specialist screen handoffs.
- **Companion Mod, Portrait & Canonical Identity Fixes (`CanonicalActorIds`, `ConversationsQuestsCompat`, `BusyState`, `ConversationsEvents`, `HeartsteadClientBridge`, `CapitalsBinding`, `VampirismBinding`, `WerewolvesBinding`, `SpeakerPortraitRenderer`, `VillagerMessageSpeechMixin`, `CrimeCinematicBridge`, `QuestCinematicBridge`, `LivingHistoriesRegistrar`):**
  - Unified Social Journal, relationships, quest completion counts, combat/sleep/activity busy checks, and death/damage interruption hooks under MobCompat's canonical character UUID (`CanonicalActorIds`) so bridged actors no longer split records or miss combat damage on their visible native mob.
  - Updated `HeartsteadClientBridge` wear-part syncing to support both MCA `7.8.x` `PlayerModel` sleeves (`rightSleeve`/`leftSleeve`) and `7.7.x` `HumanoidModel` armwear (`rightArmwear`/`leftArmwear`).
  - Made `CapitalsBinding` fallback name helpers optional so MCA linkage drift never revokes `CapitalsCapability.NAMES`, fixed `Optional` capability unwrapping in `VampirismBinding` and `WerewolvesBinding`, raised `SpeakerPortraitRenderer` nameplate suppression to `EventPriority.HIGHEST`, aligned `VillagerMessageSpeechMixin` utterance sighting/sanitization while Townstead's `RpgDialogueScreen` is open, cleared client quest/crime cinematic caches on player respawn/clone, and aligned `LivingHistoriesRegistrar` session matching and world-clock day calculations.

## [2.1.0] - December 19th, 2026

### Added

- **MCA: Kingdoms 0.6.0 Conversational Governance Companion (`KingdomAudienceBridge`, `DynamicAudienceService`, `KingdomsCinematicExtension`, `CompactKingdomsOverlay`, `DynamicAudienceChatRouter`, protocol `11`):**
  - Added strict reflection-only `KingdomAudienceBridge` binding to `dev.otectus.mcakingdoms.api.conversation.KingdomAudienceApi` (`contractVersion == 1`, zero static Kingdoms links; degrades cleanly when Kingdoms is absent, older than 0.6.0, Standalone, or Living Realms is disabled).
  - Added protocol **`11`** packets (`DynamicAudiencePageS2C`, `DynamicAudienceSelectC2S`, `DynamicAudienceActionC2S`, `DynamicAudienceClearS2C`) with hard `<= 16 KiB` wire-budget enforcement (`fitBudget`), monotonic revision/session matching, opaque single-use choice handles, and single-viewer privacy.
  - Added conditional sidebar governance tabs (**Local Affairs**, **Politics**, **Diplomacy**, **Treasury**, **Justice**, **Defence**, sort orders `81`–`86`) with original `192×32` medieval sprite icons (`kingdoms_icons.png`) plus **Work** entries in `CINEMATIC` dialogue, and added the compact **Kingdom Affairs** overlay across `RESPONSIVE`, `MINIMAL`, and `MCA_ORIGINAL` styles without forcing a style or camera change.
  - Added reflective specialist handoffs to Kingdoms' `InteractionClient` and `WarRoomV2Screen` wrapped in `ClientChoiceMessages.registerChildScreen` so closing a specialist screen returns cleanly to the villager and refreshes live records.
  - Added EN and PT-BR/PT-PT natural governance intent routing in `DynamicAudienceChatRouter` for addressed private turns (bare `"yes"`/`"ok"`/`"sim"` never commits; requires explicit standalone option numbers matching the exact active `(sessionId, pageRevision, choiceHandle)`).
  - Added 7 authored `kingdom_audience`-gated branching topic packs (`kingdom_local_affairs`, `kingdom_politics_staffing`, `kingdom_public_concerns`, `kingdom_diplomacy`, `kingdom_treasury`, `kingdom_justice`, `kingdom_defence`), starter chat intents, and full EN / PT-BR / PT-PT translations.
  - Added client display-only `[kingdoms]` config toggles (`showKingdomsCategories`, `showKingdomsBadges`) in `mcaconversations-client.toml`.

### Changed

- **Cinematic SPI & Ecosystem Fixes (`CinematicMenuModel`, `CinematicDialogueGui`, `KingdomsSocialBridge`):**
  - Fixed `CinematicMenuModel` to honor `CinematicCategorySpec.hideWhenEmpty()`, carry `subtitle` and `disabledReason` into `OptionEntry.tooltipLines`, preserve clickability on enabled `highlighted` confirmation options (`OptionState.AVAILABLE` + `BadgeKind.READY_GOLD`), compute unread badges on custom categories, and deduplicate harvested native Kingdoms widgets strictly by proven identity instead of hiding unrelated `"court"` widgets.
  - Updated `CinematicDialogueGui` to preserve row focus by stable ID across refreshes, display live Kingdoms `speakerLine`/`statusLine`/inline input preview inside the dialogue box, and support bounded inline typing without confirming on Esc or focus loss.
  - Fixed `KingdomsSocialBridge.probe()` to probe `KingdomsPoliticsApi`, `KingdomsRealmsApi`, `KingdomAudienceApi`, `OrganizationApi`, and `NativeWarfareApi` independently and added runtime-aware `summarizePoliticalClimate(MinecraftServer)`.
  - Social contact memory is credited strictly after verified `APPLIED` outcomes (never on previews, hovers, backouts, refusals, or read-only checks).
- The network protocol is now **`11`** (upgraded from `10` for `DynamicAudience*` payloads), so clients and servers must both update to `2.1.0`.

## [2.0.4] - December 19th, 2026

### Added

- A new **Life here** wellbeing check-in for thirsty villagers, offered only while Townstead is actually simulating thirst.

### Changed

- **Comprehensive Dialogue Overhaul (EN / PT-BR / PT-PT):** Rewrote and polished conversational writing across all 37 profession packs, 72 branching topic packs, 6 personality voice families, 21 personality overlays (`mca_dialogue_*`), all 1,002 MCA: Mob Compatibility dialogue/chat-mode entries (12 archetypes, 11 specialized roles, surrender/redemption/betrayal/witness/outlaw-gossip pools), category prompts/labels, Social 2.0 dialogues, letters, journal notes, justice responses, and chronicles to sound natural, conversational, and expressive while preserving distinct character voices, placeholder parity, and emotion-tag sidecars.
- Redrew all 160 Cinematic icons, 8 status icons, and 15 conversation signals for clearer silhouettes at small GUI scales, with matching selection markers, navigation arrows, and scroll controls across dialogue menus and the Social Journal. Existing resource packs still work with the same texture paths and icon positions on the sprite sheets.
- Townstead's own characters now stay Townstead's. Authored characters (Personas), villagers offering or playing a Townstead story, and costumed villagers keep Townstead's dialogue. Conversations no longer greets them, chats with them, gossips about them, or writes letters and invitations from them, and it adds none of its own effects to gifts they receive. A conversation that is already open ends if one of these takes over the villager. A villager Conversations cannot read yet is left alone until it can.
- Villager names now follow Townstead's rules about who knows whom, so a character's family name you were never told stays hidden. Lines that would reveal it are no longer overheard by other players.
- Exhausted, collapsed or desperate villagers are spared small talk even when schedule respect is turned off. Unreadable or switched-off Townstead needs no longer read as healthy.
- Villagers no longer thank a specific player for "helping" after a meal that player's gift could not be shown to have provided.
- `/conversations compat townstead status` now shows what kind of Townstead install was found, which ownership checks are working, and how often conversations were withheld and why.
- Promises you made to a villager no longer run out while Townstead has taken that villager over. They pick up with the days they had left once you can talk to the villager normally again.
- Townstead village news is remembered across restarts, so a repeated Townstead event is never told twice.
- Letters already received from a villager Townstead now owns stay in your journal, but are shown as from "someone".
- Letters and invitations from villagers that aren't nearby now check Townstead's own list of its characters, so one that became a Townstead character while you were away doesn't write to you, even after a restart. Each letter is checked for you in particular, when it's written, when it arrives, and before you reply or accept, so a villager in a Townstead story with one player can still write to another. A letter that can't be checked yet waits and arrives later instead of being lost, sent twice or counted against the day's limit.
- While Townstead stories are switched on, a letter or invitation from a villager that isn't loaded waits until that villager is loaded again, since only then can Townstead say whether it is offering you a story.
- Older letters from a hidden sender keep their attachments, but any name in the subject, text or place is no longer sent to your journal.
- **Social Journal Recovery, Population & Scalability**: Ordinary spoken conversations (GUI dialogue cards, classic MCA replies, Cinematic, and Chat Mode) and accepted gifts now always record Known Villagers on the server regardless of client journal UI toggles. Existing 2.0.2/2.0.3 saves automatically recover previously met villagers (including MCA-only fiancés/spouses) on login and lazy-retry unloaded entities without fake placeholders. Added deterministic ordering, revisioned count+UTF-8-byte-bounded pagination (`MAX_ENCODED_BYTES = 24,576`, surrogate-pair-safe clamping), post-filter invitation totals, durable per-player overflow archival (`mcaconversations_journal_<uuid>`) beyond 256 hot players, UUID-anchored client selection, loading/empty/unavailable+retry UI states, and viewer-scoped `AudienceNames` projection masking. Fixed day-0 first-meeting preservation, non-spoken `lastSpokenDay` handling, and relationship labels downgrading known/engaged villagers to `stranger`.
- **Actionable Village News & Crowd Coordination**: Eliminated the repeated *"You showed up right on time. A lot's happened since we last talked."* chorus. `STATE_CHANGE` notices now count against `maxInitiativesPerVillagerPlayerDay`, require a fresh actionable episode with a reachable follow-up route, persist per-player delivered revisions in `StateChangeNoticeLedger` (collapsing shared public village events across all witnesses onto one source key while preserving passive `MIND` follow-up in the menu), honor `enableSocialInitiative`, quiet preferences, and `ambientPlayerCooldownTicks` before crowd scans, rotate fair single-speaker selection, and reserve delivery slots atomically before scheduling.
- **MCA: Mob Compatibility 0.4.3 & Quests Interop (`C1–C5`)**: Extended `MobCompatBridge`/`MobCompatClassifier`/`MobCompatProfile` for 0.4.3 identity/actor/generation/civilian/quest-giver metadata, `RELEASED` resident handling, **Fantasy Knights & Factions** (`villagerpatrols`, 34 rows) and **Millager** (`millager`, 13 entity rows + 1 profession) with 19 sub-roles, explicit non-NPC exclusions, `fantasy_factions_ways` & `millager_watch` topics/voices/mannerisms/root greetings (EN/PT-BR/PT-PT), per-family config toggles (`fantasyFactionsTopics`, `millagerTopics`, `fantasyFactionsVoices`, `millagerVoices`, `excludedActorTypes`), checked-in coverage matrix ([docs/MOBCOMPAT-0.4.3-COVERAGE.md](docs/MOBCOMPAT-0.4.3-COVERAGE.md)), `mobcompat_subrole`/`mobcompat_adapter` catalog gates, 6 new `mobcompat.*` context keys, unified `SpeakerPortraitRenderer` (`MobCompatClientBridge.portraitTargetOf`, `RenderNameTagEvent` suppression with `TriState.FALSE`, riding/sitting compensation, neutral placeholder), speaker-constrained `mcaconversations:talk_about`, `SocialLifeSavedData`-persisted `mcaconversations:unlock_topic`, live reach & quest-giver authorization checks, event dedupe, `/conversations journal inspect`, and extended `/conversations attention inspect` and `/conversations mobcompat status|inspect`.
- The network protocol is now **`10`** (upgraded from `9` for revisioned paginated Social Journal sync), so clients and servers must both update to `2.0.4`.

### Fixed

- Fixed Heartstead quest notifications showing the entire icon sheet instead of the quest scroll.
- Fixed Cinematic and Choice speaker portraits clipping off-screen or mis-framing short, tall, sleeping, crouching, or non-human rigs (including Ribbits, Guard Ribbits, children, and dwarves) by routing both portrait paths through shared head-centered `SpeakerPortraitRenderer` with full pose restoration.
- Fixed the Conversations menu sometimes replacing Townstead's own dialogue for authored characters or stories.

## [2.0.3] - 2026-12-16

- **Heartstead (`pueblovivo`) Comprehensive Compatibility & Deep Integration:** Villagers' simulated lives in Heartstead now flow directly into Conversations' dialogue, needs/moodlets, personality facets, relationships, Living Histories, outings, restaurants, pets & zoos, settlements, favors, and RPG combat — while preserving 100% optionality when Heartstead is absent.
- Ask a friend for a local introduction with `/conversations journal introduction`. Repeat the command near the named villager to redeem it once.
- Villagers remember player-caused harm. Use `/conversations journal apologize` near the affected villager or `/conversations journal traditions` to see local observances.

**Townstead dialogue restoration, Vampirism & Werewolves integration, Heartstead deep integration, Cinematic feature parity, sprite fidelity, overhead speech bubbles, quest/activity gating, and chore/location crash fixes** *(bumps `network_protocol = 8` for `TownsteadSpecialActionsS2C` and `NativeNpcDialogue*`)*:

### Added
- **In-Game Dialogue Menu Switcher & Native Vampirism / Werewolves Integration (`network_protocol = 8`):**
  - Added `DialogueMenuResolver`, `ConversationsClientSettingsScreen`, `/conversations client settings|menu`, and the localized **Dialogue menu** (`MCA: Conversations` vs `Townstead RPG`) row in Presentation settings (`P`) backed by `[display] overrideTownsteadDialogueGui` (client-local, preserves saved preferences, shows active menu & `[dialogue] useRpgDialogue` fallback notices).
  - Repaired Townstead `0.8.2` interoperability: narrowed `TownsteadConfigDialogueOverrideMixin` to ordinary presentation only, kept `CostumeTalk` and `RpgDialogueScreen` typewriter/speech unmodified in `VillagerChatInterceptor`/`VillagerMessage*`, supported `McaAnimationBridge.clearHostResidue`, routed Townstead Story/Career/Pose special actions cleanly via `TownsteadSpecialActionsS2C` and `townstead_more` with zero-reroll return, and enforced `Townstead.canTalk(...)` silence on transformed werewolves.
  - Added zero-static-link optional integrations for **Vampirism** (`[vampirism]`, `VampirismCapability` / `VampirismBinding`) and **Werewolves** (`[werewolves]`, `WerewolvesCapability` / `WerewolvesBinding`), `SupernaturalIdentityResolver`, `SupernaturalContextSource`, `/conversations compat vampirism|werewolves`, server-authoritative native NPC dialogue (`MobInteractMixin`, `NativeNpcDialogueService`, `NativeNpcDialogueScreen`), 3 native dialogue packs (`hunter`, `vampire`, `werewolf_human`), 4 localized branching topics (`vampirism_night_routine`, `vampirism_hunter_watch`, `vampirism_village_shadow`, `werewolves_after_the_change`), plus real-jar probe tasks (`vampirismProbeTest`, `werewolvesProbeTest`).
- **MCA: Romantic Expansion (`mcaromanticexpansion`) Integration (`compat/romantic/`, `social/romantic/`, `client/romantic/`, `docs/ROMANTIC_EXPANSION_INTEGRATION.md`):**
  - Zero-static-link reflection/`MethodHandle` bridge verified against `mcaromanticexpansion-1.1.5-1.21.1.jar` (`BOUND`, `9/9` capabilities, `9` client screen/state classes, `romanticExpansionProbeTest`, `NoExpansionStaticLinkTest`, `verifyApiJar`), preserving `network_protocol = 8` and `api.v1`.
  - Authoritative MCA partner/kinship separation (`McaCompat.playerPartner`, `isProhibitedFamilyRelation`, `isRomanceEligiblePure`), `EventPriority.LOWEST` non-canceled event observation (`RomanticExpansionEventObserver`), pre-2.0.3 silent seeding, ring-missing & separation invalidation (`InvitationManager.cancelRomanticInvitations*`), genuine remarriage occurrence tracking, daily umbrella coalescing, private item/letter/giftbox guards (`PrivateItemGuard`, `VillagerChatParser` click/prefix filtering), paired-activity NPC silence guards, camera/focus yielding (`RomanticExpansionClientBridge`), `conversations_romantic_state` / `conversations_romantic_record`, `RomanticExpansionContextSource`, 2 playable EN/PT-BR/PT-PT topic packs (`romantic_engagement_and_vows`, `romantic_shared_umbrella`), `12_romantic_expansion.json`, `[romantic_expansion]` config, and `/conversations compat romantic status|probe`.
- **MCA Social Expansion (`mcasocial`) Independent Integration (`compat/socialexpansion/`, `social/socialexpansion/`, `client/socialexpansion/`, `docs/SOCIAL_EXPANSION_INTEGRATION.md`):**
  - Zero-static-link NeoForge `SocialAccess` / `CustomPacketPayload` / `MethodHandle` bridge verified against `mca-se-NeoForge-1.21.1-v1.0.1.jar` (`BOUND`, `9/9` capabilities, `18` client screen classes, `socialExpansionProbeTest`, `NoExpansionStaticLinkTest`, `verifyApiJar`).
  - Preserves all 5 native interfaces (Phone, Letter, Crystal, Magic Mirror, Grimoire) and single right-click device pass-through (`ConversationsEvents.onObserveVillagerInteract`), keeps remote Social Expansion inbox separate from villager speech & Conversations correspondence, enforces `knowledgeLevel` preference discovery gates, distinguishes delivered messages from finished exchanges (`delivered && replied && responseDelivered`), delegates conflict apology/reconciliation steps once via `SocialActionService` + `SocialRelationshipService`, purges only derived pair state on Delete Contact / `/mcasocial forget` / death while preserving unrelated memories & other players' bonds (`SocialExpansionBridgeSavedData`, `SocialExpansionEventIngest`), adds one contextual CINEMATIC contact button (`SocialExpansionCinematicExtension`), `conversations_social_expansion` / `conversations_social_expansion_action`, `SocialExpansionContextSource`, 2 playable EN/PT-BR/PT-PT topic packs (`social_expansion_correspondence`, `social_expansion_repair`), `13_social_expansion.json`, `[social_expansion]` config, and `/conversations compat socialexpansion status|probe`.
- **Heartstead (`pueblovivo`) Deep Compatibility Layer (`compat/heartstead/`, `social/heartstead/`, `client/heartstead/`, `docs/HEARTSTEAD_INTEGRATION.md`):**
  - **Zero-Static-Link Reflective Bridge & Real-JAR Probes (`HeartsteadBinding`, `ReflectiveHeartsteadBridge`, `HeartsteadBridgeSavedData`, `NoHeartsteadStaticLinkTest`, `HeartsteadBindingProbeTest`, `HeartsteadClientMixinProbeTest`):** Binds 15 server capabilities + 3 client UI/bubble/expression capabilities via erased `MethodHandle`s across Forge `1.20.1` and NeoForge `1.21.1`. Verified against real releases `heartstead-1.27.2-neoforge.jar` (`FULL`, `15/15` caps, `variant=net.conczin.mca`, all client mixin/bridge targets verified) and `heartstead-1.27.0-neoforge.jar` (`PARTIAL`, `14/15` caps, `READ_SETTINGS` absent cleanly degraded). Persists bounded watermarks (`MAX_ENTRIES = 4096`) in `mcaconversations_heartstead_bridge.dat` (`SavedData.Factory` + `HolderLookup.Provider`).
  - **Townstead & Ecosystem Authoritative Ownership (`HeartsteadProviderPolicy`, `HeartsteadConditions`, `HeartsteadActions`, `BusyState`):** Coordinates with Heartstead's `Townstead.activo()` check so `AUTO` mode keeps hunger/energy/shift slots on Townstead while exposing Heartstead's social/fun/comfort needs, moodlets, active physical routines, businesses, pets, zoos, settlements, favors, and RPG combat without duplicate strip chips, duplicate rewards, or circular events. Registers 10 `conversations_heartstead_*` conditions and 5 server-validated cooldown-guarded `conversations_heartstead_*` actions (`HeartsteadActions`), 41 `heartstead.*` context keys (`HeartsteadContextSource`), and 15 `HEARTSTEAD_*` template variables.
  - **Bidirectional Social, Personality & Outing Integration (`HeartsteadEmotionSync`, `HeartsteadPersonalityBridge`, `HeartsteadEventIngest`, `HeartsteadGroupBridge`, `HeartsteadActivityAdapters`):** Applies bounded non-destructive `[-0.25, +0.25]` personality facet modifiers (`PersonalityVector.withModifiers`), ingests verified meals/outings/ranks/favors/ties via staggered 40-tick sweeps, coordinates `Talk.onChat` / `Gifts.onGift` deduplication (`HeartsteadTalkMixin`, `HeartsteadGiftsMixin`, `HeartsteadChatCoordination`, `BreedableRelationshipMixin`), registers 6 Heartstead outing adapters (`heartstead_dine_out`, `heartstead_fishing_outing`, `heartstead_stroll`, `heartstead_visit_pets_zoo`, `heartstead_hobby_session`, `heartstead_romantic_date`) yielding to `MCA: Activities` and MCA romance rules, and prevents interrupting villagers in active combat or non-interruptible activities.
  - **Client UI, Camera, Speech Bubble, Face/Pose & Voice Coordination (`HeartsteadClientBridge`, `HeartsteadCinematicExtension`, `HeartsteadPoseRoute`, `HeartsteadInteractGuardMixin` priority 900, `InteractScreenChoiceMixin` priority 1100, `HeartsteadDialogueUiMixin`, `HeartsteadBubblesMixin`, `HeartsteadAnimatorMixin`, `HeartsteadVoiceMixin`):** Embeds Heartstead's 13 social actions, quest badge trigger, RPG skills button, info sheet lines, and Aerial View entry in `CINEMATIC` UI under `UNIFIED_CONVERSATIONS` / `SEPARATE_MENUS` / `HEARTSTEAD_NATIVE` / `COMPAT_NO_UI_REPLACEMENT`, yields `ConversationCameraController` to Aerial View & gesture cameras, coordinates overhead bubbles (`CONVERSATIONS` / `HEARTSTEAD` / `COEXIST_STACKED`), composes `Animator` poses (`McaPoseAdapter`), mirrors emotions/mouths, and exposes Heartstead chips in the Ambient Needs Strip & Info Drawer (`HeartsteadClientInfoBridge`).
  - **Heartstead Content Expansion, Diagnostics & Configuration (`conversations.cat.heartstead`, 8 `heartstead_*.json` topic packs, `11_heartstead_living_village.json`, `chat_intents/heartstead.json`, `HeartsteadCommand`):** Adds 8 localized (`en_us`, `pt_br`, `pt_pt`) branching topic packs, 4 social20 living-village dialogues, `/conversations compat heartstead {status|probe|snapshot|explain}`, Heartstead diagnostics in `/conversations compat namespace` and `/conversations client diagnose`, `[heartstead]` Common (`22` keys) and Client (`8` keys) config sections (`ModConfigSpec`), and optional `pueblovivo` dependency metadata in `neoforge.mods.toml`.
- **Cinematic Style Feature Parity (`CinematicDialogueGui`, `CinematicMenuModel`, `McaClientScreenBridge`, `TownsteadClientInfoBridge`, `en_us`/`pt_br`/`pt_pt`):**
  - Added a compact **Ambient Needs Strip** on the Cinematic dialogue card surfacing live hunger, thirst, fatigue/energy, and Townstead ambient/body temperature (plus mood/health indicators) dynamically whenever Townstead or supported attributes are present.
  - Added a 3-tab scrollable **Villager Info Drawer** (`Overview`, `Genes`, `Needs & World`) exposing full MCA genetics, traits, personality, mood, family, village, and profession details alongside Townstead physiological needs, temperature, careers/shifts, and dynamic `townstead_more` submenu actions (`CinematicMenuModel`), localized across `en_us`, `pt_br`, and `pt_pt` (`30` new `gui.mcaconversations.cinematic.info.*` keys; unit coverage in `McaClientScreenBridgeTest`, `TownsteadClientInfoBridgeTest`, `CinematicMenuModelTest`).
- **Cinematic SPI Explicit Icon Sizing (`CinematicHeaderActionSpec`, `CinematicOptionSpec`, `CinematicApiExtensionTest`):**
  - Added backward-compatible `iconWidth` / `iconHeight` overloads so companion mods (such as MCA: Quests) can supply square or custom-sized icons without distortion.
- **Per-Quest Completion Filtering (`QuestConditionQuery`, `QuestsBridge`, `ConversationsQuestsCompat`, `ConversationsMcaRegistrar`):**
  - Added an optional `"quest": "namespace:path"` filter to `conversations_quest_completed` dialogue conditions (defaulting `scope` to `"any"` when `"quest"` is specified, and validating namespaced `ResourceLocation` syntax via `QuestConditionQuery.fromJson`), backed by `QuestsBridge.completedCountForQuest` and `QuestHistory.completionCount` / `completionCountByGiver`.
  - Added unit coverage in `QuestConditionQueryTest.parsesOptionalQuestFilterAndRejectsInvalidId`.
- **MCA: Activities Busy-State Gating (`BusyState.IN_ACTIVITY`, `InitiativeGateTest`):**
  - Added hard `BusyState.IN_ACTIVITY` state that reflectively queries `dev.otectus.mcaactivities.McaActivitiesMod` when `mcaactivities` is loaded (`net.neoforged.fml.ModList`) so proactive conversation initiatives defer while a villager is actively participating in an activity or gathering.
- **Enabled `[signals] spokenLineBubbles = true` by default** in `McaConversationsConfig` and `PresentationSettings` (including recommended preset resets).
- **Expanded Overhead Speech Bubble Readability (`AttentionRenderer`, `SpokenLines`)**:
  - Increased bubble layout bounds (`TEXT_WIDTH = 150`, `MAX_ROWS = 8`), scaled display duration gently for longer lines (`SpokenLines.durationTicks`), widened active spoken-line render visibility (`MIN_SPOKEN_RANGE = 24.0`), prioritized spoken lines over attention icons, and allowed sleeping villagers who speak to display their line.
  - Added `AttentionRenderer.normalizeForLightBubble` so dark-chat default `WHITE`/`GRAY` text and legacy `§` formatting codes normalize to crisp parchment ink and emotion colors while keeping `TranslatableContents` keys intact and adapting low-contrast custom colors to `>= 4.5:1`.
  - Added reflection-only `MobCompatClientBridge` (`ProxyPairs.clientGuardOf`) so hidden MobCompat MCA villager proxies anchor their bubbles over their visible guard/recruit/surrendered actor body.
- **Three-Tier Villager Message Interception & Chat Suppression (`VillagerChatInterceptor`, `VillagerChatParser`, `VillagerSpeakerMatcher`)**:
  - **Tier 2 (MCA Reborn `VillagerMessage`)**: Correlates `VillagerMessageSpeechMixin` (`ClientHandlerImpl.handleVillagerMessage` + `McaHandles.villagerMessageUuid` / `McaHandles.villagerMessageContent`, plus `InteractScreenChoiceMixin` GUI scope) with `ChatListener.handleSystemMessage`, suppressing chat for both dialogue GUI lines (without redundant bubbles) and non-GUI villager chatter (routed into `SpokenLines` with original emotion markup) while leaving MCA `SpeechManager` and Townstead literal TTS intact, including Townstead's `<tag>`-stripped re-dispatch, with zero static MCA types.
  - **Tier 1 (MCA: Conversations `UtteranceTag`)**: Suppresses `NPC_LINE` spoken lines from chat while preserving interactive Chat Mode options (`FEEDBACK` subtrees carrying `ClickEvent`s) cleanly trimmed in chat and showing heart-only feedback deltas on the action bar (`Gui.setOverlayMessage`). Stamped remaining server chat fallbacks in `McaCompat`, `MobCompatSurrenderDirector`, and `NativeGuiIntegration`.
  - **Tier 3 (Townstead & External MCA Add-Ons)**: Parses `Name: body`, CJK `Name：body`, `<Name> body`, `[Name] body`, `§7Name: §obody` (`StoryCalls`), `mcacrime.dialogue.line`, `mcaquests.hint.says`, and custom `chatModeMessageFormat` lines, matching live tracked `VillagerLike` entities while rejecting player chat, `ClickEvent` lines, indented debug output, and non-speech system translation keys.
- **Diagnostics & Tests**: Added `intercepted`/`suppressed` counters to `ClientDiagnostics` / `/conversations client diagnose`, updated `PresentationSettingsTest`, `SpokenLinesTest`, and `BundledExpressionContentTest`, added `VillagerChatInterceptionTest`, and added `tools/expressions/signal_icons.py`.

### Fixed
- **Distorted & Compressed Sprites Across Conversation Interfaces (`CinematicDialogueGui`, `CinematicLayout`, `DialogueCardSkin`, `SocialJournalScreen`, `CinematicOptionArt`, `CinematicTextures`, `icons.png`):**
  - Fixed non-uniform sprite scaling, compressed header action buttons (`CinematicLayout` `btnSize = 20`), nine-slice stretching in `DialogueCardSkin`, and icon atlas/UV dimension mismatches (`512x512` / `32x32` `icons.png`) across Cinematic controls, options, indicators, and Social Journal screens so pixel art renders at crisp proportions across GUI scales and aspect ratios.
- **MCA: Mob Compatibility `"Other"` Button Interaction Closing (`NativeGuiIntegration`, `CinematicDialogueGui`, `NativeGuiIntegrationTest`):**
  - Added `"mcamobcompat_other"` to `NativeGuiIntegration.SCREEN_EXITING_COMMANDS` and `CinematicDialogueGui.isScreenExitingButton` so selecting **Other** exits the conversation screen cleanly before handing off to the native merchant/character screen rather than keeping the character held in an active session.
- **Setting a home or giving a chore no longer crashes the game.** Since 2.0.1 the dialogue window stays open and shows the villager's reply. MCA's own screen cannot draw a reply that arrives before any question was asked, and threw a `NullPointerException` ("`this.dialogAnswers` is null") on the next frame. Chores and locations are exactly such replies. It affected the `RESPONSIVE`, `MINIMAL` and `MCA_ORIGINAL` styles, with or without Townstead; `CINEMATIC` draws its own window and was not affected (`InteractScreenChoiceMixin`).
- **Go Home sends the villager home.** The villager said so and then stayed, because the open conversation held them in place. Go Home now ends the conversation and closes the window, whatever `keepDialogueGuiOpen` says (`NativeGuiIntegration`).
- **The cinematic Work list marks the chore the villager is doing** (`CinematicMenuModel`).
- **Follow, Stay and Move buttons update after use** in the styles that use MCA's own screen, instead of offering the order that was just given (`InteractScreenChoiceMixin`).
- **Replies are no longer lost behind another screen.** A line that arrives while the Family Tree or another window covers the dialogue is shown in chat (`DialogueLineFallbackMixin`, `OffscreenDialogueLines`).
- **Failed MCA villager orders log clearly:** A villager order that fails inside MCA is logged as a warning instead of being dropped (`McaHandles`).
- **Reading a quest list or a Crime screen no longer lets the conversation lapse (NeoForge).** The client kept its claim on a conversation only while a dialogue screen itself was open. A companion screen opened from it now counts as part of it, as it already did on Forge (`ClientChoiceMessages`, `ConversationPresenceTracker`).
- **Analysis breakdowns are filled in again (NeoForge).** The numbers behind an answer were read through a method name MCA does not use on 1.21.1 (`McaClientScreenBridge`).
- **Speech Bubble Flickering Under Shaders & Rendering Fixes (`AttentionRenderer`, `ShaderRenderGuard`, `ClientPresentation`)**:
  - Replaced `balloon`'s 7 coplanar overlapping `RenderType.textBackground()` quads (which caused severe intra-balloon Z-fighting, quad-sort flipping, double-blended translucency during fades, and Oculus/Iris format mismatches) with strictly disjoint axis-aligned quads textured with a bundled 2x2 opaque white `pixel.png` on `RenderType.text(...)`.
  - Added geometric camera-distance-scaled depth separation (`-backgroundDepthOffset`: `0.008`–`0.045` blocks along 1.21.1's `Camera.FORWARDS` negative-Z convention) between pass-0 frames/balloons and pass-1 text/icons so text and `BakedGlyph` effects stay cleanly in front across depth buffers, rather than relying solely on polygon offset.
  - Moved bubble rendering from `AFTER_ENTITIES` to `RenderLevelStageEvent.Stage.AFTER_PARTICLES`, added reflection-only Oculus/Iris shadow-pass skipping (`ShaderRenderGuard`), sorted drawn bubbles deterministically back-to-front by camera distance, clamped entrance alpha cleanly, cleared `LAST_VISIBLE` when `maxVisibleBubbles <= 0`, included `ClientChoiceMessages.screenVillagerId()` in active-partner suppression, and anchored attention icons on MobCompat visible bodies (`MobCompatClientBridge.visibleBodyOf`).
  - Reset `DIALOGUE_GUI_PHRASE_DEPTH` on client tick/boundary resets in `VillagerChatInterceptor.clearPending()` and computed distance/look-at from MobCompat visible bodies in `VillagerChatInterceptor.collectVillagerCandidates`.
- **MobCompat Approach Greeting & Redemption Dialogue Fixes**:
  - Skip proactive approach greetings in `GreetOnApproach` when `MobCompatTendencies.greetMultiplier(entity) <= 0.0`.
  - Match both current (`message.mcamobcompat.redeem.wrong_item` / `message.mcamobcompat.redeem.retaliating`) and legacy redemption refusal keys in `ConversationsMcaRegistrar`.
  - Raised surrender and redeemed root greeting weights (`10000`–`10400`) above MobCompat's owner weight (`100`), added mutual-exclusion heart bounds (`<= 24` vs `>= 25`) on redeemed root entries, and added `surrendered` / `redeemed` sink conditions to species/subrole root greetings (`MobCompatRootDialogue`, `MobCompatRootDialogueTest`).
  - Tuned post-redemption relationship and disposition deltas (`MobCompatSurrenderDirector`) and tightened `redeemed_life` entry thresholds (`min_trust: 0.25`, `min_familiarity: 0.15`, `preserve_warm_greeting: false` in `10_mobcompat_surrender_redemption.json`).
- **NeoForge `neoforge/1.21.1` GitHub Actions CI & Build Reliability**:
  - Restored executable permissions (`100755`) on `gradlew`, added `.gitattributes` LF/CRLF normalization so Windows checkouts match UTF-8 UNIX test fixtures, normalized `ContentCompiler` generated line endings to `"\n"`, upgraded GitHub Actions workflow actions (`actions/checkout@v7`, `actions/setup-java@v6`, `gradle/actions/setup-gradle@v6`, `actions/upload-artifact@v7`), and aligned `dedicated-server-smoke` log synchronization, villager summon coordinates, `ContentReloadCoordinator` assertions, and active server mixin checks (`InteractTaskMovementTimedMixin`).

### Development
- Added `tools/interaction/`: a scripted player that runs the packaged mods in a real client and presses every chore, location and movement button in every dialogue style, checking the result on the server.

## [2.0.1] - 2026-12-14

**Expressive Emotional Dialogue Presentation, Ecosystem Depth & Compatibility Update** (client-side presentation, integration, and compatibility update; preserves `network_protocol = 7` and full save/datapack/optional-mod compatibility on Minecraft 1.21.1 / NeoForge).

### Added
- **Unified Client Emotion System (`client/dialogue/emotion/`)**:
  - Stack-based `EmotionMarkupParser` supporting all 14 Townstead emotions (`happy`, `angry`, `sad`, `scared`, `whisper`, `yell`, `frozen`, `burning`, `nervous`, `flirty`, `mysterious`, `drunk`, `sleepy`, `excited`) plus `normal`, multi-emotion lines, nested spans, inherited Minecraft component styles (`Style`), bold/italic/underline/click/hover metadata, full Unicode/surrogate pair indexing, unknown-tag stripping, and graceful malformed-markup recovery while leaving literal non-markup brackets (`<Player>`, `a < b > c`) untouched.
  - `EmotionProfileRegistry` (`ResourceManagerReloadListener` hooked into `ClientUiResourceGeneration`) loading layered `assets/<namespace>/emotion_profiles/*.json` resource-pack definitions over `assets/mcaconversations/emotion_profiles/defaults.json` with surface-tone contrast validation/auto-adaptation (`>= 4.5:1` WCAG AA across dark cards, light parchment, and overhead bubbles) and custom emotion aliases.
  - `EmotionSourceResolver` & upgraded `ConversationsEmotionTags` resolving inline markup first and falling back cleanly to translation-key (`DialogueType.applyFallback` + base key) and resolved-text sidecars (`assets/mcaconversations/townstead_emotions/<locale>.json` + optional `dialogue_emotions/<locale>.json`), including `"Speaker: body"` prefix matching.
  - `EmotionAnimator`, `EmotionTypewriter`, `EmotionLineLayout`, and `EmotionTextRenderer`: immutable pre-wrapped glyph layouts (zero wrap/reflow jitter across animation frames), 11 restrained medieval-RPG motion effects (`wave`, `bounce`, `shake`, `tremble`, `impact`, `droop`, `shiver`, `flicker`, `sway`, `hush`, `none`), smooth cosine ease-out finite duration settling, deterministic SplitMix64 typewriter variance, punctuation pauses with ellipsis dedupe, `FULL` / `REDUCED` / `OFF` motion compliance, and scissor-safe `GuiGraphics` batching.
- **Configuration, In-Game Settings & Localization**:
  - Added `[emotions]` client config section (`emotionalDialogueEnabled`, `emotionAnimationsEnabled`, `emotionAnimationIntensity`, `emotionAnimationDurationSeconds`, `emotionTypewriterPacing`, `emotionChatFormatting`) and corresponding toggles/sliders inside the in-game `PresentationSettings` drawer with full `en_us`, `pt_br`, and `pt_pt` translations.
- **Development Preview & Automated Test Coverage**:
  - Extended `DialoguePreviewFixture` and `DialogueCardPreviewScreen` (`E` emotions, `A` animations, `T` typewriter replay / `Shift+T` reveal mode) covering all 14 emotions, nested/malformed recovery, multi-line wrapping, and Unicode.
  - Added `EmotionMarkupParserTest`, `EmotionProfileAndContrastTest`, `EmotionLayoutAndTypewriterTest`, and `EmotionFrontendIntegrationTest` verifying contrast ratios, sidecar corpus parity (`en_us`/`pt_br`/`pt_pt`), layout stability, typewriter cadence, chat/TTS/history/narration safety, and settings cycling.
- **Rich MCA: Mob Compatibility Integration (`0.3.4+` / `0.4.1+`) — Species Voices, Mannerisms, Tendencies, Topics & Surrender/Redemption:**
  - **12-Archetype Personality & Cultural Voice Layer (`compat/mobcompat/`):** Dedicated dialogue pools, register-aware speech mannerisms, approach/reply-delay/disposition/wave tendencies, species- & role-aware root greetings, `conversations.cat.mobcompat` category with 10 species/role topic packs (`illager_ways`, `witch_craft`, `ribbit_ways`, `dwarf_ways`, `goblin_ways`, `kobold_ways`, `sea_dweller_ways`, `wanderer_ways`, `arcane_ways`, `service_ways`), `09_mobcompat_species.json` 2.0.0 cultural dialogues, `/conversations mobcompat status|inspect`, `mobcompat.*` context keys & `mobcompat_*` template vars, and client role badge integration.
  - **MobCompat 0.4.1+ Surrender & Redemption Social Integration (`MobCompatSurrenderDirector`, `MobCompatSurrenderStance`, reflection-only `MobCompatEventObserver`):**
    - Allows calmly surrendered characters to parley (`MobCompatPersons.isTalkablePerson`) without clearing `mcamobcompat_hostile` until redemption commits.
    - Contextual localized dialogue pools when hostile actors surrender, suffer truce betrayal (`CharacterSurrenderBrokenEvent`), or redeem (`CharacterRedeemedEvent`), shaped by personality, surrender cause, species/role, prior betrayals, and MCA hearts.
    - Dedicated `surrender_parley` & `redeemed_life` topics, `10_mobcompat_surrender_redemption.json` 2.0.0 multi-turn branches, `offer_redemption` dialogue option backed by `conversations_mobcompat_redeem` (`MobCompatibilityAPI.redeemFromDialogue`), and `mobcompat_surrender_state` catalog gating.
    - Lasting MCA `LongTermMemory` markers (`rememberForever`), `SocialMemoryService` turning points, relationship/disposition/emotion consequences, village gossip (`outlaw_surrendered`, `outlaw_redeemed`, `surrender_betrayed`), and nearby villager witness barks & `SocialOpinionRecord` evaluations — all configurable under `[mobcompat]` and completely optional when MobCompat is absent.
- **Full Native MCA GUI Integration (`[features] keepDialogueGuiOpen = true`):**
  - Kept players inside the Conversations GUI across native MCA dialogue options (`Chat`, `Rumors`, `Tell joke`, `Tell story`, `Hug`, `Flirt`, `Kiss`, `Apologize`, `Rock Paper Scissors`, etc.), terminal `root` rejections (`busy`, `goaway`, `greet.negative`), and in-GUI actions/chores (`follow`, `stay`, `armor`, `gohome`, `hire`, `adopt`, `divorce`, `procreate`, `chores`) via `NativeGuiIntegration` (`GuiStayScope`), `EntityCommandHandlerMixin`, `InteractionVillagerMessageMixin`, `InteractionDialogueInitMessageMixin`, `InteractionDialogueMessageMixin`, and `ChoiceSelectionService`, while preserving manual exits (`Esc`/close), disconnects, death/removal/MobCompat redemption closes, and intentional screen switches (`trade`, `inventory`, `pick_up`).
  - Redirected MCA `VillagerMessage` payloads (including async background `Rumors` replies) into the open GUI speech display via `NetworkHandlerMixin` + `McaHandles.villagerMessageContent` without superseding active choices (`isSendingSideReply`), and restored constraint-filtered `"main"` options via `McaCompat.sendDialogueMenu` after terminal native replies.
  - Added client interact-data refresh scheduling (`McaClientScreenBridge.requestInteractDataRefresh` via `GetInteractDataRequest`) and a Gift Mode parchment reaction bubble in `CinematicDialogueGui`, documented `[features] keepDialogueGuiOpen` in `CONFIG.md` / `docs/CONFIGURATION.md`, and added verification in `NativeGuiIntegrationTest`, `MixinTargetProbeTest`, and `NeoForgePortLintTest` token matching.
- **Default Townstead Dialogue GUI Override (`[display] overrideTownsteadDialogueGui = true`):**
  - Overrode Townstead's optional `RpgDialogueScreen` by default without mutating `townstead-client.toml` (`TownsteadConfigDialogueOverrideMixin` targeting `TownsteadConfig.isRpgDialogueEnabled()` on `0.8.0+`, plus `TownsteadDialogueGuiOverride` `ScreenEvent.Opening` fallback), while preserving Townstead's `CostumeTalk` and allowing players to opt back into Townstead's screen with `overrideTownsteadDialogueGui = false`.
  - Updated `ConfigPresentationStore#townsteadPresent()`, `TownsteadRpgDialogueScreenMixin`, and `/conversations client diagnose` (`overrideTownsteadGui` and `shoulderSurfing` diagnostics).

### Fixed
- **Prevented Raw `<tag>` Markup Leakage Across Every Dialogue Surface**:
  - Parsed/stripped inline and sidecar emotion markup across `CINEMATIC` parchment dialogue (`CinematicDialogueGui`), `RESPONSIVE`/`MINIMAL` cards (`DialoguePresentationBuilder`, `DialogueChoiceRenderer`), MCA native `InteractScreen` (`InteractScreenChoiceMixin` + `NativeInteractEmotionOverlay` with native typewriter/animated question overlay and click/key reveal skip), system & proximity chat (`ChatListenerSpeechMixin`, `ChatModeSpeech`, `VillagerMessageSpeechMixin`), overhead spoken-line bubbles (`AttentionRenderer`), recent-lines history (`ClientDialogueHistory`), utterance ledger (`ClientUtteranceLedger`), choice labels (`CinematicMenuModel`), accessibility narration (`DialogueChoiceNarrator`), and online TTS — even when `[emotions] emotionalDialogueEnabled = false`.
  - Preserved `TranslatableContents` key identity before MCA `CommonSpeechManager` voice-pack lookup and left Townstead's optional `RpgDialogueScreen` handling free from double parsing, double animation, or duplicate typewriter effects while filtering non-Townstead custom pack tags in `ConversationsEmotionTags.filterForTownstead`.
- **Shoulder Surfing Reloaded Dialogue Camera Compatibility (`DialoguePerspectiveCoordinator`, `ShoulderSurfingBridge`, `DialogueShoulderSurfingHandler`):**
  - Prevented camera zoom/offset into the back of the player model during MCA: Conversations (`CINEMATIC` camera) and Townstead (`RpgDialogueScreen`) dialogue when Shoulder Surfing Reloaded (`shouldersurfing`) is in active `SHOULDER_SURFING` view.
  - Added reflection-only Shoulder Surfing v5 (`IShoulderSurfing` / `api.client.Perspective`) and v4 (`ShoulderSurfing` / `api.model.Perspective`) detection with zero static bytecode links, temporarily requesting `FIRST_PERSON` via `changePerspective` (without persisting config or resetting shoulder side/offset/distance) before the first framed frame, holding one continuous perspective across replies/submenus/screen recreation/NPC handoffs, waiting for `ConversationCameraController` zoom-out completion before restoring `SHOULDER_SURFING`, yielding cleanly to manual perspective toggles or near-wall automatic first-person, clearing state safely across disconnect/death/world changes, and degrading safely if an incompatible version lacks a perspective-switch hook.

## [2.0.0] - 2026-12-13

**Living Social World & Runecraft Relationship Overhaul** (`network_protocol = 7`, `API_VERSION = 1`). Major architectural expansion preserving 1.8.x saved data, dialogue datapacks, UI styles, and standalone play while adding rich individual identity, contextual emotions, multidimensional relationships, 5-tier provenance-backed memory, Runecraft world-state arbitration, 6-audience standing, shared activities, correspondence, Protocol 7 UI/networking, cinematic framing, and reflection-only ecosystem bridges.

### Added
- **Public API & SPI (`api.v1`, `apiJar`, `verifyApiJar`)**: `23` immutable view model records and `13` model enums, `5` event types (`SocialEventType` with `19` values including `CORRECTION_ISSUED`, `CorrectionEvent`, `SocialEventPostedEvent`), bounded `SocialEventBus` (`512` cap, `1024` dedupe window, `32`/tick drain, depth/hop recursion protection, external `publicSummary` stripping), and `25` `SocialExtensionRegistry` SPI contracts (adding `PublicRecordResolverSpi`, `EconomicReceiptSpi`, `MarketExplanationSpi`, `CivicCouncilDebateSpi`, `WarfareStatusSpi`, `AudienceStandingSpi`, `CraftProvenanceSpi`, and `SkillVerbSpi`).
- **Priority Arbitration, Epistemic Discipline & 5-Tier Personal Memory**: Six-tier `DialoguePriorityArbitrator` (`DialoguePriorityTier`) with `FactMentionTracker` preserving warm greetings alongside priority beats; 5-tier `SocialMemoryService` (`SHORT_TERM`, `RECURRING`, `LONG_TERM`, `TURNING_POINT` cap `16`, `SECONDHAND` buffer cap `24`) with `MemoryArchetype`, `VisibilityScope`, `PromiseState`, `PublicRecordRef` resolution, memorial retention on NPC death, zero-obligation declines, and fabricated-claim rejection; per-holder `HolderKnowledge` and `CorrectionEvent` route propagation in `InformationLedger`.
- **Persistent Identity v2 & 15-Axis Personality**: Extended `VillagerIdentityRecord` (`SCHEMA_VERSION = 2`) with `IdentityFamily.HOBBY` (`identity_tokens/hobbies.json`), cultural/religious/location/institutional fields, `PersonalityVector` across 15 behavioral axes, and non-destructive `SocialMigrationManager` v1->v2 upgrades with `AliasRedirectTable`, `UNKNOWN_LEGACY` handling, and foreign-key preservation.
- **Lazy Emotional Context (`EmotionEngine`)**: Half-life decaying 14-state emotional model integrated with MCA panic/grief states and mundane calm defaults.
- **Multidimensional Relationships, Sparse NPC Graph & Institutional Succession**: 10-axis `RelationshipRecord`, 17 coexisting `RelationshipRole`s, anti-grind diminishing returns & variety tracking, cause-backed `ConflictService` & apology resolution, event-driven `AmbitionManager` with commitment-conflict refusal, degree-capped `SocialNetworkSavedData` (`<= 24` edges/NPC) with subject-scoped `SubjectStanceConflict` & `epistemicTrust` on `NpcRelationEdge`, mediation meals (`GroupConversationManager`), `FavorLedger` (`-3..+3`), sponsor-weighted `SocialIntroductionService`, institutional `SiteInstitutionSavedData`, and 4-way `SuccessionService` covering all 3 outcomes of *The Last Shift at the Lantern* (`07_lantern_succession.json`).
- **Economy Attribution, Quests/Kingdoms & Multi-Player Settlement Concurrency**: `ThreeVoiceAttributionResolver` separating maker/courier/installer credit, `MarketExplanationService`, atomic `ShareReservationCoordinator` for multi-player settlement claims, and failure/contract/council/warfare narration across `QuestsNarrativeBridge` and `KingdomsSocialBridge`.
- **Shared Activities, Anti-Monopoly Invitations & Correspondence**: Non-punitive `InvitationManager` (14 kinds) with `InvitationCandidateScorer` exposure damping, `PlayerQuietPreferences`, and distant-letter routing; unloaded-NPC `CorrespondenceManager` (daily cap `2`, carrier SPI handoff, single-claim `LetterAttachment`, `LATE_PIVOTED_FOLLOWUP` pivots, `ClientActionIdempotencyBuffer`); `SocialActivityOrchestrator` with `14` built-in activity adapters (`fishing`, `hunting_tracking`, `cooking`, `tavern_drinks`, `chess`, `dice`, and 8 core activities), `ActivityMicroChoice`, `RecipeNote`/`PlayHabitTag` artifacts, 7 interruption states with `200`-tick pathing watchdog, and `EffectiveInstrumentsBridge` tune memory.
- **6-Audience Standing, Justice, Craft Provenance, Skills & Traditions**: `SixAudienceStandingResolver`, `GuarantorVouchInteraction`, reflection-safe `CrimeJusticeBridge`, 6-mod Immersive Crafting + Lorecraft provenance with reproduction rejection, `SkillVerbRegistry`, `MedicineCareVisitService`, `PerformanceAttributionService`, `CulturalClueService`, `DiscoveryPublicationService`, and `TraditionsService`.
- **Multi-Turn `SocialDialogueCatalog`, Protocol 7 UI & Simulation Clocks**: DAG-validated branching dialogues across `01`..`08` JSON packs (`07_lantern_succession.json`, `08_runecraft_stories.json`, Runecraft v2 conditions, `en_us`/`pt_br`/`pt_pt` parity), `ConversationTurnContext`, `SocialInitiativeEngine`, `SocialClockGovernor` (`DeadlineClockPolicy`, `SocialClockSavedData`, tick backpressure & `PerfCounters` p99 tracking), `ReturnSummaryService`, `PerspectiveVoiceRenderer`, Protocol 7 packets `15..21` (adding `SocialRunecraftSyncS2CPacket` and `SocialJournalActionC2SPacket.Action` ordinals `9..14`), `JournalSurfaceBridge`, `SocialJournalScreen` (`Standing`/`Summary` tabs, quiet preferences, attachment claim & late-pivot actions), and `J` keybind (`RegisterKeyMappingsEvent`).
- **Zero-Static-Link Ecosystem Bridges (`compat/ecosystem`)**: Reflective facades for Quests, Kingdoms, Reputation, Crime, Townstead, Runic Skills/Classes/Races/Gods/Lore, all 6 Immersive Crafting mods (`com.otectus.immersivewool.api.*` supported), Effective Instruments, and honest `CONTRACT_ONLY` future contracts verified via `NoOptionalEcosystemStaticLinkTest`.
- **Cinematic Presentation, Schemas, Configs & Commands**: `DialogueMenuStyle.CINEMATIC` default with collision-safe `ConversationCameraController` auto-fallback & `CameraCinematicMixin`, hardened `ConversationPresenceTracker`, optional Stoneborn panel nine-slice hook (`DialogueCardSkin`, `MinimalDialogueSkin` untouched), 6 extended draft-2020-12 JSON schemas, enriched datapack samples `12`..`15`, `[camera]`/`[accessibility]`/`[journal]`/`[social20]` config sections, and `/conversations journal` + `/conversations social20`.
- **Cinematic RPG GUI Redesign, Live Quests & Crime Menus, 160-Icon Atlas & Social Journal Overhaul**:
  - Seamlessly joined upper-right parchment speech bubble and tail (`parchment_tail.png`, `24x18`), compact short-reply sizing, speaker profession context pill, nine-slice framed hints bar, removal of the top-left `"MCA: Conversation"` title plate, and active suppression of duplicate HUD chat echo (`chat_panel` / `chat`) and active-speaker / participant 3D floating nametags (`CinematicHudSuppressor`).
  - Reflection-only `QuestCinematicBridge` and `CrimeCinematicBridge` client integrations populating live available/active/ready quests (`Ready` / `Active` / difficulty badges, objective tooltips, `ItemStack` previews) and legal/criminal actions (`Lawful` / `Contextual` / `Crime` badges, requirements, disabled reasons) directly inside the `Quests` and `Crime` categories, opening focused native `MCA: Quests` (`QuestMenuScreen`) and `MCA: Crime` (`CrimeInteractionScreen` / `CaptiveActionScreen`) screens on selection with return-to-conversation navigation and duplicate launcher suppression.
  - Expanded `256x256` `icons.png` atlas (`160` custom `16x16` RPG pixel-art icons) with `CinematicOptionArt` semantic mapping + `UniqueResolver` per-list deduplication across all categories, topics, MCA buttons (`main`, `interact`, `locations`, `professions`, `work`), Quests, Crime actions, and Settings rows.
  - Redesigned two-pane CINEMATIC `SocialJournalScreen` (`PANEL_CHARCOAL` frame, overlapping `NAMEPLATE_FRAME` header plaque + `UTILITY_BUTTON` close control, 5 icon-adorned tabs with cyan pending/unread count pills, scrollable master list, right `PANEL_PARCHMENT` sepia-ink detail page with full shared memories and localized `[In Memory]` tag, styled action buttons, and keybind hints strip) with full `en_us` / `pt_br` / `pt_pt` parity (`1,153` base UI keys).

### Fixed
- **Baseline 1.8.x Audit & Presentation Wiring Fixes**: Fixed `WorldClock` consistency, `firstLoadGracefulFallback` accessor in `McaConversationsConfig`, `CommitmentResolver.EVENT_OBSERVED` resolution, bystander privacy filtering on `GroupDirector`, `TownsteadChatPolicy` ambient attention hold release, GUI presence lease gating on non-dialogue screens, and dead-wired `dialogueScale()` / `textSpeedMultiplier()` presentation settings.

Compatibility: Minecraft 1.21.1 · NeoForge `[21.1.234,21.2)` (built on `21.1.268`, Java 21) · requires MCA Reborn `[7.7.13,8)`.
Built against MCA `7.8.2+1.21.1`; verified on `7.7.13`, `7.7.33`, `7.7.36-beta.3`, `7.8.0-beta.1`, `7.8.1`, and `7.8.2+1.21.1`.
Architectury is no longer declared (MCA 7.7+ dropped it). Since 1.6.3, optional integrations compile against those
add-ons' compile-only API jars, vendored under `libs/api/` and hash-pinned by
`gradle/sibling-apis.properties` — MCA: Quests `1.9.3`, MCA: Reputation `0.6.6`, and MCA: Crime `0.9.7`.
Optional: MCA: Quests (`[1.9.3,)` / `[0.8,)`), MCA: Reputation (`0.6.6+`), MCA: Capitals (`1.3+`, verified against `1.3.5`),
Serene Seasons, Townstead `[0.7.6,0.9)` (verified against `0.7.6+1.21.1` & `0.8.1+1.21.1`), MCA: Kingdoms `[0.1,)`,
MCA: Crime `[0.7,)` (`0.9.7+`), MCA: Mob Compatibility (`0.3.4+`).

## [1.8.7] - 2026-12-07

Brazilian Portuguese (`pt_br`) native dialogue fix, European Portuguese (`pt_pt`) base localization, full Portuguese Chat Mode support, and translation quality/lint hardening across Forge 1.20.1 and NeoForge 1.21.1.

### Fixed
- **Scoped personality-overlay widening to covered keys (`MCAClientMixin` + `DialogueTypeOverlayScopeMixin` / `DialogueTypeGatedOverlayScopeMixin`).** Selecting **Português (Brasil)** (`pt_br`) previously triggered `useExpandedPersonalityTranslations()` globally for every MCA dialogue lookup, causing native MCA lines (`dialogue.greet*`, `dialogue.main*`, `dialogue.chat.success/*`, etc.) to search unshipped `<personality>.dialogue.*` keys and silently fall back to English. MCA: Conversations now tracks the active `applyFallback` key stack via `OverlayLocales` and enables expanded personality lookups only for keys shipped in its 21 `mca_dialogue_<personality>` overlays (`dialogue.conversations*`, `dialogue.chatmode.*`, `dialogue.chat`, `dialogue.chat/*`), leaving every native MCA line in `pt_br` across MCA `7.6.x`–`7.8.0+`.
- **Removed Portuguese text leaked into `en_us` and refined `pt_br` phrasing.** Replaced the 3 Portuguese strings found in `en_us` (`interests` topic, `morevillagers_enderian` profession line, and `dialogue.conversations.us.hurt.apologize/2`), fixed `mcaconversations.availability.*` plural/gender phrasing, unified mixed `você`/`teu` pronouns in `standing.incident.deny/3`, clarified `"minha própria cria"` and `ask_frightened` wording, and removed masculine-only first-person speaker adjectives in base dialogue and voice families.

### Added
- **Complete European Portuguese (`pt_pt`) base localization.** Shipped full `pt_pt` translations across `assets/mcaconversations/lang/pt_pt.json` (773 keys), `assets/mca_dialogue/lang/pt_pt.json` (15,099 keys), `assets/mcaconversations/townstead_emotions/pt_pt.json`, and `data/mcaconversations/lang/pt_pt.json` (kept synchronized by `ContentCompiler`), while keeping `pt_pt` on base dialogue (`OverlayLocales.BASE_SHIPPED_LOCALES`) rather than unshipped `pt_pt` personality overlays.
- **Full Portuguese (`pt_br` & `pt_pt`) Chat Mode & dynamic hub recognition.** Added Unicode NFKD diacritic folding in `Addressing` and `HubLabels`, Portuguese hub/attention offer phrases, Portuguese greetings/farewells/currency synonyms in `chat_intents/_system.json`, Portuguese starter and context-reply phrases across all 18 topic/context `chat_intents/*.json` packs, and localized Portuguese followup bridge phrases in `ProfessionPackCompiler`.
- **Translation parity & regression tests.** Extended `LocaleParityTest` (base `pt_pt` key/placeholder/variant parity plus `noPortugueseLeaksInEnglishLangFiles()`), `OverlayLocalesTest`, `TownsteadContentContractTest`, `DynamicHubTest`, `BundledExpressionContentTest`, `HubEntryModeTest`, `ClientChoiceCloseMessageTest`, and `IntentMatcherTest` (`portugueseUtterancesAndRepliesMatchCleanly()`).

## [1.8.6] - 2026-12-05

Stability, modpack/ecosystem compatibility, Chat Mode & presentation polish, and full cross-loader parity with NeoForge 1.21.1.

### Added
- **Coin-economy pack compatibility (`CommitmentObserver` + prose/intents).** Commitments targeting
  `minecraft:emerald` now also accept `#runecraft:coins`, `#numismaticoverhaul:coins`, `#forge:coins`,
  `#c:coins`, and Numismatic Overhaul `bronze_coin` / `silver_coin` / `gold_coin` items. Removed
  hardcoded emerald references from shipped dialogue/voices (`en_us` / `pt_br`) and added `"coin"`
  intent synonyms (`coins`, `emerald`, `emeralds`, `currency`).
- **Complete starter Chat Mode & topic localization coverage.** Added 9 missing global starter chat
  intents (`chitchat.routine`, `events.shared_history`, `personal.interests/origin/player/values`,
  `village.place/guild_contact/realm_court`), promoted `capitals.{crown,court,house,realm}` to global
  runtime-gated starters so every `chat_required` catalog topic is reachable directly from Chat Mode,
  and added all 50 `mcaconversations.topic.*` titles plus 25 `dialogue.chatmode.topic.*` labels in
  both `en_us` and `pt_br`.
- **Optional `mcacrime` `AFTER` ordering** declared in `mods.toml` (`[0.7,)`).

### Fixed
- **Multi-dimension village isolation (`GossipSavedData`, `GossipDetectors`, `CourtNewsPoller`, `VillageCulture*`).**
  Scoped gossip residency tracking, court news events, and village culture generation/storage by
  `(dimension, villageId)` while preserving deterministic Overworld seeds and migrating pre-1.8.6 NBT.
- **`MCACorpses` / Staff-of-Life revival compatibility (`GossipSavedData`, `GossipDetectors`, `ConversationsEvents`).**
  Deferred permanent villager disposition/progress/living-history pruning for 14 in-game days on death
  and cancelled pending prunes + stale death gossip automatically if the villager returns alive on join or scan.
- **`LocalizedChat` & proximity-chat compatibility (`ConversationsEvents`, `ChatModeDispatcher`).**
  Unified player chat observation into a single `HIGH`-priority handler and preferred raw un-decorated
  message text so chat formatters/cancelling proximity mods cannot starve Chat Mode.
- **Complete `MobCompatPersons` hostile-person exclusion.** Extended `mcamobcompat_hostile` filtering
  to gossip/residency/death detection, conversation-state application, nearby context names, hurt
  annoyance, interaction boundaries, and debug/inspection commands.
- **Silent sub-menus & `Back.` ordering in GUI & Chat Mode.** Added `priority: 1000` on `back` across all
  menu/category pages and handled silent non-scoped sub-menus transparently in Chat Mode option delivery.
- **`attentionBubbles = false` contract & overlay/client animation polish.** Suppressed client-bound
  attention packets when `attentionBubbles` is off while resolving offers on demand for GUI/chat entry;
  fixed Townstead pose rig reset, expression partial-tick fallback, pending elapsed ticks, `(new)`
  glyph wrapper on non-fresh signals, Townstead screen detection/bubble lift, and `PresentationSettings`
  `recommendedChanges()`.
- **Runtime hardening.** Fixed `TownsteadCompat` init latching when disabled in config, cached
  `RealmBridge` reflective handles and read Overworld `getDayTime()`, retained `GroupConversationSession`
  across multi-beat topics, tightened `MixinTargetPlugin` ASM method checks (`ACC_STATIC` & void return),
  bounded `DynamicHub` & `InitiativeGate` caches with server-stop resets, validated
  `/conversations attention snooze` categories, guarded disconnected offer sends, added
  `FeatureId.{EXPRESSIONS,ATTENTION}`, supported personality overlays in Townstead emotion sidecar lint,
  and removed dead lang keys.

## [1.8.5]

Full dialogue overhaul, consistent proximity-chat name styling, and MCA: Mob Compatibility raiders staying out of conversation.

### Changed
- **Full dialogue overhaul (`en_us` and `pt_br`).** Rewrote the entire conversation corpus from the ground up — all 37
  profession packs, all 44 topic packs, the hand-authored base dialogue, dialogue-facing mod strings, all 6 voice
  families, all 21 personality overlays, and the Townstead emotion sidecar — to replace repetitive phrasing and
  formulaic cadence with natural, grounded, personality-distinct speech across moods, ages, and relationship tiers.
  Preserves all translation keys, format specifiers, chat-intent matching, and content lint contracts.
- **Native MCA villager chat formatting in proximity chat.** Switched `chatModeMessageFormat` default from
  `<%1$s> %2$s` to `%1$s: %2$s` (`Villager Name: Message`), removed bold yellow/gold (`#FFC34D`) styling from
  villager names (`ChatDelivery.nameComponent`), and styled villager-spoken chat text grey (`ChatFormatting.GRAY`)
  while keeping the name prefix plain white, matching MCA Reborn's native nearby chat formatting (no `< >` brackets).
  GUI dialogue speaker accents (`SpeakerTextStyler`) and numbered quick-reply indices (`QuickReplies`) are unchanged.

### Fixed
- **Pillagers, Witches and Illagers no longer greet players or answer them in chat.** MCA: Mob Compatibility gives each
  of these mobs a hidden MCA villager as its person, and to this mod every such person was an ordinary MCA villager, so
  a raider could greet a player walking past, or answer them in chat, as if it were one of the village. A person Mob
  Compatibility marks as a hostile character's, with the scoreboard tag `mcamobcompat_hostile`, is now never picked to
  greet a player, raise something with them, reply in chat, glance at someone typing, join a group exchange, pass on
  or hear a rumour, signal attention or answer an emote (`compat/mobcompat/MobCompatPersons`, read by
  `VillagerFinder`, `AttentionService` and `PlayerEmoteResponses`). The person of a guard, a recruit, a worker or a
  trader is not marked and still talks like anyone in the village; MCA's own screen, which Mob Compatibility opens on
  a raider only while it cannot fight, is unchanged.

### Compatibility
- Needs MCA: Mob Compatibility 0.3.4 or later, which sets the tag; with an older build its raiders still greet. No
  dependency is declared and no Mob Compatibility class is named: the check is a tag on the entity, so it changes
  nothing without Mob Compatibility. The tag is a family contract (`FAMILY_COMPATIBILITY.md` rule 8), pinned here by
  `MobCompatPersonsTest`.

## [1.8.4]

MCA: Kingdoms realms in conversation.

### Added
- **The realm court** (`realm_court`, under *village*): a realm's people carry a player's petition (relief, lower
  taxes), a request for an audience, a favour the realm owes, or an offer of realm work to their court. MCA: Kingdoms
  decides each one from its records through its political conversation contract (`RealmConversationApi` 1). Authored
  in `src/content/topics/realm_court.json`, in English and Portuguese.
- Condition and action **`conversations_realm`**. The condition checks the offered action, court contact, the
  speaker's role or a favour. The action runs one realm action, keyed per player, villager, action and day.
- Catalog flag **`realm_contact`**: the topic is offered only to a viewer a realm's people will hear.
- Commitment resolver **`kingdoms_commitment`**: a court's promise to decide a petition and a player's promise to do a
  realm job are judged kept or broken from Kingdoms' answer when the two meet again. A withdrawn one becomes
  unobservable. History records them with `History.promiseRealm`.
- Context source `realm` with the keys `realm.contact`, `realm.name`, `realm.role`, `realm.resident`,
  `realm.can_petition`, `realm.can_audience`, `realm.can_favour` and `realm.can_work`.
- The content compiler accepts `realm_contact` on a topic and `realm_action` on a reply.

### Fixed
- **No startup crash on MCA builds that reshape `InteractTask.followPlayer`.** MCA 7.8.0-beta.1 (NeoForge 1.21.1)
  added a `long` to it, and the hold that keeps a villager still while you talk (`InteractTaskMovementMixin`) no longer
  matched its target: Mixin rejects such a handler whatever `require` says, which crashed the world as villagers loaded.
  The hold now has one mixin per shape (`InteractTaskMovementMixin`, `InteractTaskMovementTimedMixin`), and the mixin
  config plugin reads the installed `InteractTask` and applies only the one that fits, or neither for a shape it does
  not know (the villager then follows, as without this mod). Forge MCA 7.7.2 still has the old shape, so nothing
  changes there; `MixinTargetProbeTest` now fails the build when a probed MCA has a shape neither mixin handles.

### Compatibility
- Probed against MCA 7.7.1-beta.6 and 7.7.2 (latest, 2026-12-01) in addition to the existing fleet.

## [1.8.3]

Villagers that show what they mean. A friend greets you with a small wave, a grateful villager puts a
hand to their chest, a joke that lands gets a laugh carried in the head and shoulders, and one that
hurts gets a small withdrawal — played when the line is actually heard, from the settled outcome of
the reply rather than from its words. And villagers that quietly signal when they have something for
*you*: a small speech bubble with a symbol in it, over the head of a villager who has a new,
reachable conversation for this player — a thread you left open, a promise come due, the next stage
of something the two of you have been talking about, a need Townstead reports. A bubble always has a
real conversation behind it, and opening the villager shows the matching entry. No Emotecraft or
Player Animator is needed: the gestures are this mod's own clips, played by an embedded copy of
Player Animator's Minecraft-independent animation core. Two optional layers, both off until chosen: a
villager's chat line can show briefly in their bubble, and a villager who knows you can answer your own
Emotecraft wave or clap. The design is in
`MCAConversations_Emotes_and_Speech_Bubbles_Implementation_Handoff.md`; this release implements it on
Forge 1.20.1 and on the NeoForge 1.21.1 port.

**Network protocol 6.** Six packets were added for gestures and signals, so a 1.8.3 client and a
1.8.0–1.8.2 server (or the reverse) refuse each other at the handshake, and 1.8.3 has to be installed on
both sides. The NeoForge 1.21.1 port speaks the same protocol 6 with the same six payloads. The two
optional layers added no packet: spoken lines are drawn from chat lines the client already received,
and emote answers are ordinary gestures.

### Added
- **Twenty-seven villager gestures, authored for this mod.** A wave, a nod, a farewell, agreement and
  gentle disagreement, warmth, gratitude, amusement, a thoughtful hand to the chin, a shrug, an awkward
  glance, a calm open palm for a boundary, hurt, concern, reassurance, reconciliation, two romantic
  gestures, congratulations, an explaining hand, an "over here", and grief — plus fuller *expressive*
  variants of the greeting, gratitude, amusement, warmth and romance. Each is one to three seconds,
  plays once, eases in from and back to the villager's own pose, and moves only the head and arms, so a
  villager who is walking keeps walking. Every clip is original work under this mod's licence; the six
  Emotecraft clips reviewed for the design (wave, clap, face palm, over here, point, crying) were used
  as references for what a gesture should say and none of their keyframes were copied
  (`THIRD_PARTY_NOTICES.md`).
- **Gestures come from meaning, never from text.** In order of authority: explicit metadata on the
  delivered beat (`expression`, which authored content now carries where the outcome alone would be
  read wrongly — the reply to being congratulated on a promotion is thanked, not merely acknowledged),
  an explicit `conversations_expression` directive in the reply, the settled reaction semantic and
  check result, and the procedural greeting and farewell. A joke that lands plays amusement; one that
  hurts plays hurt, because the failed outcome decides, never the topic. Positive hearts alone never
  produce a romantic gesture, and a romantic gesture of any origin plays only between an adult villager
  and their spouse or partner with no rupture between them; everyone else gets the restrained fallback.
- **A gesture plays when its line is heard.** A reply's gesture joins two facts by the reply's own id —
  the reply settled successfully, and its first villager line was delivered — in either order, because
  the graphical screen delivers before the reply settles and typed chat delivers after a typing delay.
  A line dropped because the player walked away plays nothing; a replayed selection, a second line from
  the same reply and a line forwarded to several bystanders all resolve to one gesture. A greeting or
  farewell gestures when it is heard, not when it is queued.
- **Who sees a gesture is who may hear the line.** A gesture inherits its line's audience: a public
  typed-chat reply is seen by the players who overhear it; a personal disclosure, a confidant's hello or
  a line nobody classified is seen by the participant alone, because a visible gesture can give a
  private moment away too. A datapack can narrow that audience and never widen it.
- **Attention signals.** Over a nearby villager who has something new for this player: the generic
  "something new" mark for a situation the player has not been told about (its subject stays hidden even
  from them), a knot for a thread or promise to follow up, a heart for the next stage of a couple's
  conversations, a house for a family conversation, linked rings for a friend's, a hammer for work,
  parchment for news, a question mark for a known worry, bread, a droplet, a bed or a thermometer for a
  need Townstead reports. Fifteen symbols in all, resource-packable pixel art that reads in monochrome,
  each with a label in English and Portuguese. One per villager, chosen deterministically and kept on
  screen for at least five seconds; the conversation menu lists the rest.
- **"New" means new to you, reachable now, and answered once.** Each signal stands for a source with a
  stable identity and a semantic revision — a thread's next readiness, a promise's stage, an arc's stage,
  a situation's state, a need's severity — never a day rollover, a translation or a variant. It clears
  for the player who *heard* the line that answers it, not when the menu is opened or a line is queued,
  and other players keep theirs. A world upgraded to 1.8.3 starts quiet: anything older than the upgrade
  is not new until it next changes. Nothing is written by looking or walking past.
- **The conversation menu shows the matching entry.** The hub page gains "Something on your mind?",
  listed only while the villager is showing this player a signal; on the card it carries the signal's
  icon, **New** and its label. Opening it re-checks the signal and opens that topic's real entry exactly
  as its own button would; a signal that went stale meanwhile gets one brief line and opens nothing
  else. Typed chat takes "what's on your mind?" to the same conversation and marks the signal "(new)" in
  its list of topics.
- **Preferences in the card's settings pane.** Villager gestures (follow motion, on, off), attention
  bubbles on or off, and for the villager you are talking to: remind me later, hide this villager's
  signals, and hide signals like this one. All cosmetic: none of them changes a relationship, a quest, a
  grievance or anyone else's signals.
- **Commands.** `/conversations expressions status | inspect [villager] | preview <profile>` and
  `/conversations attention inspect [villager]` for operators; `/conversations attention snooze
  [category]` and `/conversations attention clear-snooze` for every player, on the villager they are
  looking at. `/conversations perf status` times both new systems.
- **Datapack and resource-pack formats.** `conversation_expressions` (which gesture an occurrence gets),
  `conversation_expression_profiles` (what a gesture may do: its length, parts, hands and fallback) and
  `conversation_attention` (which built-in provider draws which bubble), one entry per file with its id
  given by its path, `"enabled": false` as a tombstone; Emotecraft-format clips, a client manifest and the
  icons as assets. Documented in `DATAPACK.md`, with a working sample pack,
  `datapack_samples/11-gestures-and-signals`. An explicitly selected clip from the player's own installed
  Emotecraft collection can be mapped by UUID in a resource pack.
- **Spoken lines in bubbles, if you want them** (`[signals] spokenLineBubbles`, off by default, and a row in
  the card's settings pane). A villager's typed-chat line — a reply, a greeting, a farewell, a public reply
  you overheard — shows for a few seconds (`spokenLineTicks`, 120) in that villager's bubble, wrapped to at
  most three short lines and ending in "…" when there is more, in place of their attention icon, which
  makes its entrance again afterwards; there is never a second bubble stacked over the first. It is the
  chat line you already received, laid out by your own client — its translation, styling, right-to-left
  and unspaced scripts wrap as chat wraps them — and nothing else: never the speaker's name (it sits
  outside the tagged line), a heart change or an options block (tagged as feedback), never an untagged
  chat message, never a line the server did not send you, and never a line already on the dialogue screen. The full line
  stays in chat. A bubble is not narrated or spoken, so speech keeps saying each line once.
- **Villagers can answer your emote** (`[expressions] playerEmoteResponses`, off by default; Emotecraft on
  the server). Wave at a friend and they wave back; an acquaintance or a reserved villager nods; clap and
  a villager who knows you claps along. The emote comes from Emotecraft's own server-side event, which
  names the player by their connection — a client cannot ask a villager to react, an emote is recognised
  by its UUID in a `player_emote_observed` rule and never by its name, and one another mod forced on you
  is ignored. One villager answers at most, the one you face first, within eight blocks (`playerEmoteRadius`)
  and sight; never a stranger, a villager in a quarrel or in a conversation, and never more often than the
  ambient cooldown and your ambient budget allow. The answer is this mod's own gesture, so nobody answers
  it in turn, and it changes nothing — no hearts, quests or reputation. Emotecraft is bound by name only,
  so a server without it loads none of it, and `/conversations expressions status` says why it is not
  listening when it is not.

### Changed
- **Reactions are decided once, by one owner.** Before 1.8.3 every derived reaction went to Townstead.
  Now this mod plays its own gestures by default (`[expressions] backend = NATIVE`); an explicit
  `conversations_townstead_react` in a datapack keeps its meaning and is still delegated to Townstead
  when the moment is public, and Townstead's decline is final — the same event is never replayed through
  the other backend. `TOWNSTEAD_LEGACY` restores the old routing for public moments, without ever
  broadcasting a private one or playing Townstead's crying clip for an ordinary hurt.
- **A server that turned the old reactions off stays off.** `[expressions] outcomeExpressions` defaults to
  following `[townstead] reactionsEnabled`, so switching that off before the upgrade keeps reply,
  greeting and farewell gestures off until an administrator chooses `ON`.
- **Gestures follow the client's motion setting.** Under the default `REDUCED` motion they play smaller;
  with motion `OFF` they do not play, and the server is told so and stops sending them. Bubbles get a
  short fade under `REDUCED` and none under `OFF`, never a bounce or a pulse.
- **Townstead's bundled warmth reaction no longer claps.** Clapping is for congratulations; warmth now
  uses Townstead's smaller "over here" gesture where Townstead still plays it.

### Fixed
- **An initiative spent its budget before it was said.** A villager raising a promise, a rupture or a
  court or standing remark queued the line, then immediately recorded the daily budget, the cooldown and
  the remark as spent — so a player who walked out of earshot during the typing delay lost a remark
  they never heard, and the villager did not raise it again. Everything an initiative uses is now spent
  from the line's delivery receipt, and a line still on its way is not raised twice.

### With Townstead
On the client, Townstead's own villager poses — seated, working, performing, collapsed, emoting — keep
priority. When Townstead is installed, a gesture is applied from inside Townstead's animation bridge,
after its sources and before it updates the clothing layers, and only when Townstead posed nothing that
frame; the insertion point is verified in the published 0.7.6 and 0.8.0 jars. On the server a villager
held by a Townstead reaction lock does not gesture. Alternate rigs get bubbles and dialogue, and no
gestures.

### Not shipped
Torso and leg tracks are masked: MCA's 1.20.1 chest part is drawn outside the torso transform, so
imported clips that move the torso play their head and arms only. Quest, reputation, crime and kingdom
signals have no provider yet.

### Not verified
Unit tests, the content drift gates, the Townstead jar probes and dedicated-server startups with
Townstead 0.8.0, 0.7.6 and none are evidence of wiring only. No gesture has been seen and no bubble drawn in a client: the clips were
authored by keyframe and checked by the embedded parser, not watched. No spoken-line bubble has been
drawn either, and no villager has answered an emote: the Emotecraft observer bound to Emotecraft's real
server event on a packaged Forge server with Emotecraft 2.2.7 and on a NeoForge dev server with 2.4.12,
and reports itself unavailable without it, but no player has played an emote to it, so the path from a
real emote to an answering villager is unexercised.
`docs/ROADMAP.md` §2 lists the in-game acceptance matrix still owed, starting with a one-gesture spike on
a real MCA villager.

## [1.8.2] - unreleased

Townstead 0.8.0. Townstead now publishes a versioned public API, and Conversations reads it — and only
it — whenever it is there, while a 0.7.x Townstead keeps the integration 1.8.0 shipped. With 0.8.0 a
villager can be cold or too hot, can be training toward the top of a career whose length Townstead
decides, can have an order on the board or be on the way to meet friends, and the world's own
Switchboard decides which of it exists. Just as much of this release is about what a villager does
*not* say: nothing Townstead cannot vouch for, nothing a Persona's story keeps back, and nothing one
player's context should tell another. The design is in `MCA_ Conversations and Townstead 0.8.0
Compatibility Implementation Plan.md`; every change is mirrored to the NeoForge 1.21.1 port.

**Network protocol 5, unchanged.** No packet changed shape, so 1.8.2 and 1.8.0–1.8.1 clients and servers
still accept each other.

### Added
- **A second Townstead adapter, for its public API v1.** When the installed Townstead carries
  `api.v1` (0.8.0 and later), Conversations binds that public surface by name — 345 members across 26
  capabilities, verified against the published 0.8.0 jar — and nothing else: no implementation class,
  no private field. Generation and revision are probed once; an unsupported generation is reported as
  exactly that, never answered by falling back onto the old facade. A 0.7.x Townstead is bound by the
  1.8.0 adapter as before. The startup line and `/conversations compat townstead status` name which one
  is in use, the API revision, the world's switched-off systems, the event feed, dialogue ownership and
  Chronicle counters.
- **Every need, on its own scale.** Townstead 0.8.0 publishes each need with its own range, band,
  crisis flag and enabled flag, temperature included. Its own `primaryNeed()` misses a heat crisis
  (it only measures shortfall below neutral) and neither helper skips a switched-off need, so the
  choice of what a villager mentions first is now Conversations' own: collapse, then any crisis — heat
  and cold included — then the deepest ordinary deficit, with a fixed tie order. A switched-off need is
  never a care line, and a band this build does not know is unknown rather than comfortable. Energy is
  converted to the old fatigue only at the boundary, so every 1.8.0 datapack field keeps its meaning.
- **Careers, work, hangouts, culture, governance and hearsay as conversation.** New *Life here* scenes,
  in English and Portuguese: a cold or overheated villager says so (and never claims a coat or a fire
  will fix it); a villager in training says how it is going, one at the top of their own track says
  what that is like, and one whose trade has no ranks is never promised a promotion; what is on the
  order board, or that the order is paused, without inventing a reason or a progress count; on the way
  to friends or already sitting with them; the settlement's customs; how well it is governed, only where
  Townstead itself governs, MCA: Kingdoms is not installed and the MCA: Capitals integration is not
  active; and what has been said around the village, which is wording only and never retold as fact.
  New datapack sources
  (`career`, `work`, `hangout`, `village`), fields, context keys and template values back them, and are
  documented in `DATAPACK.md`.
- **Townstead's event feed.** Promotions, new skills, life stages, crises, collapses, buildings and
  spirit become news the moment they happen; the periodic sweep stays as reconciliation. Both share one
  record of what was seen, so one promotion is one headline whichever saw it first, and an origin key
  kept in the save means a restart never replays it. Listeners only invalidate and queue; the narrative
  half runs on the next tick, a bounded number at a time. Subscriptions are released when a world stops.
- **Kept promises and repaired quarrels become Chronicle moments**, once each, through two external
  templates this mod now ships. Townstead counts a trigger before it tells a story, so an empty answer
  is never retried; delivery is at most once per milestone, not exactly once across a crash.
- **`townstead_cultures` on village-culture tokens**, so a pack can tie a tradition to the Townstead
  cultures it suits. A village that already drew such a token keeps it and only stops showing it while
  its culture no longer matches; nothing is rerolled.
- **Six switches** under `[townstead]` — `workTopicsEnabled`, `hangoutContextEnabled`,
  `cultureTopicsEnabled`, `thermalDialogueEnabled`, `chronicleImportsEnabled`,
  `chroniclePublicationsEnabled` — each combined with the world's Switchboard.
- **`/conversations compat townstead topics`** explains why each *Life here* topic is or is not offered
  to the villager in front of you, and which Townstead facts are unknown for them.

### Changed
- **The world's Switchboard is respected.** A Townstead system a world switches off (careers, work,
  shifts, hangouts, reactions, roots, cultures, chronicles, politics, spirit, calendar) now turns off the
  topic, context fields and conditions that depend on it — and nothing more. A change applies to the
  next choice without a restart; the Switchboard is read at world start because Townstead posts no event
  for a world loading.
- **Townstead's own screen numbers its choices itself.** On 0.8.0 the old panel decoration is not
  applied at all; Townstead draws its numbers at Conversations' `numberedResponses` preference (and
  draws none when that is off — handing it "nothing" would have restored its default numbering).
  Townstead's number keys ignore Conversations' separate shortcut preference and modifier policy, so one
  narrow input shim remains: it owns 1–9 and the keypad there, selects the Nth *visible* row by that
  row's own index through Townstead's public routine — story choices, career menus, submenus and Back
  keep their native behaviour — and keeps number keys inert when `numericResponseShortcuts` is off.
- **Attention follows a villager's priorities.** Danger and collapse first, then an enabled survival
  crisis (heat and cold included), then a shift or a hangout. A villager in crisis is looked at but never
  held still, and is not drawn into ambient chatter; one at a hangout keeps their walk and their seat and
  gets only brief talk. Needs for these checks come from Townstead's cheaper needs-only read.
- **Typed chat has one owner per villager.** Townstead's dialogue tracker is keyed by villager and
  overwrites its player on a second open, so ownership is now kept here: chat never opens over
  Townstead's own screen or another player's chat, never echoes Townstead's open event back, and a late
  or superseded close cannot end a newer conversation. A villager unloading or dying, or a player
  changing dimension, closes it at once.
- **Gift relief is Townstead's own word.** On 0.8.0 an accepted gift waits for Townstead's refuel event
  and judges relief from its before-and-after readings, and is credited only when exactly one player's
  gift of that very item can explain it; an unrelated meal, natural recovery or another player's
  identical gift claims nothing. On 0.7.x the one-tick re-read is unchanged.
- **The profession-tier template value follows Townstead's own ranks** for tracks of any length
  ("Master II" past five), and says nothing for a trade with no track.

### Fixed
- **Two players, one villager, two answers.** Townstead's relationship and held-item context tags were
  read for whoever stood nearby; conditions and check terms now read them for the player in the
  conversation (0.8.0), or leave them out rather than borrow another player's (0.7.x).
- **An unreadable villager is no longer a healthy one.** A failed needs read used to look like a
  well-fed, rested villager — so a crisis could "recover" in gossip on a read error. It is now unknown:
  no care line, no recovery, no crisis.
- **Villages of the same number in different dimensions no longer share news.** Gossip is now kept per
  dimension as well as per village id, and Townstead village observations too. News saved before 1.8.2
  names no dimension and still matches its village id anywhere; old village observations re-seed
  silently. Generated village-culture tokens are still keyed by village id alone (`docs/ROADMAP.md`
  §3.2a).
- **Townstead's Personas keep their stories.** A villager Townstead recognises as an authored Persona
  is left on its own screen: Conversations hides its hub entry and topics for that villager, refuses typed
  chat, greetings and ambient replies with it, and refuses any selection for it on the server, however
  it arrives. A Persona's family name Townstead keeps untold is masked per player in template names and
  gossip. Townstead 0.8.0 has no public Persona policy, so recognition uses a narrow fallback pinned to
  three exact method signatures; `status` says when it is unavailable.

### Needs Townstead
Townstead 0.8.0 does not expose these, so the matching enhancements are not advertised and stay hidden:
per-entity need enablement including Root and life-stage suppression; a story and interaction policy
with viewer-scoped permitted actions and a busy-state reservation (ambient arbitration with Townstead's
own villager conversations is therefore conservative); an independent shortcut policy (the input shim
above); a keyed, per-locale emotion provider (the sidecar hook stays); individual culture and
transformation summaries (no personal culture, vampire or werewolf talk); blocked-work reasons and an
outfit summary; a tag-carrying reaction-cause factory (the one constructor used is isolated and probed);
Chronicle publication with a caller dedupe key and an account view; and a donor field on refuelling.

### Not verified
Binding probes, unit tests, the content drift gates and three dedicated-server startups are evidence of
wiring only. A packaged Forge server started, answered `/conversations compat townstead status` and
stopped cleanly with Townstead 0.8.0 (API v1 revision 2, all 26 capabilities, the Switchboard read,
events subscribed, Personas recognised, this mod's two Chronicle templates loaded beside Townstead's),
with Townstead 0.7.6 (the legacy facade, all 14 capabilities) and with no Townstead. No conversation has
been played, in a packaged client or on that server; `docs/ROADMAP.md` §2 lists the runtime matrix still
owed. Townstead 0.8.0 is published for Forge 1.20.1 only, so the NeoForge port's API v1 path has no jar
to be probed against.

## [1.8.1] - unreleased

## [1.8.0] - October 17th, 2026

Social behaviour, and Townstead. A villager meeting you for the first time now sounds like somebody
meeting you for the first time — no name they were never told, no friendship they never had — and
becoming friends takes being around rather than a pile of gifts. Hearts are still the one number you
see; what changed is what a villager may *assume* about you. And with Townstead installed, its
villagers' needs, shifts, trades, years, roots, buildings, village spirit and calendar become
something they talk about, act on and gossip about.

**Network protocol 5.** 1.8.0 and 1.7.x refuse each other, so update the server and every client
together, on either loader.

### Fixed — player feedback (2026-10-17)

Four player reports: the dialogue card and the chat log disagreed, villager speech kept replaying the
opening greeting, the player's own child talked like a parent, and a server lagged around villagers.
The diagnosis and the design are in `docs/MCAConversations-Feedback-Remediation-Implementation-Plan.md`.
Every change is mirrored to the NeoForge 1.21.1 port. None of it has been played in a real client
yet; see *Not verified* at the end of this section.

- **The dialogue card waits for the line it answers.** Nothing tied a set of answers to the villager
  line it answered: the card trusted that the last line to arrive was the right one, and MCA sends a
  turn's answers before its line. Every villager line, silent prompt and feedback block in a
  Conversations discussion now carries an identity, and each set of answers names its line. Until that
  line is on screen, choosing does nothing and the narrator says "Waiting for the villager to finish…";
  a newer line of the same conversation withdraws the card. If the line never arrives, the card becomes
  answerable after two seconds anyway, so a conversation cannot freeze. This is the change that needs
  protocol 5.
- **Villager speech no longer replays an earlier line for this mod's sentences.** MCA decides what to
  speak from the last *pooled* line any text on the client resolved. After MCA's greeting, every fixed
  line of this mod inherited it: a voice pack replayed the greeting's recording, and online
  text-to-speech read the greeting's text. Now, before chat and speech read one of this mod's lines,
  MCA's speech is pointed at that line's own key. A line without a recording in a voice pack is silent,
  as it always was; online text-to-speech speaks the line on screen. Lines that are not this mod's are
  left as MCA handles them, and any failure leaves MCA's behaviour unchanged.
- **MCA's own villager chatter reads the same in chat and in speech.** Since 1.2.0 the dialogue screen,
  the chat log and speech share one choice of a pooled line on the client's own path. A message MCA
  sends from the server still parsed the line twice, so chat and speech could pick different
  sentences. It is parsed once now, as MCA itself would parse it.
- **Typed conversations can be spoken (client option, off by default).** With `[speech]
  chatModeSpeech = true` in `mcaconversations-client.toml`, a villager's chat-mode line is handed to
  MCA's speech once, as its interaction screen does. Option lists and heart feedback are never spoken.
  It is off because each listening client sends its own request to an online voice backend.
- **Your own child talks like your child.** Checking in on your own child answered "how are you?" as a
  parent talking about *their* children ("Mine aren't. Mine are theirs."), and asking your own parent
  had a child's lines two pages deep ("I mended the fence myself"). The two family topics are now
  three:
  - *How are you holding up?* (checking in on your child) is the child talking, at their own age all
    the way down. A toddler's check-in is one exchange. A child and a teen each have their own lines
    for what they are proud of, what happened at home and a promise you have not kept. A grown child
    has pages of their own.
  - *Can I ask you something?* (asking your parent) is your parent talking, and closes on a page of
    its own.
  - *How are your children?* is new, under Relationships. An adult villager who has children talks
    about them, whoever you are to them. It is offered only when MCA's family tree records children
    for that villager.

  Typing "how are the kids" now asks the new topic, which only a villager with children takes up, so
  your own young child no longer answers it as a parent. "How are you getting on" checks in on your
  child. Topic ids and cooldowns are unchanged, so a world mid-cooldown behaves the same.
  **The Portuguese family lines were written without a native speaker and need a native reading
  before release.**
- **Maintenance no longer lands on one tick.** Every `gossipScanIntervalTicks` (30 seconds by
  default), the gossip scan, the three store prunes, the rumour sweep and the session sweep ran on the
  same tick, and at its default so did the court poll. The prunes walked every stored record, loaded
  or not, and the history prune ran forty times a day although its expiry rules are by the day. The
  work is now spread across the interval, and each piece is bounded and resumes where it stopped:
  128 residents per village per scan, 64 villagers per prune run, a new disposition or progress pass
  at most once per in-game hour, and a new history pass once per in-game day. A held villager's
  Townstead state is read once per `townsteadContextCacheTicks` instead of every tick. The change loads
  no chunks and leaves villager AI alone. Whether this was the lag players saw has not been measured.
- New diagnostics: `/conversations perf status` (op) shows what each part of this mod's server tick
  costs over the last minute and how much the bounded sweeps examined, and `/conversations perf reset`
  clears it. On the client, `/conversations client diagnose` reports which lines each surface showed,
  and `/conversations client speech-trace on|off` logs which key MCA's speech was given for each line.
- For pack authors: catalog topics accept `player_role` (what the player is to the speaker) and
  `family` (`{"has": "children"}`), both enforced by the topic gate on every entry path. Beats accept
  `context.player_role`, and there is a new dialogue condition, `conversations_family`.
  `FamilyPerspectiveTest` fails the build when a family topic reaches a line written from the other
  side. Pages moved: `conversations.topic.ask_parent.pride` and `.event` are now
  `conversations.topic.checkin_child.pride` and `.event`, and
  `conversations.topic.checkin_child.rebuffed.followup` is now
  `conversations.topic.their_children.rebuffed.followup`. The parent-voice answers of
  `checkin_child.respond` and `.followup` moved to `conversations.topic.their_children.respond` and
  `.followup`. `DATAPACK.md` (*Migration notes*) lists every page, line and intent that moved.

**Not verified.** Unit tests, binding probes against the six MCA builds and a dedicated-server start
are evidence of wiring, not of what a player sees or hears. None of the following has been run: the
card and chat agreement in each presentation, speech with the MCA Voices pack or online
text-to-speech, the family topics with real relatives, the lifecycle regressions, two clients on a
dedicated server, and a profile of the maintenance change. `docs/ROADMAP.md` §2 lists each with its
procedure.

### Added — family integration pass (2026-09-27)

- **MCA: Crime integration** (`compat/CrimeBridge`, `compat/crime/`, compiled against Crime's vendored
  compile-only API jar and loaded by name after the presence check). Four dialogue conditions —
  `conversations_crime_wanted`, `conversations_crime_band` (`lawful`/`neutral`/`outlaw`),
  `conversations_crime_jailed`, `conversations_crime_heat` — that score 0 without Crime; four context
  fields (`crime.wanted`, `crime.band`, `crime.jailed`, `crime.speaker_is_law`) that read UNAVAILABLE
  without it; a witness memory (`mcaconversations.crime.saw.<crime>`, player-scoped) written on the
  villagers Crime names as witnesses; and a **guard voice**: Crime's challenge, stand-down, filed-report
  and accepted-apology lines are spoken in the guard's own personality through Crime's new
  `CrimeDialogueHooks`, with Crime's datapack line as the fallback. Gossip is deliberately not seeded
  here — with MCA: Reputation installed Crime's incidents already reach villagers as its gossip
  candidates, and a second telling in a second voice is the duplication §30.4 forbids. `enableCrime`
  switches all of it off; `CrimeIntegrationTest` keeps every Crime import inside `compat/crime/`.
- **Townstead `[0.7.5,0.9)`**, matching MCA: Quests. Forge enforces an optional range when the mod is
  present, so `[0.7.5,0.8)` would have refused to launch with Townstead 0.8 (the release that adds
  `api.v1`) even though the binding stubs every member it cannot resolve.
- The vendored sibling API jars are current: MCA: Quests 1.7.1, MCA: Reputation 0.6.1, MCA: Crime
  0.7.5, each hash-pinned in `gradle/sibling-apis.properties`.

### Fixed — family audit remediation (2026-09-28)

- **MCA: Quests showed this mod's objective and reward as raw translation keys.** The `talk_about`
  objective and `unlock_topic` reward named `mcaquests.objective.mcaconversations.talk_about` and
  `mcaquests.reward.mcaconversations.unlock_topic`, whose text lived in MCA: Quests' lang file under the
  pre-0.4.0 `mcarealtalk` names, so no text existed for them and the offer screen, journal and quest
  card printed the keys. The text now lives here, as `mcaconversations.quests.objective.talk_about` and
  `mcaconversations.quests.reward.unlock_topic` in `en_us` and `pt_br`, and `QuestsCompatLangKeysTest`
  fails the build if a key under `compat/quests` is missing from either locale or names another mod's
  namespace.
- **Radius-local chat pins its content where the work runs.** With `chatModeLocalChat` on, the
  message's content bundle was pinned on the network thread around the submission, and the pipeline
  that ran on the server thread had none, so a `/reload` landing between two of its steps could answer
  one message from two catalogs. Both chat entry points now hand their work to one server-thread hop
  that pins inside it (`ChatModeDispatcherHopTest`).
- **The MCA probe fleet is the family's six builds.** `mca_probe_versions` adds 7.6.26, 7.7.1-beta.1
  and 7.7.1-beta.2, matching MCA: Quests and MCA: Reputation; the binding, dialogue-reload,
  gift-acceptance, constraint-vocabulary and mixin-target probes pass on all six.
- `MODMAP.md` no longer lists the `[townstead]` config keys as unread: all eighteen are read through
  `compat/Townstead`.

### Fixed — audit (2026-09-30)

The first time this branch ran on real dedicated servers (MCA 7.6.20, 7.6.26 and 7.7.1-beta.2, alone and
beside Townstead, MCA: Quests, MCA: Reputation, MCA: Crime and Serene Seasons). Findings and evidence are
in `AUDIT.md`. Every fix is mirrored to the NeoForge 1.21.1 port, and release parity is verified again
from both copies: 2,028 identical files and 191 reviewed adaptations, which now include the MCA: Crime
integration and the family-pass changes of 2026-09-27 and -28 that had never been pinned.

- **A villager kept standing still for a player who had walked away.** A hold from a chat exchange, a
  greeting or an initiative was renewed while its player was merely connected, so the villager stayed
  pinned and facing them for the whole attention window — thirty seconds by default, up to an hour as
  configured — after they had walked off, teleported or changed dimension. Those holds now drop the
  moment the player is out of chat reach (`chatModeAddressedRadius`, another level, dead), by the same
  rule that already refused their replies and dropped their queued lines.
- **`/conversations social audit` listed this mod's own 404 scenes as another pack's.** On Forge a mod's
  resources report the jar's file name as their pack, not `mod:mcaconversations`, so nothing bundled was
  ever recognised outside the unit tests, every reload recorded a `social_contract_absent` note against
  this mod, and a third-party pack's undeclared scene was lost in the list. The bundled pack is now
  recognised by its file name as well.
- **An MCA: Quests `talk_about` objective counted clicks, not conversations.** The signal fired on every
  topic cooldown written, and a topic's "again" branch rewrites a cooldown that is still running, so
  clicking one topic three times finished "three heart-to-hearts". Only a cooldown written while none
  was running counts now.
- **A load that leaves the mod with no dialogue says so.** One malformed entry in any pack refuses the
  whole content load, and at server start there is nothing earlier to keep, so every topic this mod
  adds disappears until the pack is fixed and `/reload` is run. The per-problem errors were there, but
  the only summary was an INFO line that read like a routine refusal; an ERROR now states the
  consequence and names the pack. The policy itself is unchanged and is an open decision in `AUDIT.md`.
- **The 27 `WARN Error loading class` lines on every start are gone.** Each MCA mixin names both
  of MCA's package roots, and `@Pseudo` stops the absent one being an error but not being looked up. A
  mixin config plugin (`compat/MixinTargetPlugin`) now skips a target the owning mod's jar does not
  contain before Mixin looks, and applies everything it cannot decide exactly as before.
- **Typing pings are rate-limited on the server.** Each one runs an entity search; a client that sent
  more than its one a second was served every one. Pings are now acted on at most every five ticks.
- **`/conversations chat on|off|status` answers in the player's language.** The replies were English
  literals; they are now `commands.mcaconversations.chat.*` keys in `en_us` and `pt_br`.
- The client no longer quotes the previous server's discussion in its presence heartbeat after moving
  to another server; the handle is resynchronised with the connection before every use.

### Fixed — MCA: Kingdoms rename (2026-10-01 review)

- **Kingdom gates and guild contacts work with the renamed mod.** Ultima Kingdoms became MCA: Kingdoms
  (mod id `mcakingdoms`, API package `dev.otectus.mcakingdoms.api`, facade `KingdomsFactionsApi`), and
  `KingdomBridge` and `CivicBridge` still looked for the old names: every `kingdom_gate` fell back to its
  `when_unknown` policy, `civic_contact` topics were hidden, and the guild-contact scenes refused to run
  because their `integrations` named `ultima_kingdoms`. Both bridges now resolve every class through
  `compat/KingdomsIdentity` against the installed generation, the current one first and, for one release,
  the old jar. The scenes name `mcakingdoms`, and an authored integration naming either id counts as present
  under the other (scenes, work episodes and culture tokens). `mods.toml` declares `mcakingdoms` and keeps
  `ultima_kingdoms` for one release.
- The generated content was rebuilt: `scene_generated_mcakingdoms.json` replaces the stale
  `scene_generated_ultima_kingdoms.json` intents and beats, which the compiler does not delete on its own.
- Tests: `NoUltimaStaticLinkTest` is `NoKingdomsStaticLinkTest` and refuses links to either package; the new
  `KingdomsIdentityTest` pins both name tables; Kingdoms fixtures use the `mcakingdoms` namespace.

### Changed

- **Strangers greet you like strangers.** The greeting a villager used for everyone who was not
  actively disliked called you by name and said things like "I was hoping I'd run into you" — to
  somebody they had never met. Greetings now follow the relationship: a neutral hello for someone
  they have never met, a plain "hello again" for someone they have, and a greeting of its own for a
  regular, a friend, a confidant, a spouse, a relative, somebody they have fallen out with and
  somebody who is against you. Toddlers get their own versions. Both locales.
- **Friendship needs time as well as hearts.** How close a villager treats you is now decided from
  hearts *and* from evidence that you know each other: separate days on which you actually talked,
  and the familiarity and trust the hidden disposition vector has built up. An acquaintance needs a
  little familiarity and two separate days, and no hearts at all; a friend needs sixty hearts and four
  days; a confidant eighty hearts, eight days and real trust. A generous gift to somebody you met once
  earns gratitude, not a confidant. Every threshold is a server setting under `[social]`.
- **A day counts only if something was said.** A contact day is credited when a villager actually
  answers something you chose to say, on either the dialogue screen or in chat, or accepts a gift from
  you — at most one a day, on a clock `/time set` cannot move. Opening the menu, picking a category,
  going back, being greeted, reading and the window's liveness pings count for nothing. Familiarity
  itself still moves only through the authored conversation deltas under the existing daily cap, so
  nothing is paid twice.
- **Family is family.** Being a villager's parent, child or sibling in MCA's family tree now makes
  you family, matched by UUID — the relationship band that was defined but could never be reached
  before. A relative, like a spouse, stays a relative in the middle of a quarrel: the band says how
  they speak to you right now, and the new `player.is_parent`, `player.is_child` and
  `player.is_sibling` fields, and `player.is_family`, keep saying who you are to them.
- **An unrepaired rupture now shows.** A rupture recorded between you and a villager makes them
  guarded whatever the heart total says, where before it was ignored when choosing the band.
- **Your old friends still know you.** In a world that existed before this mod kept track of your
  relationships in it — one upgraded from an earlier version, an MCA world that is only now adding
  Conversations, or one that ran with conversation history switched off — a villager who already had
  positive hearts with you, or is family, keeps treating you as they did. Whether a world counts is
  settled once, when its history file is first written: a world already a day old counts, a brand-new
  one does not. For each villager the decision is written once, at your first exchange, and nothing is
  invented to support it — no meeting, date or number of visits. Villagers you had never warmed to
  stay strangers, and `legacyRelationshipMigration` turns the import off.
- **Greetings follow the relationship, and a busy square is not a chorus.** Friends greet you as you
  pass far more often than strangers do; somebody you have hurt mostly lets you walk by. After one
  villager greets you, the others wait ten seconds (`ambientPlayerCooldownTicks`) before any of them
  may, on top of each villager's once-a-day limit. A greeting a villager volunteers no longer stops
  them in their tracks for half a minute: they carry on unless you answer.
- **Partners, family and respected strangers have their own greetings, in every personality's
  voice.** A spouse, a relative and — with MCA: Reputation — a stranger from a village that thinks
  well of you each get a greeting of their own, and every personality says it in character: the
  crabby spouse insists they were not waiting by the door, the greedy one calls you the best bargain
  they ever struck, the gloomy one admits they always half think you will not come back. Family
  greetings follow who is greeting whom: your child, whatever their age, greets you as a parent and
  never by your first name; a parent greets you as their grown child; a sibling as a sibling; and a
  toddler greets every relative alike. None of them assumes whether you are a man or a woman. The
  respected stranger's greeting is courtesy only: it never claims this villager saw what you did or
  knows your name, and a toddler still just peeks at you from behind a barrel. Both locales.
- **Regulars, friends, confidants and people you have fallen out with each have a greeting of their
  own, in every personality's voice.** Friends and confidants used to share one warm greeting, a
  regular got the same "hello again" as somebody met once, and a villager who was merely upset with
  you brushed you off exactly like one who wanted you gone. Now an acquaintance knows your name and
  treats you as a regular without claiming to have missed you — the anxious one has practised your
  name, the crabby one warns you not to make them regret learning it. A friend is simply glad to see
  you. A confidant drops the front: the confident villager admits, between the two of you, to being
  not half as sure of themselves as they look, and the peppy one asks to be not-bubbly for a minute.
  That greeting is said for you alone, so nobody nearby overhears it, and it is never romantic — your
  confidant may be married to somebody else. A villager you have quarrelled with is guarded rather
  than curt: careful, short and open to putting things right, with no wave and no use of your name,
  since a pair can be at odds without ever having been introduced. The curt greeting is kept for
  villagers who are hostile, and it no longer names you either. Toddlers have their own versions.
  Both locales. For resource-pack authors: the new pools are `chatmode.hail.acquaintance`,
  `chatmode.hail.friend`, `chatmode.hail.confidant` and `chatmode.hail.guarded`. `chatmode.hail`,
  which friends and confidants used to share, is no longer chosen for anybody and now holds only
  nameless lines; a pack that overrode it should move its lines to the pool they fit (`DATAPACK.md`).
- **A goodbye no longer contradicts the hello.** Everybody used to be seen off with the same friendly
  goodbye, so a villager who had just been guarded or cold with you would wave you off with "come back
  and tell me everything" — by name, even if they had never been told it. Somebody you have fallen out
  with now says a careful goodbye that promises nothing ("Right. We'll talk properly another time.
  Maybe."), somebody hostile is curt, and neither waves or uses your name. And your own children, of
  any age, no longer say goodbye to you by your first name: they see you off as a parent. Everybody
  else keeps the goodbye they had, and every personality voices the new ones in character — the greedy
  villager considers your account "paused", the odd one uninvites you from their dreams. Toddlers have
  their own. Both locales. The new pools are `chatmode.farewell.guarded`, `chatmode.farewell.hostile`
  and `chatmode.farewell.family.parent`.
- **Strangers, and people they have only met, greet in character.** The stranger and "hello again"
  greetings are now voiced by every personality family — the shy villager murmurs, the blunt one
  wants to know your business — without any of them claiming a friendship that is not there.
- **Nobody is addressed by a name they never gave.** MCA hands every line the player's name, but a
  villager who has never met you no longer uses it: goodbyes to strangers are nameless, and the
  Conversations hub's opening line, chat's small replies ("I'm not sure what you mean", "as you
  like", "I'll leave you be") and this mod's own additions to MCA's greeting lines no longer name you
  or claim an acquaintance, in any personality. Ask a stranger "how have you been?" and you get an
  honest answer from somebody who has not met you yet, rather than "you asked me that this
  morning". Both locales.
- **Opening the chat box turns a few heads, not the whole square.** Typing now draws a glance from
  at most the three nearest villagers, and never from one who is asleep or fleeing.
- **A villager who falls asleep ends the conversation.** A dialogue-screen discussion with a villager
  who goes to bed now closes, as `SPEAKER_UNAVAILABLE`, rather than waiting on somebody who is no
  longer there.
- **Switching chat mode off ends chat conversations cleanly.** A chat conversation that was live when
  a config reload switched chat mode off is now closed on the spot, with its own reason, instead of
  being left for its next reply to be refused. Conversations on the dialogue screen are untouched.

### Added

- **Topics you have finished with a villager stop being offered.** New server option
  `topics.hideExhaustedTopics` (default on). A topic counts as fully discussed between one player and
  one villager the first time the villager has answered a real reply inside it and the player then
  leaves through the dialogue — the leave answer or an answer back to the category. Leaving on the
  opening page, closing the screen, walking away or being brushed off by a guarded villager does not
  count. Other villagers still offer the topic and other players still get it from that villager. The
  record is kept in the progress ledger whether or not the option is on, so turning it on later hides
  what was finished earlier. Catalog rows and topic packs take a `repeatable: true` flag for topics
  that are never used up (check-ins, news, rumours, what they noticed, weather, season, the day,
  shared history, work offers, standing, and the Capitals and Townstead topics); when a category has
  nothing left the villager says so once and the page keeps its Back entry.

- Three context fields for dialogue and scenes: `social.contact` (`unmet` or `recognized`),
  `social.contact_days`, and `social.attitude` (`hostile`, `guarded`, `neutral`, `cordial`, `warm` or
  `affectionate`). Documented in `DATAPACK.md` under *Relationship bands*.
- A `[social]` section in the server config. Documented in `CONFIG.md`.
- A `social` block on scenes — `contact`, `attitudes`, `claims` (`prior_meeting`,
  `personal_friendship`, `romantic_relationship`, `family_tie`, `unresolved_rupture`,
  `shared_episode`) and `requires_known_player_name` — declares what a scene assumes about the pair
  and becomes hard eligibility: a scene whose assumptions do not hold is not a candidate at all. An
  unknown claim is refused rather than ignored, and the bundled content compiler refuses a line that
  names the player without declaring it. Documented in `DATAPACK.md`.
- `/conversations social inspect` (operators): the facts, roles, band, contact, attitude, greeting
  and farewell pools and thresholds the social model derived for the nearest villager and you.
- `/conversations social audit` (operators): the scenes other packs added without a `social` block,
  by pack. They load and play exactly as before — nothing is refused or hidden — but nothing checks
  what they assume about the player, and the list says where to add one. Each such pack is also noted
  in the reload diagnostics (`social_contract_absent`).

### Townstead

Townstead's needs, schedules, calendar, roots, professions, skills, buildings and village spirit are
now conversation state. Conversations only reads them: Townstead stays the authority on every one,
and without Townstead installed nothing below changes a line.

- **Five dialogue conditions.** `conversations_townstead_available` gates on a bound capability,
  `conversations_townstead` compares one allow-listed field (needs, schedule, life stage, profession,
  personality, calendar, building, origin, spirit) with a typed operator, and
  `conversations_townstead_tags`, `conversations_townstead_spirit` and `conversations_townstead_skill`
  read Townstead's own context tags, village spirit and learned skills. They are registered on every
  install, so a pack using them loads without Townstead; there each one is simply false, and a
  malformed one is refused rather than read as true.
- **A `townstead_fit` check term.** A dialogue check may name Townstead tags that help or hinder it —
  a well-fed villager hears a request more kindly, an exhausted one less. The term is clamped to
  `maxCheckFit` and is exactly zero without Townstead, so no existing check moves.
- **Eighteen `townstead.*` context fields and twenty-three `%townstead_*%` template values** — the
  need to speak about first, the current activity, life stage, trade level, building, species, village
  spirit, month and weekday among them — each with a neutral fallback line in both locales.
- **One calendar, not two.** `calendarSource` now decides who says what season it is: in `AUTO`,
  Townstead's calendar when it names a season, then Serene Seasons, then the built-in cycle. Festivals
  on a Townstead calendar come from a new reloadable `townstead_holidays` mapping, shipped for
  Townstead's four calendar profiles. A day no mapping names is no festival at all, rather than the
  old fixed cycle laid over an unrelated calendar, unless `useLegacyHolidayFallbackWithTownstead` is
  set.
- **Custom personalities keep their names.** An interiority profile for a namespaced personality is
  no longer collapsed onto its bare path, so two packs' `reserved_scholar` are two profiles. A
  Townstead custom personality uses its own profile when a pack authored one, then the profile of the
  MCA personality it is based on.
- **Villagers react to how a conversation went.** A reply that lands, amuses, helps, stings, is
  refused or goes awkwardly can now play one of thirteen heart-neutral Townstead reactions — a wave
  on greeting and farewell, a clap, a pointed finger, a facepalm, tears. Content may name one with
  the new `conversations_townstead_react` action; otherwise the reply's check tier, outcome and stance
  choose, and an ordinary accepted line plays nothing. Each reply settles once, after all of its
  actions have run, and plays at most one reaction, whatever order the actions were written in.
  Reactions need Emotecraft, which is the only animation backend Townstead has; without it nothing
  plays and nothing else changes.
- **Townstead sees the hearts you actually got.** After a conversation changes hearts, Townstead is
  told the measured change — what MCA really applied, including a sensitive villager's doubled
  loss — so its `heart_increased` and `heart_decreased` tags are true.
- **Chat counts as a conversation.** A typed-chat conversation now opens and closes Townstead's
  dialogue state the way its own dialogue screen does, and closes it on farewell, mute, a new
  partner, logout, the conversation ending, or the chat window lapsing.
- **A villager's day shapes chat.** Someone asleep, collapsed, in a need emergency, in danger or in
  another player's conversation no longer greets you as you pass, and the day's greeting is kept for
  later rather than spent. Ask a villager at work, or worn out, in chat for a long or personal
  conversation and they say they are in the middle of something instead of starting it; small talk still works,
  and a collapsed villager manages nothing more. Collapsed and mid-reaction villagers do not answer a
  remark to the crowd, at most one villager at work does, and chat attention never stops a villager
  Townstead is animating, and only turns one at work to face you rather than stopping them. All of it
  follows `scheduleRespectEnabled`.
- **A gift that helped is known to have helped.** A tick after a gift is accepted, the villager's
  needs are read again; only if Townstead's own hunger, thirst or fatigue improved does the villager
  remember it (`mcaconversations.gift.relieved_hunger`, `relieved_thirst`, `helped_recovery`, for a
  quarter of a day) and look grateful. Conversations never fills a need, and a helpful gift earns no
  extra heart.
- **The village talks about its own.** The gossip sweep now notices ten kinds of Townstead news: a
  neighbour in a real hunger, thirst or exhaustion emergency, a collapse, a recovery from either, a
  step up in a trade, a newly learned skill, a new stage of life, a birthday, a building finished or
  gone, and the village's spirit changing character. Every one has lines in all five gossip voices
  (ordinary, discreet, teenage, childish and close-neighbour) in both locales. It is kept quiet on
  purpose: the first sight of anybody or anything says nothing, a crisis is news once and stays a
  crisis until every need is comfortable again, the same villager's next crisis waits
  `needCrisisCooldownDays`, a recovery is news only after a crisis was, a building is gone only once
  `buildingRemovalConfirmScans` sweeps agree, and a villager who could not be read has not changed.
  Nobody gossips about fertility, genes, heritage or a need's actual numbers. Buildings and spirits
  are named in the listener's language through Townstead's and MCA's own translations.
- **"Life here".** With Townstead running, the conversation hub gains a *Life here* category of
  eight topics — how a villager is keeping, how their days run, their trade, the years, their
  people, the places they call home, what the village is becoming, and the calendar — each with an
  always-available opener and scenes that answer to Townstead's own state: somebody running on an
  empty stomach, somebody so tired the ground looks soft, somebody mid-shift, a trade level named in
  Townstead's words, the building they are standing in, the village's spirit, today's date, a
  festival. All eight can be typed in chat as well as clicked, in both locales, and each has a
  personality voice for its opening lines. Without Townstead the category and its topics are not
  offered at all.
- **Townstead in familiar conversations too.** *How's your day* knows when a villager is mid-shift,
  *the season* can go by Townstead's calendar, and *life* has something to say from the later years.
- **Emotion in Townstead's dialogue screen.** Some of these lines carry Townstead's typewriter
  effects — a sleepy drawl, a whisper, a flash of temper — inside Townstead's own dialogue screen
  only. The tags live in a separate client file (`assets/mcaconversations/townstead_emotions/`), so
  chat mode, system chat, text-to-speech and MCA's screen still show clean text; Townstead's own
  tags always win; and with Townstead absent or changed, the screen simply shows the plain line.
- **Diagnostics.** `/conversations compat townstead status` for anyone; `probe`, `snapshot` and
  `explain <question> <answer>` for operators, and `snapshot genes` at level 3 for heritage and
  inheritance detail; `/conversations compat namespace` names the MCA package root this build bound.

### Compatibility

- Saves: each pair gains an optional `contact` record, written only after its first credited
  exchange, and the history store gains one flag marking whether the world predates the social model.
  The history schema is still 1, so this build and 1.7.x read each other's files. A 1.7.x build
  ignores the new keys, and drops them if it saves the world; opened again under 1.8.0, such a world
  is treated as an upgraded one and each pair's contact record starts over.
- Content gated on `conversations_relationship` sees the new bands. In an upgraded world the
  heart-based bands are preserved for existing relationships; new ones have to be lived.
- Interiority: a profile authored under a namespace other than `mca` or `minecraft` (for example
  `mypack:odd`) used to replace the bare `odd` profile, and now defines a profile of its own. A
  profile id that is not a valid personality id is refused with the rest of the reload.
- A new datapack directory, `townstead_holidays`, is staged with the rest of the content bundle: a
  malformed mapping refuses the reload like any other section.
- Gossip saves: the gossip file gains a format number, a `townstead` section of plain observed
  values, and optional bounded attributes on an event. A pre-1.8.0 gossip file loads as before. A
  1.7.x build skips the new event types, ignores the rest, and drops them if it saves the world.
  Removing Townstead leaves the section untouched, so re-adding it carries on where it stopped.
- Catalog topics accept a strict boolean `townstead`; a topic carrying it is offered only while
  Townstead's content is live. The `village` chat intent no longer answers questions about a
  village's *spirit*, which now belong to *Life here*.
- The MCA binding gains two members, `Village.getBuildings` and `Building.getId`, present in every
  supported MCA version (checked against 7.6.20, 7.7.0-beta.2 and 7.7.1-alpha.2).
- **Network protocol 5** (`network_protocol` in `gradle.properties`). Choice offers carry the sequence
  number of the line they answer, so a 1.7.x client and a 1.8.0 server, or the reverse, are refused
  by the channel with a clear rejection rather than a misread packet. Saves are untouched by the
  feedback work: no history, progress, disposition or gossip format changed. The speech members the
  client binds (`CommonSpeechManager`, `DialogueType.applyFallback`, `SpeechManager.onChatMessage`)
  are present and identical in all six probe builds, which the binding probe replays.
- **Both loaders ship 1.8.0 together.** The NeoForge 1.21.1 build carries the same Townstead and
  social behaviour and content; its only differences from this build are recorded, with reasons,
  in `tools/parity/parity-1.8.0-adaptations.json`. Players need the 1.8.0 jar too, whatever the
  protocol allows: the new lines are in its client-side language files.

## [1.7.3] - unreleased

Ultima Kingdoms support. Villages now belong to kingdoms and guilds have villagers who speak for
them, and a topic can be offered only where that is true. This release is about those restrictions
holding on every way into a conversation, and failing closed when Ultima cannot answer.

A build of this code was distributed inside Ultima Kingdoms' own integration packs under the version
number 1.7.2. It is the same source as this release apart from the three fixes listed under *Fixed*;
replace that jar with this one. The network protocol is unchanged at 4, so a 1.7.1 or 1.7.2 client
still pairs with a 1.7.3 server.

### Added

- **A topic can belong to a kingdom.** A catalog row or topic pack may carry a `kingdom_gate`: which
  kingdoms, judged by whose residence or origin, and optionally how the player stands with that
  kingdom's faction. The topic is then hidden wherever the gate fails, before it is ever offered — in
  the dialogue screen, a direct submission, a numbered reply, typed chat and the dynamic hub alike.
  The same gate is available one level down as the `conversations_kingdom` result condition, so a
  topic everybody can open can still have a villager born in one kingdom talk about home differently
  from their neighbours. The gate's shape is published as a JSON schema at
  `assets/mcaconversations/schemas/kingdom_gate.schema.json`, and an unknown key or a malformed id is
  refused at reload rather than quietly read as "no restriction".
- **Guild contacts.** A villager Ultima has appointed to speak for a guild can now be asked about it.
  The new `guild_contact` topic (Village category, adults only) explains what the guild can do for
  you and, if you qualify, puts in a request for an introduction to another chapter or for the
  guild's commissions. Ultima decides whether you qualify and where an introduction leads; the
  villager only relays its answer, to you alone, and never learns or repeats the destination. Asking
  moves no hearts, no disposition and no opinion: being qualified by an institution is not the same as
  being liked by the person at the counter.
- **For pack authors:** `civic_contact` on a topic, the `conversations_civic` action (and
  `civic_action` on a topic-pack reply, which compiles to it), eleven `civic.*` context fields and the
  `civic_organization` template variable. All of it is documented in `DATAPACK.md` under *Kingdom
  gates and civic contacts*.

### Changed

- **One gate for every way into a topic.** The catalog's age allow-list, the kingdom gate and the
  civic-contact requirement are now decided by a single `TopicGate`, and every entry path asks it —
  including the dynamic hub, which used to check age on its own.
- **A starter on somebody else's question is protected too.** A dialogue-screen submission is now
  routed through this mod's one-shot executor whenever its question and answer are a catalog starter,
  not only when the question is one of this mod's own. A topic a pack merges into MCA's `greet`, or
  into a category page of its own, can no longer be submitted past its gates by a crafted packet.
- **A gate that cannot be evaluated hides what it guards.** If the answer-list filter fails, every
  starter carrying a kingdom or civic restriction is removed from the menu; age-only and unrestricted
  answers are left as MCA offered them, as before. A kingdom gate whose Ultima call fails is a closed
  gate, whatever its `when_unknown` says.
- **"Unavailable" and "zero standing" are no longer the same answer.** The Reputation bridge can now
  report that a local standing could not be resolved at all, which a faction-standing gate needs in
  order not to treat an unknown community as a neutral one.
- A topic's opening line now receives the template variables its `funnel.open.vars_used` declares,
  which the generated guild-contact openers rely on for the guild's name.

### Fixed

- **A typo in `civic_contact` no longer opens a civic topic to everybody.** The flag was read leniently,
  so `1`, `"yes"` or any other non-boolean value became `false` — an ungated topic. Anything but a JSON
  `true` or `false` is now refused, at generation and at reload.
- **The answer-list filter can no longer throw into MCA.** Its recovery path read the catalog again
  unguarded; a second failure there would have escaped into MCA's own answer listing. It is now
  contained and logged once.
- **A guild request that never reaches Ultima says so in words.** With Ultima Kingdoms absent the
  reply used a translation key only Ultima ships, so a player would have seen the raw key. It now uses
  `mcaconversations.civic.unavailable`, in both locales.

## [1.7.2] - unreleased

MCA: Reputation 0.6.0 adoption. A village can now say what a player is *known for*, separately from
how much it likes them — and this release is about villagers only ever drawing on the part of that
they personally heard.

### Added

- **Villagers can remark on what they know you for.** With MCA: Reputation 0.6.0 installed, a
  villager who has actually heard about something you did can raise it: the one who was told you
  stood your ground says so, and the one who was told somebody got hurt says that instead, to your
  face rather than behind your back. Both lines are filtered through what *that villager* knows, so a
  resident who has heard nothing says nothing, and neither line is warmth: being widely known is not
  being liked, and hearts, familiarity and who is willing to marry you are untouched by any of it.
- **A new dialogue condition, `conversations_reputation_profile`.** Packs can ask what the village as
  a whole can say about a player (`"scope": "community"`) or what one villager knows
  (`"scope": "speaker"`, the default): a recognition floor or ceiling, a recognition tier, and up to
  sixteen facet clauses with their own evidence requirements. Every clause is ANDed, an unknown facet
  id fails closed, a facet with no evidence behind it does not satisfy a "not violent" gate by
  accident, and a question nobody can answer scores zero so the pack's own fallback branch runs — it
  never quietly becomes the village's answer to a villager's question. Registered with or without
  MCA: Reputation installed, like its two siblings. See `DATAPACK.md`.
- **Three context fields for the same facts**, usable from `conversations_context` and from scene
  conditions: `standing.speaker_knows_player`, `standing.speaker_recognition_tier` and
  `standing.speaker_known_for`. All three read unavailable without MCA: Reputation or without its
  profile layer, so a profile-gated scene hides itself rather than firing on a false.

### Changed

- **An apology is paid for once, however many people you say it to.** The identity a conversation
  deed was recorded under named the villager standing in front of you, so the same apology could be
  repeated to a different resident for a fresh reward — while a second, unrelated grievance could not
  be apologised for at all, because the menu decision alone was the whole identity. A conversation
  deed is now delivered under an operation identity that names the decision and the exact incident it
  answers: one apology per grievance, every other grievance still addressable, and a replay after a
  reconnect or a reopened screen recovers the first answer instead of paying again. A decision that
  amends an earlier one now supersedes its predecessor rather than stacking on it, and an apology for
  something this villager has never heard of records nothing at all.
- **The villager is a real witness and a real speaker.** A deed the villager was present for is
  recorded with them as a witness, and the incident it answers is selected through their own
  knowledge rather than from the village's ledger, so nothing a resident has not heard about can be
  apologised for or reported to them.
- **One standing term in a check, still, and now the facet-aware one.** Where MCA: Reputation can
  answer per villager, that answer already carries their reading of what you are known for, so it
  replaces the village-level term rather than adding to it — the ±8 ceiling on public standing in a
  TRUST or RESPECT check is unchanged, and a check still cannot be carried by standing alone.
- **Optional operations are negotiated, not guessed.** The integration asked MCA: Reputation once,
  reflectively, whether it had one method; it now reads that mod's own capability report, so nine
  optional operations are used when they exist and fall back cleanly when they do not. A build too old
  to report its capabilities keeps the village-level behaviour it always had.
- **A resolved or corrected story is not retold in its old form.** A deed a later one absorbed, or one
  the village decided did not happen, is no longer offered as village talk.
- Vendored MCA: Reputation API jar refreshed to 0.6.0 (`libs/api/mcareputation-0.6.0-api.jar`,
  hash-pinned in `gradle/sibling-apis.properties`). The API version it declares is still 1, so this
  build's handshake with it is unchanged, and MCA: Reputation remains entirely optional.

## [1.7.1] - unreleased

Conversation stability. A dialogue that ends because the player walked away must end on the client
too: the explanation belongs to the conversation that produced it, and nothing it leaves behind may
follow the player to the next villager.

### Fixed

- **An explanation from one villager no longer takes over the next villager's screen.** Walking out
  of range mid-answer clears the offer and leaves a short explanation in its place, deliberately, so
  the card does not vanish under the cursor with nothing said. That shell has no offer attached, and
  the screen's teardown only looked for a live offer, so closing the window left the sentence behind
  on the client — and the ownership gate that decides who draws the dialogue never asked which
  villager it belonged to. The next villager the player spoke to inherited it and showed the stale
  explanation instead of their own dialogue, with MCA's own menu suppressed underneath. Offers and
  the explanations they leave now name the villager whose screen received them; an interaction screen
  shows only what its own villager owns, and closing one retires the offer and the explanation
  together while leaving a chat conversation untouched. A screen that is replaced rather than closed
  — MCA's family tree button does exactly that — is reconciled against the window, and a newly opened
  screen inherits nothing from the one before it.

### Added

- **Every conversation now has a name, and every message says which one it belongs to.** Until now a
  packet could only say "this player's current conversation", which is why a click from a window that
  had just closed was answered against whoever the player had turned to next. The server now tells the
  client which discussion it has accepted, and every answer, topic return, close and liveness ping
  quotes that name back. Anything naming a conversation that has ended — a click, a close, a ping, an
  explanation — is refused and nothing else: the exchange the player is actually in keeps its card,
  its villager and its place. Refusals stay refusals, too; a duplicated or late answer never closes a
  conversation that is working.
- **You can walk while you talk: sixteen blocks, with a second's grace out to twenty-four.** A
  graphical conversation used to be governed by a fixed eight blocks that nothing could change and
  nobody was told about — a step too far and the next answer simply failed, with the window still
  open as if nothing had happened. The distance a conversation may be *continued* at is now sixteen
  blocks and configurable, standing exactly that far apart counts as in range, and between sixteen
  and twenty-four there is a second in which the card stays readable and a step back inside picks
  the conversation up where it was. Nothing may be *done* from out there — an answer or a topic
  change is refused until you are back in range — and past twenty-four blocks the conversation ends
  at once. Opening a conversation is untouched: it still takes an ordinary interaction at MCA's own
  reach, so none of this lets anybody start talking from across the square. Chat mode keeps its own
  hearing radii, which are a different question and were left alone.
- **A window that vanishes gives the villager back.** A graphical conversation deliberately has no
  reading timeout, which left the server no way to tell a player reading a long reply from a client
  that had crashed — and a villager could stand attending nobody indefinitely. The open window now
  reports itself on a quiet cadence, and a discussion that stops reporting is closed and its villager
  released within five seconds. Nothing waits for the client to agree: a crashed or malfunctioning
  one cannot keep an NPC pinned by declining to acknowledge the ending.
- **Villagers now stay put and look at you for the whole discussion.** An accepted conversation
  stops the villager's own walking — wandering, following, setting off for work, crossing the village
  on their schedule — and turns them to face whoever they are talking to, for as long as the
  conversation lasts: reading for several minutes, changing topic, opening the history drawer, none
  of it loses them. MCA's own walk-toward-you step is cancelled at its source rather than undone
  afterwards, which is what a villager who drifted away mid-sentence was winning against before.
  Staying put means exactly that and nothing more: the villager is not invulnerable, still falls,
  still takes knockback, and is never teleported back to where they were standing — anything that
  actually shoves them out of range simply ends the conversation the ordinary way. Ending the
  discussion hands them straight back to their own schedule, and returning to the topic list is not
  ending it. `holdVillagerDuringInteraction` turns the standing still off and keeps the facing.

- **Another player can take the conversation over, and the villager simply turns to them.** A
  villager has one person they are talking to, and until now a second player walking up argued with
  the first one's conversation instead of replacing it. An accepted interaction from somebody else
  now hands the villager over in a single step on the server: they keep standing exactly where they
  are — there is no moment in between in which they are free to walk off — and turn to face whoever
  just spoke to them. The first player's window closes saying the villager is speaking with someone
  else, and their card, their pending reply and anything their conversation had queued go with it.
  The second player starts a conversation of their own and inherits nothing: no thread, no choices,
  no history belonging to the first. Nor can the first player's client reach the new conversation
  afterwards — a late close, a liveness ping, a click on the card that has already gone, even MCA's
  own close arriving on their connection, all refused, with the villager still held by the person
  actually talking to them. A villager who has just been attacked can be taken over by nobody until
  the delay has run, and repeated opens of the same villager by the same player are limited, so a
  stuck right-click cannot flicker a villager between owners several times a second. Bystanders and
  group dialogue are unchanged: neither of them is an owner.

### Changed

- **An attack ends the conversation, and the conversation cannot come back.** Being hit used to
  pause the hold for as long as the villager flinched and then take them prisoner again the moment
  the flinch ended — which is how a villager who should have been running from a zombie stood in
  place to finish a sentence. Any blow now ends the discussion outright: the window closes, the
  pending reply is dropped, the villager is released the same instant, and there is nothing left
  anywhere that could resume. A hit that armour or a shield absorbs counts, a hit from anything at
  all counts — the zombie behind the villager is the case that matters most — and one blow ends the
  conversation once however many ways the game reports it. A villager already fleeing is released the
  same way (`interruptOnImmediateDanger`), and none of it is a snub: no hearts move, and MCA's own
  crime and reputation handling stays the only thing that decides what attacking a villager means.
  This no longer depends on the conversation-states feature being switched on, because being free to
  run away is not a feature.
- **After an attack, that villager will not talk again for five seconds.** Long enough that the
  player who just swung cannot immediately pin the villager they hit, short enough that a genuine
  apology is only a moment away; `attackReopenDelayTicks` sets it, and continuing danger keeps
  refusing regardless. The delay belongs to the villager, so a bystander cannot pin them either.
- **A guard who is attacked mid-conversation still fights back.** `attackedBehavior` defaults to
  `NATIVE_COMBAT`: the conversation ends and MCA's own reaction is left completely alone, profession
  and all. Servers that would rather see every villager break away first can set `RETREAT`, which
  drops any attack target the villager had just acquired and puts them straight into their panic
  behaviour instead.
- **Turning chat mode off no longer lets villagers walk away from their dialogue window.** Chat
  mode's own engagements and the glances of somebody typing nearby end with it, as they should; a
  graphical conversation never had anything to do with chat mode and now keeps its villager on a
  server that runs with it disabled.
- **Ending a discussion now ends MCA's side of it too.** MCA used to be left believing a window was
  still open on a villager this mod had already released, which blocked its own interaction handling
  until something else noticed. The teardown now closes MCA's interaction as well — but only while
  that interaction still belongs to the player whose discussion ended, so it can never shut a window
  somebody else is reading.
- **The choice channel is now protocol 4, and 1.7.1 does not pair with 1.7.0.** The channel requires
  an exact match, so a 1.7.0 client is refused by a 1.7.1 server and vice versa — deliberately, and
  with a clear rejection rather than a misread packet. Update both sides together; on a dedicated
  server that means the server jar and every player's jar, and both loaders' builds publish together.
- **The server, not the screen, now decides which villager a dialogue belongs to.** A graphical offer
  used to be recorded against no villager at all, leaving the client to infer one from whichever
  window happened to be open. The villager now comes from MCA's own record of who is interacting with
  whom, at the moment MCA accepts the interaction, so an offer names a real speaker before it is ever
  sent. Closing the window tells the server so directly, instead of the ending having to be inferred
  a few seconds later.
- **Closing your window can no longer end somebody else's conversation.** MCA's own close request
  names a villager and nothing more, and acts on it without checking who sent it — so after a villager
  changed hands, the previous player's window closing took the villager away from the player who was
  mid-sentence with them. That close is now refused when it comes from someone who is not the
  villager's current partner, and left completely untouched for any villager this mod is not managing.
- **A conversation's queued lines now end with that conversation, and only that one.** Deferred
  villager replies were cancelled per player, so an ending swept up anything the player's *next*
  exchange had already queued. Each queued line is stamped with the conversation that produced it.
- **A conversation that ends can no longer hand back a villager somebody else is talking to.** Ending
  a discussion released the villager by name alone, so on a shared server the tail end of one
  player's conversation — a delayed close, a timeout swept a moment late, a logout — freed a villager
  who had already turned to somebody else, and that second player's partner wandered off
  mid-sentence. Each accepted discussion is now identified in its own right, the server records who
  is talking to whom on both sides of the pair, and a villager is released only by the discussion
  that actually held them. The same identity makes an ending arriving late harmless: a close for a
  conversation that has already been replaced — including one between the same player and the same
  villager, reopened — is ignored instead of tearing down the conversation that replaced it.
- **A conversation that fails to end tidily still ends.** Teardown now runs as ordered, independently
  guarded steps, so a step that fails cannot leave the ones after it unrun; whatever else goes wrong,
  the villager is handed back and the pair can start again immediately. Ending a topic is still not
  ending the conversation: returning to the topic list leaves the player standing there with the
  villager still attending, exactly as before. Each ending also carries a permanent identifier rather
  than its position in a list, so the reason a conversation closed survives future versions, and six
  new ones name endings the server could previously only describe as something vaguer: the screen was
  closed, the player turned to another villager, another player took over, the villager was attacked,
  the villager left the loaded world, or the villager had to flee immediate danger. None of them
  carries any social meaning — a technical ending is still never a snub.
- **Reading for several minutes no longer loses you the villager.** The idle sweep protected a
  conversation only while an unanswered card was on screen, so a player between topics, or reading
  the history drawer, could have the conversation swept out from under them for the crime of not
  clicking anything. While the window is open and reporting itself, the sweep leaves that discussion
  alone entirely; it ends when the conversation ends, and not on a stopwatch.
- **A conversation the server ends now closes the window it was being read in.** Until now the
  terminal message retired the card and left the empty shell standing, so the only way out of a
  conversation that was already over was to close it by hand. The matching window now closes itself,
  saying why where a refused answer would have said why it lapsed — too far apart, or the villager
  cannot carry on — and only ever the window belonging to the discussion that ended. It sends the
  server no close of its own for an ending the server is the one that announced.
- **Eight new server settings for how long a discussion lasts.** In the server file under
  `[conversation]`: `continueDistance` (16.0) and `immediateCloseDistance` (24.0) with
  `distanceGraceTicks` (20) between them, `guiLeaseTicks` (100) for how long an open window may go
  without reporting itself, `holdVillagerDuringInteraction` (true), and the safety trio
  `attackReopenDelayTicks` (100), `attackedBehavior` (`NATIVE_COMBAT`, with `RETREAT` as the
  alternative for servers that would rather a guard broke off) and `interruptOnImmediateDanger`
  (true). Every one of them is documented in CONFIG.md; the cadence the window reports itself on
  stays an internal constant, because the lease is the number that decides anything.

## [1.7.0] - unreleased

Refinement release: all ten stages of the refinement plan, shipped as one version.
Stable dialogue geometry with keyboard reading and held-confirmation arming; named choice outcomes
with one teardown path and client-free packets; the restrained card as the default presentation; a
documented reload transaction boundary with probe fixtures; continuity-aware scene admission; the
delivered history drawer, the presentation pane and plain-language availability sentences;
identity-neutral authored voice; one reload, one published bundle; safe continuation through existing
threads; and a bounded follow-through content slice, eight encounters in four topic packs and one
profession pack, in both locales, in place of the deferred large expansion. The network protocol moves
to 3 and the recommended presentation defaults change for new installs; stored settings are kept.

### Changed

- **Both loaders share the 1.7.0 behavior and content.** The NeoForge parity pass also carries
  terminal-reply menu recovery, bystander eligibility and accepted-only single-item gift tracking
  into both versions. See `docs/PARITY-1.7.0.md` for the complete validation record.
- **History and presentation replace the response list while open.** The renderer previously drew
  answers and number badges beneath the translucent utility surface, leaving both sets of text
  visible. Only the active document is now drawn in the response viewport; closing the utility
  restores the answers without moving the card or the villager's line.
- **Coming back to a subject lands where its author said it should.** A thread template has always
  declared the scenes a subject may be picked up in, and nothing read them: continuing depended on a
  scene that happened to open the same thread, which meant the line written for returning after four
  days was often not a candidate at all. The scenes a pair's own threads name are now evaluated
  first, under the same gates, the same slot binding, the same recency suppression and the same work
  bounds as everything else — an ordering, not a weight, and not an exemption. Nothing replays the
  starter the player already answered, and nothing restores a response index: the resume scene is
  where the conversation resumes.
- **A continuation that cannot be established is declined, not improvised.** Before the villager
  offers to continue anything, the thread is revalidated against the content actually loaded: the
  template still exists, still describes the same subject under the same topic, still names a scene
  the catalog holds, and its retained episode is unexpired and in a state that scene accepts. Cooldown, lapsing and the resume
  budget are checked with it. Any of those failing means the subject is simply not raised — no
  invented middle, no assumed check result, no follow-up fact the villager was never in a position
  to observe. The same rule removes a menu entry that would have opened nothing.
- **The continuation label says less.** The entry now reads as "about what we were discussing", with
  the domain named only where the hub already allows it and the personal entry naming nothing at all.
  A villager has no way of knowing whether the player left four days ago or was interrupted
  mid-sentence, so the button no longer implies one; the authored scene says what was going on. Both
  locales are updated, and the phrases chat mode matches follow the new wording.
- **One reload publishes one body of content, or none of it.** Eleven datapack listeners each
  published their own section the moment they had one, so a pack with a typo in it left the beats at
  their old contents, the topics partially replaced, and the content generation advanced over the
  top of both. A reload is now staged whole, cross-validated, and published as a single bundle with
  a single generation. A rejected reload changes nothing: the previous topics, beats, scenes,
  intents, professions, interiority, identity tokens, culture and narrative templates all stay in
  force together, and so do the executable questions MCA parsed for them, so an answer card a player
  is still looking at can still be answered. A malformed entry is a refusal rather than a silent
  drop, because dropping it was how a working catalog got replaced by half of one.
- **A reload diagnostic names the resource that caused it.** Every problem carries the attempt, the
  generation it was aiming at, the listener, the directory, the resource, the pack it came from, a
  JSON pointer to the offending member, and the line and column when the failure was a syntax error.
  Fields that genuinely are not knowable are recorded as unknown rather than guessed. Each reload
  ends with one summary naming the verdict, the previous and published generations, how many
  executable questions were retained, and whether the retention hook was observed at all. A single
  bad resource is reported once, not once per reference derived from it.
- **A refused answer says which thing went wrong.** Every rejection used to clear the card as
  "expired", whatever had happened. A reply is now refused as content reloaded, speaker unavailable,
  out of range, requirements changed, or execution failed, and the card leaves the sentence on
  screen with one safe action — back to topics where that is still viable, otherwise close.
- **A failed action is never reported as a success.** The consumed signal used to be sent from a
  `finally` block, so an answer whose action threw, and an answer MCA's engine declined to run, both
  told the client they had worked. Execution now reports its own result on both frontends: an offer
  is claimed exactly once before anything runs, a thrown or refused action ends the exchange through
  the single teardown path as a contained error, and any follow-up card that a half-completed action
  managed to schedule is cleared with it. Nothing is retried, replayed or assumed rolled back.
- **A stale packet can no longer dismiss a live decision.** A rejection is matched to the offer it
  answers, so a delayed refusal of an old card leaves a newer one standing, and a decision replaced
  unanswered is reported as superseded rather than as consumed.
- **Villagers stop broadcasting lines nobody classified.** An utterance's audience is decided before
  it is scheduled, from that utterance and that speaker. Recorded confidences, personal disclosures,
  sensitive static lines, and anything whose privacy is simply unknown are said to the player they
  were said to; only lines classified as safe to overhear reach bystanders, and a second speaker's
  line is never judged by another turn's metadata.
- **The choice packets no longer name client code.** Both server-to-client choice packets handed
  their payload to a client class directly. Decoding and channel registration stay common, and the
  physical client installs the handler during client setup, so a dedicated server never has the
  class in reach. The clear packet also carries stable result identifiers instead of enum ordinals,
  and an identifier a build does not recognise clears silently rather than dropping the connection.
  The channel protocol moves to 3, declared in `gradle.properties` like every other version string.

- **The response card stops moving between turns.** The panel, the question region, the response
  viewport and the footer are now computed from the window, the GUI scale, the font and the style
  alone. They no longer follow the number of answers, the length of the question, the current page or
  the offer revision, so an answer does not slide out from under the pointer when the villager says
  something shorter, and paging no longer resizes the card. The frame is recomputed only when the
  window, the GUI scale, the font, the resource pack, the language or the style changes.
- **Every response is laid out in full.** The card reserves the response space for the whole offer
  and shows each answer at its natural height inside one scrolling viewport; nothing shrinks the
  font, shortens authored text or drops an answer. Pages are still packed to fit, and an answer taller
  than the whole viewport scrolls inside it instead of being cut. The previous per-row scrollbar is
  gone: there is one response scroll, so a long answer can be read without holding the pointer on it.
- **The question has its own reading region.** A question longer than its region scrolls inside a
  clipped area with its own scrollbar. The wheel belongs to whichever region it is over, including at
  the top and bottom of that region: scrolling the question can no longer turn the answer page, and
  neither can a wheel event the card does not otherwise use.

- **The villager's own voice no longer assumes a gender.** The outlaw pack described itself as "a
  woman doing sums at her own table" and thanked the player with the feminine "Obrigada", while its
  applicability names only the profession and adult age. Those lines, the "woman who mends carts"
  pair, a "says she has changed" self-reference and the plural-capable watcher slot lines were
  rewritten identity-neutrally in both locales without flattening the character; the same class of
  line was repaired in the mercenary, armorer, weaponsmith and werewolf-expert packs. Repairs live in
  `src/content/` and the generated resources were regenerated. The remaining corpus-wide Portuguese
  first-person agreement (`Obrigada/Obrigado`, `cansada`, `pronta`, ...) is recorded in the release
  ledger as open coverage.
- **New installations get the restrained card.** With no value recorded, `dialogueMenuStyle` is now
  `MINIMAL` and `motionMode` is `REDUCED` — the same numbered menu, the same input, drawn flat and
  animated only when it opens and closes. This reaches an absent key only: Forge writes every option
  into `mcaconversations-client.toml` the first time it saves the file, so an existing installation
  already states both keys and keeps them. A stored `RESPONSIVE` or `FULL` is a choice and is never
  read as a stale default, and `numberedResponses = false` still overrides everything with MCA's own
  menu.
- **Reduced motion is now a fade and nothing else.** Under `REDUCED` the card fades in when the menu
  genuinely opens and out when it closes; focus, selection, expanding a clipped answer and turning
  the page happen at once. The entrance is keyed to the lifetime of the menu rather than to each
  offer, so a slow turn between two questions is the card waiting rather than closing and reopening,
  and a new question replaces the text without moving or re-fading the panel. Under `FULL` the
  responsive card is unchanged, including its per-question row cascade.
- **MINIMAL says more with the same few rectangles.** One hairline marks where the villager's line
  ends and the answers begin, the backing carries more contrast behind the text, and a focused row is
  a fill plus a two-pixel mark in its own left gutter: the whole row is the click target, and the
  numeral and answer text sit at the same coordinates focused or not. A confirmed choice adds a white
  outline, so the two states still differ by more than a shade of grey, and there is still no
  portrait, no badge artwork and no pop-out.
- **README describes the card that ships.** The panel is flat backing fills and gradients, not the
  vanilla `options_background.png` dirt the README still claimed; the number badges and page buttons
  are still nine-sliced from `widgets.png`. Motion settings are described as Conversations-owned
  effects, and Townstead keeps its own screen, camera and typewriter.

### Added

- **The dialogue directory is validated before MCA applies it.** Half of this mod's shipped content
  is dialogue JSON that MCA's own listener owns, and nothing here used to read it. The reload now
  indexes the effective `dialogues/**` across namespaces, modelling MCA's own key, merge and
  priority rules, so a pack that repoints an owned answer at a question nothing declares is a
  refused reload rather than a dead button discovered mid-conversation. Routes out to MCA's own
  questions stay legal and are recorded as what they are: a boundary this mod does not cover.

- **The card can show what was actually said.** `H`, or the first button in the footer strip, opens a
  drawer of the lines this client received and the responses it sent, each reply with its truthful
  status: sent, accepted, or refused with the reason the server gave. It records the resolved line at
  the moment the client receives it rather than looking an id up again, so a pooled line reads back
  as the sentence that was spoken; one utterance is one entry however many surfaces it reached. The
  drawer is collapsed by default, holds only this client's own deliveries, is bounded by the new
  `deliveredHistoryEntries` client setting, and is cleared on disconnect and world change. Nothing is
  written to disk and nothing can be exported.
- **A presentation pane inside the card.** `P`, or the second footer button, changes the menu style,
  motion, line reveal, interface sound volume and control hints in place, writing them to
  `mcaconversations-client.toml`. When the legacy `numberedResponses = false` switch is forcing MCA's
  own menu, the style row states both the style you configured and the one being drawn. "Reset to
  recommended" lists exactly what it would change and applies it only when chosen again. With
  Townstead installed the pane says that Townstead draws its own dialogue screen and these settings
  do not govern it. Both overlays live inside the response viewport, so the panel and the villager's
  line stay where they were; while one is open no key or click reaches the answer list, so opening a
  utility can never select a response, and Back, Escape, Backspace or Tab hands the keyboard back to
  the region it came from.
- **An offered topic that cannot be opened says why.** Asking a villager about an entry their own
  menu was showing now answers in plain words — they are working, the two of you already talked about
  it today, they are not ready to talk about that — instead of falling through in silence. The
  sentence names no topic id, no condition and no eligibility reason; it is produced only for
  something the player was already offered, so nothing hidden, undiscovered or age-gated is ever
  mentioned; and it describes a refusal that has already happened rather than granting anything.
  Selecting the topic still goes through the server's ordinary gate. Network and execution problems
  are not villager refusals and keep their existing lapse explanations.
- **Keyboard reading and region focus.** Tab and Shift-Tab move between the question, the response
  list and the page controls. In the question or while reading a response, the arrows, Home, End,
  Page Up and Page Down read the text; in the ordinary list they still move the selection and turn
  pages. `R` reads the focused response and stops reading it again, Escape leaves reading mode before
  it closes the screen, and a keyboard selection is always scrolled into view. The reading action is
  named in the footer hint and announced to the narrator.
- **One model of the available controls.** The footer hint and the narrator are built from the same
  description of what can actually be pressed. A disabled numeric shortcut is never advertised or
  announced, narration says "Response 10 of 12. Shortcut 1." only when there is a shortcut, and the
  hint is measured against the space left after the page text and the page controls, falling back to
  shorter localized variants and finally to nothing rather than overlapping them.
- **Held confirmation now needs a release.** Enter, keypad Enter, Space, the enabled digits and the
  card's own pointer confirmation each confirm once per press. A key held across an immediately
  available next question no longer walks the player through nodes they never read; the repeat is
  consumed rather than falling through to a stale native control, and a release followed by a new
  press works immediately, with no waiting interval. Releases are tracked while no offer is up, and
  reconciled against the window so a release lost to a focus change or a screen swap recovers itself.

- **Continuity has reserved seats in scene admission.** The director used to sort every eligible
  scene by authored priority and score only the first 32, so a low-priority scene that carried a due
  promise, an unresolved rupture or a ready thread could be cut before its continuity weight was ever
  applied. Up to 8 scored positions are now reserved for scenes tied to a due obligation and up to 8
  more for unresolved continuity, filled from load-time thread and subject indexes so the 128-entry
  merge cap cannot hide them; the remaining positions follow ordinary priority. Every reserved scene
  passes the same eligibility, privacy, recency and binding gates, a rejected one gives its seat back,
  and one bounded evaluation budget now also covers the fallback traversal. The selection
  explanation reports evaluated, rejected, reserved, scored and budget-exhausted counts. Scoring
  itself is unchanged: relevance earns admission, not certainty.
- **The reload transaction boundary is written down and probed.** `docs/RELOAD-TRANSACTION-BOUNDARY.md`
  inventories every catalog this mod loads, which loaders retain their previous index and which
  skip-and-publish, the add-on dialogue data that MCA's own `Dialogues` listener loads, MCA's
  reload members per supported version, the ordering race between the two mods' reload handlers,
  a recommended retention strategy and its eight documented limitations. `McaDialogueReloadProbeTest`
  demonstrates the relevant `Dialogues` behaviour against every jar in `mca_probe_versions`, and
  `ReloadTransactionBaselineTest` documents the old mixed loader verdicts and now verifies the staged
  coordinator's replacement behavior. The investigation established the boundary used by the
  transactional reload implementation in this release.

- **A subject a villager asked your opinion about, and came back to.** `shared_history` gains
  an episode family about advice: a small matter the villager puts to you while it is
  undecided, and three authored ways back to it once it is not. They report what they did with your
  answer — followed it, kept half of it, or went the other way for a reason they will state; they can
  admit they took it more heavily than you meant it, and you can say what you actually meant, accept
  their reading, or hold that it was only ever an opinion; and once it is long settled they name it
  again as something the two of you worked out, and nothing else. Every page offers listening,
  advice, practical help that promises nothing, respectful disagreement, a question, and a graceful
  postponement, and only the reply that closes the subject settles the thread, so returning to it
  cannot reopen what was finished or pay anything a second time. The scenes are the thread's authored
  resume targets, so the continuation route added in this release has somewhere honest to land.
- **A village change that has moved on since you last asked.** `village` gains a scene that only
  plays when several days have passed, and says what became of the news rather than introducing it
  again: it has stopped being the first thing anybody mentions, it sits heavier on the lane than it
  did, or it now matters less than the state of a roof. You can ask what shifted, say that sounds
  like a relief, or put it plainly that quieter is not the same as over — which the villager grants.
- **Two harmless things to talk about.** A neighbour preparing to go to a gathering, three days into
  deciding what to carry over, where offering to carry something is answered with "if you are about,
  that is welcome; if you are not, nobody will be waiting on you" — an offer, stated as not a
  promise. And, once you have known each other a while, the thing about their own hobby that still
  makes them laugh: a misheard tune whistled all winter, a first attempt mostly worn by a
  neighbour's cat, a drawer of very serious and very bad early evidence. No quest, no promise, no
  repeatable reward; the payoff is learning something about the person.
- **A mason and their apprentice, stuck on nothing important.** Asking whether the two of them ever
  disagree about method opens a standing, friendly impasse — wet stone against dry, joint widths,
  whether you point the seam the same day — where you can side with the apprentice, ask who taught
  each habit, or say it sounds like a good site to work on. The wall goes up straight either way.
- **Four of the new openings are written in a villager's own voice.** The warm, quiet, plainspoken
  and bright families each carry an authored variant set for one of the new scenes, so the first line
  of each is not narrated by the same voice for everyone.

## [1.6.3] - unreleased

1.6.3 is a stabilization release that repairs correctness defects found by a September 2026 audit of
the conversation systems (`docs/MCAConversations-Conversation-Systems-Research-and-Implementation-Plan.md`),
for both Minecraft 1.20.1 Forge and 1.21.1 NeoForge. Version 1.6.2 is skipped so the add-on suite
shares the 1.6.3 number: MCA: Quests is releasing 1.6.3 and 1.6.4 alongside.

### Fixed

- **A clean checkout now builds.** The optional MCA: Quests and MCA: Reputation integrations were
  compiled against whatever class directory happened to sit in a neighbouring checkout (`build.gradle`
  defaulted to `../MCAQuests/build/classes/java/main` and `../MCAReputation/build/classes/java/main`),
  and when it was absent the build warned and carried on, so the `compat.quests` and
  `compat.reputation` sources — which reference those classes directly — failed to compile and the
  GitHub Actions build could not compile the integration at all. MCA: Quests 1.6.4 and MCA: Reputation
  0.4.1 now ship compile-only API jars; this repo vendors them under `libs/api/` with a manifest
  `gradle/sibling-apis.properties` recording version, provider commit and SHA-256, a `verifySiblingApis`
  task checks the hash before `compileJava`, and a missing or mismatched jar fails the build with the
  expected path and hash instead of dropping the integration. The `-PmcaQuestsApiPath` /
  `-PmcaReputationApiPath` overrides still work for developers iterating against a provider working
  tree. The API jars are compile-only: nothing from them is packaged, and the jar-contents check now
  fails if any provider class leaks into the mod jar.
- **Nine conversation starters were gated on a token MCA does not recognise.** The answers `routine`,
  `interests`, `player`, `origin`, `place`, `crown`, `court`, `house` and `realm` in
  `data/mcaconversations/dialogues/conversations.cat.{chitchat,personal,village}.json` carried
  `!child` in their `constraints`; MCA's real `Constraint` registry has no `child` entry (checked in
  as `NativeConstraintTokens`, cross-checked against real MCA jars by `ConstraintVocabularyProbeTest`),
  and MCA drops a token it does not recognise instead of rejecting it, so the exclusion those answers
  were written to express never happened and the topics were offered to child villagers. They now use
  `!baby,!toddler`; the teen-and-adult intent itself is carried by the catalog's `ages` allow-list, not
  by a constraint (see the next entry). `ContentLintTest` now fails the build if any shipped constraint
  token is not one MCA actually has.
- **A misspelled feature id no longer counts as enabled.** `McaConversationsConfig.isFeatureEnabled`
  used to fall through to `true` for an id it did not recognise, so a typo in a
  `conversations_enabled`/`conversations_disabled` condition switched content on, or left the sink it
  was meant to trigger permanently unable to fire. Feature ids now resolve through one closed registry,
  `FeatureId`; an id neither condition recognises invalidates the rule (both score 0) with a single
  warning naming the raw id, and an unknown id read through `McaConversationsConfig.isFeatureEnabled(String)`
  directly is likewise treated as disabled with one warning. `FeatureOffLintTest` now checks that every
  feature id in the shipped data and the sample datapacks resolves through `FeatureId`.
- **A villager at the corner of the chat box could earn hearts for a reply it never gave.** Chat-mode
  targeting (`chat/VillagerFinder`) gathered candidates from an inflated bounding box — a cube, up to
  `sqrt(3)·radius` from the player — while delivery (`chat/ChatDelivery`) checked a sphere of the same
  radius, so a villager standing between the two (for example at three quarters of the radius along
  both horizontal axes) was a valid target: MCA ran the answer's effects for it, and the reply was then
  discarded at delivery. Candidate search (`VillagerFinder.rank`) now filters to the sphere before
  ranking, and one engagement policy (`conversation/EngagementPolicy`: speaker connected and alive,
  villager alive, same dimension, within range) is re-evaluated immediately before MCA's answer runs
  (`chat/ChatModeDispatcher#driveStaggered`), at delivery time (`chat/ChatDelivery#deliver`), and for
  GUI/numbered choices (`conversation/ChoiceSelectionService`); when it fails, no effect runs, no reply
  is scheduled, and the exchange ends quietly. Candidates tied at equal distance now rank
  deterministically by name then UUID.
- **Capitals data could outlive the world it came from.** The MCA: Capitals residency cache and the
  record cache (`compat/capitals/ReflectiveCapitalsBridge`) lived for the whole game process, keyed
  only by expiry tick — the record cache had no size limit and no expiry check at all — and nothing
  cleared either one when a server stopped, so opening another world in the same session, or
  restoring an older save, could answer a court question from the previous world's data, and a clock
  moved backwards could keep an entry fresh indefinitely. Every cached entry is now stamped with a
  per-server epoch (`compat/ServerEpoch`) and its creation tick; an entry is served only when the
  epoch matches the running server, its expiry tick is still ahead, and the clock has not moved
  behind its creation tick (`compat/CacheLifetime`); both caches now share one bound and are emptied
  on server stop (`event/ConversationsEvents#onServerStopped` clears the caches, then advances the
  epoch) while the reflective handles stay bound. MCA: Capitals remains optional; the fix changes
  nothing when it is absent, since `NoopCapitalsBridge` inherits an empty `clearCaches`.
- **A history save written by a newer version is now left alone.** Loading projected the fields it
  recognised and wrote the current schema version back (`ConversationHistoryStore#save`), silently
  discarding the rest, so a world briefly opened with a later build and then rolled back lost whatever
  that build had added. A store whose version is newer than this mod's (`ConversationHistoryStore#load`)
  now runs read-only for the session (`isDegraded`, enforced by `ConversationHistorySavedData#setDirty`),
  conversations continue on what it can read, and any save re-emits the original tag byte for byte. The
  schema version is unchanged (still 1); new keys are optional.
- **Decoding a history file now respects the same limits as playing.** The load path
  (`VillagerHistory#load`, `PairHistory#load`) used to insert villagers, pairs, episodes, opinions,
  roles, threads, commitments, claims and recency stamps straight into their maps, so a hand-edited or
  oversized file bypassed every cap; free text had no length limit anywhere. Every collection is now
  capped on load by a deterministic rule that drops settled, closed and low-salience records before
  obligations and disputes (each collection has its own order, mirroring what the game keeps when
  adding — see `VillagerHistory#enforceLoadedCaps` and `PairHistory#enforceLoadedCaps`); if a file
  still exceeds a hard cap after that, the oldest entries go regardless of obligation
  (`PairHistory#trimToHardCap`), and the original file is backed up first. Free text is cut at 512
  code points (`HistoryCaps.MAX_TEXT_LENGTH`, `HistoryCaps#text`), `recordCount` now counts roles and
  recency, and when a load actually discards something the original data is written once to a sibling
  store `mcaconversations_history_backup` (`ConversationHistoryBackupSavedData`, never read by the
  mod; safe to delete).
- **A datapack reload no longer leaves a stale choice armed.** Each catalog used to publish
  independently, and the conversation catalog merged files in whatever order the resource map
  happened to iterate, so a topic id declared in two files resolved arbitrarily and silently; an offer
  made before a reload could also still be submitted afterwards against content that had changed or
  vanished. `ConversationCatalogLoader` now merges files in a fixed sorted order and reports a
  duplicate topic id with both source files and the file that won. After every reload completes, one
  numbered content generation is published (`ContentGenerationListener`, registered last in
  `ConversationsEvents#onAddReloadListeners` so it runs after every other catalog loader, logging
  "Conversation content generation {} published."). Each offer now records the generation it was made
  under (`ConversationSession.ChoiceOffer#generation`), and a choice submitted against an older
  generation is refused and its topic ended instead of executing (`ConversationGuard`,
  `ChoiceSelectionService`). For a numbered choice, `ChoiceSelectionService` tells the client the offer
  expired through the existing packet reason, so there is no protocol change; for the dialogue-screen
  path, `ConversationGuard`'s caller in `mixin/InteractionDialogueMessageMixin` cancels the packet
  before MCA sees it, and the submission is cancelled with no notification sent. A live conversation is
  not force-closed by a reload on its own.
- **A village called "Ash Hollow" was being looked up as if it were a translation key, and equal
  contexts could hash differently.** Two independent defects. First, the scene binder
  (`scene/SlotBinder`, the `"village"` case) lowercased a villager's real village name into an
  authored-token slot, which `template/SlotRenderer`'s `TOKEN` case then passed through the language
  file, so an unauthored name surfaced in dialogue as a raw key such as
  `mcaconversations.slot.ash_hollow`. Second, `context/ContextValue#token()` — the encoding
  `context/ContextFingerprint` hashes — rendered every value with `String.valueOf`, so a set-valued
  fact (`context/ContextKeys` marks several fields `Set`/`List`) produced a different string depending
  on iteration order, and a status name could alias a literal string spelled the same way. The village
  name is now bound as a sanitised `history/NarrativeValue` literal (`Kind.LITERAL`, `literal()`;
  formatting codes stripped and length capped at `MAX_LITERAL_LENGTH` by `sanitize()`) and rendered
  verbatim by `SlotRenderer`'s new `LITERAL` case, falling back through `fallbackFor` to the existing
  `mcaconversations.fallback.village` text when the name is unknown. `ContextValue#token()` now uses
  one canonical type-tagged encoding — sorted sets, order-preserving length-prefixed lists, escaped
  delimiters, a `status:` prefix that cannot alias a literal string, and locale-independent numbers —
  underneath the unchanged `ContextFingerprint`. Fingerprints are never persisted, so existing saves are
  unaffected, and a literal value can never come from authored content: `NarrativeValue.parse` maps
  `literal:` to empty. Covered by `ContextFingerprintTest`, `SlotRendererTest` and `SlotBinderTest`; not
  separately verified in-game.
- **Eviction picks the villager you actually stopped talking to.** When the villager cap was hit, the
  fallback victim used to be whichever entry came first in map order, which could change after a
  restart and need not be inactive. Eviction (`ConversationHistoryStore#evictionCandidate`) now skips
  villagers with an unresolved commitment, a live thread, or an open conversation
  (`VillagerHistory#isProtected`, `ConversationSessions#hasSessionWith` via `setLiveSessionPredicate`),
  then prefers empty histories, then the oldest persisted `last_activity` day (derived from existing
  pair data for older saves), then a fixed UUID order, so the victim is the same before and after a
  reload; if every villager is protected nothing is evicted and the new history is kept out of the
  store with a diagnostic rather than dropping an obligation.
- **A villager could remember telling you something you never saw, and some ways of leaving left
  state behind.** A delayed chat reply that got dropped because the player walked away, died or
  logged out had already been recorded as played at the moment the answer was chosen; and the several
  ways a conversation could end — logout, death, timeout, an authored ending, a datapack reload, an
  out-of-range abort — each cleared a different subset of state, so an attention lease or a queued
  line could survive its own conversation. Every close path now names its reason
  (`conversation/CloseReason`, an operational fact never a social consequence — `PLAYER_LEFT` is not a
  snub and `TIMED_OUT` is not boredom). Logout, player or villager death, a timed-out sweep, a server
  stop, and an out-of-range/dimension-changed/player-gone engagement abort before an answer runs all
  now reach the one teardown, `ConversationSessions#close`, which ends the topic, releases both the
  villager's and the player's attention leases, and drops that player's queued lines
  (`ChatModeScheduler#clearPlayer`). An authored ending and a reload's stale-offer refusal still only
  end the topic through `#endTopic` alone, which does not drop a queued line, so a farewell already in
  flight is kept and the session's memory stays with the pair. For free-text chat, a scene is now
  recorded as played only once its first reply line actually reaches the player
  (`scene/ConversationPlanner#onScenePlayed` deferring
  through `chat/ChatModeSession#deferUntilDelivered`, fired by `chat/ChatDelivery#deliver` after the
  speaker receives the line, with a turn-time fallback when no line was scheduled) — a dropped reply is
  not remembered as heard, while the player's own accepted choice and everything MCA wrote stay
  recorded at turn time either way; the dialogue-screen frontend, whose packet is already on the wire,
  keeps recording at turn time as before. Four of the twelve close reasons (`SPEAKER_UNAVAILABLE`,
  `FEATURE_DISABLED`, `INVALID_OFFER`, `CONTAINED_ERROR`) are reserved for later work — nothing closes
  for them yet — and nothing on the network changed. Covered by `SessionCloseReasonTest`,
  `ChatModeSchedulerTest` and `ChatDeliveryTest`; not verified in-game.

### Changed

- **Continuous integration now runs the content drift gates.** `verifyGeneratedConversationContent`
  and `verifyVoiceOverlays` are invoked by name in the workflow next to `build` (they are still not
  part of `check`, by design), so editing a generated resource without regenerating it, or an
  authoring source without committing the regenerated output, fails CI.
- **Topic age gates authored in the catalog are now enforced on every entry path.**
  `conversation_catalog/topics.json` has always declared an `ages` allow-list per topic, but
  `TopicEntry.allowsAge` had no callers. A shared predicate, `conversation/TopicAgeGate` (backed by the
  `conversation/AgeGroup` vocabulary — `baby, toddler, child, teen, adult`, where an unreadable age
  never passes a positive list), is now applied in the MCA dialogue screen's answer list
  (`mixin/QuestionMixin`), on direct answer submissions (`mixin/InteractionDialogueMessageMixin`,
  `conversation/ChoiceSelectionService`), and in free-text chat matching (`chat/GatePreview`); dynamic
  hub routing (`hub/DynamicHub`) applies the same `TopicEntry.allowsAge` check to its slots directly,
  in `withoutTopicsTooOldFor`. Topics declared adult-only or child-and-up are now hidden
  from younger villagers everywhere, not just where MCA's native constraints happened to reach; the
  `QuestionMixin` injection into `getValidAnswers` now captures the villager argument so it can make
  that call. Datapack authors' `ages` values are still validated on load, and an unknown value is
  still rejected.
- **Ordinary chat is observed after every other handler has had its say.** The single chat listener
  (`event/ConversationsEvents#onServerChat`) ran at `EventPriority.HIGH` and copied the raw text before
  other mods could cancel or rewrite the message. It now listens at `EventPriority.LOWEST`, skips
  cancelled events, and matches the final message text, so a message another mod cancels never reaches
  a villager and a rewritten message is matched as rewritten; the experimental local-chat mode
  (`chatModeLocalChat`, default off, `#onLocalChat`) keeps its early `HIGH` slot because it must own
  cancellation, and a message is never processed by both paths. On the ordinary path, the text handed
  to the server thread is now taken from the final message component into an immutable
  `chat/AcceptedChat` snapshot on the event thread, so a rewrite by a later handler is what gets
  matched; the local-chat owner keeps the raw text it re-broadcasts, because it owns presentation.

## [1.6.1] - unreleased

Stabilization, dialogue refinement and content expansion for Minecraft 1.20.1 Forge and 1.21.1 NeoForge.

### Stabilization and bilingual narrative pass (2026-09)

- Rewrote all 60 ordinary dynamic topic scenes in English and Brazilian Portuguese, repaired seven shared follow-up funnels, and added eight deeper reply pages. Responses, conditions, memories and callbacks now refer to supported state; unrelated branch details no longer converge into contradictory follow-ups.
- Expanded Capitals to 55 contextual scenes, including 13 new scenes with multi-turn continuations about law, petitions, hearings, ceremonies, civic work, loyalty, disagreement and diplomacy. Existing succession, court, house, news and standing scenes now use explicit knowledge, trust and privacy gates. Added all four Capitals menu routes to free-text chat.
- Corrected Portuguese negation and reply matching, made complete offered phrases choose their exact response, and expanded generated bilingual intent fixtures. Strengthened source/graph/translation/claim contract validation; see the review reports for exact coverage and remaining in-game checks.
- Unified server offer consumption across GUI, numbered chat and text; rejected stale/replayed or wrong-target replies; kept budgets and bound scene plans when reopening an active exchange; corrected connection and lifecycle cleanup.
- Preserved delayed reply order and group privacy, stopped ambient responders from overwriting an unanswered exchange, and restricted bystander statements to knowledge they actually hold. Added substantive personality coverage and corrected older voice/legacy claims about specific weekdays, recent events, and future content.
- Fixed bounded-store eviction/save loss, first-write disposition baselines, clamped daily accounting, daily rewards consuming lifetime memory, and untrackable one-time rewards. Existing saves retain their earned history.
- Corrected exact quest-promise outcomes, unavailable resolver behavior, lapsed-thread/abandoned-episode persistence and receiver-aware rumor delivery. Anonymous retellings remove entity-reference payloads.
- Made partial Capitals capability failures unknown, corrected heir/abdication news classification, and retained real court titles. Verified reflection probes against actual matching Capitals and Townstead jars on both loaders.
- Added optional Gradle API-path properties for reproducible builds against sibling integrations. Documented reproduction, compatibility evidence, review boundaries and production checks in `docs/STABILIZATION-2026-09.md` and `docs/MCA_CAPITALS_SUPPORT.md`.

### Documentation

- Added `datapack_samples/` — ten worked example datapacks covering the documented vocabulary end to
  end: a first topic, a new hub category, checked stances and the disposition vector, arcs,
  milestones and observable promises, the living-histories layer, village culture, world and
  optional-mod compatibility, a third-party profession, and two packs on modifying and removing
  shipped content. Each carries a file-by-file walkthrough explaining why it is written as it is.
  Authored against the shipped schemas and verified against the MCA jars; not yet played in a
  production instance.
- Two vocabulary facts confirmed against MCA and recorded in the samples, because both fail silently:
  MCA's constraint registry has no `child` token and drops unrecognised tokens without logging, and
  `isFeatureEnabled` returns `true` for an unknown feature id, so a misspelt
  `conversations_disabled` sink never fires.
- Moved the loose specifications at the repository root (`chat-mode-spec.md`,
  `mca-conversations.md`, `MCA_CONVERSATION_UPDATE.md`) into `docs/`, leaving `README`, `CHANGELOG`,
  `CONFIG`, `DATAPACK`, `MODMAP`, `CURSEFORGE` and `LICENSE` at the top level.

### Compatibility

- Forge artifact version: `1.6.1`; NeoForge artifact version: `1.6.1+1.21.1`.
- Existing saves and configuration remain supported. Network protocol remains `2`.
- Full builds and content validation passed on both loaders. Production gameplay checks are listed in `docs/STABILIZATION-2026-09.md`.

---

## [1.6.0] - unreleased

Integration with the optional MCA: Capitals monarchy add-on, plus the unreleased 1.5.2 dialogue presentation expansion. Version 1.6.0 supersedes the unreleased 1.5.2; the presentation work is included here. The subsequent stabilization and content pass is recorded under 1.6.1.

### Added

- **MCA: Capitals integration** — villages that are capitals carry court news as gossip, villagers speak about their sovereign, heirs, houses, rivals and allies, and a villager whose title just changed remarks on it unprompted. Chronicle diffs and court snapshots are polled server-side and seeded into the village gossip sweep. Requires MCA Capitals 1.3+ (tested against 1.3.6). The integration is read-only and requires only MCA; the Capitals mod is entirely optional.
- Eleven new gossip event types seeded from Capitals: `coronation`, `royal_marriage`, `royal_birth`, `royal_death`, `appointment`, `disgrace`, `war`, `peace`, `alliance`, `capital_founded`, `court_news`.
- Four new conversation topics gated by `capital_topics`: the crown, the court, houses, the realm (authored inside the topics pack; enable/disable per-capital via the `capitals` master switch).
- Twenty-six `capital.*` context fields: capital name, sovereign/heir details, court office, house and house tier, at-war/allied state, mourning status, player allegiance, and whether this villager just got a title change.
- Nine new template variables for dialogue lines speaking about court: `capital_name`, `sovereign_name`, `sovereign_title`, `heir_name`, `house_name`, `house_words`, `villager_title`, `rival_capital_name`, `ally_capital_name`. All fall back to neutral text when the capital is absent or a detail is vacant.
- `COURT_REMARK` scene purpose: a villager opens unprompted when their court title changes, with the same interruption cost as `STANDING_REMARK`.
- `STANDING_REMARK` scene purpose for the optional Reputation integration (unreleased, part of this release): a villager remarks when the player's village standing crosses a tier.
- `vars_used` optional field on scenes and reactions in the topic pack compiler, documenting which template variables a scene expects. Purely informational; no enforcement.
- `[capitals]` config section (10 keys): master switch, topic and news toggles, poll cadence and per-poll caps, diplomacy talk, role remarks, context cache, and debug logging.
- `mcaconversations_court` SavedData: persists capital names, their sovereign/heir/mourning state, and the chronicle cursor for news polling, per world.
- `capitalsProbeTest` Gradle task: verifies binding against the actual MCA Capitals jar when `-PcapitalsJar=...` is supplied.

- Three dialogue presentation choices: **Current** (the full responsive card), **Minimal** (responsive interaction with simpler graphics and no live portrait), and **Original MCA** (MCA Reborn's native interface).
- Explicit `dialogueMenuStyle` client configuration option in `config/mcaconversations-client.toml`.
- `MINIMAL` presentation layer: uses the same synchronized offer, keyboard navigation, paging, and accessibility systems as the responsive card, but with flat-panel graphics and no entity portrait rendering, reducing visual complexity and rendering overhead.

### Changed

- Original MCA presentation is now a first-class documented option (`dialogueMenuStyle = "MCA_ORIGINAL"`), rather than being discoverable only through the legacy `numberedResponses = false` setting.
- `motionMode = OFF` is documented as the canonical way to disable every dialogue animation: card entrance, row cascading, focus transitions, page motion, exit fade, and question reveal.
- Client presentation configuration is resolved centrally through `ClientChoiceController`, so the responsive card and MCA's native interface never disagree about input ownership.
- `MINIMAL` presentation uses restrained motion under `motionMode = FULL`: no row cascade, no focus pop-out, and no selection press movement, with entrance and page transitions reduced to a short two-pixel slide.
- Responsive card body now draws as a flat, translucent backing instead of tiling the vanilla options background; number badges and page buttons still use `widgets.png` and follow resource packs.

### Fixed

- The Conversations response card no longer disappears on the first click after a minute or so of reading, exposing MCA's own answer list underneath. A dialogue-screen offer used to age out with the conversation session timeout (`conversationSessionTimeoutTicks`, server config) and be dropped by the session's inactivity expiry, so the next selection was rejected as expired. A screen offer now lives for as long as MCA keeps the interaction screen open on that villager; chat-mode offers still expire with the session.

### Known limitations

- Chronicle text quoted in gossip renders in the server's locale, not the player's. The same reflective manifest also binds FULL, with all capabilities resolved, against MCA Capitals on the NeoForge 1.21.1 line.

### Compatibility

- Existing `numberedResponses = false` configurations continue to restore MCA's native dialogue UI automatically.
- Existing `motionMode` values (`FULL`, `REDUCED`, `OFF`) retain their exact meaning and behavior.
- Network protocol remains `2` — no new packets.
- Saves: new `mcaconversations_court` SavedData holds capital snapshots and chronicle cursors. Datapacks and server configuration gain a `[capitals]` section with documented defaults.

---

## [1.5.1] - September 2nd, 2026

One change: the conversation card stops carrying a look of its own and borrows the game's.

### The card is painted with Minecraft's own GUI textures

- The panel and its recessed list body are the options-screen dirt (`options_background.png`), and
  the number badges and page buttons are nine-sliced out of the vanilla button strip in
  `widgets.png`. A resource pack that reskins vanilla menus reskins this card with them.
- Rows are drawn as vanilla list entries: shadowed white text on the list body at rest, and vanilla's
  two-tone selection frame when focused or locked. A long answer that has to be clipped gets a
  vanilla scrollbar instead of arrow glyphs. The speaker's name is bold and yellow, as vanilla
  emphasises text.
- **Removed: `enhancedConversationVisuals`, `visualStyle` and `panelOpacity`**, all introduced in
  1.5.0. There is one look now, and it is the game's. Forge drops the three stale keys from an
  existing `mcaconversations-client.toml` on first load and says so with a single `Correcting` line
  in the log; nothing is required of you. The `gui.mcaconversations.responses.visual_style.*`
  language keys are gone with them.
- **Removed: the `generateUiTextures` and `verifyGeneratedUiTextures` Gradle tasks**, along with the
  four generated sheets that used to live under `assets/mcaconversations/textures/gui/dialogue/`.
  This mod no longer generates any GUI art. A resource pack that restyled those sheets has nothing
  to target any more; restyle vanilla's menus instead and the card follows.
- `DialogueCardSkin` still owns every surface and hitboxes still come from the layout; the portrait,
  the line reveal, motion and narration are unchanged.

### Compatibility

- **Network protocol remains 2.** No packet changed. Saves and datapacks are untouched.
- The card's textures are vanilla's own, so there is no sheet of ours left that can go missing. A
  resource pack that resizes `widgets.png` breaks the badges and page buttons exactly as it breaks
  vanilla's own buttons, and is not special-cased.

## [1.5.0] - September 1st, 2026

Two halves. The card's surfaces become resource-packable, and the conversation systems underneath
start keeping the promises the prose already makes.

The second half is the larger one. A great deal of this mod's machinery had been built and then left
unwired. Villagers could be gated to speak first, and only ever said hello. Promises were recorded
and nothing ever checked them. The stance behind every reply the player chose was read, and then
dropped on the floor. And the line a villager picked out of a pool of three was picked at random,
with no memory of the last one — so three sentences did not read as three.

This release closes those joins. Villagers raise what they are actually owed, remember what you
decided and not merely that you spoke, keep or break a promise the running game observed, and stop
saying the same sentence twice running. None of it involves an LLM: selection stays deterministic,
seeded and datapack-driven, as it has always been.

### Seventeen scenes that could never happen

- **A seventh of the dynamic corpus had been dark since it was written.** A scene can be gated on
  what the world is doing — how long since you last spoke, what the village has been up to, who this
  villager is underneath. Sixty-one such fields were declared and **twenty-one of them had no
  provider at all**, so they answered "unavailable" on every install, forever. The default reading of
  an unavailable field is "this scene does not apply", which means seventeen shipped scenes were not
  rare, or hard to reach: they were impossible. Fourteen of them hung on how long you had known each
  other; the rest on when you last spoke, and on whether the village had news.
- **They work now.** Two new context providers answer those fields from records the mod already kept:
  the day you two first spoke and last spoke, the villager's live episodes, ready threads, due
  promises and unhealed ruptures, the village's newest untold event, and the nine stable anchors that
  make one farmer a different person from another. Nothing new is computed or stored — this was
  plumbing that had never been connected.
- **A build check so it cannot happen again.** Every declared field must now have a source that
  writes it, and no shipped scene may be gated on a field nothing writes. The reason this went
  unnoticed for so long is that every existing lint checked a condition named a *declared* field, and
  none checked the field could ever *answer*.
- One field, `speaker.affect`, had no possible source — nothing in the mod produced the value it
  described. It and its unused type were removed rather than left as a field that could only ever
  fail.

### Six voices instead of twenty-one copies

- **The personality overlays are authored once now.** `VoiceFamily` has always said the build expands
  a voice into every namespace that speaks it. The build did no such thing — the expander was never
  written, so twenty-one overlay namespaces were kept in step by hand. The evidence was sitting in the
  files: within every voice family, 999 of its 1,084 keys were byte-identical.
- **That copying is why personality was only audible on 5.9% of lines.** Adding one line to the
  conversational middle — an appraisal, a disagreement, a boundary — meant pasting it into
  twenty-one files in two languages and keeping forty-two copies in step forever. The cost was per
  line and never went down, so the rational move was always to not write the line.
- A voice is now one file: what its members say identically, plus a small per-personality file for
  the lines where one of them genuinely differs. `./gradlew generateVoiceOverlays` expands them;
  `verifyVoiceOverlays` fails the build if the committed overlays drift. The extraction reproduces
  every shipped overlay byte for byte, which is the proof it lost nothing.
- **Immediately worth it.** The village-change opener wanted to be a disclosure — one of the lines
  where a wrong voice is most obvious — and a disclosure owes all twenty-one personalities a variant.
  At 126 hand-copied entries it was written as a flat report instead. It is now a disclosure, in six
  registers, and cost six entries.

### A village that happens to you

- **The first situation in the game that is not somebody's job.** A villager can now be carrying the
  village itself — a wedding, a death, somebody arriving or leaving — as a running thing that starts,
  goes on across visits, and eventually settles. It opens only when the gossip log says this villager
  actually has news you have not heard, and the line names the real event rather than one drawn from
  a pool, so a villager never mentions a wedding that did not happen.
- **It is a real conversation, not a line.** Ask what it changed for them and they answer; press for
  what they actually mean and they say the harder version, or tell them to take their time and they
  ease off. That is the new third turn in use.
- **Nothing invents itself.** A villager with no village news, no family, no unhealed rupture between
  you and nothing shared behind you simply has nothing going on — the bootstrapper checks the world
  before it opens anything, and resumes what is already open rather than starting something new each
  visit.

### Groundwork for lives outside work

- **A villager's persistent life is no longer only their job.** Every one of the 111 episode
  families, 111 threads and 35 promises in the game belonged to a trade, because the content compiler
  could only create one from a profession pack. The three template builders are now shared, and a
  topic pack can own a family of its own — so a running situation can be about the village, a family,
  or something the two of you did, rather than always about crops or an anvil. The 37 profession
  packs compile byte-identically, which is what proves the extraction changed nothing.
- **A conversation can run a third turn.** A topic exchange was capped at two — the villager opens,
  you reply, they answer, and it ends — and any further replies an author wrote were silently
  discarded. A reaction can now carry its own page, contracted against the line that actually opened
  it rather than against the opener two turns back. A repair conversation that ends the moment you
  apologise is not a repair.

### Villagers who bring something up

- **A villager you walk past can now raise something of its own.** All the machinery for this existed
  and none of it was connected: a gate that knew whether a villager may speak first, a busy-state that
  knew when not to, ten ranked reasons and a daily budget — with exactly one caller, the proximity
  greeting, which says hello. Nine of the ten reasons had no runtime path at all, so a promise could
  come due and a rupture could sit unacknowledged and neither would ever be mentioned unless the
  player happened to ask.
- **Four things, each read from a record rather than guessed at**: a promise that has come due (and it
  names the thing you promised), a rupture between you that has not been acknowledged, a thread you
  left open and that is ready to pick up, and the villager's own situation having changed since the
  two of you last spoke. That last one is anchored on when *you* last talked to them rather than a
  fixed number of days, so the player who was here yesterday and the one who has been away a season
  are each told what is news to them.
- **It replaces the hello rather than adding to it.** Same single line either way: a villager who is
  owed torches leads with the torches instead of spending the moment on "morning" and leaving you to
  remember the rest. Nothing opens a screen, nothing waits for an answer — they say the one thing and
  stop, and the conversation is there if you want it. The contextual hub already offers to continue
  the thread they just mentioned, because it reads the same records.
- Bounded by what already bounded greetings, plus its own budget: one unprompted raising per villager
  per player per day, a real-time cooldown, nothing at all from somebody asleep, fighting, panicking
  or busy with another player, and "stop talking" honoured before anything else is considered.
  `dynamic.maxInitiativesPerVillagerPlayerDay = 0` switches it off entirely, independently of
  greetings.

### Villagers who remember what you decided

- **What the player's chosen reply meant was never recorded.** The session had a field for it and a
  method to set it, and nothing in the mod ever called that method — so the stance behind every button
  ever pressed was dropped on the floor. It is now read off the reply's own contract at the moment the
  answer is submitted, which is the one place both the screen and chat mode pass through.
- **Two more fields that could never hold a value.** A shared thread records the stance you took and
  how it landed, but the code that wrote them copied the thread's own empty values back into itself,
  so both were written blank when the thread opened and stayed blank for the life of the save. They
  now take what actually happened.
- **A decision is remembered per subject.** How you left a subject — what you argued for, and how the
  villager took it — is kept for up to sixteen subjects per person, so a later line can say *you told
  me to save the ink* instead of *as I was saying*. Re-deciding a subject overwrites: the villager
  remembers the mind you ended up with, not every mind you passed through.
- **New datapack condition `conversations_exchange`** — `{subject?, stance?, outcome?, within_days?,
  not?}`. `conversations_recent` already answered "how long since this came up"; this answers "and
  what did we settle on". Naming none of the three is refused rather than treated as "anything", and
  a misspelt stance is refused rather than quietly dropped, because either would turn a callback into
  a line that fires for everybody.

### Promises the game actually checks

- **A promise is now observed by the running game rather than by the honour system.** The six ways a
  promise could be settled had been declared, and refusing to offer a promise nothing could watch was
  already enforced — but nothing ever watched. The only thing that ever settled a promise was the
  player walking back and pressing the button that said they had kept it.
- **A promised delivery settles when the gift arrives.** It is a real event, so it is observed as one,
  on the accepted-gift path that already runs for every gift MCA takes. Concrete items and item tags
  both count, so a datapack can promise "some iron" rather than one specific ingot.
- **Everything else is settled when the two of you next meet.** A "come back and see me" promise is
  kept by that very visit, and a promise long past its day that nothing kept is finally read as
  broken — but only then. A villager does not form a view about you at midnight on a day you were
  logged out; they form it when they see you again. Turning up late but inside the forgiven window
  keeps the promise rather than breaking it, because the visit is credited before the deadline is
  judged.
- **Lateness is forgiven for three days.** A promise that came due while you were asleep or halfway
  down a mineshaft has not been broken, it has been slightly late.
- Nothing is ever judged on a guess. A promise whose resolver this install cannot watch — a quest
  promise on a server without MCA: Quests — stays outstanding rather than being marked either way, a
  neutral promise is still never called kept or broken, and a target that does not name a real item
  settles nothing.

### Villagers stop repeating themselves

- **A pooled line is never the same sentence twice running.** Almost every villager line in this mod
  is a `/N` pool and the median pool holds three sentences, but MCA resolves a pool on the client with
  a bare random draw that remembers nothing. Three sentences therefore did not read as three: across
  ten exchanges the previous sentence came back about three times, and a villager who says the same
  thing twice reads as a villager with one thing to say. The server now names the variant, keeping a
  short memory per villager, per player, per line: a pick comes from the sentences that pass has not
  used yet, and when they run out the pass restarts *minus the one just said*, so the seam between
  passes is not where a repeat sneaks back in. A pool of three is now heard as three.
- The choice is seeded, not random — world seed, both UUIDs, the line, and the pass so far. Closing
  and reopening the screen is not a reroll, which is the same guarantee the conversation director
  already made about which scene you get; and one utterance is one sentence for the speaker and for
  every bystander who overhears it.
- **All 3,583 villager lines now speak through `conversations_say`** instead of MCA's native `say`,
  which is what puts them on that path; 629 came from the content compilers and 2,954 from the
  hand-authored corpus. MCA's `say` remains a legal action for datapacks and every lint still reads
  it. A new lint fails the build on a bare `say` in our own corpus, because a line that opts out of
  the anti-repetition rule looks exactly like one that does not.

### Fixed

- **One villager line was never shown to anybody.** MCA runs a result's actions in JSON key order and
  `next` replaces the line on screen, so a spoken line declared before `next` is overwritten before it
  is read. The templated generic work line a confident villager in a good mood gives about their trade
  was ordered that way and had been silently discarded. The rule was documented and enforced by
  nothing; it is now a lint over the whole corpus, which found this one and will catch the next.

### Configuration

- **Gameplay values move to a server config.** Hearing distance, the heart economy, disposition
  movement and decay, villager initiative and the history caps now live in
  `<world>/serverconfig/mcaconversations-server.toml` instead of `mcaconversations-common.toml`.
  A common file is loaded on both sides of a connection and synchronised on neither, so a client and
  a server could disagree about how far a villager hears or how many hearts a day a conversation may
  pay — none of which is a decision a client gets to make. Forge stores the new file per world and
  sends it to every client on connect. Feature switches and debug flags stay common; presentation
  stays client. **If you had customised any of the moved values, copy them across**; the old entries
  are ignored and can be deleted, and anything you never touched keeps its old default. `CONFIG.md`
  lists exactly what moved.
- Every one of those values is now read through an accessor that answers its documented default
  while the server config is unavailable. This is not a nicety: they are read from dialogue
  conditions and from the server tick, a Forge config value throws until its file is loaded, and a
  server config is not loaded until a world is. A throw there would have been taken by MCA's
  selection loop during world creation.
- **New: `dynamic.initiativeCooldownTicks`** (default `300`, 15 s). The real-time floor between two
  unprompted lines from the same villager to the same player was a hard-coded constant; it is the
  backstop that stops a villager talking at somebody standing next to them, and server owners who
  want villagers quieter or chattier now have it.

### Resource-packable card surfaces

- The card's panel, rows, number badges and paging buttons are drawn from nine-sliced texture sheets
  under `assets/mcaconversations/textures/gui/dialogue/` instead of flat fills, so corners are
  notched, the header catches the light, and a resource pack can restyle any of it. The sheets are
  grayscale and tinted at draw time, so one pack serves every style.
- Three looks: `visualStyle = GOLD` (default), `HIGH_CONTRAST`, and `CLASSIC_1_4`, which reproduces
  the flat pre-1.4.4 card. `enhancedConversationVisuals` switches the textured treatment off
  entirely, and `panelOpacity` (0.65 to 1.0, default 0.93) sets how much of the world shows through.
- The sheets are generated by `./gradlew generateUiTextures` and checked for drift by
  `verifyGeneratedUiTextures`, the same convention as the conversation content and voice overlays.
- `DialogueCardSkin` owns every surface, so the renderer cannot grow one the layout does not know
  about. Hitboxes come from the layout, exactly as before.
- The speaking villager is framed in the card header (`showSpeakerPortrait`, on by default). MCA
  keeps ownership of the identity, profession and mood it already displays; the card adds a face and
  nothing else.
- An opt-in reveal for the villager's line (`questionRevealMode`, `OFF` by default). It works on the
  already-wrapped line, so characters appear where they will stay rather than re-flowing as they
  arrive, it is skipped when motion is off, and any input completes it at once.

### Compatibility

- **Network protocol remains 2.** No new packet, and no change to any existing one.
- **Configuration moves, and needs one manual step if you had customised it.** The gameplay values
  listed under *Configuration* above now live in `<world>/serverconfig/mcaconversations-server.toml`
  instead of `mcaconversations-common.toml`, and Forge synchronises that file to connected clients.
  Copy across anything you had changed; the old entries are ignored and can be deleted, and an
  untouched install behaves exactly as before.
- **Saves are forward and backward compatible.** Remembered decisions are a new optional key inside
  the existing history data; a 1.4.x save loads as "nothing decided yet", and a 1.5.0 save with no
  decisions in it writes the same bytes 1.4.x did. No store version was bumped and nothing is
  migrated.
- **A datapack written for 1.4.x still works.** MCA's native `say` remains a legal action and every
  lint still reads it; this mod's own 3,583 lines moved to `conversations_say` so the server can name
  the pooled variant, which is a change to our content, not to the vocabulary. `conversations_exchange`
  is additive.
- **Villager initiative is off in one setting.** `dynamic.maxInitiativesPerVillagerPlayerDay = 0`
  silences unprompted raising entirely, independently of proximity greetings. It defaults to one per
  villager per player per day, which is what it has always defaulted to.
- If a resource pack removes one of the card's texture sheets, the affected surface falls back to
  the flat 1.4 fill rather than rendering nothing, and a single warning names the missing sheet.
- The portrait is dropped rather than shrunk when the panel is under 260 pixels wide or the screen
  is too short to spare the height, and an entity that fails to render leaves an empty frame without
  disturbing the layout.

## [1.4.4] - August 30th, 2026

The visual-polish, motion, and interaction-feedback update. This release keeps protocol **2** and the
same server-authoritative answer path while making the client presentation tactile, font-aware, and
accessible. The implementation follows the visual/animation UX specification under `docs/`, with
its recommended 1.5.0 label intentionally released as 1.4.4.

### Added

- Central gold, high-contrast, and classic visual themes; configurable panel opacity, speaker-name
  accent, UI sound volume, and Full/Reduced/Off motion profiles.
- A pixel-beveled charcoal card with a local shadow, warm header surface, filled number badges,
  focused-row pop-out, pressed/locked selection feedback, row entry, and short page transitions.
- Height-aware page maps, stable typed page-control hit targets, clickable previous/next buttons,
  exact active-font line metrics, resource-reload cache invalidation, and an oversized-row viewport.
- Transition-only offer, focus, page, and selection narration with English and Portuguese parity.

### Changed

- The exact component passed by MCA to `Font.split` is captured through a soft-failing dual-root
  Mixin hook. An unambiguous leading villager name is bold gold; the colon and utterance retain
  separate styles, and silent/ambiguous prompts are never guessed.
- Focused rows render after their neighbours and expand visually without moving layout or hitboxes.
  A stationary pointer no longer steals focus after keyboard navigation; actual movement restores
  pointer modality immediately. Up/Down now cross height-driven page boundaries continuously.
- Chat speaker names and full clickable quick-reply lines use the same hierarchy. Townstead retains
  ownership of its camera, typewriter, layout, and selection, with only clipped, matching badge fade.

### Fixed

- Custom fonts no longer overlap question or answer lines through hard-coded nine-pixel steps.
- Long questions and multi-line answers no longer push the panel outside its vertical safe region.
- Focus/boundary methods and UI sounds now report or play only when the absolute index actually moves.
- Prepared text invalidates after font, language, resource, visual-config, size, or offer changes.
- `Off` motion is now genuinely instantaneous and `Reduced` genuinely fades only. Row entry,
  focus exit, the selection press, and the outgoing-card fade previously ran on durations
  hard-coded in the animator, so rows still cascaded for three ticks under both profiles.
  Every duration and travel distance now comes from the selected motion profile.
- The number badge, page controls, and scroll affordances follow the active font. They still sized
  themselves from vanilla's nine-pixel glyph box, so a resource-pack font mis-centred the numeral
  and clipped the paging glyphs even though the surrounding card had already been made font-aware.
- The badge numeral colour is a theme token rather than a literal, so the high-contrast and classic
  presets control it like every other colour.
- Card text now follows one stated shadow policy. The page counter and paging glyphs were shadowed
  while the question, answers, and hint were not.
- The panel-opacity slider can no longer wash out the high-contrast preset, which is the one preset
  chosen specifically for legibility; it now holds a minimum opacity of its own.
- Page controls keep a fixed place in the footer and grey out at the first and last page instead of
  appearing and disappearing.
- Scrolling a long answer and then moving focus no longer loses your place in it. Every focus change
  invalidated the prepared page, which re-wrapped the card and reset the row's scroll position even
  though focus never moves a row.
- An offer whose answers do not fit one page is no longer wrapped twice when control hints are off.
- A lapsed offer is now narrated as well as shown, so the existing expiry string reaches screen
  readers rather than only the action bar.
- A question too tall for the card no longer pushes the answer rows off the bottom of the panel. It
  is clipped to the lines that fit, which a large accessibility font on a small window could reach.
- The number gutter widens with the active font instead of being fixed at vanilla's width, so a wide
  font no longer draws the badge underneath the first character of every answer.
- Paging controls are no longer created for a card that has no footer strip. They were never drawn
  there, but they were still hit-tested, leaving an invisible clickable region near the panel edge.

### Development

- A development-only preview screen, `/mcaconversations-preview`, drives the real renderer against a
  set of synthetic conversations. `runClient` cannot show the card any other way -- MCA's Mixins ship
  with no refmap and hard-coded SRG names, so MCA does not load in a development runtime and the
  screen this card attaches to never appears. The command is absent from a shipped jar.
- Render-plan tests assert panel bounds, row containment, badge placement, and page-control geometry
  across thirteen scaled viewports and six font line heights. This is the only automated coverage of
  GUI-scale behaviour, since neither `runClient` nor the Townstead probe runs in CI.

### Compatibility

- Network protocol remains **2**; 1.4.4 introduces no new server truth or packet. Both known MCA
  package roots remain string-targeted and soft-failing, and client presentation classes remain
  isolated from dedicated-server initialization.

## [1.4.3] - August 30th, 2026

The conversation UI and input overhaul. The fixed MCA response popup could not hold the larger menus
already shipped by Conversations, and chat's five-choice cap made later valid answers invisible.
This release makes the exact server-owned offer readable and selectable across the base MCA screen,
typed chat, and Townstead's optional RPG screen without changing answer order or dialogue outcomes.

### Added

- A responsive base-MCA choice card with a distinct question header, left-aligned wrapped answers,
  content-sized full-row hitboxes, visible hover/keyboard focus, and an opaque-enough background for
  readability over the world. Menus page at nine visible responses and show a page indicator.
- Top-row and Numpad `1`–`9`, Up/Down, Home/End, Enter/Space, Page Up/Page Down, mouse, and wheel
  controls. The wheel is consumed while choices own focus, preventing MCA's old hotbar-slot change.
- Immediate selection locking so double-clicks and held keys cannot submit one offer twice.
- An empty-ChatScreen digit shortcut. It closes chat and selects without broadcasting the digit;
  non-empty input, modified digits, and in-world hotbar keys are never intercepted.
- Optional Townstead number badges and digit selection that delegate to Townstead's visible entry,
  submenu, Back, and native selection behavior. The adapter is `@Pseudo`, statically unlinked, and
  verified against the supported 0.7.6 jar; Townstead remains optional.
- Four client display controls: `numberedResponses`, `numericResponseShortcuts`,
  `chatNumericShortcuts`, and `showResponseControlHints`.
- English and Portuguese-Brazilian UI, control, expiry, hover, page, selection, and narration keys.

### Changed

- Chat quick replies are now a vertical block, retain translated components and MCA's offered order,
  and show all choices up to the protocol safety ceiling. The old five-response truncation is gone;
  strict typed multi-digit choices such as `10` work without treating sentences containing numbers
  as selections.
- The network protocol is now **2**. Multiplayer clients and servers must both use 1.4.3. Offers are
  immutable, monotonically revisioned, capped at 64 synchronized answer ids, and never truncated.
  The client selection packet contains only revision, absolute index, and optional villager UUID.
- Numeric selections are revalidated server-side for offer revision, one-shot consumption, index,
  expiry, frontend, villager identity, distance, active interaction, and current constraints before
  the existing MCA `selectAnswer` path runs. Ordinary mouse packets for Conversations-owned questions
  now consume that same offer revision and re-check constraints as well.
- The dual-root MCA Mixin probe now covers the base interaction screen's constructor, production SRG
  render/input/close methods, and dialogue fields. A separate optional probe covers Townstead's exact
  decorated UI members.

### Fixed

- GUI offers no longer inherit a villager UUID retained by an earlier conversation session, which
  could reject a valid numbered response after changing conversation partners. Once submitted, the
  corresponding legacy MCA answer list is also retired immediately so the consumed question cannot
  reappear underneath the responsive card.

### Compatibility

- No MCA or Townstead class is a compile-time dependency. Both known MCA Forge package roots remain
  supported, the base UI falls back to MCA's original mouse screen if synchronization or a hook is
  unavailable, and offers above 64 choices keep the original UI rather than showing misleading
  partial numbering.

## [1.4.2] - August 28th, 2026

Two defects that made the mod quieter than it should have been on MCA 7.6.20. No content was added
and no behaviour changed for anyone who was not already losing something.

### Fixed

- **Eighteen authored affection grants were being discarded at every world load.** They declared
  `"budget": "generous"`, which is not one of the five `DepthClass` keys (`quick`, `standard`, `deep`,
  `relationship`, `service`), so `AffectionApply` threw at parse and `SafeParse` contained each one
  into a no-op — exactly as designed, but the design assumed the content was right. The affected
  beats are the delta-3 `once` payoffs at the end of nine reflective topics (dreams, fears, future,
  happy, hopes, memories, regrets, secret, worries) and nine profession arcs; every one of them now
  declares `deep`. `standard` would have been wrong: those payoffs sit alongside delta-2 `standard`
  beats that would clamp them inside a single session, and `relationship` carries age and romance
  gates that a work conversation must not inherit.

- **`VillagerEntityMCA#getInventory` was declared REQUIRED and does not exist on MCA 7.6.20.** That
  build has no accessor at all, only a `private final UpdatableInventory inventory` field, so every
  7.6.20 start logged an unresolved required member and the living-histories group ran without any
  reading of what a villager is carrying. It is now an optional pair — the 7.7 method first, the
  7.6.20 field second — matching how the `Trait#getId`/`Trait#id` drift is already handled. Two
  supporting changes make that possible: `bindGetter` now finds declared fields anywhere in the
  class hierarchy instead of only public ones, and the capability-group comment no longer claims
  that every member below it was verified identical across all three probed MCA builds.

## [1.4.1] - August 28th, 2026

The conversation overhaul. Villagers have always had plenty to say; the problem was that the game
kept letting you answer a sentence they never spoke. This release rebuilds the conversation around
one rule — every reply answers the line before it — and then expands what there is to talk about.

**This entry is the whole of the 1.4 line.** The coherence work and the living-histories layer built
on top of it were briefly separated into a 1.4.0 heading and an unreleased successor, which produced
a changelog that claimed both that the two were one release and that turning the second off
"reproduces 1.4.0 exactly". They are one release, and this is it. Nothing was dropped in the merge;
what follows is every change since 1.3.0, with the correctness fixes below applied on top.

**What that comes to.** 3,339 beat contracts and 3,025 reply contracts across 917 question nodes and
3,079 buttons; 12,961 lang keys in each of English and Portuguese; 37 profession profiles; 2,154 chat
intents. Forty-one topics carry contracted beats. No route in the corpus is uncontracted, every topic
meets the subject-family breadth its own depth class asks for, and all three debt ledgers are empty.
The full numbers ship with the release in `reports/coverage.md`, generated by the build.

**One target is short of the spec, and it is now measured properly.** Two specs state it and they do
not agree: the coherence spec asks in §9.3 and §15.5 for meaningful personality overlays on at least
25% of referenced say pools raw, and the living-histories spec raises that to 30% while keeping the
salience-weighted target at 90%. The later number governs, so the target this release is measured
against is **30% raw and 90% weighted**. It has **12.8% raw** (418 of 3,258) and **24.9%
salience-weighted**.

The raw percentage fell during the release while the overlays themselves did not: the corpus grew by
the living-history scenes and the new topic funnels, which ship with one say pool each and no
personality variants yet, so the denominator moved and the numerator stayed put. The weighted figure
is the more honest one and the harder one to move — it prices a signature line at eight farewells —
and its per-tier breakdown says exactly where the work is: the signature tier is at 100%, all 394
pools in all twenty-one namespaces, and the 2,319 substantive pools are at 0.9%. Both numbers have a
ratchet that fails the build if they fall, and the overlay ledger is empty rather than being used to
excuse the difference.

### Fixed — half of the generated work conversations could never be chosen

**Eighteen professions had dynamic work scenes and could not reach a single one of them.** The scene
index filed everything under `purpose/topic` and kept the first 128 entries of a bucket in id order.
That bound is a real one — it is what stops a datapack costing frame time — but the shipped corpus
files **256** scenes under `topic:work`, so exactly half of them were discarded before a single
eligibility check ran. The boundary fell inside the leatherworker's pack, mid-arc: `stubborn_hide`
kept its blocked state and lost its resolution. Everything alphabetically after it went with it —
shady wizard, scribe, mercenary, outlaw, librarian, mason, nitwit, unemployed, shepherd, toolsmith,
weaponsmith, miner, netherian, oceanographer, woodworker, priest, vampire expert, werewolf expert.
The librarian's damaged-volume arc that the README uses as its worked example was among the
unreachable.

The index now files a scene under `purpose/topic#profession`, once per profession it names, and a
lookup merges this villager's leaf with the profession-agnostic one. This is not a widened bound: a
scene naming a profession was *already* rejected outright for every other one, so the leaf returns
exactly what the old bucket returned after filtering — without the truncation. The largest leaf in
the shipped corpus now holds seven scenes rather than 256.

Three things make sure it stays fixed:

- **Truncation is no longer silent.** The catalog records every leaf that lost scenes and the first
  id it dropped, the loader logs it at error, and the reports print authored and indexed counts side
  by side. The old lint read the *truncated* buckets — the one piece of evidence a truncation
  destroys — and so could never have failed.
- **Reachability is asserted directly.** Every shipped scene must come back from a lookup for the
  leaf it is filed under, and every profession that owns scenes must be able to reach all of them.
- **The scored cap stopped being an editorial decision.** Candidates now reach the 32-candidate
  scoring bound in authored-priority order rather than alphabetically, so a scene can no longer be
  dropped for its name while a less important one survives.

### Fixed — weekly mention caps above one never fired

`max_mentions_per_7_days` was derived from the scene's last-seen day alone, so the count it produced
was 0 or 1 and nothing else. A cap is reached when the count is *at least* the cap, so a cap of 2 or
3 was unreachable: **134 of the 316 shipped scenes** had no weekly cap at all, and only their
separate cooldown held them back.

Each scene now carries a small ring of seven daily bins beside its last-seen day — two bits per day,
saturating at three, anchored on that day and shifted forward as days pass. Fourteen bits per scene;
the record stays the handful of small numbers it was. The window is exactly the seven day labels
`today-6 … today`, because "not more than seven days ago" spans eight. Saves written before this
release load unchanged: a stored last-seen day with no ring counts as the one mention it is evidence
of, and counting proceeds correctly from there. A server clock moved backwards under-counts for a few
days rather than locking a scene out of its own cap.

### Fixed — `fallback` was schema a pack author could rely on and runtime could not honour

The 316 shipped scenes make **219** `fallback` declarations, each naming the less specific scene to
degrade to when the preferred one cannot be told. The loader validated them and the director never
followed one: a scene that failed late binding simply dropped out, and the conversation fell all the
way back to the static route.

The director now walks the chain — nearest hop first, at most four hops, cycle-guarded, and re-gated
at every hop against the identical eligibility stack the preferred scene had to pass. A degrade is
never a way around a gate: if the general work scene is inside its own cooldown, it is no more
selectable than the specific one that led to it. Reached only after the preferred scene fails, so a
fallback never competes with the scene that declared it, and named in the selection trace as
`degraded to` so it is visible in `/conversations explain`.

Load-time validation is stricter to match, because the field is now load-bearing: a fallback must
exist, must not name itself, must not close a loop, and must share the purpose and topic of the scene
that names it. A fallback that changed the subject would answer a question about work with a line
about the weather and give the player no way to tell that is what happened.

### Added — the committed generated content is verified against its authoring sources

`build.gradle` has claimed since the content compiler landed that `ContentCompilerTest` regenerates
and re-asserts the committed generated files on every test run. No such test existed. The generated
corpus — scenes, episode/thread/commitment templates, beat and reply contracts, chat intents, both
lang files — could drift from `src/content` in either direction and nothing would notice.

It exists now, and it is non-mutating by construction: the whole output tree is copied to a scratch
directory, the compiler runs against the copy, and the copy is compared back byte for byte. Stale,
missing and left-over files are all reported by path. A failing check leaves the working tree exactly
as it found it; regenerating stays an explicit author command.

```
./gradlew verifyGeneratedConversationContent   # check only, also part of `check`
./gradlew generateConversationContent          # regenerate, for the author
```

### Added — continuous integration

The project had no CI. Everything above is checked by `./gradlew check` rather than by compiling —
unreachable scenes, replies that answer nothing, locale key parity, content drift — and none of it
ran anywhere but on a maintainer's machine. `.github/workflows/build.yml` now runs the whole suite on
JDK 17 for every push and pull request, builds the reobfuscated jar, and keeps the jar, the
conversation reports and (on failure) the test report as artifacts.

The suite is **807 tests**, up from 682.

### Fixed — documentation that described a different mod

Several claims had drifted from the code they describe, and a reader had no way to tell which was
right:

- the README said radius-local chat was **on** by default; `chatModeLocalChat` has defaulted to
  `false` since 0.8.1, which is what `CONFIG.md` and the code both say;
- the README listed two optional integrations. There are four: **MCA: Quests**, **MCA: Reputation**,
  **Townstead** `[0.7.5,0.8)` and **Serene Seasons**, all of them already in the metadata and config;
- the README counted **5,524** translated strings per locale. The shipped assets carry **36,255**
  key/value entries per locale across the 23 namespaces, of which 12,961 are the base `mca_dialogue`
  pool. Both numbers are now stated, so the metric is unambiguous;
- the README promised "one unprompted conversation per villager per day". Greetings are the whole of
  what a villager currently opens on its own; the budget and gate for fuller unsolicited
  conversations exist and are idle, and the copy now says so rather than describing 1.5.0;
- two specs disagree about the personality-overlay target — the coherence spec asks for 25% raw, the
  living-histories spec for 30%. The later number governs and is now named as the one this release is
  measured against;
- `DATAPACK.md` documents `fallback`, `max_mentions_per_7_days` and profession-based scene indexing
  as the load-bearing rules they became this release;
- `gradle/` held a byte-identical copy of `docs/BRANCHING-CONVERSATIONS-IMPLEMENTATION-PLAN.md` and a
  stale copy of `docs/PHASE-0-EVIDENCE.md`, both left behind by a move out of another repository.
  Removed; `docs/` is the one canonical location.

### Added — conversations now declare what they mean

**The old graph knew its own shape and nothing about its own sense.** It could prove a topic was
reachable, localized, balanced and inside its heart budget while a farmer said the weeds negotiate
hardest and the game offered "You don't sound like you enjoy it." That happened because MCA decides
which buttons to show from the *answer's* constraints alone — it never looks at which villager line
led there — so forty professions' opening lines all fed one page of five fixed replies, and no
condition on any result could have hidden a button that did not fit.

The fix is a layer the mod did not have: every villager line now declares what it means.

- **A beat** is a `say` pool and the `next` question it opens, treated as one authored unit. It
  declares its speech act, subject, polarity, how open the villager is to being asked more, the facts
  every one of its variants establishes, and which player stances make sense after it.
- **A reply** is one button, bound to its exact `question/answer`. It declares its stance, its tone,
  the facts its wording takes for granted, and the facts it introduces — so "I'll bring you some" can
  be refused on any route where nothing established a *some*.
- **An outcome** says how the villager took it. A rebuff, a hurt or a closed boundary may only open
  apology, clarification, respect or the door — never a page written for a villager enjoying the
  conversation.

All of it is datapack-loaded from `data/<namespace>/conversation_beats/*.json` and merged across
namespaces like the topic catalog, so a profession pack ships its meaning alongside its dialogue with
no Java patch. Malformed metadata logs and is skipped; a failed reload keeps the previous catalog.

- **`conversations_session` gained a `turn` op.** It names the beat a result is playing, so the live
  session knows what was just said and what it established. It grants nothing and speaks nothing.
- **The live session now carries semantic turn state** — current beat and subject, the villager's last
  act, how the last player line landed, the facts established so far, and a short ring of recent
  beats. Bounded and transient, as before; anything that must outlive the conversation is still
  written explicitly.

### Changed — "Tell me what would help" no longer follows "Get away from me"

**The `noticed` branch is the first funnel to be rebuilt.** Thirteen villager lines used to converge
on a single page whose four buttons were *Tell me what would help*, *I'll be around*, *Let's talk
about something else* and *I'll let you be*. Those buttons arrived after the villager shared good
news, after they told you your apology was not wanted, after they flatly declined to elaborate, and
after they told you to get away from them. Every one of those pairings is a non-sequitur, and no
condition on any result could have removed a button MCA had already decided to show.

It is now twelve continuation pages, one per meaning:

- an accepted apology, an invitation to explain yourself, and a rebuff that closes the subject;
- shared elation, and elation you just deflated;
- a steady week acknowledged, a small trouble admitted but not named, a "fine" defended, and the
  moment a villager finally says they are not fine;
- grief validated, grief met with quiet, and grief dismissed.

Each page offers only what its inbound line supports. After a rebuff you may apologise, ask what you
actually did, back off or leave — nothing else. After grief is dismissed there are three buttons and
none of them is an offer of help. "Tell me what would help" survives in exactly one place: the page
you reach by telling a villager, to their face, that they are not fine and you both know it.

Along the way, one variant of the brush-off used to end with "Good day." while its two siblings only
grumbled — a farewell in a pool whose other lines invited a reply. All three now close the subject,
so the page they open is right for whichever one a player reads.

**Chat mode moved with it.** The three intents bound to the old page are replaced by thirty-five
bound to the new ones, so every new button is reachable by typing as well as clicking.

### Changed — good standing no longer asks how to make amends

**Five different verdicts shared one page**, so every player who asked what the village thought of
them was offered *How could I make things right?* — including the ones nothing was wrong with. The
villager then had to answer "there's nothing hanging over you that words would fix", which is the
system apologising for a button it should not have shown.

Standing is now five conversations:

- **well thought of** — ask what they've heard, ask what keeps it that way, or deflect the
  compliment; the follow-up thanks them or promises to keep deserving it;
- **not yet placed** — ask what would give them a reason, ask what *they* make of you, or say that
  being nobody in particular suits you fine;
- **poorly thought of** — ask what they've heard, ask what would mend it, or say it isn't who you
  are;
- **an unresolved incident** — the only place the public apology lives, and the only place it can be
  offered, because it is the only branch where something is actually outstanding;
- **asked already today** — press, apologise for asking twice, or leave.

Every one of them names the reputation tier or the recent deed it is actually talking about, and the
"what have they heard" line is now written three times over, because good news and bad news do not
sound the same in a villager's mouth.

### Changed — a check-in now answers the state it found

**"How have you been?" had two follow-up pages between it and everything a villager could be.** The
good-news page received gratitude for a gift, ordinary contentment, a festival, open flirtation, a
villager alarmed at the blood on the player, and a villager whose good week the player had just
belittled — and offered all six *Whatever you're doing, keep at it*, *Careful, you'll ruin your
reputation*, and *Things have been alright with me too*.

Six new pages take the states that never belonged there:

- **the festival** — ask what they do for it, wish them the day, or admit you have been eating since
  dawn as well;
- **smitten** — take up the offer, return the warmth, or gently keep things to the weather;
- **the player is bleeding** — the villager wants you sat down, and the buttons are about your
  injury, not their week;
- **the good week you dented** — apologise, give it back to them, or explain what you meant; nothing
  else;
- **awake at the wrong hour** — a page about being unable to sleep rather than about a hard stretch
  generally;
- **the brush-off** — after "thank you for the vote of confidence", you may apologise, ask again
  properly, or back off.

The two pages that remain keep every button they had, because once the wrong lines stop arriving at
them the buttons are right — which is the whole point of splitting by meaning rather than by topic.

### Changed — every trade now has its own conversation

**This is the change the rest of the release was built to make possible.** Thirty-seven professions
shared one page of five replies. A farmer said the weeds negotiate hardest, an armorer said every
dent is a funeral that did not happen, a florist said a bouquet is somebody's apology — and all
three were answered with *You're good at what you do*, *Why does it matter to you?*, *You don't sound
like you enjoy it*, *You'd say that whether it was true or not*, and *I'll let you work*. Then all
eight possible reactions to those met one further page offering *Have you tried it the other way?*
and *It sounds like it's wearing you down*, whichever way the conversation had gone.

**Every one of the thirty-seven now opens a page written for it**, with a follow-up of its own:

- the questions are about the trade. The fisherman is asked what the heron actually takes; the
  armorer, what keeps him up; the librarian, what the worst thing that happens to a book is; the
  werewolf expert, what an unprepared month looks like.
- the compliment names what the village actually gets. *Nobody's died in armour you made.* *The
  children eat properly because of you.* *People live inside your work.*
- the challenge is one that trade would really hear. *It's sticks and feathers.* *Stacking rocks
  isn't a craft.* *It's killing, dressed up in tracking.* Whether it lands as respect or as an
  insult still turns on personality, as it did before.
- the follow-up asks the second question that only makes sense after the first: whether the dents
  tell the armorer anything, which book the librarian would save first, whether the woodworker can
  really name the tree.

Two pages remain shared, and only for the villagers they are actually about: one for a villager who
likes the work — which is also the coherent fallback for a profession from a mod this one has never
heard of — and one for a villager who does not, where "it sounds like it's wearing you down" finally
sits under a line about hating the job rather than under a line about loving it.

### Added — six things to ask every trade about

**One page per trade is not a conversation; it is a better first line.** Having given each of the
thirty-seven professions its own opening page, the obvious next question was what happens when a
player asks about the same trade twice — and the answer was the same page again.

Every trade now has six subjects instead of one:

- **the work in hand** — what is actually on the bench, in the pot, down the drift, on the shore
  today, and what would go wrong if it were left;
- **the craft** — who taught it, what took years, and what still cannot be written down;
- **the risk** — the part of the trade that costs something, which for most of them is not danger
  but a decision somebody has to make alone;
- **what the village gets** — the ledger the villager keeps privately and has never had read back
  to them;
- **where it goes** — the thing they would build, learn, hand on or walk away to, and what is in
  the way of it.

That is a hundred and eighty-five new pages on top of the thirty-seven identity pages, each with
three replies of its own — a question about the trade, an offer of hands or an acknowledgement, and
a second question that only makes sense once the first has been answered. Every one of them is
written for its trade: the shepherd is asked which of three counts they trust, the fletcher what is
wrong with a bent feather, the cartographer what a dotted line means, the miner how they know four
props are enough, the scribe how a first-hand account differs from a well-told second-hand one. The
villager who never had a trade and the one the village decided was simple get all six as well —
being unemployed is a subject, not an absence of one.

Every page carries beat contracts and reply contracts like the rest of the corpus, so the lint holds
them to the same rule: no button appears under a line it does not answer. All of it is reachable by
typing as well as clicking, and all of it is written in both locales.

### Added — professions are described, not just named

`data/<namespace>/profession_profiles/*.json` declares what a trade actually involves: its
archetype, the subjects it can be got talking about, its materials, risks, who in the village depends
on it, and which facts about it are worth remembering between conversations. All thirty-seven ship
with one, and the roster is derived from the work router itself, so a profession added without a
profile fails the build and a profile for a profession nothing routes to fails it too.

A trade from a mod this one has never seen gets a generic profile built from its display name —
enough to hold a conversation, and carrying no invented details about a craft nobody here knows.

### Changed — an optional mod's professions live in that mod's files

**Six of the thirty-seven trades come from mods this one has never required**, and until now
everything they said was mixed into the same three files as the farmer's. That is invisible at
runtime — the loaders merge a directory — and it is the difference between deleting a file and
picking a hundred entries out of a shared one when Vampirism renames a profession.

Each owning mod now has files of its own: `work_<owner>.json` and `terminal_work_<owner>.json` for
its beats and replies, `profession_<owner>.json` for its chat intents, and the profile file it
already had. The dialogue pages were always one file each, named after the trade. Between them, the
whole of what this mod says about More Villagers, Ars Nouveau, Chef's Delight, Ice and Fire,
Vampirism and Werewolves can be listed — and removed — without opening a shared file.

The new lint holds that in place and checks the thing underneath it: no profession-owning mod appears
in `mods.toml` at all, mandatory or optional; only Forge, Minecraft and MCA are ever mandatory; each
owner's files contain that owner's professions and nothing else; and every chat intent bound to an
optional trade's page is scoped to that page, so an absent mod cannot cost a player a wrong match on
a typed line. The roster is read from the shipped work router rather than kept by hand, so a seventh
optional mod is covered the day it is added.

### Added — personality is audible where it matters

**Sixteen personalities, and one narrator.** MCA rolls a personality onto every villager and this mod
has always shipped a lang overlay per personality — but the overlays stopped at the topic openers.
A villager said one sentence in their own voice and then handed the next six exchanges to a single
narrator. Confident and gloomy closed a subject against you in identical words; a crabby farmer and
a tender one described their trade with the same sentence.

Three things changed.

**Voice families.** Spec §9.1 is explicit that personalization composes in layers and that a separate
tree per combination is the wrong shape — sixteen paraphrases of one sentence is exactly what the
paraphrase lint exists to reject. What actually differs between a confident villager and a crabby one
telling you the thing they do not tell people is not the sentiment, it is the *approach*: whether
they state it flat, joke first, turn it outward, understate it, feel its weight, or take their time.
There are six of those in MCA's roster, not sixteen. `VoiceFamily` is the documented map from every
personality — 7.7 ids, the 7.6 spellings, and `athletic` — to one of them, and the build enforces
that the six families and the overlay roster are the same set.

**Signature beats.** §9.3 designates the lines where personality must be audible, and
`SignatureBeat` derives that set from the beat contracts instead of a hand-kept list: a beat is a
rebuff because its speech act is a rupture, not because somebody ticked a box. Five tiers — the line
that opens a trade and the line about how it was learned; refusals, hurt, boundaries and dismissals;
deep-topic disclosures; commitments; and callbacks. Two hundred and twenty-one pools, and a new one
authored next month arrives already designated.

**All of them are written.** Every signature pool now carries authored lines in all twenty-one
personality namespaces, at full variant count, in both locales — a little over twenty thousand lines,
authored once per family and expanded by the build. A gloomy shepherd and a crabby one no longer
close a subject the same way. Ask a librarian what they do and the answer depends on who is asking
and who is answering.

The lint holds it: a signature pool with no coverage fails the build unless it is named in
`src/test/resources/signature_overlay_debt.txt` with a reason, and a line named there fails once it
has been written — so the ledger can only shrink. It currently holds nothing. Overlay coverage across
the whole corpus went from 1% of say pools to 5.8%, and the floor may only be raised; §9.3's 25% is
the target the next releases are aimed at, "prioritizing salience over raw percentage" as the spec
asks.

Along the way, one personality overlay for the burnout reply had been written without a variant
suffix while its base pool has three variants, so MCA could never have drawn it. It is now a proper
three-variant pool in every namespace.

### Changed — which subject a villager opens with depends on who they are

Every trade has six subjects, and the router weighted all six equally: a gloomy villager was exactly
as likely to open on what the village gets out of their work as a friendly one, and a confident one
as likely to open on what it costs them. Six equal weights is not personalization; it is a coin toss
with six sides.

Each trade now carries a second router result per subject, conditioned on the voice family that
subject belongs to. The bright voice reaches for what is happening today, the quiet one for the
craft, the tender one for the risk, the warm one for who the work is for, the settled one for the
long view, and the plainspoken one simply says what the trade is.

**The unconditioned result stays.** That is the part the new lint cares about most: a preference is a
thumb on the scale, never a rail. A confident villager who can never once mention the risk is a worse
villager than one who mentions it slightly less often, and the build fails if a subject ever becomes
reachable only by the personalities that prefer it.

### Changed — "has this person earned it?" is asked by name, not by number

Forty results were gated on `hearts_max: 24`, `hearts_max: 59` and `hearts_min: 0`. Nobody reading
those could say what they meant, and nobody changing them could find every copy — which is exactly
the shape spec §9.4 asks the corpus to stop using.

`RelationshipBand` is now the single documented source of truth — stranger, acquaintance, friend,
confidant, partner, family, tense, hostile — and a new `conversations_relationship` condition lets
dialogue name one:

```json
{"conversations_relationship": {"at_least": "friend"}}
{"conversations_relationship": ["stranger", "tense", "hostile"]}
```

All forty gates were migrated, and a test walks every heart total from −100 to 120 to prove the
bands that replaced them cover exactly the same players — including negative totals, which is why
the two `hearts_max` forms name the ruptured bands explicitly. The `friend` threshold sits at sixty
rather than a rounder fifty because 24 and 59 were already the corpus's own boundaries: the bands
describe the content that is written rather than asking it to move.

The resolver puts a rupture above warmth and a marriage above a heart total — ninety-five hearts with
something unresolved between you is not a friendship, and a spouse is a spouse at five. It fails
soft: an unreadable relationship is a stranger, because a compat break must make villagers reticent
rather than make them confide in someone they have never met. The `family` band is in the vocabulary
and deliberately never returned, since MCA's parent/child relations are not among the members this
mod binds; the lint keeps shipped content from gating on it until that binding exists.

### Added — teenagers get their own news

Every topic told the three ages apart except one. A ten-year-old and a sixteen-year-old were routed
to the same news page and drew from the same gossip pool — a pool written in a child's voice, in
which a wedding is "there was cake, I had two bits".

Teenagers now have a branch of their own: eight gossip pools in a sixteen-year-old's voice, a page,
four replies and their chat intents. The difference is not vocabulary. The child reports that a baby
was born; the teenager reports that a baby was born and that nobody has asked how the mother is, and
that they will be the one minding it every second evening. Telling them straight is worth something
to them, and being told they are too young to repeat a thing lands as the rebuff it is — with
personality overlays in all twenty-one namespaces, because a rebuff is a signature beat.

A new lint holds the whole separation in place: within one topic, no two age groups may open the
same page or draw from the same pool.

### Added — the arcs are a promise, and both halves are now declared

Eight topics already came back days later: tell a villager a fear and they raise it again, and what
they say depends on what you did about it. That worked. It was never *declared* — the beat contract
has carried a `callback` field since the metadata layer landed and not one beat used it. So nothing
checked that the line which advances an arc and the line which resumes it are talking about the same
thing; the two halves could drift apart and every lint would still pass, because each half is
individually well-formed.

Ninety beats now declare the callback they make, read from the shipped results rather than a
hand-kept list, and a new lint joins the halves: a line that advances an arc must declare it, a
declaration must name lines that can actually consume it, and an arc must be startable and
resumable — with more than one way in and more than one way back, or it is a scripted sequel rather
than something the player did.

**It found a half-built feature immediately.** Twelve results advanced the `us` and `family` arcs —
every serious choice in the relationship and family topics — and neither arc had a single page that
read the progress back. You negotiated a future, or were told a worry and gave the villager space,
and they never raised it again. Both arcs now return: three pages each, with what the villager says
turning on whether you held to what you said, let it drift, remembered, or admit you forgot.

Because a callback is a signature beat, all ninety carry personality overlays in every namespace.
Overlay coverage is now 7.7% of say pools, up from 1% at the start of the release.

### Added — the plan a villager told you about now comes back

Every one of the thirty-seven professions would tell you, once, the single thing they wanted. The
armourer's suit that nobody ever needs. The priest's list that has never been written down. The
outlaw's trade at any wage, from anyone willing to be seen teaching him. And the next conversation
began as though you had never asked, because the work topic had no callbacks at all — the one thing
spec section 7.3 asks each profession for by name.

Encouraging that plan is now a promise the mod keeps. The profession hub opens a resume page when
the arc is set, and the line that opens it is that profession's own: thirty-seven of them, each about
the plan that profession actually voiced, in the three shapes a plan takes between conversations. It
moved, it did not, or it turned into something else. You can ask what the next step is, ask what
would move it, or say you have heard this before — and the last of those is answered honestly.

All thirty-seven of the lines that make the promise are written in every personality namespace, so
the ledger of unwritten signature overlays is still empty.

### Added — seven standard topics that never remembered anything

Section 8.1 asks every standard topic for at least three callbacks or state-sensitive revisits.
Seven had none: village, people, neighbour, rumours, standing, news and noticed. You could offer to
put a hand to a fault in the wall, take an errand quietly to somebody's door, agree not to spread a
thing that was probably untrue, or promise to look in on a villager who was hurt — and none of it
survived the conversation it happened in.

Each of the seven now has an arc, advanced by the two places in that topic where the player actually
undertakes something. The village asks when would suit. The neighbour tells you they mentioned
somebody had been, and didn't say who. The one who was hurt says you came back, or says plainly that
you did not. Rumours tells you whether the thing you asked to be kept has been kept — and, once,
that it got out and not through them, which is a thing they can't prove and you can choose to
believe.

Fourteen advancing lines and three disclosures, all written in every personality namespace.

### Added — the release now ships its own coverage report

Phase 9 asks for a content coverage report in the release artifacts, and a hand-maintained coverage
table is wrong within a week. This one is generated and asserted deterministic, so the interesting
question -- "what did this change do to it" -- is a diff.

`./gradlew build` now leaves four documents beside the jar in `build/libs/reports/`: the adjacency
report in English and Portuguese, the coverage table, and the (empty) list of uncontracted routes.
The coverage table counts contracts, every topic's depth against the target its own depth class
sets, personality overlay coverage, chat intents, profession profiles and locale key totals.

### Added — authoring documentation for everything the depth pass introduced

`DATAPACK.md` gained sections on what a beat's `subject` is for and the depth each class owes, the
wildcard reply contract the gossip pages need and why nothing else should use it, the two verbal-tic
caps and what they exclude, the generated reports, and the debug commands worth reaching for in a bug
report. The authoring checklist gained the three items the new lints enforce.

It also gained migration notes: heart numbers replaced by relationship bands with the exact
thresholds that preserve the old gates, why MCA's native personality condition must never be used,
where an optional mod's professions live, that beat subject ids were renamed, and that every reply
button now needs a chat intent.

### Added — every button can now be said out loud

Spec section 16 asks that every non-exit GUI answer be selectable through chat mode. Eighty-nine
were not. They were the pages the coherence migration left alone: you could press "What's keeping
you up?" at two in the morning, and typing it did nothing at all.

All eighty-nine have chat intents now, and every phrase they add is asserted in the matcher test, so
"selectable" is a fact and not a claim. A new lint keeps it that way in both directions — a reply
button with no intent fails the build, and an intent naming a button that no longer exists fails
too. Menus and ways out are exempt by the mod's own existing rule: chat jumps straight to a
question-and-answer pair, so the menu path is never walked, and "never mind" is the way out.

Two shipped intents needed a decisive word once the corpus grew by ninety entries — inverse document
frequency shifts under everything — and both were fixed by giving the in-context intent the word its
own phrase turns on, rather than by weakening a topic entry a player types cold.

### Fixed — twenty-nine reply buttons that had no contract

The gossip-driven pages — neighbour, the five news branches, and rumours — were the ones the
coherence migration could not reach, because their opener is not a `say` key at all: it is chosen by
event type at runtime, so there is no single inbound line to name. They now answer the wildcard,
which for a gossip page is the truth, and section 16's "100% of named response answers have reply
contracts" is met.

While contracting them, a quieter bug surfaced: a hundred and thirty-six results played a line whose
beat contract existed and never recorded it, because the result carried no beat id. Everything that
reads the session afterwards — facts, callbacks, the stored subject — saw nothing happen. They are
stamped now.

### Changed — the mod stopped saying "Aye"

Nine thousand lines written to one brief drift towards each other, and two habits had set in that no
paraphrase check can see, because each line on its own is perfectly good. "Aye" opened 3.7% of the
English corpus. "Right you are." stood fifty times, "I'll let you get on." thirty-seven, and between
eight sentences they were doing every goodbye in the mod.

They are thinned out, and two caps now hold the line: a word that is not an ordinary sentence opener
may begin at most one line in fifty, and no exact sentence may stand more than twelve times. Both
run over Portuguese as well as English, with a Portuguese list of ordinary openers rather than an
English one translated, and both exclude button labels — a label reading the same on every page is
an affordance, not a tic, and the lint asks the dialogue files which keys are labels rather than
guessing from the key's shape.

Four Portuguese lines had collapsed several distinct English goodbyes into one apiece; each minority
reading has its own words back.

### Added — the review artifact now reads in Portuguese too

Key and placeholder parity was already exact, and says nothing about whether the Portuguese
conversation *reads*: parity is satisfied by a key that exists. The adjacency report — every node,
every line that can open it, every button and every reaction — now renders through the Portuguese
lang file as well, to `build/reports/conversations/adjacency.pt_br.md`, and fails on the two things a
reviewer cannot work around: a pool with no Portuguese lines, and a button with no Portuguese
wording.

### Added — a broken datapack no longer takes the conversation with it

Beat contracts are keyed twice, by id and by the route they contract, and two packs that both claim
one route are a real conflict the catalog refuses to build. The loader has always kept the last good
catalog rather than emptying itself, and nothing proved it. Now something does — including the other
half, which matters just as much: a pack that removes every beat has removed every beat, and that is
a choice, not a failure.

### Changed — `origin` moved to Personal, and two topics stayed where they were

Section 14.1 files `origin`, `player` and `shared_history` under particular categories. `origin` has
moved to Personal to match, because where somebody is from is a fact about them rather than about
the place they live now.

`player` and `shared_history` have deliberately not moved to Relationships. That category is gated on
`family` in the shipped hub, so a topic placed there would be invisible to every villager who is not
related to you — which is the opposite of what both topics are for. "What do you make of me?" is a
question for anybody, and a shared history is precisely how a stranger stops being one. They stay
under Personal and Events, where the people who need them can reach them.

### Added — a coverage number that cannot be gamed

Section 16 sets two personality-overlay targets, and the plan says outright that only one of them can
be faked: "a raw percentage may not be met by overlaying terminal small-talk filler." A raw count
treats a farewell and a confession as one pool each, so a corpus could reach its number by writing
twenty-one voices for "see you later" and none for the line that matters.

Every say pool now carries a voice tier read off what its beat already declares, so a line cannot be
promoted by relabelling it: a **signature** line (the ones §9.3 designates) is priced at eight, a
**substantive** one — a line that leaves the subject open, which is the body of a conversation — at
four, and everything guarded, closing or terminal at one. Salience-weighted coverage is the ratio of
those weights, and it ships in `reports/coverage.md` beside the raw figure, with the per-tier
breakdown that shows where the gap actually is.

This release stands at **24.9% salience-weighted** against a 90% target, and the breakdown says
exactly why: the signature tier is at 100%, and the 2,319 substantive pools are at 0.9%. Both numbers
now have a ratchet that fails the build if they fall.

### Added — a typed claim can always be pointed back at a click

Storing what a player said about themselves is the one place this mod keeps a record whose origin is a
person rather than the world, and the entire safety argument for doing it is that the record can be
traced to a button. The machinery enforced that; nothing checked the content, and no content used it.

Both are fixed. Funnel replies can now carry a claim, the first two ship on the `player` topic, and
three lints hold the invariant for everything written after: a recorded claim names the button it is
attached to and no other, it carries a value the store can actually hold, and nothing waits on a claim
no button can record — a condition on a claim nothing writes is a branch that can never be taken.

### Added — the feature switches are checked, not just documented

Every switch in this mod is supposed to have an off state that reproduces the previous release
exactly, and that promise lives in the content: a generated route sinks itself when its feature is
disabled and the hand-written route underneath stays available. A route that forgot one of its sinks
would not produce an error — it would produce a villager answering a question nobody can turn off, and
only somebody playing with the layer disabled would ever find it.

All 286 generated routes are now checked to stand down for `branching` and `topics`, and every
preselected-scene route for `dynamic` as well. Separately, every button carrying a generated route is
checked to keep a route that survives the whole layer being switched off.

The sign turned out to matter more than the presence: `conversations_disabled` is true *while* a
feature is off, so a negative chance on it is a route removing itself from the off state and a
positive one is a route that exists *because* of it. The first version of this lint read both as
sinks and called every correct fallback a hole.

### Added — a dedicated server is not allowed to reach for a client class

A client class on a server path works perfectly in single-player and takes the mod down the first time
somebody runs a server. That is now a build failure: no source outside the two declared client
packages may import `net.minecraft.client`, no mixin in the common block may name a client type, and
every mixin source must be declared in exactly one of the two blocks — one declared in neither does
nothing at all, silently.

### Added — a hub that knows what this villager has going on

The menu was the same six categories for every villager in the world, whatever was happening to them.
It now surfaces up to three contextual entries above those categories, and each answers a different
question about the person in front of you:

1. **Where were we?** — the highest-priority thread the two of you are already in the middle of.
2. **What's on your mind?** — the villager's most salient live situation that you have *not* been
   told about.
3. **Can I ask about…** — the most salient situation you *have* been told about, offered again.

The privacy rule is structural rather than something content has to remember. A dynamic label may
never be more specific than a domain — your work, the village, your family, your day, or simply
"something" — so there is no wording available to it that could name a person or expose a confidence.
The middle entry is the strictest case: by construction the player has no way of knowing what it is,
so its label says nothing at all, and there is exactly one such entry rather than one per domain,
because five of them could be read for a hint. Fears, regrets and a secret all reach the player as the
same word.

Two further refusals: a situation recorded `speaker_only` is never advertised at all — a menu entry is
a standing offer and a confidence is not — and the same topic is never offered twice under two labels,
which is the menu that makes a player think the two buttons differ.

This ships in chat mode, where the mod renders its own text and can both label and route freely.
Saying one of the offers opens that topic's real conversation, exactly as pressing its button would;
anything that merely resembles an offer falls through to ordinary matching rather than being swallowed.
The GUI keeps its six fixed categories this release. `dynamicTopicSlots = 0` reproduces the fixed six-category hub
exactly, and that knob is now actually read — it had been in the config and consulted by nothing.

### Added — a second villager can join in, on five terms and no others

Group conversation is the feature every game of this kind gets wrong in the same way: a bystander who
may say anything ends up saying nothing in particular, and the result is a chorus of villagers
agreeing with each other. So this first slice is chat-only, off by default, and closed.

Five shapes exist and nothing else is allowed: corroborating or qualifying something public, differing
about a low-stakes preference, a coworker adding a detail only the trade would know, a family member
remembering the same event differently, and somebody saying "that isn't yours to tell."

Each shape names the footings an interjection may rest on, and that is what does the work:

- Corroboration needs having been there, having been told by somebody who was, or the thing having
  been announced. A villager with no connection to an event cannot confirm it.
- A trade detail needs the trade — compared exactly, not by archetype. A fisherman and a farmer are
  both outdoors, which is not the same as knowing which batch to use.
- A different memory needs the family tree, read from MCA rather than kept here.
- A boundary needs standing. Objecting on behalf of a thing you know nothing about is an
  interruption, not a boundary.
- Only friendly disagreement is open to anybody, because a preference needs no source — which is
  exactly why it is confined to things nothing turns on.

Every interjection also has to answer the beat that was just spoken. A line that answers some other
beat is a line that merely happened to be said next, which is the thing the plan rules out by name.

Three speakers including the lead, and the cap is not a tuning knob upward: a fourth line arrives
while the player is still reading the second. Turn order is fixed rather than simultaneous, and a
boundary goes first — hearing "that isn't yours to tell" after two people have already added detail
to the thing is worse than not hearing it at all. Nobody speaks twice, and while somebody is spending
a confidence nobody makes small talk over it.

Fifteen lines ship, three per shape, in both locales. Turn it on with `group.enabled`.

### Added — news that travels, and can be corrected

A thing one villager knows can now reach the villager standing next to them, and every rule about it
is a refusal rather than a feature.

The event id survives every hop. That is the whole point: a story that has been round the village
three times is still *the same event*, so a later correction addresses it rather than one villager's
copy of it. `conversations_episode` gained `{"op": "correct"}` for exactly that — it changes the
footing, not the event, and never the source, because being told the truth does not mean they were
there after all.

What a story loses on the way: one step of confidence per hop, fifteen salience per hop, and after
three hops it stops entirely. What it does not lose is its privacy — a confidence does not become
ordinary by being repeated — and what it never gains is detail. Propagation weakens an account; it
does not invent one.

- Anything the holder may not share does not move at all.
- Where a fact may be described but its people may not be named, the participants are **dropped from
  the copy**, not carried and hidden. A name kept in a record is one authoring mistake away from
  being spoken.
- What a player said about themselves never travels unless the player made it public. Permission has
  exactly one representation, and it is the privacy level itself: a flag beside it would allow the
  contradiction of a confidential fact that may nonetheless be repeated.

It runs on the existing low-frequency sweep, among villagers near an online player, and moves at most
four stories per pass across the whole server. The bound on *where* is not only about cost — a rumour
spreading through empty chunks would be a simulation nobody could have witnessed, and the first a
player heard of it would be a villager referring to something that had never happened in front of
anyone.

Provenance gained a hop counter for this, and the knowledge sources now carry two footings rather
than one: what a source gives by default, and the firmest it could honestly support. Collapsing those
into a single number meant either believing every rumour or never being able to be told the truth.

### Fixed — the daily limit on villagers starting conversations was never enforced

`maxInitiativesPerVillagerPlayerDay` has been in the config since the living-histories layer landed
and nothing read it. The anti-spam policy existed in three places that each knew part of it — the
director charged a score penalty for interrupting somebody working, the greeter checked mutes, the cap
was a number in a file — which is a policy with holes in it.

Every rule now lives in one gate that every initiative path asks, and the order of its checks is
itself part of the policy:

1. **A mute outranks everything.** A player who has said "stop talking" is not owed an exception for a
   villager who happens to have news. If the mute cannot be read, it is treated as present — silence
   is the only safe direction to fail in for a rule that exists to honour that request.
2. **What the villager is in the middle of comes next**, before any budget is spent, because an
   interruption that should not happen at all should not cost anybody their daily allowance. Somebody
   asleep, fighting, panicking, or in another player's interaction screen is unavailable for
   everything except an acute scene. Somebody grieving or part-way through a chore is unavailable for
   small talk and an opinion request, and can still be told a promise has come due.
3. **A fifteen-second real-time cooldown**, which the two purposes that bypass the daily cap still
   have to wait out — "may bypass the daily cap" must not mean "may happen twice in the same breath".
4. **Then the daily budget**, spent only by an initiative that opens a decision page. A villager
   calling hello across the square is a passing line, not a page, and does not use up the day's one
   chance to raise something that needs an answer.

Proactive greeting now goes through the gate rather than its own partial copy of these rules, so a
villager mid-chore or asleep no longer hails anybody. And when several things are outstanding at once,
exactly one is surfaced: the ranking is by how much interrupting somebody for it costs, which turns
out to be the same order the plan lists the initiative classes in.

### Added — villages that are somewhere in particular

Every village in the game was the same village with different buildings. There was nothing a resident
could refer to that a resident of the next settlement could not have said just as well.

A village now has six things, drawn once and kept: a tradition, a public value, a shared work worry,
a landmark, a festival, and an argument currently going on. The draw is seeded on the world seed and
the village id and nothing else — not the day, not the population, not who is asking — so two players
walking in from opposite directions find the same place, and a restart does not quietly rewrite what
the village believes about itself. Twenty-four tokens ship, four per family, in both locales.

The point is not the tokens; it is that residents do not all agree about them. A culture token names
the identity tokens whose holders are for it and whose holders have a reservation, so the festival
reaches each villager through who that villager already is. Somebody who values hospitality endorses
the frost supper. Somebody averse to crowds has something to say about it. Most residents ignore it,
which is the honest majority position and not a failure state — and a villager with no identity
profile holds no view at all rather than being given one.

- A village is all six families or none. A partial culture would hand every scene binding a landmark
  a hole to handle.
- On a merge the surviving village keeps its own culture and records that it took the other one in,
  so the absorbed id keeps resolving for residents who came across. Blending the two would leave
  everybody living somewhere that had never existed.
- A wanderer has no culture, and that reads as *unknown* rather than as an empty set. An empty set
  would say "this village believes nothing", which is never true.
- Renaming a token without stranding the villages that drew it is what the alias table is for.

Datapacks gained `data/<namespace>/village_culture/` and the `conversations_culture` condition, which
asks either what the village keeps or what this resident makes of it — or both at once, so a page
cannot fire for a villager who questions a festival their village does not actually hold.

Townstead installs get six more, in their own file and each declaring the mod that owns it: an
apprentice year, a rule that nobody here grows old alone, a worry that the trades are being learned
less well than they were, the first house, the naming day, and an argument about whether the town
should keep growing. They are things only Townstead makes true, and on a plain install the catalog
filters them out before a village can draw one.

### Added — who people are to each other, beyond the family tree

MCA already knows who is whose parent, child, sibling or partner, and this mod does not keep a second
copy of that — a duplicate family graph is a graph that goes wrong. What nothing recorded was the
rest of a village: who works beside whom, who taught whom their trade, whose work depends on whose,
who is being looked after, and who somebody takes the long way round to avoid.

Eleven observed roles now exist, each with a cause and a lifetime that belongs to the kind of
relationship rather than to whichever code path noticed it. A mentorship, a supply dependency and
somebody being cared for last until they are explicitly withdrawn. Having been at the same fire lasts
three weeks. The same argument twice lasts a month, so a bad afternoon does not become a permanent
feud.

- A role with no cause is refused at the door, exactly as an opinion is. "I avoid him" with nothing
  behind it is the drama the plan rules out by name.
- Seeing a role again refreshes when it lapses and keeps the day it began, which is what lets a line
  say "for years now" and be right. `conversations_role` with `min_days` is the condition that
  checks it.
- Roles are directional, and the mirror is never created automatically. That a smith counts the
  farmer a supplier is not evidence the farmer counts the smith a customer.
- A role that never expires can still be withdrawn, or a villager introduces somebody as their
  apprentice a decade after they left.
- When the per-villager cap is reached, the edge given up is the one with least to say: an expiring
  role before a structural one. A mentorship is not evicted to make room for a shared bonfire.

Datapacks gained the `conversations_role` condition and action. Both share the existing social-edge
cap and the `socialOpinionsEnabled` switch, because they are one layer to a server owner: how much a
village remembers about itself.

### Added — a villager now knows *how* they know

An episode used to carry a free-text `source` next to a privacy level and a confidence, and nothing
tied the three together. That allowed a record which said a villager was *certain* about a thing they
had heard as an *unknown rumour* — specificity with no source behind it, which is the exact failure
the plan rules out.

The four fields section 16.3 asks for are now one bundle with its invariants enforced where the
record is built:

- **Knowledge source** — witnessed, participant, family, coworker, told by a named person, public
  notice, or unattributed rumour. Confidence is clamped to the firmest footing the source can bear,
  so a rumour cannot be spoken as an observation however a datapack marked it.
- **Share permission** — may name, may describe anonymously, may not share. It may be narrower than
  the privacy level implies and never wider, so a confidence cannot be laundered by relabelling what
  may be done with it. It governs passing a thing on; it never stops the person a thing happened to
  from speaking about their own life.
- **Distortion** — authored only, and the runtime never sets it. Propagation costs confidence and
  adds hedging; it does not invent detail. That is what lets two villagers read the same public event
  differently without either contradicting the log about what actually happened.

`told_by` with nobody named degrades to an unattributed rumour rather than being kept as a chain the
villager could not produce, and a teller attached to a first-hand source is dropped rather than
carried as decoration. Retelling an episode preserves its event id, so a later correction can address
the same event rather than a copy of it.

Datapacks gained `knowledge`, `share` and `distortion` on episode templates. Saves from earlier
releases are read as they were written: the three loose fields become a well-formed bundle with
permission derived from the privacy level already on the record.

### Added — seven new things to ask a villager about

The catalog had twenty-eight topics and no way to ask a villager what she enjoys, what she will not
do, where she came from, what she makes of you, how her days actually run, which corner of the
village she is fond of, or what the two of you have been through. Section 8 names all seven. They now
exist, in both locales, and each one is built the same way the shipped topics are rather than as a
single line with three replies bolted to it.

- **interests** — what she does that is hers, and what it would take to be shown it.
- **values** — the rule she holds to and where she got it, plus what holding to it cost her this
  season and the one she was raised on and has since put down.
- **player** — the only topic where you are the subject. Her first reading of you, her current one,
  the afternoon that changed it, and what she says about you when you are not there. Asking for the
  unflattering half is a real button and she answers it.
- **routine** — the shape of a day and the quarter of an hour in it she will move anything to
  protect, with the two ends nobody sees: the first hour, and the hour after the work is done.
- **origin** — where she is from, what she carried here, the season that still smells like the old
  place, and whether this one has become home yet. She has an answer to that and she is not sure it
  is the right one.
- **place** — the corner of the village she would defend in an argument, and the doorway she has
  walked around rather than through for four years.
- **shared_history** — the record she keeps of the two of you, the entry you have certainly
  forgotten, the thing neither of you mentions, and the date nobody marks. It is adult-only and both
  scenes want time on the clock, because there has to be a history before there is a topic.

Each one ships as three tiers on a single button, and only ever one of them is live, so the
consequence of pressing it is never a lottery. A context-gated **scene** wins when its conditions
hold — the hour, the season, how long you have known each other, how close you are. Below that a
two-page **funnel** opens the subject and then goes one step further into it, with a brush-off on
each page that ends the conversation rather than pretending the subject is still open. Below that,
for anyone playing with branching switched off, the plain legacy line, so nothing about switching the
feature off costs a player an answer.

### Added — twenty-nine subjects the topics were missing, and the ledger is empty

The depth lint arrived with fourteen topics on its ledger. It is now empty: every topic in the
catalog meets the subject-family breadth its own depth class asks for.

Part of that was correcting metadata rather than writing content. Whole topics carried a single
blanket subject — `village.home` covered praise, criticism, a named fault, an offer of help and an
insult alike — so the lint was measuring a label instead of the conversation. Naming each beat after
what the villager is actually talking about closed `news`, `people` and `village` on its own, and it
means the trace exporter and the session's stored subject now say something true.

The rest is new:

- **standing** gained the three reputation states section 8 names and the topic did not have. There
  is no tally in most villages, and now saying so opens a conversation instead of ending one: the
  villager will tell you how *they* read you, who would know if anyone, and what they think of being
  measured at all. Above that, being *spoken well of* — by a particular person, out of your hearing —
  is its own branch, because it is not the same as a good score. And a village that is genuinely
  split about you is not a village with no opinion: that has a branch too, where you can ask which
  half the speaker is in and what the other half is still holding on to.
- **noticed** gained six. Section 8 lists grief, joy, anger, guardedness, injury, pregnancy, pride,
  fear and ordinary wellbeing; four existed. A villager on four hearts said they were fine, because
  "fine" was the fallback and nothing looked at their health. So did one part-way through an
  infection, one who was pregnant, one who had just watched you finish something difficult for them
  — the mod already records that as pride and nothing read it — and one who was simply worn through.
  Guardedness was the largest gap: a villager who barely knows you got the same warm page as your
  spouse. It is now a disclosure level with a real cost to pressing.
- **neighbour** and **rumors** each gained a third level. Both ran two decisions deep and stopped.
  You can now ask after the person rather than the story — their family, whether the two of them get
  on, whether they need anything — and whether the villager should be telling you any of it, which
  is the disclosure-posture check section 8 asks for, made into a button rather than a rule the
  content has to remember. A rumour can be questioned in the same way: is it serious, do you believe
  it, is any of it about me, and is this old news everyone but me already has.
- The seven **relationship topics** gained twelve between them, each one a thing section 8 names by
  hand and none of them had: a child's pride and a child's question about a family event; a promise
  you made and have not kept; what they made of you at the start and the version of that afternoon
  you remember differently; where the two of you would actually live; what they are grateful for and
  the thing they have not said; whether they want to be listened to rather than helped, and whether
  what they need is simply to know something.

### Added — every topic is now held to the depth it claims

The graph lint already counted *decisions* along a branch. That is the easy half of spec §8.1. The
other half is breadth: a standard topic needs semantic beat families rather than one subject in four
costumes, a deep topic needs several disclosure levels, and nothing was counting either.

A new lint measures every catalog topic against the floors its own depth class declares — subject
families, disclosure levels, and whether a deep topic remembers anything between conversations — and
`src/test/resources/topic_depth_debt.txt` records, per topic, exactly how many subject families each
one is still short by. The ledger is a ceiling: a topic that falls further behind fails the build,
and a topic that reaches its target and is still listed fails too, so it can only shrink. Fourteen
topics are on it today, and the number beside each is now a fact rather than an impression.

### Added — a rumour can be private

Spec §8 asks the rumours topic to carry a privacy level and to "distinguish harmless chatter from
death, divorce, crime, or a private secret". It did not: a death and a wedding arrived on the same
page with the same three buttons, and every line in the topic was equally open. There was no version
of the conversation in which a villager declined to pass something on.

A death or a divorce — or any news at all, told to somebody who has not yet earned the full version
— now opens a discreet branch instead. The villager gives the fact and no more; you can ask what
kind of thing it is, say you will not ask further, or press. Pressing does not yield the story: it
closes the subject, because that is what a boundary is. Ask after the people rather than the story
and you get the one answer nobody else has asked for this week.

That gives the topic the guarded and closed-subject levels it had never had, and a seventh set of
gossip lines written in a discreet register, covering every event type the gossip system can report.

### Changed — four more funnels, split by meaning

**Food.** Seven lines shared one page, and the first button on it was *I'll bring you some* — offered
after "Must everything be a debate?", after a recipe had been explained, and after nothing in
particular had been named. That last one was not a routing fault but a pool fault: one variant of
the opener answered with a dish and one answered with a shrug, so no reply could point at anything.
Both openers now name something, and the page is four: a preference shared, a method explained, an
argument welcomed, and an argument that was not. Mocking a villager's dietary condition also stops
leading to *There's something I have too* — it leads to a page with two buttons, one of which is an
apology.

**Neighbours.** A villager who had just said *I love them. All of them. ESPECIALLY the loud ones*
was offered "They're not so bad, most of them". There are now three openers — fond, mixed and
sour — and four continuations: shared grievance, an invitation to gossip on terms, a villager who
took the correction, and a villager who told you that you have lived here five minutes. "Go on —
who's the worst?" survives only on the gossip page, where it is met with the refusal it deserves.

**The village.** *Tell me and I'll help fix it* was offered after the villager listed what needs
mending, and equally after they said nothing springs to mind, after they said they would not swap
the place, and after the player called their home a miserable little place. Four pages now: a named
fault, a settled year, a compliment accepted, and an insult that gets an apology page and nothing
else.

**News.** Eleven lines shared four buttons written for a confidence. Good news, a death, an
ambiguous departure, a rebuke for souring somebody's good week and a rebuke for laughing at a
funeral all arrived at *I'll not repeat any of it* and *Everyone should hear about this*. Now: good
news you can pass on gladly, news you soured, news nobody knows the half of — the only page where
spreading it is still an option, and still a mistake — a death, where the buttons are silence, a
question about the villager rather than the story, and an offer to the family, and one page for
having laughed, which offers an apology and the door.

### Changed — a rebuke no longer opens the page for a confidence

The deep topics each had one outcome where the villager tells the player they have got it wrong, and
all of them then opened the page written for a disclosure that had landed well:

- **Life.** "I told you that in confidence, not for marking" was followed by *Tell me more about
  that part*.
- **Dreams.** "I didn't need it measured out" was followed by *I'll help you get there*.
- **Hopes.** "Too much. Right. I'll keep the next one to myself" was followed by *What would the
  first step be?*
- **Regrets.** "You want the detail more than the person" was followed by *I'm still here*.

Each now has a page with three buttons: an apology, a clarification, and leaving.

The same thing was true of the shared close nodes, which greeted every arrival with *Thank you for
telling me* and *That mattered, what you said*. Right for almost everything that reached them — and
wrong, every time, for the partner who has just heard "never" about a future together, the friend
told they brought their own feelings up, the parent told their child needs a firmer hand, and the
villager whose secret was called nothing much. Four repair closes now take those, and only those.

### Changed — every villager line in the mod now declares what it means

The migration ledger began at **985 routes** — every authored `say`+`next` pair in the corpus, none
of them carrying any statement of what the line meant, so nothing could be checked. **It is now
empty.** All 1,520 speaking routes are contracted, and all 1,046 buttons declare their stance.

Getting there was three sweeps, in increasing order of care:

- **Terminal lines** (428 of them) — the villager's last word before the menu. These open no reply
  page, so their contract is short and completely determinate; the act comes from the answer they
  react to and the polarity from the consequence the result actually applies.
- **Interior pages** (329 lines, 504 buttons) — the ones with a reply page after them. Two tables do
  the work, and neither is derived from the content it checks: one says what each button *is*, read
  off its wording; the other says what each kind of villager line leaves room for, read off its
  speech act. Because the second knows nothing about which buttons a page happens to offer, the
  comparison is a real check rather than a restatement.
- **What the check then found.** Eight more pages where a rupture shared a page with lines that had
  gone well — the same defect as the ones already fixed by hand, found systematically instead of by
  reading. A villager who has just said "I'll stop asking, then", "Mine are theirs", "Sorry for
  having an hour that didn't hurt" or "I'll not mention it again" now gets a page with an apology on
  it rather than the buttons written for a conversation that was going fine.

Two rules were corrected in the process, both because the lint was stricter than the design:

- Every decision node is *supposed* to offer a blunt or boundary-testing option, and the villager's
  rebuff is the honest consequence of taking it. The first draft forbade those, which made the lint
  disagree with §10.4. What is forbidden now is only what the spec forbids: warmth after a rupture,
  sympathy after a celebration, humour on an acute line, and flirtation anywhere it has not been
  authored.
- Spec §5.5 bans a page opened by both an invitation and a closed subject *without partitioning its
  answers*. The partition that matters turned out not to be structural: a page offering only "press
  anyway", "back off" and "leave" is right after a partial answer and right after a refusal, and
  splitting it would have produced two identical pages. The rule now asks whether the closing line
  leaves room for every button, which is the question §5.5 was actually asking.

### Added — the whole conversation, as one readable document

`build/reports/conversations/adjacency.md` is generated by the build. Every question node appears
once, with every line that can open it, every button it offers, every reaction, and the page each
reaction leads to. It is deterministic so it can be diffed: the question "what did this change do to
the conversation" now has an answer that does not involve opening 173 JSON files beside a 400 KB
language file.

The report is also where semantic fan-in becomes visible. It counts, per node, how many *different
meanings* can arrive there — which is how the work follow-up's eight incompatible inbound lines stop
being a thing you have to notice by playing.

### Added — lint that fails the build on a non-sequitur

`BeatContractLintTest` refuses content that cannot be checked, and content that can be checked and is
wrong: a button whose stance the inbound line forbids, a button presupposing a fact no inbound line
establishes, a page opened both by a line inviting more and a line closing the subject, a contracted
page with no way out, and a boundary the graph walks straight through.

Migration is incremental and honest about it. `src/test/resources/legacy_unverified_routes.txt`
lists the 985 routes that predate this system and have no declared meaning yet. **That ledger may
only shrink** — a new uncontracted route fails the build outright, and a listed route that has since
been contracted or deleted also fails, so the number cannot quietly stop meaning anything.

### Added — villagers who accumulate a life

The rest of this release makes every reply answer the line before it. This half answers the question that
leaves behind: two farmers with the same personality still had much the same conversational life.
They chose different variants, but neither had accumulated a specific working week, a stable
preference, a remembered disagreement, or a reason to raise one subject instead of another.

Five layers fix that, and the content that proves them runs across every trade in the mod. It adds
capability as well as corpus: with `dynamic.enabled = false` the mod selects exactly what it selected
before, and the hand-written conversation underneath it is untouched.

**The rule the whole layer serves:** variation must come from who this villager is, what has
happened, what is happening now, and what the two speakers remember — not from a larger random
synonym bag.

### Added — the world, read once

Before this release, each dialogue condition queried MCA for itself. Within a single player click one
condition could see the villager at their workplace and the next could see them halfway home, and a
line could be selected on facts that were no longer true by the time it was spoken.

- **`ConversationContextSnapshot`** captures the world once when a topic opens and hands the same
  frozen answers to every selector, condition, template and trace. Pinned fields never change for the
  life of a scene; a small marked set of volatile ones — the hour, the weather, what the player is
  holding — refresh at a turn boundary.
- **Every field carries *why* it has the value it has.** `KNOWN`, `UNKNOWN` and `UNAVAILABLE` are
  three different answers, because "she is not pregnant" and "nothing here can tell me whether she is
  pregnant" are different facts and only one of them is safe to speak. Every optional read must
  declare what an unknown answer means: `fail`, `neutral`, `fallback` or `error`.
- **Providers are isolated adapters.** One field has exactly one owner, enforced at build time; a
  provider that throws costs its own fields and reports a capability failure, never the conversation.

### Added — thirteen new reads from MCA

MCA has always had these answers and this mod never asked for most of them. Profession was inferred
from a *translated display string*, which could tell a farmer from a librarian and could never notice
a profession change.

`getProfessionId`, the assigned chore, panic and grief state, workplace and home positions, MCA
traits, coarse inventory tags, the family tree's parents, siblings, children, partner, deceased flag
and profession, village population, and the building type at a position. All verified present and
identically named across 7.6.20, 7.7.0-beta.2 and 7.7.1-alpha.2, and all reached by name at runtime —
no MCA type entered the codebase.

`Traits$Trait` was the one genuine drift: 7.6 has `id()` returning a `String`, 7.7 has `getId()`
returning a `ResourceLocation`. Both are declared optional and tried in order, so one jar reads traits
correctly on every supported build.

### Added — villagers who are somebody

- **A stable profile per villager**: two interests, two values, a comfort, an aversion, and a work,
  social and disclosure style, drawn from a datapack catalog of 58 tokens.
- **Generated once, from the world seed and the villager's UUID only.** Not the day, not their
  position, not their name, and above all not the player asking — two players meet the same person.
  Restarting, renaming, relocating, rebalancing the weights, or a different player talking to them all
  leave it untouched.
- **Anchors are identifiers, never prose.** The save file contains no English, so a translation change
  cannot rewrite anybody's personality.
- **A profile can never infer a sensitive identity from a job or a mood.** A cleric is not
  automatically devout in a particular way, an outlaw is not automatically cruel, a "sensitive"
  villager is not fragile, and a nitwit is not incompetent. Bans live on the tokens as data and are
  asserted over the shipped catalog rather than left as an editorial note.
- Renaming a token uses an alias table, which rewrites existing profiles forward rather than rerolling
  anybody.

Forty same-profession, same-personality villagers produce at least twenty distinct profiles; across
ten thousand seeds no ordinary token takes more than 45% of its family; every shipped token is
reachable. All three are tests, not claims.

### Added — situations that change, promises that can be checked

A new store beside the existing ones — `data/mcaconversations_history.dat`, deliberately its own file
so a schema change to one cannot risk the other.

- **Episodes**: a concrete situation with a lifecycle. `planned → active ⇄ blocked → succeeded /
  failed / abandoned → remembered`. A resolved project can never become unresolved again: the machine
  refuses it at runtime and a template that tries to declare it is refused at load. This is what makes
  "is it still stuck?" answerable and "the west frame finally held" safe to say.
- **Threads**: what one villager and one player are in the middle of, and what each is waiting for.
  `waiting_on_world` and `waiting_on_player` are separate states, because "the book dried, mostly" and
  "you said you would bring something" are different things to say.
- **Promises the game can actually observe.** A commitment must name a registered resolver, and a
  judging resolver must name a target. If nothing in the running game can watch it, the button has to
  be worded as willingness instead — or declared `manual_neutral`, which is remembered as something
  that was said and never judged kept or broken. A promise made under an optional mod that is later
  removed becomes `unobservable`, never `broken`.
- **Player claims with provenance.** Only an authored reply can create one, and a later contradiction
  keeps both values and opens a clarification rather than silently overwriting the past or accusing
  anybody of lying. Free-form typed text may *select* a claim; it may never *become* one.
- **Social opinions that are directional and caused.** An edge needs a family tie, shared work, an
  observed event or an authored consequence — never a resident-by-resident product, and never an
  unexplained dislike.
- **Bounded and pruned deterministically.** Every collection has a configured cap and a hard ceiling
  the store enforces regardless, so a mis-set property can make the mod remember less but never make a
  save grow without bound. Over the live-episode cap the least salient is *abandoned* — a state a
  scene can honestly speak from — rather than silently deleted. An open promise, an unrepaired rupture
  and a thread somebody is waiting on are never pruned. A worst case of 200 villagers with 20 active
  player pairs each and every collection full is asserted against a byte budget, not merely logged.

### Added — a director that can explain itself

- Candidate pipeline in the plan's order: index lookup, hard eligibility, slot binding, continuity
  priority, transparent scoring, four-level repetition suppression, deterministic choice, freeze.
- **Hard gates are gates, never large negative numbers.** A candidate that fails one does not reach
  scoring at all, so no bonus anywhere can put an ineligible scene on screen.
- **Repetition is tracked at four levels** — exact scene, subject, *rhetorical shape*, and topic. The
  shape level is the one that matters at scale: two scenes can share no ids at all and still be the
  same conversation with different nouns.
- **Reroll resistance.** The seed comes from the world, the villager, the player, the day, the purpose
  and the fingerprint of the eligible set — never a clock or a random source. Closing and reopening the
  screen, switching between the GUI and chat, or changing language all reuse the frozen plan. A player
  who does not like the subject cannot shop for a different one.
- **Every decision is explainable.** `/conversations scene plan` prints the candidate counts, every
  non-zero score term for the finalists, each rejected candidate with the *first decisive* reason, the
  bound slots and where each value came from, and the seed.

### Added — semantic contracts v2

Optional fields on beats and replies. Everything authored before this release behaves exactly as it did.

A beat may declare its predicate, tense, epistemic footing, privacy, the obligations it makes
relevant, the referents it introduces, the episode states in which it tells the truth, and its
rhetorical shape. A reply may declare which obligation it fulfils, which referents its wording
presupposes, the claim it records, the promise it makes, and its epistemic, privacy and temporal moves.

That lets the build catch four things v1 could not see:

1. a non-exit reply that neither fulfils an obligation nor performs a declared topic move;
2. a page whose villager asks a direct question and whose buttons all talk about something else;
3. a reply presupposing a referent that some inbound line never introduced;
4. a tense that contradicts the episode state it plays in — no "still" on a finished thing.

A `reported` or `rumoured` frame must name a source, so a rumour cannot be spoken as an observation.

### Added — a living situation for every trade in the mod

Thirty-seven profession packs, one for each trade the mod knows, written from the six subjects §12.4
gives that trade. Each carries three situations with a state that changes: a farmer's failing crop, a
guard's weak point in the wall, a mason's rushed foundation, a scribe's error running through four
generations of copies. A librarian has a specific damaged book — hers, chosen from authored pools by a
seed made of the world and her UUID, and the same book until it is resolved. Two librarians in one village are worrying about two different volumes while sharing one
authored page.

Every situation plays across its own lifecycle — blocked, active, succeeded, failed, remembered — with
a remind-me route for when you have been away, and an evergreen fallback that claims nothing about any
object and is therefore true whatever the world turns out to be.

Every exchange has a real decision in it. You can ask what pressing the pages would cost, offer to
bring wool — a promise the existing gift path can actually observe — advise her to save the ink, or
disagree with her outright, which is content rather than a wasted turn. Thirty-five of the situations
carry a promise with a registered resolver behind it, so an offer to fetch iron, feathers, timber,
paper or bread is a thing the world can later check you did.

**She does not always agree with you.** Whether she takes your advice or argues the point depends on
her stable values, and the disagreement names the proposition rather than being generic. Conceding
after an explanation and conceding after a disagreement are two different pages, because arriving with
an offer in the middle of an argument changes the subject rather than answering it.

Every line is authored in English and Brazilian Portuguese together. Slots supply complete noun
phrases carrying their own articles, and the sentences around them are written so that nothing agrees
with the noun — which is what makes one template correct for six volumes in both languages.

Every button is pressable and typable, and the compiler writes a matcher fixture for each one as it
emits it, so the two cannot drift apart.

**Topics got the same treatment, gated on the world instead of on an episode.** A profession scene is
selected by a situation that has a state; a topic has no such object, so these are selected by the
context and the profile — the hour, the season, the weather, how long you have been away, how well the
two of you know each other, and what she values. The weather topic only has the wet-work scene while it
is actually raining. Feelings only has the flat-stretch scene for somebody she has known a fortnight.
Fears only reaches its honest scene after dark, and only for a confidant.

### Added — datapack surface

Four new directories — `identity_tokens/`, `episode_templates/`, `thread_templates/`,
`commitment_templates/` — plus `conversation_scenes/`, and nine new conditions and five new actions.
The vocabulary is deliberately small and orthogonal: a pack that wants a new anchor adds a token, and
one that wants a new kind of situation adds a template. There is no condition per interest and no
action per episode kind.

Every action instantiates an authored template rather than a shape, so a result cannot invent an
episode kind or an unregistered promise from JSON.

`conversations_say` gained a `slots` list, which fills the positional args after the vars.

### Added — configuration and operator commands

`[dynamic]`, `[history]` and `[group]`. Every switch has an off state that reproduces the static
conversation exactly,
and `dynamic.enabled = false` silences the whole layer without touching seven other flags.

Eight new `/conversations` subcommands for inspecting generated state, which ordinary play
deliberately never shows: the profile, the history, the plan and why it won, a dry-run candidate list,
the context snapshot, and the compat capability status. One narrow `history forget confirm` drops a
single villager's profile and history and says exactly what it dropped; there is deliberately no
wipe-everything command.

### Added — tests and reports

42 new tests, taking the suite from 640 to 682, all green. They cover profile determinism and
distribution, anti-stereotype constraints, alias migration, NBT round trips for every record family,
malformed-row containment, forward schema tolerance, cap enforcement, the episode state machine, the
seeded slot pools, and nine coherence lints over the shipped scenes.

Four new generated reports beside the existing four: `scenes.md`, `identity-coverage.md`, `threads.md`
and `memory-schema.md`, all deterministic and diffable.

Three lints caught real bugs in this release's own content and are worth naming, because they are the
reason the layer is trustworthy: a chat intent whose authored phrase could not pass its own
`requiresAny` gate; a page where the villager left a decision open and none of the buttons decided
anything; and a `practical_help` reply offered after a line that does not allow it.

### Changed

- `SceneCatalog`, `IdentityCatalog` and `NarrativeCatalog` return their contents in sorted order.
  `Map.copyOf` makes no ordering promise, and a report or lint walking one directly would have
  produced a different ordering on a different JVM run.
- `Confidence.weakened()` skips `SELF_REPORTED`: a story that has travelled one hop must not come out
  as "the player told me about themselves".

### Compatibility

Saves from 1.3.0 load unchanged. The new stores are separate files that simply do not exist yet; the
existing progress ledger, disposition vectors, MCA memories, arcs, milestones and affection budgets
are read and written exactly as before. A world opened once under a later build and rolled back is
read with the current reader rather than discarded.

No fabricated first meeting is backfilled for an old pair. A villager who has known you for months but
has no event record says so honestly rather than inventing a memory.

## [1.3.0] - August 25th, 2026

Two things. MCA renamed its own package and took this mod down with it, which is now fixed in a way
that will survive the next rename as well as this one. And Townstead support begins — the boundary
between the two mods only, with nothing player-facing yet.

### Fixed — MCA 7.7.1 moved its package, and villagers stopped talking

**On MCA 7.7.1-alpha.1, chat mode went silent and the rest of the mod went with it.** MCA renamed its
base package from `net.mca` to `net.conczin.mca` while keeping the Forgix merge, so the Forge root
moved from `forge.net.mca.*` to `forge.net.conczin.mca.*`. Every MCA reference here was a
compile-time import, so all seven mixins failed to apply and the MCA bridge threw as it registered —
which left it reporting itself unavailable, and that flag is the gate every chat message passes
through. Nothing crashed; villagers simply stopped answering.

The root cannot be guessed from the version number — `7.7.0-beta.2` is still `forge.net.mca` — so
guessing was never an option. **MCA is now resolved by name at runtime instead**, the same discipline
the Townstead layer below uses:

- The package root is probed once at startup, and a manifest of every MCA member this mod touches is
  resolved to method handles. Anything unresolved becomes a constant stub returning its type's
  default, so no call site needs a guard of its own.
- **Every public signature in `McaCompat` is unchanged**, so the rest of the mod did not move. Dialogue
  conditions and actions are registered through `MethodHandleProxies` over interfaces resolved from
  the probed root — deliberately not a plain `Proxy`, because MCA calls a default method on its own
  condition interface when a result combines conditions, and that has to stay inherited.
- All seven mixins now declare **both** package roots and take MCA-typed injector parameters loosely,
  so they apply whichever root is installed.
- **MCA has left the compile classpath entirely.** That is what turns "do not name an MCA type" from
  advice into something the build enforces.

Four guards now run on every build against MCA `7.6.20`, `7.7.0-beta.2` and `7.7.1-alpha.2`: the
binding probe, a static-link scan, a mixin-target probe (injections are declared optional, so a
renamed injection point would otherwise fail silently), and a pseudo-shadow probe — a `@Pseudo` mixin
may only shadow members declared on the target itself, and getting that wrong shipped as a startup
crash once already.

The declared MCA range is unchanged at `[7.6,8)`; it now actually holds across it.

### Added — the optional Townstead boundary

**There is nothing new to hear in game yet.** No villager says anything they did not say before,
because no dialogue condition, template variable or topic reads Townstead state until the next slice.
What this establishes is the part that has to be right before any of that is safe to write.

- **[Townstead](https://www.curseforge.com/minecraft/mc-mods/townstead) is now an optional
  dependency**, range `[0.7.5,0.8)`, gated on `0.7.6`. With Townstead absent nothing changes at all:
  no Townstead class is resolved, no log line is written, and every existing seeded dialogue check
  resolves exactly as it did before. That is the normal case for most installs and it is deliberately
  silent.
- **One jar, not two.** Townstead is itself compiled against MCA, so its own method descriptors name
  MCA types — and, as above, MCA has shipped under more than one root. The obvious answer is a
  Conversations jar per layout that everyone has to match up correctly. Instead every Townstead member
  is resolved by name and arity, and every call crosses through a handle whose arguments are all
  `Object`, so an MCA value passes through as a reference this mod never names. There is no artifact
  to match and nothing to install wrongly.
- **What bound is reported as capabilities, not as a yes or no** — fourteen of them, covering villager
  state, needs, schedule, calendar, buildings, roots, personalities, skills, village spirit, context
  tags, reactions, heart tracking, dialogue tracking and the reaction lock. A capability counts as
  bound only when every member it needs bound, so if a future Townstead moves one internal method,
  exactly the feature that needed it switches off and names the member it wanted. Nothing else is
  affected and nothing throws.
- **A `[townstead]` config section**, documented in `CONFIG.md`. Every option is present and all but
  `enabled` are inert in this alpha; they are declared now so the file does not churn again as each
  following slice lands.

### Notes for testing

- With Townstead installed, expect exactly one line at startup naming its version, the MCA root it was
  built against, and `14 capabilities bound`. A `PARTIAL` or `INCOMPATIBLE` line is the interesting
  one: it lists the members that did not resolve, and why.
- `/conversations compat townstead status` does not exist yet; it arrives with the next slice.
- Reactions, when they arrive, will need **Emotecraft**. Townstead can only play a reaction through a
  registered animation backend and ships exactly one, so without that mod a reaction is inert however
  well everything else binds. Conversations treats that as "no reaction" rather than as an error.

### Internal

- Townstead's need scales are not one scale: hunger runs 0–100 while thirst and fatigue run 0–20.
  The semantic bands (`starving`, `famished`, `hungry`, …) reuse Townstead's own state vocabulary and
  its own published thresholds rather than inventing either, and a probe pins all thirteen constants
  against the real jar, so a retune upstream fails a test instead of quietly changing what a line means.
- `./gradlew townsteadProbeTest -PtownsteadLegacyJar=<path>` resolves the whole Townstead manifest
  against a supplied jar in its own JVM. Since no class names a Townstead type, the compiler cannot
  report a renamed member; this is what does. Skipped when no jar is supplied.
- Two standing tripwires for Townstead, matching the MCA ones: no compiled class may reference a
  Townstead type, and nothing outside the guarded `compat/townstead` package may reference that
  package. Both scan the constant pool of every compiled class, and neither needs an exemption list.

## [1.2.1] - August 25th, 2026

A content pass over every shipped conversation, in both locales, plus the one binding defect that was
corrupting every value those conversations substitute. Apart from that defect nothing here changes a
system; it fixes lines that reached the screen wrong and exchanges that did not cohere once read end
to end.

### Fixed — every substituted value, in every voiced line

- **Villagers spoke the argument array instead of the value it held.** Any line that substitutes
  something — a quest title, a name, a season, a gift, a village — drew its first argument as
  `[Ljava.lang.Object;@7fd2575c`: *"Otectus, thank you. [Ljava.lang.Object;@7fd2575c has been weighing
  on me."* MCA's `getTranslatable(Player, String, Object...)` is varargs, so `Lookup#unreflect` returns
  a **varargs collector**, and `asType` to the binding's erased all-`Object` shape does not pass the
  trailing array through: `Object[]` is not assignable from `Object`, so `asType` silently builds a
  *one-element* collector that wraps our argument array inside another array. MCA received exactly one
  argument — the array — and printed its identity at `%2$s`. `McaBinding` now pins every resolved
  handle to `asFixedArity()` before erasing it, which is the whole fix here and a no-op for the other
  65 members.
- **The blast radius was every templated line the mod has ever shipped**, because `conversations_say`
  and `conversations_gossip` both deliver through this handle: 509 English lines name `%2$s` across the
  base pool and the 21 personality overlays, and each has a `pt_br` twin. It was never version- or
  layout-specific — every MCA build and both package roots resolve the same varargs method. The 163
  lines naming `%3$s` failed differently and more visibly: with only one argument present Minecraft
  aborts the substitution and draws the untouched template, `%3$s` and all. Lines with no substitutions
  were unaffected in appearance, having no slot to show the stray argument in.
- **Only the Forge build was ever wrong.** The Fabric source calls `getTranslatable` directly, where
  javac spreads the array into the varargs slot correctly; nothing there changes.
- **`TownsteadBinding` is pinned the same way**, at both its method and constructor sites. Townstead
  declares varargs members of its own (`getTranslatable`, `aliases`, `context`, `applyToBase`) and
  binds none of them today, so this changes nothing now and stops the first one that is bound from
  being silently corrupted instead.
- **A test now holds it.** `McaBindingErasureTest` binds a local varargs method through
  `McaBinding.erase` and asserts the tail arrives as the argument array itself. Dropping the
  `asFixedArity()` again binds cleanly, throws nothing and logs nothing — the probe tests would still
  pass, because the manifest still resolves — so without this test the next reader has only the
  comment to go on.

### Fixed — lines that rendered as their own source code

- **Four topic openers showed the player a raw format string.** A plain `say` hands MCA exactly one
  argument — the spouse-aware player name at `%1$s` — but `conversations.village.home`,
  `conversations.us.happy.grateful`, `conversations.us.firstmet.memory` and
  `conversations.family.memories.share` each named `%2$s`. Minecraft catches that at render and
  substitutes the untouched template, so *"What's it like living here?"* answered with a literal
  *"%2$s? It's home."* — and because all 21 personality overlays override `village.home`, every
  villager in the game was broken on it. The three that wanted a real value are now
  `conversations_say` with the variable they were written for; the family story, which wanted a
  relative's name and no template variable supplies one, names one of the villager's own instead.
- **Six pooled families wrote their template variable at `%1$s`.** The declared var was never read,
  so the resolved value was discarded and the player's own name landed in the noun slot: *"Why? In
  **Steve** you don't ask why."*, *"that **Steve** you brought me is still doing its work."*, *"In
  **Steve**? Whatever's ripe…"* The season, weather, holiday and last-gift hooks never once reached
  the screen. Moved to `%2$s` in both locales.
- **One result spoke twice.** `topic.checkin.good.respond#ask_more` carried both a
  `conversations_say` and a `say`; both push a finished line, so the client kept whichever landed
  last and the holiday line — variable and all — was resolved and thrown away.

### Fixed — branches that could not be reached

- **Eight topics paid hearts for being asked a second time.** Ten results either listed a condition
  twice (doubling its weight) or paired `+1000` with `-1000` on their own cooldown memory (cancelling
  it), which sank the repeat branch below the branching-disabled fallback. MCA picks the last result
  when everything scores zero or less, so re-asking dropped into the legacy path: the first-time line
  again, no session, and 2–4 hearts every time. Simulating all 28 topics at their cooldown now finds
  none that reward.
- **Five topics had no repeat branch at all.** `us.happy`, `us.future`, `family.checkin_child`,
  `family.ask_parent` and `season` are gated by a cooldown that nothing was written to catch. Each
  now has the "you already asked me" beat its twenty siblings have.

### Changed — content that read as the same line twice

- **The five deep topics shipped one refusal between them.** `life`, `dreams`, `hopes`, `regrets` and
  `secret` all answered a guarded villager with *"Some things stay mine for now."* over the identical
  four buttons, even though the replies behind those buttons were already topic-specific. Each is now
  written to the reply that follows it — a half-built thing, a hope you jinx by naming, a stone put
  down on purpose. The three young-villager screens (`life`, `dreams`, `hopes`) were cloned the same
  way and are likewise distinct.
- **69 second variants were rewordings of the first.** Reviving the dead base lines in 1.2.0 made both
  halves of every overlay pool visible for the first time, which exposed the pairs whose second line
  restated the first in different words — concentrated in `gloomy`, `greedy`, `peppy`, `sensitive` and
  `odd`. Rewritten as separate beats.
- **A crit read exactly like a success.** `day.lighten` shared its best-outcome line with its ordinary
  one, so the check system's top result was indistinguishable from a pass.
- **Villagers describing themselves as the wrong gender.** The `flirty` overlay called itself "a girl"
  five times and the player a "Handsome nuisance"; the base pack reported the player as "she" and
  spoke of "the man doing his job" in three places; the Portuguese carried "o homem" and "uma moça" in
  the same lines. Overlays apply to villagers and players of any gender.
- **House style is now consistent across both locales**: em dash throughout (82 bare hyphens
  replaced), ASCII ellipsis throughout (134 unicode ones replaced), and one missing comma.

### Changed — Brazilian Portuguese

`pt_br` is re-synchronised with every line above: 141 strings retranslated, the five new repeat pools
authored, and the gendered self-references fixed independently of the English. Key sets and
placeholder signatures remain identical across locales in all 23 namespaces.

### Added — five lints for the classes above

`ContentLintTest` now fails the build on: a line naming an argument its call site does not pass; a
declared template var no variant reads; a result that sets the speech slot twice; a condition listed
twice; and a condition both boosted and sunk. `LangKeys.linesOf` gives them one shared rule for
"every line MCA can actually draw for this key".

## [1.2.0] - August 19th, 2026

### Fixed — one line, two different sentences

- **A villager's reply no longer differs between the dialogue screen and the chat log.** MCA picks
  which `/N` variant of a pooled line to speak on the *client*, at random, once per `Component`
  instance — and it renders every interaction-screen line from three separate instances: the chat
  copy and the text-to-speech copy are each re-parsed out of the packet's JSON, while the panel keeps
  the original. Three parses, three independent draws, so the screen could read *"Straight to the
  terms."* while chat read *"Whatever's fair."* for the same click, and a voice pack could speak a
  third line again. The message now serves back the components it was built with, so all three read
  the same sentence. (It also stopped MCA's profession branch, which flips a coin per resolution,
  from putting the two surfaces in different *pools* rather than merely different variants.)
- **3,518 authored sentences that could never be shown are back in rotation.** MCA's pool builder
  indexes only the `/N` keys and always draws from them once any exist, so a plain base sentence left
  beside a `/1` is dead content — MCA's own lang has no such key anywhere, and ours had 3,518 of them.
  Every pooled family has been renumbered so its base line is simply its first variant. 1,678 of
  those families had exactly one live line where two were written, including 34 of the 38 pooled lines
  in *every* personality overlay: a crabby villager now has both of their answers instead of one. No
  sentence was edited, added or removed — the keys were renumbered around them.
- **The lint that was supposed to guarantee variety was counting a line nobody sees.** The pool floor
  added one for the plain base key, so a family with a floor of "three lines" was shipping two. It now
  counts only what MCA can draw, and a plain key beside a pool is a build failure rather than the
  house style. Coverage lints learned the same rule: a key exists if it is plain *or* pooled.
- **Two players standing together hear the same words.** A chat-mode reply is sent to the speaker and
  to every bystander in range as separate messages, and each client used to roll its own variant.
  The variant is now chosen once on the server and sent as a concrete key, read straight from the lang
  files inside the mod's own jar — so it works on a dedicated server, where `assets/` is never mounted,
  and there is no generated index that could drift. The index deliberately excludes the five pools that
  extend MCA's own (`dialogue.main` and friends), where we ship only half the lines, and never names a
  variant past the end of a villager's personality overlay, which would silently drop them to the
  generic voice.
- **The humanised reply delay no longer scales with the length of a lang key.** On a dedicated server
  the line cannot be resolved, so `getString()` returned the raw key and the "typing time" tracked its
  spelling. The delay now uses the chosen variant's real length, falling back to the corpus median
  when there is nothing to measure.

### Added — the ledger speaks (MCA: Reputation, optional)

The 1.1.0 bridge supplied normalized gossip candidates but nothing rendered them, and the standing
topic was designed but not authored. Both are real now; without MCA: Reputation installed, nothing
below exists and Conversations is unchanged.

- **External gossip is actually told.** The gossip logic merges two sources — the native village log
  and the incidents this villager knows about the listener's deeds — into one normalized shape, and
  the newest story wins deterministically, so the `conversations_gossip` condition and the say
  action can never disagree. External stories render through Conversations' own dialogue voices
  (`dialogue.mcareputation.gossip.*`, en_us and pt_br) with up to four arguments, and use the same
  once-per-teller `LongTermMemory` flag native gossip always has.
- **Duplicate quest gossip is suppressed.** With Reputation active, completing a quest no longer
  seeds the generic `QUEST` gossip event — Reputation's named quest incident is the canonical story,
  and one deed should not be told twice in two voices. Memories and state still apply either way.
- **The standing topic.** A Village-category question — *"What do people think of me around
  here?"* — reachable from the GUI and from chat. The answer branches on your actual standing
  (well-regarded, neutral, poorly regarded, or an unresolved matter this villager knows about) and
  speaks your tier; you can press for the deed people mention, and when something genuinely hangs
  over you, an amends path lets you apologise in public — recorded through
  `conversations_reputation_signal` as `mcareputation:public_apology`, once per decision, never
  resolving the original deed by itself. Taking the answer with grace or snapping at it matters;
  children and teens deflect; without Reputation the villager honestly shrugs. Catalogued, linted,
  chat-intent-covered, and localized in both languages.

### Added — every topic is a real conversation now

- **The last ten legacy starters are converted.** `us`, `family` and `feelings` were flat menus that
  paid up to +8 hearts for a single click and had no follow-up at all — a spouse could say *"I've
  been rehearsing how to say it for a week"* and the conversation simply ended. They are now
  branching trees, split into `happy`, `firstmet`, `future`, `worries`, `memories`, `checkin_child`,
  `ask_parent` and `feelings`, with an arc on `feelings`. The migration ledger in
  `ConversationGraphLintTest` is **empty**: no topic anywhere pays hearts for being asked.

### Fixed — things the trees promised and did not deliver

- **A secret is no longer told before you agree to hear it, and is actually told once you do.** The
  opener used to *be* the secret; agreeing to hear it replied *"here it is"* and then delivered
  nothing. The opener is now a pre-disclosure beat with no content in it, both answers that accept
  carry the payload, and **declining has its own ending** — you can offer to hear it another time or
  change the subject, and you are never asked to promise to keep a secret you were never told.
  Declining does not advance the arc or set the `secret.entrusted` milestone.
- **Asking a villager whether anyone else knows their secret is no longer treated as betrayal.**
  *"Shall I mention it to the others?"* read as asking permission and cost 3 hearts and 8 trust. The
  hostile button now says what it means — *"I've been thinking of letting it slip."* — and the
  question it was impersonating is a real, safe answer of its own.
- **Jokes and payoffs no longer name things that only happened in one version of the story.** *"Well,
  the cat clearly won."* answered a bad-day opener that mentioned a cat one time in three; the other
  two were a sticking door and a dropped egg. Same for the toddler weather branch, where playing
  along meant agreeing about sky sheep the child had not necessarily mentioned. Both are now written
  to what every variant shares, and `DATAPACK.md` carries the rule.
- **Children can no longer be asked to keep an adult's secret.** `regrets`, `secret`, `rumors` and
  `work_offer` declared themselves adult-only in the catalog and were gated only against toddlers
  and babies. New lint `catalogAgesMatchOpenerGating` walks inbound routes — so a topic gated by its
  category page is not asked for a redundant gate — and fails if a catalog age and the button that
  offers it ever disagree again.
- **Three buttons in `life` that read *"Thank you for telling me."* did three different things**, one
  of which paid a heart. New lint `answerLabelsAreUniqueWithinATopic` allows identical labels only
  where the consequence is identical, so reusing a bare exit line across topics stays legal — that is
  voice — while a disguised choice is not.
- **The villager no longer narrates your conversational stances back at you.** When chat mode had to
  ask which of two things you meant, it rendered them from the design vocabulary: *"Do you mean
  offering comfort, or hearing the rest?"* Those now read as fragments of what you would have said.

### Added — a promise you can actually break

- **Pledging to stand with someone and then not coming back is now a thing that happened.** Both
  durable commitments the system tracks — `fears.support` and `dreams.support` — could previously only
  ever be honoured; the arc lines rewarded turning up and there was no branch for the other case. Making
  the pledge now also stamps a dated memory, and when the villager next raises it and that stamp has
  lapsed, they say so. **No hearts are lost on a first lapse** — the cost is trust and tension — and
  `fears` gets a repair node where you can own it, offer to be there now, or decline to make excuses.
- **A crit now tells you something a success does not.** Pressing or comforting well enough to crit
  promised *"the rest of it, the true shape"* and then routed to a page reading *"So now you know"*,
  which contained nothing new. Both crits now reach an authored second layer of the fear — how long
  it has been carried, and what it costs — before the conversation continues. The tier system is
  visible in the text rather than only in the ledger.

### Fixed — tiers that contradicted themselves

- **Being told off no longer leads to a page thanking you for the trust.** *"I didn't hand you that
  so you could pat it on the head"* routed to a close node whose two substantive answers were
  *"Thank you for trusting me with that"* and *"That took something to say"*. Rebuffs now reach a
  rebuff-aware close — apologise, accept the boundary, or leave. New lint
  `rebuffTiersDoNotRouteToLandedCloseNodes` fails any rebuff that lands on a node granting trust or
  warmth.
- **Apologising for having pushed no longer hands back the button that caused the scar.** It routed
  to the guarded node, which offers *"Come on, you can tell me."* It now reaches a repair node with
  no boundary push on it at all, asserted by the path simulation.
- **Turning checks off is no longer invisible.** In the off-state `fears` question the checks-disabled
  fallback shared its lang key with the success tier, so both said the same sentence — and the key,
  by being spelled `.success`, also collected the relaxed two-line variant floor meant for check
  tiers. The fallbacks now have their own three-line pools, and
  `sayKeyPoolsMeetTheVariantFloor` derives the relaxed floor from the result's `conversations_check`
  condition rather than from how the key is spelled.
- **"I can't promise that, but I'm listening" is now remembered as itself.** Three of the four
  exclusive groups recorded a second member that no condition ever read, so the honest refusal read
  back exactly like never having had the conversation. Each group now branches on both members and on
  having taken neither, and the fourth — the one that was already right — had a latent 1-in-101
  chance of speaking the wrong line, which is fixed too. New lint `everyExclusiveMemberIsReadBack`.

### Added — ages, and the day after

- **Toddlers have their own voice in nine more topics.** `food`, `life`, `dreams`, `hopes`,
  `feelings`, `village` and `checkin` routed three-year-olds into replies written for a ten-year-old,
  so a toddler who said *"I'm little! I do puddles and snacks and naps"* could be answered with *"Go
  on, tell me properly"* and reply *"Right — nobody ever asks for the long version."* Each now has a
  real toddler node. `weather` and `season` had the opposite problem — their "young" nodes were
  reached by toddlers and nobody else and were already written that way — so those are renamed to
  match what they are.
- **Children can report the village news, in a child's words.** `news` declared `child` and `teen`
  and shipped no age content at all, so children delivered adult lines about deaths and divorces.
  There is now a child's telling of every event type, rendered through
  `conversations_gossip_say`'s `phrase_prefix` — a parameter with zero uses until now, and one the
  lint had no opinion about; `gossipTypeLinesExistForEveryPrefixInUse` now requires any prefix in use
  to cover every type it can be asked to tell. `noticed` went the other way and is adult-only:
  reading an adult's mood and naming it is an adult move.
- **The second day of an arc is a real conversation.** Eight arc-resume nodes were terminal — every
  answer went straight back to the category — so returning to a villager you had opened up with was
  thinner than meeting them for the first time. Each substantive answer now continues into a second
  tier and then into the topic's existing close, while brush-offs and exits still end where they did.

### Fixed — a topic nobody could reach, and three that had no wrong answer

- **The ordinary day was unreachable.** The catch-all branch for a villager in no particular mood
  doing no particular chore — much the commonest state in the game — was authored with
  `baseChance: 0` and nothing but negative sinks, so it could never score. MCA's zero-weight rule then
  handed the click to the *last* result, which is the branching-disabled legacy line. Most villagers,
  most of the time, were getting the 1.0.0 experience with branching switched on. New lint
  `everyResultCanActuallyBeChosen` fails any result MCA could never pick.
- **`work_offer`, `rumors` and `noticed` had no wrong button**: every answer had exactly one authored
  outcome for every villager in every state. Each now varies — validating a grieving villager lands
  differently on a crabby one than a sensitive one, challenging a rumour lands differently on someone
  who trades in them, and asking what the job pays is a different conversation with a greedy villager.
- **Their branching-off state is the old experience again, not a stub.** All three answered with one
  unconditional line, and `work_offer` never opened the quest screen even when a quest was waiting —
  contradicting the documented promise that all three toggles off is exactly the 0.6.0 experience.
- **The depth floor is measured on every normal adult branch**, not just the deepest one
  (`topicsMeetTheirDepthFloorOnEveryNormalAdultPath`). That is what let the eight arc paths above ship
  at one decision while their topics claimed to be Deep. Age branches, cooldowns, below-gate deflects
  and "there is no news" branches are excluded — those are meant to be short.
- **The path simulator covers every topic**, not two of twenty-seven
  (`TopicPathSimulationTest`, renamed from `PilotPathSimulationTest`). It walks each catalogued topic
  from its opener back to the category through the real progress store, checking that asking never
  pays, that every state resolves to exactly one result rather than a lottery, that the walk
  terminates, and that the total stays inside the topic's budget. It also refuses to pass vacuously:
  a topic whose opener does not reach a branching node is reported rather than skipped.

### Changed — the deep topics stop sounding like each other

- **`life`, `dreams`, `hopes`, `regrets` and `secret` no longer share their words.** Three entire
  sub-trees were byte-identical across all five, so the refusal to tell you a secret and the
  reluctance to discuss your hopes for the harvest were the same sentence — *"I could. I'm choosing
  not to. There's a difference."* Every guarded, again and close pool is now written to its own
  subject: `secret` refuses to be pried at, `hopes` is superstitious about jinxing it, `dreams` will
  not be shown a house with no roof on it, `regrets` will not lift a stone it put down on purpose.
  New lint `deepTopicsDoNotShareLines` — exits stay shared on purpose, because a reused parting line
  is voice, and the exemption keys off the answer being an exit rather than a word count.
- **The "nobody has ever done that for me" beat is rationed to six sites.** It fired at 25, one for
  essentially every kind act in the game, which collectively established that every villager had been
  ignored by everyone forever until the player arrived. The other nineteen now acknowledge kindness
  four other ways — practical (*"Tuesday, and bring the good axe"*), deflecting (*"Don't say it in
  front of the others"*), surprised-then-brisk (*"Huh. Right — where were we"*), and reciprocal
  (*"And you? You get to answer that too"*). `rewardBeatIsNotOverused` matches the beat rather than
  the word, so a line like *"Nobody's said 'settled' yet"* — a fact about the village — is not caught.
- **Two node shapes that did not exist before.** Every one of 140-odd nodes was
  `[warm, curious, hostile, leave]`, so after two topics the buttons were predictable by position.
  `life`, `work`, `village` and `people` now offer a fifth answer — a joke — and the five deep closes
  offer to trade rather than only to thank, which is also the reciprocal disclosure the trees never
  allowed even though `deflect.secret` explicitly invites it. `regrets` gains a two-answer beat in the
  middle of its tree, where the only moves are to stay with it or to give the room; at the heaviest
  moment in the topic a menu was the wrong shape.
- **`dreams` forks.** Encouraging someone and being honest with them now lead to two different
  closes rather than the same one.
- **Variant pools that were one line and its editor's pass** are rewritten to take different angles
  rather than different wordings — `regrets.again` had the same "stones" metaphor twice,
  `work.respond.challenge.polite` said "it's fine, not love" three ways, and the `greedy` and `odd`
  overlays each had a near-duplicate pair. `variantPoolsAreNotParaphrases` logs anything above 0.65
  similarity for a human to judge and fails above 0.80, where it is not a judgement call any more.
- **`labelsDoNotReferenceSingleVariantDetail`** locks in the earlier fix and carries a curated map of
  which props belong to which variant, so the next pool with differing detail is caught rather than
  discovered in play.

### Added — the systems that were built and never used

Six small engine changes, each of which existed to make content possible that had never been written.

- **`enableTopics` does something.** It had no effect whatsoever: the flag was read only through a
  feature key no shipped dialogue named. All 150 branching results across the 27 openers now sink on
  it, so turning it off falls every topic back to its legacy one-line result — what `CONFIG.md` has
  claimed since 0.6.0. Asserted by a simulation over every catalogued topic.
- **`enableQuests` switches the quest conditions off.** `questScore` never consulted it, so quest
  branches kept matching for players who had turned the integration off.
- **`conversations_disabled: "seasons"` and `"holidays"` can fire.** Both fell through
  `isFeatureEnabled`'s default and scored as permanently enabled, so season- and festival-aware
  content had no way to degrade.
- **`PROUD` is read by something.** The state a villager is left in by the player finishing a quest
  for it was written, given its own config window, and consulted by nothing — not even the check
  resolver, which knew the other four. It is worth +4, between gratitude and infatuation.
- **`conversations_session` is readable.** 114 results had been writing a `branch` into the session
  since 1.1.0 and its only reader was its own setter, so content duplicated the branch into node
  names instead. The five deep topics' "we were just here" nodes — identical but for one lang key
  each — are now **one** node that asks the session which topic is open.
- **`conversations_budget` exposes the daily ledger.** `positiveToday`, `negativeToday` and
  `repeatsToday` were tracked per villager and player and readable by nothing, so the cap clamped
  kindness to zero in silence. At the cap the villager now turns the offer down warmly.

### Added — content for the seams that had none

- **Villagers say something different at midnight.** `time_min`/`time_max` had zero uses and the
  `time_of_day` template variable zero references, so nobody in the mod spoke differently at dawn
  than at noon. Being about at a strange hour is now its own check-in branch, and asking what is
  keeping them up continues into the rough-day follow-up.
- **The disposition vector is finally audible.** `tension` had 105 writes and no reads, `familiarity`
  95 and none, and no gate anywhere used a `min` bound — so there was not one "you have earned this"
  threshold in the mod. Three now exist: a cooler reply while the air is still unsettled (the missing
  half of the apology mechanic), a warmer one from someone who has known you a long time, and an
  extra beat at high trust. All carry the `dispositions`-disabled sink the documentation described
  and no content had ever used.
- **Checks reach five more topics.** `conversations_check` lived entirely in `fears`, so eleven of
  fourteen stance families' tuned personality bias was computed by nothing at runtime. `regrets`,
  `work`, `village`, `people` and `day` each gain a checked stance. The `day` one converts a
  hand-rolled two-list personality gate into a real humour check — which is what finally makes the
  headline claim about a joke landing for a playful villager and falling flat on a gloomy one true
  rather than decorative.
- **Personality profiles cover what the content uses.** `curiosity` is required by 13 topics and was
  biased by 4 of 17 profiles; it is now on 15. `candor` goes from 3 to 11, and a resting `respect`
  baseline from 3 to 13 against content that writes the axis 91 times.
- **Replies read mood.** All 54 mood conditions were on openers; not one reply node read mood, which
  is the moment it matters most. Eight now do — including `passive` and `fine`, which nothing in the
  mod had ever branched on, so "they are just having an ordinary day" was unwritten.
- **Four MCA-native conditions that had zero uses.** A mayor now answers differently about the
  village than a peasant, an outlaw differently about the neighbours, a villager notices you are
  bleeding, and a village with a smith says so.
- **The world reaches beyond two answers.** All 36 world-condition uses sat in one file, so a farmer
  at harvest and a fisherman in a storm said identical things. `work`, `village`, `food`, `checkin`,
  `weather` and `season` are now world-aware, and the `clear` and `none` values — implemented,
  localized and never once authored — finally have lines.
- **The gift and quest layers reach ordinary conversation.** Gratitude names the gift, a smitten
  villager will talk about anything you like, and a villager you finished a quest for is almost too
  embarrassed to ask for another.
- **Quest gossip is tellable.** `GossipEventType.QUEST` was seeded, localized in both languages, and
  reachable only through `rumors`, so a village whose one untold event was a quest said "quiet week".

### Added — new content

- **The personalities speak past the first sentence.** Overlays covered 27 of 1,442
  `dialogue.conversations.*` keys and every one was a topic *opener*, so a villager said one line in
  their own voice and handed the next six exchanges to a single narrator. All 21 namespaces now also
  voice the first **reply** in six registers — accepting sympathy on a bad day, accepting an offer of
  help, being seen as a person rather than a pair of hands, being promised support, being given room
  to hope, and being asked again days later. Two lints hold it: every namespace must cover the set,
  and no two personalities may ship the same sentence for the same key.
- **You can ask about someone in particular.** `people` and `rumors` covered the neighbours in the
  abstract; there was no way to ask about a *person*, despite gossip having always templated real
  villager names. The new `neighbour` topic tells the same events as a considered opinion of somebody
  the villager has known for years — with its own voice, through `conversations_gossip_say`'s
  `phrase_prefix`. You can ask what they are really like, defend them, tell the villager it is not
  theirs to tell, or push for more and be turned down for it.
- **"I don't know what to say."** Every deep node forced warm, curious, cruel or leave, so honest
  inarticulacy — the most natural response to a confession — was unrepresentable in 593 labels.
  `life`, `regrets`, `fears` and `dreams` now let you say nothing useful and stay anyway, and are
  warmer for it than the composed answer would have been.
- **Blunt honesty is a stance.** `candor` was in the vocabulary, carried personality bias, and no
  topic required it. `noticed`, `people` and `work` now do: *"You're not fine and we both know it."*
- **Deferral and reciprocal disclosure**, the two other moves the trees never allowed: you can ask a
  villager to tell you when they are ready, and you can trade a story instead of only receiving one —
  which `deflect.secret` had been explicitly inviting (*"Secrets are traded, not given"*) with no way
  to accept.

### Known unbuilt

- **`flirtation` and `attraction` remain scaffolded and unwritten**, along with the three orientation
  traits. Both are in the stance and axis vocabularies, both carry interiority bias, and no content
  requires either. This is a deliberate scope decision rather than an oversight: the romance vertical
  needs a design pass of its own, and half-writing it would be worse than leaving it clearly empty.

### Fixed — documentation that had drifted from the code

- `README.md`, `CURSEFORGE.md` and the catalog's own comment all still said two pilot topics were
  converted; it is twenty-seven. The translated-string count is re-measured (4,724 per locale across
  23 namespaces), and the overlay claim no longer implies the personality voices reach the branching
  bodies — they cover the openers and deflections only.
- `DATAPACK.md`'s variant-floor bullet described a rule the lint does not enforce; it now matches
  `sayKeyPoolsMeetTheVariantFloor` exactly. Its `conversations_gossip` type list was missing `quest`.
- `CONFIG.md` claimed `enableTopics` deflects topic branches (it has no effect at all) and that
  `enableQuests` makes quest conditions score 0 (`questScore` never consults it). Both rows now say
  what the code does; both flags are wired up later in this release.

## [1.1.0] - August 17th, 2026

### Added — MCA: Reputation integration (optional)

**Villagers now take your public standing into account, and can tell each other what you have done —
when [MCA: Reputation](https://github.com/otectus/MCAReputation) is installed. Without it, nothing
about Conversations changes at all.**

That last clause is the important one and it is asserted by tests, not merely intended: with the mod
absent the standing term is exactly `0`, so every seeded check resolves to the tier it always did.

- **Public standing colours trust and respect checks.** `CheckInputs` gains a `publicStandingFit` term,
  read from the player's current tier and hard-clamped to ±8 on both sides of the bridge. The resolver's
  tier margin is 15, so standing can tip a borderline outcome and can never carry a check on its own.
  Warmth, attraction, tension, and familiarity receive nothing — those are private interpersonal state
  between one villager and one player, and what the village at large thinks has no business there.
  Reputation never writes a disposition axis and never grants hearts.
- **Two dialogue conditions**, `conversations_reputation` (score, tier range, title) and
  `conversations_reputation_incident` (type, status, tags, age, and whether *this speaker* actually
  knows about it). Both are registered **unconditionally**, because dialogue JSON naming an
  unregistered key is an error — a pack written for the full suite has to load on an MCA-only install,
  where they score `0` and your authored fallback branch fires.
- **One dialogue action**, `conversations_reputation_signal`. It names an *incident definition*, never a
  raw score delta: how much a public apology is worth is decided by the datapack, and the dedupe key —
  villager, player, decision id — makes a second click a no-op. Small talk, navigation, and asking the
  opener cannot reach it. Repeated clicking cannot farm standing.
- **The external gossip seam.** Reputation supplies incidents this villager knows as normalized
  candidates carrying a phrase key and up to four arguments; the "already told" flag stays exactly
  where it has always lived, in MCA's `LongTermMemory` under
  `mcaconversations.gossip.<eventUuid>.<playerUuid>`. Built-in gossip is untouched. (Rendering the
  candidates and merging the two sources landed in 1.2.0.)
- **Five template variables** for `conversations_say`: `reputation_tier`, `reputation_score`,
  `reputation_village`, `reputation_recent_deed`, `reputation_title`. Each has a neutral localized
  fallback in both `en_us` and `pt_br`, so a line using one never breaks and never reads as an error.

### Changed

- `gradle.properties` no longer hardcodes an absolute Linux JDK path, which made the build fail on any
  other machine. Set `JAVA_HOME` to a JDK 17 instead.

### Compatibility

- **MCA: Reputation is entirely optional**, gated by the same `ReputationBridge` discipline as
  `QuestsBridge`: no `mcareputation` import outside `compat/reputation`, the implementation reached by
  name after a `ModList` check, and every failure contained to one ERROR. A test walks the source tree
  and fails the build if either rule is broken.
- Existing dispositions, gossip data, progress, `LongTermMemory` flags, and quest memories are
  untouched. `mcaconversations_gossip.dat` loads unchanged.
- 450 automated tests pass, including all 432 that existed before this work, and both locales keep
  full parity.

### Earlier in 1.1.0



**Branching conversations, phase one.** Asking a villager a question no longer pays you for the
click. They answer; you choose what to say back; your reply is what moves hearts. Two topics are
converted in this release — **the day** and **fears** — chosen deliberately as the shallowest and
the deepest, to prove the grammar before the remaining twenty-six follow.

> ### Live verification has NOT been done for this release
>
> This release ships on unit tests, lint and a successful reobfuscated build. The production
> checklist — a real Forge instance with MCA, fresh and upgraded worlds, a dedicated server, two
> concurrent players, all three hub entry modes, relog and restart persistence, MCA: Quests and
> Serene Seasons present and absent, every config off-state, and deliberate farming and
> duplicate-packet attempts — **has not been run**. ForgeGradle's `runClient` is not a substitute,
> because MCA's own mixins misbehave in that runtime. Treat 1.1.0 as untested in play.

### Topics converted so far

| Topic | Depth | Branches |
|---|---|---|
| **The day** | quick | rough / good / ordinary, plus age-appropriate trees and a repair route |
| **Fears** | deep | checked stances, a three-stage arc, a revelation, a boundary scar and its repair |
| **Check-in** | quick | rough / good, from MCA's own greeting menu |
| **Food** | quick | a dietary-trait branch that is never the butt of a rewarded joke, plus ordinary taste talk |
| **Weather** | quick | a storm is concern; a fine morning is small talk. They are not the same conversation |
| **Season** | quick | the turning year, and the four festival days with a once-a-day invitation |
| **Work** | standard | the forty profession lines now *open* a conversation instead of ending one |
| **Work offer** | service | terms and motivation first; the quest screen opens only once you have said yes |
| **Village** | standard | resident pride, honest criticism, and having nowhere to call home |
| **The people** | standard | four personality-flavoured openings; pushing for gossip after discomfort costs |
| **Rumours** | standard | who told you, is it reliable, and who you will tell |
| **News** | standard | the event *type* picks the branch: a death and a wedding are not one conversation |
| **Noticed** | standard | grieving, annoyed at you, elated, or steady — four different answers |
| **Life story** | deep | a chapter they chose to reveal, and a later day that asks how it ended |
| **Dreams** | deep | promise to help, or say honestly that you can't — the two are exclusive |
| **Hopes** | deep | smaller than a dream; naming the first step is what makes it real |
| **Regrets** | deep | absolution and honest company are both valid, and mutually exclusive |
| **Secrets** | deep | a one-shot confidence, a promise you make or refuse, and a callback that proves it held |

The lint's migration ledger is now empty: no starter pays out on the click any more.

### The economy moved

- **Opener rewards are gone from the converted topics.** Asking "how's your day?" was worth +2 or
  +3 on the click; it is now worth nothing. What the day is worth is decided by what you say next,
  and the ceiling for a whole mundane conversation is +2.
- **Losses are real and cannot be refunded.** Brushing off someone's bad day costs a heart; doubling
  down when they object costs two more. Apologising afterwards settles the *tension* — the invisible
  relationship vector — and grants no hearts at all. You cannot pay your way out of having been
  dismissive.
- **Every conversation heart change is guarded.** In order: duplicate-transaction refusal → replay
  policy (full, then half, then nothing for the same decision the same day; milestone outcomes fire
  once ever) → per-conversation budget by depth class → per-villager per-player daily budget → MCA's
  own `rewardHearts`. Positive and negative budgets are separate, so antagonising a villager never
  creates room to earn more back.
- **No universally correct button.** A joke on a bad day lands for a playful or upbeat villager,
  falls flat on a gloomy, sensitive or anxious one, and is politely received by everyone else — no
  dice involved, just who they are. Same for unsolicited advice while they're working.

### Conversations that remember

- **A three-stage arc for fears**, advancing at most one stage per conversation and continuing on
  later days: they name it, you work out what would help, and later you ask how it went.
- **A one-shot revelation.** Getting someone to open all the way about what frightens them fires
  once, ever, and a later conversation says something different because of it.
- **A boundary that can be crossed.** Pressing after a refusal — not the first attempt, the one
  *after* being told no — sets a permanent scar. The topic opens warily from then on, the warm route
  closes, and an honest apology reopens a guarded one without erasing what happened.
- **A mutually exclusive promise.** Pledging to stand with them, or honestly saying you can't, are
  both remembered, are read back differently later, and the first one taken decides it for good.

### Chat mode reaches all of it

- 57 new context-scoped intents with 171 tested utterances, covering every substantive answer in
  both trees.
- **Numbered quick-replies:** a villager who has put a decision to you lists the choices, and `2`
  picks the second one. It is the same `selectAnswer` call the GUI button makes.
- **Live-decision filtering:** while a decision is open, matching scores the choices on the table
  plus the ways out. A weak global topic match can no longer masquerade as your answer; interrupting
  requires an explicit subject change that clears an absolute floor and beats the best contextual
  reading by a margin.

### New for datapacks

`conversations_session`, `conversations_affection_apply`, `conversations_progress_apply` and the
`conversations_progress` condition; a conversation catalog under `conversation_catalog/`; a
per-personality interiority registry under `interiority/`; and `stance` / `arc` fields on
`conversations_check`. Full reference in `DATAPACK.md`, including three MCA engine rules that were
never written down before and that decide how a result must be authored.

### Fixed / completed

- **`Dispositions.baseline` returned zero for every personality.** It now reads real resting values
  from the interiority registry, so a crabby villager genuinely starts colder than a friendly one.
- **Dialogue checks used a personality fit of zero and an arc stage of zero.** Both are real now: a
  check can name a stance family, and the villager's personality moves the outcome by less than one
  tier margin; a check can name an arc, so the seeded roll changes when the relationship does.
- **MCA's GUI submission path validates nothing** — no distance, open-screen, constraint or replay
  check, byte-identical in 7.6.20 and 7.7.0-beta.2. A narrow soft-failing mixin now rejects, *for
  this mod's questions only*, an answer that was never offered, a duplicate submission in the same
  tick, and any attempt to drive a villager that MCA says is mid-conversation with someone else.
- **The progress ledger is migrated field-by-field, never discarded.** Unlike the disposition store,
  a world opened once with a newer build and rolled back keeps its arcs, milestones and promises.

### Known gaps

- Ten answers across three areas still pay out on the click: `feelings`, and every spouse (`us`) and
  `family` starter — that is ten of the twenty-one topics the 0.6.0 hub actually shipped. The debt is
  tracked as a migration ledger inside `ConversationGraphLintTest`, which fails if a topic is
  converted without removing its row, or if a new rewarded starter appears without being listed.
- Interiority profiles carry resting baselines and stance bias only. Wants, boundaries and secret
  pools arrive with the topics that read them — storing state nothing reads is how save files rot.
- Converted results no longer populate MCA's analysis tooltip. That tooltip explains *lottery
  chances*, and a deterministic authored branch has none; fabricating one would be both misleading
  and a mechanics leak. The villager's words are the feedback.

## [1.0.0] - 2026-08-13

**MCA Reborn 7.7 support**, on top of everything 0.9.0 shipped. 0.9.0 does not start on MCA 7.7 at
all; this release fixes that and extends the personality system to 7.7's roster.

### MCA versions

Built and pinned against **MCA `7.7.0-beta.2+1.20.1`**, and verified to still start and run on
**7.6.20**. Every MCA signature this mod consumes is byte-identical across those builds; the one
real drift (`Personality` enum → registry-backed class) is handled without reflection.

**MCA 7.7.0-beta.1 is broken on its own** and this release does not change that: beta.1 ships a
truncated `forge-mca.refmap.json` (19 mixin classes vs beta.2's 31), so MCA's own `MixinLivingEntity`
cannot resolve `isImmobile()Z` in a production runtime and startup dies. Reproduced with MCA as the
only mod installed. Use beta.2 or newer.

### Fixed

- **0.9.0 could not start on MCA 7.7: `JsonSyntaxException: Unknown personality 'witty'`.** MCA 7.7
  renamed four personalities and turned a fifth into a trait, and its native `personality` dialogue
  condition parses values with `orElseThrow` inside `Dialogues.apply`, which has no error
  containment — so 11 conditions in the shipped datapack aborted the whole reload and the world
  would not load. All 49 uses of the native condition are replaced with a new parse-safe
  **`conversations_personality`**, which never throws and matches through the canonical roster, so
  one authored id works on both MCA versions.
- **Forge refused to load on MCA 7.7 without Architectury.** `mods.toml` declared Architectury
  **mandatory** while this mod has zero references to it. MCA 7.7 dropped the dependency, so anyone
  who removed it was blocked by *us*. The declaration is gone; MCA asks for whatever MCA needs.
- **`getPersonality` used `Personality.name()`**, which exists only on the 7.6 enum. It now reads
  `Personality.toString()` — the one accessor the 7.6 enum (`"ODD"`) and the 7.7 registry class
  (`"mca:odd"`) share — and normalises both to `odd`.

### Added

- **The four personalities new in MCA 7.7 — `playful`, `extroverted`, `anxious`, `peaceful` — now
  have written voices**, at 0.9.0's full 80-key shape (conversation lines *and* the 25 chat-mode
  lines). Upstream ships no overlay for any of them, so without this they would speak only the
  generic pool. Each is written to stay distinct from its nearest neighbour (playful vs peppy,
  extroverted vs upbeat, anxious vs introverted, peaceful vs relaxed).
- **`conversations_personality`** dialogue condition (string or array), parse-safe and alias-aware.
- **Client-only locale hook** (`MCAClientMixin`) for future locales: MCA gates per-personality
  dialogue to `en_us`/`ru_ru`, and this widens **only** the language check, only for locales that
  ship complete overlays, re-testing and preserving MCA's voice-pack and online-TTS restrictions.
  Declared in the mixin config's `client` section so a dedicated server never loads a client class.

### Added — Brazilian Portuguese (`pt_br`), complete

**2,453 strings**, covering every shipped key: the 41 UI/fallback/analysis strings, all 724 base
dialogue lines, and all 21 personality overlays — including the age voices (baby babble, toddler,
child, teen) and the full chat-mode vocabulary, so a Portuguese player gets natural-language chat
in Portuguese, not just menus.

Enforced by `LocaleParityTest`: identical key sets to `en_us`, identical placeholder signatures per
key, contiguous `/N` variant runs, no bare `%s`, and every locale declared complete in
`OverlayLocales` must actually ship every overlay. A missing or mistyped key fails the build rather
than rendering a raw translation key mid-conversation.

The `dialogue.chatmode.topic.*` labels are written as noun phrases that read correctly after a
preposition ("Pergunta sobre **o meu trabalho**"), because they are substituted into other lines
rather than shown on their own.

**MCA gates per-personality dialogue to `en_us`/`ru_ru`**, so the overlays would never have been
read. `MCAClientMixin` widens **only** the language check, and only for locales that ship complete
overlays, re-testing and preserving MCA's voice-pack and online-TTS restrictions verbatim. It is
declared in the mixin config's `client` section, so a dedicated server never loads a client class —
verified in the production run.

### Changed — personality migration

| MCA 7.6 | MCA 7.7 | Conversations |
|---|---|---|
| `witty` | `upbeat` | rewritten voice; `witty.dialogue.*` kept as a 7.6 alias |
| `shy` | `introverted` | rewritten voice; `shy.dialogue.*` kept as a 7.6 alias |
| `lazy` | `relaxed` | rewritten voice; `lazy.dialogue.*` kept as a 7.6 alias |
| `grumpy` | `crabby` | rewritten voice; `grumpy.dialogue.*` kept as a 7.6 alias |
| `athletic` | *(now the `mca:athletic` trait)* | kept as a **7.6-only** overlay, not offered as a 7.7 personality |

The four renamed voices were **rewritten, not copied**: Upbeat is genuinely positive rather than
Witty's dry deflection; Introverted is reserved and articulate rather than Shy's uniform stammer;
Relaxed is unhurried-but-competent rather than Lazy's incapability; Crabby is irritable with range —
weary, blunt, and noticeably softer with someone it likes — rather than Grumpy's flat hostility.
Legacy alias namespaces carry the same text under the old prefix, so a world does not change voice
when the server upgrades.

### Changed — hub entry

`replaceChatWithConversations` (boolean) is replaced by **`hubEntryMode`**:

| Mode | MCA's Chat answer | Conversations button |
|---|---|---|
| `ADDITIVE` *(new default)* | unchanged | visible |
| `REPLACE` *(the 0.2.0–0.9.x behaviour)* | opens the Conversations hub | hidden (no duplicate entry) |
| `HIDDEN` | unchanged | hidden |

Named `hubEntryMode` rather than `chatMode` to stay clearly distinct from 0.9.0's **chat mode**
(`enableChatMode`, talking to villagers in normal chat) — the two are unrelated and independent.

Additive mode needs **no mixin**: the button is a datapack answer merged into MCA's `main` question
through the merge MCA already performs for same-named questions. A narrow `Question.getValidAnswers`
injection hides that answer in the other two modes, since MCA filters answers by constraints only.

**MCA's own AI chat is untouched in every mode**, as it always was: it is driven by
`MixinServerPlayNetworkHandler.handleChat` and never routes through the dialogue system.

*Migration:* existing configs land on `ADDITIVE`, a superset of both old settings. Set
`hubEntryMode = "REPLACE"` to restore the old routing exactly, or `"HIDDEN"` for MCA-only menus.

### Repository note

0.9.0 shipped from a state that never reached git: `origin/feature/chat-mode` held the 0.8.0
chat-mode source, while the released 0.9.0 jar contained a further delta (10 code files and 37
resource files). That delta was recovered by decompiling the jar and diffing it against a build of
the branch, and is now in source — verified by rebuilding and decompiling again, which reproduces
0.9.0's classes exactly and packages byte-identical `assets/` and `data/`.

### Tests

319 tests, all passing (0.9.0's source baseline had 297). New: `PersonalitiesTest` (roster, alias
resolution, parse-safety), `HubEntryModeTest` (behaviour matrix + injected `main.json` shape). The
overlay lint now enforces the personality-prefix rule and cross-namespace collision-freedom, and
draws its roster from the shared `Personalities` table so content and code cannot disagree.

### Verified on a production Forge 1.20.1 dedicated server (not `runClient`)

| Build | MCA | Architectury | Result |
|---|---|---|---|
| 0.9.0 | 7.7.0-beta.2 | yes | **crash** — `Unknown personality 'witty'`, never starts |
| 1.0.0 | 7.7.0-beta.2 | no | **starts** |
| 1.0.0 | 7.6.20 | yes | **starts** |

Confirmed on 1.0.0: dialogue conditions/actions register, chat mode reports its configuration at
startup, the datapack reload completes with no warnings, and `MCAClientMixin` is never loaded
server-side.

### Known limitations

- Client-side behaviour (the rendered button, per-personality line selection) is verified by lint
  and by MCA's own resolution rules, not by an automated in-game client run — MCA does not load
  under a ForgeGradle dev runtime.
- MCA 7.7 is itself in beta; the pin will move as upstream stabilises.

## [0.8.0] - 2026-07-15

**Chat mode** — a second frontend to the whole dialogue engine, **on by default**: talk to villagers
by typing in the vanilla chat box (`Agnes, how's your day?`) and they answer in chat, in their own
voice, with the identical heart gates, cooldowns, dispositions, checks, and gossip as the GUI. No
AI/LLM — deterministic, datapack-driven matching (`chat_intents/`, see DATAPACK.md).

### Added
- **Free-text matching engine**: keyword/IDF + phrase scoring with typo tolerance, synonyms,
  negation awareness, and per-answer constraint gating; ~50 shipped intents over greeting,
  chit-chat, profession, village, events, personal, relationship, and stance follow-up content.
- **Natural targeting**: name address (`Agnes, …`) > conversation stickiness (multi-turn follow-ups
  without re-addressing) > look-at > nearest; ambient questions may draw multiple staggered
  responders (`chatModeMaxResponders`).
- **Conversation depth**: open sub-questions (fears/dreams/feelings/us/family) keep context, so
  "You could face it — I'd stand with you." lands as the stance it is.
- **Social layer**: greeting/farewell/"stop talking"/"never mind" controls, graduated in-character
  confusion with topic hints, insult rebukes (ANNOYED + tension, never censors), personality-voiced
  deflections with grumpy/peppy/friendly overlays.
- **Proximity greetings** (`chatModeGreetOnApproach` + `chatModeGreetChance`, default on / 0.35):
  villagers *may* greet you on radius entry with an actual hello (`chatmode.hail` pools; a cold
  brush-off if they dislike you) — a personality-weighted, per-day deterministic coin flip, once per
  villager per player per day, on a budget separate from the GUI's ask-how-you've-been cooldown.
- **Villager attention** (`chatModeTypingAttention` + `chatModeAttentionTicks`, default on / 30 s):
  open the chat box and nearby villagers stop and turn to you (a one-byte client→server ping — the
  mod's first and only client code/packet); a conversation partner stays put facing you until the
  timer lapses after the last exchange. Villagers in danger are never pinned; "bye"/"stop talking"
  release them immediately.
- **Bare-name calls**: `Nataliya?` (typo-tolerant) gets a "Yes?" acknowledgment — the villager turns
  and waits. "Hey <Name>!" greeting-prefixed vocatives address that villager.
- **Heart feedback** (`chatModeShowHeartChanges`, default on): subtle `(+2 ♥)` suffix, shown once
  per exchange, speaker-only.
- **Local chat** (`chatModeLocalChat`, default on, EXPERIMENTAL): opted-in players' chat is
  radius-local unsigned text (still logged to the server console); set false to restore global
  signed chat.
- `/conversations chat on|off|status` (everyone) and op tools `chat debug-ask` / `chat debug <msg>`
  (live scoring introspection).
- Config `[chat]` section (radii, thresholds, delays, mute, format, …; see CONFIG.md); per-player
  opt-in capability; `chat_intents` datapack format incl. third-party synonym packs.

### Fixed
- MCA's "Last interaction analysis" panel showed raw keys (e.g. `analysis.time_min`) for conditions
  MCA ships no label for — added labels for `time_min`/`time_max` ("Time of Day"), `is_pregnant`,
  `rank`, and all 12 `conversations_*` custom conditions.
- Quests integration compiles against MCA: Quests 0.9.x (`QuestDefinition.title` API change).
- In-world test findings: "Hey <Name>!" vocatives and bare typo'd names now resolve; "what are you
  doing / up to", "what's up", "what do you do (for a living)", and "how is everyone doing" now
  match their topics; the topic-hint sentence no longer leaks a raw `greet` key; multi-line answers
  no longer repeat the heart suffix per line; "stop talking" mutes only that villager (not the whole
  village); unmatched chatter near a sticky villager stays silent instead of drawing confused lines
  unless the message actually engages them (question form / second person).

## [0.7.1] - 2026-07-11

A small correctness fix: villagers now address the player by the name they chose in the MCA
character editor instead of their Minecraft username.

### Fixed
- **Villagers use the player's MCA name, not their username.** MCA resolves the spoken player name
  (`%1$s`) from the player's family-tree node, falling back to the account username when that node
  name is blank — which it was, because the chosen name is stored separately (the `villagerName`
  entity-data tag the MCA editor writes). On login we now copy that chosen name into the family-tree
  node (`McaCompat.syncPlayerFamilyName`, called from a new `PlayerLoggedInEvent` handler), so
  `getTranslatable` resolves it correctly for **every** villager line — this mod's dialogue *and*
  MCA's own. No-op for players who never set a name (their username still shows); the write persists
  via MCA's own `FamilyTreeNode.setName` and is overworld-global, so it holds across dimensions and
  relogs. Fixes player names in `conversations_say`, gossip lines, and quest-voice lines alike.

## [0.7.0] - 2026-07-11

The first **RPG-layer** release (1.0.0 track): villagers now carry an internal, per-player
**disposition vector** — Trust, Respect, Warmth, Attraction, Tension, Familiarity — and the deepest
stances resolve through **dialogue checks** with crit/success/partial/rebuff outcomes, piloted on the
fears topic. Hearts remain MCA's only visible relationship economy: the vector never shows as a
number and never grants hearts — it decides which replies open and how they land. Everything
degrades cleanly: all RPG toggles off is exactly the 0.6.0 experience.

### Added
- **Disposition vector.** Six bounded axes per (villager, player), persisted in versioned world data
  (`data/mcaconversations_dispositions.dat`), server-authoritative, pruned on villager death (and
  optionally by age). Axes decay toward a personality baseline with per-axis half-lives — Tension
  fades in ~2 days, Trust lingers ~7; Familiarity never decays. No per-tick processing: decay is
  computed lazily on read. Pre-0.7.0 worlds migrate implicitly (first read = baseline).
- **Farming guards on every vector write.** Per-axis per-day movement cap
  (`dispositionDailyAxisCap`), and repeating the same stance the same day yields full → half →
  quarter → nothing — for losses too, so Tension can't be rage-farmed. Authored deltas are capped at
  ±10 at parse time.
- **Dialogue checks with success tiers.** New `conversations_check` condition: four results per
  stance (crit/success/partial/rebuff) selected deterministically from the disposition axis, hearts
  (capped ±25 — checks refine MCA's economy, never fight it), MCA mood, conversation states, and a
  **seeded roll** (villager + player + check id + half-day time bucket, SplitMix64) — re-opening the
  screen can never re-roll a rebuff into a crit; coming back later legitimately can.
- **New dialogue vocabulary.** Conditions `conversations_disposition` (gate on a decayed axis range)
  and `conversations_check`; action `conversations_disposition_apply` (guarded vector deltas). All
  SafeParse-contained: malformed JSON degrades to never-match/no-op, never a crash.
- **Fears pilot content.** The fears follow-up now offers four stances: *comfort* (warmth check),
  *"You could face it. I'd stand with you."* (trust-gated challenge check), *"Tell me the rest of
  it."* (higher-trust press check), and the existing *share*. Below-gate stances get an in-character,
  **cost-free** guard reply (no rebuff-farming below threshold); rebuffs misfire in character, raise
  Tension, and always exit gracefully. 24 new base lines + 2 stance labels.
- **`[rpg]` config section** — `enableDispositions`, `enableChecks`, `enableCheckTiers`,
  gain/decay multipliers, daily axis cap, stale-days pruning, `debugRpg` logging. Each documented
  with its off-state fallback in CONFIG.md.
- **Age/romance structural gating.** The Attraction axis is layered shut for non-eligible targets
  (children/teens/married-to-someone-else): the read path, the write path, the check assembler, and
  the condition adapter each gate on a **fail-closed** eligibility read (any MCA API failure means
  not eligible).

### Validation
- New unit suites: disposition math (clamp/half-life/convergence), NBT round-trip + versioning
  (missing/future version → empty store, malformed entries skipped), farming guards, seed
  determinism/spread, resolver tier bands and disabled-state formulas, parser rejection paths.
- New content lints: parser-validated disposition/check args; every check id defines **all four
  tiers** with consistent axis/difficulty plus a checks-disabled fallback; tier results never
  dead-end; and `checkedAnswerStatesResolveToExactlyOneResult` — a full state-space simulation
  proving **exactly one result of a checked answer has positive weight in every reachable state**
  (MCA's result selection is weighted-random, verified from `Dialogues.selectAnswer` bytecode, so
  this is the invariant that makes checks deterministic).

### Notes
- MCA's dialogue-response packets are handled on the server main thread (verified from the Forge
  `NetworkHandlerImpl` bytecode: `enqueueWork`) — consequence application is single-threaded.
- Verified from the 7.6.20 jar: `EntityRelationship.isMarriedTo(UUID)` = partner match + married
  state, and MCA's mood names are exactly the seven the lint pins.

### In-world verification checklist (production instance — MCA does not load in the dev runtime)
1. Boot: log shows `conversations_disposition/conversations_check` and
   `conversations_disposition_apply` registered; world creation succeeds.
2. Fears page (25+ hearts, adult villager): all four stances + back render without clipping.
3. Below-gate: with a fresh villager, *challenge*/*press* give the guard reply, cost nothing,
   and stay on the fears page.
4. Re-open scumming: force a rebuff (`debugRpg` shows the tier), close and re-open the dialogue
   within the same half-day — identical tier every time; after a sleep/next half-day it may differ.
5. Farming: repeat *comfort* through the cooldown window across a day — `debugRpg` shows applied
   deltas diminishing full → half → quarter → 0 and the daily cap truncating.
6. Two players build **independent** vectors with the same villager (`debugRpg` read logs).
7. Relog + server restart: vector values persist (`data/mcaconversations_dispositions.dat`).
8. Pre-0.7.0 world: first conversation works, reads baselines, no errors.
9. Kill the villager: its disposition records are dropped from the saved data.
10. Toggles: `enableChecks=false` → stances give the single fallback line; `enableCheckTiers=false`
    → only success/rebuff appear in the debug log; `enableDispositions=false` → guard stances never
    block and checks still resolve (hearts-only); all off → 0.6.0 behavior; `/forge tps` unchanged.

## [0.6.0] - 2026-07-07

The **seasons & deeper-gossip** release: villagers now speak to the time of year and festival days, notice
neighbours moving in and out of the village, and report every kind of news in their own personality's voice.
Two new personal/village topics round it out. Everything is additive — existing saves and datapacks are
unaffected, and every new system degrades cleanly when its feature is off or MCA state is unavailable.

### Added
- **Seasons & holidays.** New `conversations_season` (`{"is": "spring"|"summer"|"autumn"|"winter"}`) and
  `conversations_holiday` (`{"is": "spring_bloom"|"midsummer"|"harvest_festival"|"midwinter"|"none"}`)
  dialogue conditions, plus `season` and `holiday` template variables. Seasons come from **Serene Seasons**
  when it's installed and fall back to a calendar season derived from the world day otherwise; holidays are
  always calendar-based. Tunable under `[world]` (`enableSeasonLines`, `enableHolidayLines`,
  `seasonYearLengthDays`, default 96 to match Serene Seasons).
- **A "How's the season treating you?" topic** under Chit-Chat that remarks on the current festival if one
  is running, otherwise the season.
- **Arrival & departure gossip.** Villagers now notice neighbours **moving into** and **leaving** the
  village — two new `GossipEventType`s (`arrival`, `departure`) detected by diffing the village's full,
  load-independent residency set against a persisted snapshot. A death is never mistaken for a departure,
  a newborn never for an arrival, and a village's first sighting only seeds the set (no false flood).
  Toggles: `[gossip]` `detectArrival` / `detectDeparture`.
- **Gossip in every personality's voice.** All 13 personality overlays now flavour the six village-gossip
  lines (marriage, divorce, death, birth, arrival, departure) — the gloomy villager, the greedy one and the
  peppy one break the same news very differently — each with a variant. Base gossip pools raised to three
  variants apiece.
- **Two new topics.** A personal **"What are you hoping for?"** (opens at 25+ hearts and feeds the existing
  regrets/secrets confidence chain) and a village **"Any rumors going around?"** that surfaces the gossip
  pool from the Village menu.

### Notes
- Serene Seasons is a **soft, reflection-only** dependency: it is not on the compile classpath and is reached
  purely by reflection after a `ModList` check, so an MCA-only install loads and falls back to calendar
  seasons with zero Serene Seasons classes touched.
- Content/unit lints extended in lockstep: `ContentLintTest` pins the season/holiday conditions and their
  value vocabularies; `OverlayLintTest` now requires all 13 overlays to cover the six gossip keys. New tests
  cover the holiday calendar, the season-from-day math, the Serene Seasons bridge seam, the arrival/departure
  residency diff, and the gossip-type round-trip.
- As with prior releases, MCA + Quests don't load under the dev `runClient`, so the MCA-touching behaviour
  (season/weather reads, residency diffing, the new topics in the live UI) is verified by the build/lint/unit
  suite; in-world confirmation is done in a production instance.

## [0.5.0] - 2026-07-07

The **anti-repetition** release: every personality now sounds like itself across the topics you hit most,
and two new event-driven systems give villagers something fresh to react to. Existing saves and datapacks
are unaffected — all of it is additive and degrades cleanly when a feature is off or MCA state is unavailable.

### Added
- **Personality voices, everywhere that matters.** All 13 personality overlays now cover the **core-20
  highest-traffic topics** (greeting, check-in, day, work, village, neighbours, food, the personal openers,
  the deflects, gossip, and "are you happy with us"), each with **2–3 `/N` variants**. Previously overlays
  flavoured only 15 topics with a single line apiece, so most villagers said the identical base line and
  repeated it verbatim on a re-ask. Now a grumpy farmer and a peppy one answer the same question in
  genuinely different voices, and asking twice rarely returns the same words.
- **Conversation states (moods).** A gift, a completed quest, a punch, or a death/birth/marriage in the
  village now leaves a villager in a short-lived mood — `grateful`, `smitten`, `proud`, `annoyed`,
  `grieving`, or `elated` — written as an expiring `mcaconversations.state.<name>` memory. Dialogue gates
  on it with a plain MCA `memory` condition (no new datapack vocabulary); durations are tunable under the
  new `[states]` config group. Generalises the old single `grateful` state. Requires `enableStates`.
- **Weather-aware lines.** A new `conversations_weather` dialogue condition (`{"is": "clear"|"rain"|"storm"}`)
  and a `weather` template variable let villagers speak to the current sky. Gated by the new `[world]`
  config group (`enableWeatherLines`) and the `world` feature flag; storm outranks rain outranks clear.
- **Two built-in topics** surface the new systems in normal play: a **weather** starter under Chit-Chat
  (villagers remark on the current sky) and a **"How have you been, in yourself?"** starter under Events
  that reacts to a villager's current mood — condolences while `grieving`, shared joy while `elated`.

### Fixed
- **CONFIG.md** now documents the `features.enableQuests` toggle shipped in 0.4.0 (previously undocumented),
  alongside the new `[states]` / `[world]` groups.

### Notes
- Content lints extended in lockstep: `OverlayLintTest` now requires all 13 overlays to cover the core-20
  key set (with variant integrity), and `ContentLintTest` pins the `conversations_weather` condition, the
  `world` feature, and the weather value vocabulary. New unit tests cover the state enum/rules and the
  weather bucketing/query.
- Long-tail per-personality topic coverage, seasonal/holiday lines, and deeper gossip are planned for
  follow-up releases.

## [0.4.0] - 2026-07-07

### Added
- **Optional MCA: Quests integration** (only active when the `mcaquests` mod is installed; Conversations
  still loads and works fully standalone). All Quests-touching code sits behind a new
  `compat.QuestsBridge` classloading gate — the exact sibling of the MCA gate — so an MCA-only install
  never loads a `mcaquests` class. Config toggle: `features.enableQuests` (and the
  `conversations_enabled: "quests"` dialogue feature flag).
  - **Conversational awareness.** Four new dialogue conditions — `conversations_quest_available`,
    `conversations_quest_active`, `conversations_quest_ready`, `conversations_quest_completed` (value
    `{ "scope": "this"|"any", "min": N }`) — let villagers react to your quest state. They score 0 when
    Quests is absent.
  - **Drive quests from conversation.** New `conversations_quest_open` action (`{ "mode": "menu" }` or
    `{ "mode": "accept", "quest": "ns:path" }`) plus an "Anything you need doing?" answer on the
    Profession page that opens the villager's Quests menu when they have an offer (and says so gracefully
    when they don't). The Quests mod's own button stays the primary quest UI.
  - **Quests ripple through the village.** Completing a quest writes a permanent
    `mcaconversations.quest.done.*` memory on the giver and seeds a new `QUEST` gossip event other villagers
    tell; failing one writes `mcaconversations.quest.failed.*`.
  - **Personality-voiced quest lines.** A resolver registered with Quests renders quest offer/accept/
    in-progress/ready/complete/failed lines in the villager's Conversations voice (base pool
    `dialogue.conversations.quest.*`; per-personality overlays can be added later — falls back to base, and to
    Quests' own static text when Conversations is off).
  - **Conversations-based quest content.** Registers a `mcaconversations:talk_about` objective (completes when the
    player has the matching Conversations conversation) and a `mcaconversations:unlock_topic` reward (writes a Real
    Talk unlock memory) into the Quests add-on API.
- New content lints pin the four quest condition keys, the `conversations_quest_open` action, the `quests`
  feature, and the `conversations_quest_*` object args; new unit tests cover `QuestsBridge`, the quest parsers,
  the quest memory ids, and the `QUEST` gossip round-trip.

### Notes
- MCA: Quests-side additions ship in that repo (generic add-on seams: `api.QuestDialogueHooks` /
  `QuestDialogueResolver`, `api.ExternalSignalObjective`, `QuestManager.notifyExternalObjective` /
  `eligibleOffers(player, villager)`). Conversations's optional dependency degrades gracefully against a Quests
  build that lacks them.
- Not yet verified in a production instance (MCA + Quests don't load under dev `runClient`); see the
  in-world checklist below.

## [0.3.0] - 2026-07-06

### Changed
- **The hub is now a category menu.** Opening Conversations shows six category buttons — Chit-Chat
  (day, food), Profession (work), Village (village, people), Events (news), Personal (life,
  dreams, fears, feelings, regrets, secret), Relationships (us, family) — instead of the flat
  15-starter list. Each category is its own dialogue question (`conversations.cat.<id>`); starters
  moved into them **verbatim** (conditions, heart deltas, cooldown memory ids, follow-up routing
  all byte-identical — in-flight cooldowns in existing worlds are honored), with only their
  return hop retargeted to the category page. Every page has a "Something else." back answer;
  the hub keeps "Never mind." to exit.
- **Empty categories are hidden**: the Relationships button carries `constraints: "family"`
  (MCA's `family` includes the spouse), so strangers never see it. The other categories are
  never empty — their gating is result-level deflection, exactly as before.
- Third-party answers merged into question `conversations` still work: they surface on the hub after
  the category buttons (uncategorized fallback). Packs can target `conversations.cat.<id>` to join a
  category. See DATAPACK.md's new "The category hub" section.

### Added
- Category lang keys: hub button labels (`dialogue.conversations.<id>`), page headers
  (`dialogue.conversations.cat.<id>`), and per-page back labels; starter button labels moved to
  `dialogue.conversations.cat.<id>.<starter>` with their old text.
- Three content lints: hub answers must stay side-effect-free navigation hops, every
  `conversations.*` question must be reachable from the hub, and answer label keys may not collide
  with question header keys (the pre-0.3.0 hub relied on exactly that double duty).

## [0.2.1] - 2026-07-06

### Fixed
- **Raw translation key shown as the hub header when entering via Chat**
  (`#Gmale.#EPEPPY.#TTEEN.dialogue.chat`): MCA's `next` action builds the header prompt from the
  raw next string, so the Chat→Conversations redirect displays key `dialogue.chat` — which no lang file
  provided (MCA never shows it; vanilla `chat` is an auto question). Added a `dialogue.chat`
  entry-prompt pool (5 variants) plus a personality-flavored entry line in all 13 overlays, and
  lint coverage so the key set can't regress.

## [0.2.0] - 2026-07-06

### Changed
- **MCA's "Chat" button now opens the Conversations hub** (the separate "Conversations..." button is
  gone). Implemented as a soft-fail mixin on MCA's single dialogue routing point
  (`Dialogues.getQuestion`): only the exact `chat` hop is redirected; `chat.topic`/`chat.fail`,
  root/first-meeting, hire, rumors, and story flows are untouched (verified: MCA's `main.json` is
  the only referrer of `next: "chat"`). Config `replaceChatWithConversations` (default true); when off,
  Chat behaves vanilla and the hub is unreachable. MCA's old casual chat line pool is dropped.
- Work topic moved to a dedicated auto question (`conversations.work`) with per-profession responses.

### Added
- **Per-profession work talk for the whole runecraft modpack** (scanned 419 jars): hand-written
  lines for all 13 vanilla trades + nitwit + jobless, MCA's 6 registered professions
  (guard/archer/adventurer/mercenary/cultist/outlaw), all 8 More Villagers professions, Ars
  Nouveau's shady wizard, Chef's Delight chef+cook, Ice and Fire scribe, Vampirism's three, and
  Werewolves' expert — 37 professions × 2 variants. Unknown/future professions get a
  self-personalizing generic line via the new `profession_name` template variable (localized
  client-side).
- **New topics**: food (with trait-flavored replies — vegetarian, lactose intolerance, coeliac,
  diabetes, and a sirben easter egg), neighbors/people (personality-bucketed opinions), and
  secret (tier 3, unlocked by having confided — the payoff for the `confided` flag).
- **Age-appropriate answers**: child and teen villagers answer day/dreams/fears in their own
  voice (and never trigger adult follow-ups or unlock flags).
- **Personality overlays for all 13 personalities** (was 2): athletic, confident, friendly,
  witty, shy, sensitive, greedy, odd, lazy, grumpy, peppy join gloomy and flirty — 14
  high-traffic lines each.
- **Anti-repetition depth**: every say line now has a pool of ≥3 variants (≥2 for
  profession/trait/age precision lines); deflect and hub-prompt pools deepened.
- Lint gates: pinned profession roster + ResourceLocation wellformedness, trait vocabulary,
  dead-lang-key detection, variant-pool floor, overlay coverage floor, mixin-config guard.

### Removed
- `dialogue.main.conversations` button and our `chat.success/20-25` pool extensions (dead after the
  Chat replacement).

## [0.1.0] - 2026-07-06

### Fixed
- **World-creation crash** (`No enum constant forge.net.mca.entity.ai.Chore.CHOPPING`): the day
  topic used invalid `current_chore` values (`chopping`/`harvesting`/`fishing`); MCA's `Chore` enum
  is `NONE, PROSPECT, HARVEST, CHOP, HUNT, FISH` and MCA parses these at datapack load with no
  error containment, so the bad values aborted the resource reload while creating a new world.
  Corrected to `chop`/`harvest`/`fish`.
- Hardened all `conversations_*` condition/action parsers: malformed JSON (in this mod or any datapack
  using our keys) now logs an ERROR and degrades to a no-op instead of crashing the reload the
  same way.
- Content lint now validates condition *values* (chore/mood/personality/age_group/rank/constraints
  vocabularies pinned from the MCA 7.6.26 jar), not just condition keys — the gap that let the
  crash ship.

### Added
- Conversations conversation hub merged into MCA's villager Talk menu (`main` question), with 8 topics
  across three trust tiers plus gossip, spouse, and family branches (10 dialogue JSON files).
- Per-player conversation memory built on MCA's LongTermMemory: first-time / asked-recently /
  revisit-later responses per topic, permanent topic flags, `opened_up`/`confided` unlock flags.
- Custom dialogue conditions registered with MCA: `conversations_enabled`, `conversations_disabled`,
  `conversations_gossip`.
- Custom dialogue actions registered with MCA: `conversations_record` (multi-memory writes),
  `conversations_say` (templated lines: villager/spouse/village names, last gift item, time of day),
  `conversations_gossip_say`.
- Village gossip subsystem: marriage/divorce/birth detection by periodic village scan
  (relationship-snapshot diffing), death detection by event; village-scoped, name-cached,
  per-listener once-only delivery; persisted in `mcaconversations_gossip.dat`.
- Gift gratitude: a server-side mixin on MCA's `BreedableRelationship.acceptGift` records accepted
  gifts to a player capability and a per-player `grateful` villager memory (1 day by default).
- `checkin` greeting answer merged into MCA's `greet` question (memory-aware, once per half day).
- ~40 new `/N` line variants appended to MCA's most-heard dialogue pools (`main`, `greet.success`,
  `greet.fail`, `chat.success`, `story.success`, `shake_hand.success`).
- Personality-flavored overrides for gloomy and flirty villagers.
- `/conversations gossip list|clear` admin command (permission level 2).
- Config toggles per feature plus gossip/gift tunables (see CONFIG.md).
- Content lint test suite: dialogue JSON vocabulary, memory-id namespacing, lang-key coverage,
  variant-sequence integrity.

### In-world verification checklist (production-style instance)
1. Boot log shows `Registered dialogue conditions conversations_enabled/...` and no `Dialogue ... not
   properly formatted` warnings.
2. Villager Talk menu shows "Conversations..." and MCA's own buttons still work.
3. Fears topic: deflects below 25 hearts; `.first` line at 25+; immediate re-ask gives `.again`;
   after `/time add 48000` and re-ask gives `.revisit`.
4. "Us"/"Family" buttons hidden for strangers, visible for spouse/family.
5. Give an accepted gift → within a day, spouse "Are you happy?" references the item by name.
6. Marry two villagers (`/mca` admin) → within ~30s a third villager's "Anything happen around
   here lately?" names the couple, exactly once per player, surviving relog.
7. Kill a villager → death gossip names them after the entity is gone.
8. Toggle each `[features]` config off → related lines degrade to fallbacks, no errors.
9. `/forge tps` stays clean near a large village with scanning enabled.
