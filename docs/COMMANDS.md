# Commands

All server and client commands live under `/conversations`. Player opt-in/snooze commands work without op permissions (`0`), operator inspection and debugging commands require permission level `2` (except genetic detail which requires `3`), and client diagnostic commands run locally on your client.

---

## Player commands (permission level 0)

| Command | Loader Availability | What it does |
|---|---|---|
| `/conversations activity begin [invitation]` | Both | Start a nearby accepted invitation, optionally by UUID. |
| `/conversations activity play chess` or `/conversations activity play dice` | Both | Invite a nearby eligible villager to play. |
| `/conversations activity choose <session> <step> <choice>` | Both | Play the current button's move. The session UUID and step must still match. |
| `/conversations activity cancel <session> <step>` | Both | Stop the displayed activity without a completion reward. |
| `/conversations chat on` | Forge `1.20.1`, NeoForge `1.21.1` | Enables Chat Mode for you personally (also reminds you if the server disabled `enableChatMode`) |
| `/conversations chat off` | Forge `1.20.1`, NeoForge `1.21.1` | Disables Chat Mode for you personally without affecting other players |
| `/conversations chat status` | Forge `1.20.1`, NeoForge `1.21.1` | Reports whether Chat Mode is enabled on the server and for you |
| `/conversations attention snooze` | Forge `1.20.1` (`1.8.3+`), NeoForge `1.21.1` (`1.8.3+`) | Snoozes the current attention bubble on the villager you are looking at (within `12` blocks) |
| `/conversations attention snooze <category>` | Forge `1.20.1` (`1.8.3+`), NeoForge `1.21.1` (`1.8.3+`) | Snoozes only a specific attention category (`warning`, `follow_up`, `romance`, `friendship`, `family`, `gratitude`, `concern`, `food`, `drink`, `rest`, `temperature`, `quest`, `work`, `news`, `general`) on the villager you are looking at |
| `/conversations attention clear-snooze` | Forge `1.20.1` (`1.8.3+`), NeoForge `1.21.1` (`1.8.3+`) | Clears all active snoozes and hidden signals you set on the villager you are looking at |
| `/conversations compat namespace` | Forge `1.20.1` (`1.8.0+`), NeoForge `1.21.1` (`1.8.0+`) | Prints the bound MCA Reborn package root, Townstead bridge version/root, and Heartstead (`pueblovivo`) / expansion bridge status |
| `/conversations compat townstead status` | Forge `1.20.1` (`1.8.0+`), NeoForge `1.21.1` (`1.8.0+`) | Prints a read-only summary of Townstead status, adapter (`api-v1` vs `legacy`) and installation kind (`absent` / `legacy` / `modern` / `broken`), capabilities bound, Persona/story/costume ownership probes, world Switchboard state, Chronicle availability, cache stats, event subscriptions (live and failed), capabilities withdrawn at runtime, generic routes refused by reason, and event feed counters. It never prints Persona, story or player identities |
| `/conversations compat heartstead status` | Forge `1.20.1` (`2.0.3+`), NeoForge `1.21.1` (`2.0.3+`) | Prints a read-only summary of Heartstead (`pueblovivo`) status, capabilities bound, dialogue/bubble/animation ownership, Townstead coordination authority, cache stats, and deduplication counters |
| `/conversations compat romantic status` | Forge `1.20.1` (`2.0.3+`), NeoForge `1.21.1` (`2.0.3+`) | Prints a read-only summary of **MCA: Romantic Expansion** binding status, API version, capability count, and reconciliation counters |
| `/conversations compat socialexpansion status` | Forge `1.20.1` (`2.0.3+`), NeoForge `1.21.1` (`2.0.3+`) | Prints a read-only summary of **MCA Social Expansion** binding status, capability count, and exchange/purge counters |
| `/conversations compat vampirism status` | Forge `1.20.1` (`2.0.3+`), NeoForge `1.21.1` (`2.0.3+`) | Prints a read-only summary of **Vampirism** reflective binding status and native NPC dialogue state |
| `/conversations compat werewolves status` | Forge `1.20.1` (`2.0.3+`), NeoForge `1.21.1` (`2.0.3+`) | Prints a read-only summary of **Werewolves** reflective binding status and native NPC dialogue state |
| `/conversations mobcompat status` | Forge `1.20.1` (`2.0.1+`), NeoForge `1.21.1` (`2.0.1+`) | Reports **MCA: Mob Compatibility** load/binding state, all `[mobcompat]` config flags (including `2.0.4+` family toggles and excluded actor count), and event observer status |
| `/conversations journal` | Forge `1.20.1` (`2.0.0+`), NeoForge `1.21.1` (`2.0.0+`) | Opens the restrained Social Journal showing disclosed villager notes, open invitations, correspondence, six-audience standing, and return summaries (respects `[social20] enableSocialJournal` on server and `[journal] socialJournalEnabled` on client) |
| `/conversations journal open <0..4>` | Forge `1.20.1` (`2.0.0+`), NeoForge `1.21.1` (`2.0.0+`) | Opens the Social Journal directly to a specific tab index (`0` People, `1` Invitations, `2` Letters, `3` Standing, `4` Summary) |
| `/conversations journal inspect` | Forge `1.20.1` (`2.0.4+`), NeoForge `1.21.1` (`2.0.4+`) | Prints your Social Journal diagnostics: Known Villagers, friends, family, open invitations, unread letters, current revision, recovery version, pending unloaded refs, delivered state-change notices, last contact trace, and *(2.1.2+)* total page counts across notes/invitations/letters plus measured serialized wire bytes (`<= 24,576`) |
| `/conversations journal introduction` | Forge `1.20.1` (`2.0.3+`), NeoForge `1.21.1` (`2.0.3+`) | Ask a friend within `5` blocks for an introduction to an unacquainted village resident, or run the same command while looking at the named villager within `5` blocks to redeem it once |
| `/conversations journal apologize` | Forge `1.20.1` (`2.0.3+`), NeoForge `1.21.1` (`2.0.3+`) | Offer a direct apology (`ConflictService.offerApology`) to the nearby villager you harmed within `5` blocks |
| `/conversations journal traditions` | Forge `1.20.1` (`2.0.3+`), NeoForge `1.21.1` (`2.0.3+`) | Lists today's and upcoming seasonal observances and civic traditions for your nearest villager's settlement |

