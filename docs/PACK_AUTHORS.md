# Pack author guide

Almost all of **MCA: Conversations** is data-driven. Datapacks and resource packs can add new topics, extend category hubs, author Living Histories scenes/episodes/promises, customize chat-mode intents and synonyms, add personality voice overlays, and override or disable native gestures and attention bubbles — all without touching Java.

---

## Datapack vs. resource pack layout

Adding dialogue requires **both** halves because Minecraft loads `data/` from datapacks and `assets/` from resource packs:

| Half | Install Path | Reload Command | Holds |
|---|---|---|---|
| **Data pack** | `<world>/datapacks/<pack>/` | `/reload` | `dialogues/`, `conversation_catalog/`, `conversation_beats/`, `chat_intents/`, Living Histories JSON, `conversation_expressions/`, `conversation_expression_profiles/`, `conversation_attention/` |
| **Resource pack** | `<instance>/resourcepacks/<pack>/` | `F3 + T` | `assets/<ns>/lang/en_us.json`, `pt_br.json`, `pt_pt.json` (base namespaces), personality overlays (`assets/mca_dialogue_<personality>/lang/`), emotion profiles (`emotion_profiles/*.json`), emotion sidecars (`dialogue_emotions/<locale>.json`), gesture `expressions/manifest.json` + clips, signal icons |

### `pack.mcmeta` formats by version

| Minecraft Version | `pack.mcmeta` Format |
|---|---|
| **1.20.1** (Forge) | `"pack_format": 15` (works for both data and resource packs) |
| **1.21.1** (NeoForge) | **Data pack:** `"pack_format": 48` · **Resource pack:** `"pack_format": 34` (split into separate `datapack/` and `resourcepack/` folders or include `supported_formats`: `{"min_inclusive": 34, "max_inclusive": 48}`) |

```json
{
  "pack": {
    "pack_format": 15,
    "description": "My Custom Conversations Pack"
  }
}
```

### Reload safety and transaction rules

- **All 16 owned datapack sections** (`chat_intents`, `conversation_catalog`, `conversation_beats`, `profession_profiles`, `interiority`, `identity_tokens`, `conversation_scenes`, `village_culture`, `episode_templates`, `thread_templates`, `commitment_templates`, `townstead_holidays`, `conversation_expressions`, `conversation_expression_profiles`, `conversation_attention`, and `2.0.0` `social_dialogues`) reload together through one coordinator (`ContentReloadCoordinator`) alongside metadata indexing of `dialogues/`.
- **Strict sections vs. cosmetic sections**: A broken entry in the 13 strict dialogue/history/social-dialogue sections refuses that reload attempt and keeps the previous valid bundle active (`[dynamic] firstLoadGracefulFallback = true` quarantines offending external packs on first startup load rather than disabling all content). A broken entry in the 3 cosmetic presentation sections (`conversation_expressions`, `conversation_expression_profiles`, `conversation_attention`) is simply skipped with a log warning so dialogue never breaks.

---

## Critical MCA dialogue engine rules

Getting any of these rules wrong produces JSON that loads cleanly but behaves strangely at runtime:

1. **Always put `say` / `conversations_say` AFTER `next`.** MCA runs actions in JSON key order, and `next` writes the destination question's fallback prompt into the single speech slot. A `say` placed before `next` gets overwritten. Always order actions: state/memory/session actions → `next` → `say` / `conversations_say`.
2. **Put the fallback result LAST.** When every entry in a `results` array scores `<= 0`, MCA picks the **last** result. Never put a default/fallback result first.
3. **Kill ineligible results with large negative sinks.** There is no `if` block; disqualify a result using e.g. `{"chance": -2000, "conversations_disabled": "branching"}`.
4. **Same-basename merges vs. same-path overrides.** Two files named `data/<your_ns>/dialogues/conversations.cat.chitchat.json` and `data/mcaconversations/dialogues/conversations.cat.chitchat.json` **concatenate** their `answers` arrays. Shipping `data/mcaconversations/dialogues/<file>.json` replaces the mod's file outright. Extension files must mirror top-level flags (e.g., `"silent": true` when extending `main.json`).
5. **An `auto` question must have exactly 1 answer.**
6. **Never use MCA's native `personality` condition.** MCA throws on unknown personality IDs (which changed between MCA `7.6` and `7.7`), crashing reloads. Always use **`conversations_personality`** (`"odd"` or `["odd", "playful"]`), which is parse-safe and resolves legacy IDs (`witty`→`upbeat`, `shy`→`introverted`, `lazy`→`relaxed`, `grumpy`→`crabby`).
7. **Never use `"!child"` in MCA `constraints`.** MCA's `Constraint` registry (`baby`, `toddler`, `teen`, `adult`, `family`, `spouse`, `engaged`, `promised`, `kids`, `parent`, `cleric`, `adventurer`, `mercenary`, `outlawed`, `trader`, `peasant`, `noble`, `mayor`, `monarch`, `orphan`, `following`, `staying`, `village_has_space`, `has_village`, `hit_by`) does **not** include `child` and silently ignores unknown tokens. Use `ages` in `conversation_catalog/` (enforced by `TopicGate`) for child/toddler gating.

