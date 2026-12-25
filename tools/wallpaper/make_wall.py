#!/usr/bin/env python3
"""Paints the wall behind the shelves: willow boughs, ferns and small blossoms.

The picture is original and generated from a fixed seed, so anybody can
rebuild the exact same files. It tiles without seams in both directions.

    python3 tools/wallpaper/make_wall.py            # writes every colourway
    python3 tools/wallpaper/make_wall.py --preview  # also writes 2x2 previews
    python3 tools/wallpaper/make_wall.py --out /some/folder --preview

Needs numpy and Pillow.
"""

import argparse
import math
import random
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

TILE = 1024          # final size of one tile in pixels
SCALE = 2            # paint bigger, shrink at the end for soft edges
SEED = 1887

ROOT = Path(__file__).resolve().parents[2]
OUT_APP = ROOT / "app/src/main/res/drawable-nodpi"
OUT_WEB = ROOT / "web/public/shelf"

THEMES = {
    "sage": {
        "dark": False,
        "paper": (232, 223, 202),
        "paper_dark": (219, 207, 182),
        "grain": 7.0,
        "back_leaf": [(196, 199, 166), (188, 194, 160), (202, 203, 172)],
        "front_leaf": [(136, 156, 112), (120, 142, 100), (150, 166, 120), (110, 128, 92)],
        "vein": (226, 222, 196),
        "branch": (132, 112, 86),
        "fern": (164, 176, 132),
        "blossom": (247, 240, 226),
        "blossom_edge": (226, 204, 186),
        "blossom_eye": (214, 168, 90),
        "berry": (178, 104, 78),
        "firefly": None,
    },
    "forest": {
        "dark": True,
        "paper": (31, 41, 34),
        "paper_dark": (25, 34, 28),
        "grain": 5.0,
        "back_leaf": [(40, 54, 43), (44, 58, 46), (37, 50, 40)],
        "front_leaf": [(62, 86, 64), (56, 78, 58), (70, 94, 70), (50, 70, 53)],
        "vein": (84, 106, 82),
        "branch": (66, 56, 44),
        "fern": (48, 66, 50),
        "blossom": (150, 146, 128),
        "blossom_edge": (112, 104, 92),
        "blossom_eye": (178, 140, 76),
        "berry": (128, 70, 56),
        "firefly": (250, 222, 140),
    },
}


def _ways(dark, paper, paper_dark, back, front, vein, branch, fern, blossom, edge, eye, berry):
    return {
        "dark": dark, "paper": paper, "paper_dark": paper_dark, "grain": 5.0 if dark else 7.0,
        "back_leaf": back, "front_leaf": front, "vein": vein, "branch": branch, "fern": fern,
        "blossom": blossom, "blossom_edge": edge, "blossom_eye": eye, "berry": berry,
        "firefly": (250, 222, 140) if dark else None,
    }


