# FAQ and troubleshooting

## Gameplay questions

**Does MCA: Conversations use AI or send anything to external servers?**
No. All dialogue selection, chat-mode intent matching, villager identities, and living histories run deterministically inside Minecraft from local datapack JSON. (The only exception is if you deliberately enable MCA Reborn's own online TTS alongside `chatModeSpeech = true`.)

**What is the difference between `hubEntryMode` and `enableChatMode`?**
- `hubEntryMode` (`ADDITIVE` / `REPLACE` / `HIDDEN`) only controls the button on MCA's interaction GUI (`Let's have a proper chat` vs MCA's `Chat` button).
- `enableChatMode` controls whether villagers respond when you type in the normal Minecraft chat bar (`Hey Coralia! How's your day going?`). They are completely independent.

**Does this mod override MCA Reborn's built-in AI chat?**
No. MCA's AI chat does not pass through MCA's `Dialogues` registry, so none of `hubEntryMode`'s settings touch it.

**Why does a villager with 80+ hearts still treat me like an acquaintance or stranger?**
Since `1.8.0` (Forge/NeoForge), friendship bands require **separate in-game days** of real conversation and accumulated **familiarity**, not just gifts/hearts (`2` days + `8` familiarity for `acquaintance`; `4` days + `60` hearts + `20` familiarity for `friend`; `8` days + `80` hearts + `40` familiarity + trust margin for `confidant`). Run `/conversations social inspect` near the villager (requires op level 2) to see the exact numbers.

**Why did a topic disappear from a villager's menu after I talked about it?**
`hideExhaustedTopics` is `true` by default on `1.7.0+` servers. Once you finish a non-repeatable topic with a villager (receiving at least one real reply and leaving via dialogue), that villager stops listing it for you so fresh topics stay easy to find. `repeatable` topics (like `day`, `weather`, `news`, `standing`, `work_offer`, `checkin`) never hide, and other villagers still offer the topic.

**Why can't I reroll a failed dialogue check by closing and reopening the menu?**
Check rolls are deterministically seeded per villager, player, check ID, arc stage, and half-day time bucket. Come back on a later day or raise your trust, warmth, or hearts first.

**Why do I see cinematic camera framing or a different card style?**
Since `2.0.0`, new installations default to `dialogueMenuStyle = "CINEMATIC"` (smooth over-the-shoulder speaker framing via `ConversationCameraController`, wall-collision pull-in, and automatic yielding to Townstead RPG screens and `MotionMode.OFF`) alongside `motionMode = "REDUCED"`. Press **`P`** while in any conversation card (or edit `config/mcaconversations-client.toml`) to switch anytime between **`CINEMATIC`**, **`Current`** (`RESPONSIVE`, with speaker portrait), **`Minimal`** (`MINIMAL`, flat panel), or **`Original MCA`** (`MCA_ORIGINAL`), or disable camera framing independently via `[camera] cinematicCameraEnabled = false`.

**Pressing `J` opens MCA: Quests instead of the Social Journal (or vice versa).**
Both **MCA: Conversations `2.0.0+`** (`key.mcaconversations.open_journal`) and **MCA: Quests** bind **`J`** by default. Open Options → Controls → Key Binds and rebind whichever shortcut you prefer, or use `/conversations journal` in chat.

**Why doesn't the Social Journal show relationship scores, personality traits, or hidden hobbies?**
The Social Journal is intentionally restrained: relationships appear in natural prose (*Acquaintance*, *Friend*, *Trusted Confidant*, *Mentor*) rather than numeric meters, and a villager's card only displays personal interests, hobbies, or ambitions they actually chose to share with you (`SocialJournalService.recordDisclosure`).

**Do villagers get upset if I decline or postpone an invitation?**
No. Declining (`DECLINED`) or postponing (`POSTPONED`, `+2` days / `+48,000` ticks) a casual invitation imposes **zero** relationship penalty, and unaccepted invitations that expire (`EXPIRED`) carry no penalty either. Only explicitly accepting a `strictCommitment` invitation and then cancelling inside its window (`-0.02F` reliability) or missing it (`-0.04F` reliability, `MISSED_STRICT`) applies a small reliability nudge.

**Why don't Townstead villagers use the `P` card settings?**
When **Townstead** is installed, `[display] overrideTownsteadDialogueGui` defaults to **`true`**, giving MCA: Conversations' `CINEMATIC` card priority over Townstead's RPG dialogue screen (without modifying `townstead-client.toml`; `CostumeTalk` stays intact) so `P` settings apply normally. If you set `overrideTownsteadDialogueGui = false` in `mcaconversations-client.toml`, Townstead renders its own RPG dialogue screen instead and Conversations' `P` settings govern Conversations' own card only (while `numberedResponses` and `numericResponseShortcuts` carry over to Townstead `0.8.0+`).

---

## Chat mode, gestures, and bubbles

**Villagers ignore my typed chat messages.**
Check these in order:
1. Run `/conversations chat status` to confirm both the server (`enableChatMode`) and your personal toggle (`/conversations chat on`) are enabled.
2. Make sure you are within `chatModeAddressedRadius` (`24` blocks) when naming or looking at a villager, or `chatModeRadius` (`12` blocks) for unaddressed messages.
3. Make sure you didn't tell that villager `"stop talking"` (which mutes them for `6000` ticks / 5 minutes) and that they aren't busy on a Townstead work shift or sleeping/fighting.
4. Test phrase scoring directly as an op with `/conversations chat debug <your message>`.
5. If **MCA: Mob Compatibility `0.3.4+`** is installed, Pillagers, Witches, and Illagers (`mcamobcompat_hostile`) are intentionally excluded from conversation.

**Why didn't global chat show my message after enabling `chatModeLocalChat`?**
`chatModeLocalChat` is an **experimental** proximity-chat option (`false` by default). When enabled, opted-in players' chat messages are cancelled globally and rebroadcast only within `chatModeAddressedRadius` as unsigned system text. Leave it `false` unless you specifically want local proximity chat.

**Why aren't villager gestures or overhead bubbles showing up?**
- Check your version: gestures and attention bubbles were added in **`1.8.3`** (Forge `1.20.1` and NeoForge `1.21.1`). They are not in Fabric `1.20.1` (`1.2.1`) or Fabric `26.2` (`1.6.4`).
- On `1.8.3+`, check `[expressions] enabled` and `[attention] enabled` in `config/mcaconversations-common.toml`, and check `villagerGestures` / `attentionBubbles` / `mutedCategories` in `P` settings or `config/mcaconversations-client.toml`. If `motionMode = "OFF"` and `villagerGestures = "FOLLOW_MOTION"`, gestures are disabled.
- Run `/conversations expressions status`, `/conversations attention inspect` (op), and `/conversations client diagnose` (client) to see exact gate reasons.

**Why aren't villagers waving or clapping back when I use Emotecraft?**
1. `[expressions] playerEmoteResponses` is `false` by default in `config/mcaconversations-common.toml`.
2. **Emotecraft must be installed on the server** (client-only Emotecraft is not enough).
3. The villager must be an `acquaintance` or closer (not a stranger or in a quarrel), within `8` blocks (`playerEmoteRadius`), able to see you, idle, and the emote UUID must match a `player_emote_observed` rule (built-in *Waving* and *Clap* ship out of the box).

---

## Setup, crashes, and pack issues

**Startup crashes in Mixin on Forge 1.20.1 with MCA `7.7.0-beta.1`.**
MCA Reborn `7.7.0-beta.1` ships a broken `forge-mca.refmap.json` upstream and crashes with or without MCA: Conversations. Update MCA Reborn to **`7.7.0-beta.2` or newer** (or use `7.6.20`–`7.6.26`).

**Mod complains about Architectury API or Forge Config API Port.**
- **Forge 1.20.1**: Architectury API is only needed if you run **MCA `7.6.x`** (MCA `7.7+` dropped it). MCA: Conversations itself does not use Architectury.
- **NeoForge 1.21.1**: Architectury is not used.
- **Fabric (`1.20.1` and `26.2`)**: **Forge Config API Port** is a hard requirement because MCA: Conversations uses its TOML config spec on Fabric. On Fabric `1.20.1`, stick to MCA `7.6.20` + Architectury API (MCA `7.7.0-beta.2` uses `ClassTweaker v1` which Fabric Loader `0.16.14` cannot load).

**Multiplayer kicks me with a protocol mismatch.**
Client and server must run matching network protocols:
- Forge `1.20.1` `2.0.4+` & NeoForge `1.21.1` `2.0.4+` → **protocol `10`**
- Forge `1.20.1` `2.0.3` & NeoForge `1.21.1` `2.0.3` → **protocol `8`/`9`**
- Forge `1.20.1` `2.0.0`–`2.0.2` & NeoForge `1.21.1` `2.0.0`–`2.0.2` → **protocol `7`**
- Forge `1.20.1` `1.8.3`–`1.8.7` & NeoForge `1.21.1` `1.8.3`–`1.8.7` → **protocol `6`**
- Fabric `26.2` `1.6.4` → **protocol `3`** (cannot connect to Forge/NeoForge)
- Fabric `1.20.1` `1.2.1` → **protocol `1`**

**A broken custom datapack failed validation on startup.**
Since `2.0.0`, `[dynamic] firstLoadGracefulFallback = true` (default) quarantines offending external datapacks on initial server startup so the bundled content and remaining valid packs still load cleanly with a clear error log naming the quarantined pack. If you set `firstLoadGracefulFallback = false`, a malformed strict section during **initial server startup** withholds Conversations' own topics until fixed and `/reload` succeeds. Subsequent `/reload` failures always retain the last valid bundle safely, and broken entries in the three cosmetic sections (`conversation_expressions`, `conversation_expression_profiles`, `conversation_attention`) are simply skipped without breaking dialogue.

---

## Bug-report checklist

When reporting an issue, please include:

1. **Versions & loader**: Minecraft version, loader (Forge / NeoForge / Fabric), MCA: Conversations version, MCA Reborn version, and any optional mods installed (Heartstead `pueblovivo`, Townstead, Quests, Reputation, Kingdoms, Capitals, Crime, Mob Compatibility, Emotecraft, Serene Seasons).
2. **Client diagnostics** (if UI, speech, gestures, or bubbles are involved): output of `/conversations client diagnose` (and `/conversations client speech-trace on` if reporting a speech/TTS mismatch).
3. **Server/dialogue state** (if a topic, greeting, or chat line misbehaved):
   - `/conversations context snapshot`
   - `/conversations chat debug <message>` or `/conversations chat debug-ask <question> <answer>`
   - `/conversations social inspect` / `/conversations scene plan` / `/conversations compat townstead status` / `/conversations compat heartstead status` / `/conversations expressions status` / `/conversations attention inspect` (whichever applies)
4. **`logs/latest.log`** (client and server if multiplayer).
