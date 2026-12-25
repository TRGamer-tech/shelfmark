#!/usr/bin/env python3
"""Normal maps: which way every point of a surface faces, and how much it shines.

    python3 tools/render/make_normals.py --out /some/folder

Red and green hold the lean of the surface to the right and downwards (128 is flat), blue holds
the shine (0 dull, 255 like polished metal). They belong to the colour maps of the same name and
have the same size and place, so the light that falls on a surface finds its grain, its weave,
its creases. The colour maps carry the same relief already lit by the room, from the upper left.
"""

import argparse
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

sys.path.insert(0, str(Path(__file__).resolve().parent))
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "wallpaper"))

import make_spines as spines
import make_timber as timber
import make_wall as wall


def pack(height, strength, shine, wrap=(True, True)):
    """From a height map to the packed picture. strength: how steep one unit of height per pixel is."""
    def slope(a, axis, closed):
        d = (np.roll(a, -1, axis) - np.roll(a, 1, axis)) / 2
        if not closed:
            edge = [slice(None)] * 2
            for i in (0, -1):
                edge[axis] = i
                d[tuple(edge)] = 0
        return d
    nx, ny = -slope(height, 1, wrap[1]) * strength, -slope(height, 0, wrap[0]) * strength
    n = np.sqrt(nx * nx + ny * ny + 1)
    out = np.stack([nx / n * 0.5 + 0.5, ny / n * 0.5 + 0.5, np.broadcast_to(shine, height.shape)], -1)
    return np.clip(out, 0, 1)


def save(a, path):
    Image.fromarray((a * 255).round().astype(np.uint8)).save(path)


def lit(n, amount=1.0):
    """The room's light on a relief, as a factor around 1."""
    x, y = n[..., 0] * 2 - 1, n[..., 1] * 2 - 1
    z = np.sqrt(np.clip(1 - x * x - y * y, 0, 1))
    l = np.array([-0.50, -0.62, 0.60])
    s = (x * l[0] + y * l[1] + z * l[2]) / l[2]
    return 1 + (s - 1) * amount


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--out", required=True)
    o = Path(p.parse_args().out)
    o.mkdir(parents=True, exist_ok=True)

    save(pack(spines.cloth_height(), 0.62, 0.10), o / "spine-cloth-normal.png")
    h, crease = spines.leather_height()
    save(pack(h, 1.05, 0.42 - 0.25 * crease), o / "spine-leather-normal.png")
    save(pack(spines.paper_height(), 0.22, 0.34), o / "spine-paper-normal.png")

    # Timber: pores and fibres are grooves, late wood stands up a little, varnish shines on top.
    for name, cuts, turn in timber.SHEETS:
        colour, normal = [], []
        for args in cuts:
            c, relief = timber.cut(*args)
            n = pack(relief, 1.0, np.clip(0.36 + 0.10 * relief, 0.1, 0.6), wrap=(False, True))
            c = timber.done(c) * lit(n, 0.30)[..., None]
            colour.append(np.rot90(np.clip(c, 0, 1)) if turn else np.clip(c, 0, 1))
            if turn:
                # Turned upwards with the picture: what leaned right now leans up.
                r = np.rot90(n).copy()
                r[..., 0], r[..., 1] = np.rot90(n)[..., 1], 1 - np.rot90(n)[..., 0]
                n = r
            normal.append(n)
        axis = 1 if turn else 0
        save(np.concatenate(colour, axis), o / f"{name}.png")
        save(np.concatenate(normal, axis), o / f"{name}-normal.png")

    # Wallpaper: the leaves are embossed. One map for all ten colours, the drawing is the same.
    front, behind = wall.relief()
    def soft(a, r):
        im = Image.fromarray((np.tile(a, (3, 3)) * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(r))
        k = a.shape[0]
        return np.asarray(im, np.float64)[k:2 * k, k:2 * k] / 255
    f = np.fft.fftfreq(1024)
    rng = np.random.default_rng(4)
    grain = np.real(np.fft.ifft2(np.fft.fft2(rng.normal(size=(1024, 1024))) * np.exp(-2 * np.pi ** 2 * 1.5 ** 2 * (f[None] ** 2 + f[:, None] ** 2))))
    height = 2.2 * soft(front, 2.6) + 1.2 * soft(front, 1.0) + 1.0 * soft(behind, 3.0) + 0.15 * grain / grain.std()
    save(pack(height, 0.85, 0.10 + 0.12 * soft(front, 1.0)), o / "wall-normal.png")
    print("normals done")
