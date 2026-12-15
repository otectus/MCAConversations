#!/usr/bin/env python3
"""Editable source for MCA: Conversations' attention-signal art (1.8.3).

Every icon and both bubble frames are authored below as character grids and written as crisp PNGs:

    python3 tools/expressions/signal_icons.py src/main/resources

Icons are 16x16, shape-first and readable in monochrome; colour is supplementary. The frames are 24x24:
a 24x20 balloon with a dark 1-pixel outline, a lighter interior, a subtle lower-edge shade and a 3-pixel
tail. A resource pack may replace any PNG; this script is only how the bundled ones were made. It also
writes the bitmap font that lets the conversation menu draw the same icons inline.
"""
import json
import os
import sys

from PIL import Image

PALETTE = {
    ".": (0, 0, 0, 0),
    "k": (43, 43, 51, 255),      # ink
    "w": (255, 255, 255, 255),
    "l": (242, 239, 230, 255),   # balloon interior
    "d": (214, 208, 194, 255),   # balloon lower-edge shade
    "K": (0, 0, 0, 255),         # high-contrast outline
    "W": (255, 255, 255, 255),   # high-contrast interior
    "r": (200, 50, 75, 255),     # heart
    "R": (142, 34, 54, 255),
    "b": (59, 125, 216, 255),    # water
    "B": (40, 90, 158, 255),
    "y": (217, 164, 65, 255),    # bread
    "Y": (168, 116, 42, 255),
    "g": (79, 154, 79, 255),     # stem
    "o": (224, 123, 57, 255),    # warm accent
    "p": (239, 227, 194, 255),   # paper
    "s": (138, 138, 150, 255),   # steel
    "h": (139, 90, 43, 255),     # wood
}