---

## Client commands (physical client only)

All `/conversations client ...` commands execute locally on your client, require no server operator privileges (`permission level 0`), never forward packets to a multiplayer server, and work even when no conversation is open.

| Command | Loader Availability | What it does |
|---|---|---|
| `/conversations client settings` | Forge `1.20.1` (`2.0.3+`), NeoForge `1.21.1` (`2.0.3+`) | Opens the full `ConversationsClientSettingsScreen` on the next client tick (accessible even when `MCA_ORIGINAL` style is active) |
| `/conversations client menu` | Forge `1.20.1` (`2.0.3+`), NeoForge `1.21.1` (`2.0.3+`) | Reports your configured and effective **Dialogue menu** host (**MCA: Conversations** vs. **Townstead RPG**) |
| `/conversations client menu <conversations\|townstead>` | Forge `1.20.1` (`2.0.3+`), NeoForge `1.21.1` (`2.0.3+`) | Switches your client **Dialogue menu** host (`overrideTownsteadDialogueGui`) between **MCA: Conversations** and **Townstead RPG** and reports both configured preference and effective availability |
| `/conversations client diagnose` | Forge `1.20.1` (`1.8.0+`), NeoForge `1.21.1` (`1.8.0+`) | Prints and logs a full local diagnostic report: MCA root & speech binding, fired client mixins, active card style & screen, Townstead/Heartstead/TTS/voice-pack detection, *(2.1.2+)* Talk ownership host state, scoped route grant status, `RpgDialogueScreen` binding and child-screen restore state, gesture amplitude & loaded clips, attention bubble & spoken-line state, and the recent utterance ledger (text hidden unless `-Dmcaconversations.diag.text=true`) |
| `/conversations client trace on\|off\|dump` | Forge `1.20.1` (`2.1.2+`), NeoForge `1.21.1` (`2.1.2+`) | Enables, disables, or dumps the opt-in bounded zero-PII client dialogue state trace (Talk ownership, route grants, `RpgDialogueScreen` binding, child-screen restore, Kingdoms handoffs); can also be enabled at launch via `-Dmcaconversations.diag.trace=true` |
| `/conversations client speech-trace on` | Forge `1.20.1` (`1.8.0+`), NeoForge `1.21.1` (`1.8.0+`) | Logs one `INFO` line per speech/TTS handoff into `latest.log` |
| `/conversations client speech-trace off` | Forge `1.20.1` (`1.8.0+`), NeoForge `1.21.1` (`1.8.0+`) | Stops speech-handoff logging |

> [!NOTE]
> In non-production Gradle dev environments (`FMLLoader.isProduction() == false`), a development-only `/mcaconversations-preview` command is also registered to test response-card layouts. It never registers in shipped release jars.

---

## Operator commands (permission level 2+)

Unless a `[villager]` entity selector is supplied, villager-targeted commands operate on the MCA villager you are **looking at** (for `expressions`/`attention`) or the **nearest** MCA villager within `12` blocks.

### Chat, gossip, and performance

