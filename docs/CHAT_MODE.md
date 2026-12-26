# Chat mode and living villages

**Chat Mode** lets you talk to MCA villagers by simply typing in Minecraft's normal chat box. There is no AI or external server — matching is completely local, deterministic, accent- and typo-tolerant (`en_us`, `pt_br`, and `pt_pt`), and driven by datapack intent files (`chat_intents/`), routing directly into the **exact same dialogue engine** as the GUI.

![Ambient Chat Mode topic selector asking Akaki about weather, local gossip, food, and recent events](/screenshots/docs/mca-conversations/chat-mode-topic-prompts.webp "Typed Chat Mode prompts and numbered replies running through the same dialogue and relationship engine as the GUI.")

---

## Talking to villagers in chat

You can address villagers in four ways:

1. **By name** (with fuzzy typo tolerance):
   `Hey Coralia! How's your day going?` or `Hanna, what do you think of this weather?`
   Addressed messages reach out to `chatModeAddressedRadius` (**24.0 blocks** by default).
2. **By looking at them**:
   Look toward a villager within `chatModeLookConeDegrees` (**25.0°** half-angle) and type a question or reply.
3. **Sticky conversation partner**:
   After a villager replies to you, they stay your default target for `chatModeStickinessTicks` (**600 ticks / 30 seconds**, refreshed on each exchange), so you do not have to repeat their name on follow-ups.
4. **Ambient questions in the village**:
   Messages that clearly match a topic without naming or looking at anyone (such as `How is everyone doing?`) can be answered by up to `chatModeMaxResponders` (**2** by default) villagers within `chatModeRadius` (**12.0 blocks**), using the stricter `chatModeAmbientMinScore` (`0.75`) so casual player-to-player chatter rarely triggers accidental villager replies.

> [!NOTE]
> MCA: Conversations' Chat Mode is separate from MCA Reborn's built-in online AI chat. Your server's `enableChatMode` toggle controls this mod's deterministic chat frontend independently of `hubEntryMode`.

### Multi-turn replies, quick-reply shortcuts, and governance turns

When a topic opens a decision in Chat Mode, the villager sends their line followed by a numbered list of possible responses:

- Reply in your own natural phrasing (for example, `You could face it — I'd stand with you.`), **or**
- Click a quick-reply line in chat, **or**
- Type the bare number (such as `2`, or `1`–`99` for **MCA: Kingdoms `0.6.0+` / `0.6.2+`** private governance options), **or**
- Press **`T`** to open an empty chat box and press **`1`–`9`** directly without sending the digit as a chat message (controlled by client setting `chatNumericShortcuts`).

While you are mid-decision on a topic, unrelated small talk is guarded so an idle remark is not accidentally treated as a topic reply. For **MCA: Kingdoms `0.6.0+` / `0.6.2+`** conversational governance (`DynamicAudienceChatRouter`, including Espionage in `0.6.2+`), addressed private EN/PT phrases open governance views, while committing an action always requires typing the exact standalone option number (`1`–`99`) — bare `"yes"`, `"ok"`, or `"sim"` never commits a decree or action.

---

## Living village behaviors

When Chat Mode and its companion features are active, villages feel present without getting in the way:

- **Approach greetings (`GreetOnApproach`)**: Passing within range of a villager gives a personality-weighted daily chance (`chatModeGreetChance = 0.35`, higher for outgoing personalities, lower for reserved ones, and scaled by your relationship band — friends greet more often than strangers), prioritizing any genuine actionable initiative (`InitiativePlanner`). Each villager greets you at most once per day, a shared player cooldown (`ambientPlayerCooldownTicks = 200` / 10s; `initiativeCooldownTicks = 300` / 15s for initiatives) prevents an entire town square from shouting at once, and passing hellos never hold a villager in place.
- **Typing attention (`chatModeTypingAttention`)**: Opening the chat screen sends a lightweight client signal so nearby villagers pause and turn to look at you expectantly.
- **Conversation holds (`chatModeAttentionTicks`)**: A villager actively conversing with you stays put and faces you for 30 seconds (`600` ticks) after the last line, unless danger breaks out or they are on a Townstead work shift (with `scheduleRespectEnabled = true`, working villagers stay on task or put off long talks in chat).
- **Humanized reply pacing (`chatModeReplyDelayTicks`)**: Replies arrive after a short delay (`15` ticks base, scaled slightly by line length) rather than instantaneously on the same tick as your message.
- **Boundaries and insults**:
  - Say **`bye`** or **`goodbye`** to wrap up the exchange politely.
  - Say **`never mind`** to drop the current topic.
  - Say **`stop talking`** to mute that specific villager for `chatModeMuteTicks` (**6000 ticks / 5 minutes**).
  - Direct insults (`chatModeInsultDetection = true`) earn an in-character rebuke and leave the villager **annoyed** (`ANNOYED` mood) — chat itself is never censored.
