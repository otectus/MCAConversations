# Conversation Lifecycle — MCA: Conversations 2.0.0

## Session Ownership & Stability

1. **Initiation**:
   - **GUI Interaction**: Right-clicking an MCA villager opens `InteractScreen`; `InteractScreenChoiceMixin` claims client screen ownership (`ClientChoiceMessages.screenOpened`) while `McaBridge` registers the server-side `ConversationSession` handle (`ConversationPresence`) tied to a unique `ServerEpoch`.
   - **Chat Mode**: Players opt in (`/conversations chat on`) or are gently greeted via `SocialInitiativeEngine` (`GreetOnApproach` when calm, awake, idle from menus/combat/items).
   - **Group Conversations**: `GroupConversationManager` supports up to `4` NPCs and `4` players (`SocialBudgets.GROUP_MAX_NPCS` / `GROUP_MAX_PLAYERS`), distinguishing private vs public sessions.

2. **Multi-Turn Turn Context & Flow**:
   - `ConversationTurnContext` tracks the active `ConversationPhase` (`GREETING`, `INTRODUCTION`, `SMALL_TALK`, `TOPIC_DISCUSSION`, `PERSONAL`, `PROFESSIONAL`, `NEGOTIATION`, `STORYTELLING`, `HUMOR`, `CONFLICT`, `INVITATION`, `FAREWELL`), selected `PlayerAttitude` (`FRIENDLY`, `RESERVED`, `HUMOROUS`, `SYMPATHETIC`, `FORMAL`, `CURIOUS`, `CONFRONTATIONAL`), discussed topic IDs, and active node IDs.
   - `SocialDialogueCatalog` prevents mid-conversation re-greetings, supports contextual follow-ups and branching DAGs, and refuses cyclic node graphs or dangling references at reload time.
   - `InterruptedConversationCache` caches resumable conversational threads briefly when safely interrupted by distance or higher-priority NPC behavior.

3. **Context Snapshot Evaluation (`ContextSources` — 18 Sources)**:
   - Evaluated lazily on conversation start / topic evaluation (never ticked globally across idle villagers), including `SocialIdentityContextSource`, `EmotionalContextSource`, `MemoryContextSource`, `RelationshipContextSource`, `InformationContextSource`, `SocialLifeContextSource`, and `EcosystemContextSource`.

4. **Termination, Cleanup & Restoration Guarantees**:
   - **Graceful Exit**: Pressing `Esc`, clicking Leave/Done, or choosing a terminal (`"end": true`) node invokes `InteractScreenChoiceMixin#mcaconversations$releaseScreen`, clearing client choice state, notifying the server (`ConversationCloseC2S`), and releasing `ConversationCameraController.release()`.
   - **Hazardous Interruptions**: Combat attacks (`attackedBehavior` / `interruptOnImmediateDanger`), entity removal, villager death (`SocialLifeSavedData.onVillagerRemoved`, `SocialActivityOrchestrator.onVillagerRemoved`), player logout (`ConversationsEvents.onPlayerLoggedOut`), and world clone/disconnect (`ClientPresentation`, `ClientSocialSink`, `ConversationCameraController`) immediately release villager navigation holds, HUD overlays, input locks, and cinematic camera framing.
   - **Presence Lease Guard**: `ConversationPresenceTracker` only sends `ConversationPresenceC2S` heartbeats when `ClientChoiceMessages.isOwnedDialogueScreen(minecraft.screen)` is true, preventing pause screens, inventory, or other menus from extending stale villager locks.
