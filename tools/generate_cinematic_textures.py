#!/usr/bin/env python3
"""
Deterministic pixel-art generator for the MCA: Conversations CINEMATIC GUI texture kit.

Generates crisp, Minecraft-native nearest-neighbor RGBA PNG assets under:
  src/main/resources/assets/mcaconversations/textures/gui/cinematic/

Optionally writes a zoomed inspection sheet when --preview <path> is given.
"""

import argparse
from pathlib import Path
from PIL import Image, ImageDraw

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

ROW_IDLE_BG = c("#313438", 236)
ROW_IDLE_RIM = c("#3A3D40", 245)
ROW_IDLE_INNER = c("#43474A", 240)
ROW_IDLE_SHADOW = c("#181A1C", 250)

ROW_HOVER_BG = c("#41454A", 242)
ROW_HOVER_RIM = c("#646867", 252)
ROW_HOVER_INNER = c("#55595C", 246)

ROW_DISABLED_BG = c("#212326", 220)
ROW_DISABLED_RIM = c("#2B2E30", 235)

CYAN_FILL = c("#454A50", 244)
CYAN_FILL_BRIGHT = c("#50555A", 248)
CYAN_DARK = c("#373A3E")
CYAN_MID = c("#626668")
CYAN_BRIGHT = c("#858985")
CYAN_GLOW = c("#A19D90")
CYAN_WHITE = c("#C7B58E")

KEYCAP_BG = c("#27292C", 250)
KEYCAP_INNER = c("#27292C", 255)
KEYCAP_RIM_LIGHT = c("#484C50")
KEYCAP_RIM_MID = c("#34373B")
KEYCAP_RIM_DARK = c("#181A1C")

# Icon palette
IC_OUTLINE = c("#0B0D11")
IC_GOLD_DARK = c("#604F37")
IC_GOLD_MID = c("#9A896B")
IC_GOLD_BRIGHT = c("#C7B58E")
IC_GOLD_PEAK = c("#E2D4B6")
IC_CYAN_DARK = c("#465762")
IC_CYAN_MID = c("#8296A0")
IC_CYAN_BRIGHT = c("#ACBBC7")
IC_PAPER = c("#D6CDBA")
IC_PAPER_SHADE = c("#C9B08A")
IC_INK = c("#4A3522")
IC_WOOD_DARK = c("#6B4425")
IC_WOOD_LIGHT = c("#9A683E")
IC_STEEL_DARK = c("#6B7787")
IC_STEEL_MID = c("#9AA7B8")
IC_STEEL_LIGHT = c("#D4DFEC")
IC_RED_DARK = c("#724343")
IC_RED_MID = c("#A56360")
IC_RED_BRIGHT = c("#D69D96")
IC_GREEN_DARK = c("#425649")
IC_GREEN_MID = c("#798D71")
IC_GREEN_BRIGHT = c("#A9BBA2")
IC_PURPLE_DARK = c("#5A337A")
IC_PURPLE_MID = c("#8E52BA")
IC_PURPLE_BRIGHT = c("#C896F0")
IC_CREAM = c("#F7F3EA")
IC_SLATE = c("#AAB2C0")
IC_DARK = c("#2A2F3A")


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
    """
    24x18 open-throat bottom speech tail, aligned at (dlgX + 8, dlgTop + dlgH - 6).

    Rows y=0..5 sit directly over panel_parchment's bottom 6-row bevel inside the horizontal
    stretch zone (tail x >= 4 => dlgX + 12, strictly clear of the 12px bottom-left corner).
    Across the throat mouth, parchment fills y=0..5 completely while the outer OBSIDIAN and
    GOLD/BRONZE rim turn seamlessly downward into the sloping tail with 4-connected outlines
    and zero diagonal pinholes.
    """
    w, h = 24, 18
    img = new_img(w, h)

    # Exact (left_outer, right_outer) bounds per row for crisp 4-connected geometry
    # Mouth spans x=5..21 at y=0..5, curving down-left cleanly to tip at x=2..3, y=17.
    spans = [
        (6, 20),  # y=0: interior PARCHMENT_BASE
        (6, 20),  # y=1: throat opens through PARCHMENT_EDGE
        (6, 20),  # y=2: turns inner OBSIDIAN down cleanly
        (6, 20),  # y=3: turns GOLD_MID down cleanly
        (6, 20),  # y=4: turns BRONZE_DARK down cleanly
        (6, 20),  # y=5: aligns with outer OBSIDIAN bottom edge of panel
        (5, 18),  # y=6
        (5, 16),  # y=7
        (5, 14),  # y=8
        (4, 13),  # y=9
        (4, 11),  # y=10
        (3, 10),  # y=11
        (3, 8),   # y=12
        (2, 7),   # y=13
        (2, 6),   # y=14
        (1, 5),   # y=15
        (1, 4),   # y=16
        (1, 3),   # y=17 (tip)
    ]

    # Rows 0..5: seamlessly bridge panel_parchment's horizontal rim into the vertical/sloping tail
    # panel_parchment bottom rows (tail-local y):
    #   y=0: PARCHMENT_BASE
    #   y=1: PARCHMENT_EDGE
    #   y=2: OBSIDIAN
    #   y=3: GOLD_MID
    #   y=4: BRONZE_DARK
    #   y=5: OBSIDIAN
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
            # Inner OBSIDIAN ends cleanly at the corner bevel; throat opens smoothly
            px(img, lo, y, OBSIDIAN)
            px(img, lo + 1, y, PARCHMENT_EDGE)
            for x in range(lo + 2, ro - 1):
                px(img, x, y, PARCHMENT_BASE)
            px(img, ro - 1, y, PARCHMENT_EDGE)
            px(img, ro, y, OBSIDIAN)
        elif y == 3:
            # GOLD_MID bevel turns down along left and right edges
            px(img, lo, y, GOLD_LIGHT)
            px(img, lo + 1, y, PARCHMENT_EDGE)
            for x in range(lo + 2, ro - 1):
                px(img, x, y, PARCHMENT_BASE)
            px(img, ro - 1, y, PARCHMENT_EDGE)
            px(img, ro, y, GOLD_MID)
        elif y == 4:
            # BRONZE_DARK meets outer OBSIDIAN step smoothly
            px(img, lo, y, GOLD_LIGHT)
            px(img, lo + 1, y, PARCHMENT_EDGE)
            for x in range(lo + 2, ro - 1):
                px(img, x, y, PARCHMENT_BASE)
            px(img, ro - 1, y, PARCHMENT_EDGE)
            px(img, ro, y, BRONZE_DARK)
        elif y == 5:
            # Outer OBSIDIAN of panel_parchment turns cleanly down into tail walls
            px(img, lo - 1, y, OBSIDIAN)
            px(img, lo, y, GOLD_LIGHT)
            px(img, lo + 1, y, PARCHMENT_EDGE)
            for x in range(lo + 2, ro - 1):
                px(img, x, y, PARCHMENT_BASE)
            px(img, ro - 1, y, PARCHMENT_EDGE)
            px(img, ro, y, BRONZE_MID)
            px(img, ro + 1, y, OBSIDIAN)

    #Wait: ensure left/right outer OBSIDIAN on y=6..17 connects cleanly to (lo-1, 5) and (ro+1, 5)!
    # At y=5: outer OBSIDIAN is at x=5 (lo-1=5) and x=21 (ro+1=21).
    # So at y=6 let's ensure left wall touches x=5 and right wall steps cleanly:
    # Let's check: spans[6] = (5, 19) -> (5,6) directly below (5,5), and right side:
    # Add (20, 6) OBSIDIAN so (21,5)->(20,5?) wait: at y=5, x=21 is OBSIDIAN, x=20 is BRONZE_MID.
    # Let's adjust y=6..17 with explicit 4-connected outline pixels!
    tail_rows = [
        # (left_obsidian, right_obsidian_start, right_obsidian_end)
        (5, 19, 20),  # y=6  (touches (5,5) vertically and (21,5) diag with (20,5)=BRONZE_MID + (20,6)=OBSIDIAN)
        (5, 17, 19),  # y=7
        (4, 15, 17),  # y=8
        (4, 13, 15),  # y=9
        (3, 11, 13),  # y=10
        (3, 10, 11),  # y=11
        (2, 8, 10),   # y=12
        (2, 7, 8),    # y=13
        (1, 5, 7),    # y=14
        (1, 4, 5),    # y=15
        (1, 3, 4),    # y=16
        (1, 2, 3),    # y=17 (tip)
    ]
    for idx, (lo, ro_s, ro_e) in enumerate(tail_rows):
        y = 6 + idx
        if y == h - 1:
            for x in range(lo, ro_e + 1):
                px(img, x, y, OBSIDIAN)
            continue
        # Left outline (connect to previous row's lo so there's no diagonal hole)
        prev_lo = tail_rows[idx - 1][0] if idx > 0 else 5
        left_end = max(lo, prev_lo - 1) if lo < prev_lo else lo
        for x in range(lo, left_end + 1):
            px(img, x, y, OBSIDIAN)
        # Left gold bevel
        bevel_x = left_end + 1
        if bevel_x < ro_s:
            px(img, bevel_x, y, GOLD_LIGHT if y < 13 else GOLD_BRIGHT)
        # Right obsidian wall
        for x in range(ro_s, ro_e + 1):
            px(img, x, y, OBSIDIAN)
        # Right bronze bevel + parchment shade
        r_bevel = ro_s - 1
        if r_bevel > bevel_x:
            px(img, r_bevel, y, BRONZE_MID if y < 14 else GOLD_MID)
        # Fill parchment interior
        for x in range(bevel_x + 1, r_bevel):
            col = PARCHMENT_EDGE if x == r_bevel - 1 and y < 13 else PARCHMENT_BASE
            px(img, x, y, col)

    # Extra continuity check at (20,5)-(21,5) -> (20,6):
    # At y=5, x=21 is OBSIDIAN on panel_parchment (and in tail), and at y=6, x=20 is OBSIDIAN.
    # Also fill (19,5) with BRONZE_MID and (20,5) with OBSIDIAN? No, at y=5 x=20 is BRONZE_MID, (20,6) is OBSIDIAN directly below it,
    # and (21,5) is OBSIDIAN directly diagonally adjacent while (20,5) is opaque BRONZE_MID -> completely closed, zero background leak!
    # Wait: if (21,5) is OBSIDIAN and (20,6) is OBSIDIAN, adding (21,6)=TRANSPARENT and (20,5)=BRONZE_MID means the dark outline goes
    # diagonally from (21,5) to (20,6) backed by opaque BRONZE_MID at (20,5). That's classic pixel art!
    # Even cleaner: let's set y=5: x=20=OBSIDIAN, x=19=BRONZE_MID, x=18=PARCHMENT_EDGE, so (21,5)# -> (20,5)# -> (20,6)# is 4-connected!
    px(img, 18, 5, PARCHMENT_EDGE)
    px(img, 19, 5, BRONZE_MID)
    px(img, 20, 5, OBSIDIAN)
    return img


