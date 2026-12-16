#!/usr/bin/env python3
"""
Procedural pixel-art generator for MCAConversations CINEMATIC dialogue UI assets.
Outputs crisp Stoneborn-harmonized slate, pewter, weathered linen,
and saddle-leather accents with bespoke 32x32 pixel-art icons (512x512 atlas, zero blue).
"""
import argparse
import math
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
OUT_DIR = ROOT / "src/main/resources/assets/mcaconversations/textures/gui/cinematic"


# --- Palette (hex -> RGBA) -----------------------------------------------------------------------
def c(hex_str, a=255):
    hex_str = hex_str.lstrip("#")
    return (int(hex_str[0:2], 16), int(hex_str[2:4], 16), int(hex_str[4:6], 16), a)


TRANSPARENT = (0, 0, 0, 0)
OBSIDIAN = c("#111315")
CHARCOAL_DEEP = c("#181A1C", 248)
CHARCOAL_MID = c("#242629", 246)
CHARCOAL_SOFT = c("#313438", 242)
CHARCOAL_DARK = c("#181A1C", 242)
CHARCOAL_SOLID = c("#242629", 255)

BRONZE_DARK = c("#303336")
BRONZE_MID = c("#43474A")
GOLD_MID = c("#55595C")
GOLD_LIGHT = c("#646867")
GOLD_BRIGHT = c("#797C7B")
GOLD_HIGHLIGHT = c("#95958C")

PARCHMENT_BASE = c("#D6CDBA")
PARCHMENT_LIGHT = c("#E1D8C6")
PARCHMENT_SPECK = c("#CFC5B1")
PARCHMENT_EDGE = c("#ABA08D")
PARCHMENT_FLOURISH = c("#918570")

ROW_IDLE_BG = c("#313438", 238)
ROW_IDLE_RIM = c("#3A3D40", 248)
ROW_IDLE_INNER = c("#43474A", 242)
ROW_IDLE_SHADOW = c("#181A1C", 250)

ROW_HOVER_BG = c("#41454A", 244)
ROW_HOVER_RIM = c("#646867", 252)
ROW_HOVER_INNER = c("#55595C", 248)

ROW_DISABLED_BG = c("#212326", 224)
ROW_DISABLED_RIM = c("#2B2E30", 235)

# Warm Stoneborn saddle-leather & topaz-gold selection/accent chrome (replaces cyan)
ACCENT_FILL = c("#454A50", 248)
ACCENT_FILL_BRIGHT = c("#50555A", 250)
ACCENT_RECESS = c("#373A3E", 240)
ACCENT_DARK = c("#373A3E")
ACCENT_MID = c("#626668")
ACCENT_BRIGHT = c("#858985")
ACCENT_GLOW = c("#A19D90")
ACCENT_WHITE = c("#C7B58E")

KEYCAP_BG = c("#27292C", 250)
KEYCAP_INNER = c("#27292C", 255)
KEYCAP_RIM_LIGHT = c("#484C50")
KEYCAP_RIM_MID = c("#34373B")
KEYCAP_RIM_DARK = c("#181A1C")

# Warm Stoneborn 32x32 icon palette (zero blue dominance anywhere)
IC_OUTLINE = c("#140F0B")
IC_INK = c("#3E2816")

# Material ramps: (deep/shadow, dark, mid, light, peak)
R_GOLD = (c("#504435"), c("#756248"), c("#9A896B"), c("#C7B58E"), c("#E0D1B1"))
R_BRONZE = (c("#4C2A12"), c("#703F1B"), c("#A25F2C"), c("#CD8649"), c("#EEB882"))
R_WOOD = (c("#3D2311"), c("#5E381B"), c("#88542D"), c("#B37949"), c("#D6A574"))
R_LEATHER = (c("#472616"), c("#6B3B22"), c("#945433"), c("#BC754E"), c("#DF9D74"))
R_PAPER = (c("#776954"), c("#A6987E"), c("#C2B59E"), c("#D6CDBA"), c("#E5DDCC"))
R_PEWTER = (c("#3E3832"), c("#5E564D"), c("#877D71"), c("#B4AA9B"), c("#DFD8CB"))
R_RUBY = (c("#482426"), c("#73383A"), c("#A35453"), c("#C67C74"), c("#E1A69D"))
R_EMERALD = (c("#293D30"), c("#405B46"), c("#68805D"), c("#95AE85"), c("#BCD0AC"))
R_VERDIGRIS = (c("#1B4031"), c("#2B614B"), c("#448B6D"), c("#70BA97"), c("#ACE2C4"))
R_AMBER = (c("#513424"), c("#805338"), c("#AA7650"), c("#CE9E69"), c("#E4C69A"))
R_PLUM = (c("#45182B"), c("#692642"), c("#973C60"), c("#C66589"), c("#EC9FB9"))
R_CHARCOAL = (c("#1B1612"), c("#2A221C"), c("#40352C"), c("#5C4E41"), c("#7B6B5B"))


def new_img(w, h):
    return Image.new("RGBA", (w, h), TRANSPARENT)


def px(img, x, y, col):
    if 0 <= x < img.width and 0 <= y < img.height:
        img.putpixel((x, y), col)


def fill_rect(img, x0, y0, x1, y1, col):
    for y in range(max(0, y0), min(img.height, y1)):
        for x in range(max(0, x0), min(img.width, x1)):
            img.putpixel((x, y), col)


def hline(img, x0, x1, y, col):
    for x in range(x0, x1 + 1):
        px(img, x, y, col)


def vline(img, x, y0, y1, col):
    for y in range(y0, y1 + 1):
        px(img, x, y, col)


def stamp_4_corners(img, corner_pixels):
    """Stamps a dict {(dx, dy): color} symmetrically into all 4 corners."""
    w, h = img.width, img.height
    for (dx, dy), col in corner_pixels.items():
        px(img, dx, dy, col)
        px(img, w - 1 - dx, dy, col)
        px(img, dx, h - 1 - dy, col)
        px(img, w - 1 - dx, h - 1 - dy, col)


# --- Nine-slice & Chrome Texture Generators ----------------------------------------------------

def generate_panel_charcoal():
    """48px panel with clipped corners and short pewter clasps inside the 12px caps."""
    img = new_img(48, 48)
    for y in range(48):
        for x in range(48):
            u, v = min(x, 47 - x), min(y, 47 - y)
            edge = min(u, v, u + v - 3)
            if edge < 0:
                continue
            if edge == 0:
                col = OBSIDIAN
            elif edge == 1:
                col = GOLD_MID if x == 1 or y == 1 else BRONZE_DARK
            elif edge == 2:
                col = CHARCOAL_DEEP
            else:
                col = CHARCOAL_MID
            if min(u, v) == 2 and 4 <= max(u, v) <= 7:
                col = GOLD_BRIGHT if max(u, v) < 6 else GOLD_MID
            if u == v == 3:
                col = GOLD_HIGHLIGHT
            px(img, x, y, col)
    return img


def generate_panel_parchment():
    """48x48, 12px nine-slice corners. Warm medieval parchment box with gold ornate border."""
    w, h = 48, 48
    img = new_img(w, h)
    fill_rect(img, 4, 4, w - 4, h - 4, PARCHMENT_BASE)

    for y in range(5, h - 5):
        for x in range(5, w - 5):
            in_corner_band = (x < 12 or x >= w - 12) and (y < 12 or y >= h - 12)
            if in_corner_band and (x * 7 + y * 13) % 17 == 0:
                px(img, x, y, PARCHMENT_SPECK)
            elif in_corner_band and (x * 11 + y * 5) % 23 == 0:
                px(img, x, y, PARCHMENT_LIGHT)

    hline(img, 5, w - 6, 4, PARCHMENT_EDGE)
    hline(img, 5, w - 6, h - 5, PARCHMENT_EDGE)
    vline(img, 4, 5, h - 6, PARCHMENT_EDGE)
    vline(img, w - 5, 5, h - 6, PARCHMENT_EDGE)

    hline(img, 6, w - 7, 5, PARCHMENT_LIGHT)
    vline(img, 5, 6, h - 7, PARCHMENT_LIGHT)

    hline(img, 3, w - 4, 0, OBSIDIAN)
    hline(img, 3, w - 4, h - 1, OBSIDIAN)
    vline(img, 0, 3, h - 4, OBSIDIAN)
    vline(img, w - 1, 3, h - 4, OBSIDIAN)

    hline(img, 3, w - 4, 1, GOLD_MID)
    hline(img, 3, w - 4, h - 2, BRONZE_DARK)
    vline(img, 1, 3, h - 4, GOLD_MID)
    vline(img, w - 2, 3, h - 4, BRONZE_MID)

    hline(img, 3, w - 4, 2, GOLD_BRIGHT)
    hline(img, 3, w - 4, h - 3, GOLD_MID)
    vline(img, 2, 3, h - 4, GOLD_LIGHT)
    vline(img, w - 3, 3, h - 4, GOLD_MID)

    hline(img, 4, w - 5, 3, BRONZE_DARK)
    hline(img, 4, w - 5, h - 4, OBSIDIAN)
    vline(img, 3, 4, h - 5, BRONZE_DARK)
    vline(img, w - 4, 4, h - 5, BRONZE_DARK)

    corner = {
        (0, 0): TRANSPARENT, (1, 0): TRANSPARENT, (2, 0): OBSIDIAN,
        (0, 1): TRANSPARENT, (1, 1): OBSIDIAN, (2, 1): GOLD_HIGHLIGHT,
        (0, 2): OBSIDIAN, (1, 2): GOLD_HIGHLIGHT, (2, 2): GOLD_BRIGHT,
        (3, 1): GOLD_BRIGHT, (1, 3): GOLD_BRIGHT,
        (3, 3): GOLD_MID, (4, 3): BRONZE_MID, (3, 4): BRONZE_MID,
        (5, 5): PARCHMENT_FLOURISH, (6, 5): PARCHMENT_FLOURISH, (7, 5): PARCHMENT_FLOURISH,
        (5, 6): PARCHMENT_FLOURISH, (8, 5): PARCHMENT_EDGE,
        (5, 7): PARCHMENT_FLOURISH, (5, 8): PARCHMENT_EDGE,
        (6, 7): PARCHMENT_FLOURISH, (7, 6): PARCHMENT_FLOURISH,
        (8, 7): PARCHMENT_FLOURISH, (7, 8): PARCHMENT_FLOURISH,
        (9, 6): PARCHMENT_EDGE, (6, 9): PARCHMENT_EDGE,
    }
    stamp_4_corners(img, corner)
    return img


def generate_parchment_tail():
    """24x18 open-throat bottom speech tail."""
    w, h = 24, 18
    img = new_img(w, h)
    spans = [
        (6, 20), (6, 20), (6, 20), (6, 20), (6, 20), (6, 20),
        (5, 18), (5, 16), (5, 14), (4, 13), (4, 11), (3, 10),
        (3, 8), (2, 7), (2, 6), (1, 5), (1, 4), (1, 3),
    ]
    for y in range(6):
        lo, ro = spans[y]
        if y == 0:
            for x in range(lo + 1, ro):
                px(img, x, y, PARCHMENT_BASE)
        elif y == 1:
            px(img, lo, y, PARCHMENT_EDGE)
            px(img, lo + 1, y, PARCHMENT_EDGE)
            for x in range(lo + 2, ro - 1):
                px(img, x, y, PARCHMENT_BASE)
            px(img, ro - 1, y, PARCHMENT_EDGE)
            px(img, ro, y, PARCHMENT_EDGE)
        elif y == 2:
            px(img, lo, y, OBSIDIAN)
            px(img, lo + 1, y, PARCHMENT_EDGE)
            for x in range(lo + 2, ro - 1):
                px(img, x, y, PARCHMENT_BASE)
            px(img, ro - 1, y, PARCHMENT_EDGE)
            px(img, ro, y, OBSIDIAN)
        elif y == 3:
            px(img, lo, y, GOLD_LIGHT)
            px(img, lo + 1, y, PARCHMENT_EDGE)
            for x in range(lo + 2, ro - 1):
                px(img, x, y, PARCHMENT_BASE)
            px(img, ro - 1, y, PARCHMENT_EDGE)
            px(img, ro, y, GOLD_MID)
        elif y == 4:
            px(img, lo, y, GOLD_LIGHT)
            px(img, lo + 1, y, PARCHMENT_EDGE)
            for x in range(lo + 2, ro - 1):
                px(img, x, y, PARCHMENT_BASE)
            px(img, ro - 1, y, PARCHMENT_EDGE)
            px(img, ro, y, BRONZE_DARK)
        elif y == 5:
            px(img, lo - 1, y, OBSIDIAN)
            px(img, lo, y, GOLD_LIGHT)
            px(img, lo + 1, y, PARCHMENT_EDGE)
            for x in range(lo + 2, ro - 1):
                px(img, x, y, PARCHMENT_BASE)
            px(img, ro - 1, y, PARCHMENT_EDGE)
            px(img, ro, y, BRONZE_MID)
            px(img, ro + 1, y, OBSIDIAN)

    tail_rows = [
        (5, 19, 20), (5, 17, 19), (4, 15, 17), (4, 13, 15),
        (3, 11, 13), (3, 10, 11), (2, 8, 10), (2, 7, 8),
        (1, 5, 7), (1, 4, 5), (1, 3, 4), (1, 2, 3),
    ]
    for idx, (lo, ro_s, ro_e) in enumerate(tail_rows):
        y = 6 + idx
        if y == h - 1:
            for x in range(lo, ro_e + 1):
                px(img, x, y, OBSIDIAN)
            continue
        prev_lo = tail_rows[idx - 1][0] if idx > 0 else 5
        left_end = max(lo, prev_lo - 1) if lo < prev_lo else lo
        for x in range(lo, left_end + 1):
            px(img, x, y, OBSIDIAN)
        bevel_x = left_end + 1
        if bevel_x < ro_s:
            px(img, bevel_x, y, GOLD_LIGHT if y < 13 else GOLD_BRIGHT)
        for x in range(ro_s, ro_e + 1):
            px(img, x, y, OBSIDIAN)
        r_bevel = ro_s - 1
        if r_bevel > bevel_x:
            px(img, r_bevel, y, BRONZE_MID if y < 14 else GOLD_MID)
        for x in range(bevel_x + 1, r_bevel):
            col = PARCHMENT_EDGE if x == r_bevel - 1 and y < 13 else PARCHMENT_BASE
            px(img, x, y, col)
    px(img, 18, 5, PARCHMENT_EDGE)
    px(img, 19, 5, BRONZE_MID)
    px(img, 20, 5, OBSIDIAN)
    return img


def generate_nameplate_frame():
    """36x24, 8px nine-slice corners. Warm dark umber+gold plate for speaker name & plaques."""
    w, h = 36, 24
    img = new_img(w, h)
    fill_rect(img, 2, 2, w - 2, h - 2, CHARCOAL_SOLID)
    fill_rect(img, 4, 4, w - 4, h - 4, CHARCOAL_MID)

    hline(img, 2, w - 3, 0, OBSIDIAN)
    hline(img, 2, w - 3, h - 1, OBSIDIAN)
    vline(img, 0, 2, h - 3, OBSIDIAN)
    vline(img, w - 1, 2, h - 3, OBSIDIAN)

    hline(img, 2, w - 3, 1, GOLD_BRIGHT)
    hline(img, 2, w - 3, h - 2, GOLD_MID)
    vline(img, 1, 2, h - 3, GOLD_LIGHT)
    vline(img, w - 2, 2, h - 3, GOLD_MID)

    hline(img, 3, w - 4, 2, BRONZE_DARK)
    hline(img, 3, w - 4, h - 3, BRONZE_DARK)
    vline(img, 2, 3, h - 4, BRONZE_DARK)
    vline(img, w - 3, 3, h - 4, BRONZE_DARK)

    corner = {
        (0, 0): TRANSPARENT, (1, 0): OBSIDIAN, (0, 1): OBSIDIAN,
        (1, 1): GOLD_HIGHLIGHT, (2, 1): GOLD_HIGHLIGHT, (1, 2): GOLD_HIGHLIGHT,
        (2, 2): GOLD_BRIGHT, (3, 2): GOLD_LIGHT, (2, 3): GOLD_LIGHT,
        (3, 3): BRONZE_MID, (4, 3): OBSIDIAN, (3, 4): OBSIDIAN,
    }
    stamp_4_corners(img, corner)
    return img