# More colourways of the same picture. Same seed, so the leaves sit in the same places.
THEMES.update({
    "rose": _ways(False, (240, 226, 224), (230, 212, 210),
                  [(214, 196, 196), (208, 190, 192), (220, 204, 202)],
                  [(176, 120, 128), (160, 108, 118), (140, 150, 112), (188, 136, 140)],
                  (236, 220, 218), (130, 96, 90), (196, 170, 170),
                  (250, 240, 238), (228, 186, 190), (210, 150, 90), (170, 80, 90)),
    "sky": _ways(False, (226, 233, 238), (212, 222, 229),
                 [(196, 208, 216), (190, 204, 212), (202, 212, 220)],
                 [(112, 138, 160), (98, 124, 148), (128, 152, 170), (140, 160, 150)],
                 (222, 230, 236), (104, 110, 120), (172, 188, 200),
                 (246, 248, 250), (196, 210, 224), (200, 170, 100), (90, 110, 160)),
    "sand": _ways(False, (238, 226, 200), (226, 210, 180),
                  [(214, 200, 164), (208, 194, 156), (220, 206, 172)],
                  [(164, 140, 82), (146, 124, 70), (130, 138, 88), (176, 150, 96)],
                  (234, 224, 196), (128, 100, 66), (196, 182, 140),
                  (250, 244, 228), (230, 206, 168), (200, 130, 60), (176, 92, 56)),
    "lavender": _ways(False, (236, 230, 240), (224, 216, 232),
                      [(206, 198, 216), (200, 192, 212), (212, 204, 222)],
                      [(140, 118, 166), (124, 104, 152), (126, 142, 120), (156, 132, 178)],
                      (230, 224, 238), (110, 96, 120), (184, 174, 198),
                      (248, 244, 250), (214, 196, 226), (200, 160, 90), (130, 80, 140)),
    "midnight": _ways(True, (24, 30, 48), (19, 24, 40),
                      [(34, 42, 64), (38, 46, 68), (31, 38, 58)],
                      [(60, 76, 110), (54, 68, 100), (70, 86, 120), (58, 80, 96)],
                      (90, 108, 140), (58, 56, 66), (40, 52, 76),
                      (150, 156, 176), (108, 114, 134), (176, 150, 80), (120, 70, 90)),
    "plum": _ways(True, (38, 26, 44), (31, 21, 37),
                  [(54, 38, 60), (58, 42, 64), (50, 35, 56)],
                  [(96, 66, 104), (86, 58, 96), (108, 76, 116), (74, 84, 70)],
                  (130, 100, 138), (66, 50, 60), (62, 44, 70),
                  (170, 150, 170), (126, 104, 128), (180, 140, 80), (140, 70, 90)),
    "cocoa": _ways(True, (40, 30, 24), (33, 24, 19),
                   [(56, 42, 32), (60, 46, 35), (52, 39, 30)],
                   [(110, 82, 56), (98, 72, 48), (122, 92, 62), (88, 92, 60)],
                   (140, 112, 80), (70, 52, 38), (64, 50, 38),
                   (180, 160, 130), (136, 112, 90), (190, 140, 70), (140, 70, 50)),
    "charcoal": _ways(True, (30, 31, 32), (24, 25, 26),
                      [(44, 46, 46), (48, 50, 50), (40, 42, 42)],
                      [(76, 86, 80), (68, 78, 72), (86, 96, 90), (90, 90, 96)],
                      (110, 120, 114), (60, 58, 56), (50, 54, 52),
                      (160, 160, 160), (118, 118, 118), (170, 150, 100), (120, 80, 80)),
})