ICONS = {
    "general": [
        "................",
        "................",
        "..kkkkkkk.......",
        ".kwwwwwwwk......",
        ".kwkwkwkwk......",
        ".kwwwwwwwk......",
        "..kkkkkkk.......",
        "...kk...........",
        ".......kkkkkkk..",
        "......kwwwwwwwk.",
        "......kwkwkwkwk.",
        "......kwwwwwwwk.",
        ".......kkkkkkk..",
        "...........kk...",
        "................",
        "................",
    ],
    "romance": [
        "................",
        "................",
        "...RRR....RRR...",
        "..RrrrR..RrrrR..",
        ".RrwwrrRRrrrrrR.",
        ".RrwrrrrrrrrrrR.",
        ".RrrrrrrrrrrrrR.",
        ".RrrrrrrrrrrrrR.",
        "..RrrrrrrrrrrR..",
        "...RrrrrrrrrR...",
        "....RrrrrrrR....",
        ".....RrrrrR.....",
        "......RrrR......",
        ".......RR.......",
        "................",
        "................",
    ],
    "friendship": [
        "................",
        "................",
        "................",
        "...kkkk..kkkk...",
        "..k....kk....k..",
        ".k....k..k....k.",
        ".k...k....k...k.",
        ".k...k....k...k.",
        ".k...k....k...k.",
        ".k....k..k....k.",
        "..k....kk....k..",
        "...kkkk..kkkk...",
        "................",
        "................",
        "................",
        "................",
    ],
    "family": [
        "................",
        ".......kk.......",
        "......kkkk......",
        ".....kk..kk.....",
        "....kk....kk....",
        "...kk......kk...",
        "..kkkkkkkkkkkk..",
        "...k.oo...o.k...",
        "...k.oo.....k...",
        "...k......k.k...",
        "...k.kk..kkkk...",
        "...k.kk...k.k...",
        "...k.kk...k.k...",
        "...kkkkkkkkkk...",
        "................",
        "................",
    ],
    "follow_up": [
        "................",
        "...kkkkkkkk.....",
        "...kppppppkk....",
        "...kppppppkpk...",
        "...kpkkkkpkkkk..",
        "...kppppppppk...",
        "...kpkkkkkkpk...",
        "...kppppppppk...",
        "...kpkkkkkkpk...",
        "...kppppppppk...",
        "...kpkkkkpppk...",
        "...kppppppppk...",
        "...kkkkkkkkkk...",
        "................",
        "................",
        "................",
    ],
    "concern": [
        "................",
        "......kkkk......",
        ".....kkkkkk.....",
        "....kk....kk....",
        "....kk....kk....",
        "..........kk....",
        ".........kk.....",
        "........kk......",
        ".......kk.......",
        ".......kk.......",
        "................",
        ".......kk.......",
        ".......kk.......",
        "................",
        "................",
        "................",
    ],
    "gratitude": [
        "................",
        "................",
        "......rr........",
        ".....rrrr.......",
        "...rr.rr.rr.....",
        "..rrrrkkrrrr....",
        "..rrrkookrrr....",
        "...rrkookrr.....",
        "....rrkkrr......",
        "...rr.rr.rr.....",
        ".......g........",
        ".......g..gg....",
        ".......ggg......",
        ".......g........",
        "................",
        "................",
    ],
    "news": [
        "................",
        "................",
        "..kkkkkkkkkkk...",
        ".kppppppppppkk..",
        ".kpkkkkkkkkpkpk.",
        ".kppppppppppkpk.",
        ".kpkkkkkkkkpkpk.",
        ".kppppppppppkpk.",
        ".kpkkkkkkppppkk.",
        ".kppppppppppk...",
        ".kpkkkkkkkkpk...",
        ".kppppppppppk...",
        "..kkkkkkkkkkk...",
        "................",
        "................",
        "................",
    ],
    "work": [
        "................",
        "................",
        "...ssssssss.....",
        "..ssssssssss....",
        "..sssssssssk....",
        "...sssshhs......",
        ".......hh.......",
        "......hh........",
        ".....hh.........",
        "....hh..........",
        "...hh...........",
        "..hh............",
        "..h.............",
        "................",
        "................",
        "................",
    ],
    "quest": [
        "................",
        "..kkkkkkkkkk....",
        ".kppppppppppk...",
        "..kppppppppk....",
        "..kppppkpppk....",
        "..kpppkkpppk....",
        "..kppkpkpppk....",
        "..kpkppkpppk....",
        "..kppppkpppk....",
        "..kppppkpppk....",
        "..kpppkkkppk....",
        "..kppppppppk....",
        ".kppppppppppk...",
        "..kkkkkkkkkk....",
        "................",
        "................",
    ],
    "food": [
        "................",
        "................",
        "................",
        "....YYYYYYY.....",
        "..YYyyyyyyyYY...",
        ".YyyyYyyyYyyyY..",
        ".YyyyyYyyyYyyY..",
        "YyyyyyyYyyyYyyY.",
        "YyyyyyyyyyyyyyY.",
        "YyyyyyyyyyyyyyY.",
        ".YYyyyyyyyyyYY..",
        "...YYYYYYYYY....",
        "................",
        "................",
        "................",
        "................",
    ],
    "drink": [
        "................",
        ".......BB.......",
        ".......BB.......",
        "......BbbB......",
        "......BbbB......",
        ".....BbbbbB.....",
        ".....BbbbbB.....",
        "....BbbbbbbB....",
        "....BbwbbbbB....",
        "...BbwbbbbbbB...",
        "...BbwbbbbbbB...",
        "...BbbbbbbbbB...",
        "....BbbbbbbB....",
        ".....BBBBBB.....",
        "................",
        "................",
    ],
    "rest": [
        "................",
        "................",
        "................",
        "................",
        ".h..............",
        ".h..............",
        ".hwww...........",
        ".hwwwkkkkkkkkk..",
        ".hkkkbbbbbbbbbk.",
        ".hbbbbbbbbbbbbk.",
        ".hhhhhhhhhhhhhh.",
        ".h............h.",
        ".h............h.",
        "................",
        "................",
        "................",
    ],
    "temperature": [
        "................",
        ".......kk.......",
        "......kwwk..k...",
        "......kwwk......",
        "......kwwk..k...",
        "......kwwk......",
        "......korok.k...",
        "......korok.....",
        "......korok.....",
        ".....korrrok....",
        "....korrrrrok...",
        "....korrrrrok...",
        "....korrrrrok...",
        ".....korrrok....",
        "......kkkkk.....",
        "................",
    ],
    "warning": [
        "................",
        "..kkkkkkkkkkkk..",
        "..koooooooooook.",
        "..kooookkoooook.",
        "..kooookkoooook.",
        "..kooookkoooook.",
        "..kooookkoooook.",
        "...koookkooook..",
        "...koooooooook..",
        "....koookkook...",
        "....koookkook...",
        ".....koooook....",
        "......koook.....",
        ".......kkk......",
        "................",
        "................",
    ],
}

