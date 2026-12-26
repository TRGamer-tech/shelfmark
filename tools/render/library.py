#!/usr/bin/env python3
"""The pages besides the shelf as things out of a library, in pieces the clients put together.

    python3 tools/render/library.py --out /some/folder [--only cat-row,seal] [--theme night] [--samples 64]

A card catalogue for the lists, the books of a year lying in their months, a printer's type case as
the calendar, an open book, and the things that buttons are made of. Every piece is rendered once in
the light woods and once in the dark ones, 3 pixels to a dp, always in the same light, so that any
piece can stand next to any other. For each it writes <name>-<theme>.png and into parts.json its size
and the places to write on, in dp from its upper left corner. tools/render/pack_library.py makes the
files of the clients from them; papers.py makes the papers. How the pieces go together, with
pictures of every page, is in tools/render/reference/PAGES.md.
"""

import argparse
import json
import math
from pathlib import Path

import bpy
import numpy as np
from mathutils import Matrix, Vector

import make_spines
import studio as st
from icon import Spine, board_uv, cloth, leather
from icon import picture
from joinery import Workshop, card_stock, catcher, daylight, eye, lin, outline, plank, ring, rounded, shoot, timber

PARTS = {}


def part(name, width, high, above, variants=1, transparent=True, px=30):
    """Registers a piece [width] by [high] units, seen from an eye [above] its upper edge."""
    def wrap(build):
        PARTS[name] = (build, width, high, above, variants, transparent, px)
        return build
    return wrap


def rect(lands, box):
    """Where something from x0 to x1 and from z1 down to z0 at depth y lies in the picture."""
    x0, x1, y, z1, z0 = box
    return [round(v, 1) for v in (*lands(x0, y, z1), *lands(x1, y, z0))]


# --- the card catalogue ----------------------------------------------------------------------

def index_card(y, tab, mat, z0, lean=0.10):
    """A card with a tab: [tab] is where it sits, 0 left, 1 middle, 2 right. Gives back the tab and the strip below it."""
    x0, x1, z1 = -15.0, 15.0, z0 + 9.2
    t0 = x0 + 0.5 + tab * 9.85
    t1, h, turn = t0 + 9.3, 2.35, math.atan(-lean)

    def sheet(cx, cz, w, hh, r, back=0.0):
        outline("sheet", rounded(w, hh, r), 0, mat, 0.05, turn=turn, at=(cx, y + back + (cz - z0) * lean, cz))

    sheet((x0 + x1) / 2, (z0 + z1) / 2, x1 - x0, z1 - z0, 0.35)
    sheet((t0 + t1) / 2, z1 + h / 2 - 0.6, t1 - t0, h + 1.2, 0.6, 0.09)
    top = y + (z1 - z0) * lean
    return (t0 + 0.35, t1 - 0.35, top, z1 + h - 0.3, z1 + 0.05), (x0 + 0.6, x1 - 0.6, top, z1 - 0.2, z0 + 6.5)


@part("cat-top", 36.0, 17.2, 46.0, variants=4)
def cat_top(w, lands, k):
    """The top of the catalogue, and on it the box with what is being read: [k] cards with a tab. Its crown throws a shadow on the row below."""
    plank("crown", -17.75, 17.75, -0.95, 9.5, -14.7, -13.3, w.top, 0.26, shift=(9, 6.6), segments=5)
    catcher((0, 0.02, 0))
    bpy.context.object.location.z = -95
    base, y = -13.28, 1.0
    front = timber("box-front", 77, 7.4, w.theme, 2.6, 1.5, 1.4, tint=1.02)
    plank("front", -16.0, 16.0, y, y + 0.75, base, base + 6.7, front, 0.16, shift=(14, 13.6), segments=5)
    for s in (-1, 1):
        plank("side", *sorted((s * 16.0, s * 15.3)), y + 0.7, y + 7.4, base, base + 6.7, w.side, 0.08, shift=(7, 14.2))
    plank("back", -16.0, 16.0, y + 6.9, y + 7.5, base, base + 7.9, w.face(3), 0.10, shift=(40, 13.7))
    marks = {"label": rect(lands, w.holder(0, base + 3.95, 14.2, 4.3, y))}
    stock = [card_stock(f"index{i}", lin(c)) for i, c in enumerate([(251, 243, 222), (247, 236, 209), (252, 246, 228)])]
    rng = np.random.default_rng(7)
    for i in range(9):
        at = y + 6.3 - i * 0.16
        plank("plain", -15.0 + rng.uniform(-0.08, 0.08), 15.0 + rng.uniform(-0.08, 0.08), at + 0.42, at + 0.45, base + 0.4, base + 8.6 + rng.uniform(-0.10, 0.05), stock[i % 3], 0)
    for tab in range(k - 1, -1, -1):
        t, body = index_card(y + 1.1 + 0.95 * tab, tab, stock[tab], base + 0.4)
        marks[f"tab{tab}"] = rect(lands, t)
        if tab == 0:
            marks["body"] = rect(lands, body)
    return marks