def generate_nameplate_frame():
    """36x24, 8px nine-slice corners. Compact ornate charcoal+gold plate for speaker name & plaques."""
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
    """32x32, 6px nine-slice corners. Ornate beveled gold+obsidian square frame for portrait."""
    w, h = 32, 32
    img = new_img(w, h)
    fill_rect(img, 3, 3, w - 3, h - 3, c("#101319", 252))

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
    """32x20, 6px nine-slice corners. Crisp obsidian-outlined slate inset with subtle top/bottom bevel."""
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
        (20, c("#222834", 255), GOLD_BRIGHT, GOLD_MID, GOLD_HIGHLIGHT),
        (40, CYAN_FILL, CYAN_BRIGHT, CYAN_MID, CYAN_GLOW),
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
      (0, 0, 13, 9)   - top/bottom center cyan diamond jewel in gold bezel
      (16, 0, 5, 5)   - small cyan side diamond accent
      (24, 0, 7, 7)   - cyan-gold NEW sparkle pip
      (0, 12, 16, 14) - keycap badge (4px nine-slice)
      (18, 12, 10, 10)- scrollbar up chevron idle
      (28, 12, 10, 10)- scrollbar up chevron hover
      (38, 12, 10, 10)- scrollbar down chevron idle
      (48, 12, 10, 10)- scrollbar down chevron hover
      (58, 0, 6, 16)  - cyan scrollbar thumb (3-slice vertical: 3px top, 10px mid, 3px bot)
    """
    img = new_img(64, 32)

    for y in range(9):
        dy = abs(y - 4)
        for x in range(13):
            dx = abs(x - 6)
            if dx + dy <= 2:
                col = CYAN_WHITE if (dx == 0 and y <= 4) else (CYAN_GLOW if dx + dy <= 1 else CYAN_BRIGHT)
                px(img, x, y, col)
            elif dx + dy == 3:
                px(img, x, y, CYAN_MID if y <= 5 else CYAN_DARK)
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
                px(img, 16 + x, y, CYAN_WHITE)
            elif d == 1:
                px(img, 16 + x, y, CYAN_BRIGHT)
            elif d == 2:
                px(img, 16 + x, y, CYAN_DARK)

    for i in range(7):
        px(img, 24 + 3, i, CYAN_BRIGHT if abs(i - 3) <= 2 else CYAN_MID)
        px(img, 24 + i, 3, CYAN_BRIGHT if abs(i - 3) <= 2 else CYAN_MID)
    px(img, 24 + 3, 3, CYAN_WHITE)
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

    arrows = [
        (18, True, False),
        (28, True, True),
        (38, False, False),
        (48, False, True),
    ]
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
                px(img, sx + x, y, CYAN_GLOW)
        elif y == 14:
            for x in range(1, 5):
                px(img, sx + x, y, CYAN_DARK)
        else:
            px(img, sx + 1, y, CYAN_BRIGHT)
            px(img, sx + 2, y, CYAN_GLOW)
            px(img, sx + 3, y, CYAN_BRIGHT)
            px(img, sx + 4, y, CYAN_MID)

    return img


def paint_grid_icon(atlas, col_idx, row_idx, rows, palette):
    """Paints a 16x16 character-map grid into the 256x256 icons.png atlas."""
    ox = col_idx * 16
    oy = row_idx * 16
    for y, row in enumerate(rows[:16]):
        for x, ch in enumerate(row[:16]):
            if ch in palette:
                px(atlas, ox + x, oy + y, palette[ch])


def generate_icons():
    """256x256 (16x16 grid of 16x16 crisp pixel-art icons)."""
    atlas = new_img(256, 256)
    P = {
        "O": IC_OUTLINE,
        "G": IC_GOLD_MID,
        "g": IC_GOLD_DARK,
        "Y": IC_GOLD_BRIGHT,
        "y": IC_GOLD_PEAK,
        "C": IC_CYAN_MID,
        "c": IC_CYAN_DARK,
        "B": IC_CYAN_BRIGHT,
        "W": IC_CREAM,
        "P": IC_PAPER,
        "p": IC_PAPER_SHADE,
        "K": IC_INK,
        "D": IC_WOOD_DARK,
        "L": IC_WOOD_LIGHT,
        "S": IC_STEEL_MID,
        "s": IC_STEEL_DARK,
        "I": IC_STEEL_LIGHT,
        "R": IC_RED_MID,
        "r": IC_RED_DARK,
        "H": IC_RED_BRIGHT,
        "E": IC_GREEN_MID,
        "e": IC_GREEN_DARK,
        "A": IC_GREEN_BRIGHT,
        "V": IC_PURPLE_MID,
        "v": IC_PURPLE_DARK,
        "U": IC_PURPLE_BRIGHT,
        "M": IC_SLATE,
        "Z": IC_DARK,
    }

    def icon(col, row, grid):
        assert len(grid) == 16 and all(len(r) == 16 for r in grid), f"bad icon at ({col},{row})"
        paint_grid_icon(atlas, col, row, grid, P)

    # --- ROW 0: Categories & Core ----------------------------------------------------------------
    # (0,0) CONVERSATIONS
    icon(0, 0, [
        "................", "................", "...OOOOOOOOOO...", "..OBBBBBBBBBBO..",
        ".OBCCCCCCCCCCBO.", ".OBCCWWCCWWCCBO.", ".OBCCWWCCWWCCBO.", ".OBCCCCCCCCCCBO.",
        ".OBCCCCCCCCCCBO.", "..OCCCCCCCCCCO..", "...OOOCCOOOOO...", "....OCCO........",
        "...OCO..........", "...OO...........", "................", "................",
    ])
    # (1,0) STORIES (theater masks)
    icon(1, 0, [
        "................", "..OOOOOO........", ".OYYYYYYO.......", ".OYOOYOOYO......",
        ".OYWYYWYYO......", ".OYYYYYYYO......", ".OYYOOYYO.OOOOO.", "..OYOOYO.OggggO.",
        "...OOOO..OgOOgO.", ".........OgWWgO.", ".........OggggO.", "..........OggO..",
        "..........OOOO..", "................", "................", "................",
    ])
    # (2,0) INFORMATION (open book)
    icon(2, 0, [
        "................", "................", "..OOOOO..OOOOO..", ".OPPPPYOOYPPPPO.",
        ".OPKKPYOOYPKKPO.", ".OPPPPYOOYPPPPO.", ".OPKKPYOOYPKKPO.", ".OPPPPYOOYPPPPO.",
        ".OPKKPYOOYPKKPO.", ".OPPPPYOOYPPPPO.", ".OGGGGGOOGGGGGO.", "..OOOOOOOOOOOO..",
        "................", "................", "................", "................",
    ])
    # (3,0) RELATIONSHIPS
    icon(3, 0, [
        "................", ".....OOOO.......", "....OYYYYO......", "....OYYYYO......",
        ".....OOOO..OOO..", "...OOOOOO.OGGGO.", "..OYYYYYYOOGGGO.", "..OYYYYYYO.OOO..",
        "..OYYYYYYOGGGGGO", "..OYYYYYYOGGGGGO", "..OYYYYYYOGGGGGO", "...OOOOOO.OOOOO.",
        "................", "................", "................", "................",
    ])
    # (4,0) ACTIVITIES
    icon(4, 0, [
        ".......OO.......", "......OyyO......", "......OYYO......", ".....OYYYYO..OO.",
        "....OYYYYYYOOYYO", ".OOOOYYYYYYOYYO.", "OyyyyYYYYYYYO...", ".OOOOYYYYYYYO...",
        "....OYYYYYYO....", ".....OYYYYO.....", "......OYYO..OO..", "......OYYO.OyyO.",
        ".......OO...OO..", "................", "................", "................",
    ])
    # (5,0) ACTIONS (satchel)
    icon(5, 0, [
        "................", "......OOOO......", ".....OYYYYO.....", "...OOOGGGGOOO...",
        "..OLLLLLLLLLLO..", ".OLLGGGGGGGGLLO.", ".OLLGYYYYYYGLLO.", ".OLLGGGGGGGGLLO.",
        ".ODDDDDDDDDDDDO.", ".ODDLLDDDDLLDDO.", ".ODDDDDDDDDDDDO.", "..OOOOOOOOOOOO..",
        "................", "................", "................", "................",
    ])
    # (6,0) WORK (pickaxe)
    icon(6, 0, [
        "................", ".....OOOOOO.....", "....OIIIIIIO....", "...OISSSSSSYO...",
        ".......OOYLO....", ".......OLLO.....", "......OLLO......", ".....OLLO.......",
        "....OLLO........", "...OLLO.........", "..OLLO..........", "..OLO...........",
        "...O............", "................", "................", "................",
    ])
    # (7,0) QUESTS (wax-sealed scroll with !)
    icon(7, 0, [
        "................", "...OOOOOOOOOO...", "..OGGGGGGGGGGO..", "..OGPPPPPPPpGO..",
        "...OPPPYYPPpO...", "...OPPPYYPPpO...", "...OPPPYYPPpO...", "...OPPPPPPPpO...",
        "...OPPPYYPPpO...", "...OPPPPPPPpO...", "..OGPPPRRPPpGO..", "..OGGGGRRGGGGO..",
        "...OOOOOOOOOO...", "................", "................", "................",
    ])
    # (8,0) CHAT_BUBBLES (twin cyan & gold bubbles)
    icon(8, 0, [
        "................", "..OOOOOOO.......", ".OBBBBBBBBO.....", ".OBCCWWCCBO.....",
        ".OBCCCCCCBOOOOO.", "..OOOOCCOOYYYYYO", ".....OCCOYYWWYYO", "......OO.OYYYYYO",
        ".........OOOYYO.", "...........OYYO.", "...........OOO..", "................",
        "................", "................", "................", "................",
    ])
    # (9,0) CRIME (justice scales)
    icon(9, 0, [
        ".......OO.......", "......OYYO......", "..OOOOOOOOOOOO..", "..OYYO.OO.OYYO..",
        ".OYYYO.OO.OYYYO.", ".O...O.OO.O...O.", "OOOOOO.OO.OOOOOO", "OYYYYO.OO.OYYYYO",
        ".OOOO..OO..OOOO.", ".......OO.......", "....OOOOOOOO....", "...OYYYYYYYYO...",
        "....OOOOOOOO....", "................", "................", "................",
    ])
    # (10,0) STANDING (royal crown)
    icon(10, 0, [
        "................", "................", "..OO...OO...OO..", ".OYYO.OyyO.OYYO.",
        ".OYYYOYYYYOYYYO.", ".OYYCYYYYYYCYYO.", ".OYYYYYYYYYYYYO.", ".OGGGGGGGGGGGGO.",
        ".OYYYYYYYYYYYYO.", "..OOOOOOOOOOOO..", "................", "................",
        "................", "................", "................", "................",
    ])
    # (11,0) FAMILY_TREE (golden oak)
    icon(11, 0, [
        ".....OOOOOO.....", "...OOEAAAAEOO...", "..OEAAAAAAAAEO..", ".OEAEEAAAEEAAEO.",
        ".OEEEEEEEEEEEEO.", "..OOeEEOOEEeOO..", "....OOODDDOOO...", "......ODDDO.....",
        "......ODDDO.....", ".....OODDDDO....", "....ODDDDDDDO...", "....OOOOOOOOO...",
        "................", "................", "................", "................",
    ])
    # (12,0) SOCIAL_JOURNAL (leather journal & gold clasp)
    icon(12, 0, [
        "................", "..OOOOOOOOOOO...", ".ODDDDDDDDDYYO..", ".ODLLYYYYLDLLO..",
        ".ODLLDDDDLDLLO..", ".ODDDDDDDDDYYO..", ".ODDDDDDDDDYYO..", ".ODLLDDDDLDLLO..",
        ".ODLLDDDDLDLLO..", ".ODDDDDDDDDLLO..", ".ODDDDDDDDDYYO..", "..OOOOOOOOOOO...",
        "................", "................", "................", "................",
    ])
    # (13,0) CAMPFIRE_NIGHT (flame & logs)
    icon(13, 0, [
        ".......OO.......", "......OYYO..OO..", ".....OYYYYO.OyO.", ".....OYHHYO..OO.",
        "....OYHHHHYO....", "....OHRRRRHO....", ".....ORRRRO.....", "...OOORRRROOO...",
        "..ODDLLLLDDLDO..", ".ODDDLLLLLLDDDO.", "..OOOOOOOOOOOO..", "................",
        "................", "................", "................", "................",
    ])
    # (14,0) TOWNSTEAD_LANTERN (brass hanging lantern)
    icon(14, 0, [
        "......OOOO......", ".....OggggO.....", "....OOOOOOOO....", "....OGGGGGGO....",
        "....OGYYYYGO....", "....OGYyyYGO....", "....OGYyyYGO....", "....OGYYYYGO....",
        "....OGGGGGGO....", "...OOOOOOOOOO...", "....OggggggO....", ".....OOOOOO.....",
        "................", "................", "................", "................",
    ])
    # (15,0) GROUP (multi-speaker duo)
    icon(15, 0, [
        "................", "..OOOO....OOOO..", ".OCCCCO..OYYYYO.", ".OCWWCO..OYWWYO.",
        ".OCCCCO..OYYYYO.", "..OOOO....OOOO..", "...OOOOOO.OOOO..", "..OCCCCCCOGGGGO.",
        "..OCCCCCCOGGGGO.", "..OCCCCCCOGGGGO.", "...OOOOOO.OOOO..", "................",
        "................", "................", "................", "................",
    ])

    # --- ROW 1: Core Topics, Jokes, Stories, Trade ------------------------------------------------
    # (0,1) JOKE
    icon(0, 1, [
        "................", "....OOOOOOOO....", "..OOYYYYYYYYOO..", ".OYYYYYYYYYYYYO.",
        ".OYYOOYYYYOOYYO.", ".OYYOOYYYYOOYYO.", ".OYYYYYYYYYYYYO.", ".OYYOYYYYYYOYYO.",
        ".OYYYOYYYYOYYYO.", ".OYYYYOOOOYYYYO.", "..OOYYYYYYYYOO..", "....OOOOOOOO....",
        "................", "................", "................", "................",
    ])
    # (1,1) LOCATION
    icon(1, 1, [
        "................", ".....OOOOOO.....", "....OYYYYYYO....", "...OYYYYYYYYO...",
        "...OYYOOOOYYO...", "...OYYOOOOYYO...", "...OYYYYYYYYO...", "....OYYYYYYO....",
        ".....OYYYYO.....", "......OYYO......", "......OYYO......", ".......OO.......",
        "................", "................", "................", "................",
    ])
    # (2,1) RUMORS
    icon(2, 1, [
        "................", "..........OOO...", "........OOYYYO..", "......OOYYYYYO..",
        "...OOOYYYYYYYO..", "..OYYYYYYYYYYO..", ".OYYYYYYYYYYYO..", ".OYYYYYYYYYYYO..",
        "..OYYOOYYYYYYO..", "...OO..OYYYYYO..", ".......OYYOYYO..", "......OYYO.OO...",
        "......OOO.......", "................", "................", "................",
    ])
    # (3,1) STORY (gold book)
    icon(3, 1, [
        "................", "................", "..OOOOO..OOOOO..", ".OYYYYYOOYYYYYO.",
        ".OYPPPYOOYPPPYO.", ".OYKKKYOOYKKKYO.", ".OYPPPYOOYPPPYO.", ".OYKKKYOOYKKKYO.",
        ".OYPPPYOOYPPPYO.", ".OGGGGGOOGGGGGO.", "..OOOOOOOOOOOO..", "................",
        "................", "................", "................", "................",
    ])
    # (4,1) MIND (thought cloud)
    icon(4, 1, [
        "................", ".....OOOOO......", "...OOYYYYYOO....", "..OYYYYYYYYYO...",
        ".OYYYYYYYYYYYO..", ".OYYYYYYYYYYYO..", "..OYYYYYYYYYO...", "...OOOOOOOOO....",
        "....OOO.........", "...OYYYO........", "....OOO...OO....", ".........OYYO...",
        "..........OO....", "................", "................", "................",
    ])
    # (5,1) HEART
    icon(5, 1, [
        "................", "................", "..OOOO....OOOO..", ".OHHHHO..ORRRRO.",
        "OHRRRRROORRRRRRO", "OHRRRRRRRRRRRRRO", "ORRRRRRRRRRRRRRO", ".ORRRRRRRRRRRrO.",
        "..ORRRRRRRRRrO..", "...ORRRRRRRrO...", "....ORRRRRrO....", ".....ORRRrO.....",
        "......ORrO......", ".......OO.......", "................", "................",
    ])
    # (6,1) GIFT
    icon(6, 1, [
        "................", "....OOO..OOO....", "...OYYYOYYYYO...", "..OOOOOOOOOOOO..",
        ".ORRRRRYYRRRRRO.", ".ORRRRRYYRRRRRO.", "..OOOOOOOOOOOO..", "..ORRRRYYRRRRO..",
        "..ORRRRYYRRRRO..", "..ORRRRYYRRRRO..", "..ORRRRYYRRRRO..", "..OOOOOOOOOOOO..",
        "................", "................", "................", "................",
    ])
    # (7,1) TRADE (emerald)
    icon(7, 1, [
        "................", "......OOOO......", ".....OAAAAO.....", "....OAEEEEAO....",
        "...OAEAAAAEAO...", "...OAEAAAAEAO...", "...OAEAAAAEAO...", "...OAEAAAAEAO...",
        "...OAEEeeEEAO...", "....OAEeeEAO....", ".....OEEEEO.....", "......OOOO......",
        "................", "................", "................", "................",
    ])
    # (8,1) JOKE_CREATIVE (jester cap)
    icon(8, 1, [
        "....OO....OO....", "...OYYO..OCCO...", "..OYRYOCCCBCCO..", "...OOOCCCOOOO...",
        "....OCCCCYYYO...", "...OCCCCYYYYYO..", "..OYYCCYYYYYYYO.", "..OYYOOYYYYYYYO.",
        "...OO..OYYYYYO..", "........OOOOO...", "................", "................",
        "................", "................", "................", "................",
    ])
    # (9,1) JOKE_ANIMAL (golden paw)
    icon(9, 1, [
        "................", "..OOO......OOO..", ".OYYYO....OYYYO.", ".OYYYO....OYYYO.",
        "..OOO.OOOO.OOO..", ".....OYYYYO.....", "..OOOYYYYYYOOO..", ".OYYYYYYYYYYYYO.",
        ".OYYYYYYYYYYYYO.", "..OYYYYYYYYYYO..", "...OOOYYYYOOO...", "......OOOO......",
        "................", "................", "................", "................",
    ])
    # (10,1) JOKE_MONSTER (creeper face)
    icon(10, 1, [
        "................", "..OOOOOOOOOOOO..", ".OEEEEEEEEEEEEO.", ".OEEOOOEEOOOEEO.",
        ".OEEOOOEEOOOEEO.", ".OEEOOOEEOOOEEO.", ".OEEEEOOOOEEEEO.", ".OEEEOOOOOOEEEO.",
        ".OEEEOOOOOOEEEO.", ".OEEEOOEEOOEEEO.", ".OEEEEEEEEEEEEO.", "..OOOOOOOOOOOO..",
        "................", "................", "................", "................",
    ])
    # (11,1) STORY_EXPLORE (map with X)
    icon(11, 1, [
        "................", "..OOOOOOOOOOOO..", ".OPPPPPPPPPPPPO.", ".OPPPcPPPPPPpPO.",
        ".OPPcPcPPPPpPPO.", ".OPPPcPPKPKKpPO.", ".OPPPPPPPKKPpPO.", ".OPPPgPPKPKKpPO.",
        ".OPPgPgPPPPpPPO.", ".OPPPPPPPPPpPPO.", "..OOOOOOOOOOOO..", "................",
        "................", "................", "................", "................",
    ])
    # (12,1) STORY_NETHER (obsidian & violet portal)
    icon(12, 1, [
        "..OOOOOOOOOOOO..", ".OZZZZZZZZZZZZO.", ".OZZOOOOOOOOZZO.", ".OZOUUVVVVVUOZO.",
        ".OZOVVUUUUUVOZO.", ".OZOVVUVVVUVOZO.", ".OZOVVUUUUUVOZO.", ".OZOUUVVVVVUOZO.",
        ".OZZOOOOOOOOZZO.", ".OZZZZZZZZZZZZO.", "..OOOOOOOOOOOO..", "................",
        "................", "................", "................", "................",
    ])
    # (13,1) STORY_DRAGON (ender eye & purple glow)
    icon(13, 1, [
        "....OOOOOOOO....", "..OOUUUUUUUUOO..", ".OUUVVVVVVVVUUO.", "OUVVVAEEEEAVVVUO",
        "OUVVAEEZZEEAVVUO", "OUVVAEEZZEEAVVUO", "OUVVVAEEEEAVVVUO", ".OUUVVVVVVVVUUO.",
        "..OOUUUUUUUUOO..", "....OOOOOOOO....", "................", "................",
        "................", "................", "................", "................",
    ])
    # (14,1) STORY_WITHER (wither skull)
    icon(14, 1, [
        "....OOOOOOOO....", "..OOZZZZZZZZOO..", ".OZZZZZZZZZZZZO.", ".OZZZSSSSSSZZZO.",
        ".OZZOOZZZZOOZZO.", ".OZZWWZZZZWWZZO.", ".OZZZZZOOZZZZZO.", "..OZZZZZZZZZZO..",
        "...OZZOZZOZZO...", "...OZZOZZOZZO...", "....OOOOOOOO....", "................",
        "................", "................", "................", "................",
    ])
    # (15,1) BABBLE (golden rattle)
    icon(15, 1, [
        ".....OOOOOO.....", "...OOYYYYYYOO...", "..OYYyYYYYYYYO..", "..OYYYYCCYYYYO..",
        "...OOYYYYYYOO...", ".....OOYYOO.....", "......OYYO......", "......OYYO......",
        "......OYYO......", ".....OYYYYO.....", ".....OYYYYO.....", "......OOOO......",
        "................", "................", "................", "................",
    ])

    # --- ROW 2: Villager Orders, Equipment & Professions -------------------------------------------
    # (0,2) FOLLOW
    icon(0, 2, [
        "................", "..OOO...........", ".OYYYO..........", ".OYYYO..........",
        ".OYYYO..........", "..OOO....OOO....", "..OO....OYYYO...", "..OO....OYYYO...",
        "........OYYYO...", "...OOO...OOO....", "..OYYYO..OO.....", "...OOO...OO.....",
        "................", "................", "................", "................",
    ])
    # (1,2) STAY (anchor)
    icon(1, 2, [
        "................", "......OOOO......", ".....OYYYYO.....", "......OYYO......",
        "...OOOOOOOOOO...", "......OYYO......", "......OYYO......", "..OO..OYYO..OO..",
        ".OYYO.OYYO.OYYO.", "..OYYOOYYOOYYO..", "...OYYYYYYYYO...", "....OOOOOOOO....",
        "................", "................", "................", "................",
    ])
    # (2,2) HOME (cottage)
    icon(2, 2, [
        "................", ".......OO.......", ".....OORROO.....", "...OORRRRRROO...",
        "..ORRRRRRRRRRO..", ".ORRRRRRRRRRRRO.", "..OOPPPPPPPPOO..", "...OPPPDDPPPO...",
        "...OPPPDDPPPO...", "...OPPPDDPPPO...", "...OPPPDDPPPO...", "...OOOOOOOOOO...",
        "................", "................", "................", "................",
    ])
    # (3,2) ARMOR (shield)
    icon(3, 2, [
        "................", "..OOOOOOOOOOOO..", ".OIIIIIIIIIIIIO.", ".OISSSYYYYSSSIO.",
        ".OISSSYYYYSSSIO.", ".OISSSSSSSSSSIO.", ".OISSSSSSSSSSIO.", "..OISSSSSSSSIO..",
        "...OISSSSSSIO...", "....OISSSSIO....", ".....OISSIO.....", "......OOOO......",
        "................", "................", "................", "................",
    ])
    # (4,2) HORSE (saddle)
    icon(4, 2, [
        "................", "................", "....OOOO........", "...OLLLLOOOOO...",
        "..OLLDDDDLLLLLO.", "..OLDDDDDDDDDLO.", "..OLLDDDDDDDDLO.", "...OLLLLLLLLLLO.",
        "....OOYYOOYYOO..", ".....OYYO.OYYO..", ".....OOOO.OOOO..", "................",
        "................", "................", "................", "................",
    ])
    # (5,2) INVENTORY (chest)
    icon(5, 2, [
        "................", "..OOOOOOOOOOOO..", ".OLLLLLLLLLLLLO.", ".OLLLLGGGGLLLLO.",
        ".OLLLLGyyGLLLLO.", ".OOOOOOOOOOOOOO.", ".ODDDDGyyGDDDDO.", ".ODDDDGGGGDDDDO.",
        ".ODDDDDDDDDDDDO.", ".ODDDDDDDDDDDDO.", ".ODDDDDDDDDDDDO.", "..OOOOOOOOOOOO..",
        "................", "................", "................", "................",
    ])
    # (6,2) PICK_UP (caring hands & bundle)
    icon(6, 2, [
        ".....OOOOOO.....", "....OPPPPPPO....", "...OPCCPPCCPO...", "...OPPPPPPPPO...",
        "....OOOOOOOO....", "..OOLOOOOOOLOO..", ".OLLLLOOOOLLLLO.", ".OLLLLLLLLLLLLO.",
        "..ODDLLLLLLDDO..", "...OOOOOOOOOO...", "................", "................",
        "................", "................", "................", "................",
    ])
    # (7,2) MOVE_BOOTS
    icon(7, 2, [
        "................", "...OOOO.........", "..OLLLLOO.......", "..OLLDDLLO......",
        "..OLLLLLLOO.....", "..OLLDDLLLLO....", "..OLLLLLLLLLO...", "..ODDDDDDDDDO...",
        "..OOOOOOOOOOO...", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (8,2) EXECUTE_AXE
    icon(8, 2, [
        ".......OOOOOO...", "......OIIIIIIO..", ".....OISSSSSSO..", "....OISRRSSLO...",
        ".....OOOSSLO....", ".......OLLO.....", "......OLLO......", ".....OLLO.......",
        "....OLLO........", "...OLLO.........", "..ODDO..........", "...OO...........",
        "................", "................", "................", "................",
    ])
    # (9,2) PARDON_DOVE (white dove/emblem)
    icon(9, 2, [
        "................", "........OOO.....", ".......OWWWO....", "....OOOWWWYO....",
        "..OOWWWWWWWOO...", ".OWWWWWWWWWWOO..", "..OWWWWWWWWWWWO.", "...OOWWWWWWWOO..",
        ".....OWWWWWWO...", "....OEEOOOOEEO..", "...OEEO....OEEO.", "....OO......OO..",
        "................", "................", "................", "................",
    ])
    # (10,2) PROFESSIONS_BADGE (crossed tools badge)
    icon(10, 2, [
        "...OOOOOOOOOO...", "..OGGGGGGGGGGO..", ".OGYYISSSSIYYGO.", ".OGYISSSSSSIYGO.",
        ".OGYSSYYYYSSYGO.", ".OGYSSYYYYSSYGO.", ".OGYISSSSSSIYGO.", "..OGYYDDDDYYGO..",
        "...OGGDDDDGGO...", "....OGGGGGGO....", ".....OOOOOO.....", "................",
        "................", "................", "................", "................",
    ])
    # (11,2) PROF_NONE (villager tunic)
    icon(11, 2, [
        "....OOO..OOO....", "...OLLOOOOLLO...", "..OLLLLLLLLLLO..", ".OLLDLLLLLLDLLO.",
        ".OOODLLLLLLDOOO.", "...ODLLLLLLDO...", "...ODDDDDDDDO...", "...ODDDDDDDDO...",
        "...ODDDDDDDDO...", "...OOOOOOOOOO...", "................", "................",
        "................", "................", "................", "................",
    ])
    # (12,2) PROF_GUARD (steel broadsword)
    icon(12, 2, [
        "...........OOO..", "..........OIIIO.", ".........OIISIO.", "........OIISIO..",
        ".......OIISIO...", "......OIISIO....", "..OO.OIISIO.....", "..OYOIISIO......",
        "...OYYSSO.......", "..OGYYO.........", ".OGGYO..........", ".OOOO...........",
        "................", "................", "................", "................",
    ])
    # (13,2) PROF_ARCHER (bow & arrow)
    icon(13, 2, [
        ".....OOOO.......", "....OLLLLO..OO..", "...OLLO.OO.OIYO.", "..OLLO....OIIO..",
        "..OLO...OOIIO...", "..OLO..OIIOO....", "..OLO..OLLO.....", "..OLLO.OLLO.....",
        "...OLLOOLLO.....", "....OLLLLO......", ".....OOOO.......", "................",
        "................", "................", "................", "................",
    ])
    # (14,2) SETHOME_PIN (roof + gold pin)
    icon(14, 2, [
        "......OOOO......", ".....OYYYYO.....", ".....OYYOYO.....", "......OYYO......",
        "...OORRRRRROO...", "..ORRRRRRRRRRO..", "...OPPPDDPPPO...", "...OPPPDDPPPO...",
        "...OPPPDDPPPO...", "...OOOOOOOOOO...", "................", "................",
        "................", "................", "................", "................",
    ])
    # (15,2) SETWORKPLACE_SIGN (hanging workshop sign)
    icon(15, 2, [
        ".OOOOOOOOOOOOOO.", ".OSSSSSSSSSSSSO.", "...OO......OO...", "..OLLLLLLLLLLO..",
        "..OLPPPPPPPPLO..", "..OLPKKKKKPPLO..", "..OLPPPPPPPPLO..", "..OLPKKKPPPPLO..",
        "..OLPPPPPPPPLO..", "..OOOOOOOOOOOO..", "................", "................",
        "................", "................", "................", "................",
    ])

    # --- ROW 3: Utilities, Work Chores, & Contracts ------------------------------------------------
    # (0,3) UTIL_HEART
    icon(0, 3, [
        "................", "................", "..OOOO....OOOO..", ".OWWWWO..OWWWWO.",
        "OWWOOOWOOWOOOWWO", "OWO...OWWO...OWO", "OWO....OO....OWO", ".OWO........OWO.",
        "..OWO......OWO..", "...OWO....OWO...", "....OWO..OWO....", ".....OWOOWO.....",
        "......OWWO......", ".......OO.......", "................", "................",
    ])
    # (1,3) UTIL_PEOPLE
    icon(1, 3, [
        "................", ".....OOOO.......", "....OWWWWO......", "....OWWWWO......",
        ".....OOOO..OOO..", "...OOOOOO.OWWWO.", "..OWWWWWWOOWWWO.", "..OWWWWWWO.OOO..",
        "..OWWWWWWOWWWWWO", "..OWWWWWWOWWWWWO", "...OOOOOO.OOOOO.", "................",
        "................", "................", "................", "................",
    ])
    # (2,3) UTIL_HISTORY
    icon(2, 3, [
        "................", "..OOOOOOOOOOOO..", ".OWWWWWWWWWWWWO.", ".OWOOOOOOOOOOWO.",
        ".OWWWWWWWWWWWWO.", ".OWOOOOOOWWWOWO.", ".OWWWWWWWWWWWWO.", ".OWOOOOOOOOWWWO.",
        ".OWWWWWWWWWWWWO.", ".OWOOOOOOWWWOWO.", ".OWWWWWWWWWWWWO.", "..OOOOOOOOOOOO..",
        "................", "................", "................", "................",
    ])
    # (3,3) UTIL_SETTINGS
    icon(3, 3, [
        "................", "......OOOO......", "..OO.OWWWWO.OO..", ".OWWOWWWWWOWWWO.",
        "..OWWWWWWWWWWO..", "..OWWOOOOOOWWO..", ".OWWO......OWWO.", ".OWWO......OWWO.",
        "..OWWOOOOOOWWO..", "..OWWWWWWWWWWO..", ".OWWOWWWWWOWWWO.", "..OO.OWWWWO.OO..",
        "......OOOO......", "................", "................", "................",
    ])
    # (4,3) BACK
    icon(4, 3, [
        "................", ".....OO.........", "....OYYO........", "...OYYYO........",
        "..OYYYYOOOOO....", ".OYYYYYYYYYYOO..", "..OYYYYYYYYYYYO.", "...OYYYO...OYYO.",
        "....OYYO...OYYO.", ".....OO...OYYYO.", "........OOYYYO..", "........OOOOO...",
        "................", "................", "................", "................",
    ])
    # (5,3) LOCKED
    icon(5, 3, [
        "................", ".....OOOOOO.....", "....OMMMMMMO....", "...OMMOOOOMMO...",
        "...OMO....OMO...", "..OOOOOOOOOOOO..", "..OMMMMMMMMMMO..", "..OMMMMOOMMMMO..",
        "..OMMMMOOMMMMO..", "..OMMMMMMMMMMO..", "..OMMMMMMMMMMO..", "...OOOOOOOOOO...",
        "................", "................", "................", "................",
    ])
    # (6,3) NEW_STAR
    icon(6, 3, [
        ".......OO.......", "......OBBO......", "......OCCO......", ".....OCWWCO.....",
        "..OOOOYWWYOOOO..", ".OBCCCCWWCCCCBO.", "..OOOOYWWYOOOO..", ".....OCWWCO.....",
        "......OCCO......", "......OBBO......", ".......OO.......", "................",
        "................", "................", "................", "................",
    ])
    # (7,3) GOHOME_DOOR
    icon(7, 3, [
        "....OOOOOOOO....", "...OLLLLLLLLO...", "..OLLDDDDDDLLO..", "..OLLDDDDDDLLO..",
        "..OLLDDYYDDLLO..", "..OLLDDDDDDLLO..", "..OLLDDDDDDLLO..", "..OLLDDDDDDLLO..",
        "..OLLDDDDDDLLO..", "..OOOOOOOOOOOO..", "................", "................",
        "................", "................", "................", "................",
    ])
    # (8,3) WORK_FISHING (rod & fish)
    icon(8, 3, [
        ".........OOOO...", "........OLLLLOO.", ".......OLLO..OO.", "......OLLO...MO.",
        ".....OLLO....MO.", "....OLLO....OCO.", "...OLLO....OCCO.", "..OLLO....OCBCCO",
        "..OLO.....OCCCCO", "...O.......OCCO.", "............OO..", "................",
        "................", "................", "................", "................",
    ])
    # (9,3) WORK_HARVESTING (wheat sheaf)
    icon(9, 3, [
        ".....OO..OO.....", "....OYYOOYYO....", "....OYYOOYYO....", "...OYYYOYYYYO...",
        "...OYYYOYYYYO...", "....OYYOOYYO....", "....ORRYYRRO....", "....OYYOOYYO....",
        "...OYYYOYYYYO...", "...OYYO..OYYO...", "....OO....OO....", "................",
        "................", "................", "................", "................",
    ])
    # (10,3) WORK_HUNTING (target & arrow)
    icon(10, 3, [
        "....OOOOOOOO....", "..OORRRRRRRROO..", ".ORRWWWWWWWWRRO.", ".ORWRRRRRRRRWRO.",
        ".ORWRWYYYYWRWRO.", ".ORWRWYYYYWRWRO.", ".ORWRRRRRRRRWRO.", ".ORRWWWWWWWWRRO.",
        "..OORRRRRRRROO..", "....OOOOOOOO....", "................", "................",
        "................", "................", "................", "................",
    ])
    # (11,3) WORK_CHOPPING (woodcutter axe & log)
    icon(11, 3, [
        ".....OOOOOO.....", "....OIIIIIIO....", "...OISSSSSYLO...", "...OISSSSOLLO...",
        "....OOOO.OLLO...", "........OLLO....", "..OOOOOOLLO.....", ".ODLLLLLLO......",
        ".ODDDDDDDO......", "..OOOOOOO.......", "................", "................",
        "................", "................", "................", "................",
    ])
    # (12,3) STOP_WORKING (resting palm)
    icon(12, 3, [
        ".....OO..OO.....", "....OWO.OWO.OO..", "..OOWWOOWWOOWO..", ".OWOWWWWWWWWWO..",
        ".OWWWWWWWWWWO...", "..OWWWWWWWWWO...", "..OWWWWWWWWWO...", "...OWWWWWWWO....",
        "...OYYYYYYYO....", "....OOOOOOO.....", "................", "................",
        "................", "................", "................", "................",
    ])
    # (13,3) HIRE (gold coin pouch)
    icon(13, 3, [
        ".....OOOOOO.....", "....OLLLLLLO....", ".....OYYYYO.....", "...OOOGGGGOOO...",
        "..OLLLLLLLLLLO..", ".OLLGGGGGGGGLLO.", ".OLLGYyYYyYGLLO.", ".ODLLGYYYYGLLDO.",
        ".ODDDDDDDDDDDDO.", "..OOOOOOOOOOOO..", "................", "................",
        "................", "................", "................", "................",
    ])
    # (14,3) HIRE_LONG (stacked coins)
    icon(14, 3, [
        "...OOOOOOOOO....", "..OYYYYYYYYYO...", "..OGGGGGGGGGO...", "..OYYYYYYYYYO...",
        "..OGGGGGGGGGO...", "..OYYYYYYYYYO...", "..OGGGGGGGGGO...", "..OYYYYYYYYYO...",
        "..OGGGGGGGGGO...", "...OOOOOOOOO....", "................", "................",
        "................", "................", "................", "................",
    ])
    # (15,3) APOLOGIZE (olive branch)
    icon(15, 3, [
        ".........OOO....", ".......OOAAAO...", "......OAAEEEO...", "....OOAAEEO.....",
        "...OAAEEO.......", "..OAAEEO..OOO...", "..OEEOO.OOAAAO..", "...OO..OAAEEEO..",
        "......OEEEEOO...", ".....OeeOOO.....", "....OO..........", "................",
        "................", "................", "................", "................",
    ])

    # --- ROW 4: Social Gestures & Family ---------------------------------------------------------
    # (0,4) RPS_HAND
    icon(0, 4, [
        "................", "......OOOOOO....", ".....OWWWWWWOO..", ".....OWPPPPWIO..",
        "..OOOOWKKPPWIO..", ".OSSSOWPPPPWIO..", "OISSSsOOOOOOOO..", "OSSSsssO...OO...",
        ".OssssO..OIO....", "..OOOO..OIO..O..", ".......OSO.OIO..", "......OYYOSO....",
        ".....OY.OYYO....", ".....OOOYO.YO...", "........OOOO....", "................",
    ])
    # (1,4) HUG
    icon(1, 4, [
        "................", "...OOO...OOO....", "..OPPPO.OPPPO...", "..OpPPO.OpPPO...",
        "...OOO...OOO....", "..OCCCO.ORRRO...", ".OBBCCCOHRRRRO..", ".OCCCCCCHRRRRO..",
        ".OCCCOPPPPRRRO..", "..OCCOOOORRRO...", "...OCCCCRRRO....", "...OccccrrrO....",
        "....OOO.OOO.....", "................", "................", "................",
    ])
    # (2,4) KISS
    icon(2, 4, [
        "................", "............y...", "...........YyY..", "....OOO.OOO.y...",
        "...OHHHOHHHO....", "..OHRRRRRRRRO...", ".ORRrOOOOOrRRO..", "..OrRPPPPPRrO...",
        "...ORRRRRRRO....", "....OrRRRrO.....", ".....OrrrO......", "......OOO.......",
        "................", "................", "................", "................",
    ])
    # (3,4) FLIRT (red rose)
    icon(3, 4, [
        ".......OO.......", ".....OORRROO....", "....ORHHRHRRO...", "....ORRRRRRRO...",
        ".....ORRRrRO....", "......OOROO.....", "......OEEO......", "....OOEEEEOO....",
        "...OAAEEOEEAO...", "......OEEO......", "......OeeO......", ".......OO.......",
        "................", "................", "................", "................",
    ])
    # (4,4) RPS_ROCK (stone fist)
    icon(4, 4, [
        "................", "....OOOOOOOO....", "...OIIIIIIIIO...", "..OISSSSSSSSIO..",
        "..OISSSssSSSIO..", "..OISssssssSIO..", "...OISsssssIO...", "....OssssssO....",
        ".....OOOOOO.....", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (5,4) RPS_PAPER (parchment sheet)
    icon(5, 4, [
        "....OOOOOOOO....", "...OPPPPPPPPO...", "...OPKKKKKKPO...", "...OPPPPPPPPO...",
        "...OPKKKKKKPO...", "...OPPPPPPPPO...", "...OPKKKKKKPO...", "...OPPPPPPPPO...",
        "...OPpppppPPO...", "....OOOOOOOO....", "................", "................",
        "................", "................", "................", "................",
    ])
    # (6,4) RPS_SCISSORS (shears)
    icon(6, 4, [
        "................", "..OOO......OOO..", ".OYYYO....OYYYO.", ".OYOYYO..OYYOYO.",
        "..OOOYYOOYYOOO..", ".....OISSI0.....".replace("0", "O"), "....OISSSSO.....", "...OIIO..OIIO...",
        "..OIIO....OIIO..", "..OOO......OOO..", "................", "................",
        "................", "................", "................", "................",
    ])
    # (7,4) GREET_WAVE
    icon(7, 4, [
        "......OO.OO.....", ".....OYO.OYO....", "...OOOYO.OYO.OO.", "..OYOYYYYYYOOYO.",
        "..OYYYYYYYYYYYO.", "...OYYYYYYYYYO..", "...OYYYYYYYYO...", "....OYYYYYYO....",
        ".....OOOOOO.....", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (8,4) SHAKE_HAND
    icon(8, 4, [
        "................", "................", ".OOOOO....OOOOO.", "OCCCCCO..OYYYYYO",
        "OCCCCCYYYYYYYYYO", "OCCCCCYYYYYYYYYO", ".OOOOOYYYYOOOOO.", ".....OYYYYO.....",
        "......OOOO......", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (9,4) PROCREATE (cradle)
    icon(9, 4, [
        "................", "....OOOOOOOO....", "...OPPPPPPPPO...", "..OLLLLLLLLLLO..",
        "..OLPPPPPPPPLO..", "..OLPCCCCCCPLO..", "..OLLDDDDDDLLO..", "...OOOOOOOOOO...",
        "....OYYOOYYO....", ".....OOOOOO.....", "................", "................",
        "................", "................", "................", "................",
    ])
    # (10,4) WEDDING_RINGS
    icon(10, 4, [
        "................", "...OOOO.........", "..OYYYYO..OOOO..", ".OYYOOYYOOYYYYO.",
        ".OYO..OYYYOYYOYO", ".OYYOOYYYYO..OYO", "..OYYYYOOYYOOYYO", "...OOOO..OYYYYO.",
        "..........OOOO..", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (11,4) ADOPT (sapling sprout)
    icon(11, 4, [
        "......OOOO......", "....OOAAAAOO....", "...OAAEEEEAAO...", "....OOEEEEOO....",
        "......ODDO......", "......ODDO......", "....OOODDOOO....", "...OLLLLLLLLO...",
        "....ODDDDDDO....", ".....OOOOOO.....", "................", "................",
        "................", "................", "................", "................",
    ])
    # (12,4) DIVORCE_PAPERS (scroll with cracked red seal)
    icon(12, 4, [
        "...OOOOOOOOOO...", "..OPPPPPPPPPPO..", "..OPKKKKKKKKPO..", "..OPPPPPPPPPPO..",
        "..OPKKKKPPPPPO..", "..OPPPPPPPPPPO..", "..OPPPORROPPPO..", "..OPPPRROROPPO..",
        "..OPPPORROPPPO..", "...OOOOOOOOOO...", "................", "................",
        "................", "................", "................", "................",
    ])
    # (13,4) DIVORCE_INITIATE (broken heart)
    icon(13, 4, [
        "................", "..OOOO....OOOO..", ".OHHHHO..ORRRRO.", "OHRRRRO..ORRRRRO",
        "ORRRRRO.ORRRRRRO", ".ORRRRO.ORRRRRO.", "..ORRO..ORRRRO..", "...ORO..ORRRO...",
        "....OO..ORRO....", ".........OO.....", "................", "................",
        "................", "................", "................", "................",
    ])
    # (14,4) US_TWIN_HEARTS
    icon(14, 4, [
        "..OOO..OOO......", ".OHHHOOHHHO.....", ".OHRRRRRRRO.OOO.", "..ORRRRRROORRRRO",
        "...ORRRROORRRRRO", "....ORRROORRRrO.", ".....OO..ORRrO..", "..........OrO...",
        "...........O....", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (15,4) FAMILY_HEARTH (warm stone hearth)
    icon(15, 4, [
        "..OOOOOOOOOOOO..", ".OMMMMMMMMMMMMO.", ".OMSSSSSSSSSSMO.", ".OMSOOYYYYOOSMO.",
        ".OMSOYYYYYYOSMO.", ".OMSOOHHHHOOSMO.", ".OMSOORRRROOSMO.", ".OMSOOOOOOOOSMO.",
        "..OOOOOOOOOOOO..", "................", "................", "................",
        "................", "................", "................", "................",
    ])

    # --- ROW 5: Chitchat, Profession, Village & Realm ---------------------------------------------
    # (0,5) CHITCHAT_MUG
    icon(0, 5, [
        "......OO.OO.....", ".....OWO.OWO....", "...OOOOOOOOOO...", "..OLLLLLLLLLLOO.",
        "..OLLDDDDDDLLO.O", "..OLLLLLLLLLLOOO", "..OLLLLLLLLLLO.O", "..ODDDDDDDDDDOO.",
        "..ODDDDDDDDDDO..", "...OOOOOOOOOO...", "................", "................",
        "................", "................", "................", "................",
    ])
    # (1,5) DAY_SUN
    icon(1, 5, [
        ".......OO.......", "..OO..OYYO..OO..", "...OYOYYYYOYO...", "....OYYYYYYO....",
        ".OOOYYyYYyYYOOO.", ".OYYyYYYYYYyYYO.", "....OYYYYYYO....", "...OYOYYYYOYO...",
        "..OO..OYYO..OO..", ".......OO.......", "................", "................",
        "................", "................", "................", "................",
    ])
    # (2,5) FOOD_BREAD
    icon(2, 5, [
        "................", "....OOOOOOOO....", "..OOYYYYYYYYOO..", ".OYYLLYYYYLLYYO.",
        ".OYLLLLLLLLLLYO.", ".ODDDDDDDDDDDDO.", "..OOOOOOOOOOOO..", "................",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (3,5) WEATHER_CLOUD
    icon(3, 5, [
        "..OOOO..........", ".OYYYYO.........", ".OYYOOOOOO......", "..OOOWWWWWOO....",
        "...OWWWWWWWWWO..", "..OWWWWWWWWWWWO.", "...OOOOOOOOOOO..", "....OC..OC..OC..",
        "...OC..OC..OC...", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (4,5) SEASON_LEAF (autumn maple)
    icon(4, 5, [
        ".......OO.......", "......OYYO......", "...OOOYYYYOOO...", "..OYYYYHHYYYYO..",
        "...OYYHHHHYYO...", "..OYYHHHHHHYYO..", "...OORRRRRROO...", "......ODDO......",
        "......ODDO......", ".......OO.......", "................", "................",
        "................", "................", "................", "................",
    ])
    # (5,5) ROUTINE_WATCH (pocket watch)
    icon(5, 5, [
        "......OOOO......", ".....OggggO.....", "...OOOGGGGOOO...", "..OYYPPPPPPYYO..",
        ".OYPPPKPPPPPPYO.", ".OYPPPKKKPPPPYO.", ".OYPPPPPPPPPPYO.", "..OYYPPPPPPYYO..",
        "...OOOGGGGOOO...", ".....OOOOOO.....", "................", "................",
        "................", "................", "................", "................",
    ])
    # (6,5) PROFESSION_ANVIL
    icon(6, 5, [
        "................", ".OOOOOOOOOOOOOO.", "OIIIIIIIIIIIIIIO", ".OOSSSSSSSSSSOO.",
        "....OSSSSSSO....", "....OSSSSSSO....", "...OSSSSSSSSO...", "..OIIIIIIIIIIO..",
        "..OOOOOOOOOOOO..", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (7,5) WORK_OFFER (scroll & coin)
    icon(7, 5, [
        "..OOOOOOOOO.....", ".OPPPPPPPPPO....", ".OPKKKKKPPPO....", ".OPPPPPPPPPO....",
        ".OPPKKKPPPOOOOO.", ".OPPPPPPPPOYYYYO", "..OOOOOOOOGyYYYO", ".........OYYYYYO",
        "..........OOOOO.", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (8,5) VILLAGE_ROOFS (twin roofs)
    icon(8, 5, [
        "....OO....OO....", "..OORRO..OOGGO..", ".ORRRRROOGGGGGO.", "..OPPPPOOPPPPO..",
        "..OPDDPOOPDDPO..", "..OPPPPOOPPPPO..", "..OOOOOOOOOOOO..", "................",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (9,5) PEOPLE_TRIO
    icon(9, 5, [
        "......OOOO......", "..OOO.OYYO.OOO..", ".OCCCOOOOOORRRO.", ".OCCCOYYYYORRRO.",
        "..OOOOOOOOOOOO..", ".OCCCCOYYORRROO.", ".OCCCCOYYORRROO.", "..OOOOOOOOOOOO..",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (10,5) LAUREL_STANDING
    icon(10, 5, [
        "....OO....OO....", "..OOYYO..OYYOO..", ".OYYO......OYYO.", ".OYYO..OO..OYYO.",
        ".OYYO.OyyO.OYYO.", "..OYYO.OO.OYYO..", "...OYYOOOOYYO...", "....OOOOOOOO....",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (11,5) NEIGHBOUR_GATE
    icon(11, 5, [
        "..OO........OO..", ".OLLO......OLLO.", ".OLLOOOOOOOOLLO.", ".OLLOOLLLLOOLLO.",
        ".OLLOOLLLLOOLLO.", ".OLLOOOOOOOOLLO.", ".OLLO......OLLO.", ".OLLO......OLLO.",
        "..OO........OO..", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (12,5) COURT_GAVEL
    icon(12, 5, [
        "....OOOOOO......", "...OLLLLLLO.....", "..OLLDDDDLLO....", "...OOOOYYOO.....",
        "......OYYO......", ".......OLLO.....", "........OLLO....", ".........OLLO...",
        "..OOOOOOOOOOOO..", ".OGGGGGGGGGGGGO.", "..OOOOOOOOOOOO..", "................",
        "................", "................", "................", "................",
    ])
    # (13,5) NOBLE_HOUSE (heraldic shield)
    icon(13, 5, [
        "..OOOOOOOOOOOO..", ".OYYYYYOOCCCCCO.", ".OYYYYYOOCCCCCO.", ".OCCCCCYYOOOOYO.",
        ".OCCCCCYYYYYYYO.", "..OCCCCYYYYYYO..", "...OCCOYYYYYO...", "....OO..OOOO....",
        ".....OOOOOO.....", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (14,5) REALM_CASTLE
    icon(14, 5, [
        ".OO..OO..OO..OO.", ".OMMMMMMMOMMMMMO", ".OMSSSSSSSSSSSMO", ".OMSSOOSSOOSSSMO",
        ".OMSSSSSSSSSSSMO", ".OMSSSSDDSSSSSMO", ".OMSSSSDDSSSSSMO", "..OOOOOOOOOOOOO.",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (15,5) GUILD_SEAL
    icon(15, 5, [
        "....OOOOOOOO....", "..OOYYYYYYYYOO..", ".OYYAEEEEEEAYYO.", ".OYAEEEEEEEEAYO.",
        ".OYAEEYYYYEEAYO.", ".OYAEEEEEEEEAYO.", "..OYYEEEEEEYYO..", "....OOOOOOOO....",
        "...OYYO..OYYO...", "..OYYO....OYYO..", "...OO......OO...", "................",
        "................", "................", "................", "................",
    ])

    # --- ROW 6: Personal, Events & Townstead -----------------------------------------------------
    # (0,6) REALM_COURT (royal scepter)
    icon(0, 6, [
        "........OOOO....", ".......OYCCYO...", "......OYCWWCYO..", ".......OYCCYO...",
        "........OOOO....", ".......OYYO.....", "......OYYO......", ".....OYYO.......",
        "....OYYO........", "...OYYO.........", "..OYYO..........", "...OO...........",
        "................", "................", "................", "................",
    ])
    # (1,6) EVENTS_BELL
    icon(1, 6, [
        "......OOOO......", ".....OYYYYO.....", "....OYYYYYYO....", "....OYYYYYYO....",
        "...OYYYYYYYYO...", "...OYYYYYYYYO...", "..OYYYYYYYYYYO..", "..OGGGGGGGGGGO..",
        "...OOOOOOOOOO...", "......OYYO......", ".......OO.......", "................",
        "................", "................", "................", "................",
    ])
    # (2,6) NOTICED_SPYGLASS
    icon(2, 6, [
        ".........OOOO...", "........OBBBBO..", ".......OBCCYYO..", "......OCYYGGO...",
        ".....OYYGGO.....", "....OYGGO.......", "...OGGGO........", "..OGGGO.........",
        "..OOOO..........", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (3,6) SHARED_HISTORY (framed tapestry)
    icon(3, 6, [
        "..OOOOOOOOOOOO..", ".OYYYYYYYYYYYYO.", ".OYCCPPPPPPCCYO.", ".OYCPPYYYYPPCYO.",
        ".OYCPPYYYYPPCYO.", ".OYCCPPPPPPCCYO.", ".OGGGGGGGGGGGGO.", "..OOOOOOOOOOOO..",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (4,6) LIFE_QUILL
    icon(4, 6, [
        ".........OOOOO..", "........OWWWWWO.", ".......OWWWPWWO.", "......OWWWPWWO..",
        ".....OWWWPWWO...", "....OYYWPWWO....", "...OYYOOOO......", "..OYYO..........",
        "..OZZOOOOOOOO...", "..OZZZZZZZZZZO..", "...OOOOOOOOOO...", "................",
        "................", "................", "................", "................",
    ])
    # (5,6) DREAMS_MOON
    icon(5, 6, [
        ".....OOOOO......", "...OOYYYYYO.....", "..OYYYYYYO..OO..", ".OYYYYYYO..OyyO.",
        ".OYYYYYYO...OO..", ".OYYYYYYYO......", "..OYYYYYYYYOO...", "...OOYYYYYYYYO..",
        ".....OOOOOOOO...", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (6,6) FEARS_SHADOW (cracked shield)
    icon(6, 6, [
        "..OOOOOOOOOOOO..", ".OZZZZZZZZZZZZO.", ".OZZZMMZZMMZZZO.", ".OZZMZZOOZZMZZO.",
        ".OZZZZOZZOZZZZO.", "..OZZZOMMOZZZO..", "...OZZOZZOZZO...", "....OZZZZZZO....",
        ".....OOOOOO.....", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (7,6) HOPES_SPROUT
    icon(7, 6, [
        ".......OO.......", "......OAAO......", "...OOOAAAAOOO...", "..OAAEEOOEEAAO..",
        "...OOOEEEEOOO...", "......OEEO......", "......OEEO......", "....OOODDOOO....",
        "...OLLLLLLLLO...", "....OOOOOOOO....", "................", "................",
        "................", "................", "................", "................",
    ])
    # (8,6) FEELINGS_FLAME (rose-gold heart flame)
    icon(8, 6, [
        ".......OO.......", "......OyyO......", ".....OYYYYO.....", "....OYHHHYYO....",
        "...OYHHHHHYYO...", "...OHRRRRRRHO...", "....ORRRRRRO....", ".....ORRRRO.....",
        "......OOOO......", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (9,6) REGRETS_HOURGLASS
    icon(9, 6, [
        "..OOOOOOOOOOOO..", ".OYYYYYYYYYYYYO.", "..OOGPPPPPPGOO..", "...OOGPPYYGOO...",
        "....OOGYYGOO....", "....OOGYYGOO....", "...OOGPPPPGOO...", "..OOGPPYYPPGOO..",
        ".OYYYYYYYYYYYYO.", "..OOOOOOOOOOOO..", "................", "................",
        "................", "................", "................", "................",
    ])
    # (10,6) SECRET_KEY
    icon(10, 6, [
        "....OOOO........", "...OYYYYO.......", "..OYYOOYYO......", "..OYYOOYYO......",
        "...OYYYYYYYYYYO.", "....OOOO..OYYYO.", "..........OYYYO.", "..........O.O.O.",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (11,6) INTERESTS_LYRE
    icon(11, 6, [
        "..OOO......OOO..", ".OYYYO....OYYYO.", ".OYYOOWWWWOYYYO.", "..OYYOWWWWYYYO..",
        "..OYYOWWWWYYYO..", "...OYYOWWOYYO...", "....OYYYYYYO....", ".....OOOOOO.....",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (12,6) VALUES_COMPASS
    icon(12, 6, [
        "....OOOOOOOO....", "..OOYYYYYYYYOO..", ".OYYPPPPPPPYYO..", ".OYPPPHHPPPPPYO.",
        ".OYPPPHCCPPPPYO.", ".OYPPPPCCPPPPYO.", "..OYYPPPPPPYYO..", "....OOOOOOOO....",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (13,6) PLAYER_HELM
    icon(13, 6, [
        ".....OOOOOO.....", "....OHHHHHHO....", "...OOIIIIIIOO...", "..OIIIIIIIIIIO..",
        "..OISSSOOSSSIO..", "..OISSOZZOSSIO..", "..OISSOZZOSSIO..", "...OOOOOOOOOO...",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (14,6) ORIGIN_ROOTS (trail & stone)
    icon(14, 6, [
        ".....OOOOOO.....", "....OMMMMMMO....", "...OMMMMMMMMO...", "...OMMSSSSMMO...",
        "....OOOOOOOO....", "....OOPPPPOO....", "...OPPPPPPPPO...", "..OPPPPPPPPPPO..",
        "...OOOOOOOOOO...", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (15,6) CHILDREN_STAR
    icon(15, 6, [
        ".......OO.......", "......OBBO......", ".....OBCCBO.....", ".OOOOBCCCCBOOOO.",
        "OBBBBBCCCCBBBBBO", ".OOOOCCCCCCOOOO.", "....OBCCCCBO....", "...OBBO..OBBO...",
        "....OO....OO....", "................", "................", "................",
        "................", "................", "................", "................",
    ])

    # --- ROW 7: Relationships, Townstead & Scene Verbs -------------------------------------------
    # (0,7) FIRST_MET (warm candle)
    icon(0, 7, [
        ".......OO.......", "......OyyO......", ".....OYYYYO.....", "......OYYO......",
        ".....OOOOOO.....", ".....OWWWWO.....", ".....OWWWWO.....", ".....OWWWWO.....",
        "...OOOWWWWOOO...", "..OGGGGGGGGGGO..", "...OOOOOOOOOO...", "................",
        "................", "................", "................", "................",
    ])
    # (1,7) FUTURE_HORIZON (sun over green hill)
    icon(1, 7, [
        ".....OOOOOO.....", "...OOYYYYYYOO...", "..OYYyYYYYyYYO..", ".OOEEEEEEEEEEOO.",
        "OAAEAAAAEEAAAAEO", "OEEEEEEEEEEEEEEO", ".OOOOOOOOOOOOOO.", "................",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (2,7) WORRIES_CLOUD (storm cloud & bolt)
    icon(2, 7, [
        "....OOOOOOOO....", "..OOMMMMMMMMOO..", ".OMMMMMMMMMMMMO.", ".OMSSSSSSSSSSMO.",
        "..OOOOOOOOOOOO..", "......OYYO......", ".....OYYO.......", "......OYYO......",
        ".....OYYO.......", "......OO........", "................", "................",
        "................", "................", "................", "................",
    ])
    # (3,7) MEMORIES_ALBUM
    icon(3, 7, [
        "..OOOOOOOOOOOO..", ".ORRRRRYYRRRRRO.", ".ORRRRRYYRRRRRO.", ".ORRRRRYYRRRRRO.",
        ".ORRRRRYYRRRRRO.", ".ORRRRRYYRRRRRO.", ".ORRRRRYYRRRRRO.", "..OOOOOOOOOOOO..",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (4,7) WELLBEING_POTION
    icon(4, 7, [
        ".....OOOOOO.....", ".....OLLLLLO....", "......OOOOO.....", ".....OIIIIIO....",
        "....OIIOOIIO....", "...OIORRRROIO...", "..OIORRRRRROIO..", "..OIORRRRRROIO..",
        "...OIOOOOOOIO...", "....OOOOOOOO....", "................", "................",
        "................", "................", "................", "................",
    ])
    # (5,7) DAILY_SUNDIAL
    icon(5, 7, [
        "......OOOO......", ".....OYYYYO.....", ".....OYYYYO.....", "..OOOOOOOOOOOO..",
        ".OGGGGGGGGGGGGO.", "..OOOOOOOOOOOO..", "....OSSSSSSO....", "...OSSSSSSSSO...",
        "...OOOOOOOOOO...", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (6,7) MASTERY_HAMMER
    icon(6, 7, [
        "....OOOOOOOO....", "...OIIIIIIIIO...", "...OISSSSSYYO...", "....OOOOOLLO....",
        "........OLLO....", ".......OLLO.....", "......OLLO......", ".....OLLO.......",
        "....ODDO........", ".....OO.........", "................", "................",
        "................", "................", "................", "................",
    ])
    # (7,7) AGE_OAK
    icon(7, 7, [
        "....OOOOOOOO....", "..OOEEEEEEEEOO..", ".OEEAAEEEEAAEEO.", ".OEEEEEEEEEEEEO.",
        "..OOEEDDDDEEOO..", ".....ODDDO......", ".....ODDDO......", "....OODDDDO.....",
        "....OOOOOOO.....", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (8,7) ROOTS_GOLD
    icon(8, 7, [
        ".....OOOOOO.....", "....OGGGGGGO....", ".....OYYYYO.....", "....OYYOOYYO...",
        "...OYYO..OYYO...", "..OYYOOYYOOYYO..", ".OYYO.OYYO.OYYO.", "..OO...OO...OO..",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ].__class__([".....OOOOOO.....", "....OGGGGGGO....", ".....OYYYYO.....", "....OYYOOYYO....",
        "...OYYO..OYYO...", "..OYYOOYYOOYYO..", ".OYYO.OYYO.OYYO.", "..OO...OO...OO..",
        "................", "................", "................", "................",
        "................", "................", "................", "................"]))
    # (9,7) CALENDAR_PAGE
    icon(9, 7, [
        "..OOOOOOOOOOOO..", ".ORRRRRRRRRRRRO.", ".ORROORRRROORRO.", ".OPPPPPPPPPPPPO.",
        ".OPKKPKKPKKPKPO.", ".OPPPPPPPPPPPPO.", ".OPKKPKKPRRPKPO.", ".OPPPPPPPPPPPPO.",
        "..OOOOOOOOOOOO..", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (10,7) VERB_ENCOURAGE (torch flame)
    icon(10, 7, [
        "......OOOO......", ".....OYYYYO.....", "....OYYHHYYO....", "....OYHHHHYO....",
        ".....OYYYYO.....", ".....OLLLLLO....", "......ODDDO.....", "......ODDDO.....",
        "......ODDDO.....", ".......OOO......", "................", "................",
        "................", "................", "................", "................",
    ])
    # (11,7) VERB_ASK (cyan ? scroll)
    icon(11, 7, [
        "..OOOOOOOOOOOO..", ".OPPPPPPPPPPPPO.", ".OPPPCCCCCPPPO..", ".OPPPCPOOCPPPO..",
        ".OPPPPPCCCPPPO..", ".OPPPPCCPPPPPO..", ".OPPPPPPPPPPPO..", ".OPPPPCCPPPPPO..",
        ".OPPPPPPPPPPPO..", "..OOOOOOOOOOOO..", "................", "................",
        "................", "................", "................", "................",
    ])
    # (12,7) VERB_LENS (magnifying lens)
    icon(12, 7, [
        "...OOOOOO.......", "..OYYOOYYO......", ".OYOBBBBBOYO....", ".OYOBCCBBBOYO...",
        ".OYOBCCCCBOYO...", "..OYYOOOOYYO....", "...OOOOOOYYO....", ".........OLLO...",
        "..........OLLO..", "...........OO...", "................", "................",
        "................", "................", "................", "................",
    ])
    # (13,7) VERB_COMFORT (warm heart-leaf)
    icon(13, 7, [
        "...OOO....OOO...", "..OAAAOO..OAAAO.", ".OAAEEAEOOAAEEAO", ".OAAEEEEEEEEEEAO",
        "..OAAEEEEEEEEAO.", "...OAAEEEEEEAO..", "....OAAEEEEAO...", ".....OAAEEAO....",
        "......OOOOO.....", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (14,7) VERB_CHALLENGE (crossed rapiers)
    icon(14, 7, [
        ".OO..........OO.", ".OIIO......OIIO.", "..OIIO....OIIO..", "...OIIO..OIIO...",
        "....OIIOOIIO....", ".....OIIIIO.....", "....OYYOOYYO....", "...OYYO..OYYO...",
        "..OGGO....OGGO..", "...OO......OO...", "................", "................",
        "................", "................", "................", "................",
    ])
    # (15,7) VERB_PRAISE (golden medal)
    icon(15, 7, [
        "...OOO....OOO...", "..OCCCO..OCCCO..", "...OCCCOOCCCO...", "....OOOOOOOO....",
        "...OYYYYYYYYO...", "..OYYYyyyyYYYO..", "...OYYYYYYYYO...", "....OOOOOOOO....",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])

    # --- ROW 8: Verbs, Quests & Crime ------------------------------------------------------------
    # (0,8) VERB_PROMISE (knotted cord)
    icon(0, 8, [
        "................", "..OOOO....OOOO..", ".OYYYYO..OYYYYO.", ".OYYOOYYYYOOYYO.",
        "..OOYYYYYYYYOO..", ".OYYOOYYYYOOYYO.", ".OYYYYO..OYYYYO.", "..OOOO....OOOO..",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (1,8) VERB_PLAN (blueprint roll)
    icon(1, 8, [
        "..OOOOOOOOOOOO..", ".OCCCCCCCCCCCCO.", ".OCWWCCCCWWCCCO.", ".OCWCCCCCCWCCCO.",
        ".OCWWCCCCWWCCCO.", ".OCCCCCCCCCCCCO.", "..OOOOOOOOOOOO..", "................",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (2,8) VERB_ACCEPT (emerald check seal)
    icon(2, 8, [
        "....OOOOOOOO....", "..OOEEEEEEEEOO..", ".OEEEEEEEEEEEEO.", ".OEEEEEEEEEAAEO.",
        ".OEEAEEEEEAAEEO.", ".OEEAAEEEAAEEEO.", ".OEEEAAEEAAEEEO.", "..OEEEAAAAEEEO..",
        "...OEEEEAEEEO...", "....OOOOOOOO....", "................", "................",
        "................", "................", "................", "................",
    ])
    # (3,8) VERB_DECLINE (crimson cross seal)
    icon(3, 8, [
        "....OOOOOOOO....", "..OORRRRRRRROO..", ".ORRHHHHHHHHHRO.", ".ORRHHRRRRHHHRRO",
        ".ORRRHHRRHHRRRRO", ".ORRRRHHRRHRRRRO", ".ORRRHHRRHHRRRRO", ".ORRHHRRRRHHHRRO",
        "..OORRRRRRRROO..", "....OOOOOOOO....", "................", "................",
        "................", "................", "................", "................",
    ])
    # (4,8) VERB_LEAVE (exit door & arrow)
    icon(4, 8, [
        "..OOOOOOOO......", ".ODDDDDDDO......", ".ODDDDDDDOOOOO..", ".ODDDDDDDOYYYYO.",
        ".ODDDDDDDYYYYYYO", ".ODDDDDDDOYYYYO.", ".ODDDDDDDOOOOO..", ".ODDDDDDDO......",
        "..OOOOOOOO......", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (5,8) QUEST_READY (gold star scroll)
    icon(5, 8, [
        "..OOOOOOOOOOOO..", ".OYYYYYYYYYYYYO.", ".OYPPYYyyYYPPYO.", ".OYPYYYYYYYYPYO.",
        ".OYPPYYYYYYPPYO.", ".OYPYYYOOYYYPYO.", ".OYPYYO..OYYPYO.", ".OGGGGGGGGGGGGO.",
        "..OOOOOOOOOOOO..", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (6,8) QUEST_ACTIVE (cyan ribbon scroll)
    icon(6, 8, [
        "..OOOOOOOOOOOO..", ".OCCCCCCCCCCCCO.", ".OCPPPPPPPPPPCO.", ".OCPPPKKKKPPPCO.",
        ".OCPPPPPPPPPPCO.", ".OCPPPKKKKPPPCO.", ".OCPPPPPPPPPPCO.", ".OcccccccccccCO.",
        "..OOOOOOOOOOOO..", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (7,8) QUEST_COMBAT (crossed gold-hilt swords)
    icon(7, 8, [
        ".OO..........OO.", ".OIIO......OIIO.", "..OIIO....OIIO..", "...OIIO..OIIO...",
        "....OIIOOIIO....", ".....OIIIIO.....", "....OYYOOYYO....", "...OYYO..OYYO...",
        "..ORRO....ORRO..", "...OO......OO...", "................", "................",
        "................", "................", "................", "................",
    ])
    # (8,8) QUEST_PROJECT (mason trowel & beam)
    icon(8, 8, [
        "........OOOO....", ".......OIIIIO...", "......OISSSIO...", ".....OISSSIO....",
        "......OYYOO.....", "...OOOOOOOOOO...", "..OLLLLLLLLLLO..", "..ODDDDDDDDDDO..",
        "...OOOOOOOOOO...", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (9,8) CRIME_PURSE (cut coin purse)
    icon(9, 8, [
        ".....OOOOOO.....", "....OLLLLLLO....", "...OOORRRROOO...", "..ORRRRRRRRRRO..",
        ".ORRRRYYYYRRRRO.", ".ORRRYYyyYYRRRO.", ".ORRRRYYYYRRRRO.", "..ORRRRRRRRRRO..",
        "...OOOOOOOOOO...", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (10,8) CRIME_SHACKLES (iron handcuffs)
    icon(10, 8, [
        ".OOOO......OOOO.", "OSSSSO....OSSSSO", "OSOOSSOOOOSSOOSSO"[:16], "OS..OSSSSSSO..SO",
        "OSSSSO....OSSSSO", ".OOOO......OOOO.", "................", "................",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (11,8) CRIME_QUILL (indictment scroll & quill)
    icon(11, 8, [
        "..OOOOOOOOO.....", ".OPPPPPPPPPO.OOO", ".OPKKKKKKPPOORRO", ".OPPPPPPPPPOORRO",
        ".OPPKKKKPPPORRO.", ".OPPPPPPPPORRO..", ".OPPPPPPPOOYYO..", "..OOOOOOOOOOOO..",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (12,8) CRIME_JAIL (prison bars)
    icon(12, 8, [
        ".OOOOOOOOOOOOOO.", ".OSSSSSSSSSSSSO.", ".OS..OS..OS..OSO", ".OS..OS..OS..OSO",
        ".OSSSSSSSSSSSSO.", ".OS..OS..OS..OSO", ".OS..OS..OS..OSO", ".OSSSSSSSSSSSSO.",
        ".OOOOOOOOOOOOOO.", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (13,8) CRIME_MASK (domino mask)
    icon(13, 8, [
        "................", "..OOOOO..OOOOO..", ".OZZZZZOOZZZZZO.", "OZZOOZZZZZZOOZZO",
        "OZZWWZZZZZZWWZZO", ".OZZZZZZZZZZZZO.", "..OOOOO..OOOOO..", "................",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (14,8) CRIME_LOCKPICK (crossed lockpicks)
    icon(14, 8, [
        "....OOO..OOO....", "...OIIO..OIIO...", "....OIIOOIIO....", ".....OIIIIO.....",
        "....OIIOOIIO....", "...OYYO..OYYO...", "..OYYO....OYYO..", "...OO......OO...",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (15,8) CRIME_BADGE (watch star)
    icon(15, 8, [
        "......OOOO......", ".....OYYYYO.....", "..OOOOYYYYOOOO..", ".OYYYYyyyyYYYYO.",
        "..OYYYYYYYYYYO..", "...OYYYYYYYYO...", "..OYYYO..OYYYO..", "...OO......OO...",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])

    # --- ROW 9: Crime & Settings -----------------------------------------------------------------
    # (0,9) CRIME_COIN
    icon(0, 9, [
        "....OOOOOOOO....", "..OOYYYYYYYYOO..", ".OYYyyyyyyyyYYO.", ".OYYyYYYYYYyYYO.",
        ".OYYyYYOOYYyYYO.", ".OYYyYYOOYYyYYO.", ".OYYyYYYYYYyYYO.", "..OYYGGGGGGYYO..",
        "....OOOOOOOO....", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (1,9) CRIME_STOP (raised hand)
    icon(1, 9, [
        "...OO..OO..OO...", "..ORROORROORRO..", "..ORRRRRRRRRROO.", "..ORRRRRRRRRRRO.",
        "...ORRRRRRRRRO..", "...ORRRRRRRRRO..", "....ORRRRRRRO...", ".....OOOOOOO....",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (2,9) SET_STYLE (palette)
    icon(2, 9, [
        "....OOOOOOOO....", "..OOLLLLLLLLO...", ".OLLRROLLCCOLLO.", ".OLRRROOLCCCOLLO",
        ".OLLLLLLLLYYLLO.", ".OLLOOOOLLYYLLO.", "..OLLO..OLLLLLO.", "...OO....OOOOO..",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (3,9) SET_CAMERA (cinematic lens)
    icon(3, 9, [
        ".OOOOOOOOOOOOOO.", "OZZZZZZZZZZZZZZO", "OZOOYYYYYYYYOOZO", "OZOYYCCCCCCYYOZO",
        "OZOYYCCWWCCYYOZO", "OZOYYCCCCCCYYOZO", "OZOOYYYYYYYYOOZO", "OZZZZZZZZZZZZZZO",
        ".OOOOOOOOOOOOOO.", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (4,9) SET_HUD (clean window frame)
    icon(4, 9, [
        ".OOOOOOOOOOOOOO.", ".OYYYYYYYYYYYYO.", ".OYCCCCCCCCCCYO.", ".OYCWWWWWWWWCYO.",
        ".OYCWWWWWWWWCYO.", ".OYCCCCCCCCCCYO.", ".OGGGGGGGGGGGGO.", ".OOOOOOOOOOOOOO.",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (5,9) SET_AUTO (spark wand)
    icon(5, 9, [
        "..........OOOO..", ".........OBWWBO.", ".........OBCCBO.", "........OYYOOOO.",
        ".......OYYO.....", "......OYYO......", ".....OYYO.......", "....ODDO........",
        ".....OO.........", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (6,9) SET_SCALE (diagonal expand)
    icon(6, 9, [
        ".......OOOOOO...", "..........OYYO..", ".........OYYYO..", "....OO..OYYO.O..",
        "...OYYOOYYO.....", "..OYYYOYYO......", "..OYYO..........", "..OOOOOO........",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (7,9) SET_SPEED (winged swift quill)
    icon(7, 9, [
        ".....OOOOOOOO...", "....OWWWWWWWWO..", "..OOOWWWWWWWWO..", ".OCCCOWWWOOOO...",
        "OCCCYYOOO.......", ".OOOYYO.........", "....OYYO........", ".....OO.........",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (8,9) SET_MOTION (breeze swirls)
    icon(8, 9, [
        "..OOOOOOOOO.....", ".OBBBBBBBBBO....", "........OBBO....", "...OOOOOOOOOO...",
        "..OCCCCCCCCCCBO.", "............OCCO", "..OOOOOOOOOOCCO.", "................",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (9,9) SET_HINTS (keycap)
    icon(9, 9, [
        "..OOOOOOOOOOOO..", ".OWWWWWWWWWWWWO.", ".OWZZZZZZZZZZWO.", ".OWZZZYYYYZZZWO.",
        ".OWZZZZYYZZZZWO.", ".OWZZZYYYYZZZWO.", ".OMMMMMMMMMMMMO.", "..OOOOOOOOOOOO..",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (10,9) SET_VOLUME (chime bell)
    icon(10, 9, [
        "......OOOO......", ".....OYYYYO.....", "....OYYyyYYO....", "....OYYYYYYO....",
        "...OYYYYYYYYO...", "..OYYYYYYYYYYO..", "..OGGGGGGGGGGO..", "...OOOOOOOOOO...",
        "......OYYO......", ".......OO.......", "................", "................",
        "................", "................", "................", "................",
    ])
    # (11,9) SET_SPEECH (herald horn)
    icon(11, 9, [
        "...........OOO..", ".........OOYYYO.", ".......OOYYYYYO.", "..OOOOOYYYYYYYO.",
        ".OYYYYYYYYYYYYO.", "..OOOOOYYYYYYYO.", ".......OOYYYYYO.", ".........OOYYYO.",
        "...........OOO..", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (12,9) SET_MUTE (slashed bell)
    icon(12, 9, [
        ".OO...OOOO......", ".ORROOYYYYO.....", "..ORROYYYYYO....", "...ORROYYYYO....",
        "..OYYORROYYYO...", ".OYYYYORROYYYO..", ".OGGGGORROGGGO..", "..OOOOOORROOO...",
        ".........ORRO...", "..........OO....", "................", "................",
        "................", "................", "................", "................",
    ])
    # (13,9) SET_RESET (circular reset arrow)
    icon(13, 9, [
        "....OOOOOOOO....", "..OOYYYYYYYYOO..", ".OYYO......OYYO.", ".OYO....OOO.OYO.",
        ".OYO....OYYOOYO.", ".OYYO...OYYYYYO.", "..OYYOOOOOOOYYO.", "....OOOOOOOOO...",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (14,9) VERB_EYE (observant eye)
    icon(14, 9, [
        "....OOOOOOOO....", "..OOWWWWWWWWOO..", ".OWWWCCCCCCWWWO.", "OWWWCCZZZZCCWWWO",
        "OWWWCCZWWZCCWWWO", ".OWWWCCCCCCWWWO.", "..OOWWWWWWWWOO..", "....OOOOOOOO....",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])
    # (15,9) VERB_THANKS (warm bow ribbon)
    icon(15, 9, [
        "..OOO......OOO..", ".OYYYO....OYYYO.", ".OYRRRO..ORRRYYO", "..OORRROORRRO...",
        "....OYYYYYYO....", "...OYYO..OYYO...", "..OYYO....OYYO..", "...OO......OO...",
        "................", "................", "................", "................",
        "................", "................", "................", "................",
    ])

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
    }
    for name, img in generated.items():
        img.save(out_dir / name, format="PNG", optimize=True)

    if preview_path is not None:
        preview_path.parent.mkdir(parents=True, exist_ok=True)
        canvas = Image.new("RGBA", (960, 840), (24, 28, 36, 255))
        for y in range(0, canvas.height, 16):
            for x in range(0, canvas.width, 16):
                if ((x // 16) + (y // 16)) % 2 == 0:
                    fill_rect(canvas, x, y, x + 16, y + 16, (30, 34, 44, 255))
        x_cursor, y_cursor, row_h = 16, 16, 0
        for name, img in generated.items():
            zoom = 2 if name == "icons.png" else 3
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
