#!/usr/bin/env python3
"""Editable source for MCA: Conversations' attention-signal art.

The shared artwork lives in tools/icon_art.py. Write the sprites, frames and font with

    python3 tools/expressions/signal_icons.py src/main/resources

Icons are 16x16, shape-first and readable in monochrome; colour is supplementary. The frames are 24x24:
a 24x20 balloon with a dark 1-pixel outline, a lighter interior, a subtle lower-edge shade and a 3-pixel
tail. A resource pack may replace any PNG; this script is only how the bundled ones were made. It also
writes the bitmap font that lets the conversation menu draw the same icons inline.
"""
import json
import os
import sys
from pathlib import Path

from PIL import Image


sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from icon_art import control_glyphs, signal_tiles

PALETTE = {
    ".": (0, 0, 0, 0),
    "k": (40, 28, 25, 255),      # ink
    "w": (255, 255, 255, 255),
    "l": (242, 239, 230, 255),   # balloon interior
    "d": (214, 208, 194, 255),   # balloon lower-edge shade
    "K": (0, 0, 0, 255),         # high-contrast outline
    "W": (255, 255, 255, 255),   # high-contrast interior
}

FRAME = [
    "...kkkkkkkkkkkkkkkkkk...",
    "..kllllllllllllllllllk..",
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
    "..kddddddddddddddddddk..",
    "...kkkkkkkddddkkkkkkk...",
    ".........kddddk.........",
    "..........kddk..........",
    "...........kk...........",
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
    control_glyphs().save(os.path.join(textures, 'controls.png'))
    frame = FRAME
    grid_to_image(frame, (24, 24)).save(os.path.join(textures, "frame.png"))
    contrast = {"k": PALETTE["K"], "l": PALETTE["W"], "d": (226, 226, 226, 255)}
    grid_to_image(frame, (24, 24), contrast).save(os.path.join(textures, "frame_contrast.png"))
    Image.new("RGBA", (2, 2), (255, 255, 255, 255)).save(os.path.join(textures, "pixel.png"))
    providers = []
    for index, (key, tile) in enumerate(signal_tiles().items()):
        tile.image.save(os.path.join(textures, key + ".png"))
        providers.append({"type": "bitmap", "file": f"mcaconversations:gui/conversation_signals/{key}.png",
                          "ascent": 8, "height": 9, "chars": [chr(0xE100 + index)]})
    font = os.path.join(resources, "assets/mcaconversations/font")
    os.makedirs(font, exist_ok=True)
    with open(os.path.join(font, "signals.json"), "w", encoding="utf-8") as out:
        json.dump({"providers": providers}, out, indent=2, ensure_ascii=True)
        out.write("\n")
    print(f"wrote {len(providers)} icons, 2 frames and the signals font")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "src/main/resources")