FRAME = [
    "....kkkkkkkkkkkkkkkk....",
    "..kkllllllllllllllllkk..",
    ".kllllllllllllllllllllk.",
    ".kllllllllllllllllllllk.",
    "kllllllllllllllllllllllk",
    "kllllllllllllllllllllllk",
    "kllllllllllllllllllllllk",
    "kllllllllllllllllllllllk",
    "kllllllllllllllllllllllk",
    "kllllllllllllllllllllllk",
    "kllllllllllllllllllllllk",
    "kllllllllllllllllllllllk",
    "kllllllllllllllllllllllk",
    "kllllllllllllllllllllllk",
    "kllllllllllllllllllllllk",
    "kllllllllllllllllllllllk",
    ".kddddddddddddddddddddk.",
    ".kddddddddddddddddddddk.",
    "..kkddddddddddddddddkk..",
    "....kkkkkkkddkkkkkkk....",
    "..........kddk..........",
    "...........kk...........",
    "........................",
    "........................",
]


def grid_to_image(rows, size, palette_override=None):
    image = Image.new("RGBA", size, (0, 0, 0, 0))
    pixels = image.load()
    for y, row in enumerate(rows):
        if len(row) != size[0]:
            raise SystemExit(f"row {y} is {len(row)} wide, expected {size[0]}: {row!r}")
        for x, char in enumerate(row):
            colour = (palette_override or {}).get(char, PALETTE.get(char))
            if colour is None:
                raise SystemExit(f"unknown palette character {char!r}")
            pixels[x, y] = colour
    return image


def main(resources):
    textures = os.path.join(resources, "assets/mcaconversations/textures/gui/conversation_signals")
    os.makedirs(textures, exist_ok=True)
    frame = FRAME
    grid_to_image(frame, (24, 24)).save(os.path.join(textures, "frame.png"))
    contrast = {"k": PALETTE["K"], "l": PALETTE["W"], "d": (226, 226, 226, 255)}
    grid_to_image(frame, (24, 24), contrast).save(os.path.join(textures, "frame_contrast.png"))
    Image.new("RGBA", (2, 2), (255, 255, 255, 255)).save(os.path.join(textures, "pixel.png"))
    providers = []
    for index, (key, rows) in enumerate(ICONS.items()):
        if len(rows) != 16:
            raise SystemExit(f"{key}: {len(rows)} rows, expected 16")
        grid_to_image(rows, (16, 16)).save(os.path.join(textures, key + ".png"))
        providers.append({"type": "bitmap", "file": f"mcaconversations:gui/conversation_signals/{key}.png",
                          "ascent": 8, "height": 9, "chars": [chr(0xE100 + index)]})
    font = os.path.join(resources, "assets/mcaconversations/font")
    os.makedirs(font, exist_ok=True)
    with open(os.path.join(font, "signals.json"), "w", encoding="utf-8") as out:
        json.dump({"providers": providers}, out, indent=2, ensure_ascii=True)
        out.write("\n")
    print(f"wrote {len(ICONS)} icons, 2 frames and the signals font")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "src/main/resources")