---

## Complete inline datapack example: adding a custom topic

Below is a minimal, complete, copy-pasteable topic (`sleep`) under namespace `sample_sleep` that plugs into Chit-Chat, supports branching replies, handles cooldowns, uses a checked stance or personality split, ships a beat contract, supports Chat Mode, and degrades cleanly if branching is disabled.

### 1. Topic catalog (`data/sample_sleep/conversation_catalog/sleep.json`)

```json
{
  "topics": {
    "sleep": {
      "entry": {
        "question": "conversations.cat.chitchat",
        "answer": "sleep"
      },
      "depth": "quick",
      "return_question": "conversations.cat.chitchat",
      "ages": ["toddler", "child", "teen", "adult"],
      "required_stance_families": ["empathy", "curiosity", "encouragement", "dismissal", "exit"],
      "chat_required": true,
      "repeatable": true
    }
  }
}
```

### 2. Category starter (`data/sample_sleep/dialogues/conversations.cat.chitchat.json`)

```json
{
  "answers": [
    {
      "name": "sleep",
      "constraints": "!baby",
      "results": [
        {
          "baseChance": 0,
          "conditions": [
            { "chance": 1000, "memory": { "id": "sample_sleep.cooldown.sleep", "var": "player" } },
            { "chance": -2000, "conversations_disabled": "branching" },
            { "chance": -2000, "conversations_disabled": "topics" }
          ],
          "actions": {
            "conversations_session": { "op": "begin", "topic": "sleep", "budget": "quick", "branch": "again", "beat": "sleep.again.open" },
            "next": "sleep.respond",
            "conversations_say": { "phrase": "sample_sleep.again" }
          }
        },
        {
          "baseChance": 0,
          "conditions": [
            { "chance": 100, "mood": "depressed" },
            { "chance": 100, "mood": "sad" },
            { "chance": 100, "mood": "unhappy" },
            { "chance": -1000, "memory": { "id": "sample_sleep.cooldown.sleep", "var": "player" } },
            { "chance": -2000, "conversations_disabled": "branching" },
            { "chance": -2000, "conversations_disabled": "topics" }
          ],
          "actions": {
            "conversations_session": { "op": "begin", "topic": "sleep", "budget": "quick", "branch": "rough", "beat": "sleep.rough.open" },
            "conversations_record": { "id": "sample_sleep.cooldown.sleep", "var": "player", "time": 12000 },
            "next": "sleep.rough.respond",
            "conversations_say": { "phrase": "sample_sleep.rough" }
          }
        },
        {
          "baseChance": 1,
          "conditions": [
            { "chance": -2000, "mood": "depressed" },
            { "chance": -2000, "mood": "sad" },
            { "chance": -2000, "mood": "unhappy" },
            { "chance": -1000, "memory": { "id": "sample_sleep.cooldown.sleep", "var": "player" } },
            { "chance": -2000, "conversations_disabled": "branching" },
            { "chance": -2000, "conversations_disabled": "topics" }
          ],
          "actions": {
            "conversations_session": { "op": "begin", "topic": "sleep", "budget": "quick", "branch": "ordinary", "beat": "sleep.ordinary.open" },
            "conversations_record": { "id": "sample_sleep.cooldown.sleep", "var": "player", "time": 12000 },
            "next": "sleep.respond",
            "conversations_say": { "phrase": "sample_sleep.ordinary" }
          }
        },
        {
          "baseChance": 1,
          "conditions": [
            { "chance": -2000, "conversations_enabled": "branching" }
          ],
          "actions": {
            "positive": 1,
            "next": "conversations.cat.chitchat",
            "conversations_say": { "phrase": "sample_sleep.ordinary" }
          }
        }
      ]
    }
  ]
}
```

### 3. Branching reply node (`data/sample_sleep/dialogues/sleep.rough.respond.json`)

Includes a checked stance (`conversations_check`) with all 4 tiers plus its checks-disabled fallback, guarded `conversations_affection_apply` (`daily_repeat`), `conversations_disposition_apply`, and an `exit` button:

