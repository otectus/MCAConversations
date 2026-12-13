# Player Guide — MCA: Conversations 2.0.0

## First Arrival & Natural Connections

When you enter a settlement, villagers greet you cautiously as a stranger. Each villager has an individual background, hobbies (`identity_tokens/hobbies.json`), temperament, and life aspirations. Conversations unfold over multi-turn exchanges where your tone—friendly, curious, reserved, humorous, sympathetic, formal, or confrontational—shapes trust, respect, affection, and shared memories.

## The Social Journal (`J` Key or `/conversations journal`)

Press `J` (rebindable in Controls under **MCA: Conversations**) to open your **Social Journal**:
- **Known Individuals**: Shows villagers you have spoken with, their trade, last known settlement, shared memories, and **only** the personal interests or aspirations they chose to tell you. Relationships appear in natural descriptions (*Acquaintance*, *Friend*, *Trusted Confidant*, *Mentor*) rather than numeric meters.
- **Invitations**: View invitations to meals, walks, campfire evenings, or workshops. You can **Accept**, **Postpone** (+2 days), or **Decline** with zero relationship penalty for declining casual outings.
- **Correspondence**: When you travel far from friends or family, villagers may send letters across distances (up to 2 per day so your inbox never floods). You can read and send a warm reply.

## Shared Activities & Games

Accepting or starting a shared pastime (`sit_together`, `share_meal`, `short_walk`, `campfire_chat`, `visit_gathering_place`, `watch_sun`, `exchange_stories`, `informal_celebration`, `chess`, or `dice`) builds friendship through shared experiences without forcing material quest rewards.

## Camera & Comfort Options

`CINEMATIC` presentation softly frames the speaking villager (or conversation group centroid) while pulling forward automatically near walls. You can switch anytime in configuration or settings between `CINEMATIC`, `RESPONSIVE`, `MINIMAL`, or `MCA_ORIGINAL`, or enable reduced motion / turn off cinematic framing (`[camera] cinematicCameraEnabled = false`).