| Command | Permission | Availability | What it does |
|---|---|---|---|
| `/conversations chat debug <message>` | Level `2` | Forge `1.20.1`, NeoForge `1.21.1` | Scores `<message>` against every loaded `chat_intents` rule and prints the ranking, winning binding, and why close alternatives lost |
| `/conversations chat debug-ask <question> <answer>` | Level `2` | Forge `1.20.1`, NeoForge `1.21.1` | Drives the target villager directly through `(question, answer)` and displays the reply in chat — useful for testing specific dialogue routes without playing up to them |
| `/conversations gossip list` | Level `2` | Forge `1.20.1`, NeoForge `1.21.1` | Lists all recorded gossip events by village ID, type, subjects, and age in ticks |
| `/conversations gossip clear` | Level `2` | Forge `1.20.1`, NeoForge `1.21.1` | Clears the stored gossip event log |
| `/conversations perf status` | Level `2` | Forge `1.20.1` (`1.8.0+`), NeoForge `1.21.1` (`1.8.0+`) | Shows microsecond timings (`p50` / `p95` / `max` / `total`) per server tick section over the rolling window, live session/hold/reply counts, examined sweep counts, and overworld chunk/ticket histograms |
| `/conversations perf reset` | Level `2` | Forge `1.20.1` (`1.8.0+`), NeoForge `1.21.1` (`1.8.0+`) | Resets the performance counters |

### Living histories and context inspection

*(Available on Forge `1.20.1` and NeoForge `1.21.1`.)*

| Command | Permission | What it does |
|---|---|---|
| `/conversations profile inspect` | Level `2` | Prints the nearest villager's deterministic profile seed, schema version, interests, values, comfort, aversion, styles, origin motif, and any former profession or formative event |
| `/conversations profile tokens` | Level `2` | Lists every loaded identity token grouped by family and cap |
| `/conversations history inspect` | Level `2` | Prints the nearest villager's active/resolved episodes, caused opinions, observed social roles, village culture tokens + stances, dynamic hub offers, and pair threads, promises, claims, and contact-day history with you |
| `/conversations history forget confirm` | Level `2` | Drops the nearest villager's identity profile and Living Histories store only (leaves MCA hearts, memories, arcs, and dispositions intact); the next talk regenerates their profile from the same seed |
| `/conversations scene plan` | Level `2` | Inspects the scene plan currently frozen for your active conversation (route, slots, episode/thread IDs, context fingerprint, nonce, and score breakdown) |
| `/conversations scene candidates <topic>` | Level `2` | Runs a **read-only dry run** of scene selection for `<topic>` with the nearest villager without storing a plan, printing candidate scores and drop reasons |
| `/conversations context snapshot` | Level `2` | Prints every context field and current token value for the nearest villager (`~` marks volatile fields) |
| `/conversations context capabilities` | Level `2` | Reports MCA binding status (root and any missing members) and live status of every registered context provider |

### Social bands, Townstead, gestures, and signals

*(Available on Forge `1.20.1` and NeoForge `1.21.1`.)*

| Command | Permission | What it does |
|---|---|---|
| `/conversations social inspect` | Level `2` | Prints raw social facts (`hearts`, `contactDays`, `familiarity`, `trustMargin`, rupture/legacy flags), family roles, derived band/contact/attitude, greeting/farewell pools, and server band thresholds |
| `/conversations social audit` | Level `2` | Lists third-party datapack scenes that do not declare a `social` assumptions block, grouped by pack |
| `/conversations compat townstead topics` | Level `2` | Explains why each *Life here* Townstead topic is offered or withheld for the nearest villager right now. For a villager Townstead owns (a Persona, a story actor, or one not yet known) `topics`, `snapshot` and `explain` print only that generic topics are withheld |
| `/conversations compat townstead probe` | Level `2` | Prints Townstead capability-by-capability binding status (`bound` / `MISSING` / `client` / `n/a`), unresolved members, reaction backend count, and failed reads |
| `/conversations compat townstead snapshot` | Level `2` | Prints Townstead needs, schedule, life stage, origin, profession/skills, custom personality, building, village spirit, calendar, and active context tags for the nearest villager |
| `/conversations compat townstead snapshot genes` | **Level `3`** | Includes Townstead's underlying heritage fractions, carried variants, expressed alleles, and fertility simulation flag |
| `/conversations compat townstead explain <question> <answer>` | Level `2` | Evaluates Townstead conditions, `conversations_check` + `townstead_fit`, and `conversations_townstead_react` gates on a specific `(question, answer)` without mutating state |
| `/conversations compat heartstead probe` | Level `2` | Prints Heartstead capability-by-capability binding status (`bound` vs `MISSING`) and unresolved members |
| `/conversations compat heartstead snapshot` | Level `2` | Prints the nearest villager's live Heartstead needs, moodlets, schedule, tastes, bonds, business, pet/zoo, settlement, favor, and RPG snapshot |
| `/conversations compat heartstead explain <question> <answer>` | Level `2` | Evaluates Heartstead condition gates on `(question, answer)` for the nearest villager without mutating state |
| `/conversations compat romantic probe` | Level `2` | Prints **MCA: Romantic Expansion** capability-by-capability binding status and unresolved reflection members |
| `/conversations compat socialexpansion probe` | Level `2` | Prints **MCA Social Expansion** capability-by-capability binding status and unresolved reflection members |
| `/conversations compat vampirism explain` | Level `2` | Explains Vampirism identity resolution, faction visibility, and native dialogue eligibility for the nearest entity |
| `/conversations compat werewolves explain` | Level `2` | Explains Werewolves identity resolution, form state, and native dialogue eligibility for the nearest entity |
| `/conversations mobcompat inspect` | Level `2` | Inspects the nearest MobCompat character's classified species, sub-role, standing, canonical/actor UUID, generation, civilian/quest-giver flags, `maySocialize`, alignment, surrender/redemption state, behavioral tendencies, and sample chat-mode voice remapping |
| `/conversations expressions status` | Level `2` | *(1.8.3+)* Shows gesture system enabled state, backend, outcome gesture status, intensity, catalog profile/rule counts, active/pending gestures, counters, Townstead reaction state, and Emotecraft emote observer status |
| `/conversations expressions inspect [villager]` | Level `2` | *(1.8.3+)* Inspects gesture cooldowns, eligibility, and recent playback for the targeted/specified villager |
| `/conversations expressions preview <profile>` | Level `2` | *(1.8.3+)* Previews a gesture profile (`<ns:id>`) on the villager you are looking at for you alone (ignores cooldowns, changes no relationship) |
| `/conversations attention inspect [villager]` | Level `2` | *(1.8.3+; extended `2.0.4`)* Inspects every candidate attention signal for the targeted/specified villager with rule ID, novelty state, route availability, counters, and initiative status (`enableSocialInitiative`, shared cooldown remaining, passive `MIND` follow-up, last initiative trace) |