@part("cat2-top", 68.0, 17.2, 46.0, variants=4, px=20)
def cat2_top(w, lands, k):
    """The same for a wide window, where two rows of drawers stand side by side."""
    marks = cat_top(w, lands, k)
    bpy.data.objects.remove(bpy.data.objects["crown"])
    plank("crown", -33.75, 33.75, -0.95, 9.5, -14.7, -13.3, w.top, 0.26, shift=(2, 6.6), segments=5)
    return marks


@part("cat-row", 32.0, 8.7, 75.0, variants=6)
def cat_row(w, lands, k):
    """Two drawers side by side, with the rail above them. Rows stand one below the other, 87 dp each.
    0 and 2 are the first row of a block; the others follow another row, whose cups throw their shadow on them."""
    rng = np.random.default_rng(20 + k)
    plank("behind", -16.2, 16.2, 1.2, 2.0, -14, 0.2, w.dark, 0)
    plank("rail", -16.4, 16.4, 0.05, 2, -0.40, 0.0, w.frame, 0.05, shift=(5 * k + 20, 1.4))
    plank("mid", -0.22, 0.22, 0.03, 2, -9.2, 0.3, w.side, 0.05, True, (12 + 8.7 * k, 0.8))
    marks = {}
    for c, (x0, x1) in enumerate(((-15.72, -0.36), (0.36, 15.72))):
        n, y = 2 * k + c, -0.42 + rng.uniform(-0.05, 0.05)
        plank("drawer", x0, x1, y, 1.0, -8.60, -0.40, w.face((n * 3 + k) % 5), 0.20, shift=(rng.uniform(0, 60), 8.7 + rng.uniform(0, 0.25)), segments=5)
        x = (x0 + x1) / 2
        marks[f"label{c}"] = rect(lands, w.holder(x, -3.45, 12.2, 4.5, y))
        w.cup(x, -7.85, y)
        if k not in (0, 2):
            w.cup(x, 0.85, y)
    return marks


@part("cat-strip", 32.0, 3.95, 75.0)
def cat_strip(w, lands, k):
    """Between the lists that are always there and those of one's own: a plate with their name, and one to press for a new list."""
    plank("rail", -16.4, 16.4, 0.05, 2, -0.40, 0.0, w.frame, 0.05, shift=(33, 1.4))
    plank("behind", -16.2, 16.2, 1.2, 2.0, -9, 0.2, w.dark, 0)
    plank("strip", -15.8, 15.8, -0.16, 1, -3.90, -0.42, w.face(1), 0.12, shift=(22, 5.0))
    for x in (-8.04, 8.04):
        w.cup(x, 0.85, -0.42)
    return {
        "name": rect(lands, w.nameplate(-15.0, -3.0, -3.25, -1.05, -0.16)),
        "press": rect(lands, w.nameplate(3.6, 15.0, -3.25, -1.05, -0.16, proud=0.36, bevel=0.26, screws=False)),
    }


@part("side-left", 1.5, 2048 / 30, 60.0)
def side_left(w, lands, k):
    """The upright at the left of every piece of furniture. It closes top to bottom."""
    plank("side", -0.7, 0.7, -0.12, 2.0, -80, 10, w.side, 0.10, True, (3, 1.4))
    return {}


@part("side-right", 1.5, 2048 / 30, 60.0)
def side_right(w, lands, k):
    plank("side", -0.7, 0.7, -0.12, 2.0, -80, 10, w.side, 0.10, True, (31, 2.1))
    return {}


# --- the year --------------------------------------------------------------------------------

DECKS = (-12.7, -24.7)      # where the books of a month stand


