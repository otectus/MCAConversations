# Commands

All server and client commands live under `/conversations`. Player opt-in/snooze commands work without op permissions (`0`), operator inspection and debugging commands require permission level `2` (except genetic detail which requires `3`), and client diagnostic commands run locally on your client.

---

## Player commands (permission level 0)

| Command | Loader Availability | What it does |
|---|---|---|
| `/conversations chat on` | All versions / loaders | Enables Chat Mode for you personally (also reminds you if the server disabled `enableChatMode`) |
| `/conversations chat off` | All versions / loaders | Disables Chat Mode for you personally without affecting other players |
| `/conversations chat status` | All versions / loaders | Reports whether Chat Mode is enabled on the server and for you |
| `/conversations attention snooze` | Forge `1.20.1` (`1.8.3+`), NeoForge `1.21.1` (`1.8.3+`) | Snoozes the current attention bubble on the villager you are looking at (within `12` blocks) |
| `/conversations attention snooze <category>` | Forge `1.20.1` (`1.8.3+`), NeoForge `1.21.1` (`1.8.3+`) | Snoozes only a specific attention category (`warning`, `follow_up`, `romance`, `friendship`, `family`, `gratitude`, `concern`, `food`, `drink`, `rest`, `temperature`, `quest`, `work`, `news`, `general`) on the villager you are looking at |
| `/conversations attention clear-snooze` | Forge `1.20.1` (`1.8.3+`), NeoForge `1.21.1` (`1.8.3+`) | Clears all active snoozes and hidden signals you set on the villager you are looking at |
| `/conversations compat namespace` | Forge `1.20.1` (`1.8.0+`), NeoForge `1.21.1` (`1.8.0+`) | Prints the bound MCA Reborn package root and Townstead bridge version/root |
| `/conversations compat townstead status` | Forge `1.20.1` (`1.8.0+`), NeoForge `1.21.1` (`1.8.0+`) | Prints a read-only summary of Townstead status, adapter (`api-v1` vs `legacy`), capabilities bound, world Switchboard state, Chronicle availability, cache stats, and event feed counters |

---

## Client commands (physical client only)

| Command | Loader Availability | What it does |
|---|---|---|
| `/conversations client diagnose` | Forge `1.20.1` (`1.8.0+`), NeoForge `1.21.1` (`1.8.0+`) | Prints and logs a full local diagnostic report: MCA root & speech binding, fired client mixins, active card style & screen, Townstead/TTS/voice-pack detection, gesture amplitude & loaded clips, attention bubble & spoken-line state, and the recent utterance ledger (text hidden unless `-Dmcaconversations.diag.text=true`) |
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
| `/conversations chat debug <message>` | Level `2` | All versions / loaders | Scores `<message>` against every loaded `chat_intents` rule and prints the ranking, winning binding, and why close alternatives lost |
| `/conversations chat debug-ask <question> <answer>` | Level `2` | All versions / loaders | Drives the target villager directly through `(question, answer)` and displays the reply in chat — useful for testing specific dialogue routes without playing up to them |
| `/conversations gossip list` | Level `2` | All versions / loaders | Lists all recorded gossip events by village ID, type, subjects, and age in ticks |
| `/conversations gossip clear` | Level `2` | All versions / loaders | Clears the stored gossip event log |
| `/conversations perf status` | Level `2` | Forge `1.20.1` (`1.8.0+`), NeoForge `1.21.1` (`1.8.0+`) | Shows microsecond timings (`p50` / `p95` / `max` / `total`) per server tick section over the rolling window, live session/hold/reply counts, examined sweep counts, and overworld chunk/ticket histograms |
| `/conversations perf reset` | Level `2` | Forge `1.20.1` (`1.8.0+`), NeoForge `1.21.1` (`1.8.0+`) | Resets the performance counters |

### Living histories and context inspection

*(Available on Forge `1.20.1`, NeoForge `1.21.1`, and Fabric `26.2`; not present in Fabric `1.20.1` `1.2.1`.)*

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
| `/conversations compat townstead topics` | Level `2` | Explains why each *Life here* Townstead topic is offered or withheld for the nearest villager right now |
| `/conversations compat townstead probe` | Level `2` | Prints Townstead capability-by-capability binding status (`bound` / `MISSING` / `client` / `n/a`), unresolved members, reaction backend count, and failed reads |
| `/conversations compat townstead snapshot` | Level `2` | Prints Townstead needs, schedule, life stage, origin, profession/skills, custom personality, building, village spirit, calendar, and active context tags for the nearest villager |
| `/conversations compat townstead snapshot genes` | **Level `3`** | Includes Townstead's underlying heritage fractions, carried variants, expressed alleles, and fertility simulation flag |
| `/conversations compat townstead explain <question> <answer>` | Level `2` | Evaluates Townstead conditions, `conversations_check` + `townstead_fit`, and `conversations_townstead_react` gates on a specific `(question, answer)` without mutating state |
| `/conversations expressions status` | Level `2` | *(1.8.3+)* Shows gesture system enabled state, backend, outcome gesture status, intensity, catalog profile/rule counts, active/pending gestures, counters, Townstead reaction state, and Emotecraft emote observer status |
| `/conversations expressions inspect [villager]` | Level `2` | *(1.8.3+)* Inspects gesture cooldowns, eligibility, and recent playback for the targeted/specified villager |
| `/conversations expressions preview <profile>` | Level `2` | *(1.8.3+)* Previews a gesture profile (`<ns:id>`) on the villager you are looking at for you alone (ignores cooldowns, changes no relationship) |
| `/conversations attention inspect [villager]` | Level `2` | *(1.8.3+)* Inspects every candidate attention signal for the targeted/specified villager with rule ID, novelty state, route availability, and counters |