```json
{
  "answers": [
    {
      "name": "empathize",
      "results": [
        {
          "baseChance": 0,
          "conditions": [
            { "chance": 100, "conversations_disposition": { "axis": "trust", "max": 9 } }
          ],
          "actions": {
            "next": "conversations.cat.chitchat",
            "conversations_say": { "phrase": "sample_sleep.rough.guard" }
          }
        },
        {
          "baseChance": 0,
          "conditions": [
            { "chance": 1000, "conversations_check": { "id": "sleep.rough.empathize", "tier": "crit", "axis": "trust", "difficulty": 20, "stance": "empathy" } },
            { "chance": -1000, "conversations_disposition": { "axis": "trust", "max": 9 } },
            { "chance": -2000, "conversations_disabled": "checks" }
          ],
          "actions": {
            "conversations_affection_apply": { "decision": "sleep.rough.empathize", "delta": 2, "budget": "quick", "policy": "daily_repeat" },
            "conversations_disposition_apply": { "topic": "sleep.rough", "deltas": { "warmth": 3, "trust": 2 } },
            "conversations_session": { "op": "end" },
            "next": "conversations.cat.chitchat",
            "conversations_say": { "phrase": "sample_sleep.rough.empathize.crit" }
          }
        },
        {
          "baseChance": 0,
          "conditions": [
            { "chance": 1000, "conversations_check": { "id": "sleep.rough.empathize", "tier": "success", "axis": "trust", "difficulty": 20, "stance": "empathy" } },
            { "chance": -1000, "conversations_disposition": { "axis": "trust", "max": 9 } },
            { "chance": -2000, "conversations_disabled": "checks" }
          ],
          "actions": {
            "conversations_affection_apply": { "decision": "sleep.rough.empathize", "delta": 1, "budget": "quick", "policy": "daily_repeat" },
            "conversations_disposition_apply": { "topic": "sleep.rough", "deltas": { "warmth": 2 } },
            "conversations_session": { "op": "end" },
            "next": "conversations.cat.chitchat",
            "conversations_say": { "phrase": "sample_sleep.rough.empathize.success" }
          }
        },
        {
          "baseChance": 0,
          "conditions": [
            { "chance": 1000, "conversations_check": { "id": "sleep.rough.empathize", "tier": "partial", "axis": "trust", "difficulty": 20, "stance": "empathy" } },
            { "chance": -1000, "conversations_disposition": { "axis": "trust", "max": 9 } },
            { "chance": -2000, "conversations_disabled": "checks" }
          ],
          "actions": {
            "conversations_session": { "op": "end" },
            "next": "conversations.cat.chitchat",
            "conversations_say": { "phrase": "sample_sleep.rough.empathize.partial" }
          }
        },
        {
          "baseChance": 0,
          "conditions": [
            { "chance": 1000, "conversations_check": { "id": "sleep.rough.empathize", "tier": "rebuff", "axis": "trust", "difficulty": 20, "stance": "empathy" } },
            { "chance": -1000, "conversations_disposition": { "axis": "trust", "max": 9 } },
            { "chance": -2000, "conversations_disabled": "checks" }
          ],
          "actions": {
            "conversations_disposition_apply": { "topic": "sleep.rough", "deltas": { "tension": 1 } },
            "conversations_session": { "op": "end" },
            "next": "conversations.cat.chitchat",
            "conversations_say": { "phrase": "sample_sleep.rough.empathize.rebuff" }
          }
        },
        {
          "baseChance": 1,
          "conditions": [
            { "chance": -2000, "conversations_enabled": "checks" },
            { "chance": -1000, "conversations_disposition": { "axis": "trust", "max": 9 } }
          ],
          "actions": {
            "conversations_affection_apply": { "decision": "sleep.rough.empathize", "delta": 1, "budget": "quick", "policy": "daily_repeat" },
            "conversations_session": { "op": "end" },
            "next": "conversations.cat.chitchat",
            "conversations_say": { "phrase": "sample_sleep.rough.empathize.success" }
          }
        }
      ]
    },
    {
      "name": "leave",
      "results": [
        {
          "baseChance": 1,
          "actions": {
            "conversations_session": { "op": "end" },
            "next": "conversations.cat.chitchat",
            "conversations_say": { "phrase": "sample_sleep.leave" }
          }
        }
      ]
    }
  ]
}
```

### 4. Semantic beat contracts (`data/sample_sleep/conversation_beats/sleep.json`)

```json
{
  "beats": {
    "sleep.rough.open": {
      "topic": "sleep",
      "say": "sample_sleep.rough",
      "response_question": "sleep.rough.respond",
      "npc_act": "disclose_problem",
      "subject": "sleep.rough",
      "polarity": "negative",
      "openness": "permits_followup",
      "facts": ["sleep:reported", "sleep:poor"],
      "allowed_stances": ["empathy", "curiosity", "dismissal", "exit"],
      "forbidden_stances": ["flirtation"]
    }
  },
  "replies": {
    "sleep.rough.respond/empathize": {
      "stance": "empathy",
      "responds_to": ["sleep.rough.open"],
      "requires_facts": ["sleep:poor"],
      "tone": "gentle",
      "outcomes": ["appreciated", "qualified", "rebuffed"],
      "exit": false
    },
    "sleep.rough.respond/leave": {
      "stance": "exit",
      "responds_to": ["sleep.rough.open"],
      "tone": "plain",
      "exit": true
    }
  }
}
```

