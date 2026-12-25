#!/usr/bin/env python3
"""Paints the wood grain of the bookcase as a grey map that tiles without seams.

The picture holds brightness only. The app and the website multiply it with the wood colour
of the theme, so one picture serves every theme. The grain runs from left to right; for the
upright sides of the bookcase it is turned by 90 degrees.

    python3 tools/wallpaper/make_wood.py
    python3 tools/wallpaper/make_wood.py --out /some/folder --preview

Made from a fixed seed, so anybody can rebuild the exact same file. Needs numpy and Pillow.
"""

import argparse
from pathlib import Path

import numpy as np
from PIL import Image

W, H = 1024, 512
SEED = 1901
RINGS = 9            # growth rings across the height of one tile (a whole number, so it tiles)

ROOT = Path(__file__).resolve().parents[2]
OUT_APP = ROOT / "app/src/main/res/drawable-nodpi"
OUT_WEB = ROOT / "web/public/shelf"


def periodic_noise(rng, along, across):
    """Smooth noise that repeats exactly at the tile edges (made in the frequency domain).

    along and across are how far it stays alike, in pixels, along and across the grain."""
    fx = np.fft.fftfreq(W)[None, :]
    fy = np.fft.fftfreq(H)[:, None]
    filt = np.exp(-2 * np.pi ** 2 * ((fx * along) ** 2 + (fy * across) ** 2))
    spec = (rng.normal(size=(H, W)) + 1j * rng.normal(size=(H, W))) * filt
    n = np.real(np.fft.ifft2(spec))
    return (n - n.mean()) / (n.std() + 1e-9)


def paint():
    rng = np.random.default_rng(SEED)
    y = np.arange(H, dtype=np.float64)[:, None] / H
    # The rings wander slowly along the board and a little more on a small scale.
    warp = 0.55 * periodic_noise(rng, 420, 160) + 0.12 * periodic_noise(rng, 90, 30)
    t = y * RINGS + warp
    phase = t - np.floor(t)
    # Within a ring the wood darkens slowly, then a narrow late-wood line, then light again.
    late = np.exp(-(((phase - 0.82) / 0.06) ** 2))
    fibres = periodic_noise(rng, 260, 1.4)
    fine = periodic_noise(rng, 40, 0.9)
    pores = np.clip(periodic_noise(rng, 10, 1.1) - 1.8, 0, None)
    tone = periodic_noise(rng, 380, 260)
    lum = (0.90 - 0.05 * phase - 0.09 * late - 0.022 * fibres - 0.012 * fine
           - 0.05 * pores - 0.025 * tone)
    lum = np.clip(lum, 0, 1)
    return Image.fromarray((lum * 255).round().astype(np.uint8), "L")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--preview", action="store_true", help="also write a tinted 2x2 preview")
    parser.add_argument("--out", help="write everything into this folder instead of the app and the website")
    args = parser.parse_args()
    out_app = Path(args.out) if args.out else OUT_APP
    out_web = Path(args.out) if args.out else OUT_WEB
    out_app.mkdir(parents=True, exist_ok=True)
    out_web.mkdir(parents=True, exist_ok=True)
    grain = paint()
    grain.save(out_app / "shelf_wood_grain.webp", "WEBP", quality=86, method=6)
    grain.save(out_web / "wood-grain.webp", "WEBP", quality=86, method=6)
    if args.preview:
        big = Image.new("L", (W * 2, H * 2))
        for dx in (0, W):
            for dy in (0, H):
                big.paste(grain, (dx, dy))
        arr = np.asarray(big, dtype=np.float32)[..., None] / 255.0
        for name, colour in {"oak": (196, 150, 98), "walnut": (120, 78, 48)}.items():
            tinted = (arr * np.array(colour, dtype=np.float32)).astype(np.uint8)
            Image.fromarray(tinted, "RGB").resize((W, H), Image.LANCZOS).save((Path(args.out) if args.out else Path(__file__).parent) / f"preview-wood-{name}.png")
    print("wood done")


if __name__ == "__main__":
    main()