def generate_portrait_frame():
    """32x32, 6px nine-slice corners. Ornate beveled gold+obsidian frame over dark warm espresso."""
    w, h = 32, 32
    img = new_img(w, h)
    fill_rect(img, 3, 3, w - 3, h - 3, c("#16110D", 252))

    hline(img, 1, w - 2, 0, OBSIDIAN)
    hline(img, 1, w - 2, h - 1, OBSIDIAN)
    vline(img, 0, 1, h - 2, OBSIDIAN)
    vline(img, w - 1, 1, h - 2, OBSIDIAN)

    hline(img, 1, w - 2, 1, GOLD_BRIGHT)
    hline(img, 1, w - 2, h - 2, GOLD_MID)
    vline(img, 1, 1, h - 2, GOLD_BRIGHT)
    vline(img, w - 2, 1, h - 2, GOLD_MID)

    hline(img, 2, w - 3, 2, BRONZE_MID)
    hline(img, 2, w - 3, h - 3, BRONZE_DARK)
    vline(img, 2, 2, h - 3, BRONZE_MID)
    vline(img, w - 3, 2, h - 3, BRONZE_DARK)

    hline(img, 3, w - 4, 3, OBSIDIAN)
    hline(img, 3, w - 4, h - 4, OBSIDIAN)
    vline(img, 3, 3, h - 4, OBSIDIAN)
    vline(img, w - 4, 3, h - 4, OBSIDIAN)

    corner = {
        (0, 0): TRANSPARENT, (1, 0): OBSIDIAN, (0, 1): OBSIDIAN,
        (1, 1): GOLD_HIGHLIGHT, (2, 1): GOLD_HIGHLIGHT, (1, 2): GOLD_HIGHLIGHT,
        (2, 2): GOLD_BRIGHT, (3, 2): GOLD_LIGHT, (2, 3): GOLD_LIGHT,
        (3, 3): GOLD_MID, (4, 3): OBSIDIAN, (3, 4): OBSIDIAN,
        (4, 4): BRONZE_DARK,
    }
    stamp_4_corners(img, corner)
    return img


def generate_selection_cyan():
    """Retain the legacy sprite id and 8px caps. The marker stays inside the left cap."""
    img = new_img(36, 24)
    fill_rect(img, 1, 1, 35, 23, c("#4B5056"))
    hline(img, 2, 33, 1, c("#666A6D"))
    hline(img, 2, 33, 22, CHARCOAL_DEEP)
    fill_rect(img, 2, 7, 4, 17, c("#C7B58E"))
    return img


def generate_row_state(bg, rim, inner, shadow):
    """32x20, 6px nine-slice corners. Crisp obsidian-outlined slate inset."""
    w, h = 32, 20
    img = new_img(w, h)
    fill_rect(img, 1, 1, w - 1, h - 1, bg)
    hline(img, 2, w - 3, 0, OBSIDIAN)
    hline(img, 2, w - 3, h - 1, OBSIDIAN)
    vline(img, 0, 2, h - 3, OBSIDIAN)
    vline(img, w - 1, 2, h - 3, OBSIDIAN)
    px(img, 1, 1, OBSIDIAN)
    px(img, w - 2, 1, OBSIDIAN)
    px(img, 1, h - 2, OBSIDIAN)
    px(img, w - 2, h - 2, OBSIDIAN)

    hline(img, 2, w - 3, 1, inner)
    hline(img, 2, w - 3, h - 2, shadow)
    vline(img, 1, 2, h - 3, rim)
    vline(img, w - 2, 2, h - 3, rim)
    return img


def generate_utility_button():
    """60x20: three 20x20 square button plates (idle, hovered, active)."""
    img = new_img(60, 20)
    variants = [
        (0, CHARCOAL_SOLID, GOLD_MID, BRONZE_DARK, GOLD_BRIGHT),
        (20, c("#382B20", 255), GOLD_BRIGHT, GOLD_MID, GOLD_HIGHLIGHT),
        (40, ACCENT_FILL, ACCENT_BRIGHT, ACCENT_MID, ACCENT_GLOW),
    ]
    for ox, fill_col, top_col, bot_col, hi_col in variants:
        fill_rect(img, ox + 2, 2, ox + 18, 18, fill_col)
        hline(img, ox + 1, ox + 18, 0, OBSIDIAN)
        hline(img, ox + 1, ox + 18, 19, OBSIDIAN)
        vline(img, ox, 1, 18, OBSIDIAN)
        vline(img, ox + 19, 1, 18, OBSIDIAN)

        hline(img, ox + 1, ox + 18, 1, top_col)
        hline(img, ox + 1, ox + 18, 18, bot_col)
        vline(img, ox + 1, 1, 18, top_col)
        vline(img, ox + 18, 1, 18, bot_col)

        hline(img, ox + 2, ox + 17, 2, OBSIDIAN)
        hline(img, ox + 2, ox + 17, 17, OBSIDIAN)
        vline(img, ox + 2, 2, 17, OBSIDIAN)
        vline(img, ox + 17, 2, 17, OBSIDIAN)

        for cx, cy in [(ox, 0), (ox + 19, 0), (ox, 19), (ox + 19, 19)]:
            px(img, cx, cy, TRANSPARENT)
        for cx, cy in [(ox + 1, 1), (ox + 18, 1), (ox + 1, 18), (ox + 18, 18)]:
            px(img, cx, cy, hi_col)
    return img


def generate_ornaments():
    """
    64x32 ornaments sheet:
      (0, 0, 13, 9)   - top/bottom center warm topaz-gold diamond jewel in gold bezel
      (16, 0, 5, 5)   - small gold-amber side diamond accent
      (24, 0, 7, 7)   - warm gold NEW sparkle pip
      (0, 12, 16, 14) - keycap badge (4px nine-slice)
      (18, 12, 10, 10)- scrollbar up chevron idle
      (28, 12, 10, 10)- scrollbar up chevron hover
      (38, 12, 10, 10)- scrollbar down chevron idle
      (48, 12, 10, 10)- scrollbar down chevron hover
      (58, 0, 6, 16)  - pewter scrollbar thumb (3-slice vertical: 3px top, 10px mid, 3px bot)
    """
    img = new_img(64, 32)

    for y in range(9):
        dy = abs(y - 4)
        for x in range(13):
            dx = abs(x - 6)
            if dx + dy <= 2:
                col = ACCENT_WHITE if (dx == 0 and y <= 4) else (ACCENT_GLOW if dx + dy <= 1 else ACCENT_BRIGHT)
                px(img, x, y, col)
            elif dx + dy == 3:
                px(img, x, y, ACCENT_MID if y <= 5 else ACCENT_DARK)
            elif dx + dy == 4:
                px(img, x, y, GOLD_HIGHLIGHT if y <= 3 else (GOLD_BRIGHT if y <= 5 else GOLD_MID))
            elif dx + dy == 5:
                px(img, x, y, GOLD_MID if y <= 5 else BRONZE_DARK)
            elif dx + dy == 6:
                px(img, x, y, OBSIDIAN)
    px(img, 0, 4, OBSIDIAN)
    px(img, 12, 4, OBSIDIAN)
    px(img, 1, 4, GOLD_BRIGHT)
    px(img, 11, 4, GOLD_BRIGHT)

    for y in range(5):
        for x in range(5):
            d = abs(x - 2) + abs(y - 2)
            if d == 0:
                px(img, 16 + x, y, ACCENT_WHITE)
            elif d == 1:
                px(img, 16 + x, y, ACCENT_BRIGHT)
            elif d == 2:
                px(img, 16 + x, y, ACCENT_DARK)

    for i in range(7):
        px(img, 24 + 3, i, ACCENT_BRIGHT if abs(i - 3) <= 2 else ACCENT_MID)
        px(img, 24 + i, 3, ACCENT_BRIGHT if abs(i - 3) <= 2 else ACCENT_MID)
    px(img, 24 + 3, 3, ACCENT_WHITE)
    for dx, dy in [(2, 2), (4, 2), (2, 4), (4, 4)]:
        px(img, 24 + dx, dy, GOLD_HIGHLIGHT)

    kx, ky, kw, kh = 0, 12, 16, 14
    fill_rect(img, kx + 2, ky + 2, kx + kw - 2, ky + kh - 2, KEYCAP_BG)
    fill_rect(img, kx + 2, ky + 2, kx + kw - 2, ky + kh - 3, KEYCAP_INNER)
    hline(img, kx + 1, kx + kw - 2, ky, OBSIDIAN)
    hline(img, kx + 1, kx + kw - 2, ky + kh - 1, OBSIDIAN)
    vline(img, kx, ky + 1, ky + kh - 2, OBSIDIAN)
    vline(img, kx + kw - 1, ky + 1, ky + kh - 2, OBSIDIAN)

    hline(img, kx + 1, kx + kw - 2, ky + 1, KEYCAP_RIM_LIGHT)
    hline(img, kx + 1, kx + kw - 2, ky + kh - 2, KEYCAP_RIM_DARK)
    vline(img, kx + 1, ky + 1, ky + kh - 2, KEYCAP_RIM_MID)
    vline(img, kx + kw - 2, ky + 1, ky + kh - 2, KEYCAP_RIM_MID)
    px(img, kx, ky, TRANSPARENT)
    px(img, kx + kw - 1, ky, TRANSPARENT)
    px(img, kx, ky + kh - 1, TRANSPARENT)
    px(img, kx + kw - 1, ky + kh - 1, TRANSPARENT)

    arrows = [(18, True, False), (28, True, True), (38, False, False), (48, False, True)]
    for ax, is_up, hovered in arrows:
        ay = 12
        fill_rect(img, ax + 1, ay + 1, ax + 9, ay + 9, CHARCOAL_SOFT if hovered else CHARCOAL_SOLID)
        hline(img, ax, ax + 9, ay, OBSIDIAN)
        hline(img, ax, ax + 9, ay + 9, OBSIDIAN)
        vline(img, ax, ay, ay + 9, OBSIDIAN)
        vline(img, ax + 9, ay, ay + 9, OBSIDIAN)
        rim = GOLD_BRIGHT if hovered else GOLD_MID
        hline(img, ax + 1, ax + 8, ay + 1, rim)
        hline(img, ax + 1, ax + 8, ay + 8, BRONZE_DARK)
        vline(img, ax + 1, ay + 1, ay + 8, rim)
        vline(img, ax + 8, ay + 1, ay + 8, BRONZE_DARK)
        chev_col = GOLD_HIGHLIGHT if hovered else GOLD_LIGHT
        if is_up:
            pts = [(4, 3), (5, 3), (3, 4), (4, 4), (5, 4), (6, 4), (2, 5), (3, 5), (6, 5), (7, 5), (2, 6), (7, 6)]
        else:
            pts = [(2, 3), (7, 3), (2, 4), (3, 4), (6, 4), (7, 4), (3, 5), (4, 5), (5, 5), (6, 5), (4, 6), (5, 6)]
        for dx, dy in pts:
            px(img, ax + dx, ay + dy, chev_col)

    sx = 58
    for y in range(16):
        px(img, sx + 0, y, OBSIDIAN)
        px(img, sx + 5, y, OBSIDIAN)
        if y == 0 or y == 15:
            for x in range(1, 5):
                px(img, sx + x, y, OBSIDIAN)
        elif y == 1:
            for x in range(1, 5):
                px(img, sx + x, y, ACCENT_GLOW)
        elif y == 14:
            for x in range(1, 5):
                px(img, sx + x, y, ACCENT_DARK)
        else:
            px(img, sx + 1, y, ACCENT_BRIGHT)
            px(img, sx + 2, y, ACCENT_GLOW)
            px(img, sx + 3, y, ACCENT_BRIGHT)
            px(img, sx + 4, y, ACCENT_MID)

    return img


# --- 32x32 Pixel-Art Engine ---------------------------------------------------------------------

class Layer32:
    """32x32 pixel-art rasterizer with ramp shading, SDF strokes, and crisp 4-connected outlines."""

    def __init__(self):
        self.buf = [[TRANSPARENT for _ in range(32)] for _ in range(32)]

    def set(self, x, y, col, erase=False):
        ix, iy = int(x), int(y)
        if 0 <= ix < 32 and 0 <= iy < 32 and (erase or col[3] > 0):
            self.buf[iy][ix] = col

    def get(self, x, y):
        if 0 <= x < 32 and 0 <= y < 32:
            return self.buf[y][x]
        return TRANSPARENT

    def hline(self, x0, x1, y, col):
        lo, hi = min(int(x0), int(x1)), max(int(x0), int(x1))
        erase = col[3] == 0
        for px_ in range(lo, hi + 1):
            self.set(px_, y, col, erase=erase)

    def vline(self, x, y0, y1, col):
        lo, hi = min(int(y0), int(y1)), max(int(y0), int(y1))
        erase = col[3] == 0
        for py in range(lo, hi + 1):
            self.set(x, py, col, erase=erase)

    def box(self, x, y, w, h, col):
        erase = col[3] == 0
        for py in range(y, y + h):
            for px_ in range(x, x + w):
                self.set(px_, py, col, erase=erase)

    def rbox(self, x, y, w, h, r, col):
        for py in range(y, y + h):
            for px_ in range(x, x + w):
                dx = max(0, (x + r) - px_, px_ - (x + w - 1 - r))
                dy = max(0, (y + r) - py, py - (y + h - 1 - r))
                if dx * dx + dy * dy <= r * r + 0.25:
                    self.set(px_, py, col)

    def shaded_rbox(self, x, y, w, h, r, ramp):
        deep, dark, mid, light, peak = ramp
        self.rbox(x, y, w, h, r, mid)
        for py in range(y, y + h):
            for px_ in range(x, x + w):
                if self.get(px_, py)[3] == 0:
                    continue
                if py == y or px_ == x:
                    self.set(px_, py, light)
                elif py == y + h - 1 or px_ == x + w - 1:
                    self.set(px_, py, dark)
                elif px_ + py <= x + y + 2 and (py == y + 1 or px_ == x + 1):
                    self.set(px_, py, peak)
                elif px_ >= x + w - 2 and py >= y + h - 2:
                    self.set(px_, py, deep)

    def shaded_box(self, x, y, w, h, ramp):
        self.shaded_rbox(x, y, w, h, 0, ramp)

    def disc(self, cx, cy, r, col):
        r2 = (r + 0.15) ** 2
        for py in range(max(0, int(cy - r - 1)), min(32, int(cy + r + 2))):
            for px_ in range(max(0, int(cx - r - 1)), min(32, int(cx + r + 2))):
                if (px_ - cx) ** 2 + (py - cy) ** 2 <= r2:
                    self.set(px_, py, col)

    def ellipse(self, cx, cy, rx, ry, col):
        for py in range(max(0, int(cy - ry - 1)), min(32, int(cy + ry + 2))):
            for px_ in range(max(0, int(cx - rx - 1)), min(32, int(cx + rx + 2))):
                if ((px_ - cx) / max(0.5, rx)) ** 2 + ((py - cy) / max(0.5, ry)) ** 2 <= 1.04:
                    self.set(px_, py, col)

    def shaded_disc(self, cx, cy, r, ramp):
        deep, dark, mid, light, peak = ramp
        r2 = (r + 0.15) ** 2
        for py in range(max(0, int(cy - r - 1)), min(32, int(cy + r + 2))):
            for px_ in range(max(0, int(cx - r - 1)), min(32, int(cx + r + 2))):
                d2 = (px_ - cx) ** 2 + (py - cy) ** 2
                if d2 <= r2:
                    nx = (px_ - cx) / max(1.0, r)
                    ny = (py - cy) / max(1.0, r)
                    lit = -0.58 * nx - 0.58 * ny
                    if math.sqrt(d2) > r - 1.1 and lit < -0.15:
                        col = deep
                    elif lit > 0.62 and (px_ - cx + r * 0.35) ** 2 + (py - cy + r * 0.35) ** 2 <= max(1.5, (r * 0.36) ** 2):
                        col = peak
                    elif lit > 0.18:
                        col = light
                    elif lit > -0.24:
                        col = mid
                    else:
                        col = dark
                    self.set(px_, py, col)

    def shaded_ellipse(self, cx, cy, rx, ry, ramp):
        deep, dark, mid, light, peak = ramp
        for py in range(max(0, int(cy - ry - 1)), min(32, int(cy + ry + 2))):
            for px_ in range(max(0, int(cx - rx - 1)), min(32, int(cx + rx + 2))):
                nx = (px_ - cx) / max(0.5, rx)
                ny = (py - cy) / max(0.5, ry)
                d = nx * nx + ny * ny
                if d <= 1.04:
                    lit = -0.58 * nx - 0.58 * ny
                    if d > 0.72 and lit < -0.15:
                        col = deep
                    elif d < 0.32 and lit > 0.32:
                        col = peak
                    elif lit > 0.18:
                        col = light
                    elif lit > -0.25:
                        col = mid
                    else:
                        col = dark
                    self.set(px_, py, col)

    def ring(self, cx, cy, r_out, r_in, col):
        for py in range(max(0, int(cy - r_out - 1)), min(32, int(cy + r_out + 2))):
            for px_ in range(max(0, int(cx - r_out - 1)), min(32, int(cx + r_out + 2))):
                d = math.hypot(px_ - cx, py - cy)
                if r_in - 0.2 <= d <= r_out + 0.15:
                    self.set(px_, py, col)

    def shaded_ring(self, cx, cy, r_out, r_in, ramp):
        deep, dark, mid, light, peak = ramp
        for py in range(max(0, int(cy - r_out - 1)), min(32, int(cy + r_out + 2))):
            for px_ in range(max(0, int(cx - r_out - 1)), min(32, int(cx + r_out + 2))):
                d = math.hypot(px_ - cx, py - cy)
                if r_in - 0.2 <= d <= r_out + 0.15:
                    nx = (px_ - cx) / max(1.0, r_out)
                    ny = (py - cy) / max(1.0, r_out)
                    lit = -0.58 * nx - 0.58 * ny
                    if lit > 0.55:
                        col = peak
                    elif lit > 0.15:
                        col = light
                    elif lit > -0.25:
                        col = mid
                    else:
                        col = dark if lit > -0.5 else deep
                    self.set(px_, py, col)

    def line(self, x0, y0, x1, y1, col, thickness=2):
        radius = (thickness - 1) * 0.5 + 0.35
        vx, vy = x1 - x0, y1 - y0
        l2 = vx * vx + vy * vy
        minx = max(0, int(min(x0, x1) - thickness - 1))
        maxx = min(31, int(max(x0, x1) + thickness + 1))
        miny = max(0, int(min(y0, y1) - thickness - 1))
        maxy = min(31, int(max(y0, y1) + thickness + 1))
        for py in range(miny, maxy + 1):
            for px_ in range(minx, maxx + 1):
                if l2 == 0:
                    d = math.hypot(px_ - x0, py - y0)
                else:
                    t = max(0.0, min(1.0, ((px_ - x0) * vx + (py - y0) * vy) / l2))
                    d = math.hypot(px_ - (x0 + t * vx), py - (y0 + t * vy))
                if d <= radius:
                    self.set(px_, py, col)

    def poly(self, pts, col):
        n = len(pts)
        minx = max(0, int(min(p[0] for p in pts)) - 1)
        maxx = min(31, int(max(p[0] for p in pts)) + 1)
        miny = max(0, int(min(p[1] for p in pts)) - 1)
        maxy = min(31, int(max(p[1] for p in pts)) + 1)
        for py in range(miny, maxy + 1):
            y = py + 0.15
            nodes = []
            j = n - 1
            for i in range(n):
                xi, yi = pts[i]
                xj, yj = pts[j]
                if (yi < y <= yj) or (yj < y <= yi):
                    nodes.append(xi + (y - yi) / (yj - yi) * (xj - xi))
                j = i
            nodes.sort()
            for k in range(0, len(nodes) - 1, 2):
                x_s = max(minx, int(math.ceil(nodes[k] - 0.5)))
                x_e = min(maxx, int(math.floor(nodes[k + 1] + 0.5)))
                for px_ in range(x_s, x_e + 1):
                    self.set(px_, py, col)

    def heart(self, cx, cy, rx, ry, ramp):
        deep, dark, mid, light, peak = ramp
        for py in range(1, 31):
            for px_ in range(1, 31):
                nx = (px_ - cx) / rx
                ny = -(py - cy) / ry + 0.15
                val = (nx * nx + ny * ny - 1.0) ** 3 - nx * nx * (ny ** 3)
                if val <= 0.0:
                    lit = -0.5 * nx + 0.5 * ny
                    if nx < -0.18 and ny > 0.28 and nx * nx + (ny - 0.45) ** 2 < 0.22:
                        col = peak
                    elif lit > 0.18:
                        col = light
                    elif lit > -0.25:
                        col = mid
                    elif val > -0.14:
                        col = deep
                    else:
                        col = dark
                    self.set(px_, py, col)

    def star(self, cx, cy, r_out, r_in, points, ramp, rot=-math.pi / 2):
        pts = []
        for i in range(points * 2):
            ang = rot + i * math.pi / points
            r = r_out if i % 2 == 0 else r_in
            pts.append((cx + math.cos(ang) * r, cy + math.sin(ang) * r))
        self.poly(pts, ramp[2])
        for py in range(1, 31):
            for px_ in range(1, 31):
                if self.get(px_, py)[3] > 0:
                    if (px_ - cx) + (py - cy) < -1.5:
                        self.set(px_, py, ramp[3] if math.hypot(px_ - cx, py - cy) > r_in * 0.6 else ramp[4])
                    elif (px_ - cx) + (py - cy) > r_out * 0.45:
                        self.set(px_, py, ramp[1])

    def outline(self, col=IC_OUTLINE, mode=4):
        src = [row[:] for row in self.buf]
        offsets = [(-1, 0), (1, 0), (0, -1), (0, 1)]
        if mode == 8:
            offsets += [(-1, -1), (1, -1), (-1, 1), (1, 1)]
        for y in range(32):
            for x in range(32):
                if src[y][x][3] == 0:
                    for dx, dy in offsets:
                        nx, ny = x + dx, y + dy
                        if 0 <= nx < 32 and 0 <= ny < 32 and src[ny][nx][3] > 0:
                            self.buf[y][x] = col
                            break
        return self

    def merge(self, other):
        for y in range(32):
            for x in range(32):
                col = other.buf[y][x]
                if col[3] > 0:
                    self.buf[y][x] = col
        return self

    def draw_into(self, atlas, col_idx, row_idx):
        ox, oy = col_idx * 32, row_idx * 32
        for y in range(32):
            for x in range(32):
                c_ = self.buf[y][x]
                if c_[3] > 0:
                    atlas.putpixel((ox + x, oy + y), c_)


