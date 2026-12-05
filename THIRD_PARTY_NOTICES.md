# Third-party notices

MCA: Conversations is GPL-3.0-only (`LICENSE.md`). This file lists what the release jar contains that
was not written for this mod, and what was consulted while writing what was.

## Embedded: anim-core 0.4.0 (MIT)

Player Animator's Minecraft-independent animation core (`dev.kosmx.player-anim:anim-core:0.4.0`),
used on the client to parse and sample gesture clips (1.8.3).

- Upstream: <https://github.com/KosmX/minecraftPlayerAnimator> (`coreLib`), from
  <https://maven.kosmx.dev/dev/kosmx/player-anim/anim-core/0.4.0/>.
- Licence: MIT, Copyright (c) 2022 KosmX. The full text ships in the jar as
  `META-INF/licenses/anim-core-LICENSE.txt`.
- Vendored as `libs/vendor/anim-core-0.4.0.jar` (sha256 `11be813b3c55873a56ee568c88ba8f5382a8b894f68f4bf1906783008aedfb03`)
  and its sources jar (sha256 `ed13a37af6196e575e6abdb60a52da09d455511ef6eb24f769fe47a38e356957`),
  pinned in `gradle/vendored-libs.properties` and checked by `verifyVendoredLibs`.
- Modification: none apart from relocation. `relocateAnimCore` moves every class from
  `dev.kosmx.playerAnim` to `dev.otectus.mcaconversations.lib.animcore`, so an installed Player
  Animator or Emotecraft keeps its own copy. Its Gson dependency is not bundled; Minecraft's is used.

## Gesture clips: original work

All 27 clips under `assets/mcaconversations/expressions/clips/` were authored for this mod by keyframe
(`src/content/expressions/`, compiled by `generateConversationContent`) and are GPL-3.0-only like the
rest of it. The client manifest records each clip's author, licence, SHA-256 and references.

Six clips from Emotecraft's built-in collection (KosmX/emotes at commit
`11c220951004660572aef2a40c12eb4d84db1033`) were reviewed for what a gesture should communicate. None of
their keyframes, timing or data was copied, and none is shipped:

| Emotecraft clip | Consulted for |
|---|---|
| `waving.json` | `greet_wave`, `greet_wave_expressive`, `farewell_wave` |
| `clap.json` | `congratulate` |
| `palm.json` | `ponder` |
| `here.json` | `beckon` |
| `point.json` | `explain_point` |
| `crying.json` | `grief` |

A resource pack may map a profile to a clip in the player's own installed Emotecraft collection by
UUID. Such a clip is read from that player's game directory at runtime and is never redistributed.

## Emotecraft at runtime: by name only

The optional villager answers to players' emotes (`[expressions] playerEmoteResponses`) listen to
Emotecraft's server-side emote event when Emotecraft is installed on the server. No Emotecraft or
Player Animator class or file is bundled or compiled against: the event, its listener interface and
`isForcedEmote` are looked up by name at runtime. The bundled `player_*` expression rules name two of
Emotecraft's built-in emotes, *Waving* and *Clap*, only by their UUIDs, as identifiers.

## Attention-signal art: original work

The fifteen signal icons and both bubble frames under
`assets/mcaconversations/textures/gui/conversation_signals/` are original pixel art, generated from the
editable source `tools/expressions/signal_icons.py`, and GPL-3.0-only.
