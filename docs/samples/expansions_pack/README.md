# Sample Datapack: Romantic & Social Expansion Integration

This runnable sample pack demonstrates safe, reload-tolerant custom content for **MCA: Conversations 2.0.3**:

1. `data/mcaconversations/social_dialogues/99_expansions_sample.json` — Optional Social 2.0 exchanges gated by `"required_integrations"` (`"romantic_expansion"` and `"social_expansion"`), degrading cleanly to no-ops if either mod is absent or disabled in config.
2. `data/expansions_sample/dialogues/expansions_sample_gate.json` — Parse-safe MCA dialogue answers gated by `conversations_romantic_state` and `conversations_social_expansion` with server-validated `conversations_romantic_record` / `conversations_social_expansion_action` callbacks and proper `next -> say` ordering.
3. `assets/expansions_sample/lang/en_us.json` — Corresponding sample strings.

Note on pack formats: adjust `pack_format` to `48` on Minecraft 1.21.1 / NeoForge (or install only the `data/` folder inside your world's `datapacks/` directory).
