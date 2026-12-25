#!/usr/bin/env python3
"""The wood of the bookcase, sawn out of a tree that exists as a formula.

    python3 tools/render/make_normals.py --out /some/folder      (writes these maps too)

A trunk is rings around a wandering heart. Every board, face and side panel is a cut through
that trunk at another place, so the arches, the fine lines and the pores fall where they do in
real timber, and no two boards look the same. The maps hold colour as a factor (the mean is
0.86), the clients multiply them with the wood colour of the theme. 1 dp is 1.45 mm, 3 pixels
are 1 dp, and along the grain every map closes without a seam after 683 dp.

  timber-boards   six front edges, 16 dp high each, one above the other
  timber-faces    three top faces, 64 dp deep each
  timber-panels   two upright sides, 32 dp wide each, side by side, grain upwards
"""

import numpy as np

L = 2048
CM = 0.145 / 3          # one pixel in centimetres


def smooth(rng, h, along, across, w=None):
    """Noise that closes along the grain; along and across in pixels."""
    w = w or L
    pad = h + int(across * 4) + 8
    fx, fy = np.fft.fftfreq(w), np.fft.fftfreq(pad)
    f = np.exp(-2 * np.pi ** 2 * ((fx[None, :] * along) ** 2 + (fy[:, None] * across) ** 2))
    n = np.real(np.fft.ifft2(np.fft.fft2(rng.normal(size=(pad, w))) * f))[:h]
    return (n - n.mean()) / (n.std() + 1e-9)


def cut(seed, h, start, depth, tilt, ring=0.23):
    """One sawn surface: `start` and `depth` say how far the heart lies beside and below it, in cm."""
    rng = np.random.default_rng(seed)
    y = np.arange(h)[:, None] * CM
    x = np.arange(L)[None, :] / L * 2 * np.pi
    ph = rng.uniform(0, 6.28, 6)
    # The heart wanders along the trunk: this is what draws the arches.
    wander = depth * 0.30 * np.sin(x + ph[0]) + depth * 0.16 * np.sin(2 * x + ph[1]) + 0.10 * np.sin(5 * x + ph[2])
    side = start + tilt * np.sin(x + ph[3]) + 0.35 * np.sin(3 * x + ph[4])
    r = np.sqrt((y - side) ** 2 + (depth + wander) ** 2)
    r = r + 0.050 * smooth(rng, h, 300, 26) + 0.012 * smooth(rng, h, 60, 7)
    # Good years and bad years: rings of uneven width.
    t = np.linspace(0, 60, 4000)
    years = np.interp(r, t, t / ring + 0.9 * np.sin(t * 1.7 + ph[5]) + 0.6 * np.sin(t * 4.3 + 1) + 0.25 * np.sin(t * 9.1))
    p = years - np.floor(years)
    late = np.clip(p, 0, 1) ** 2.6 * np.clip((1.0 - p) / 0.07, 0, 1)      # slowly darker, then a sharp new spring
    spring = np.clip(1 - p / 0.30, 0, 1)
    fibre = smooth(rng, h, 420, 0.9) * 0.6 + smooth(rng, h, 130, 0.7) * 0.4
    dash = np.clip(smooth(rng, h, 30, 0.62) - 0.80, 0, None) * (0.25 + 0.75 * spring)      # pores, open in spring wood
    figure = smooth(rng, h, 34, 60)                                       # a soft shimmer across the grain
    tone = smooth(rng, h, 700, 90)
    dark = 0.34 * late + 0.068 * fibre + 0.46 * dash + 0.018 * figure + 0.026 * tone
    # Pores are little grooves: a bright lower lip.
    lip = np.roll(dash, 1, 0) * 0.10
    k = np.clip(dark, -0.2, 0.9)[..., None]
    light, deep = np.array([1.0, 0.985, 0.955]), np.array([0.44, 0.315, 0.225])
    c = light * (1 - k) + deep * k + lip[..., None]
    # The relief: open pores and fibres are grooves, late wood is harder and stands up a little.
    relief = 0.50 * late - 1.0 * dash - 0.13 * fibre
    return c, relief


SHEETS = (
    ("timber-boards", ((11, 48, 1.6, 2.2, 1.2), (12, 48, -2.4, 4.0, 1.0), (13, 48, 0.8, 1.2, 0.9), (14, 48, 5.0, 1.0, 1.4), (15, 48, 1.0, 5.5, 2.2), (16, 48, -1.0, 1.6, 1.5)), False),
    ("timber-faces", ((21, 192, 4.4, 1.7, 1.6), (22, 192, 2.2, 2.6, 2.2), (23, 192, 7.5, 1.2, 2.0)), False),
    ("timber-panels", ((31, 96, 2.0, 1.5, 1.1), (32, 96, 1.2, 2.4, 1.6)), True),
)


def done(c):
    return np.clip(c / c.mean() * 0.86, 0, 1)
