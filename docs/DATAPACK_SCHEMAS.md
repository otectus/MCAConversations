# Datapack Schemas & Content Authoring — MCA: Conversations 2.0.0

## Bundled Draft-2020-12 JSON Schemas

All 6 formal JSON Schemas ship under `data/mcaconversations/schemas/`:
1. `social_dialogue.schema.json`: Schema for `data/<ns>/social_dialogues/*.json` multi-turn branching social conversations (`topics` map -> `domain`, `schema_version`, `weight`, `cooldown_days`, `entry_node`, `conditions`, `nodes`).
2. `identity_tokens.schema.json`: Schema for `data/<ns>/identity_tokens/*.json` including 2.0 `hobby` family tokens and `aliases`.
3. `invitation_type.schema.json`: Metadata schema for custom `InvitationTypeProvider` kinds.
4. `social_activity.schema.json`: Metadata schema for shared activity & social game definitions.
5. `correspondence_template.schema.json`: Template contract for distant correspondence localization keys and absence thresholds.
6. `pack_policy.schema.json`: External pack social tuning overrides (`PackPolicyProvider` contract).

## Reload Safety & Validation Guarantees

The server checks each social dialogue file on startup and `/reload`. A file must contain a nonempty `topics` object and may specify `schema_version` (1 or 2). Use the shipped schema for field names and types. Unknown fields, duplicate JSON keys, duplicate topic or response IDs, reserved navigation IDs, unknown emotions or memories, cycles and missing node targets are errors. Correct the path in the diagnostic and reload again. A failed dialogue replacement keeps the last published content and open sessions.

Use lowercase IDs matching `[a-z0-9_./-]+` with at most 64 characters. Translation keys, including the generated domain key, must fit 128 UTF-16 units. A social topic may have 1–32 nodes and up to 8 responses per node, with at most 16 context variables. The native dialogue packet permits up to 32 choices. Keep each relationship delta within −1 to 1. Use `romantic` or `flirt` for a `romantic_interest` delta. The server checks eligibility on both opening and answering.

## Built-in social dialogues and sample packs

The [57 bundled topics](BRANCHING_DIALOGUE.md) span 13 packs including the Mob Compatibility, Heartstead, Romantic Expansion and Social Expansion packs. Optional topics stay gated until their integration is available.

- **Topic Catalog MobCompat Gates (`conversation_catalog/topics.json`)**: Topics may declare `"mobcompat_species"` and/or `"mobcompat_surrender_state"` arrays (`calmly_surrendered`, `surrendered`, `retaliating`, `redeemed`, `ever_surrendered`, `betrayed`, `triggered_by_player`, `none`), evaluated by `TopicGate` and emitted by `TopicPackCompiler`.
- **Worked Examples (`datapack_samples/`)**:
  - `12-social-everyday-life`: Hobby-gated stargazing conversation.
  - `13-branching-relationship-arc`: Respect/familiarity-gated mentorship branching arc.
  - `14-shared-activity-and-invitations`: Fishing activity invitation and non-punitive postpone choice.
  - `15-ecosystem-integration-hooks`: Safely gated `required_integrations` topic for optional MCA: Kingdoms installations.
