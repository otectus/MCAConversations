# Persistent Personal Memory — MCA: Conversations 2.0.0

## Provenance-First Guarantee

`SocialMemoryService` (`data/mcaconversations_social_memory.dat`) enforces strict provenance validation (`SocialMemoryService.isValidProvenance`) for both internal systems and external `McaConversationsApi.contributeExternalMemory` callers:
- Rejects null/blank provenance strings and `"fabricated"` markers.
- Rejects `SHARED_ACTIVITY` lacking `otherParticipantId`.
- Rejects `QUEST_OUTCOME` lacking an `externalReference` or `topicOrTag`.
- Villagers only reference memories actually recorded with genuine provenance, timestamps, participants, and optional world locations.

## Categories, Retention Tiers & Consolidation

Supported `MemoryCategory` values cover:
`FIRST_MEETING`, `MEANINGFUL_CONVERSATION`, `GIFT`, `SHARED_ACTIVITY`, `ACT_OF_KINDNESS`, `ASSISTANCE`, `COMMISSION`, `PROMISE`, `AGREEMENT`, `DISAGREEMENT`, `APOLOGY`, `BETRAYAL`, `DISCOVERY`, `DANGER`, `CELEBRATION`, `FAMILY_MILESTONE`, `PERSONAL_ACHIEVEMENT`, `QUEST_OUTCOME`, and `LONG_ABSENCE`.

Three retention tiers govern storage and decay (`SocialMemorySavedData` & `SocialBudgets`):
1. **`SHORT_TERM`** (cap `16`/pair, decays after `14` in-game days): minor conversations and routine encounters. Consolidated repeatedly on matching `(otherParticipantId, category, topicOrTag)` keys; promotes to `RECURRING` once `recurrenceCount >= 3` or `emotionalSignificance >= 0.50F`.
2. **`RECURRING`** (cap `24`/pair, decays after `60` in-game days): repeated shared pastimes, recurring trade commissions, ongoing mentorship.
3. **`LONG_TERM`** (cap `64`/villager, no automatic expiry decay): major milestones (`emotionalSignificance >= 0.70F`, `FAMILY_MILESTONE`, `BETRAYAL`, `APOLOGY`, `PERSONAL_ACHIEVEMENT`) remain referenceable years of in-game time later.

## Deceased Memorial Retention

When a villager permanently dies and passes the deferred death grace period, `SocialMemorySavedData.archiveMemorialAndRemoveVillager(villagerId)` moves top `LONG_TERM` / high-significance (`>= 0.60F`, up to `12`) records into a bounded `deceasedMemorials` store while clearing transient per-tick villager state.