@part("year-case", 36.0, 35.1, 25.8)
def year_case(w, lands, k):
    """Two shelves with room for six months each, open at the back, and three drawers below."""
    z = -0.1
    plank("crown", -17.75, 17.75, -0.95, 6.4, z - 2.4, z - 1.0, w.top, 0.26, shift=(9, 3.0), segments=5)
    for x0, x1, a in ((-17.4, -16.0, 3), (16.0, 17.4, 31)):
        plank("side", x0, x1, -0.12, 6.2, -110, z - 2.4, w.side, 0.10, True, (a, 18.0 if a == 3 else -15.5))
    deck = timber("deck", 23, 7.5, w.theme, 7.5, 1.2, 2.0)
    marks = {"year": rect(lands, (-6, 6, -0.95, z - 1.05, z - 2.35)), "deck": []}
    for i, top in enumerate(DECKS):
        plank("board", -16.05, 16.05, -0.35, 6.2, top - 1.6, top, deck, 0.16, shift=(12 + 20 * i, 26 + 1.5 * i), segments=5)
        marks[f"months{i}"] = rect(lands, (-15.75, 15.87, -0.35, top - 0.05, top - 1.55))
        marks["deck"].append(round(lands(0, 0.55, top)[1], 1))
    plank("behind", -16.2, 16.2, 1.0, 2, -110, z - 26.0, w.dark, 0)
    for c, (x0, x1) in enumerate(((-15.8, -5.44), (-5.16, 5.16), (5.44, 15.8))):
        plank("drawer", x0, x1, -0.42, 1.0, z - 34.0, z - 26.5, w.face(c + 1), 0.20, shift=(17.0 * c + 3, 34.4), segments=5)
        x = (x0 + x1) / 2
        marks[f"label{c}"] = rect(lands, w.holder(x, z - 28.95, 9.3, 3.5, -0.42))
        w.cup(x, z - 32.95, -0.42, 3.9, 1.6)
    for x in (-5.3, 5.3):
        plank("mid", x - 0.12, x + 0.12, 0.05, 2, z - 34.2, z - 26.2, w.side, 0.04, True, (12, 6.8))
    plank("rail", -16.0, 16.0, -0.10, 1.4, z - 35.0, z - 34.25, w.frame, 0.10, shift=(3, 35.6))
    plank("panel", -16.0, 16.0, 0.25, 1.4, -110, z - 35.0, w.dark, 0)
    return marks


@part("year-panel", 36.0, 2048 / 30, 60.0)
def year_panel(w, lands, k):
    """The door below, where the slips of paper are pinned. It closes top to bottom."""
    for x0, x1, a in ((-17.4, -16.0, 3), (16.0, 17.4, 31)):
        plank("side", x0, x1, -0.12, 6.2, -80, 10, w.side, 0.10, True, (a, 18.0 if a == 3 else -15.5))
    x = -16.0
    for i, wide in enumerate((10.2, 11.4, 10.4)):
        m = timber(f"panel{i}", 97 + i, wide + 1, w.theme, (5.5, 2.4, 8.0)[i], (1.4, 2.2, 1.1)[i], 2.2, tint=(0.93, 0.98, 0.95)[i])
        plank("panel", x + 0.03, x + wide - 0.03, 0.25, 1.4, -80, 10, m, 0.08, True, (13.0 * i, 0.5 - x), segments=3)
        x += wide
    plank("behind", -16.2, 16.2, 1.2, 2, -90, 20, w.dark, 0)
    return {}


THICK = (0.62, 0.85, 1.12, 1.45, 1.85, 2.40)


@part("lying", 5.6, 3.7, 44.0, variants=12)
def lying(w, lands, k):
    """A closed book on its back cover, spine to the reader: six in cloth, six in leather, thin to thick.
    White, so that the client can give it the colour of the book. The gold is a piece of its own."""
    return lying_book(w, lands, k, gold=False)


@part("lying-gold", 5.6, 3.7, 44.0, variants=12)
def lying_gold(w, lands, k):
    return lying_book(w, lands, k, gold=True)


def lying_book(w, lands, k, gold):
    kind, t = divmod(k, 6)
    t, long, foot = THICK[t], 4.70, -3.40
    raw = make_spines.leather_height()[0] if kind else make_spines.cloth_height()
    raw = picture("relief", (raw - raw.min()) / np.ptp(raw))
    white = (0.86, 0.86, 0.86)
    cover = leather("cover", white, raw, tuple(c * 0.62 for c in white)) if kind else cloth("cover", white, raw)
    foil = st.material("foil", (0.95, 0.66, 0.26), 0.28, metal=0.72)
    b = Spine(t, long, 0.22 + 0.05 * t, (long * 0.16, long * 0.84) if kind and t > 1.0 else ())
    parts = [b.sheet("spine", cover, nu=48, nz=190)]
    for side in (-1, 1):
        o = st.box("board", (0.11, 3.5, long), (side * (t / 2 - 0.055), 1.77, long / 2), cover, 0.035, 4)
        board_uv(o)
        parts.append(o)
    lines = []
    for e in ((0.24,) if kind else (0.30, 0.42)):
        for z in (e, long - e):
            lines.append(b.sheet("line", foil, -0.9, 0.9, z - 0.028, z + 0.028, 0.006, 48, 3))
    # Standing with the spine to us, then laid down with its head to the left: the title is the right way up.
    turn = Matrix.Translation((0, 0.55, foot + t / 2)) @ Matrix.Rotation(-math.pi / 2, 4, "Y") @ Matrix.Translation((0, 0, -long / 2))
    for o in parts + lines:
        o.matrix_world = turn @ o.matrix_world
    if gold:
        for o in parts:
            o.is_holdout = True
    else:
        for o in lines:
            bpy.data.objects.remove(o)
    y0 = lands(0, 0.3, foot + t)[1]
    return {"spine": [round(v, 1) for v in (28 - long * 5, y0, 28 + long * 5, lands(0, 0.3, foot)[1])]}