### 5. Chat-mode intents (`data/sample_sleep/chat_intents/sleep.json`)

```json
{
  "synonyms": {
    "sleep": ["slept", "asleep", "sleeping", "rest"]
  },
  "intents": {
    "sample_sleep.starter": {
      "question": "conversations.cat.chitchat",
      "answer": "sleep",
      "keywords": { "sleep": 1.5, "night": 1.2, "rest": 1.0 },
      "requiresAny": ["sleep", "night", "rest"],
      "phrases": ["did you sleep", "how did you sleep", "how was your night"],
      "antiKeywords": ["goodnight"],
      "category": "topics"
    },
    "sample_sleep.rough.empathize": {
      "question": "sleep.rough.respond",
      "answer": "empathize",
      "keywords": { "sorry": 1.5, "rough": 1.2, "hard": 1.0 },
      "requiresAny": ["sorry", "rough", "hard"],
      "phrases": ["that sounds rough", "sounds like a long night"],
      "context": "sleep.rough.respond",
      "category": "topics"
    }
  }
}
```

### 6. Resource pack lang file (`assets/sample_sleep/lang/en_us.json`)

Note `%1$s` is always MCA's spouse-aware player name; custom template vars (`villager_name`, etc.) start at `%2$s`:

```json
{
  "dialogue.conversations.cat.chitchat.sleep": "Did you sleep?",
  "dialogue.sleep.rough.respond": "Rough night, honestly.",
  "dialogue.sleep.rough.respond.empathize": "That sounds like a long night.",
  "dialogue.sleep.rough.respond.leave": "I'll let you wake up properly.",
  "dialogue.sample_sleep.ordinary/1": "Well enough — up with the sun.",
  "dialogue.sample_sleep.ordinary/2": "Six hours or so. Enough to get by.",
  "dialogue.sample_sleep.ordinary/3": "Fine, thanks for asking, %1$s.",
  "dialogue.sample_sleep.again/1": "You just asked me that earlier.",
  "dialogue.sample_sleep.again/2": "Same answer as before — still standing.",
  "dialogue.sample_sleep.again/3": "Nothing has changed since breakfast.",
  "dialogue.sample_sleep.rough/1": "Badly. The wind kept rattling the shutter.",
  "dialogue.sample_sleep.rough/2": "Hardly closed my eyes.",
  "dialogue.sample_sleep.rough/3": "Poorly. Just one of those nights.",
  "dialogue.sample_sleep.rough.guard/1": "We don't know each other well enough to get into that.",
  "dialogue.sample_sleep.rough.empathize.crit/1": "Means a lot to hear someone say that without trying to fix it.",
  "dialogue.sample_sleep.rough.empathize.success/1": "Long enough. Thank you for noticing.",
  "dialogue.sample_sleep.rough.empathize.partial/1": "Mm. Maybe I'll sleep better tonight.",
  "dialogue.sample_sleep.rough.empathize.rebuff/1": "I'd rather not dwell on it right now.",
  "dialogue.sample_sleep.leave/1": "Take care out there."
}
```

> [!IMPORTANT]
> **Personality overlay key naming:** When shipping per-personality lines in `assets/mca_dialogue_<personality>/lang/en_us.json`, every key **must** begin with the personality prefix (for example `"odd.dialogue.sample_sleep.ordinary/1"`), never bare `"dialogue.sample_sleep.ordinary/1"`, because Minecraft lang keys are global across namespaces.

---

## Living Histories, professions, gestures, and signals templates

### Identity tokens (`data/<ns>/identity_tokens/*.json`)

```json
{
  "tokens": {
    "beekeeping": {
      "family": "interest",
      "weight": 10,
      "ages": ["teen", "adult"],
      "favour_archetypes": ["cultivation"],
      "never_with_personalities": [],
      "conflicts": ["crowds"]
    }
  },
  "aliases": {}
}
```

Families and caps (`9` families, `73` bundled tokens): `interest` (2), `value` (2), `hobby` (2, *2.0.0*, 10 bundled tokens in `hobbies.json`), `comfort` (1), `aversion` (1), `work_style` (1), `social_style` (1), `disclosure_style` (1), `origin_motif` (1).

### Episode, thread, commitment, and scene templates

