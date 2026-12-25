#!/usr/bin/env python3
"""All the other walls: three more wallpapers in the ten colours, and walls that are no paper at all.

    python3 tools/wallpaper/make_walls.py --out /some/folder [--only marble,brick] [--colours sage,forest]

Each wall is a colour picture and a relief (normal map, see tools/render/make_normals.py), both
closed at their edges. 3.2 pixels are 1 dp, 1 dp is 1.45 mm. walls.json says how they are used.
"""

import argparse
import json
import math
import random
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
sys.path.insert(0, str(HERE.parent / "render"))

import make_timber as timber
import make_wall as willow
from make_normals import lit, pack

N = 1024
PX = 3.2


def field(seed, along, across=None, n=N):
    """Noise that closes at the edges, mean 0, spread 1. How far it stays alike, in pixels, down and across."""
    across = along if across is None else across
    f = np.fft.fftfreq(n)
    spec = np.fft.fft2(np.random.default_rng(seed).normal(size=(n, n))) * np.exp(-2 * np.pi ** 2 * ((f[:, None] * along) ** 2 + (f[None, :] * across) ** 2))
    a = np.real(np.fft.ifft2(spec))
    return (a - a.mean()) / a.std()


def soft(a, r):
    """Blur that closes at the edges."""
    n = a.shape[0]
    f = np.fft.fftfreq(n)
    return np.real(np.fft.ifft2(np.fft.fft2(a) * np.exp(-2 * np.pi ** 2 * r ** 2 * (f[:, None] ** 2 + f[None, :] ** 2))))


def step(a, lo, hi):
    t = np.clip((a - lo) / (hi - lo), 0, 1)
    return t * t * (3 - 2 * t)


def paper_grain(seed=4):
    return field(seed, 1.5) * 0.15


Y, X = np.mgrid[0:N, 0:N].astype(float)


# --- wallpapers, in the ten colours ------------------------------------------------------------

def marble(way):
    """Marbled paper, as inside the covers of old books: colours drawn over a bath with a comb."""
    c = [np.array(way[k], float) for k in ("paper", "blossom_eye", "paper_dark", "berry", "paper")]
    front, back = [np.array(v, float) for v in way["front_leaf"]], [np.array(v, float) for v in way["back_leaf"]]
    inks = [c[0], front[0], c[2], back[0], front[1], c[0], c[3], back[1], front[2], c[2], c[1], back[2], front[3], c[0], back[0]]
    r = random.Random(12)
    widths = [r.uniform(0.6, 1.4) for _ in inks]
    edges = np.cumsum([0] + widths) / sum(widths)
    teeth = 16                                              # the comb: this many teeth over the width
    y, x = Y / N, X / N
    x = x + 0.0045 * field(31, 60) + 0.0015 * field(32, 18)
    y = y + 0.012 * field(33, 120) + 0.0035 * field(34, 30)
    # A slow wave first, then the comb: between two teeth the colours hang back in an arch.
    y = y + 0.020 * np.sin(2 * np.pi * (2 * x + 0.12 * np.sin(2 * np.pi * y)))
    u = (x * teeth) % 1
    arch = 1 - np.abs(np.sin(np.pi * u)) ** 0.62
    side = np.where((np.floor(x * teeth) % 2) == 0, 1.0, 0.86)
    y = y + arch * 0.072 * side
    bands = 5
    v = (y * bands) % 1
    img = np.zeros((N, N, 3))
    ridge = np.zeros((N, N))
    soft_edge = 0.010
    total = np.zeros((N, N))
    for i, ink in enumerate(inks):
        a, b = edges[i], edges[i + 1]
        d = np.minimum((v - a) % 1, (b - v) % 1)
        inside = step(d, -soft_edge, soft_edge) * (((v - a) % 1) <= (b - a) + soft_edge)
        inside = np.where(((v - a) % 1) < (b - a), np.maximum(inside, step(d, 0, soft_edge)), 0)
        img += ink * inside[..., None]
        total += inside
        ridge += inside * ((i % 3) - 1) * 0.5
    img = img / np.maximum(total, 1e-3)[..., None]
    img = img * (1 + 0.035 * field(35, 5)[..., None] + 0.03 * field(36, 90)[..., None])
    height = 0.5 * soft(ridge, 1.6) + paper_grain(37) * 0.6
    return img, height, np.full((N, N), 0.34)