@part("lying-shadow", 9.0, 2.4, 44.0)
def lying_shadow(w, lands, k):
    """What a stack of books throws on its board. One for the whole stack, as no book in it has a board of its own; its left edge is that of the books."""
    foot = -2.0
    o = st.box("stack", (4.7, 3.5, 4.5), (-1.7, 2.3, foot + 2.25), w.dark, 0.04)
    o.visible_camera = False
    # Only the board catches it: behind that is the wall, far away.
    bpy.ops.mesh.primitive_plane_add(size=1, location=(0, 2.9, foot))
    board = bpy.context.object
    board.scale = (40, 6.5, 1)
    board.is_shadow_catcher = True
    return {"foot": 20.0}


# --- the type case ---------------------------------------------------------------------------

@part("case-head", 36.0, 8.9, 10.0)
def case_head(w, lands, k):
    """The upper edge of the type case with a label for the month, and a rail for the days of the week."""
    plank("head", -17.4, 17.4, -0.5, 4.2, -7.0, -1.2, w.top, 0.26, shift=(9, 8.0), segments=5)
    plank("week", -17.4, 17.4, -0.12, 4.2, -8.9, -7.0, w.frame, 0.08, shift=(20, 9.2))
    return {"month": rect(lands, w.holder(0, -4.1, 21.5, 4.3, -0.5)), "week": rect(lands, (-16.0, 16.0, -0.12, -7.05, -8.6))}


HIGH, LIP = 6.05, 1.62


@part("case-row", 32.0, HIGH + LIP, 42.0, variants=3)
def case_row(w, lands, k):
    """Seven compartments and the board below them, whose edge carries the numbers of the days."""
    wide = 32.0 / 7
    plank("board", -16.2, 16.2, -0.12, 4.0, -HIGH - LIP, -HIGH, timber(f"b{k}", 140 + k, 4.4, w.theme, 2 + k, 1.4, 1.2), 0.10, shift=(7 * k + 20, 8.6))
    plank("above", -16.2, 16.2, -0.12, 4.0, 0.0, LIP, timber("b9", 141, 4.4, w.theme, 3, 1.4, 1.2), 0.10, shift=(7, 0.8))
    plank("back", -16.2, 16.2, 3.0, 3.6, -HIGH, 0, timber("back", 130 + k, 9, w.theme, 3 + 2 * k, 1.5 + 0.5 * k, 1.5, tint=0.86), 0, shift=(9 * k + 20, 7))
    for c in range(0, 8):
        plank("wall", -16.0 + c * wide - 0.17, -16.0 + c * wide + 0.17, -0.05, 3.2, -HIGH, 0, w.side, 0.05, True, (5 * c + k + 7, 16.5 + 0.2 * c))
    return {f"day{c}": rect(lands, (-16.0 + c * wide, -16.0 + (c + 1) * wide, -0.12, -HIGH - 0.05, -HIGH - LIP + 0.05)) for c in range(7)} | {
        "floor": round(lands(0, 1.35, -HIGH)[1], 1)}


@part("case-glow", 32.0 / 7, HIGH, 42.0)
def case_glow(w, lands, k):
    """The light in a compartment on a day somebody read, and nothing else: the clients add it to the dark one."""
    wide = 32.0 / 7
    plank("floor", -wide, wide, -0.12, 4.0, -HIGH - LIP, -HIGH, timber("b", 140, 4.4, w.theme, 2, 1.4, 1.2), 0.10, shift=(27, 8.6))
    plank("above", -wide, wide, -0.12, 4.0, 0.0, LIP, w.frame, 0.10)
    plank("back", -wide, wide, 3.0, 3.6, -HIGH, 0, timber("back", 131, 9, w.theme, 5, 2.0, 1.5, tint=0.86), 0, shift=(29, 7))
    for x in (-wide / 2, wide / 2):
        plank("wall", x - 0.17, x + 0.17, -0.05, 3.2, -HIGH, 0, w.side, 0.05, True, (9, 16.7))
    glow = st.material("glow", (1, 1, 1))
    b = glow.node_tree.nodes["Principled BSDF"]
    b.inputs["Emission Color"].default_value = (1, 0.66, 0.30, 1)
    b.inputs["Emission Strength"].default_value = 30
    o = st.box("lamp", (wide - 1.0, 0.9, 0.06), (0, 0.9, -0.08), glow, 0)
    o.visible_camera = False
    return {}