- **Hostile mob & Townstead character exclusion (`1.8.5+` / `2.0.4+`)**: When **MCA: Mob Compatibility `0.3.4+`** is installed, disguised hostile persons such as Pillagers, Witches, and Illagers (`mcamobcompat_hostile`) and excluded non-NPC entities never greet, answer in chat, glance when you type, spread rumours, or show attention signals. Likewise, Townstead Personas, active story participants, transformed werewolves, and costume hosts stay quiet in generic Chat Mode.

---

## Group conversations and interjections (`[group]` & `GroupConversationManager`)

MCA: Conversations supports two complementary group-dialogue layers:

1. **Legacy Chat-Mode Interjections (`[group]`)**: Controlled by `[group] enabled = false` (off by default) and `maxSpeakers = 3` (`2`–`3`) in `mcaconversations-common.toml`. When enabled in Chat Mode, a second or third nearby villager may chime in with a contracted interjection that must answer the line just spoken and rest on a footing that villager actually holds:
   1. Corroborate a public fact they also know
   2. Differ politely about a personal preference
   3. Add a detail only someone in the same trade would know
   4. Remember a shared family event differently
   5. Remind the first speaker that a private detail is not theirs to tell
2. **2.0.0 Bounded Multi-Participant Sessions (`GroupConversationManager`)**: Enabled by `[social20] enableGroupConversations = true` in `<world>/serverconfig/mcaconversations-server.toml`, supporting up to **`4` NPCs** and **`4` players** per session (`SocialBudgets.GROUP_MAX_NPCS` / `GROUP_MAX_PLAYERS`). Sessions track explicit public vs. `privateSession` privacy boundaries (uninvited players cannot join private groups), support real NPC-to-NPC conversational turns (`recordTurn`) whose tone reflects the pair's sparse `NpcRelationEdge` (`tense_rival`, `warm_friend`, `collegial`, or `polite_neutral`), and tear down cleanly via `leaveOrRemove` when any villager dies or a player disconnects. See [Architecture (2.0.0)](ARCHITECTURE.md) for lifecycle details.

---

## Public replies, local chat, TTS, and per-player controls

- **Public vs. private replies (`chatModePublicReplies = true`)**: By default, ordinary villager chat replies are shown to nearby players within the addressed radius (everyone in range sees the exact same chosen wording, provided Townstead surname masking leaves it public-safe). Deep confidant/private exchanges and Kingdoms governance turns remain whisper-only to the speaking player.
- **Heart-change indicators (`chatModeShowHeartChanges = true`)**: Shows a subtle `(+2 ♥)` style suffix (or action-bar overlay when spoken-line bubbles are active) to the speaking player when a conversation reply moves hearts.
- **Experimental proximity chat (`chatModeLocalChat = false`)**: Off by default. When enabled, opted-in players' chat messages are cancelled from global chat and rebroadcast only within `chatModeAddressedRadius` as unsigned system text (note the chat-signing/moderation implications on public servers).
- **Client TTS handoff (`chatModeSpeech = false`)**: Off by default in `mcaconversations-client.toml`. When enabled, chat-mode villager lines (and overheard public replies) are passed once each to MCA's online text-to-speech backend. Note that MCA Voices resource packs have no voice recordings for custom Conversations lines, so only online TTS speaks them.
- **Spoken-line bubbles (`spokenLineBubbles = true`)**: Enabled by default in `mcaconversations-client.toml` (`2.0.3+`). Intercepts MCA villager messages from MCA: Conversations, MCA Reborn, Townstead, Heartstead, and other MCA add-ons into overhead speech bubbles (`spokenLineTicks = 120` / 6s base, range `40`–`400`, scaling slightly for longer replies) and keeps them out of chat, while preserving interactive Chat Mode options in chat and showing heart-change deltas on the action bar.

### Per-player toggle

Any player can opt out of or back into Chat Mode without op permissions (and can also toggle personal **Quiet Nights** inside the Social Journal `J`):

```text
/conversations chat off
/conversations chat on
/conversations chat status
```