- **`episode_templates/*.json`**:
```json
{
  "episodes": {
    "work.wet_hive": {
      "subject": "work.beekeeper.wet_hive",
      "professions": ["minecraft:farmer"],
      "initial_state": "blocked",
      "states": ["blocked", "active", "succeeded", "failed", "abandoned", "remembered"],
      "transitions": ["blocked->active", "active->succeeded", "active->failed"],
      "required_slots": ["hive_spot"],
      "slot_options": { "hive_spot": ["north_orchard", "creek_edge"] },
      "privacy": "ordinary",
      "knowledge": "participant",
      "share": "may_describe_anonymously",
      "salience": 55,
      "due_after_days": 4,
      "expires_after_days": 20
    }
  }
}
```
- **`thread_templates/*.json`**:
```json
{
  "threads": {
    "work.beekeeper.wet_hive": {
      "topic": "work",
      "subject": "work.beekeeper.wet_hive",
      "episode_kind": "work.wet_hive",
      "resume_scenes": ["work.beekeeper.wet_hive.recovered"],
      "cooldown_days": 1,
      "expires_after_days": 20,
      "privacy": "ordinary"
    }
  }
}
```
- **`commitment_templates/*.json`**:
```json
{
  "commitments": {
    "work.librarian.bring_absorbent": {
      "resolver": "gift_tag_received",
      "target": "registry_id:minecraft:wool",
      "due_after_days": 3,
      "made_by": "player",
      "thread": "work.librarian.damaged_volume"
    }
  }
}
```
- **`conversation_scenes/*.json`** (includes `social` assumptions block):
```json
{
  "scenes": {
    "work.beekeeper.wet_hive.blocked": {
      "purpose": "topic:work",
      "shape": "problem_solve",
      "context": {
        "episode_kind": "work.wet_hive",
        "episode_state": ["blocked"],
        "required_slots": { "hive_spot": "localized_token" },
        "social": {
          "contact": ["unmet", "recognized"],
          "requires_known_player_name": false
        }
      },
      "selection": {
        "base_priority": 28,
        "cooldown_days": 1,
        "max_mentions_per_7_days": 2
      },
      "route": {
        "question": "bees.scene.wet_hive.blocked.respond",
        "opening_beat": "bees.wet_hive.blocked"
      },
      "episode": { "thread": "work.beekeeper.wet_hive" }
    }
  }
}
```

### Village culture & modded profession profiles

- **`village_culture/*.json`** (families: `tradition`, `value`, `work_concern`, `landmark`, `festival`, `debate`; lang key `mcaconversations.culture.<id>`):
```json
{
  "tokens": {
    "first_frost_supper": {
      "family": "festival",
      "weight": 12,
      "endorsed_by": ["hospitality"],
      "questioned_by": ["crowds"]
    }
  }
}
```
- **`profession_profiles/<modid>.json`**:
```json
{
  "profiles": {
    "yourmod:chandler": {
      "archetype": "craft",
      "owner": "yourmod",
      "display_fallback": "chandler",
      "subjects": ["current_task", "craft", "risk", "village_value", "learning", "aspiration"],
      "materials": ["tallow", "wick"],
      "risks": ["fire"],
      "beneficiaries": ["every_household"],
      "callback_types": ["order_placed", "player_help"],
      "season_affinity": false,
      "weather_affinity": false
    }
  }
}
```

### Gestures, attention rules, and overrides (`1.8.3+`)

Every entry in `conversation_expressions/`, `conversation_expression_profiles/`, and `conversation_attention/` is one JSON file whose `id` matches `<namespace>:<relative_path>`:

- **Expression rule (`data/mypack/conversation_expressions/player_point.json`)**:
```json
{
  "schema_version": 1,
  "id": "mypack:player_point",
  "trigger": "player_emote_observed",
  "when": {
    "player_emote": ["931b2bda-a25e-4e55-957a-88c46f5e9a7b"],
    "band": ["friend", "confidant"]
  },
  "priority": 50,
  "chance": 1.0,
  "choices": [{ "profile": "mcaconversations:acknowledge", "weight": 1 }]
}
```
- **Attention rule (`data/mypack/conversation_attention/need_hunger.json`)**:
```json
{
  "schema_version": 1,
  "id": "mypack:need_hunger",
  "provider": "mcaconversations:townstead_need",
  "opportunity": "hunger",
  "category": "mcaconversations:food",
  "priority": 60,
  "preview_disclosure": "category",
  "requirements": { "available_route": true },
  "urgency": 2
}
```
- **Disable a bundled rule** (`data/mcaconversations/conversation_expressions/greeting_familiar.json`):
```json
{
  "schema_version": 1,
  "id": "mcaconversations:greeting_familiar",
  "enabled": false
}
```
- **Client clip manifest (`assets/<ns>/expressions/manifest.json`)**: maps `<ns>:<profile>` to Emotecraft-format version 3 rotation clips under `assets/<ns>/expressions/clips/<clip>.json` or an `emotecraft_uuid`.