@part("case-foot", 36.0, 17.2, 60.0)
def case_foot(w, lands, k):
    """Below the days: a label for what the month was, and the year as 53 weeks of holes that light can come through."""
    plank("rail", -17.4, 17.4, -0.35, 4.2, -6.15, -0.15, w.face(1), 0.18, shift=(11, 6.8), segments=5)
    marks = {"sum": rect(lands, w.holder(0, -3.15, 27.5, 3.5, -0.35))}
    top = -6.35
    plank("year", -17.4, 17.4, -0.12, 4.2, top - 10.5, top, timber("year", 171, 11, w.theme, 5, 2.4, 2.0), 0.14, shift=(16, 17.4), segments=5)
    pitch = 31.4 / 53
    hole = st.material("hole", (0.012, 0.008, 0.006), 0.95)
    bpy.ops.mesh.primitive_cylinder_add(vertices=24, radius=0.205, depth=0.02)
    first = bpy.context.object
    first.data.materials.append(hole)
    disc = first.data
    bpy.data.objects.remove(first)
    for week in range(53):
        for day in range(7):
            o = bpy.data.objects.new("hole", disc)
            bpy.context.collection.objects.link(o)
            o.location, o.rotation_euler = (-15.7 + (week + 0.5) * pitch, -0.135, top - 3.5 - day * pitch), (math.pi / 2, 0, 0)
    x, z = lands(-15.7 + 0.5 * pitch, -0.135, top - 3.5)
    marks |= {"title": rect(lands, (-15.8, 15.8, -0.12, top - 0.8, top - 2.8)), "foot": rect(lands, (-15.8, 15.8, -0.12, top - 7.9, top - 9.7)),
              "holes": [round(x, 2), round(z, 2), round(lands(pitch, -0.135, 0)[0] - lands(0, -0.135, 0)[0], 3), round(0.205 * 10, 2)]}
    return marks


# --- the open book ---------------------------------------------------------------------------

def open_book(w, left, right, fold, top, down):
    """A book that lies open on its covers, seen from above: from [left] to [right], its fold at [fold], its upper edge at [top]."""
    rng = np.random.default_rng(2)
    weave = make_spines.cloth_height()
    green = cloth("cover", lin((38, 98, 84)), picture("weave", (weave - weave.min()) / np.ptp(weave)))
    for x0, x1 in ((left, fold - 0.15), (fold + 0.15, right)):
        plank("board", x0, x1, -0.42, 0, down, top + 0.42, green, 0.14, segments=4)
    page = st.material("page", lin((250, 243, 228)), 0.88, sss=0.06, sss_radius=(1, 0.8, 0.6), sss_scale=0.2)
    st.bump(page, st.noise(page, 7, 5, 0.65), 0.10, 0.012)
    edge = st.material("edge", lin((233, 220, 192)), 0.95)

    def rise(t, full):
        return full * (1 - math.exp(-t / 1.25)) * (1 + 0.05 * math.sin(min(t, 16) / 16 * math.pi)) - 0.018 * full * max(0, t - 20) ** 1.1 * (0.35 if right - left > 60 else 1)

    def leaf(full, side, reach, mat, up):
        n = 150
        xs = [(i / n) ** 1.7 * reach for i in range(n + 1)]
        verts = [(fold + t * side, -0.42 - rise(t, full), z) for z in (up, down) for t in xs]
        st.mesh("leaf", verts, [(i, i + 1, n + 2 + i, n + 1 + i) for i in range(n)], mat)

    for k in range(26):
        fan = 0.82 * (k / 26) ** 1.2
        for side, end in ((1, right - fold - 0.33), (-1, fold - left - 0.33)):
            leaf(1.75 * (k + 1) / 27 * (1 if side > 0 else 1.1), side, end - fan + rng.uniform(-0.06, 0.06), edge if k < 25 else page, top + rng.uniform(-0.03, 0.03))
    leaf(1.80, 1, right - fold - 1.17, page, top)
    leaf(1.98, -1, fold - left - 1.17, page, top)
    catcher((0, 0, 0))


