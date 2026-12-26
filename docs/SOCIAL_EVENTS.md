# Social Event Architecture — MCA: Conversations 2.0.0

## Bounded Server Event Bus (`SocialEventBus`)

`SocialEventBus` coordinates internal listeners (`INTERNAL_SUBSCRIBERS`, such as `CommitmentObserver::onSocialEvent`), external SPI listeners (`SocialExtensionRegistry#eventListeners()`), and Forge `MinecraftForge.EVENT_BUS` subscribers (`SocialEventPostedEvent`) within explicit safety caps (`SocialBudgets`):

| Guard / Limit | Value | Purpose |
|---|---|---|
| `MAX_EVENT_QUEUE_CAPACITY` | `512` | Drops overflow safely and increments `eventsOverflowed` counter |
| `EVENT_DEDUPE_WINDOW` | `1024` | Deduplicates by `eventId` or `payload["idempotency_key"]` |
| `MAX_EVENT_DRAIN_PER_TICK` | `32` | Prevents main-thread tick spikes |
| `MAX_EVENT_RECURSION_DEPTH` | `4` | Stops re-entrant listener cascades |
| `MAX_CROSS_MOD_HOPS` | `12` | Rejects runaway cross-mod event bouncing |

## Event Types & Visibility

Nineteen `SocialEventType` constants represent significant social transitions (minor routine dialogue lines are never published to the bus):
`INDIVIDUALS_INTRODUCED`, `CONVERSATION_INITIATED`, `MEANINGFUL_TOPIC_DISCUSSED`, `FRIENDSHIP_MILESTONE_REACHED`, `PERSONAL_MEMORY_RECORDED`, `TRUST_CHANGED`, `SOCIAL_CONFLICT_OCCURRED`, `APOLOGY_ACCEPTED`, `RELATIONSHIP_RECONCILED`, `INVITATION_ISSUED`, `INVITATION_ACCEPTED`, `INVITATION_DECLINED`, `COMMITMENT_FULFILLED`, `SHARED_ACTIVITY_COMPLETED`, `PERSONAL_MILESTONE_ACHIEVED`, `CORRESPONDENCE_SENT`, `INFORMATION_LEARNED`, `NEWS_COMMUNICATED`, `CORRECTION_ISSUED`.

Every `SocialEventView` declares explicit `SocialEventVisibility`:
`PUBLIC`, `LOCAL_SETTLEMENT`, `PARTICIPANTS_ONLY`, or `PRIVATE`.
External listeners should never expose `PRIVATE` or `PARTICIPANTS_ONLY` records to unrelated bystanders or settlement-wide broadcasts.
