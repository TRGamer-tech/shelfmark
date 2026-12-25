#!/usr/bin/env python3
"""The surface of the book spines, as grey maps that tile without seams.

    python3 tools/render/make_spines.py --out /some/folder

Each map holds only how light or dark the surface is, so the clients multiply it with the
colour of the book. The relief is real: a height map lit from the upper left. 64 dp per tile.
"""

import argparse
from pathlib import Path

import numpy as np
from PIL import Image

N = 256
rng = np.random.default_rng(1887)


def noise(along, across, seed=None):
    r = rng if seed is None else np.random.default_rng(seed)
    f = np.fft.fftfreq(N)
    filt = np.exp(-2 * np.pi ** 2 * ((f[None, :] * across) ** 2 + (f[:, None] * along) ** 2))
    n = np.real(np.fft.ifft2(np.fft.fft2(r.normal(size=(N, N))) * filt))
    return (n - n.mean()) / n.std()


def lit(height, depth, mean, contrast=1.0):
    """Lights a relief from the upper left; the mean brightness is given, so colours stay true."""
    dx = (np.roll(height, -1, 1) - np.roll(height, 1, 1)) * depth
    dy = (np.roll(height, -1, 0) - np.roll(height, 1, 0)) * depth
    n = np.stack([-dx, -dy, np.ones_like(dx)], -1)
    n /= np.linalg.norm(n, axis=-1, keepdims=True)
    l = np.array([-0.55, -0.62, 0.56])
    s = np.clip(n @ (l / np.linalg.norm(l)), 0, 1)
    s = (s / s.mean() - 1) * contrast + 1
    return s * mean


def cloth_height():
    """Book cloth: a plain weave, one thread over, one under, no two threads alike."""
    y, x = np.mgrid[0:N, 0:N]
    pitch = 4
    warp_w, weft_w = noise(90, 1.2, 1) * 0.10, noise(1.2, 90, 2) * 0.10
    a = np.sin(np.pi * x / pitch) ** 2 * (1 + warp_w)
    b = np.sin(np.pi * y / pitch) ** 2 * (1 + weft_w)
    over = ((x // pitch + y // pitch) % 2).astype(float)
    h = a * (0.55 + 0.45 * over) + b * (1.0 - 0.45 * over)
    slub = np.clip(noise(1.0, 26, 3) - 1.5, 0, 2) + np.clip(noise(26, 1.0, 4) - 1.6, 0, 2)
    return h + 0.25 * slub


def cloth():
    return lit(cloth_height(), 0.42, 0.90, 0.62) * (1 + 0.030 * noise(30, 30, 5))


def leather_height():
    """Leather: small swellings between fine creases, darker in the creases, rubbed in places."""
    ridge = np.minimum(np.abs(noise(4.2, 4.2, 11)), np.abs(noise(5.4, 4.6, 12)))
    pores = np.clip(noise(1.1, 1.1, 13) - 1.7, 0, None)
    h = np.minimum(ridge, 0.55) / 0.55
    h = h ** 0.6 - 0.35 * pores
    return h, np.clip(1 - ridge / 0.10, 0, 1)


def leather():
    h, crease = leather_height()
    m = lit(h, 0.85, 0.90, 0.75) * (1 - 0.16 * crease)
    return m * (1 + 0.055 * noise(46, 40, 14))


def paper_height():
    """The laminated card of a paperback: almost flat, a little cloudy."""
    return noise(2.2, 2.2, 21) * 0.25 + noise(9, 9, 22) * 0.5


def paper():
    m = lit(paper_height(), 0.10, 0.955, 0.8)
    speck = np.clip(noise(0.8, 0.8, 23) - 3.0, 0, None)
    return m * (1 + 0.012 * noise(34, 34, 24)) + 0.12 * speck


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--out", required=True)
    o = Path(p.parse_args().out)
    o.mkdir(parents=True, exist_ok=True)
    for name, make in (("cloth", cloth), ("leather", leather), ("paper", paper)):
        Image.fromarray(np.clip(make() * 255, 0, 255).round().astype(np.uint8), "L").save(o / f"spine-{name}.png")
    print("spines done")