@part("open-top", 36.0, 8.0, 0.0)
def open_top(w, lands, k):
    """The upper edge of the open book, on a phone: its right-hand page and a little of the left one."""
    open_book(w, -40, 17.55, -15.1, -1.0, -40)
    return {"page": 10.0}


@part("open-body", 36.0, 12.0, 0.0)
def open_body(w, lands, k):
    """What is below that. Every line of it is the same, so it can be as long as the page needs."""
    open_book(w, -40, 17.55, -15.1, 40, -60)
    return {}


@part("open2-top", 104.0, 8.0, 0.0, px=20)
def open2_top(w, lands, k):
    """The same with both pages, for a wide screen."""
    open_book(w, -51.0, 51.0, 0.0, -1.0, -40)
    return {"page": 10.0}


@part("open2-body", 104.0, 6.0, 0.0, px=20)
def open2_body(w, lands, k):
    open_book(w, -51.0, 51.0, 0.0, 40, -60)
    return {}


# --- what buttons are made of ----------------------------------------------------------------

@part("holder", 16.4, 5.8, 0.0)
def holder(w, lands, k):
    """A label in a brass frame, for the shelves. Its middle can be made longer."""
    box = w.holder(0, -2.9, 14.6, 4.4, 0)
    catcher((0, 0.06, 0))
    return {"text": rect(lands, box)}


@part("knob", 5.0, 5.0, 0.0)
def knob(w, lands, k):
    o = st.lathe("disc", [(0.001, 0.46), (1.45, 0.44), (1.62, 0.36), (1.70, 0.44), (1.86, 0.42), (1.98, 0.28), (2.0, 0.0)], w.plate, 128, 6)
    o.rotation_euler, o.location = (math.pi / 2, 0, 0), (0, 0, -2.5)
    catcher((0, 0.06, 0))
    return {}


@part("leather", 21.0, 6.6, 0.0)
def leather_label(w, lands, k):
    """The title label of a book's spine: the button for everything that has no thing of its own.
    White, so that the client can give it the colour of the theme. The two lines of gold are a piece of their own."""
    return leather_pad(w, lands, False)


@part("leather-gold", 21.0, 6.6, 0.0)
def leather_gold(w, lands, k):
    return leather_pad(w, lands, True)


def leather_pad(w, lands, gold):
    raw = make_spines.leather_height()[0]
    m = leather("white", (0.80, 0.80, 0.80), picture("grain", (raw - raw.min()) / np.ptp(raw)), (0.30, 0.30, 0.30))
    foil = st.material("foil", (0.95, 0.66, 0.26), 0.28, metal=0.7)
    o = outline("pad", rounded(19.4, 4.5, 0.75, 10), 0, m, 0.55, 0.24, at=(0, 0, -3.3))
    for p in o.data.polygons:
        p.use_smooth = True
    uv = o.data.uv_layers.new(name="UVMap")
    for loop in o.data.loops:
        v = o.data.vertices[loop.vertex_index].co
        uv.data[loop.index].uv = (v.x, v.z)
    if gold:
        o.is_holdout = True
        ring("line", 0, -3.3, 18.55, 3.65, 0.13, -0.29, 0.05, 0.42, foil, 0.015)
        ring("line", 0, -3.3, 18.05, 3.15, 0.055, -0.29, 0.05, 0.24, foil, 0.01)
    else:
        catcher((0, 0.28, 0))
    return {"pad": rect(lands, (-9.7, 9.7, 0, -1.05, -5.55))}


@part("press", 12.6, 3.6, 0.0)
def press(w, lands, k):
    """A plate of brass to press, for smaller things. Its middle can be made longer."""
    box = w.nameplate(-5.7, 5.7, -2.9, -0.7, 0, proud=0.36, bevel=0.26, screws=False)
    catcher((0, 0.06, 0))
    return {"text": rect(lands, box)}