def tileable_noise(rng, size, cells):
    """Smooth value noise that wraps around at the edges."""
    grid = rng.random((cells, cells))
    grid = np.concatenate([grid, grid[:1]], axis=0)
    grid = np.concatenate([grid, grid[:, :1]], axis=1)
    img = Image.fromarray((grid * 255).astype(np.uint8))
    img = img.resize((size + size // cells, size + size // cells), Image.BICUBIC)
    return np.asarray(img, dtype=np.float32)[:size, :size] / 255.0


def paper(theme, rng, size):
    base = np.array(theme["paper"], dtype=np.float32)
    dark = np.array(theme["paper_dark"], dtype=np.float32)
    blotch = 0.55 * tileable_noise(rng, size, 4) + 0.3 * tileable_noise(rng, size, 9) + 0.15 * tileable_noise(rng, size, 23)
    blotch = (blotch - blotch.min()) / (blotch.max() - blotch.min())
    img = base[None, None, :] * (1 - blotch[..., None]) + dark[None, None, :] * blotch[..., None]
    grain = rng.normal(0, theme["grain"], (size, size, 1)).astype(np.float32)
    img = np.clip(img + grain, 0, 255).astype(np.uint8)
    return Image.fromarray(img, "RGB")


def catmull(points, steps=24):
    out = []
    n = len(points)
    for i in range(n - 3):
        p0, p1, p2, p3 = points[i:i + 4]
        for s in range(steps):
            t = s / steps
            t2, t3 = t * t, t * t * t
            x = 0.5 * ((2 * p1[0]) + (-p0[0] + p2[0]) * t + (2 * p0[0] - 5 * p1[0] + 4 * p2[0] - p3[0]) * t2 + (-p0[0] + 3 * p1[0] - 3 * p2[0] + p3[0]) * t3)
            y = 0.5 * ((2 * p1[1]) + (-p0[1] + p2[1]) * t + (2 * p0[1] - 5 * p1[1] + 4 * p2[1] - p3[1]) * t2 + (-p0[1] + 3 * p1[1] - 3 * p2[1] + p3[1]) * t3)
            out.append((x, y))
    out.append(points[-2])
    return out


class WrapDraw:
    """Draws every shape nine times so that it wraps around the tile."""

    def __init__(self, img, size):
        self.d = ImageDraw.Draw(img, "RGBA")
        self.size = size

    def _offsets(self):
        s = self.size
        for dx in (-s, 0, s):
            for dy in (-s, 0, s):
                yield dx, dy

    def polygon(self, pts, fill):
        for dx, dy in self._offsets():
            self.d.polygon([(x + dx, y + dy) for x, y in pts], fill=fill)

    def line(self, pts, fill, width):
        for dx, dy in self._offsets():
            self.d.line([(x + dx, y + dy) for x, y in pts], fill=fill, width=width, joint="curve")

    def ellipse(self, cx, cy, rx, ry, fill):
        for dx, dy in self._offsets():
            self.d.ellipse([cx - rx + dx, cy - ry + dy, cx + rx + dx, cy + ry + dy], fill=fill)


def leaf_shape(x, y, angle, length, width, bend):
    """A slender willow leaf from its stalk at (x, y)."""
    pts_l, pts_r = [], []
    steps = 18
    ca, sa = math.cos(angle), math.sin(angle)
    for i in range(steps + 1):
        t = i / steps
        along = t * length
        half = width * math.sin(math.pi * t) ** 0.9 * (1 - 0.35 * t)
        curve = bend * length * t * t
        for side, bucket in ((1, pts_l), (-1, pts_r)):
            px = along
            py = curve + side * half
            bucket.append((x + px * ca - py * sa, y + px * sa + py * ca))
    rib = []
    for i in range(steps + 1):
        t = i / steps
        px, py = t * length * 0.92, bend * length * t * t
        rib.append((x + px * ca - py * sa, y + px * sa + py * ca))
    return pts_l + pts_r[::-1], rib


def tangent(path, i):
    a = path[max(0, i - 1)]
    b = path[min(len(path) - 1, i + 1)]
    return math.atan2(b[1] - a[1], b[0] - a[0])


def bough(rng, size, start):
    """One wandering branch across the tile, as a list of points."""
    x, y = start
    heading = math.pi / 2 + rng.uniform(-1.1, 1.1)  # mostly hanging down, like willow
    pts = []
    for _ in range(9):
        pts.append((x, y))
        heading += rng.uniform(-0.8, 0.8)
        heading = math.pi / 2 + max(-1.4, min(1.4, heading - math.pi / 2))
        step = rng.uniform(0.09, 0.14) * size
        x += math.cos(heading) * step
        y += math.sin(heading) * step
    return catmull(pts)


def paint_boughs(draw, rng, theme, size, layer):
    colours = theme["back_leaf"] if layer == "back" else theme["front_leaf"]
    k = size / TILE
    cols, rows = (3, 2) if layer == "back" else (3, 2)
    shift = 0.5 if layer == "back" else 0.0
    starts = []
    for c in range(cols):
        for r in range(rows):
            starts.append((((c + shift + rng.uniform(0.15, 0.85)) / cols) * size,
                           ((r + shift + rng.uniform(0.0, 0.6)) / rows) * size))
    for start in starts:
        path = bough(rng, size, start)
        if layer == "front":
            draw.line(path, fill=theme["branch"] + (235,), width=int(3.2 * k))
        else:
            draw.line(path, fill=colours[0] + (255,), width=int(2.4 * k))
        side = 1
        i = rng.randrange(3, 9)
        while i < len(path) - 2:
            x, y = path[i]
            base = tangent(path, i)
            side = -side
            angle = base + side * rng.uniform(0.45, 0.95)
            length = rng.uniform(52, 92) * k * (0.85 if layer == "back" else 1.0)
            width = length * rng.uniform(0.12, 0.17)
            bend = side * rng.uniform(0.04, 0.16)
            shape, rib = leaf_shape(x, y, angle, length, width, bend)
            colour = rng.choice(colours)
            draw.polygon(shape, fill=colour + (255,))
            if layer == "front":
                draw.line(rib, fill=theme["vein"] + (110,), width=max(1, int(1.3 * k)))
            i += rng.randrange(4, 8)
        if layer == "front":
            paint_twig_extras(draw, rng, theme, path, k)


def paint_twig_extras(draw, rng, theme, path, k):
    for _ in range(rng.randrange(1, 3)):
        i = rng.randrange(10, len(path) - 10)
        x, y = path[i]
        roll = rng.random()
        if roll < 0.55:
            blossom(draw, rng, theme, x + rng.uniform(-14, 14) * k, y + rng.uniform(-14, 14) * k, rng.uniform(9, 13) * k)
        else:
            berries(draw, rng, theme, x, y, k)


def blossom(draw, rng, theme, cx, cy, r):
    turn = rng.uniform(0, math.pi)
    for p in range(5):
        a = turn + p * 2 * math.pi / 5
        px, py = cx + math.cos(a) * r * 0.62, cy + math.sin(a) * r * 0.62
        draw.ellipse(px, py, r * 0.62, r * 0.62, fill=theme["blossom_edge"] + (255,))
    for p in range(5):
        a = turn + p * 2 * math.pi / 5
        px, py = cx + math.cos(a) * r * 0.58, cy + math.sin(a) * r * 0.58
        draw.ellipse(px, py, r * 0.5, r * 0.5, fill=theme["blossom"] + (255,))
    draw.ellipse(cx, cy, r * 0.28, r * 0.28, fill=theme["blossom_eye"] + (255,))


def berries(draw, rng, theme, x, y, k):
    for _ in range(rng.randrange(3, 6)):
        bx, by = x + rng.uniform(-11, 11) * k, y + rng.uniform(-11, 11) * k
        r = rng.uniform(3.2, 4.6) * k
        draw.line([(x, y), (bx, by)], fill=theme["branch"] + (200,), width=max(1, int(1.1 * k)))
        draw.ellipse(bx, by, r, r, fill=theme["berry"] + (255,))
        draw.ellipse(bx - r * 0.3, by - r * 0.3, r * 0.28, r * 0.28, fill=(255, 255, 255, 70))


def paint_ferns(draw, rng, theme, size):
    k = size / TILE
    for i in range(4):
        x, y = ((i % 2 + rng.uniform(0.2, 0.8)) / 2) * size, ((i // 2 + rng.uniform(0.2, 0.8)) / 2) * size
        heading = -math.pi / 2 + rng.uniform(-0.9, 0.9)  # growing up
        curl = rng.uniform(-0.012, 0.012)
        length = rng.uniform(150, 230) * k
        steps = 15
        stem = []
        for s in range(steps):
            stem.append((x, y))
            heading += curl * 30
            x += math.cos(heading) * length / steps
            y += math.sin(heading) * length / steps
        draw.line(stem, fill=theme["fern"] + (255,), width=max(1, int(1.6 * k)))
        for s in range(1, steps - 1):
            t = s / steps
            sx, sy = stem[s]
            a = tangent(stem, s)
            frond = (1 - t) * 30 * k + 7 * k
            for side in (1, -1):
                ang = a + side * 0.85
                shape, _ = leaf_shape(sx, sy, ang, frond, frond * 0.13, -side * 0.05)
                draw.polygon(shape, fill=theme["fern"] + (255,))


def fireflies(img, rng, theme, size):
    if theme["firefly"] is None:
        return img
    glow = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = WrapDraw(glow, size)
    k = size / TILE
    spots = [(rng.uniform(0, size), rng.uniform(0, size)) for _ in range(14)]
    for x, y in spots:
        draw.ellipse(x, y, 20 * k, 20 * k, fill=theme["firefly"] + (40,))
    glow = glow.filter(ImageFilter.GaussianBlur(10 * k))
    dots = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = WrapDraw(dots, size)
    for x, y in spots:
        draw.ellipse(x, y, 2.8 * k, 2.8 * k, fill=theme["firefly"] + (220,))
    out = Image.alpha_composite(img.convert("RGBA"), glow)
    return Image.alpha_composite(out, dots).convert("RGB")


def soften(layer, radius):
    return layer.filter(ImageFilter.GaussianBlur(radius))


def paint(name, theme):
    size = TILE * SCALE
    rng = random.Random(SEED)
    nrng = np.random.default_rng(SEED)
    img = paper(theme, nrng, size).convert("RGBA")

    back = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    paint_ferns(WrapDraw(back, size), rng, theme, size)
    paint_boughs(WrapDraw(back, size), rng, theme, size, "back")
    img = Image.alpha_composite(img, soften(back, 1.4 * SCALE))

    front = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    shadow = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    paint_boughs(WrapDraw(front, size), random.Random(SEED + 1), theme, size, "front")
    alpha = front.getchannel("A")
    shadow.putalpha(alpha.point(lambda a: int(a * (0.4 if theme["dark"] else 0.22))))
    shadow = shadow.transform(shadow.size, Image.AFFINE, (1, 0, -3 * SCALE, 0, 1, -4 * SCALE), resample=Image.BILINEAR)
    img = Image.alpha_composite(img, soften(shadow, 3 * SCALE))
    img = Image.alpha_composite(img, front)

    img = img.convert("RGB")
    img = fireflies(img, rng, theme, size)

    # A little grain over the paint, so it reads as printed paper, not vector art.
    arr = np.asarray(img, dtype=np.float32)
    arr += np.random.default_rng(SEED + 2).normal(0, theme["grain"] * 0.6, (size, size, 1))
    img = Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8), "RGB")
    return img.resize((TILE, TILE), Image.LANCZOS)


def relief():
    """Where the leaves are, in front and behind, 0 to 1: for the embossing of the paper."""
    size = TILE * SCALE
    rng = random.Random(SEED)
    out = []
    behind = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    paint_ferns(WrapDraw(behind, size), rng, THEMES["sage"], size)
    paint_boughs(WrapDraw(behind, size), rng, THEMES["sage"], size, "back")
    front = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    paint_boughs(WrapDraw(front, size), random.Random(SEED + 1), THEMES["sage"], size, "front")
    for layer in (front, behind):
        out.append(np.asarray(layer.getchannel("A").resize((TILE, TILE), Image.LANCZOS), dtype=np.float64) / 255)
    return out


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--preview", action="store_true", help="also write 2x2 previews")
    parser.add_argument("--out", help="write everything into this folder instead of the app and the website")
    args = parser.parse_args()
    out_app = Path(args.out) if args.out else OUT_APP
    out_web = Path(args.out) if args.out else OUT_WEB
    out_app.mkdir(parents=True, exist_ok=True)
    out_web.mkdir(parents=True, exist_ok=True)
    for name, theme in THEMES.items():
        tile = paint(name, theme)
        tile.save(out_app / f"shelf_wall_{name}.webp", "WEBP", quality=82, method=6)
        tile.save(out_web / f"wall-{name}.webp", "WEBP", quality=82, method=6)
        if args.preview:
            big = Image.new("RGB", (TILE * 2, TILE * 2))
            for dx in (0, TILE):
                for dy in (0, TILE):
                    big.paste(tile, (dx, dy))
            big.resize((TILE, TILE), Image.LANCZOS).save((Path(args.out) if args.out else Path(__file__).parent) / f"preview-{name}.png")
        print(name, "done")


if __name__ == "__main__":
    main()
