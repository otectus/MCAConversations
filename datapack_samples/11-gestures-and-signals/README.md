# 11 — gestures and signals (1.8.3)

**Namespace:** `mcaconversations` (it overrides shipped entries by path)

Three small changes to the villager gestures and attention signals 1.8.3 adds, one of each kind a pack
can make. Every file is read by the same parsers the release uses (`SamplePackTest` holds them to it).

*(Note: master `expressionsEnabled` / `attentionEnabled` switches live in `config/mcaconversations-common.toml`, while `[expressions]` intensity and tuning options live in per-world `<world>/serverconfig/mcaconversations-server.toml`.)*

| File | What it changes |
|---|---|
| `conversation_expressions/reply_news.json` | **Remaps one gesture.** News is now told with the open, explaining hand (`explain_point`) two times in three, and a nod otherwise, instead of the shipped nod. |
| `conversation_attention/known_situation_village.json` | **Recategorises one signal.** A village matter the player already knows about shows the *concern* bubble instead of *news*. |
| `conversation_expressions/greeting_familiar.json` | **Disables a shipped rule.** `"enabled": false` is a tombstone: under the default restrained intensity familiar villagers no longer wave hello, and every greeting falls through to the shipped nod rule. With `[expressions] intensity = "EXPRESSIVE"` the separate `greeting_familiar_expressive` rule still waves. |

## Installing

Copy `11-gestures-and-signals/datapack/` into `saves/<world>/datapacks/11-gestures-and-signals/`, then
`/reload`. There is no `resourcepack/` half: the three files are server data and need no lang keys.
`pack_format` is **48**, the 1.21.1 data pack format. Paths written `data/…` here are paths inside an
installed pack; in this folder they sit under `datapack/`.

## How overriding works here

Every gesture rule, profile and signal rule is **one file per entry, and its id is its path**:
`data/mcaconversations/conversation_expressions/reply_news.json` *is* `mcaconversations:reply_news`. A
higher-priority pack replaces an entry by shipping the same path — the whole entry, never a merge — and
removes it by shipping `{"schema_version": 1, "enabled": false}` there. An explicit `id` that disagrees
with the path is refused, so two files can never claim one id and fire twice.

A broken file in these three directories is **skipped and logged**, never a refused reload: a gesture or
a bubble is presentation, and dialogue keeps working without it.

## What a pack cannot do

- Make a private moment public. `audience` can only be `inherit_utterance` or the narrower
  `participant_only`.
- Invent an opportunity. A signal rule only chooses how to draw what a built-in provider found — a ready
  thread, a promise come due, a new stage of a conversation, a need — and every signal still needs a
  conversation the player can actually open.
- Drop the romance requirements. The `romance` category always needs an adult speaker in an eligible
  romantic relationship with the viewer, whatever the file says.

## Swapping the art

Clips and icons are **assets** and belong in a resource pack. Ship
`assets/mcaconversations/expressions/clips/<clip>.json` (Emotecraft format, version 3) to substitute a
clip, or `assets/mcaconversations/textures/gui/conversation_signals/<category>.png` to redraw an icon. A
resource pack cannot extend how long the server says a gesture lasts, nor move a part the profile does
not own. See DATAPACK.md, "Villager gestures and attention signals".