def stripes(way):
    """Satin and matt stripes, woven: calm by day, and the satin catches every light in the evening."""
    paper, dark = np.array(way["paper"], float), np.array(way["paper_dark"], float)
    leaf = np.array(way["front_leaf"][1], float)
    back = np.array(way["back_leaf"][0], float)
    wide = N / 8
    u = (X / wide) % 2
    satin = step(np.minimum(u, 1 - u), 0.0, 0.03) * (u < 1)
    img = paper * (1 - satin[..., None]) + (0.45 * back + 0.55 * dark) * satin[..., None]
    pin = np.zeros((N, N))
    for at, w in ((0.0, 0.020), (1.0, 0.020), (0.10, 0.008), (0.90, 0.008)):
        d = np.abs((u - at + 1) % 2 - 1)
        pin = np.maximum(pin, 1 - step(d, w * 0.6, w * 1.4))
    img = img * (1 - 0.85 * pin[..., None]) + leaf * 0.85 * pin[..., None]
    thread = np.sin(X * np.pi / 2 + 0.5 * field(41, 60)) * (0.5 + 0.5 * satin)
    cross = np.sin(Y * np.pi / 2) * (1 - satin)
    slub = np.clip(field(42, 1.0, 40) - 1.6, 0, None) * (1 - satin)
    img = img * (1 + 0.020 * thread + 0.018 * cross + 0.02 * field(43, 80) - 0.05 * slub)[..., None]
    height = 0.30 * thread + 0.26 * cross + 0.5 * soft(satin, 1.5) + 0.9 * soft(pin, 1.0) + 0.3 * slub
    return img, height, 0.10 + 0.52 * satin + 0.2 * pin * (1 - satin)


class Layers:
    """Paints into colour and height at once, wrapped around the edges."""

    def __init__(self, way, scale=2):
        self.s = scale
        n = N * scale
        self.n = n
        self.colour = Image.new("RGBA", (n, n), (0, 0, 0, 0))
        self.high = Image.new("L", (n, n), 0)
        self.c, self.h = ImageDraw.Draw(self.colour, "RGBA"), ImageDraw.Draw(self.high)

    def poly(self, pts, fill, high):
        for dx in (-self.n, 0, self.n):
            for dy in (-self.n, 0, self.n):
                q = [(x * self.s + dx, y * self.s + dy) for x, y in pts]
                if max(p[0] for p in q) < 0 or min(p[0] for p in q) > self.n or max(p[1] for p in q) < 0 or min(p[1] for p in q) > self.n:
                    continue
                self.c.polygon(q, fill=fill)
                if high is not None:
                    self.h.polygon(q, fill=high)

    def done(self):
        size = (N, N)
        c = np.asarray(self.colour.resize(size, Image.LANCZOS), float)
        return c[..., :3], c[..., 3:] / 255, np.asarray(self.high.resize(size, Image.LANCZOS), float) / 255