def icon_compose(*layers, mode=4):
    """Creates layered 32x32 sprite where each layer gets its own 4-connected crisp outline."""
    out = Layer32()
    for fn in layers:
        l = Layer32()
        fn(l)
        l.outline(IC_OUTLINE, mode=mode)
        out.merge(l)
    return out


# Reusable composite icon shapes (built cleanly for 32x32 clarity)
def draw_speech_bubble(l, x, y, w, h, ramp, tail="left", dots=True, dot_col=IC_INK):
    l.shaded_rbox(x, y, w, h, 4, ramp)
    if tail == "left":
        l.poly([(x + 4, y + h - 1), (x + 11, y + h - 1), (x + 3, y + h + 5)], ramp[1])
        l.poly([(x + 5, y + h - 2), (x + 10, y + h - 2), (x + 4, y + h + 3)], ramp[2])
    elif tail == "right":
        l.poly([(x + w - 11, y + h - 1), (x + w - 4, y + h - 1), (x + w - 3, y + h + 5)], ramp[1])
        l.poly([(x + w - 10, y + h - 2), (x + w - 5, y + h - 2), (x + w - 4, y + h + 3)], ramp[2])
    if dots:
        cy = y + h // 2
        cx = x + w // 2
        step = max(4, w // 5)
        for dx in (-step, 0, step):
            l.box(cx + dx - 1, cy - 1, 2, 2, dot_col)


def draw_scroll(l, x, y, w, h, seal_ramp=None):
    # Main parchment sheet + top/bottom curled rods
    l.shaded_box(x + 2, y + 3, w - 4, h - 6, R_PAPER)
    l.shaded_rbox(x, y, w, 5, 2, R_PAPER)
    l.box(x + 1, y + 1, 2, 3, R_GOLD[2])
    l.box(x + w - 3, y + 1, 2, 3, R_GOLD[2])
    l.shaded_rbox(x, y + h - 5, w, 5, 2, R_PAPER)
    l.box(x + 1, y + h - 4, 2, 3, R_GOLD[2])
    l.box(x + w - 3, y + h - 4, 2, 3, R_GOLD[2])
    l.hline(x + 3, x + w - 4, y + 4, R_PAPER[0])
    l.hline(x + 3, x + w - 4, y + h - 5, R_PAPER[0])
    if seal_ramp:
        l.shaded_disc(x + w - 5, y + h - 7, 3.5, seal_ramp)


def draw_book_open(l, ramp_cover=R_LEATHER):
    l.shaded_rbox(2, 7, 28, 19, 2, ramp_cover)
    l.shaded_box(4, 6, 11, 18, R_PAPER)
    l.shaded_box(17, 6, 11, 18, R_PAPER)
    l.box(15, 6, 2, 18, R_PAPER[0])
    l.box(15, 23, 2, 3, R_RUBY[2])
    l.box(14, 25, 2, 3, R_RUBY[3])
    for ry in (9, 13, 17, 20):
        l.hline(6, 12, ry, IC_INK)
        l.hline(19, 25, ry, IC_INK)


def draw_book_closed(l, cover_ramp=R_LEATHER, clasp_ramp=R_GOLD):
    l.shaded_rbox(5, 3, 21, 25, 2, cover_ramp)
    l.box(6, 4, 3, 23, cover_ramp[1])
    l.vline(9, 4, 26, cover_ramp[0])
    # Exposed page bottom/right edge
    l.box(8, 25, 17, 3, R_PAPER[2])
    l.hline(9, 24, 26, R_PAPER[1])
    # Gold spine ribs & clasp
    for gy in (7, 15, 22):
        l.box(5, gy, 4, 2, clasp_ramp[3])
    l.shaded_rbox(22, 12, 5, 7, 1, clasp_ramp)
    l.box(13, 7, 8, 5, R_PAPER[2])
    l.hline(14, 19, 9, clasp_ramp[1])


def draw_person(l, cx, cy, tunic_ramp=R_VERDIGRIS, hair_ramp=R_WOOD, head_r=4.2):
    # Shoulders/tunic
    l.poly([(cx - 7, cy + 12), (cx + 7, cy + 12), (cx + 6, cy + 5), (cx - 6, cy + 5)], tunic_ramp[2])
    l.poly([(cx - 7, cy + 12), (cx, cy + 12), (cx, cy + 5), (cx - 6, cy + 5)], tunic_ramp[3])
    l.shaded_disc(cx, cy, head_r, R_PAPER)
    l.ellipse(cx, cy - head_r + 1.2, head_r - 0.3, 1.8, hair_ramp[2])


def draw_house(l, roof_ramp=R_RUBY, wall_ramp=R_PAPER, door_ramp=R_WOOD, cx=16, base_y=27, w=20, wall_h=10):
    hw = w // 2
    l.shaded_box(cx - hw + 2, base_y - wall_h, w - 4, wall_h, wall_ramp)
    # Timber framing
    l.vline(cx - hw + 2, base_y - wall_h, base_y - 1, door_ramp[1])
    l.vline(cx + hw - 3, base_y - wall_h, base_y - 1, door_ramp[1])
    # Door & warm lit window
    l.shaded_box(cx - 2, base_y - 7, 5, 7, door_ramp)
    l.box(cx + 1, base_y - 4, 1, 1, R_GOLD[4])
    l.box(cx + 4, base_y - 8, 3, 4, R_AMBER[3])
    l.box(cx + 4, base_y - 8, 1, 2, R_AMBER[4])
    # Pitched roof
    peak_y = base_y - wall_h - 9
    l.poly([(cx - hw - 1, base_y - wall_h + 1), (cx, peak_y), (cx + hw + 1, base_y - wall_h + 1)], roof_ramp[2])
    l.poly([(cx - hw - 1, base_y - wall_h + 1), (cx, peak_y), (cx, base_y - wall_h + 1)], roof_ramp[3])
    l.line(cx - hw - 1, base_y - wall_h + 1, cx, peak_y, roof_ramp[4], 2)
    l.line(cx, peak_y, cx + hw + 1, base_y - wall_h + 1, roof_ramp[1], 2)


def draw_sword(l, x0, y0, x1, y1, blade_ramp=R_PEWTER, hilt_ramp=R_GOLD):
    dx, dy = x1 - x0, y1 - y0
    mx, my = x0 + dx * 0.25, y0 + dy * 0.25
    # Blade from (mx,my) to tip (x1,y1)
    l.line(mx, my, x1, y1, blade_ramp[2], 4)
    l.line(mx - 0.7, my - 0.7, x1 - 0.7, y1 - 0.7, blade_ramp[4], 1.6)
    l.line(mx + 0.7, my + 0.7, x1 + 0.7, y1 + 0.7, blade_ramp[1], 1.6)
    # Handle & pommel
    l.line(x0, y0, mx, my, R_LEATHER[1], 2.5)
    l.shaded_disc(x0, y0, 2.2, hilt_ramp)
    # Crossguard perpendicular
    px_, py_ = -dy, dx
    plen = max(1.0, math.hypot(px_, py_))
    ux, uy = px_ / plen * 4.5, py_ / plen * 4.5
    l.line(mx - ux, my - uy, mx + ux, my + uy, hilt_ramp[3], 2.5)


def draw_shield(l, cx=16, cy=16, rx=10, ry=12, outer_ramp=R_GOLD, inner_ramp=R_PEWTER):
    def pts(sx, sy):
        return [
            (cx - sx, cy - sy + 1),
            (cx, cy - sy - 1),
            (cx + sx, cy - sy + 1),
            (cx + sx - 1, cy + sy * 0.2),
            (cx, cy + sy),
            (cx - sx + 1, cy + sy * 0.2),
        ]
    l.poly(pts(rx, ry), outer_ramp[2])
    l.poly(pts(rx - 2.5, ry - 2.5), inner_ramp[2])
    # Left-side shield specular sheen
    for py in range(max(1, int(cy - ry)), min(31, int(cy + ry))):
        for px_ in range(max(1, int(cx - rx)), cx):
            col = l.get(px_, py)
            if col == inner_ramp[2]:
                l.set(px_, py, inner_ramp[3])
            elif col == outer_ramp[2] and py < cy:
                l.set(px_, py, outer_ramp[4])


def draw_badge_check(l, cx=24, cy=24):
    l.shaded_disc(cx, cy, 5, R_EMERALD)
    l.line(cx - 2.5, cy + 0.2, cx - 0.5, cy + 2.2, R_PAPER[4], 1.8)
    l.line(cx - 0.5, cy + 2.2, cx + 2.8, cy - 2.0, R_PAPER[4], 1.8)


def draw_badge_cross(l, cx=24, cy=24):
    l.shaded_disc(cx, cy, 5, R_RUBY)
    l.line(cx - 2.2, cy - 2.2, cx + 2.2, cy + 2.2, R_PAPER[4], 1.8)
    l.line(cx - 2.2, cy + 2.2, cx + 2.2, cy - 2.2, R_PAPER[4], 1.8)


def draw_badge_plus(l, cx=24, cy=24):
    l.shaded_disc(cx, cy, 5, R_GOLD)
    l.hline(cx - 3, cx + 3, cy, IC_OUTLINE)
    l.vline(cx, cy - 3, cy + 3, IC_OUTLINE)


def generate_icons():
    """512x512 atlas (16x16 grid of crisp 32x32 Stoneborn pixel-art icons, zero blue)."""
    atlas = new_img(512, 512)
    painters = {}

    def reg(col, row):
        def deco(fn):
            painters[(col, row)] = fn
            return fn
        return deco

    # --- ROW 0: Categories & Core ---------------------------------------------------------------
    @reg(0, 0)  # CONVERSATIONS
    def _():
        def back(l):
            draw_speech_bubble(l, 10, 4, 18, 13, R_BRONZE, tail="right", dots=False)
        def front(l):
            draw_speech_bubble(l, 3, 9, 20, 15, R_PAPER, tail="left", dots=True, dot_col=IC_INK)
        return icon_compose(back, front)

    @reg(1, 0)  # STORIES (theater masks)
    def _():
        def back(l):
            l.shaded_ellipse(21, 18, 8, 9, R_BRONZE)
            l.box(17, 15, 2, 2, IC_OUTLINE)
            l.box(23, 15, 2, 2, IC_OUTLINE)
            l.poly([(17, 23), (21, 20), (25, 23), (24, 24), (21, 22), (18, 24)], IC_OUTLINE)
        def front(l):
            l.shaded_ellipse(12, 13, 8, 9, R_GOLD)
            l.box(8, 10, 2, 2, IC_OUTLINE)
            l.box(14, 10, 2, 2, IC_OUTLINE)
            l.poly([(8, 15), (12, 19), (16, 15), (15, 17), (12, 18), (9, 17)], IC_OUTLINE)
        return icon_compose(back, front)

    @reg(2, 0)  # INFORMATION (open book)
    def _():
        return icon_compose(lambda l: draw_book_open(l, R_LEATHER))

    @reg(3, 0)  # RELATIONSHIPS (twin gold & ruby hearts)
    def _():
        def back(l):
            l.heart(20, 17, 6.2, 6.2, R_GOLD)
        def front(l):
            l.heart(12, 15, 7.2, 7.2, R_RUBY)
        return icon_compose(back, front)

    @reg(4, 0)  # ACTIVITIES (compass & sparkles)
    def _():
        def p(l):
            l.star(14, 16, 10, 3.5, 4, R_GOLD)
            l.star(24, 8, 5, 1.8, 4, R_AMBER)
            l.star(7, 25, 4, 1.5, 4, R_PAPER)
        return icon_compose(p)

    @reg(5, 0)  # ACTIONS (leather satchel)
    def _():
        def p(l):
            l.shaded_rbox(4, 10, 24, 17, 3, R_LEATHER)
            l.shaded_rbox(5, 8, 22, 9, 3, R_WOOD)
            l.line(10, 8, 16, 3, R_LEATHER[2], 2.5)
            l.line(16, 3, 22, 8, R_LEATHER[2], 2.5)
            l.shaded_box(14, 15, 4, 5, R_GOLD)
        return icon_compose(p)

    @reg(6, 0)  # WORK (pickaxe)
    def _():
        def handle(l):
            l.line(5, 26, 23, 8, R_WOOD[2], 3)
            l.line(6, 25, 22, 9, R_WOOD[3], 1.5)
        def head(l):
            l.poly([(11, 5), (21, 5), (27, 11), (27, 21), (24, 19), (23, 12), (19, 9), (12, 8)], R_PEWTER[2])
            l.poly([(12, 6), (20, 6), (24, 10), (19, 8)], R_PEWTER[4])
            l.shaded_box(20, 7, 4, 4, R_PEWTER)
        return icon_compose(handle, head)

    @reg(7, 0)  # QUESTS (wax-sealed scroll with !)
    def _():
        def s(l):
            draw_scroll(l, 5, 3, 20, 25, seal_ramp=R_RUBY)
            l.box(13, 10, 4, 7, R_GOLD[2])
            l.box(13, 10, 3, 6, R_GOLD[3])
            l.box(13, 19, 4, 3, R_GOLD[2])
        return icon_compose(s)

    @reg(8, 0)  # CHAT_BUBBLES (twin amber & parchment bubbles)
    def _():
        def back(l):
            draw_speech_bubble(l, 11, 4, 17, 12, R_GOLD, tail="right", dots=True, dot_col=IC_INK)
        def front(l):
            draw_speech_bubble(l, 3, 12, 17, 12, R_PAPER, tail="left", dots=True, dot_col=IC_INK)
        return icon_compose(back, front)

    @reg(9, 0)  # CRIME (justice scales)
    def _():
        def p(l):
            l.box(14, 5, 4, 21, R_GOLD[2])
            l.vline(15, 6, 24, R_GOLD[4])
            l.shaded_rbox(9, 25, 14, 4, 1, R_BRONZE)
            l.line(5, 8, 27, 8, R_GOLD[3], 2.5)
            l.shaded_disc(16, 7, 2.5, R_GOLD)
            l.line(7, 9, 4, 18, R_PEWTER[3], 1.2)
            l.line(7, 9, 10, 18, R_PEWTER[3], 1.2)
            l.shaded_rbox(3, 18, 8, 4, 2, R_GOLD)
            l.line(25, 9, 22, 18, R_PEWTER[3], 1.2)
            l.line(25, 9, 28, 18, R_PEWTER[3], 1.2)
            l.shaded_rbox(21, 18, 8, 4, 2, R_GOLD)
        return icon_compose(p)

    @reg(10, 0)  # STANDING (royal crown)
    def _():
        def p(l):
            l.poly([(4, 23), (3, 10), (9, 16), (16, 7), (23, 16), (29, 10), (28, 23)], R_GOLD[2])
            l.poly([(5, 22), (4, 12), (10, 17), (16, 9), (16, 22)], R_GOLD[3])
            l.shaded_rbox(4, 21, 24, 5, 1, R_GOLD)
            l.shaded_disc(16, 17, 2.2, R_RUBY)
            l.box(7, 22, 3, 2, R_EMERALD[3])
            l.box(22, 22, 3, 2, R_EMERALD[3])
            l.disc(16, 7, 1.5, R_GOLD[4])
            l.disc(4, 10, 1.3, R_GOLD[4])
            l.disc(28, 10, 1.3, R_GOLD[4])
        return icon_compose(p)

    @reg(11, 0)  # FAMILY_TREE (golden oak)
    def _():
        def p(l):
            l.box(13, 17, 6, 11, R_WOOD[2])
            l.vline(14, 17, 27, R_WOOD[3])
            l.poly([(11, 28), (15, 24), (17, 24), (21, 28)], R_WOOD[1])
            l.shaded_disc(11, 13, 6, R_GOLD)
            l.shaded_disc(21, 13, 6, R_GOLD)
            l.shaded_disc(16, 9, 7, R_GOLD)
            l.disc(11, 10, 1.5, R_RUBY[3])
            l.disc(21, 11, 1.5, R_RUBY[3])
            l.disc(16, 7, 1.5, R_RUBY[3])
        return icon_compose(p)

    @reg(12, 0)  # SOCIAL_JOURNAL (leather book & gold clasp)
    def _():
        return icon_compose(lambda l: draw_book_closed(l, R_LEATHER, R_GOLD))

    @reg(13, 0)  # CAMPFIRE_NIGHT (flame & crossed logs)
    def _():
        def logs(l):
            l.line(6, 26, 25, 20, R_WOOD[1], 4)
            l.line(6, 20, 25, 26, R_WOOD[2], 4)
        def flame(l):
            l.poly([(16, 3), (23, 13), (22, 21), (10, 21), (9, 13)], R_AMBER[2])
            l.poly([(16, 6), (20, 15), (19, 20), (13, 20), (12, 15)], R_AMBER[3])
            l.poly([(16, 11), (18, 18), (14, 18)], R_AMBER[4])
        return icon_compose(logs, flame)

    @reg(14, 0)  # TOWNSTEAD_LANTERN (brass hanging lantern)
    def _():
        def p(l):
            l.ring(16, 5, 3, 1.4, R_GOLD[2])
            l.shaded_rbox(10, 7, 12, 3, 1, R_CHARCOAL)
            l.shaded_rbox(10, 10, 12, 12, 1, R_AMBER)
            l.box(13, 12, 6, 8, R_AMBER[4])
            l.vline(10, 10, 21, R_GOLD[2])
            l.vline(21, 10, 21, R_GOLD[2])
            l.vline(16, 10, 21, R_GOLD[1])
            l.shaded_rbox(9, 22, 14, 4, 1, R_GOLD)
        return icon_compose(p)

    @reg(15, 0)  # GROUP (multi-speaker duo)
    def _():
        def back(l):
            draw_person(l, 21, 11, R_BRONZE, R_CHARCOAL, head_r=3.8)
        def front(l):
            draw_person(l, 11, 13, R_VERDIGRIS, R_WOOD, head_r=4.2)
        return icon_compose(back, front)

    # --- ROW 1: Social Categories & Conversational Topics ----------------------------------------
    @reg(0, 1)  # JOKE (laughing star + grin mask)
    def _():
        def p(l):
            l.shaded_disc(16, 16, 11, R_GOLD)
            l.poly([(9, 13), (11, 11), (13, 13)], IC_OUTLINE)
            l.poly([(19, 13), (21, 11), (23, 13)], IC_OUTLINE)
            l.poly([(9, 18), (23, 18), (20, 23), (12, 23)], IC_OUTLINE)
            l.poly([(11, 19), (21, 19), (19, 22), (13, 22)], R_PAPER[4])
        return icon_compose(p)

    @reg(1, 1)  # LOCATION (map pin)
    def _():
        def p(l):
            l.poly([(16, 28), (7, 15), (7, 8), (16, 4), (25, 8), (25, 15)], R_RUBY[2])
            l.shaded_disc(16, 12, 9, R_RUBY)
            l.shaded_disc(16, 12, 4, R_PAPER)
        return icon_compose(p)

    @reg(2, 1)  # RUMORS (megaphone & sound rays)
    def _():
        def p(l):
            l.shaded_disc(9, 16, 4.5, R_GOLD)
            l.poly([(9, 13), (23, 7), (23, 25), (9, 19)], R_AMBER[2])
            l.poly([(9, 13), (23, 7), (23, 14), (9, 16)], R_AMBER[3])
            l.box(7, 19, 4, 7, R_WOOD[2])
            l.line(25, 11, 27, 9, R_GOLD[4], 2)
            l.line(26, 16, 28, 16, R_GOLD[4], 2)
            l.line(25, 21, 27, 23, R_GOLD[4], 2)
        return icon_compose(p)

    @reg(3, 1)  # STORY (gold embossed book)
    def _():
        def p(l):
            draw_book_closed(l, R_GOLD, R_PAPER)
        return icon_compose(p)

    @reg(4, 1)  # MIND (warm parchment thought cloud)
    def _():
        def p(l):
            l.shaded_disc(11, 14, 5.5, R_PAPER)
            l.shaded_disc(21, 14, 5.5, R_PAPER)
            l.shaded_disc(16, 10, 6.5, R_PAPER)
            l.box(10, 12, 12, 8, R_PAPER[3])
            l.shaded_disc(9, 23, 2.3, R_PAPER)
            l.shaded_disc(5, 27, 1.4, R_PAPER)
        return icon_compose(p)

    @reg(5, 1)  # HEART (single bright ruby heart)
    def _():
        return icon_compose(lambda l: l.heart(16, 16, 10, 10, R_RUBY))

    @reg(6, 1)  # GIFT (crimson parcel & gold ribbon)
    def _():
        def p(l):
            l.shaded_rbox(5, 11, 22, 16, 2, R_RUBY)
            l.shaded_rbox(4, 9, 24, 5, 1, R_RUBY)
            l.box(14, 9, 4, 18, R_GOLD[3])
            l.hline(5, 26, 14, R_RUBY[0])
            l.ring(13, 6, 3.2, 1.3, R_GOLD[3])
            l.ring(19, 6, 3.2, 1.3, R_GOLD[3])
            l.shaded_disc(16, 8, 2, R_GOLD)
        return icon_compose(p)

    @reg(7, 1)  # TRADE (faceted emerald gem)
    def _():
        def p(l):
            pts = [(16, 3), (26, 11), (26, 21), (16, 29), (6, 21), (6, 11)]
            l.poly(pts, R_EMERALD[2])
            l.poly([(16, 3), (26, 11), (16, 13), (6, 11)], R_EMERALD[3])
            l.poly([(16, 8), (21, 13), (21, 19), (16, 24), (11, 19), (11, 13)], R_EMERALD[4])
            l.poly([(16, 29), (26, 21), (19, 19)], R_EMERALD[1])
        return icon_compose(p)

    @reg(8, 1)  # JOKE_CREATIVE (jester cap)
    def _():
        def p(l):
            l.poly([(6, 22), (16, 12), (26, 22)], R_GOLD[2])
            l.poly([(16, 22), (13, 5), (5, 9), (8, 19)], R_RUBY[2])
            l.poly([(16, 22), (19, 5), (27, 9), (24, 19)], R_VERDIGRIS[2])
            l.shaded_rbox(6, 20, 20, 5, 2, R_GOLD)
            l.shaded_disc(5, 9, 2.2, R_GOLD)
            l.shaded_disc(27, 9, 2.2, R_GOLD)
        return icon_compose(p)

    @reg(9, 1)  # JOKE_ANIMAL (golden paw)
    def _():
        def p(l):
            l.shaded_ellipse(16, 20, 6.5, 5.5, R_GOLD)
            for cx, cy in [(8, 12), (13, 7), (19, 7), (24, 12)]:
                l.shaded_ellipse(cx, cy, 2.3, 3.0, R_GOLD)
        return icon_compose(p)

    @reg(10, 1)  # JOKE_MONSTER (creeper face)
    def _():
        def p(l):
            l.shaded_rbox(5, 5, 22, 22, 2, R_EMERALD)
            l.box(9, 10, 5, 5, IC_OUTLINE)
            l.box(18, 10, 5, 5, IC_OUTLINE)
            l.box(13, 15, 6, 4, IC_OUTLINE)
            l.box(11, 18, 10, 4, IC_OUTLINE)
            l.box(11, 21, 3, 4, IC_OUTLINE)
            l.box(18, 21, 3, 4, IC_OUTLINE)
        return icon_compose(p)

    @reg(11, 1)  # STORY_EXPLORE (map with X)
    def _():
        def p(l):
            l.shaded_rbox(4, 6, 24, 20, 2, R_PAPER)
            l.vline(12, 6, 25, R_PAPER[0])
            l.vline(20, 6, 25, R_PAPER[0])
            l.line(8, 19, 14, 13, R_BRONZE[2], 2)
            l.line(14, 13, 19, 17, R_BRONZE[2], 2)
            l.line(20, 11, 25, 16, R_RUBY[2], 2.5)
            l.line(25, 11, 20, 16, R_RUBY[2], 2.5)
        return icon_compose(p)

    @reg(12, 1)  # STORY_NETHER (obsidian frame & warm crimson-amber portal)
    def _():
        def p(l):
            l.shaded_rbox(5, 4, 22, 24, 2, R_CHARCOAL)
            l.shaded_rbox(9, 8, 14, 16, 1, R_PLUM)
            l.box(11, 10, 10, 12, R_RUBY[2])
            l.box(13, 12, 6, 8, R_AMBER[3])
            l.box(14, 14, 3, 4, R_AMBER[4])
        return icon_compose(p)

    @reg(13, 1)  # STORY_DRAGON (ender eye — obsidian + emerald iris, zero blue)
    def _():
        def p(l):
            l.shaded_ellipse(16, 16, 12, 9, R_VERDIGRIS)
            l.shaded_disc(16, 16, 6, R_EMERALD)
            l.box(15, 11, 2, 10, IC_OUTLINE)
            l.box(12, 13, 2, 2, R_PAPER[4])
        return icon_compose(p)

    @reg(14, 1)  # STORY_WITHER (wither skull)
    def _():
        def p(l):
            l.shaded_rbox(7, 6, 18, 17, 4, R_CHARCOAL)
            l.box(11, 22, 10, 4, R_CHARCOAL[1])
            l.box(10, 12, 4, 4, R_PAPER[4])
            l.box(18, 12, 4, 4, R_PAPER[4])
            l.box(15, 17, 2, 2, IC_OUTLINE)
            for tx in (12, 15, 18):
                l.box(tx, 23, 2, 3, R_PEWTER[3])
        return icon_compose(p)

    @reg(15, 1)  # BABBLE (golden rattle)
    def _():
        def p(l):
            l.line(7, 25, 18, 14, R_WOOD[2], 3)
            l.shaded_disc(21, 11, 6.5, R_GOLD)
            l.box(17, 10, 8, 2, R_RUBY[2])
            l.shaded_disc(7, 25, 2.5, R_GOLD)
        return icon_compose(p)

    # --- ROW 2: Commands & Professions ----------------------------------------------------------
    @reg(0, 2)  # FOLLOW (beckoning compass arrow + boots trail)
    def _():
        def p(l):
            l.shaded_rbox(4, 12, 13, 6, 1, R_GOLD)
            l.poly([(15, 6), (27, 15), (15, 24)], R_GOLD[3])
            l.poly([(16, 8), (25, 15), (16, 15)], R_GOLD[4])
        return icon_compose(p)

    @reg(1, 2)  # STAY (anchor)
    def _():
        def p(l):
            l.ring(16, 7, 3.5, 1.5, R_GOLD[3])
            l.box(14, 10, 4, 15, R_PEWTER[2])
            l.box(9, 13, 14, 3, R_PEWTER[3])
            l.poly([(6, 20), (16, 26), (26, 20), (24, 24), (16, 28), (8, 24)], R_PEWTER[2])
            l.poly([(5, 20), (9, 17), (10, 22)], R_PEWTER[3])
            l.poly([(27, 20), (23, 17), (22, 22)], R_PEWTER[3])
        return icon_compose(p)

    @reg(2, 2)  # HOME (cottage)
    def _():
        return icon_compose(lambda l: draw_house(l, R_RUBY, R_PAPER, R_WOOD))

    @reg(3, 2)  # ARMOR (heraldic shield)
    def _():
        return icon_compose(lambda l: draw_shield(l, outer_ramp=R_GOLD, inner_ramp=R_PEWTER))

    @reg(4, 2)  # HORSE (leather saddle with pommel & stirrup)
    def _():
        def p(l):
            l.poly([(6, 11), (9, 6), (13, 11), (19, 11), (23, 7), (26, 12), (25, 20), (7, 20)], R_LEATHER[2])
            l.poly([(8, 9), (12, 12), (20, 12), (23, 9), (22, 17), (9, 17)], R_LEATHER[3])
            l.box(14, 18, 3, 7, R_WOOD[1])
            l.ring(15.5, 25, 2.8, 1.3, R_GOLD[3])
        return icon_compose(p)

    @reg(5, 2)  # INVENTORY (wooden treasure chest)
    def _():
        def p(l):
            l.shaded_rbox(4, 8, 24, 18, 2, R_WOOD)
            l.box(5, 9, 22, 6, R_WOOD[3])
            l.hline(4, 27, 15, IC_OUTLINE)
            l.vline(8, 8, 25, R_GOLD[2])
            l.vline(23, 8, 25, R_GOLD[2])
            l.shaded_box(13, 13, 6, 6, R_GOLD)
            l.box(15, 16, 2, 2, IC_OUTLINE)
        return icon_compose(p)

    @reg(6, 2)  # PICK_UP (upward crate/bundle)
    def _():
        def p(l):
            l.shaded_rbox(7, 14, 18, 13, 2, R_LEATHER)
            l.hline(8, 23, 20, R_WOOD[1])
            l.box(13, 14, 6, 4, R_GOLD[3])
            l.poly([(16, 4), (22, 10), (18, 10), (18, 14), (14, 14), (14, 10), (10, 10)], R_AMBER[3])
        return icon_compose(p)

    @reg(7, 2)  # MOVE_BOOTS (leather boots)
    def _():
        def p(l):
            l.shaded_rbox(7, 6, 9, 14, 1, R_LEATHER)
            l.shaded_rbox(7, 18, 16, 6, 2, R_LEATHER)
            l.box(7, 23, 16, 3, R_CHARCOAL[1])
            l.box(7, 6, 9, 3, R_GOLD[2])
        return icon_compose(p)

    @reg(8, 2)  # EXECUTE_AXE (crimson battleaxe)
    def _():
        def p(l):
            l.line(7, 26, 24, 9, R_WOOD[2], 3)
            l.poly([(16, 6), (26, 5), (27, 17), (18, 15)], R_PEWTER[2])
            l.poly([(22, 6), (26, 5), (27, 17), (24, 16)], R_RUBY[2])
        return icon_compose(p)

    @reg(9, 2)  # PARDON_DOVE (cream dove & olive)
    def _():
        def p(l):
            l.poly([(6, 17), (14, 14), (22, 16), (25, 22), (14, 24), (8, 22)], R_PAPER[3])
            l.poly([(9, 14), (11, 6), (19, 10), (16, 16)], R_PAPER[4])
            l.shaded_disc(23, 14, 3.2, R_PAPER)
            l.poly([(25, 13), (28, 14), (25, 15)], R_AMBER[3])
            l.line(25, 16, 29, 19, R_EMERALD[3], 1.5)
        return icon_compose(p)

    @reg(10, 2)  # PROFESSIONS_BADGE (crossed hammer & wrench medallion)
    def _():
        def p(l):
            l.shaded_disc(16, 16, 11, R_BRONZE)
            l.shaded_disc(16, 16, 8, R_CHARCOAL)
            l.line(10, 22, 22, 10, R_GOLD[3], 2.5)
            l.line(10, 10, 22, 22, R_PEWTER[3], 2.5)
            l.box(19, 8, 5, 4, R_PEWTER[3])
        return icon_compose(p)

    @reg(11, 2)  # PROF_NONE (villager tunic)
    def _():
        def p(l):
            l.poly([(6, 10), (12, 6), (20, 6), (26, 10), (24, 16), (21, 15), (21, 26), (11, 26), (11, 15), (8, 16)], R_VERDIGRIS[2])
            l.box(14, 7, 4, 4, R_PAPER[2])
            l.box(11, 19, 10, 3, R_LEATHER[1])
            l.box(15, 19, 2, 3, R_GOLD[3])
        return icon_compose(p)

    @reg(12, 2)  # PROF_GUARD (steel broadsword)
    def _():
        return icon_compose(lambda l: draw_sword(l, 7, 25, 25, 7, R_PEWTER, R_GOLD))

    @reg(13, 2)  # PROF_ARCHER (bow & arrow)
    def _():
        def p(l):
            # Bow limbs
            l.line(8, 23, 7, 13, R_WOOD[2], 2.5)
            l.line(7, 13, 13, 7, R_WOOD[3], 2.5)
            l.line(13, 7, 23, 8, R_WOOD[2], 2.5)
            l.line(8, 23, 23, 8, R_PAPER[2], 1.1)
            # Arrow diagonal
            l.line(6, 26, 24, 8, R_GOLD[3], 2)
            l.poly([(21, 6), (26, 6), (26, 11)], R_PEWTER[3])
        return icon_compose(p)

    @reg(14, 2)  # SETHOME_PIN (cottage + gold pin)
    def _():
        def h(l):
            draw_house(l, R_WOOD, R_PAPER, R_LEATHER, cx=13, base_y=27, w=16, wall_h=8)
        def pin(l):
            l.shaded_disc(23, 10, 4.5, R_GOLD)
            l.disc(23, 10, 1.5, R_RUBY[3])
            l.line(23, 14, 23, 20, R_GOLD[2], 2)
        return icon_compose(h, pin)

    @reg(15, 2)  # SETWORKPLACE_SIGN (hanging workshop sign)
    def _():
        def p(l):
            l.box(6, 5, 3, 23, R_WOOD[1])
            l.box(6, 5, 20, 3, R_WOOD[2])
            l.vline(13, 7, 11, R_PEWTER[2])
            l.vline(22, 7, 11, R_PEWTER[2])
            l.shaded_rbox(10, 11, 16, 12, 1, R_PAPER)
            l.box(14, 15, 8, 3, R_BRONZE[2])
            l.box(17, 14, 2, 6, R_WOOD[1])
        return icon_compose(p)

    # --- ROW 3: Utility & Work Orders -----------------------------------------------------------
    @reg(0, 3)  # UTIL_HEART
    def _():
        return icon_compose(lambda l: l.heart(16, 16, 9, 9, R_RUBY))

    @reg(1, 3)  # UTIL_PEOPLE
    def _():
        def b(l):
            draw_person(l, 21, 11, R_AMBER, R_WOOD, head_r=3.6)
        def f(l):
            draw_person(l, 11, 13, R_GOLD, R_LEATHER, head_r=4.0)
        return icon_compose(b, f)

    @reg(2, 3)  # UTIL_HISTORY (pocket clock / journal emblem)
    def _():
        def p(l):
            l.shaded_disc(16, 16, 10, R_GOLD)
            l.shaded_disc(16, 16, 7.2, R_PAPER)
            l.line(16, 16, 16, 10, IC_INK, 2)
            l.line(16, 16, 20, 18, IC_INK, 2)
            l.box(14, 3, 4, 3, R_GOLD[2])
        return icon_compose(p)

    @reg(3, 3)  # UTIL_SETTINGS (warm brass cog)
    def _():
        def p(l):
            for i in range(8):
                ang = i * math.pi / 4
                l.disc(16 + math.cos(ang) * 9.5, 16 + math.sin(ang) * 9.5, 2.3, R_GOLD[2])
            l.shaded_disc(16, 16, 8, R_GOLD)
            l.disc(16, 16, 3.6, IC_OUTLINE)
        return icon_compose(p)

    @reg(4, 3)  # BACK (gold left arrow)
    def _():
        def p(l):
            l.poly([(5, 16), (15, 7), (15, 12), (26, 12), (26, 20), (15, 20), (15, 25)], R_GOLD[2])
            l.poly([(7, 16), (15, 9), (15, 14), (25, 14), (25, 16)], R_GOLD[4])
        return icon_compose(p)

    @reg(5, 3)  # LOCKED (brass padlock)
    def _():
        def p(l):
            l.ring(16, 12, 6, 3.3, R_PEWTER[3])
            l.shaded_rbox(7, 13, 18, 14, 2, R_GOLD)
            l.disc(16, 18, 2.1, IC_OUTLINE)
            l.box(15, 19, 2, 4, IC_OUTLINE)
        return icon_compose(p)

    @reg(6, 3)  # NEW_STAR (bright warm gold sparkle)
    def _():
        return icon_compose(lambda l: l.star(16, 16, 11, 4.2, 4, R_AMBER))

    @reg(7, 3)  # GOHOME_DOOR (arched oak door)
    def _():
        def p(l):
            l.shaded_rbox(7, 5, 18, 22, 3, R_WOOD)
            l.vline(12, 7, 25, R_WOOD[0])
            l.vline(19, 7, 25, R_WOOD[0])
            l.shaded_disc(21, 17, 1.8, R_GOLD)
        return icon_compose(p)

    @reg(8, 3)  # WORK_FISHING (rod & verdigris fish — zero blue)
    def _():
        def p(l):
            l.line(5, 26, 20, 6, R_WOOD[2], 2.5)
            l.line(20, 6, 22, 16, R_PAPER[2], 1.2)
            l.shaded_ellipse(20, 21, 6, 4, R_VERDIGRIS)
            l.poly([(14, 21), (10, 17), (10, 25)], R_VERDIGRIS[3])
            l.box(23, 20, 1, 2, IC_OUTLINE)
        return icon_compose(p)

    @reg(9, 3)  # WORK_HARVESTING (golden wheat sheaf)
    def _():
        def p(l):
            l.line(16, 27, 16, 6, R_GOLD[2], 2.5)
            l.line(16, 27, 10, 8, R_GOLD[2], 2)
            l.line(16, 27, 22, 8, R_GOLD[2], 2)
            for gy in (7, 11, 15):
                l.disc(16, gy, 2.0, R_GOLD[3])
                l.disc(11, gy + 1, 1.8, R_AMBER[3])
                l.disc(21, gy + 1, 1.8, R_AMBER[3])
            l.box(12, 20, 8, 3, R_RUBY[2])
        return icon_compose(p)

    @reg(10, 3)  # WORK_HUNTING (target & arrow)
    def _():
        def t(l):
            l.shaded_disc(15, 17, 10, R_RUBY)
            l.disc(15, 17, 6.5, R_PAPER[3])
            l.disc(15, 17, 3.0, R_RUBY[2])
        def arr(l):
            l.line(15, 17, 27, 5, R_WOOD[2], 2)
            l.poly([(24, 4), (29, 4), (27, 8)], R_PAPER[4])
        return icon_compose(t, arr)

    @reg(11, 3)  # WORK_CHOPPING (woodcutter axe & log)
    def _():
        def log(l):
            l.shaded_rbox(14, 19, 14, 8, 2, R_WOOD)
            l.shaded_ellipse(15, 23, 2.5, 4, R_PAPER)
        def axe(l):
            l.line(6, 25, 20, 7, R_WOOD[2], 2.5)
            l.poly([(13, 6), (22, 6), (21, 14), (12, 11)], R_PEWTER[3])
        return icon_compose(log, axe)

    @reg(12, 3)  # STOP_WORKING (amber/crimson halt hand/octagon)
    def _():
        def p(l):
            l.poly([(11, 4), (21, 4), (28, 11), (28, 21), (21, 28), (11, 28), (4, 21), (4, 11)], R_RUBY[2])
            l.box(9, 14, 14, 4, R_PAPER[4])
        return icon_compose(p)

    @reg(13, 3)  # HIRE (gold coin pouch)
    def _():
        def p(l):
            l.poly([(11, 6), (21, 6), (18, 12), (14, 12)], R_LEATHER[2])
            l.shaded_disc(16, 19, 8.5, R_LEATHER)
            l.box(11, 11, 10, 2, R_GOLD[3])
            l.shaded_disc(16, 19, 3.2, R_GOLD)
        return icon_compose(p)

    @reg(14, 3)  # HIRE_LONG (stacked gold coins)
    def _():
        def p(l):
            for cy in (23, 18, 13):
                l.shaded_ellipse(12, cy, 6.5, 3, R_GOLD)
            for cy in (25, 20, 15, 10):
                l.shaded_ellipse(21, cy, 6.5, 3, R_GOLD)
        return icon_compose(p)

    @reg(15, 3)  # APOLOGIZE (olive branch)
    def _():
        def p(l):
            l.line(6, 25, 25, 6, R_WOOD[2], 2)
            for lx, ly in [(11, 18), (16, 13), (21, 9)]:
                l.shaded_ellipse(lx - 2, ly - 2, 2.5, 1.8, R_EMERALD)
                l.shaded_ellipse(lx + 3, ly + 2, 2.5, 1.8, R_EMERALD)
        return icon_compose(p)

    # --- ROW 4: Interactions, RPS & Family ------------------------------------------------------
    @reg(0, 4)  # RPS_HAND (open warm parchment/tan hand)
    def _():
        def p(l):
            l.shaded_rbox(9, 13, 14, 13, 3, R_PAPER)
            for fx, fy, fh in [(9, 6, 9), (13, 4, 11), (17, 5, 10), (21, 7, 8)]:
                l.shaded_rbox(fx, fy, 3, fh, 1, R_PAPER)
            l.shaded_rbox(5, 15, 5, 6, 1, R_PAPER)
        return icon_compose(p)

    @reg(1, 4)  # HUG (warm embracing arms & ruby heart)
    def _():
        def h(l):
            l.heart(16, 15, 8.5, 8.5, R_RUBY)
        def arms(l):
            l.line(5, 20, 14, 24, R_GOLD[3], 3)
            l.line(27, 20, 18, 24, R_GOLD[3], 3)
        return icon_compose(h, arms)

    @reg(2, 4)  # KISS (ruby lips emblem)
    def _():
        def p(l):
            l.poly([(4, 16), (11, 10), (16, 13), (21, 10), (28, 16), (21, 22), (11, 22)], R_RUBY[2])
            l.poly([(7, 15), (11, 12), (16, 14), (21, 12), (25, 15)], R_RUBY[3])
            l.hline(7, 24, 16, IC_OUTLINE)
        return icon_compose(p)

    @reg(3, 4)  # FLIRT (crimson rose)
    def _():
        def p(l):
            l.line(16, 14, 16, 28, R_EMERALD[1], 2.5)
            l.shaded_ellipse(12, 22, 3.5, 2, R_EMERALD)
            l.shaded_disc(16, 11, 6.5, R_RUBY)
            l.ring(16, 10, 4, 2.5, R_RUBY[4])
        return icon_compose(p)

    @reg(4, 4)  # RPS_ROCK (stone fist)
    def _():
        def p(l):
            l.poly([(8, 12), (13, 7), (22, 8), (26, 14), (24, 23), (12, 25), (6, 19)], R_PEWTER[2])
            l.poly([(9, 12), (14, 8), (21, 9), (18, 15), (9, 16)], R_PEWTER[3])
            l.line(12, 13, 21, 14, R_PEWTER[0], 1.5)
        return icon_compose(p)

    @reg(5, 4)  # RPS_PAPER (parchment sheet)
    def _():
        def p(l):
            l.shaded_rbox(7, 4, 18, 24, 2, R_PAPER)
            for ry in (9, 13, 17, 21):
                l.hline(10, 21, ry, R_PAPER[0])
        return icon_compose(p)

    @reg(6, 4)  # RPS_SCISSORS (forged shears)
    def _():
        def p(l):
            l.line(11, 21, 25, 6, R_PEWTER[3], 2.5)
            l.line(21, 21, 7, 6, R_PEWTER[2], 2.5)
            l.shaded_ring(9, 23, 4, 1.8, R_GOLD)
            l.shaded_ring(23, 23, 4, 1.8, R_GOLD)
        return icon_compose(p)

    @reg(7, 4)  # GREET_WAVE (waving warm hand + rays)
    def _():
        def p(l):
            l.shaded_rbox(10, 13, 12, 12, 3, R_GOLD)
            for fx, fy, fh in [(10, 7, 8), (13, 5, 10), (17, 6, 9), (20, 8, 7)]:
                l.shaded_rbox(fx, fy, 2, fh, 1, R_GOLD)
            l.line(4, 9, 7, 12, R_AMBER[3], 1.8)
            l.line(28, 9, 25, 12, R_AMBER[3], 1.8)
        return icon_compose(p)

    @reg(8, 4)  # SHAKE_HAND (clasped handshake)
    def _():
        def p(l):
            l.line(6, 14, 13, 17, R_PAPER[3], 4)
            l.line(26, 14, 19, 17, R_LEATHER[3], 4)
            l.shaded_rbox(10, 13, 12, 8, 3, R_GOLD)
            l.line(13, 15, 13, 20, IC_INK, 1.3)
            l.line(16, 15, 16, 20, IC_INK, 1.3)
            l.line(19, 15, 19, 20, IC_INK, 1.3)
        return icon_compose(p)

    @reg(9, 4)  # PROCREATE (wooden cradle)
    def _():
        def p(l):
            l.shaded_rbox(6, 11, 20, 10, 2, R_WOOD)
            l.shaded_rbox(9, 8, 7, 5, 2, R_PAPER)
            l.poly([(6, 24), (16, 28), (26, 24), (24, 22), (16, 25), (8, 22)], R_WOOD[1])
            l.heart(21, 8, 3.5, 3.5, R_RUBY)
        return icon_compose(p)

    @reg(10, 4)  # WEDDING_RINGS (interlocked gold bands + gem)
    def _():
        def r1(l):
            l.shaded_ring(12, 18, 7, 4.3, R_GOLD)
        def r2(l):
            l.shaded_ring(20, 14, 7, 4.3, R_GOLD)
            l.shaded_disc(23, 8, 2.8, R_AMBER)
        return icon_compose(r1, r2)

    @reg(11, 4)  # ADOPT (sprouting sapling)
    def _():
        def p(l):
            l.shaded_ellipse(16, 25, 8, 3, R_LEATHER)
            l.box(15, 11, 2, 14, R_EMERALD[1])
            l.shaded_ellipse(11, 13, 4.5, 2.5, R_EMERALD)
            l.shaded_ellipse(21, 11, 4.5, 2.5, R_EMERALD)
        return icon_compose(p)

    @reg(12, 4)  # DIVORCE_PAPERS (scroll with cracked red seal)
    def _():
        def p(l):
            draw_scroll(l, 5, 4, 20, 24, seal_ramp=R_RUBY)
            l.line(17, 17, 23, 23, IC_OUTLINE, 1.5)
        return icon_compose(p)

    @reg(13, 4)  # DIVORCE_INITIATE (broken ruby heart)
    def _():
        def p(l):
            l.heart(16, 16, 10, 10, R_RUBY)
            l.line(16, 9, 13, 15, IC_OUTLINE, 2)
            l.line(13, 15, 18, 19, IC_OUTLINE, 2)
            l.line(18, 19, 15, 26, IC_OUTLINE, 2)
        return icon_compose(p)

    @reg(14, 4)  # US_TWIN_HEARTS
    def _():
        def b(l):
            l.heart(20, 18, 6.5, 6.5, R_GOLD)
        def f(l):
            l.heart(11, 13, 6.5, 6.5, R_RUBY)
        return icon_compose(b, f)

    @reg(15, 4)  # FAMILY_HEARTH (warm stone hearth & fire)
    def _():
        def p(l):
            l.shaded_rbox(5, 7, 22, 20, 2, R_PEWTER)
            l.box(4, 6, 24, 4, R_WOOD[2])
            l.box(10, 15, 12, 12, IC_OUTLINE)
            l.poly([(16, 16), (20, 23), (12, 23)], R_AMBER[3])
            l.poly([(16, 19), (18, 24), (14, 24)], R_AMBER[4])
        return icon_compose(p)

    # --- ROW 5: Chitchat, Work & Standing Topics -------------------------------------------------
    @reg(0, 5)  # CHITCHAT_MUG (foamy ale mug)
    def _():
        def p(l):
            l.ring(23, 18, 4.5, 2.2, R_WOOD[2])
            l.shaded_rbox(7, 10, 14, 17, 2, R_WOOD)
            l.box(7, 13, 14, 2, R_PEWTER[3])
            l.box(7, 22, 14, 2, R_PEWTER[3])
            l.shaded_disc(11, 9, 3.5, R_PAPER)
            l.shaded_disc(17, 9, 3.5, R_PAPER)
        return icon_compose(p)

    @reg(1, 5)  # DAY_SUN (radiant sun)
    def _():
        def p(l):
            for i in range(8):
                ang = i * math.pi / 4
                l.line(16 + math.cos(ang) * 8, 16 + math.sin(ang) * 8,
                       16 + math.cos(ang) * 12, 16 + math.sin(ang) * 12, R_AMBER[3], 2)
            l.shaded_disc(16, 16, 6.5, R_GOLD)
        return icon_compose(p)

    @reg(2, 5)  # FOOD_BREAD (golden loaf)
    def _():
        def p(l):
            l.shaded_ellipse(16, 18, 11, 7, R_AMBER)
            l.ellipse(16, 15, 9, 4.5, R_GOLD[3])
            for sx in (11, 16, 21):
                l.line(sx - 2, 13, sx + 1, 16, R_WOOD[1], 1.8)
        return icon_compose(p)

    @reg(3, 5)  # WEATHER_CLOUD (warm cream & pewter cloud, zero blue)
    def _():
        def p(l):
            l.shaded_disc(10, 18, 5, R_PEWTER)
            l.shaded_disc(21, 18, 5, R_PEWTER)
            l.shaded_disc(16, 14, 6.5, R_PAPER)
            l.box(10, 17, 12, 6, R_PAPER[3])
        return icon_compose(p)

    @reg(4, 5)  # SEASON_LEAF (autumn maple)
    def _():
        def p(l):
            l.poly([(16, 4), (19, 10), (26, 9), (22, 16), (25, 22), (16, 20), (7, 22), (10, 16), (6, 9), (13, 10)], R_AMBER[2])
            l.poly([(16, 6), (18, 12), (23, 11), (16, 18), (9, 11), (14, 12)], R_AMBER[3])
            l.line(16, 11, 16, 28, R_WOOD[1], 2)
        return icon_compose(p)

    @reg(5, 5)  # ROUTINE_WATCH (pocket watch)
    def _():
        def p(l):
            l.box(14, 3, 4, 3, R_GOLD[3])
            l.shaded_disc(16, 17, 10, R_GOLD)
            l.shaded_disc(16, 17, 7, R_PAPER)
            l.line(16, 17, 16, 12, IC_INK, 1.8)
            l.line(16, 17, 20, 19, IC_INK, 1.8)
        return icon_compose(p)

    @reg(6, 5)  # PROFESSION_ANVIL (blacksmith anvil)
    def _():
        def p(l):
            l.shaded_rbox(5, 10, 22, 5, 1, R_PEWTER)
            l.poly([(3, 11), (9, 11), (9, 14), (4, 13)], R_PEWTER[3])
            l.box(11, 15, 10, 6, R_CHARCOAL[2])
            l.shaded_rbox(6, 21, 20, 5, 1, R_PEWTER)
        return icon_compose(p)

    @reg(7, 5)  # WORK_OFFER (scroll + coin)
    def _():
        def s(l):
            draw_scroll(l, 4, 4, 18, 22)
            l.hline(8, 17, 11, IC_INK)
            l.hline(8, 16, 15, IC_INK)
        def c_(l):
            l.shaded_disc(22, 22, 5.5, R_GOLD)
            l.box(21, 19, 2, 6, R_GOLD[0])
        return icon_compose(s, c_)

    @reg(8, 5)  # VILLAGE_ROOFS (twin cottages)
    def _():
        def b(l):
            draw_house(l, R_BRONZE, R_PAPER, R_WOOD, cx=21, base_y=24, w=14, wall_h=8)
        def f(l):
            draw_house(l, R_RUBY, R_PAPER, R_WOOD, cx=11, base_y=27, w=14, wall_h=8)
        return icon_compose(b, f)

    @reg(9, 5)  # PEOPLE_TRIO
    def _():
        def side(l):
            draw_person(l, 10, 12, R_BRONZE, R_WOOD, head_r=3.0)
            draw_person(l, 22, 12, R_EMERALD, R_CHARCOAL, head_r=3.0)
        def mid(l):
            draw_person(l, 16, 15, R_GOLD, R_LEATHER, head_r=3.6)
        return icon_compose(side, mid)

    @reg(10, 5)  # LAUREL_STANDING (laurel wreath + gold gem)
    def _():
        def p(l):
            l.shaded_ring(16, 16, 10, 6.5, R_EMERALD)
            l.box(12, 4, 8, 4, TRANSPARENT)
            l.shaded_disc(16, 15, 4, R_GOLD)
            l.box(14, 24, 4, 3, R_GOLD[3])
        return icon_compose(p)

    @reg(11, 5)  # NEIGHBOUR_GATE (wooden archway gate)
    def _():
        def p(l):
            l.shaded_rbox(5, 9, 5, 18, 1, R_WOOD)
            l.shaded_rbox(22, 9, 5, 18, 1, R_WOOD)
            l.poly([(4, 10), (16, 5), (28, 10), (26, 13), (16, 9), (6, 13)], R_BRONZE[2])
            l.hline(10, 21, 16, R_PEWTER[3])
            l.hline(10, 21, 22, R_PEWTER[3])
            l.vline(14, 13, 25, R_WOOD[2])
            l.vline(18, 13, 25, R_WOOD[2])
        return icon_compose(p)

    @reg(12, 5)  # COURT_GAVEL
    def _():
        def p(l):
            l.line(8, 25, 21, 12, R_WOOD[2], 3)
            l.shaded_rbox(15, 6, 11, 6, 2, R_BRONZE)
            l.box(16, 7, 2, 4, R_GOLD[3])
            l.shaded_rbox(7, 24, 18, 4, 1, R_WOOD)
        return icon_compose(p)

    @reg(13, 5)  # NOBLE_HOUSE (heraldic shield)
    def _():
        def s(l):
            draw_shield(l, outer_ramp=R_GOLD, inner_ramp=R_RUBY)
            l.star(16, 15, 5, 2, 5, R_GOLD)
        return icon_compose(s)

    @reg(14, 5)  # REALM_CASTLE (crenellated stone tower)
    def _():
        def p(l):
            l.shaded_rbox(7, 10, 18, 17, 1, R_PEWTER)
            for mx in (7, 13, 20):
                l.shaded_box(mx, 6, 4, 4, R_PEWTER)
            l.box(13, 18, 6, 9, R_WOOD[1])
            l.box(15, 12, 2, 3, IC_OUTLINE)
        return icon_compose(p)

    @reg(15, 5)  # GUILD_SEAL (wax seal stamp & ribbons)
    def _():
        def p(l):
            l.poly([(11, 18), (9, 28), (14, 25), (15, 28)], R_GOLD[2])
            l.poly([(21, 18), (23, 28), (18, 25), (17, 28)], R_GOLD[2])
            l.shaded_disc(16, 13, 8.5, R_RUBY)
            l.star(16, 13, 4.5, 2, 5, R_GOLD)
        return icon_compose(p)

    # --- ROW 6: Lore, Feelings & Inner World ----------------------------------------------------
    @reg(0, 6)  # REALM_COURT (royal scepter)
    def _():
        def p(l):
            l.line(7, 25, 21, 11, R_GOLD[2], 3)
            l.shaded_disc(7, 25, 2.2, R_BRONZE)
            l.shaded_disc(21, 11, 4.8, R_GOLD)
            l.disc(21, 11, 2.0, R_RUBY[3])
            l.box(20, 4, 2, 4, R_GOLD[4])
            l.box(18, 5, 6, 2, R_GOLD[3])
        return icon_compose(p)

    @reg(1, 6)  # EVENTS_BELL (herald bell)
    def _():
        def p(l):
            l.poly([(16, 6), (22, 10), (25, 22), (7, 22), (10, 10)], R_GOLD[2])
            l.poly([(16, 6), (11, 11), (9, 21), (16, 21)], R_GOLD[3])
            l.shaded_rbox(5, 21, 22, 3, 1, R_GOLD)
            l.shaded_disc(16, 26, 2.5, R_BRONZE)
        return icon_compose(p)

    @reg(2, 6)  # NOTICED_SPYGLASS (brass telescope, pewter/gold lens)
    def _():
        def p(l):
            l.line(6, 24, 15, 15, R_BRONZE[2], 4)
            l.line(14, 16, 23, 7, R_GOLD[3], 6)
            l.shaded_disc(24, 8, 3.2, R_PAPER)
        return icon_compose(p)

    @reg(3, 6)  # SHARED_HISTORY (framed tapestry)
    def _():
        def p(l):
            l.shaded_rbox(5, 5, 22, 22, 2, R_GOLD)
            l.shaded_box(8, 8, 16, 16, R_RUBY)
            l.star(16, 16, 5, 2, 4, R_GOLD)
        return icon_compose(p)

    @reg(4, 6)  # LIFE_QUILL (warm cream & gold feather quill)
    def _():
        def p(l):
            l.poly([(9, 22), (15, 8), (26, 4), (24, 15), (14, 21)], R_PAPER[3])
            l.poly([(10, 22), (16, 9), (26, 4), (20, 13)], R_GOLD[3])
            l.line(6, 26, 25, 5, R_WOOD[1], 1.8)
        return icon_compose(p)

    @reg(5, 6)  # DREAMS_MOON (warm gold crescent & stars)
    def _():
        def p(l):
            l.shaded_disc(15, 16, 10, R_GOLD)
            for py in range(4, 29):
                for px_ in range(4, 29):
                    if math.hypot(px_ - 20, py - 14) < 8.2:
                        l.buf[py][px_] = TRANSPARENT
            l.star(24, 9, 3.2, 1.2, 4, R_PAPER)
            l.star(24, 22, 2.5, 1.0, 4, R_PAPER)
        return icon_compose(p)

    @reg(6, 6)  # FEARS_SHADOW (cracked dark shield)
    def _():
        def p(l):
            draw_shield(l, outer_ramp=R_CHARCOAL, inner_ramp=R_PLUM)
            l.line(18, 7, 13, 16, IC_OUTLINE, 2)
            l.line(13, 16, 19, 23, IC_OUTLINE, 2)
        return icon_compose(p)

    @reg(7, 6)  # HOPES_SPROUT (green sprout + sunlit halo)
    def _():
        def p(l):
            l.shaded_ellipse(16, 25, 8, 3, R_WOOD)
            l.line(16, 25, 16, 10, R_EMERALD[2], 2.5)
            l.shaded_ellipse(11, 13, 5, 2.6, R_EMERALD)
            l.shaded_ellipse(21, 11, 5, 2.6, R_EMERALD)
            l.star(16, 6, 3.5, 1.5, 4, R_AMBER)
        return icon_compose(p)

    @reg(8, 6)  # FEELINGS_FLAME (rose-gold heart flame)
    def _():
        def p(l):
            l.poly([(16, 4), (24, 15), (22, 25), (10, 25), (8, 15)], R_RUBY[2])
            l.poly([(16, 8), (21, 17), (19, 24), (13, 24), (11, 17)], R_AMBER[3])
            l.heart(16, 19, 4.5, 4.5, R_GOLD)
        return icon_compose(p)

    @reg(9, 6)  # REGRETS_HOURGLASS
    def _():
        def p(l):
            l.shaded_rbox(7, 4, 18, 4, 1, R_BRONZE)
            l.shaded_rbox(7, 24, 18, 4, 1, R_BRONZE)
            l.poly([(9, 8), (23, 8), (17, 16), (15, 16)], R_PAPER[2])
            l.poly([(15, 16), (17, 16), (23, 24), (9, 24)], R_PAPER[2])
            l.poly([(13, 20), (19, 20), (22, 24), (10, 24)], R_GOLD[3])
            l.box(15, 15, 2, 6, R_GOLD[4])
        return icon_compose(p)

    @reg(10, 6)  # SECRET_KEY (ornate gold key)
    def _():
        def p(l):
            l.shaded_ring(10, 12, 5.5, 2.7, R_GOLD)
            l.line(14, 16, 25, 27, R_GOLD[3], 3)
            l.line(21, 23, 24, 20, R_GOLD[2], 2.5)
            l.line(24, 26, 27, 23, R_GOLD[2], 2.5)
        return icon_compose(p)

    @reg(11, 6)  # INTERESTS_LYRE (golden lyre)
    def _():
        def p(l):
            l.shaded_rbox(10, 22, 12, 5, 2, R_WOOD)
            l.line(11, 22, 8, 8, R_GOLD[3], 2.5)
            l.line(21, 22, 24, 8, R_GOLD[3], 2.5)
            l.hline(8, 24, 8, R_GOLD[4])
            for sx in (13, 16, 19):
                l.vline(sx, 9, 22, R_PAPER[3])
        return icon_compose(p)

    @reg(12, 6)  # VALUES_COMPASS (brass compass — zero blue needle)
    def _():
        def p(l):
            l.shaded_disc(16, 16, 11, R_GOLD)
            l.shaded_disc(16, 16, 8, R_PAPER)
            l.poly([(16, 8), (19, 16), (13, 16)], R_RUBY[2])
            l.poly([(16, 24), (19, 16), (13, 16)], R_PEWTER[2])
            l.disc(16, 16, 1.5, R_GOLD[4])
        return icon_compose(p)

    @reg(13, 6)  # PLAYER_HELM (iron helm & gold plume)
    def _():
        def p(l):
            l.poly([(12, 5), (20, 5), (18, 9), (14, 9)], R_RUBY[2])
            l.shaded_rbox(7, 8, 18, 17, 4, R_PEWTER)
            l.box(10, 15, 12, 3, IC_OUTLINE)
            l.box(15, 15, 2, 10, R_GOLD[3])
        return icon_compose(p)

    @reg(14, 6)  # ORIGIN_ROOTS (milestone & winding trail)
    def _():
        def p(l):
            l.shaded_ellipse(16, 24, 10, 4, R_EMERALD)
            l.poly([(14, 28), (19, 28), (22, 20), (16, 20)], R_PAPER[2])
            l.shaded_rbox(10, 7, 12, 15, 4, R_PEWTER)
            l.hline(13, 19, 12, IC_INK)
            l.hline(14, 18, 15, IC_INK)
        return icon_compose(p)

    @reg(15, 6)  # CHILDREN_STAR (warm gold star rattle / radiant star)
    def _():
        return icon_compose(lambda l: l.star(16, 16, 11, 4.8, 5, R_GOLD))

    # --- ROW 7: Narrative & Dialogue Verbs ------------------------------------------------------
    @reg(0, 7)  # FIRST_MET (warm brass candle)
    def _():
        def p(l):
            l.poly([(16, 4), (19, 10), (16, 13), (13, 10)], R_AMBER[3])
            l.shaded_box(12, 13, 8, 11, R_PAPER)
            l.shaded_rbox(9, 23, 14, 4, 1, R_GOLD)
        return icon_compose(p)

    @reg(1, 7)  # FUTURE_HORIZON (sun over emerald hill)
    def _():
        def p(l):
            l.shaded_disc(16, 14, 6.5, R_AMBER)
            l.shaded_ellipse(16, 23, 11, 5.2, R_EMERALD)
            l.line(6, 14, 9, 14, R_GOLD[4], 1.5)
            l.line(23, 14, 26, 14, R_GOLD[4], 1.5)
            l.line(16, 5, 16, 7, R_GOLD[4], 1.5)
        return icon_compose(p)

    @reg(2, 7)  # WORRIES_CLOUD (storm cloud & amber lightning, zero blue)
    def _():
        def p(l):
            l.shaded_disc(10, 14, 5, R_CHARCOAL)
            l.shaded_disc(21, 14, 5, R_CHARCOAL)
            l.shaded_disc(16, 11, 6, R_PEWTER)
            l.poly([(16, 15), (12, 22), (16, 22), (14, 28), (21, 19), (17, 19)], R_AMBER[3])
        return icon_compose(p)

    @reg(3, 7)  # MEMORIES_ALBUM (scrapbook & photo frame)
    def _():
        def p(l):
            draw_book_closed(l, R_BRONZE, R_GOLD)
            l.box(13, 11, 8, 7, R_PAPER[4])
            l.box(15, 13, 4, 3, R_EMERALD[2])
        return icon_compose(p)

    @reg(4, 7)  # WELLBEING_POTION (warm emerald/ruby elixir flask, zero blue)
    def _():
        def p(l):
            l.box(14, 5, 4, 4, R_WOOD[2])
            l.shaded_rbox(12, 8, 8, 4, 1, R_PEWTER)
            l.shaded_disc(16, 20, 8.5, R_PAPER)
            l.poly([(9, 20), (23, 20), (22, 26), (10, 26)], R_EMERALD[2])
            l.disc(16, 21, 4.5, R_EMERALD[3])
            l.box(12, 16, 2, 3, R_PAPER[4])
        return icon_compose(p)

    @reg(5, 7)  # DAILY_SUNDIAL
    def _():
        def p(l):
            l.shaded_ellipse(16, 20, 11, 6, R_PEWTER)
            l.ellipse(16, 19, 8.5, 4, R_PAPER[2])
            for dx, dy in [(-6, 0), (-3, -3), (0, -4), (3, -3), (6, 0)]:
                l.box(16 + dx, 19 + dy, 1, 1, R_BRONZE[0])
            l.poly([(15, 20), (16, 7), (23, 18)], R_GOLD[3])
        return icon_compose(p)

    @reg(6, 7)  # MASTERY_HAMMER
    def _():
        def p(l):
            l.line(7, 26, 21, 12, R_WOOD[2], 3)
            l.shaded_rbox(14, 5, 13, 8, 1, R_PEWTER)
            l.box(16, 6, 2, 6, R_GOLD[3])
        return icon_compose(p)

    @reg(7, 7)  # AGE_OAK
    def _():
        def p(l):
            l.box(13, 18, 6, 10, R_WOOD[2])
            l.shaded_disc(11, 14, 5.5, R_EMERALD)
            l.shaded_disc(21, 14, 5.5, R_EMERALD)
            l.shaded_disc(16, 9, 6.5, R_EMERALD)
        return icon_compose(p)

    @reg(8, 7)  # ROOTS_GOLD
    def _():
        def p(l):
            l.shaded_disc(16, 10, 5.5, R_GOLD)
            l.box(14, 15, 4, 8, R_GOLD[2])
            l.line(16, 20, 8, 27, R_BRONZE[2], 2.8)
            l.line(16, 20, 24, 27, R_BRONZE[2], 2.8)
            l.line(16, 22, 16, 27, R_WOOD[2], 2.2)
        return icon_compose(p)

    @reg(9, 7)  # CALENDAR_PAGE
    def _():
        def p(l):
            l.shaded_rbox(5, 7, 22, 21, 2, R_PAPER)
            l.box(5, 7, 22, 5, R_RUBY[2])
            l.box(10, 4, 2, 4, R_PEWTER[3])
            l.box(20, 4, 2, 4, R_PEWTER[3])
            for gx in (9, 15, 20):
                for gy in (15, 21):
                    l.box(gx, gy, 3, 3, R_BRONZE[2])
        return icon_compose(p)

    @reg(10, 7)  # VERB_ENCOURAGE (lit torch)
    def _():
        def p(l):
            l.line(9, 26, 20, 15, R_WOOD[2], 3)
            l.shaded_rbox(16, 11, 6, 5, 1, R_BRONZE)
            l.poly([(22, 4), (27, 10), (22, 13), (18, 10)], R_AMBER[3])
            l.disc(22, 9, 2, R_AMBER[4])
        return icon_compose(p)

    @reg(11, 7)  # VERB_ASK (gold ? scroll, zero cyan)
    def _():
        def p(l):
            draw_scroll(l, 5, 4, 22, 24)
            l.ring(16, 13, 3.8, 1.6, R_BRONZE[0])
            l.box(12, 13, 3, 4, R_PAPER[2])
            l.box(15, 16, 2, 2, R_BRONZE[0])
            l.box(15, 20, 2, 2, R_BRONZE[0])
        return icon_compose(p)

    @reg(12, 7)  # VERB_LENS (magnifying glass, warm glass)
    def _():
        def p(l):
            l.line(7, 25, 14, 18, R_WOOD[2], 3)
            l.shaded_ring(19, 13, 8, 5, R_GOLD)
            l.disc(19, 13, 5, R_PAPER[3])
            l.line(16, 10, 18, 10, R_PAPER[4], 1.5)
        return icon_compose(p)

    @reg(13, 7)  # VERB_COMFORT (warm heart-leaf)
    def _():
        def p(l):
            l.shaded_ellipse(19, 18, 7, 5, R_EMERALD)
            l.heart(12, 14, 6.5, 6.5, R_RUBY)
        return icon_compose(p)

    @reg(14, 7)  # VERB_CHALLENGE (crossed rapiers)
    def _():
        def s1(l):
            draw_sword(l, 6, 26, 25, 7, R_PEWTER, R_GOLD)
        def s2(l):
            draw_sword(l, 26, 26, 7, 7, R_PEWTER, R_BRONZE)
        return icon_compose(s1, s2)

    @reg(15, 7)  # VERB_PRAISE (golden ribbon medal)
    def _():
        def p(l):
            l.box(11, 4, 4, 9, R_RUBY[2])
            l.box(17, 4, 4, 9, R_RUBY[2])
            l.shaded_disc(16, 19, 8.5, R_GOLD)
            l.star(16, 19, 4.5, 2, 5, R_AMBER)
        return icon_compose(p)

    # --- ROW 8: Verbs, Quests & Crime -----------------------------------------------------------
    @reg(0, 8)  # VERB_PROMISE (knotted cord / pinky clasp)
    def _():
        def p(l):
            l.ring(12, 16, 6, 3.2, R_GOLD[3])
            l.ring(20, 16, 6, 3.2, R_BRONZE[2])
            l.shaded_rbox(13, 13, 6, 6, 2, R_GOLD)
        return icon_compose(p)

    @reg(1, 8)  # VERB_PLAN (warm parchment blueprint scroll)
    def _():
        def p(l):
            l.shaded_rbox(4, 7, 24, 18, 2, R_WOOD)
            l.shaded_box(6, 9, 20, 14, R_PAPER)
            l.line(9, 19, 22, 12, R_RUBY[2], 1.8)
            l.shaded_box(18, 10, 5, 5, R_GOLD)
        return icon_compose(p)

    @reg(2, 8)  # VERB_ACCEPT (emerald check seal)
    def _():
        def p(l):
            l.shaded_disc(16, 16, 10.5, R_EMERALD)
            l.line(10, 16, 14, 21, R_PAPER[4], 2.8)
            l.line(14, 21, 22, 11, R_PAPER[4], 2.8)
        return icon_compose(p)

    @reg(3, 8)  # VERB_DECLINE (crimson cross seal)
    def _():
        def p(l):
            l.shaded_disc(16, 16, 10.5, R_RUBY)
            l.line(11, 11, 21, 21, R_PAPER[4], 2.8)
            l.line(21, 11, 11, 21, R_PAPER[4], 2.8)
        return icon_compose(p)

    @reg(4, 8)  # VERB_LEAVE (door + exit arrow)
    def _():
        def d(l):
            l.shaded_rbox(6, 5, 13, 22, 1, R_WOOD)
            l.box(15, 15, 2, 2, R_GOLD[3])
        def a(l):
            l.poly([(17, 13), (23, 13), (23, 9), (28, 16), (23, 23), (23, 19), (17, 19)], R_GOLD[3])
        return icon_compose(d, a)

    @reg(5, 8)  # QUEST_READY (gold star scroll)
    def _():
        def p(l):
            draw_scroll(l, 5, 4, 20, 24, seal_ramp=R_EMERALD)
            l.star(15, 15, 5.5, 2.2, 5, R_GOLD)
        return icon_compose(p)

    @reg(6, 8)  # QUEST_ACTIVE (amber/gold ribbon scroll)
    def _():
        def p(l):
            draw_scroll(l, 5, 4, 20, 24, seal_ramp=R_AMBER)
            l.hline(9, 19, 12, R_BRONZE[1])
            l.hline(9, 18, 16, R_BRONZE[1])
        return icon_compose(p)

    @reg(7, 8)  # QUEST_COMBAT (crossed gold-hilt swords)
    def _():
        def s1(l):
            draw_sword(l, 6, 26, 25, 7, R_PEWTER, R_RUBY)
        def s2(l):
            draw_sword(l, 26, 26, 7, 7, R_PEWTER, R_GOLD)
        return icon_compose(s1, s2)

    @reg(8, 8)  # QUEST_PROJECT (mason trowel & beam)
    def _():
        def p(l):
            l.shaded_rbox(5, 19, 22, 7, 1, R_WOOD)
            l.line(8, 15, 14, 9, R_WOOD[2], 2.5)
            l.poly([(13, 12), (25, 6), (22, 17)], R_PEWTER[3])
        return icon_compose(p)

    @reg(9, 8)  # CRIME_PURSE (cut coin purse)
    def _():
        def p(l):
            l.poly([(11, 5), (21, 5), (18, 10), (14, 10)], R_LEATHER[2])
            l.shaded_disc(16, 18, 8.5, R_LEATHER)
            l.line(10, 21, 22, 13, IC_OUTLINE, 2)
            l.shaded_disc(19, 24, 3, R_GOLD)
        return icon_compose(p)

    @reg(10, 8)  # CRIME_SHACKLES (iron handcuffs)
    def _():
        def p(l):
            l.shaded_ring(9, 19, 5.5, 2.8, R_PEWTER)
            l.shaded_ring(23, 19, 5.5, 2.8, R_PEWTER)
            l.line(11, 13, 21, 13, R_PEWTER[2], 2)
            l.box(15, 11, 2, 4, R_PEWTER[3])
        return icon_compose(p)

    @reg(11, 8)  # CRIME_QUILL (indictment scroll & crimson seal)
    def _():
        def s(l):
            draw_scroll(l, 4, 5, 18, 22, seal_ramp=R_RUBY)
            l.hline(8, 17, 12, IC_INK)
            l.hline(8, 16, 16, IC_INK)
        def q(l):
            l.line(18, 20, 27, 5, R_PAPER[4], 3)
            l.line(16, 22, 27, 5, R_RUBY[2], 1.5)
        return icon_compose(s, q)

    @reg(12, 8)  # CRIME_JAIL (iron bars)
    def _():
        def p(l):
            l.shaded_rbox(5, 5, 22, 22, 1, R_CHARCOAL)
            for bx in (9, 14, 19, 23):
                l.box(bx, 6, 2, 20, R_PEWTER[3])
            l.hline(5, 26, 12, R_PEWTER[2])
            l.hline(5, 26, 20, R_PEWTER[2])
        return icon_compose(p)

    @reg(13, 8)  # CRIME_MASK (domino mask)
    def _():
        def p(l):
            l.poly([(4, 12), (12, 10), (16, 13), (20, 10), (28, 12), (25, 21), (18, 20), (16, 17), (14, 20), (7, 21)], R_CHARCOAL[2])
            l.ellipse(10, 15, 3, 2, R_PAPER[4])
            l.ellipse(22, 15, 3, 2, R_PAPER[4])
        return icon_compose(p)

    @reg(14, 8)  # CRIME_LOCKPICK (crossed lockpicks)
    def _():
        def p(l):
            l.line(6, 25, 22, 9, R_PEWTER[3], 2)
            l.line(22, 9, 25, 11, R_PEWTER[4], 2)
            l.line(25, 25, 9, 9, R_GOLD[3], 2)
            l.line(9, 9, 7, 12, R_GOLD[4], 2)
        return icon_compose(p)

    @reg(15, 8)  # CRIME_BADGE (watch sheriff star)
    def _():
        return icon_compose(lambda l: l.star(16, 16, 11, 5.5, 6, R_GOLD))

    # --- ROW 9: Settings & Trailing Verbs -------------------------------------------------------
    @reg(0, 9)  # CRIME_COIN
    def _():
        def p(l):
            l.shaded_disc(16, 16, 10, R_GOLD)
            l.ring(16, 16, 7.5, 6.3, R_GOLD[1])
            l.box(14, 11, 4, 10, R_GOLD[4])
        return icon_compose(p)

    @reg(1, 9)  # CRIME_STOP (raised hand palm)
    def _():
        def p(l):
            l.shaded_disc(16, 16, 11, R_RUBY)
            l.shaded_rbox(11, 14, 10, 8, 2, R_PAPER)
            for fx in (11, 14, 17, 20):
                l.box(fx, 8, 2, 7, R_PAPER[4])
        return icon_compose(p)

    @reg(2, 9)  # SET_STYLE (painter palette + brush)
    def _():
        def pal(l):
            l.shaded_ellipse(15, 16, 10, 8, R_WOOD)
            l.disc(10, 12, 2.0, R_RUBY[3])
            l.disc(16, 10, 2.0, R_GOLD[3])
            l.disc(20, 14, 2.0, R_EMERALD[3])
            l.disc(11, 19, 1.8, IC_OUTLINE)
        def brush(l):
            l.line(17, 25, 26, 14, R_GOLD[2], 2.5)
            l.shaded_disc(26, 14, 2.2, R_RUBY)
        return icon_compose(pal, brush)

    @reg(3, 9)  # SET_CAMERA (cinematic lens)
    def _():
        def p(l):
            l.shaded_rbox(5, 8, 22, 16, 2, R_CHARCOAL)
            l.box(12, 5, 8, 4, R_BRONZE[2])
            l.shaded_disc(16, 16, 6, R_GOLD)
            l.shaded_disc(16, 16, 3.5, R_PAPER)
        return icon_compose(p)

    @reg(4, 9)  # SET_HUD (clean window frame)
    def _():
        def p(l):
            l.shaded_rbox(4, 6, 24, 20, 2, R_BRONZE)
            l.box(7, 9, 18, 4, R_GOLD[3])
            l.box(7, 14, 18, 9, R_CHARCOAL[1])
            l.box(9, 16, 8, 5, R_PAPER[2])
        return icon_compose(p)

    @reg(5, 9)  # SET_AUTO (sparkling wand)
    def _():
        def p(l):
            l.line(6, 26, 21, 11, R_WOOD[2], 3)
            l.star(22, 10, 6.5, 2.5, 4, R_AMBER)
        return icon_compose(p)

    @reg(6, 9)  # SET_SCALE (diagonal expand)
    def _():
        def p(l):
            l.line(8, 24, 24, 8, R_GOLD[3], 2.5)
            l.poly([(17, 6), (26, 6), (26, 15)], R_GOLD[4])
            l.poly([(6, 17), (6, 26), (15, 26)], R_GOLD[4])
        return icon_compose(p)

    @reg(7, 9)  # SET_SPEED (winged swift quill)
    def _():
        def p(l):
            l.poly([(5, 19), (16, 8), (27, 8), (21, 17), (10, 22)], R_GOLD[3])
            l.poly([(13, 14), (27, 13), (20, 22)], R_PAPER[3])
            l.line(4, 24, 12, 24, R_AMBER[3], 2)
        return icon_compose(p)

    @reg(8, 9)  # SET_MOTION (curling wind ribbons)
    def _():
        def p(l):
            l.line(5, 11, 22, 11, R_PAPER[3], 2.2)
            l.ring(22, 8.5, 3.0, 1.4, R_GOLD[3])
            l.line(7, 17, 25, 17, R_PAPER[4], 2.2)
            l.ring(24, 20, 2.8, 1.3, R_GOLD[3])
            l.line(5, 23, 18, 23, R_PAPER[2], 2.0)
        return icon_compose(p)

    @reg(9, 9)  # SET_HINTS (keycap)
    def _():
        def p(l):
            l.shaded_rbox(5, 6, 22, 20, 3, R_BRONZE)
            l.shaded_rbox(8, 8, 16, 13, 2, R_CHARCOAL)
            l.box(13, 12, 6, 2, R_GOLD[4])
            l.box(13, 12, 2, 6, R_GOLD[4])
            l.box(13, 17, 6, 2, R_GOLD[4])
            l.box(13, 14, 5, 2, R_GOLD[3])
        return icon_compose(p)

    @reg(10, 9)  # SET_VOLUME (chime bell)
    def _():
        def p(l):
            l.poly([(16, 6), (21, 10), (24, 21), (8, 21), (11, 10)], R_GOLD[2])
            l.shaded_rbox(6, 20, 20, 3, 1, R_GOLD)
            l.shaded_disc(16, 25, 2.3, R_BRONZE)
            l.line(25, 12, 28, 10, R_AMBER[3], 1.8)
            l.line(26, 17, 29, 17, R_AMBER[3], 1.8)
        return icon_compose(p)

    @reg(11, 9)  # SET_SPEECH (herald horn)
    def _():
        def p(l):
            l.poly([(5, 15), (22, 7), (22, 25), (5, 17)], R_GOLD[2])
            l.box(22, 6, 3, 20, R_GOLD[4])
            l.line(26, 12, 29, 10, R_AMBER[3], 1.8)
            l.line(26, 20, 29, 22, R_AMBER[3], 1.8)
        return icon_compose(p)

    @reg(12, 9)  # SET_MUTE (slashed bell)
    def _():
        def b(l):
            l.poly([(16, 6), (21, 10), (24, 21), (8, 21), (11, 10)], R_PEWTER[2])
            l.shaded_rbox(6, 20, 20, 3, 1, R_PEWTER)
        def s(l):
            l.line(6, 25, 25, 6, R_RUBY[2], 3)
        return icon_compose(b, s)

    @reg(13, 9)  # SET_RESET (circular amber reset arrow)
    def _():
        def p(l):
            for deg in range(45, 330, 6):
                rad = math.radians(deg)
                l.disc(16 + math.cos(rad) * 8.2, 16 + math.sin(rad) * 8.2, 1.8, R_GOLD[3])
            l.poly([(20, 6), (26, 12), (18, 13)], R_GOLD[4])
        return icon_compose(p)

    @reg(14, 9)  # VERB_EYE (observant eye, amber/emerald iris)
    def _():
        def p(l):
            l.shaded_ellipse(16, 16, 11, 6.5, R_PAPER)
            l.shaded_disc(16, 16, 4.5, R_AMBER)
            l.disc(16, 16, 2.2, IC_OUTLINE)
            l.box(14, 14, 1, 1, R_PAPER[4])
        return icon_compose(p)

    @reg(15, 9)  # VERB_THANKS (warm bow ribbon)
    def _():
        def p(l):
            l.poly([(15, 15), (5, 7), (5, 21)], R_RUBY[2])
            l.poly([(17, 15), (27, 7), (27, 21)], R_RUBY[2])
            l.line(15, 16, 9, 26, R_GOLD[3], 3)
            l.line(17, 16, 23, 26, R_GOLD[3], 3)
            l.shaded_disc(16, 15, 3.5, R_GOLD)
        return icon_compose(p)

    assert len(painters) == 160, f"expected 160 icon painters, got {len(painters)}"
    for row_idx in range(10):
        for col_idx in range(16):
            sprite = painters[(col_idx, row_idx)]()
            sprite.draw_into(atlas, col_idx, row_idx)

    return atlas


def generate_stat_widgets():
    """
    64x32 chip & progress bar sheet (Stoneborn-harmonized chrome & tintable fill):
      (0, 0, 24, 16)  - ambient chip / role pill idle (4px nine-slice)
      (24, 0, 24, 16) - ambient chip / role pill hover (4px nine-slice)
      (0, 18, 24, 6)  - recessed progress bar track (3px horizontal three-slice)
      (28, 18, 24, 4) - neutral light-bevel progress fill (2px horizontal three-slice, tinted via setColor)
    """
    img = new_img(64, 32)
    chips = [
        (0, CHARCOAL_MID, GOLD_LIGHT, BRONZE_DARK, GOLD_MID, CHARCOAL_DEEP),
        (24, ROW_HOVER_BG, ACCENT_WHITE, GOLD_BRIGHT, GOLD_LIGHT, CHARCOAL_MID),
    ]
    for ox, fill_col, top_bevel, bot_bevel, side_bevel, corner_shadow in chips:
        w, h = 24, 16
        fill_rect(img, ox + 1, 1, ox + w - 1, h - 1, fill_col)
        hline(img, ox + 1, ox + w - 2, 0, OBSIDIAN)
        hline(img, ox + 1, ox + w - 2, h - 1, OBSIDIAN)
        vline(img, ox, 1, h - 2, OBSIDIAN)
        vline(img, ox + w - 1, 1, h - 2, OBSIDIAN)

        px(img, ox, 0, TRANSPARENT)
        px(img, ox + w - 1, 0, TRANSPARENT)
        px(img, ox, h - 1, TRANSPARENT)
        px(img, ox + w - 1, h - 1, TRANSPARENT)

        hline(img, ox + 2, ox + w - 3, 1, top_bevel)
        hline(img, ox + 2, ox + w - 3, h - 2, bot_bevel)
        vline(img, ox + 1, 2, h - 3, side_bevel)
        vline(img, ox + w - 2, 2, h - 3, bot_bevel)

        for cx, cy in [(ox + 1, 1), (ox + w - 2, 1), (ox + 1, h - 2), (ox + w - 2, h - 2)]:
            px(img, cx, cy, OBSIDIAN)
        px(img, ox + 2, 2, corner_shadow)
        px(img, ox + w - 3, 2, corner_shadow)

    # Progress bar track at (0, 18, 24, 6) -> 1px obsidian rim + 4px recessed trough
    tx, ty, tw, th = 0, 18, 24, 6
    hline(img, tx, tx + tw - 1, ty, OBSIDIAN)
    hline(img, tx, tx + tw - 1, ty + th - 1, OBSIDIAN)
    vline(img, tx, ty, ty + th - 1, OBSIDIAN)
    vline(img, tx + tw - 1, ty, ty + th - 1, OBSIDIAN)
    hline(img, tx + 1, tx + tw - 2, ty + 1, c("#141618"))
    hline(img, tx + 1, tx + tw - 2, ty + 2, c("#1B1E21"))
    hline(img, tx + 1, tx + tw - 2, ty + 3, c("#202327"))
    hline(img, tx + 1, tx + tw - 2, ty + 4, c("#272B2F"))
    px(img, tx + 1, ty + 1, BRONZE_DARK)
    px(img, tx + tw - 2, ty + 1, BRONZE_DARK)

    # Neutral light-bevel progress bar fill at (28, 18, 24, 4) for multiplicative tinting
    fx, fy, fw = 28, 18, 24
    hline(img, fx + 1, fx + fw - 2, fy + 0, (255, 255, 255, 255))
    hline(img, fx + 1, fx + fw - 2, fy + 1, (238, 238, 238, 255))
    hline(img, fx + 1, fx + fw - 2, fy + 2, (212, 212, 212, 255))
    hline(img, fx + 1, fx + fw - 2, fy + 3, (176, 176, 176, 255))
    for end_x in (fx, fx + fw - 1):
        px(img, end_x, fy + 0, (232, 232, 232, 255))
        px(img, end_x, fy + 1, (214, 214, 214, 255))
        px(img, end_x, fy + 2, (190, 190, 190, 255))
        px(img, end_x, fy + 3, (158, 158, 158, 255))
    return img


def generate_stat_icons():
    """
    128x16 pixel-art stat icon atlas (eight 16x16 cells, 12x12 art centered at +2,+2):
      0 HEALTH, 1 HUNGER, 2 THIRST, 3 ENERGY, 4 TEMPERATURE, 5 SCHEDULE, 6 FARMER, 7 COOK
    """
    atlas = new_img(128, 16)
    pal = {
        ".": TRANSPARENT,
        "K": IC_OUTLINE,
        # Ruby (heart & thermometer mercury)
        "r": R_RUBY[0],
        "d": R_RUBY[1],
        "m": R_RUBY[2],
        "l": R_RUBY[3],
        "p": c("#F6DCD5"),
        # Roasted meat / Bronze / Pot
        "o": R_BRONZE[1],
        "n": R_BRONZE[2],
        "c": R_BRONZE[3],
        "a": R_AMBER[3],
        "z": R_AMBER[4],
        # Gold / Lightning / Wheat / Clock bezel
        "g": R_GOLD[2],
        "y": R_GOLD[3],
        "Y": c("#FFF0B5"),
        # Paper / Bone / Clock dial / Steam
        "s": R_PAPER[0],
        "w": R_PAPER[2],
        "b": R_PAPER[4],
        # Water droplet
        "U": c("#1C4952"),
        "u": c("#2C6E79"),
        "v": c("#4B99A3"),
        "q": c("#83CDD4"),
        "Q": c("#DCF7F9"),
        # Pewter / Glass / Thermometer tube
        "i": R_PEWTER[1],
        "I": R_PEWTER[2],
        "j": R_PEWTER[3],
        # Leather wheat band
        "t": R_LEATHER[1],
        "T": R_LEATHER[2],
    }

    icons = [
        # 0: HEALTH (classic shaded ruby RPG heart)
        [
            "..KKK..KKK..",
            ".KlmlKKmmdK.",
            "KlpmlmmmmmdK",
            "KlpmmmmmmmdK",
            "KlmmmmmmmmdK",
            "KlmmmmmmmddK",
            ".KmmmmmmmdK.",
            "..KmmmmddK..",
            "...KmmddK...",
            "....KmdK....",
            ".....KK.....",
            "............",
        ],
        # 1: HUNGER (roasted meat drumstick)
        [
            "..KKKKK.....",
            ".KzccnnK....",
            "KzcnnnnoK...",
            "KacnnnnooK..",
            "KcnnnnoooK..",
            ".KnnnoooK...",
            "..KKnoobbK..",
            "....KKKbwKK.",
            "......KbbbwK",
            "......KbwssK",
            ".......KKKK.",
            "............",
        ],
        # 2: THIRST (crisp shaded water droplet)
        [
            ".....KK.....",
            "....KvvK....",
            "....KqvK....",
            "...KQqvuK...",
            "...KqvuuK...",
            "..KQvuuuuK..",
            ".KQqvuuuuUK.",
            ".KqvuuuuUUK.",
            ".KvuuuuUUUK.",
            "..KuuuUUUK..",
            "...KUUUUK...",
            "....KKKK....",
        ],
        # 3: ENERGY (golden lightning bolt)
        [
            "....KKKKKK..",
            "...KyYwwyK..",
            "..KyYwwygK..",
            ".KyYwwyKK...",
            ".KYwwwwKKKK.",
            ".KyYwwYYyyK.",
            "..KKKKYwygK.",
            "....KYwygK..",
            "...KYwygK...",
            "..KyygKK....",
            "..KyKK......",
            "..KK........",
        ],
        # 4: TEMPERATURE (pewter/glass thermometer with ruby bulb & graduation ticks)
        [
            "....KKKK....",
            "....KbjK.j..",
            "....KbIK....",
            "....KbmK.j..",
            "....KlmK....",
            "...KKlmKKj..",
            "..KplmmmdK..",
            "..KlmmmmdK..",
            "..KmmmmddK..",
            "..KmmmdddK..",
            "...KddddK...",
            "....KKKK....",
        ],
        # 5: SCHEDULE (brass pocket sundial / clock)
        [
            "...KKKKK....",
            "..KgyYygK...",
            ".KgbwbbwgK..",
            "KgbwbKwbbgK.",
            "KgbwbKwbbgK.",
            "KgbwwKKKbgK.",
            "KgbwbbwbsgK.",
            "KgbwbbwssgK.",
            ".KgbwsssgK..",
            "..KgggggK...",
            "...KKKKK....",
            "............",
        ],
        # 6: FARMER (tied golden wheat sheaf)
        [
            "..KK.KK.KK..",
            ".KyYKYyKYyK.",
            ".KgyKgyKgyK.",
            ".KyYKYyKYyK.",
            ".KgyKgyKgyK.",
            "..KKgygyKK..",
            "...KTttTK...",
            "...KTttTK...",
            "..KgygygyK..",
            ".KgygKKgygK.",
            ".KooK..KooK.",
            "..KK....KK..",
        ],
        # 7: COOK (steaming copper-bronze stew pot)
        [
            "...w....b...",
            "....b..w....",
            "...w....b...",
            "..KKKKKKKK..",
            ".KjzaaaaoIK.",
            "KKcnnnnnnoKK",
            "KjcnnnnnnoiK",
            "KKnnnnnnnoKK",
            ".KcnnnnnooK.",
            ".KnnnnnoooK.",
            "..KooooooK..",
            "...KKKKKK...",
        ],
    ]

    for col_idx, grid in enumerate(icons):
        assert len(grid) == 12, f"stat icon {col_idx} height {len(grid)} != 12"
        for ry, row in enumerate(grid):
            assert len(row) == 12, f"stat icon {col_idx} row {ry} width {len(row)} != 12: {row!r}"
            for rx, ch in enumerate(row):
                skip_outline = (col_idx == 7 and ry < 3) or (col_idx == 4 and rx == 9 and ry in (1, 3, 5))
                if ch not in (".", "K") and not skip_outline:
                    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                        nx, ny = rx + dx, ry + dy
                        assert 0 <= nx < 12 and 0 <= ny < 12, f"icon {col_idx} edge leak at ({rx},{ry})"
                        assert grid[ny][nx] != ".", f"icon {col_idx} un-outlined pixel at ({rx},{ry}) -> ({nx},{ny})"
                color = pal[ch]
                if color[3] > 0:
                    px(atlas, col_idx * 16 + 2 + rx, 2 + ry, color)
    return atlas


def save_all(out_dir, preview_path=None):
    out_dir.mkdir(parents=True, exist_ok=True)
    generated = {
        "panel_charcoal.png": generate_panel_charcoal(),
        "panel_parchment.png": generate_panel_parchment(),
        "parchment_tail.png": generate_parchment_tail(),
        "nameplate_frame.png": generate_nameplate_frame(),
        "portrait_frame.png": generate_portrait_frame(),
        "selection_cyan.png": generate_selection_cyan(),
        "row_idle.png": generate_row_state(ROW_IDLE_BG, ROW_IDLE_RIM, ROW_IDLE_INNER, ROW_IDLE_SHADOW),
        "row_hover.png": generate_row_state(ROW_HOVER_BG, ROW_HOVER_RIM, ROW_HOVER_INNER, ROW_IDLE_SHADOW),
        "row_disabled.png": generate_row_state(ROW_DISABLED_BG, ROW_DISABLED_RIM, ROW_DISABLED_BG, ROW_IDLE_SHADOW),
        "utility_button.png": generate_utility_button(),
        "ornaments.png": generate_ornaments(),
        "icons.png": generate_icons(),
        "stat_widgets.png": generate_stat_widgets(),
        "stat_icons.png": generate_stat_icons(),
    }
    for name, img in generated.items():
        img.save(out_dir / name, format="PNG", optimize=True)

    if preview_path is not None:
        preview_path.parent.mkdir(parents=True, exist_ok=True)
        canvas = Image.new("RGBA", (960, 880), (24, 19, 15, 255))
        for y in range(0, canvas.height, 16):
            for x in range(0, canvas.width, 16):
                if ((x // 16) + (y // 16)) % 2 == 0:
                    fill_rect(canvas, x, y, x + 16, y + 16, (32, 25, 20, 255))
        x_cursor, y_cursor, row_h = 16, 16, 0
        for name, img in generated.items():
            zoom = 1 if name == "icons.png" else 3
            scaled = img.resize((img.width * zoom, img.height * zoom), Image.Resampling.NEAREST)
            if x_cursor + scaled.width + 16 > canvas.width:
                x_cursor = 16
                y_cursor += row_h + 24
                row_h = 0
            canvas.alpha_composite(scaled, (x_cursor, y_cursor))
            x_cursor += scaled.width + 20
            row_h = max(row_h, scaled.height)
        canvas.save(preview_path, format="PNG")
    return list(generated.keys())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=OUT_DIR)
    parser.add_argument("--preview", type=Path, default=None)
    args = parser.parse_args()
    names = save_all(args.out, args.preview)
    print(f"Generated {len(names)} textures in {args.out}: {', '.join(names)}")


if __name__ == "__main__":
    main()
