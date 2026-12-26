# Player Guide — MCA: Conversations 2.1.3

## First Arrival & Natural Connections

When you enter a settlement, villagers greet you cautiously as a stranger. Each villager has an individual background, hobbies (`identity_tokens/hobbies.json`), temperament, and life aspirations. Conversations unfold over multi-turn exchanges where your tone—friendly, curious, reserved, humorous, sympathetic, formal, or confrontational—shapes trust, respect, affection, and shared memories.

## The Social Journal (`J` Key or `/conversations journal`)

Press `J` (rebindable in Controls under **MCA: Conversations**) or run `/conversations journal` to open your **Social Journal**:
- **Known Individuals**: Search by name, filter (**All**, **Friends**, **Family**, **In Memory**), and sort (**Recent**, **Name**, **Relationship**) across villagers you have spoken with, showing their trade, last known settlement, shared memories, and **only** the personal interests, family details, or aspirations they chose to tell you. Relationships appear in natural descriptions (*Acquaintance*, *Friend*, *Trusted Confidant*, *Mentor*) rather than numeric meters.
- **Invitations**: View invitations to meals, walks, campfire evenings, or workshops. You can **Accept**, **Postpone** (`+2` days), **Cancel**, or **Decline** with zero relationship penalty for declining casual outings, and toggle personal **Quiet Nights** to silence nighttime initiatives.
- **Correspondence**: When you travel far from friends or family, villagers may send letters across distances (up to 2 per day so your inbox never floods), including thank-you letters, catch-up letters after 4+ days away, and condolences. You can read, claim optional attachments, and send a warm reply.
- **Standing & Summary**: Review your six-audience public standing (**Commons**, **Guild**, **Merchant**, **Guard**, **Civic**, **Faith**) and dismissible localized return-summary cards.

## Shared Activities & Outing Adapters

`SocialActivityOrchestrator` registers 12 built-in activity kinds (`sit_together`, `share_meal`, `short_walk`, `campfire_chat`, `visit_gathering_place`, `watch_sun`, `exchange_stories`, `informal_celebration`, `fishing`, `hunting_tracking`, `cooking`, `tavern_drinks`) plus `chess` and `dice` adapters for structured social play and companion-mod outings (including 6 **Heartstead** outing adapters when Heartstead is installed), recording shared memories only on verified completion.

## Cinematic Dialogue View & Character Info Drawer

`CINEMATIC` presentation renders pixel-art nine-slice cards and category icons calibrated to stay sharp and undistorted across GUI scales and window aspect ratios, framing the speaking villager (or conversation group centroid) while pulling forward automatically near walls:
- **Ambient Needs Strip**: Displays compact live indicators for hunger, thirst, fatigue/energy, mood, health, and Townstead ambient/body temperature directly on the card whenever Townstead, Heartstead, or supported attributes are active.
- **3-Tab Villager Info Drawer (`Overview`, `Genes`, `Needs & World`)**: Open the villager info drawer directly from the card header to browse full MCA genetics, traits, personality, family, village, and profession data alongside Townstead physiological needs, temperature, careers/shifts, Heartstead info, **MCA: Kingdoms `0.6.2+` Kingdom & Civic** details, and dynamic Townstead submenu actions (`townstead_more`).
- You can switch anytime in configuration, `/conversations client settings`, or the Presentation drawer (`P`) between `CINEMATIC`, `RESPONSIVE`, `MINIMAL`, or `MCA_ORIGINAL`, or enable reduced motion / turn off cinematic framing (`[camera] cinematicCameraEnabled = false`).