def forest(way):
    """The forest floor: mushrooms, a snail, moths, acorns and moss between them."""
    base = np.array(way["paper"], float) * (1 - 0.5 * step(field(51, 90), -1, 2)[..., None]) + np.array(way["paper_dark"], float) * 0.5 * step(field(51, 90), -1, 2)[..., None]
    L = Layers(way)
    r = random.Random(77)
    front, back = way["front_leaf"], way["back_leaf"]
    dark = way["dark"]
    stem = tuple(int(v) for v in (np.array(way["blossom"]) * (0.92 if dark else 0.97)))
    shade = lambda c, k: tuple(int(max(0, min(255, v * k))) for v in c)
    mixc = lambda a, b, t: tuple(int(x * (1 - t) + y * t) for x, y in zip(a, b))
    caps = [way["berry"], way["blossom_eye"], front[1], mixc(way["berry"], way["branch"], 0.5)]

    def curve(f, a, b, n=28):
        return [f(a + (b - a) * i / (n - 1)) for i in range(n)]

    def place(x, y, turn, k):
        co, si = math.cos(turn), math.sin(turn)
        return lambda pts: [(x + (px * co - py * si) * k, y + (px * si + py * co) * k) for px, py in pts]

    def mushroom(x, y, k, turn, cap, kind):
        at = place(x, y, turn, k)
        lean = r.uniform(-0.10, 0.10)
        tall, fat = (1.0, 0.17) if kind != "bell" else (1.25, 0.09)
        left = [(-fat * (1 + 0.5 * (1 - t) ** 3) + lean * t * t, -t * tall) for t in np.linspace(0, 1, 14)]
        right = [(fat * (1 + 0.5 * (1 - t) ** 3) + lean * t * t, -t * tall) for t in np.linspace(1, 0, 14)]
        L.poly(at(left + right), stem + (255,), 120)
        L.poly(at([(px * 1.0 if px > lean else px * 0.1 + lean, py) for px, py in left] + right), shade(stem, 0.80) + (150,), None)
        top = -tall
        if kind == "toad":
            R, H = 0.62, 0.46
            under = [(lean + R * math.cos(a), top + 0.13 * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 40)]
            L.poly(at(under), shade(stem, 0.72) + (255,), 90)
            for a in np.linspace(0.12, math.pi - 0.12, 15):
                L.poly(at([(lean, top - 0.02), (lean + R * 0.97 * math.cos(a) - 0.008, top + 0.12 * math.sin(a)), (lean + R * 0.97 * math.cos(a) + 0.008, top + 0.12 * math.sin(a))]), shade(stem, 0.52) + (150,), None)
            dome = [(lean + R * math.cos(a), top - H * abs(math.sin(a)) ** 0.82) for a in np.linspace(0, math.pi, 40)]
            rim = [(lean - R * math.cos(a), top + 0.10 * math.sin(a) ** 1.0) for a in np.linspace(0, math.pi, 24)]
            for i, (g, q) in enumerate(((1.0, 0.86), (0.90, 1.0), (0.62, 1.10), (0.34, 1.18))):
                pts = [((px - lean) * g + lean - (1 - g) * 0.16, (py - top) * g + top - (1 - g) * 0.16) for px, py in dome + (rim if g == 1.0 else [])]
                L.poly(at(pts), shade(cap, q) + (255 if g == 1 else 120,), 150 + i * 28)
            for _ in range(9):
                a, d = r.uniform(0.25, math.pi - 0.25), r.uniform(0.25, 0.92)
                px, py, s2 = lean + R * d * math.cos(a), top - H * 0.92 * d * math.sin(a), r.uniform(0.028, 0.062)
                L.poly(at([(px + s2 * 1.2 * math.cos(b), py + s2 * 0.8 * math.sin(b)) for b in np.linspace(0, 2 * math.pi, 12)]), stem + (255,), 255)
        elif kind == "bell":
            pts = [(lean + 0.33 * math.cos(a) * (1 + 0.25 * (1 - math.sin(a))), top + 0.20 - 0.72 * math.sin(a) ** 0.9) for a in np.linspace(0, math.pi, 36)]
            L.poly(at(pts), shade(cap, 0.9) + (255,), 170)
            L.poly(at([((px - lean) * 0.55 + lean - 0.07, (py - top) * 0.8 + top - 0.06) for px, py in pts]), shade(cap, 1.16) + (130,), 230)
            for a in np.linspace(0.25, math.pi - 0.25, 9):
                L.poly(at([(lean, top - 0.42), (lean + 0.37 * math.cos(a) - 0.006, top + 0.18), (lean + 0.37 * math.cos(a) + 0.006, top + 0.18)]), shade(cap, 0.62) + (120,), None)
        else:                                               # a chanterelle: a trumpet with ribs
            pts = [(lean - 0.12, top + 0.55), (lean - 0.22, top + 0.10), (lean - 0.50, top - 0.18)] + [(lean + 0.50 * -math.cos(a), top - 0.18 - 0.07 * math.sin(3 * a) - 0.05 * math.sin(a)) for a in np.linspace(0, math.pi, 24)] + [(lean + 0.50, top - 0.18), (lean + 0.22, top + 0.10), (lean + 0.12, top + 0.55)]
            L.poly(at(pts), way["blossom_eye"] + (255,), 170)
            L.poly(at([(lean + 0.44 * math.cos(a), top - 0.20 + 0.075 * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 30)]), shade(way["blossom_eye"], 0.74) + (255,), 90)
            for a in (-0.32, -0.2, -0.08, 0.05, 0.17, 0.29):
                L.poly(at([(lean + a * 0.3, top + 0.5), (lean + a * 1.35 - 0.008, top - 0.12), (lean + a * 1.35 + 0.008, top - 0.12)]), shade(way["blossom_eye"], 0.66) + (170,), None)

    def fern(x, y, k, turn):
        at = place(x, y, turn, k)
        for i in range(1, 19):
            t = i / 19
            w = 0.42 * (1 - t) ** 0.8 + 0.02
            for s2 in (-1, 1):
                a = s2 * 1.05
                tip = (math.sin(a) * w + 0.10 * math.sin(2 * t), -t * 1.5 - math.cos(a) * w * 0.55)
                o = (0.10 * math.sin(2 * t), -t * 1.5)
                L.poly(at([o, ((o[0] + tip[0]) / 2, (o[1] + tip[1]) / 2 - 0.035), tip, ((o[0] + tip[0]) / 2, (o[1] + tip[1]) / 2 + 0.03)]), r.choice(back) + (255,), 70)

    def snail(x, y, k, flip):
        at0 = place(x, y, 0, k)
        at = lambda pts: at0([(px * flip, py) for px, py in pts])
        body = [(-0.75, 0.0), (0.85, 0.0), (1.02, -0.20), (0.98, -0.42), (0.80, -0.44), (0.70, -0.20), (0.30, -0.14), (-0.45, -0.12)]
        L.poly(at(body), shade(stem, 0.84) + (255,), 120)
        for ex in (0.86, 0.99):
            L.poly(at([(ex, -0.40), (ex + 0.03, -0.40), (ex + 0.12, -0.72), (ex + 0.08, -0.73)]), shade(stem, 0.84) + (255,), 120)
        for i in range(9):
            g = 1 - i * 0.115
            c = caps[1] if i % 2 == 0 else shade(caps[3], 0.95)
            L.poly(at([(-0.02 + 0.06 * i * 0.6 + 0.52 * g * math.cos(a), -0.52 - 0.012 * i + 0.50 * g * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 40)]), c + (255,), 130 + i * 14)

    def moth(x, y, k, turn):
        at = place(x, y, turn, k)
        for s2 in (-1, 1):
            for pts, c, h in (([(0, -0.10), (0.35, -0.62), (0.95, -0.78), (1.02, -0.45), (0.62, 0.02), (0.05, 0.12)], mixc(front[2], stem, 0.35), 150), ([(0.02, 0.05), (0.50, 0.02), (0.72, 0.35), (0.45, 0.62), (0.10, 0.40)], mixc(back[1], stem, 0.45), 120)):
                L.poly(at([(px * s2, py) for px, py in pts]), c + (255,), h)
            L.poly(at([(s2 * 0.62 + 0.10 * math.cos(a), -0.44 + 0.10 * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 16)]), way["branch"] + (255,), 170)
            L.poly(at([(s2 * 0.62 + 0.05 * math.cos(a), -0.44 + 0.05 * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 12)]), way["blossom_eye"] + (255,), 200)
        L.poly(at([(0.08 * math.cos(a), 0.12 + 0.38 * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 20)]), way["branch"] + (255,), 220)

    def acorn(x, y, k, turn):
        at = place(x, y, turn, k)
        L.poly(at([(0.30 * math.cos(a), 0.34 * math.sin(a) + 0.10 * max(0, math.sin(a)) ** 6) for a in np.linspace(0, 2 * math.pi, 30)]), front[3] + (255,), 170)
        L.poly(at([(0.36 * math.cos(a), -0.06 + 0.30 * min(0.25, math.sin(a))) for a in np.linspace(0, 2 * math.pi, 30)]), way["branch"] + (255,), 210)
        L.poly(at([(-0.03, -0.34), (0.03, -0.34), (0.05, -0.56), (-0.01, -0.57)]), way["branch"] + (255,), 180)

    for x, y, k, t in ((140, 270, 150, -0.35), (560, 160, 130, 0.4), (900, 420, 160, 0.2), (330, 700, 150, 0.45), (740, 830, 150, -0.4), (60, 930, 130, 0.25), (520, 470, 120, -0.2)):
        fern(x, y, k, t)
    for x, y, group in ((210, 330, "ttb"), (640, 300, "bbb"), (880, 640, "tc"), (420, 860, "tbt"), (90, 660, "cc"), (720, 960, "t"), (420, 560, "b"), (980, 160, "t")):
        for i, g in enumerate(group):
            mushroom(x + i * 58 - 20 * len(group), y + r.uniform(-14, 14), r.uniform(60, 96) * (0.72 if i == 1 else 1), r.uniform(-0.16, 0.16), r.choice(caps[:4]) if g != "t" else r.choice((caps[0], caps[0], caps[3])), {"t": "toad", "b": "bell", "c": "trumpet"}[g])
    snail(560, 700, 62, 1)
    snail(330, 130, 48, -1)
    for a in ((800, 130, 44, 0.3), (250, 520, 40, -0.4), (610, 880, 42, 0.15), (960, 860, 38, -0.2)):
        moth(*a)
    for a in ((480, 330, 44, 0.5), (770, 500, 40, -0.4), (170, 820, 42, 0.2), (30, 480, 38, 1.0), (860, 250, 36, 2.4)):
        acorn(*a)
    c, a, h = L.done()
    under = soft(np.roll(a[..., 0], (7, 5), (0, 1)), 5) * (0.42 if dark else 0.24)
    img = base * (1 - under[..., None])
    img = img * (1 - a) + c * a
    img = img * (1 + 0.018 * field(52, 1.2) + 0.02 * field(53, 40))[..., None]
    return img, 2.4 * soft(h, 1.6) + 1.2 * soft(h, 4) + paper_grain(54), 0.10 + 0.10 * a[..., 0]


