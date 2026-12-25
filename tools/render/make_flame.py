#!/usr/bin/env python3
"""The flame of the candle: a loop of 16 pictures, 24 by 44 dp each, light on black, 4 by 4.

    python3 tools/render/make_flame.py --out /some/folder

A candle flame is a thin shell of glowing soot: brightest a little above its middle, clear and
bluish at its foot, dark around the wick, and it leans and stretches a little all the time.
The loop closes: every movement is a sum of sines with whole numbers of turns.
"""

import argparse
from pathlib import Path

import numpy as np
from PIL import Image

W, H, FRAMES = 96, 176, 16


def frame(k):
    t = 2 * np.pi * k / FRAMES
    y, x = np.mgrid[0:H, 0:W].astype(float)
    x = (x + 0.5 - W / 2) / 48                          # -1..1 is 24 dp
    tall = 0.80 + 0.055 * np.sin(t) + 0.030 * np.sin(2 * t + 1.1) + 0.018 * np.sin(3 * t + 2.0)
    v = ((H - 14) - y) / (H - 14) / tall                # 0 at the foot, 1 at the tip
    vv = np.clip(v, 0, 1)
    sway = (0.075 * np.sin(t + 0.6) + 0.040 * np.sin(2 * t + 2.4)) * vv ** 1.8 + 0.018 * np.sin(6.5 * vv - 2 * t) * vv
    half = 0.72 * (vv + 0.02) ** 0.52 * (1 - vv) ** 0.86 + 1e-3
    half *= 1 + 0.05 * np.sin(5 * vv - t)
    d = np.abs(x - sway) / half
    inside = np.clip((1.06 - d) / 0.24, 0, 1) * (v > -0.01) * (v < 1)
    body = np.clip(1 - d ** 2.4, 0, 1)
    rise = np.clip((vv - 0.10) / 0.24, 0, 1) ** 1.3
    soot = rise * (0.40 + 0.60 * body) * (1 - 0.35 * np.clip((vv - 0.72) / 0.28, 0, 1))
    wick = np.exp(-(((x - sway) / 0.10) ** 2) - ((vv - 0.10) / 0.13) ** 2)
    soot *= 1 - 0.75 * wick
    shell = np.exp(-(((d - 0.93) / 0.12) ** 2))
    foot = np.exp(-((vv - 0.05) / 0.10) ** 2) * np.clip(1.1 - d, 0, 1)
    hot = np.stack([soot * 1.00, soot ** 1.25 * 0.82, soot ** 2.3 * 0.50], -1)
    rim = np.stack([shell * rise, shell * rise * 0.42, shell * rise * 0.07], -1) * 0.75
    blue = np.stack([foot * 0.06, foot * 0.17, foot * 0.62], -1)
    img = np.maximum(hot, rim) * inside[..., None] + blue
    return np.clip(img, 0, 1)


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--out", required=True)
    o = Path(p.parse_args().out)
    o.mkdir(parents=True, exist_ok=True)
    sheet = np.zeros((H * 4, W * 4, 3))
    for k in range(FRAMES):
        r, c = divmod(k, 4)
        sheet[r * H:(r + 1) * H, c * W:(c + 1) * W] = frame(k)
    Image.fromarray((sheet * 255).round().astype(np.uint8)).save(o / "flame.png")
    print("flame done")
