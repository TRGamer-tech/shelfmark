"""Flat pictures the ornaments carry: the map of the globe, the clock face, the print in the frame.

    python tools/render/pictures.py --land ne_110m_land.geojson --fonts web/public/fonts --out /some/folder

The land outlines are Natural Earth 1:110m (public domain, naturalearthdata.com).
"""

import argparse
import json
import math
import random
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont


def soft_noise(rng, w, h, cells):
    g = Image.fromarray((rng.random((cells, cells * 2)) * 255).astype(np.uint8))
    return np.asarray(g.resize((w, h), Image.BICUBIC), np.float32) / 255


def globe(land, out):
    w, h = 2048, 1024
    rng = np.random.default_rng(7)
    mask = Image.new("L", (w * 2, h * 2), 0)
    d = ImageDraw.Draw(mask)
    for f in json.loads(Path(land).read_text())["features"]:
        g = f["geometry"]
        for poly in ([g["coordinates"]] if g["type"] == "Polygon" else g["coordinates"]):
            for i, ring in enumerate(poly):
                d.polygon([((x + 180) / 360 * w * 2, (90 - y) / 180 * h * 2) for x, y, *_ in ring], fill=0 if i else 255)
    mask = mask.resize((w, h), Image.LANCZOS)
    m = np.asarray(mask, np.float32)[..., None] / 255
    lat = np.abs(np.linspace(90, -90, h))[:, None]
    n = 0.6 * soft_noise(rng, w, h, 12) + 0.4 * soft_noise(rng, w, h, 40)
    green, ochre, ice = np.array([122, 132, 78.]), np.array([190, 156, 98.]), np.array([224, 218, 200.])
    dry = np.clip(1.25 - np.abs(lat - 24) / 14, 0, 1) * 0.8 + (n - 0.5) * 0.9
    dry = np.clip(dry, 0, 1)[..., None]
    white = np.clip((lat - 62 + (n - 0.5) * 16) / 8, 0, 1)[..., None]
    ground = (green * (1 - dry) + ochre * dry) * (1 - white) + ice * white
    sea = np.array([46, 92, 108.]) * (0.88 + 0.26 * n[..., None])
    shore = np.asarray(mask.filter(ImageFilter.GaussianBlur(9)), np.float32)[..., None] / 255
    sea = sea * (1 - 0.35 * shore) + np.array([120, 160, 160.]) * 0.35 * shore
    img = Image.fromarray(np.clip(ground * m + sea * (1 - m), 0, 255).astype(np.uint8))
    edge = Image.fromarray((np.clip(np.asarray(mask.filter(ImageFilter.FIND_EDGES), np.float32) * 1.2, 0, 255)).astype(np.uint8))
    img.paste((70, 56, 38), mask=edge.point(lambda v: int(v * 0.6)))
    d = ImageDraw.Draw(img, "RGBA")
    for lon in range(0, 360, 15):
        d.line([(lon / 360 * w, 0), (lon / 360 * w, h)], fill=(40, 34, 26, 46), width=2)
    for la in range(-75, 90, 15):
        y = (90 - la) / 180 * h
        d.line([(0, y), (w, y)], fill=(40, 34, 26, 90 if la == 0 else 46), width=3 if la == 0 else 2)
    img.save(out / "globe.png")