# --- walls that are no paper -------------------------------------------------------------------

def planks(tint, seed):
    """Tongue and groove boards, upright, sawn out of the same kind of trunk as the bookcase."""
    timber.L, timber.CM = N, 0.145 / PX
    r = random.Random(seed)
    count = 5
    edges = [round(N * i / count) for i in range(count + 1)]
    img, height, shine = np.zeros((N, N, 3)), np.zeros((N, N)), np.zeros((N, N))
    for i in range(count):
        w = edges[i + 1] - edges[i]
        c, relief = timber.cut(seed + i, w, r.uniform(-3, 8), r.choice((1.2, 1.8, 2.6, 4.5)), r.uniform(0.8, 2.0), 0.26)
        c = np.rot90(timber.done(c)) * r.uniform(0.88, 1.10)
        h = np.rot90(relief) * 0.9
        x = np.arange(w)
        edge = np.minimum(x, w - 1 - x)
        bevel = np.clip(edge / 9.0, 0, 1)
        h = h + (bevel ** 0.6 - 1)[None, :] * 9.0
        gap = np.clip(1 - edge / 2.2, 0, 1)[None, :, None]
        ao = (0.62 + 0.38 * np.clip(edge / 11.0, 0, 1))[None, :, None]
        img[:, edges[i]:edges[i + 1]] = c * np.array(tint) * ao * (1 - 0.9 * gap)
        height[:, edges[i]:edges[i + 1]] = h
        shine[:, edges[i]:edges[i + 1]] = 0.40
    return img, height, shine


