#!/usr/bin/env python3
"""Papers and ink for the pages: grey pictures that the clients multiply with a colour.

    python3 tools/render/papers.py --out /some/folder

  paper-fine    fibres, a surface that is not quite flat; for cards and slips. 360 by 400 dp, 2 pixels per dp
  paper-book    the same with the back of the page shining through, a line every 25 dp
  paper-rough   the brown card that pockets are folded from
  ink           where a rubber stamp leaves ink (white) and where it does not, 128 by 128 dp

All of them close on every side.
"""

import argparse
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

FONT = Path(__file__).resolve().parent.parent.parent / "app/src/main/res/font/lato_regular.ttf"
W, H = 720, 800
rng = np.random.default_rng(5)


def field(w, h, across, down=None):
    """Noise as coarse as this many pixels, closed on every side."""
    down = down or across
    fx, fy = np.fft.fftfreq(w), np.fft.fftfreq(h)
    f = np.exp(-2 * np.pi ** 2 * ((fx[None] * across) ** 2 + (fy[:, None] * down) ** 2))
    n = np.real(np.fft.ifft2(np.fft.fft2(rng.normal(size=(h, w))) * f))
    return (n - n.mean()) / n.std()


def fibres(count, dark):
    im = Image.new("L", (W * 2, H * 2), 0)
    d = ImageDraw.Draw(im)
    for _ in range(count):
        x, y, a = rng.uniform(0, W * 2), rng.uniform(0, H * 2), rng.uniform(0, 6.28)
        pts = [(x, y)]
        for _ in range(7):
            a += rng.normal() * 0.35
            x, y = x + 5 * np.cos(a), y + 5 * np.sin(a)
            pts.append((x, y))
        shade = int(rng.uniform(60, 255))
        for ox in (-W * 2, 0, W * 2):
            for oy in (-H * 2, 0, H * 2):
                d.line([(p[0] + ox, p[1] + oy) for p in pts], fill=shade, width=1)
    return np.asarray(im.resize((W, H), Image.LANCZOS), float) / 255 * dark


def paper(cloud, grain, fibre, through=0.0):
    c = 1 + cloud * field(W, H, 60) + cloud * 0.6 * field(W, H, 17) + grain * field(W, H, 0.7) + grain * 0.8 * field(W, H, 1.4) - fibres(700, fibre)
    gy, gx = np.gradient(field(W, H, 3.4))
    c -= (gx + gy) * 0.020
    if through:
        font = ImageFont.truetype(str(FONT), 29)
        im = Image.new("L", (W, H), 0)
        d = ImageDraw.Draw(im)
        words = "und nie die von mit der im den noch so war als er sie wie da es zu auf an ein man nun ihr was".split()
        for i in range(H // 50):
            line = ""
            while font.getlength(line) < W - 100:
                line += rng.choice(words) + " "
            d.text((54, i * 50 + 8), line, 255, font)
        c -= np.asarray(im.transpose(Image.FLIP_LEFT_RIGHT).filter(ImageFilter.GaussianBlur(1.1)), float) / 255 * through
    return np.clip(c / 1.045 * 255, 0, 255).astype(np.uint8)


def ink(n=256):
    """Thin in places, missing in a few, worn at the finest grain."""
    patches = field(n, n, 7.5) * 0.7 + field(n, n, 3.0) * 0.5
    grain = field(n, n, 0.8)
    a = np.clip(1.32 + 0.62 * patches, 0, 1) * np.clip(1.25 + 0.42 * grain, 0.25, 1)
    return (np.clip(a, 0, 1) * 255).astype(np.uint8)


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--out", required=True)
    out = Path(p.parse_args().out)
    out.mkdir(parents=True, exist_ok=True)
    Image.fromarray(paper(0.0060, 0.012, 0.055)).save(out / "paper-fine.png")
    Image.fromarray(paper(0.0050, 0.012, 0.050, 0.030)).save(out / "paper-book.png")
    Image.fromarray(paper(0.0120, 0.020, 0.110)).save(out / "paper-rough.png")
    Image.fromarray(ink()).save(out / "ink.png")


if __name__ == "__main__":
    main()
