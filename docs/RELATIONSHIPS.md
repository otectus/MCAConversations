# Multidimensional Relationship Architecture — MCA: Conversations 2.0.0

## Supplemental Dimensions Alongside MCA Hearts

While MCA Reborn continues to own numeric villager hearts, marriage, engagement, promise ribbons, and blood relations, Conversations 2.0 adds ten continuous social dimensions (`RelationshipRecord` in `data/mcaconversations_relationships_v2.dat`):
- **Core Personal**: `FAMILIARITY` (`[0, 1]`), `TRUST` (`[-1, 1]`), `RESPECT` (`[-1, 1]`), `AFFECTION` (`[-1, 1]`), `GRATITUDE` (`[0, 1]`)
- **Vocational & Dependability**: `PROFESSIONAL_CONFIDENCE` (`[0, 1]`), `RELIABILITY` (`[-1, 1]`)
- **Friction & Romance**: `RESENTMENT` (`[0, 1]`), `RIVALRY` (`[0, 1]`), `ROMANTIC_INTEREST` (`[0, 1]`)

## Coexisting Contextual Roles (`RelationshipRole`)

Multiple roles may be held simultaneously (`STRANGER`, `ACQUAINTANCE`, `NEIGHBOR`, `FRIEND`, `CLOSE_FRIEND`, `CONFIDANT`, `RIVAL`, `MENTOR`, `APPRENTICE`, `COLLEAGUE`, `BUSINESS_ASSOCIATE`, `EMPLOYER`, `EMPLOYEE`, `FAMILY_MEMBER`, `ROMANTIC_PARTNER`, `FORMER_PARTNER`, `ADVERSARY`):
- Friendship is a complete end-state path and **never** auto-promotes into romance.
- Romantic progression (`ROMANTIC_INTEREST` + `CourtshipStage`) strictly gates through `McaCompat.isRomanceEligible(villager, player)` (requiring eligible adult NPCs and respecting existing MCA marriages).

## Anti-Grind Protection & Conflict Recovery

- **Cooldown & Diminishing Returns**: `RelationshipRecord.computeGainMultiplier(categoryTag, today)` decays repeated gains after `3` and `6` daily gains (`1.0 -> 0.50 -> 0.15`), penalizes immediate category repetition (`0.35x`), and grants a modest variety bonus (`1.15x`) for fresh topics/activities not yet seen today (`varietyMask`).
- **Cause-Backed Conflict (`ConflictService`)**: `MINOR_DISAGREEMENT`, `BROKEN_PROMISE`, `BETRAYAL`, and `CRIMINAL_OFFENSE` adjust dimensions proportionally and create grounded memories. Passive hostility drift does not occur.
- **Boundary-Respecting Reconciliation**: `ConflictService.evaluateApologyPure` evaluates personality patience/empathy, current resentment, max conflict severity, and restitution to return `RECONCILED`, `ACKNOWLEDGED_STILL_HURT`, or `REFUSED`.

## Autonomous NPC-to-NPC Sparse Graph

`SocialNetworkSavedData` (`data/mcaconversations_social_network.dat`) maintains sparse, normalized edges (`villagerA <= villagerB`) capped strictly at `12` soft / `24` hard edges per NPC (`SocialBudgets`). `NpcSocialPulse` evolves nearby or settlement bonds offline in small staggered batches without creating an all-pairs matrix.