@part("marker", 22.4, 7.6, 0.0)
def marker(w, lands, k):
    """The highlighter: the button for a new quote."""
    neon = st.material("neon", lin((255, 214, 20)), 0.26, coat=0.5, sss=0.15, sss_radius=(1, 0.7, 0.2), sss_scale=0.4)
    black = st.material("black", (0.012, 0.012, 0.014), 0.30, coat=0.4)
    st.bump(black, st.noise(black, 60, 2, 0.5), 0.05, 0.004)

    def body(x0, x1, profile, mat, flat=0.72, seg=96):
        verts, faces, n = [], [], len(profile)
        for t, r in profile:
            for a in range(seg):
                q = 2 * math.pi * a / seg
                c, s = math.cos(q), math.sin(q)
                verts.append((x0 + (x1 - x0) * t, -math.copysign(abs(c) ** 0.62, c) * r * flat, -3 + math.copysign(abs(s) ** 0.62, s) * r))
        for i in range(n - 1):
            for a in range(seg):
                faces.append((i * seg + a, i * seg + (a + 1) % seg, (i + 1) * seg + (a + 1) % seg, (i + 1) * seg + a))
        faces += [tuple(range(seg))[::-1], tuple((n - 1) * seg + a for a in range(seg))]
        st.mesh("body", verts, faces, mat)

    body(-3.95, 9.3, [(0, 1.46), (.004, 1.57), (.012, 1.62), (.5, 1.66), (.93, 1.62), (.965, 1.55), (.985, 1.38), (.996, 1.05), (1, .7)], neon)
    body(-4.35, -3.85, [(0, 1.45), (1, 1.45)], black)
    body(-9.3, -4.12, [(0, .8), (.012, 1.2), (.04, 1.52), (.08, 1.66), (.5, 1.74), (.93, 1.78), (.985, 1.76), (1, 1.68)], black, 0.76)
    for i in range(7):
        body(-5.35 + i * 0.14, -5.29 + i * 0.14, [(0, 1.785), (1, 1.785)], black, 0.77)
    catcher((0, 1.25, 0))
    return {"text": rect(lands, (-3.4, 8.6, 0, -1.4, -4.6)), "cap": rect(lands, (-9.0, -5.6, 0, -1.4, -4.6))}


def tack_at(w, x, z, y, size=1.0):
    o = st.lathe("tack", [(r * size, h * size) for r, h in ((0.001, 0.30), (0.30, 0.285), (0.56, 0.20), (0.68, 0.08), (0.70, 0.0), (0.62, -0.03))], w.metal, 96, 8)
    o.rotation_euler, o.location = (math.pi / 2, 0, 0), (x, y, z)


@part("tack", 2.4, 2.4, 0.0)
def tack(w, lands, k):
    tack_at(w, 0, -1.1, 0)
    catcher((0, 0.03, 0))
    return {}


@part("ribbon", 5.0, 7.6, 0.0)
def ribbon(w, lands, k):
    """The ribbon of a book: the way back. White, for the colour of the theme; the clients put the tack on it."""
    silk = st.material("silk", (0.80, 0.80, 0.80), 0.34, sheen=0.6, coat=0.05)
    st.bump(silk, st.noise(silk, 26, 3, 0.5, (0.05, 1, 6)), 0.16, 0.01)
    n, m, half = 90, 14, 1.45
    verts, faces = [], []
    for i in range(n + 1):
        q = i / n
        for j in range(m + 1):
            u = j / m * 2 - 1
            tail = max(0.0, (i - (n - 14)) / 14) * 1.15 * (1 - abs(u))
            y = -0.40 - 0.18 * math.sin(q * 5.4 + 0.3) - 0.10 * math.cos(u * 1.35) * (0.6 + 0.4 * math.sin(q * 3.4)) - 0.02 * math.sin(u * 9 + q * 5)
            verts.append((u * half + 0.05 * math.sin(q * 5), y, -0.35 - q * 6.5 + tail))
    for i in range(n):
        for j in range(m):
            a = i * (m + 1) + j
            faces.append((a, a + 1, a + m + 2, a + m + 1))
    solid = st.mesh("ribbon", verts, faces, silk).modifiers.new("s", "SOLIDIFY")
    solid.thickness = 0.05
    catcher((0, 0.1, 0))
    return {"arrow": rect(lands, (-1.2, 1.2, 0, -2.2, -4.6)), "tack": rect(lands, (-0.86, 0.86, 0, -0.14, -1.86))}


def pressed(w, mat, deep):
    """A seal: rays, two rings, room for a number."""
    nr, na, reach = 150, 480, 2.72

    def up(r, t):
        rays, h = 0.5 + 0.5 * math.cos(24 * t), 0.0
        if r > 2.02:
            h = 0.45 + 0.55 * rays * min(1, (r - 2.02) / 0.10) * min(1, (reach - r) / 0.10)
        for c, wide, k in ((1.92, 0.055, 1.0), (1.74, 0.030, 0.75)):
            h = max(h, k * math.exp(-((r - c) / wide) ** 2))
        if r < 1.66:
            h = max(h, 0.10)
        return h * deep * min(1, max(0, (reach - r) / 0.03) + 0.25)

    verts, faces = [], []
    for i in range(nr + 1):
        r = reach * i / nr
        for k in range(na):
            t = 2 * math.pi * k / na
            q = r * (1 + 0.030 * math.cos(24 * t))
            verts.append((q * math.cos(t), -0.02 - up(r, t), -2.9 + q * math.sin(t)))
    for i in range(nr):
        for k in range(na):
            j = i * na
            faces.append((j + k, j + (k + 1) % na, j + na + (k + 1) % na, j + na + k))
    st.mesh("seal", verts, faces, mat)
    catcher((0, 0, 0))