def clock(fonts, out):
    s = 1024
    c = s / 2
    rng = np.random.default_rng(3)
    base = np.array([238, 230, 208.]) * (0.975 + 0.05 * soft_noise(rng, s, s, 6)[..., None])
    img = Image.fromarray(np.clip(base, 0, 255).astype(np.uint8))
    d = ImageDraw.Draw(img)
    ink = (34, 28, 24)
    d.ellipse([c - 470, c - 470, c + 470, c + 470], outline=ink, width=5)
    d.ellipse([c - 428, c - 428, c + 428, c + 428], outline=ink, width=4)
    for i in range(60):
        a = i * math.pi / 30
        r = 433 if i % 5 else 428
        d.line([(c + math.sin(a) * r, c - math.cos(a) * r), (c + math.sin(a) * 468, c - math.cos(a) * 468)], fill=ink, width=16 if i % 5 == 0 else 6)
    font = ImageFont.truetype(str(fonts), 132)
    for i, t in enumerate(["XII", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI"]):
        tile = Image.new("L", (420, 220), 0)
        ImageDraw.Draw(tile).text((210, 110), t, fill=255, font=font, anchor="mm")
        tile = tile.resize((300, 220), Image.LANCZOS).rotate(-i * 30, expand=True, resample=Image.BICUBIC)
        a = i * math.pi / 6
        x, y = c + math.sin(a) * 338, c - math.cos(a) * 338
        img.paste(ink, (int(x - tile.width / 2), int(y - tile.height / 2)), tile)
    img.save(out / "clock.png")


def print_in_frame(out):
    """A willow twig, pressed and mounted: the plant of the wallpaper, from nature."""
    w, h = 720, 960
    rng, nr = random.Random(1887), np.random.default_rng(5)
    paper = np.array([232, 222, 198.]) * (0.95 + 0.09 * soft_noise(nr, w, h, 5)[..., None]) + nr.normal(0, 2.4, (h, w, 1))
    img = Image.fromarray(np.clip(paper, 0, 255).astype(np.uint8)).convert("RGBA")
    leaves = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(leaves)
    path = [(w * 0.50 + 70 * math.sin(t * 2.3) - 40 * t, h * 0.90 - t * h * 0.78) for t in np.linspace(0, 1, 60)]
    for i in range(6, 58, 4):
        x, y = path[i]
        side = 1 if (i // 4) % 2 else -1
        a = -math.pi / 2 + side * rng.uniform(0.55, 1.0)
        L, W = rng.uniform(150, 215) * (1 - 0.35 * i / 60), rng.uniform(15, 22)
        tone = rng.choice([(96, 104, 58), (112, 116, 66), (84, 92, 54), (132, 120, 70)])
        left, right, rib = [], [], []
        for k in range(25):
            t = k / 24
            half = W * math.sin(math.pi * t ** 0.85) * (1 - 0.3 * t)
            px, py = t * L, side * 26 * t * t
            for s2, to in ((1, left), (-1, right)):
                q = py + s2 * half
                to.append((x + px * math.cos(a) - q * math.sin(a), y + px * math.sin(a) + q * math.cos(a)))
            rib.append((x + px * math.cos(a) - py * math.sin(a), y + px * math.sin(a) + py * math.cos(a)))
        d.polygon(left + right[::-1], fill=tone + (255,))
        d.line(rib, fill=(168, 160, 106, 255), width=3)
        for k in range(4, 21, 2):
            for edge in (left, right):
                d.line([rib[k], edge[min(24, k + 3)]], fill=(150, 146, 92, 90), width=1)
    d.line(path, fill=(92, 62, 38, 255), width=8, joint="curve")
    shadow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    shadow.putalpha(leaves.getchannel("A").point(lambda v: int(v * 0.4)))
    img.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(5)), (5, 7))
    img.alpha_composite(leaves)
    img.convert("RGB").save(out / "print.png")


def screen(mono, out):
    """What the old terminal shows: phosphor on black, with lines, bloom and a waiting prompt."""
    w, h = 960, 720
    img = Image.new("L", (w, h), 0)
    d = ImageDraw.Draw(img)
    font = ImageFont.truetype(str(mono), 74)
    for i, line in enumerate(["$ ls /shelf", "books  candle  cat", "globe  mug  willow", "$ uptime", "up 1887 pages", "$"]):
        d.text((70, 62 + i * 98), line, fill=235, font=font)
    sharp = np.asarray(img, np.float32) / 255
    bloom = np.asarray(img.filter(ImageFilter.GaussianBlur(7)), np.float32) / 255
    far = np.asarray(img.filter(ImageFilter.GaussianBlur(40)), np.float32) / 255
    y, x = np.mgrid[0:h, 0:w]
    v = (sharp * 0.95 + bloom * 0.75 + far * 0.5 + 0.045) * (0.80 + 0.20 * np.cos(2 * np.pi * y / 6))
    v *= 1 - 0.45 * (((x / w - 0.5) * 2) ** 2 + ((y / h - 0.5) * 2) ** 2) / 2
    Image.fromarray((np.clip(v[..., None] * np.array([0.34, 1.0, 0.46]), 0, 1) * 255).astype(np.uint8)).save(out / "screen.png")


def page(fonts, out):
    """A page of a book, close enough to see that it is one: the crane is folded from it."""
    s = 1024
    r = random.Random(3)
    rng = np.random.default_rng(9)
    paper = np.array([236, 226, 202.]) * (0.965 + 0.06 * soft_noise(rng, s, s, 8)[..., None])
    img = Image.fromarray(np.clip(paper, 0, 255).astype(np.uint8))
    d = ImageDraw.Draw(img)
    for row in range(34):
        x, y = 40, 24 + row * 30
        while x < s - 60:
            L = r.choice((16, 24, 34, 46, 60, 74))
            if x + L > s - 40:
                break
            for k in range(0, L, 9):
                d.rounded_rectangle([x + k, y + r.choice((0, 0, -5)), x + k + 6, y + 11], 2, fill=(74, 64, 54))
            x += L + 13
    img.filter(ImageFilter.GaussianBlur(0.8)).save(out / "page.png")


def label(font, out):
    img = Image.new("RGB", (480, 240), (232, 221, 192))
    ImageDraw.Draw(img).text((240, 118), "A 1", fill=(44, 34, 28), font=ImageFont.truetype(str(font), 150), anchor="mm")
    img.save(out / "label.png")


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--land", required=True)
    p.add_argument("--font", required=True)
    p.add_argument("--mono", required=True, help="a monospaced font for the terminal, for example DejaVu Sans Mono")
    p.add_argument("--out", required=True)
    a = p.parse_args()
    o = Path(a.out)
    o.mkdir(parents=True, exist_ok=True)
    globe(a.land, o)
    clock(a.font, o)
    print_in_frame(o)
    screen(a.mono, o)
    page(a.font, o)
    label(a.font, o)
    print("pictures done")