def brick(kind):
    """Bricks in running bond, no two alike, with mortar that somebody smoothed with a finger."""
    r = np.random.default_rng(8)
    rows, cols = 6, 2
    bh, bw = N / rows, N / cols
    x = X + 3.2 * field(61, 26) + 1.1 * field(62, 5)
    y = Y + 2.8 * field(63, 30) + 1.1 * field(64, 5)
    row = np.floor(y / bh).astype(int)
    u = x + (row % 2) * bw / 2
    col = np.floor(u / bw).astype(int)
    fx, fy = u - col * bw, y - row * bh
    m = 10.5
    d = np.minimum(np.minimum(fx, bw - fx), np.minimum(fy, bh - fy)) - m
    corner = np.hypot(np.clip(m + 16 - np.minimum(fx, bw - fx), 0, None), np.clip(m + 16 - np.minimum(fy, bh - fy), 0, None))
    d = np.where(corner > 0, np.minimum(d, 16 - corner), d) + 1.6 * field(65, 3)
    on = step(d, -1.5, 2.5)
    tone, hue = r.uniform(0.74, 1.16, (rows, cols)), r.uniform(0, 1, (rows, cols))
    t, h = tone[row % rows, col % cols], hue[row % rows, col % cols]
    pits = np.clip(field(66, 2.2) - 1.5, 0, None) + 0.7 * np.clip(field(67, 5) - 1.7, 0, None)
    clouds = field(68, 22)
    burnt = step(clouds + 0.8 * field(69, 9), 1.2, 2.4)
    red = np.array([158, 78, 56.]) * (1 - h[..., None] * 0.5) + np.array([176, 108, 74.]) * h[..., None] * 0.5
    body = red * (t * (1 + 0.07 * clouds + 0.05 * field(70, 2) - 0.30 * np.clip(pits, 0, 1.2)))[..., None] * (1 - 0.38 * burnt[..., None])
    mortar = np.array([172, 160, 142.]) * (1 + 0.06 * field(71, 1.4) + 0.05 * field(72, 14))[..., None]
    if kind == "white":
        wash = np.clip(0.86 - 0.42 * step(field(73, 16) + 0.7 * field(74, 4), 0.9, 2.2) - 0.25 * np.clip(pits, 0, 1), 0.25, 0.92)[..., None]
        body = body * (1 - wash) + np.array([226, 220, 208.]) * wash
        mortar = mortar * 0.35 + np.array([214, 207, 194.]) * 0.65
    shade = 0.70 + 0.30 * step(d, 0, 12)
    img = body * on[..., None] * shade[..., None] + mortar * (1 - on[..., None]) * (0.60 + 0.40 * step(-d, 0, 7))[..., None]
    height = 12.0 * soft(step(d, -4, 5), 1.0) + on * (0.9 * field(75, 1.6) * 0.6 + 1.4 * field(76, 7) * 0.5 - 2.6 * pits) + (1 - on) * 0.7 * field(77, 1.3)
    return img, height * 0.75, np.full((N, N), 0.10 if kind == "red" else 0.16)