### `2.0.0` Declarative social dialogues (`data/<ns>/social_dialogues/*.json`)

Since `2.0.0`, packs can also author self-contained multi-turn social dialogue DAGs under `data/<ns>/social_dialogues/*.json` validated against `data/mcaconversations/schemas/social_dialogue.schema.json`. `SocialDialogueCatalog` enforces valid `entry_node` targets, valid `next` node links, `<= 32` nodes per topic, `<= 8` responses per node, and DFS 3-color cycle detection (`cyclic_node_reference`).

```json
{
  "topics": {
    "sample12_stargazing_break": {
      "domain": "hobbies",
      "schema_version": 1,
      "weight": 12,
      "cooldown_days": 2,
      "entry_node": "start",
      "conditions": {
        "max_resentment": 0.4,
        "hobbies": ["stargazing"],
        "min_personality": { "curiosity": 0.1 }
      },
      "nodes": {
        "start": {
          "phrase": "sample_social12.stargazing.start",
          "responses": [
            {
              "id": "ask_constellations",
              "label": "sample_social12.stargazing.r.ask",
              "attitude": "curious",
              "next": "explanation",
              "deltas": { "familiarity": 0.04, "affection": 0.03 },
              "emotion": "contentment"
            },
            {
              "id": "part",
              "label": "sample_social12.stargazing.r.part",
              "attitude": "reserved",
              "end": true
            }
          ]
        },
        "explanation": {
          "phrase": "sample_social12.stargazing.explain",
          "responses": [
            {
              "id": "close",
              "label": "sample_social12.stargazing.r.close",
              "attitude": "friendly",
              "end": true,
              "memory": "meaningful_conversation"
            }
          ]
        }
      }
    }
  }
}
```

### Bundled JSON schemas (`data/mcaconversations/schemas/` & `assets/mcaconversations/schemas/`)

Six formal Draft-2020-12 schemas ship inside the jar under `data/mcaconversations/schemas/` (plus `assets/mcaconversations/schemas/kingdom_gate.schema.json` for `kingdom_gate` catalog metadata):
1. `social_dialogue.schema.json` — multi-turn `data/<ns>/social_dialogues/*.json` topics, predicates (`min_trust`, `max_resentment`, `min_familiarity`, `min_respect`, `emotions`, `roles`, `hobbies`, `interests`, `professions`, `ages`, `cultures`, `required_integrations`, `min_personality`), and DAG nodes/responses
2. `identity_tokens.schema.json` — `data/<ns>/identity_tokens/*.json` including the `2.0.0` `hobby` family and `aliases`
3. `invitation_type.schema.json` — metadata schema for custom `InvitationTypeProvider` invitation kinds
4. `social_activity.schema.json` — metadata schema for shared activities and `SocialGameAdapter` definitions
5. `correspondence_template.schema.json` — distant correspondence localization keys and absence thresholds
6. `pack_policy.schema.json` — external pack social tuning overrides (`PackPolicyProvider` contract)

### `2.0.0` Sample datapacks (`datapack_samples/` `12`–`15`)

In addition to sample packs `01`–`11`, the repository includes four `2.0.0` worked examples in `datapack_samples/`:
- **`12-social-everyday-life`**: Hobby-gated stargazing conversation (`social_dialogues/everyday.json`).
- **`13-branching-relationship-arc`**: Respect/familiarity-gated mentorship branching arc (`social_dialogues/mentorship_arc.json`).
- **`14-shared-activity-and-invitations`**: Riverside fishing outing and non-punitive postpone choice (`social_dialogues/fishing_outing.json`).
- **`15-ecosystem-integration-hooks`**: Safely gated `required_integrations: ["mca_kingdoms"]` topic (`social_dialogues/ecosystem_hooks.json`).

---

## Custom conditions and actions reference

### Closed `FeatureId` list (`43` IDs)

Used by `conversations_enabled` and `conversations_disabled` (unknown IDs score `0` on both and warn once):
- **Core & Living Histories (`27`):** `topics`, `states`, `templates`, `gossip`, `quests`, `crime`, `world` (weather only), `seasons`, `holidays`, `dispositions`, `checks`, `branching`, `chat`, `townstead`, `expressions`, `attention`, `capitals`, `capital_topics`, `capital_news`, `capital_diplomacy`, `dynamic`, `identity`, `episodes`, `history`, `social_opinions`, `village_culture`, `group`.
- **Optional Integrations (`16`):** `mobcompat`, `mobcompat_topics`, `mobcompat_root`, `mobcompat_surrender`, `heartstead`, `heartstead_needs`, `heartstead_quests`, `heartstead_businesses`, `heartstead_pets_zoo`, `heartstead_rpg`, `romantic_expansion`, `romantic_expansion_dialogue`, `romantic_expansion_confidant`, `social_expansion`, `social_expansion_continuity`, `social_expansion_conflict`.

