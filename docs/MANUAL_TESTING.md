# Manual Testing Procedures — MCA: Conversations 2.0.0

1. **First Meeting & Identity Stability**:
   - Locate two MCA villagers of the same profession; speak with both and run `/conversations social20 inspect` beside each. Confirm distinct v2 hobbies, personality vectors, and initial ambitions while native MCA names/ages/professions match.
2. **Multi-Turn Dialogue & Attitude Continuity**:
   - Open an ordinary interaction (`CINEMATIC` mode), navigate through branching nodes, verify no repeated initial greeting mid-conversation, close via `Esc` or terminal response, and confirm camera + mouse cursor + villager walking restore immediately.
3. **Cinematic Camera Wall Clipping & Yield Check**:
   - Stand against a wall and converse with a villager; confirm the camera pulls inward cleanly without seeing inside solid blocks. Switch `motionMode = OFF` or open Townstead's RPG screen (when installed) and verify immediate camera yield.
4. **Social Journal Privacy & Invitations (`J`)**:
   - Press `J` before speaking deeply with a villager; verify no hidden personality numbers, private secrets, or undisclosed ambitions appear.
   - Accept, postpone, and decline test invitations via the Invitations tab; verify zero negative heart/resentment change after declining a casual invitation.
5. **Group Conversations & Interruptions**:
   - Engage nearby friends and initiate a small group turn; verify attacker interruption or walking beyond `immediateCloseDistance` terminates cleanly and releases villager holds.
6. **Multiplayer & Permissions**:
   - Verify a non-op player can run `/conversations journal` and use their own journal UI, whereas `/conversations social20 *` requires permission level 2.
7. **Upgrade Compatibility & Optional Mods**:
   - Boot a 1.8.7 world under 2.0.0 with only MCA Reborn installed; run `/conversations social20 migrate` and `/conversations social20 integrations` and confirm clean migration, honest `ABSENT`/`CONTRACT_ONLY` statuses, and intact conversation history.