@part("seal", 5.8, 5.8, 0.0)
def seal(w, lands, k):
    """A milestone that was reached: pressed in gold foil."""
    m = st.material("foil", (0.96, 0.68, 0.26), 0.24, metal=0.80)
    rub = st.noise(m, 9, 6, 0.7)
    st.rough_from(m, rub, 0.17, 0.36)
    st.bump(m, rub, 0.05, 0.004)
    pressed(w, m, 0.17)
    return {}


@part("blind", 5.8, 5.8, 0.0)
def blind(w, lands, k):
    """One that is still to come: pressed into the paper without foil. pack_library.py turns it into relief alone."""
    pressed(w, card_stock("paper", lin((249, 246, 238)), 0.9), 0.15)
    return {}


@part("rim", 2048 / 30, 1.2, 0.0)
def rim(w, lands, k):
    """The front of the box the index cards of the navigation stand in. It closes left to right."""
    plank("rim", -60, 60, -0.55, 3, -1.1, 0.0, timber("rim", 202, 2, w.theme, 1.2, 1.6, 1.0), 0.28, shift=(5, 1.6), segments=6)
    plank("below", -60, 60, 0, 3, -3, -1.0, timber("low", 201, 4, w.theme, 6.4, 1.5, 1.8, tint=0.92), 0.02, shift=(14, 3.2))
    return {}


@part("desk", 72.0, 2048 / 30, 0.0, transparent=False, px=20)
def desk(w, lands, k):
    """The top of the desk, planks that run away from the reader. It closes on all sides."""
    x = -36.0
    for i, wide in enumerate((13.2, 14.6, 12.4, 14.0, 9.6, 8.2)):
        m = timber(f"desk{i}", 90 + i, wide + 1, w.theme, (5.5, 2.4, 8.0, 3.2, 6.1, 1.9)[i], (1.4, 2.2, 1.1, 1.7, 1.9, 1.3)[i], 2.2, rough=0.5, coat=0.10, tint=(0.93, 1.0, 0.96, 0.98, 0.94, 1.01)[i])
        plank("plank", x + 0.05, x + wide - 0.05, 0, 2, -90, 20, m, 0.11, True, (i * 13.0, 0.5 - x), segments=4)
        x += wide
    plank("behind", -50, 50, 2, 3, -100, 30, w.dark, 0)
    return {}


# --- rendering -------------------------------------------------------------------------------

def main():
    p = argparse.ArgumentParser()
    p.add_argument("--out", required=True)
    p.add_argument("--only", default="")
    p.add_argument("--theme", default="day,night")
    p.add_argument("--samples", type=int, default=64)
    p.add_argument("--threads", type=int, default=3)
    p.add_argument("--scale", type=float, default=1.0, help="0.5 for a quick look")
    p.add_argument("--missing", action="store_true", help="only what is not in the folder yet")
    a = p.parse_args()
    out = Path(a.out)
    out.mkdir(parents=True, exist_ok=True)
    wanted = [n for n in a.only.split(",") if n] or list(PARTS)
    book = out / "parts.json"
    for name in wanted:
        build, width, high, above, variants, transparent, px = PARTS[name]
        for theme in a.theme.split(","):
            for k in range(variants):
                file = f"{name}-{k}" if variants > 1 else name
                if a.missing and (out / f"{file}-{theme}.png").exists():
                    continue
                st.reset()
                lands = eye(width, high, above, px_per_unit=px * a.scale)
                marks = build(Workshop(theme), lands, k)
                daylight(theme)
                if name == "case-glow":
                    st.room_world(on=False)
                    for o in [o for o in bpy.data.objects if o.type == "LIGHT"]:
                        bpy.data.objects.remove(o)
                shoot(out / f"{file}-{theme}.png", a.samples, a.threads, transparent)
                known = json.loads(book.read_text()) if book.exists() else {}
                known[file] = {"w": round(width * 10, 2), "h": round(high * 10, 2), **marks}
                book.write_text(json.dumps(dict(sorted(known.items())), indent=1))


if __name__ == "__main__":
    main()