### Registered dialogue conditions

| Condition | Purpose |
|---|---|
| `conversations_enabled` / `conversations_disabled` | Checks a `FeatureId` toggle |
| `conversations_personality` | Parse-safe personality check (string or array; supports MCA 7.6 & 7.7 names) |
| `conversations_relationship` | Checks band (`stranger`, `acquaintance`, `friend`, `confidant`, `partner`, `family`, `tense`, `hostile`) or `{"at_least": ..., "not": [...]}` |
| `conversations_relationship_v2` | *(2.0.0+)* Checks 10-axis `RelationshipDimension` bounds: `{"min": {"trust": 0.3, ...}, "max": {"resentment": 0.2}}` |
| `conversations_role_v2` | *(2.0.0+)* Checks 17 coexisting `RelationshipRole`s: `"mentor"` or `{"any_of": [...], "not": [...]}` |
| `conversations_family` | `{"has": "children" \| "parents" \| "siblings"}` on MCA's family tree |
| `conversations_disposition` | `{"axis": "trust"\|"respect"\|"warmth"\|"attraction"\|"tension"\|"familiarity", "min"?, "max"?}` |
| `conversations_check` | `{"id", "tier": "crit"\|"success"\|"partial"\|"rebuff", "axis", "difficulty", "stance"?, "arc"?, "townstead_fit"?}` |
| `conversations_progress` | `{"arc", "min"?, "max"?}` / `{"milestone", "has"?}` / `{"exclusive", "is"}` |
| `conversations_session` | `{"topic"?, "branch"?}` inside active session |
| `conversations_budget` | `{"axis": "positive"\|"negative"\|"repeats", "min"?, "max"?, "decision"?}` |
| `conversations_gossip` | `{"types"?, "max_age"?}` untold village gossip check |
| `conversations_weather` | `{"is": "clear" \| "rain" \| "storm"}` |
| `conversations_season` | `{"is": "spring" \| "summer" \| "autumn" \| "winter"}` |
| `conversations_holiday` | `{"is": "spring_bloom" \| "midsummer" \| "harvest_festival" \| "midwinter" \| "none"}` |
| `conversations_profile` | Living Histories identity token or `has_former_profession` |
| `conversations_context` | Reads any context field (`field`, `is`/`any_of`/`has`/`min`/`max`, `not`, required `unknown` policy) |
| `conversations_episode` | `{kind, state?, overdue?, min_salience?, not?}` |
| `conversations_thread` | `{template, status?, ready?, not?}` |
| `conversations_commitment` | `{id, state?, due?, not?}` |
| `conversations_claim` | `{type, is?, disputed?, not?}` |
| `conversations_opinion` / `conversations_role` | Neighbor opinions and observed social roles |
| `conversations_culture` | `{token?, family?, stance?, not?}` |
| `conversations_recent` | `{level: "scene"\|"subject"\|"shape"\|"topic", id, within_days, not?}` |
| `conversations_exchange` | `{subject?, stance?, outcome?, within_days?, not?}` remembered decisions |
| `conversations_scene` | `{is, not?}` matches frozen scene plan |
| `conversations_quest_available` / `_active` / `_ready` / `_completed` | **MCA: Quests** gates (`_completed` supports optional `"quest"` ID filter) |
| `conversations_reputation` / `_incident` / `_profile` | **MCA: Reputation** standing, incident, and `0.6.0+` facet gates |
| `conversations_kingdom` / `conversations_realm` | **MCA: Kingdoms** gates (`subject`, `include`, `exclude`, `when_unknown`, `standing`, `realm` actions/roles/court/favour) |
| `conversations_crime_wanted` / `_band` / `_jailed` / `_heat` | **MCA: Crime** legal state gates |
| `conversations_townstead` / `_available` / `_tags` / `_spirit` / `_skill` | **Townstead** state, capabilities, tags, spirit, and skill gates |
| `conversations_mobcompat` | **MCA: Mob Compatibility** species, sub-role, standing, and surrender/redemption gates |
| `conversations_heartstead_need` / `_mood` / `_activity` / `_social` / `_business` / `_pet_zoo` / `_settlement` / `_quest` / `_rpg` / `_capability` | **Heartstead (`pueblovivo`)** 10 state and capability gates |
| `conversations_vampirism` / `conversations_werewolves` | **Vampirism** and **Werewolves** faction/form state gates |
| `conversations_romantic_state` | **MCA: Romantic Expansion** engagement/wedding/umbrella/confidant state gates |
| `conversations_social_expansion` | **MCA Social Expansion** contact, completed-exchange, tension, and favorite-discovery gates |

