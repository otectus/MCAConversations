# Persistent NPC Social Identity — MCA: Conversations 2.0.0

## Authoritative Separation

MCA Reborn remains the authoritative source for villager UUID, display name, age group, biological sex, profession, marriage status, hearts, and blood family relations (`McaCompat`). Conversations does **not** duplicate or override those mechanics.

## Seeded Schema v2 Identity (`VillagerIdentityRecord`)

Each profiled villager holds an immutable-core, life-evolvable `VillagerIdentityRecord` (`schemaVersion = 2`) stored in `data/mcaconversations_identity.dat` (`VillagerIdentitySavedData`), generated deterministically from `(worldSeed, villagerUUID)` via monotonic RNG draws (`VillagerIdentityGenerator`):
- **v1 Preserved Anchors**: `interests`, `values`, `comfort`, `aversion`, `workStyle`, `socialStyle`, `disclosureStyle`, `originMotif`, `formativeEvent`, `formerProfession`, `lastLifeChangeDay`.
- **v2 Additions (appended without perturbing v1 anchors)**:
  - `hobbies` (`IdentityFamily.HOBBY`, drawn strictly *after* `ORIGIN_MOTIF` from `data/mcaconversations/identity_tokens/hobbies.json`)
  - `culturalBackground`
  - `religiousInterest`
  - `institutionalAttitudes` (bounded stance map toward institutions)
  - `familiarLocations` (known named places / settlements)
  - `personalityOverrides` (per-dimension fine adjustments)

Two NPCs sharing identical profession, gender, and MCA personality still derive distinct token combinations, hobbies, and conversational vectors.

## 15-Axis Personality Vector (`PersonalityVector`)

`PersonalityVector.derive(mcaPersonality, seed, identityRecord)` computes a deterministic continuous vector across all 15 `PersonalityDimension` traits (`[-1.0, 1.0]`):
`sociability`, `reservedness`, `curiosity`, `empathy`, `confidence`, `humor`, `patience`, `ambition`, `generosity`, `suspicion`, `formality`, `loyalty`, `risk_tolerance`, `traditionalism`, `emotional_expressiveness`.

Behavior effects:
- Influences `greetingWillingness()` / social initiative frequency (`SocialInitiativeEngine`)
- Modulates forgiveness & trust recovery thresholds (`ConflictService.evaluateApologyPure`)
- Gates dialogue topic predicates (`min_personality` inside `SocialDialogueCatalog`)
- Drives initial life ambition derivation (`AmbitionManager.deriveInitialAmbition`)
