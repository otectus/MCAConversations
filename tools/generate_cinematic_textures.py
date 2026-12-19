#!/usr/bin/env python3
"""
Procedural pixel-art generator for MCAConversations CINEMATIC dialogue UI assets.
Outputs crisp Stoneborn-harmonized slate, pewter, weathered linen,
and saddle-leather accents with 16px artwork in 32px atlas cells.
"""
import argparse
from pathlib import Path
from PIL import Image

from icon_art import generate_icons, generate_stat_icons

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
    # Tapered caps stay outside the vertically stretched centre strip.
    for y in range(6, 18):
        width = min(2, y - 5, 18 - y)
        hline(img, 2, 1 + width, y, c("#E4B960"))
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

    # Jewels and notification glint. Keep the ornamental UVs usable by packs.
    for x0, span in ((0, 13), (16, 5), (24, 7)):
        radius = span // 2
        for y in range(-min(4, radius), min(4, radius) + 1):
            half = (max(0, 3 - 2 * abs(y)) if span == 7 else
                    radius - (abs(y) * 3 // 2 if span == 13 else abs(y)))
            for x in range(-half, half + 1):
                tone = "#FFF0CC" if x + y < 0 else "#E4B960"
                if abs(x) == half and span != 7:
                    tone = "#AD7134"
                px(img, x0 + radius + x, min(4, radius) + y, c(tone))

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
        chev_col = c("#FFF0CC" if hovered else "#D3B782")
        for dy, row in enumerate(("..XX..", ".XXXX.", "XX..XX", "XX..XX")):
            for dx, mark in enumerate(row):
                if mark == "X":
                    px(img, ax + 2 + dx, ay + (3 + dy if is_up else 6 - dy), chev_col)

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
            px(img, sx + 2, y, ACCENT_WHITE)
            px(img, sx + 3, y, GOLD_HIGHLIGHT)
            px(img, sx + 4, y, ACCENT_MID)

    return img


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