### Registered dialogue actions

| Action | Purpose |
|---|---|
| `conversations_say` | Speaks `dialogue.<phrase>` with `vars` and/or `slots` (`%2$s`, `%3$s`, ...) |
| `conversations_record` | Writes one or an array of `LongTermMemory` flags (`{id, var?, time?}`) |
| `conversations_session` | `op`: `begin`, `branch`, `turn` (`beat`), `end` |
| `conversations_affection_apply` | Guarded heart delta (`decision`, `delta`, `budget`, `policy`) |
| `conversations_disposition_apply` | Guarded axis deltas (`topic`, `deltas`) |
| `conversations_progress_apply` | `arc` (`advance`/`regress`/`hold`), `milestone`, `exclusive` |
| `conversations_gossip_say` | Speaks and marks next matching gossip event (`types`, `max_age`, `phrase_prefix`) |
| `conversations_episode` / `_thread` / `_commitment` / `_claim` / `_opinion` / `_role` | Mutates Living Histories templates |
| `conversations_expression` | Requests a `1.8.3+` native gesture (`"<semantic>"`, `"<ns:profile>"`, or object) on reply delivery |
| `conversations_open_attention` | Opens the villager's current attention route |
| `conversations_townstead_react` | Queues a heart-neutral Townstead reaction (delegated to native gesture if private or unavailable) |
| `conversations_quest_open` | Opens or accepts an MCA: Quests quest |
| `conversations_reputation_signal` | Records a deduplicated deed/apology in MCA: Reputation |
| `conversations_civic` / `conversations_realm` | Requests **MCA: Kingdoms** guild introductions/commissions or realm court actions |
| `conversations_mobcompat_redeem` | Triggers atomic in-dialogue surrender redemption for an eligible MobCompat character |
| `conversations_heartstead_action` / `_moodlet` / `_order` / `_react` / `_reconcile` | Bounded **Heartstead** social actions, moodlet writebacks, orders, reactions, and reconciliations |
| `conversations_romantic_record` | Records server-validated private **Romantic Expansion** confidant disclosures and follow-up flags |
| `conversations_social_expansion_action` | Delegates **Social Expansion** exchange continuations, face-to-face apologies/reconciliations, or contact opens |

---

## Resource-pack emotion profiles & sidecars (`2.0.1+`)

Client resource packs can restyle any built-in emotion (`normal`, `happy`, `angry`, `sad`, `scared`, `whisper`, `yell`, `frozen`, `burning`, `nervous`, `flirty`, `mysterious`, `drunk`, `sleepy`, `excited`), register custom `<emotion>` tags or aliases, and layer per-locale emotion sidecars without recompiling JSON packs. Reload anytime with `F3 + T`.

### 1. Emotion profiles (`assets/<namespace>/emotion_profiles/*.json`)

Built-in defaults live in `assets/mcaconversations/emotion_profiles/defaults.json`. Files in any resource pack namespace under `emotion_profiles/*.json` merge in stack order, preserving omitted fields:

```json
{
  "schema_version": 1,
  "profiles": {
    "happy": {
      "speed": 6.0
    },
    "reverent": {
      "color": "#553388",
      "italic": true,
      "animation": "sway",
      "amplitude_x": 0.35,
      "amplitude_y": 0.45,
      "speed": 2.1,
      "phase_step": 0.55,
      "pulse_strength": 0.08,
      "typewriter_speed": 0.90,
      "punctuation_pause": 1.25,
      "jitter_variance": 0.03,
      "duration_seconds": 6.0,
      "aliases": ["solemn"]
    }
  },
  "aliases": {
    "furious": "angry"
  }
}
```

- **Colors & Accessibility**: Provide separate `dark_color` (charcoal/slate cards and chat) and `light_color` (warm parchment and spoken-line bubbles), OR provide a single `color` hex (`"#RRGGBB"`) and `EmotionProfileRegistry` will automatically adapt lightness to meet WCAG AA contrast (`>= 4.5:1`) on both surfaces.
- **Animation kinds**: `none`, `wave`, `bounce`, `shake`, `tremble`, `impact`, `droop`, `shiver`, `flicker`, `sway`, `hush` (motion amplitudes are strictly clamped and automatically obey `MotionMode.REDUCED` / `FULL` / `OFF`).
- **Typography flags**: nullable `bold`, `italic`, `underlined`, plus `alpha` (`0.35`–`1.0`) and `scale` (`0.85`–`1.15`).

### 2. Optional locale sidecars (`assets/mcaconversations/dialogue_emotions/<locale>.json`)

Sidecars map translation keys to emotion-tagged strings while leaving canonical `lang/*.json` files clean (for external tools and Townstead voice compatibility). Any tagged string must strip back identically to the active translated plain text.