def cubes():
    """A plank wall out of a game made of blocks, except that somebody really built it: every pixel
    is a wooden cube of three centimetres, with worn edges and its own grain."""
    n = 16
    s = N / n
    r = random.Random(1616)
    tones = [(202, 160, 101), (188, 146, 90), (172, 131, 78), (150, 111, 64), (118, 85, 48), (84, 59, 34)]
    grid = np.zeros((n, n), int)
    joints = (11, 4, 14, 7)                                    # where two boards of a row meet
    for row in range(4):
        for x in range(n):
            for y in range(4):
                v = (0, 1, 2)[y] if y < 3 else 5               # light on top, dark in the gap below
                if y < 3 and r.random() < 0.22:
                    v += 1
                if x == joints[row] and y < 3:
                    v = 4
                if x == (joints[row] + 1) % n and y == 1:       # a nail
                    v = 5
                grid[row * 4 + y, x] = v
        x0 = r.randrange(n)
        for k in range(r.randint(3, 5)):                        # a streak of grain
            if grid[row * 4 + 1, (x0 + k) % n] < 4:
                grid[row * 4 + 1, (x0 + k) % n] = 3
    cx, cy = (X // s).astype(int), (Y // s).astype(int)
    fx, fy = X % s, Y % s
    colour = np.array(tones, float)[grid[cy, cx]]
    rr = np.random.default_rng(5)
    lift, tx, ty, warm = rr.normal(0, 1, (n, n)), rr.normal(0, 1, (n, n)), rr.normal(0, 1, (n, n)), rr.normal(0, 1, (n, n))
    d = np.minimum(np.minimum(fx, s - 1 - fx), np.minimum(fy, s - 1 - fy)) + 0.5 * field(81, 2)
    flat = np.clip(d / 6.5, 0, 1) ** 0.55
    grain = field(82, 0.9, 26)
    turned = rr.random((n, n)) < 0.18                          # some cubes show their end grain
    end = np.sin(np.hypot(fx - s * 0.3, fy + s * 0.4) * 1.5 + 0.8 * field(83, 6))
    g = np.where(turned[cy, cx], 0.6 * end, grain)
    img = colour * (1 + 0.085 * g + 0.045 * warm[cy, cx] + 0.03 * field(84, 5))[..., None] * (0.40 + 0.60 * np.clip((d + 1) / 7.5, 0, 1))[..., None]
    height = 5.0 * flat + 1.5 * lift[cy, cx] * flat + (tx[cy, cx] * (fx - s / 2) + ty[cy, cx] * (fy - s / 2)) * 0.022 - 0.28 * np.clip(g, -2, 2)
    return img, height * 0.8, np.full((N, N), 0.26)


TEXTS = [
    ("Der Froschkönig", "In den alten Zeiten, wo das Wünschen noch geholfen hat, lebte ein König, dessen Töchter waren alle schön, aber die jüngste war so schön, dass die Sonne selber, die doch so vieles gesehen hat, sich verwunderte, so oft sie ihr ins Gesicht schien. Nahe bei dem Schlosse des Königs lag ein grosser dunkler Wald, und in dem Walde unter einer alten Linde war ein Brunnen."),
    ("Loomings", "Call me Ishmael. Some years ago, never mind how long precisely, having little or no money in my purse, and nothing particular to interest me on shore, I thought I would sail about a little and see the watery part of the world. It is a way I have of driving off the spleen and regulating the circulation."),
    ("Faust", "Habe nun, ach! Philosophie, Juristerei und Medizin, und leider auch Theologie durchaus studiert, mit heissem Bemühn. Da steh ich nun, ich armer Tor, und bin so klug als wie zuvor! Heisse Magister, heisse Doktor gar, und ziehe schon an die zehen Jahr herauf, herab und quer und krumm meine Schüler an der Nase herum."),
    ("Chapter I", "It is a truth universally acknowledged, that a single man in possession of a good fortune, must be in want of a wife. However little known the feelings or views of such a man may be on his first entering a neighbourhood, this truth is so well fixed in the minds of the surrounding families, that he is considered as the rightful property of some one or other of their daughters."),
    ("Heidi", "Vom freundlichen Dorfe Maienfeld führt ein Fussweg durch grüne, baumreiche Fluren bis zum Fusse der Höhen, die von dieser Seite gross und ernst auf das Tal herniederschauen. Wo der Fussweg anfängt, beginnt bald Heideland mit dem kurzen Gras und den kräftigen Bergkräutern dem Kommenden entgegenzuduften."),
    ("Alice", "Alice was beginning to get very tired of sitting by her sister on the bank, and of having nothing to do: once or twice she had peeped into the book her sister was reading, but it had no pictures or conversations in it, and what is the use of a book, thought Alice, without pictures or conversations?"),
]


def pages(fonts):
    """Pages of old books, pasted over each other. All of them are out of copyright, all can be read."""
    r = random.Random(4)
    n = N * 2
    colour, height = Image.new("RGB", (n, n), (196, 176, 138)), np.zeros((n, n), np.float32)
    order = [(i, j) for j in range(5) for i in range(4)]
    r.shuffle(order)
    head, body = ImageFont.truetype(str(fonts / "playfair_bold.ttf"), 46), ImageFont.truetype(str(fonts / "lato_regular.ttf"), 25)
    try:
        body = ImageFont.truetype("/usr/share/fonts/truetype/freefont/FreeSerif.ttf", 29)
    except OSError:
        pass
    acc = np.asarray(colour, np.float32).copy()
    for k, (i, j) in enumerate(order):
        w, h = 640, 900
        tone = np.array([236, 219, 182]) * r.uniform(0.90, 1.03) + np.array([0, -1, -3]) * r.uniform(0, 5)
        page = Image.new("RGB", (w, h), tuple(int(v) for v in tone))
        d = ImageDraw.Draw(page)
        title, text = TEXTS[(k + 2 * (k // 6)) % len(TEXTS)]
        d.text((w / 2, 74), title, font=head, fill=(64, 46, 34), anchor="mm")
        d.line([(w / 2 - 60, 112), (w / 2 + 60, 112)], fill=(110, 84, 60), width=2)
        words, line, y = (text + " " + TEXTS[(k + 3) % len(TEXTS)][1]).split(), "", 148
        while words and y < h - 90:
            if body.getlength(line + words[0]) > w - 120:
                gaps = line.strip().split(" ")
                room = (w - 112 - sum(body.getlength(g) for g in gaps)) / max(1, len(gaps) - 1)
                x = 56
                for g in gaps:
                    d.text((x, y), g, font=body, fill=(74, 58, 46)); x += body.getlength(g) + room
                line, y = "", y + 35
            line += words.pop(0) + " "
        d.text((w / 2, h - 48), str(r.randint(3, 412)), font=body, fill=(96, 76, 58), anchor="mm")
        a = np.asarray(page, np.float32)
        yy, xx = np.mgrid[0:h, 0:w]
        edge = np.minimum(np.minimum(xx, w - 1 - xx), np.minimum(yy, h - 1 - yy))
        a = a * (0.80 + 0.20 * np.clip(edge / 60, 0, 1))[..., None] * np.array([1, 0.985, 0.95]) ** (1 - np.clip(edge / 90, 0, 1))[..., None]
        page = Image.fromarray(a.clip(0, 255).astype(np.uint8)).convert("RGBA")
        turn = r.uniform(-9, 9) + (90 if r.random() < 0.10 else 0)
        page = page.rotate(turn, expand=True, resample=Image.BICUBIC)
        px, py = int(i * n / 4 + r.uniform(-50, 50) - page.width / 2 + n / 8), int(j * n / 5 + r.uniform(-40, 40) - page.height / 2 + n / 10)
        p = np.asarray(page, np.float32)
        al = p[..., 3] / 255
        sh = np.asarray(page.getchannel("A").filter(ImageFilter.GaussianBlur(12)), np.float32) / 255
        ys, xs = (np.arange(page.height) + py) % n, (np.arange(page.width) + px) % n
        ix = np.ix_(ys, xs)
        ish = np.ix_((ys + 9) % n, (xs + 7) % n)
        acc[ish] *= (1 - 0.30 * sh)[..., None]
        acc[ix] = acc[ix] * (1 - al[..., None]) + p[..., :3] * al[..., None]
        curl = np.asarray(page.getchannel("A").filter(ImageFilter.GaussianBlur(5)), np.float32) / 255
        height[ix] = height[ix] * (1 - al) + al * (r.uniform(0, 5) + 5 * (1 - curl) * 2)
    img = np.asarray(Image.fromarray(acc.clip(0, 255).astype(np.uint8)).resize((N, N), Image.LANCZOS), float)
    h = np.asarray(Image.fromarray(height).resize((N, N), Image.BOX), float)
    crease = np.clip(1 - np.abs(field(91, 30)) / 0.05, 0, 1) * step(field(92, 80), -0.2, 1)
    img = img * (1 + 0.03 * field(93, 60) - 0.04 * crease)[..., None]
    return img, 0.8 * soft(h, 0.8) + 0.7 * field(94, 26) + 0.8 * soft(crease, 1.2) + paper_grain(95) * 0.8, np.full((N, N), 0.12)


def sky():
    """No wall at all: a clear winter night. 2048 pixels, so that no star comes back too soon."""
    n = 2048
    r = np.random.default_rng(24)
    y, x = np.mgrid[0:n, 0:n] / n
    band = np.abs(((x + y + 0.06 * field(101, 220, n=n) * 0.5) % 1) - 0.5) * 2         # the Milky Way, corner to corner
    way = np.exp(-(band / 0.34) ** 2)
    dust = step(field(102, 60, n=n) * 0.6 + field(103, 22, n=n) * 0.5 + field(104, 8, n=n) * 0.25, 0.1, 1.5) * np.exp(-(band / 0.16) ** 2)
    glow = way * (0.75 + 0.25 * field(105, 70, n=n) + 0.12 * field(106, 18, n=n)) * (1 - 0.72 * dust)
    img = np.array([7, 11, 26.]) + np.array([8, 10, 16.]) * (0.5 + 0.2 * field(107, 300, n=n))[..., None]
    img = img + np.clip(glow, 0, None)[..., None] * np.array([44, 46, 60.]) + (np.clip(glow, 0, None) ** 3)[..., None] * np.array([26, 18, 10.])
    f = np.zeros((n, n, 3))
    tints = np.array([[0.72, 0.82, 1.0], [0.88, 0.93, 1.0], [1, 1, 1], [1.0, 0.95, 0.84], [1.0, 0.82, 0.62]])
    for count, low, high in ((26000, 10, 60), (3200, 50, 150), (420, 140, 420)):
        m = 0
        while m < count:
            px, py = r.integers(0, n, 4096), r.integers(0, n, 4096)
            keep = r.random(4096) < 0.35 + 0.65 * way[py, px] * (1 - 0.6 * dust[py, px])
            px, py = px[keep][:count - m], py[keep][:count - m]
            b = low + (high - low) * r.random(len(px)) ** 3
            f[py, px] += b[:, None] * tints[r.integers(0, 5, len(px))]
            m += len(px)
    sharp = np.stack([soft(f[..., i], 0.62) for i in range(3)], -1) * 2.6
    halo = np.stack([soft(np.clip(f[..., i] - 150, 0, None), 3.4) for i in range(3)], -1) * 16
    img = img + sharp + halo
    return img, np.zeros((n, n)), np.zeros((n, n))


# --- the list ----------------------------------------------------------------------------------

PAPERS = {"marble": marble, "stripes": stripes, "forest_floor": forest}
WALLS = {
    "panelling_oak": (lambda f: planks((214, 160, 104), 210), True), "panelling_walnut": (lambda f: planks((122, 78, 52), 230), False),
    "brick": (lambda f: brick("red"), False), "brick_white": (lambda f: brick("white"), True),
    "cubes": (lambda f: cubes(), False), "pages": (pages, True), "night_sky": (lambda f: sky(), False),
}


def write(name, img, height, shine, out, strength, relief=True):
    n = pack(height, strength, shine)
    if relief:
        img = img * lit(n, 0.42 if name in WALLS else 0.30)[..., None]
        half = Image.fromarray((n * 255).round().astype(np.uint8)).resize((n.shape[1] // 2, n.shape[0] // 2), Image.BOX)
        half.save(out / f"{name.split('-')[0]}-normal.png")
    Image.fromarray(np.clip(img, 0, 255).round().astype(np.uint8)).save(out / f"{name}.png")


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--out", required=True)
    p.add_argument("--fonts", default=str(HERE.parents[1] / "app/src/main/res/font"))
    p.add_argument("--only", default="")
    p.add_argument("--colours", default="")
    a = p.parse_args()
    o = Path(a.out)
    o.mkdir(parents=True, exist_ok=True)
    only = a.only.split(",") if a.only else list(PAPERS) + list(WALLS)
    ways = a.colours.split(",") if a.colours else list(willow.THEMES)
    for name in only:
        if name in PAPERS:
            for w in ways:
                write(f"{name}-{w}", *PAPERS[name](willow.THEMES[w]), o, {"marble": 0.8, "stripes": 0.7, "forest_floor": 0.9}[name])
        else:
            write(name, *WALLS[name][0](Path(a.fonts)), o, 0.8 if "brick" in name else 0.75, name != "night_sky")
        print(name, flush=True)
