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

During server startup and `/reload`, `ContentStaging.socialDialogues` runs `SocialDialogueCatalog.parseAndValidate`:
- Rejects malformed section/entry types (`section_wrong_shape`, `entry_not_an_object`).
- Rejects missing translation keys or missing `entry_node` (`missing_phrase`, `missing_response_label`, `missing_entry_node`).
- Validates every `next` node target (`missing_node_reference`) and runs DFS 3-color cycle detection (`cyclic_node_reference`), cleanly refusing corrupt graphs without breaking valid packs.

## Built-In 2.0.0 Social Dialogues & Sample Packs

- **Built-in Content (`data/mcaconversations/social_dialogues/`)**: Modular JSON packs (`01`..`06` core, `07`..`08` Runecraft/succession, plus optional `09_mobcompat_species.json` and `10_mobcompat_surrender_redemption.json` for `MCA: Mob Compatibility`) across `en_us`, `pt_br`, and `pt_pt` with zero placeholder errors or untranslated keys.
- **Topic Catalog MobCompat Gates (`conversation_catalog/topics.json`)**: Topics may declare `"mobcompat_species"` and/or `"mobcompat_surrender_state"` arrays (`calmly_surrendered`, `surrendered`, `retaliating`, `redeemed`, `ever_surrendered`, `betrayed`, `triggered_by_player`, `none`), evaluated by `TopicGate` and emitted by `TopicPackCompiler`.
- **Worked Examples (`datapack_samples/`)**:
  - `12-social-everyday-life`: Hobby-gated stargazing conversation.
  - `13-branching-relationship-arc`: Respect/familiarity-gated mentorship branching arc.
  - `14-shared-activity-and-invitations`: Fishing activity invitation and non-punitive postpone choice.
  - `15-ecosystem-integration-hooks`: Safely gated `required_integrations` topic for optional MCA: Kingdoms installations.