### MCA: Conversations 2.0 Living Social World diagnostics & recovery

*(Available on **Forge `1.20.1` (`2.0.0+`)** and **NeoForge `1.21.1` (`2.0.0+`)**.)*

| Command | Permission | What it does |
|---|---|---|
| `/conversations social20 inspect` | Level `2` | Inspects the nearest villager's v2 schema version, hobbies, 15-axis personality vector, active emotional state, and ambition |
| `/conversations social20 relationship` | Level `2` | Inspects all 10 relationship dimensions, coexisting roles, courtship stage, and MCA hearts between you and the nearest villager |
| `/conversations social20 memories` | Level `2` | Lists recorded memory entries (`SHORT_TERM`, `RECURRING`, `LONG_TERM`), significance scores, and provenance |
| `/conversations social20 emotion` | Level `2` | Inspects dominant emotion, active emotional causes, and intensity |
| `/conversations social20 info` | Level `2` | Lists active public/local entries in the epistemic information ledger |
| `/conversations social20 invitations` | Level `2` | Lists persisted invitations and strict commitments |
| `/conversations talk status` | Level `2` | *(2.1.4+)* Shows whether the server can open conversations: MCA binding, loaded dialogue questions including the hub, and how many Talk requests since the server started were answered, refused or failed. Names no player or villager |
| `/conversations talk inspect <villager>` | Level `2` | *(2.1.4+)* Shows what decides whether that villager talks to you: MCA villager, age, willingness, whether Conversations or another mod leads, and interaction fatigue |
| `/conversations social20 activities` | Level `2` | Shows registered social activity/game adapters and active session progress |
| `/conversations social20 integrations` | Level `2` | Reports honest `ACTIVE`, `DEGRADED`, `ABSENT`, or `CONTRACT_ONLY` statuses for all optional ecosystem bridges |
| `/conversations social20 events` | Level `2` | Shows `SocialEventBus` pending queue size, published/drained counts, dedupe hits, recursion/hop guards, and overflow counters |
| `/conversations social20 perf` | Level `2` | Reports `SOCIAL_SYSTEMS` tick microsecond distribution (`p50`/`p95`/`max`) and live network edge counts |
| `/conversations social20 trace` | Level `2` | Dry-runs `SocialDialogueCatalog` selection against the nearest villager and prints exact rejection reasons |
| `/conversations social20 repair` | Level `2` | Prunes expired information records and resolves expired open invitations |
| `/conversations social20 terminate` | Level `2` | Safely clears active GUI, chat, group, and activity sessions for the executing player |
| `/conversations social20 migrate` | Level `2` | Verifies or runs idempotent `SocialMigrationManager` v1-to-v2 checks |
| `/conversations social20 export-diagnostics` | Level `2` | Writes a bounded diagnostic snapshot to `logs/mcaconversations-social20-diagnostics.txt` |
