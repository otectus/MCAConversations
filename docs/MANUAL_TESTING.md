# Manual Testing Procedures — MCA: Conversations 2.1.2

## Core Dialogue & Social World

1. **First Meeting & Identity Stability**:
   - Locate two MCA villagers of the same profession; speak with both and run `/conversations social20 inspect` beside each. Confirm distinct v2 hobbies, personality vectors, and initial ambitions while native MCA names/ages/professions match.
2. **Multi-Turn Dialogue & Attitude Continuity**:
   - Open an ordinary interaction (`CINEMATIC` mode), navigate through branching nodes, verify no repeated initial greeting mid-conversation, close via `Esc` or terminal response, and confirm camera + mouse cursor + villager walking restore immediately.
3. **Cinematic Camera Wall Clipping & Yield Check**:
   - Stand against a wall and converse with a villager; confirm the camera pulls inward cleanly without seeing inside solid blocks. Switch `motionMode = OFF` or open Townstead's RPG screen (when installed) and verify immediate camera yield.
4. **Social Journal Privacy, Clarity & Pagination (`J`, `J01`–`J02`)**:
   - Press `J` before speaking deeply with a villager; verify no hidden personality numbers, private secrets, or undisclosed ambitions appear.
   - On NeoForge `1.21.1`, confirm the Social Journal panel and text render sharp and unblurred above the blurred world background (`J01`).
   - Accept, postpone, and decline test invitations via the Invitations tab; verify zero negative heart/resentment change after declining a casual invitation, and confirm Prev/Next pagination works across **People**, **Invitations**, and **Letters** while preserving the current page across actions and showing a `Switching page...` indicator during fetches (`J02`).
   - Run `/conversations journal inspect` and confirm notes/invitations/letters page counts and `wireBytes <= 24576`.
5. **Group Conversations & Interruptions**:
   - Engage nearby friends and initiate a small group turn; verify attacker interruption or walking beyond `immediateCloseDistance` terminates cleanly and releases villager holds.
6. **Multiplayer & Permissions**:
   - Verify a non-op player can run `/conversations journal` and use their own journal UI, whereas `/conversations social20 *` requires permission level 2. Verify protocol `13` mismatch cleanly refuses mismatched `2.1.0`/`2.1.2` pairs.
7. **Upgrade Compatibility & Optional Mods**:
   - Boot an existing save with only MCA Reborn installed; run `/conversations social20 migrate` and `/conversations social20 integrations` and confirm clean migration, honest `ABSENT`/`CONTRACT_ONLY` statuses, and intact conversation history.

## 2.1.2 Townstead, MCA Reborn & Kingdoms Regression Checks (`C01`–`C07`)

8. **Talk Ownership, No First-Frame Flash & Held-Input Release (`C01`, `C04`)**:
   - With Townstead `0.8.2` installed, test both `[display] overrideTownsteadDialogueGui = true` (`MCA: Conversations`) and `false` (`Townstead RPG`) on an ordinary villager, a Persona, a story giver, and a `CostumeTalk` host. Confirm zero first-frame Conversations flicker on Townstead-owned villagers, clean HUD/camera restoration, and no accidental auto-selection when holding right-click or `R` while opening.
   - On Townstead `0.7.6` (with Patchouli), verify `MCA: Conversations` mode opens Conversations cleanly (`InteractScreenLegacyTalkMixin`) and `Townstead RPG` mode opens Townstead's `RpgDialogueScreen`.
   - Confirm Sneak + right-click on a Vampirism/Werewolves native NPC still respects `MobInteractMixin`'s Shift guard.
9. **Scoped Route Grants & Revocation (`C02`)**:
   - Rapidly open Villager A -> Villager B -> Villager A, and reopen the same villager after switching ownership or changing dimensions; confirm `/conversations client diagnose` shows clean `openToken` / `highWater` state and stale grants never leak.
10. **`RpgDialogueScreen` Input, Numbering Scope & Pre-Existing `F1` (`C03`)**:
    - Press `F1` to hide the HUD, open and close Townstead's `RpgDialogueScreen`, and verify `F1` remains hidden (and when HUD was visible before opening, HUD restores cleanly).
    - Open Townstead's `DialogueLog` (`L`) or an edit box inside `RpgDialogueScreen` and press digits `1`–`9`; confirm choices are NOT selected behind the overlay.
    - Verify `numberedResponses = false` does NOT suppress Townstead's default choice numbering on native Persona/story screens.
11. **Child Screen Restoration (`C05`)**:
    - Open a Townstead child screen (e.g., Career Tree) from `CINEMATIC` dialogue and close it with `Esc`; confirm return to the active villager if still alive/in-range/generic, and confirm no restoration occurs if the villager moved out of range, died, switched route, or another screen opened.
12. **Native MCA Failure Safety & Kingdoms Specialist Handoff (`C06`, `C07`)**:
    - With MCA: Kingdoms `0.6.0+`, switch governance categories, enter inline input, open Task Hub / War Room via specialist handoff, and return; confirm no stale pages persist across disconnect/rejoin and specialist screens do not open twice.
13. **Client Trace Diagnostics**:
    - Run `/conversations client trace on`, converse with a villager, run `/conversations client trace dump` and `/conversations client diagnose`, and confirm zero villager/player names or dialogue text appear in the trace.

## 2.1.4 Opening a conversation

Automated in packaged clients, on either loader (`tools/interaction/runtime.gradle` builds the harness jar with `interactionRuntimeJar`):

```bash
python3 tools/interaction/run_client.py ... --mod <Conversations jar> --mod <MCA jar> --mod <harness jar> --property interaction.talk=true
```

- `interaction.talk=true` covers ordinary opens, the hub and three topics, MCA's own replies, a tired villager, a stalled server, missing and failing dialogue data, a menu without a Talk button, `/reload` and forged answers. With MCA: Mob Compatibility installed it also covers a character who refuses to talk. The results are in `TALK_REPORT.txt`.
- Add `interaction.talkStyles=true` for the other dialogue styles, for `cinematicAutoOpenDialogue = false` and for `keepDialogueGuiOpen = false`.
- `--connect host:port` joins a server instead. Run two clients whose players are operators, the second with `--player` and `interaction.second=true`.
- `interaction.captureOnly=true` records the results of an older release without failing on them.
