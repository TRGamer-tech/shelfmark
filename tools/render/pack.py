#!/usr/bin/env python3
"""Packs the rendered pictures for the app and the website.

    python3 tools/render/pack.py --renders final --tiles tiles --app DIR --web DIR

Writes orn_<name>_<pass>.webp and light maps for the app, the same pictures under
orn/<name>-<pass>.webp for the website, and ornaments.json with the size of every picture
and the points the clients need (flame, bulb, steam, the middle of the dial), in dp.
"""

import argparse
import json
from pathlib import Path

import numpy as np
from PIL import Image

p = argparse.ArgumentParser()
for a in ("renders", "tiles", "app", "web"):
    p.add_argument("--" + a, required=True)
a = p.parse_args()
src, tiles, app, web = Path(a.renders), Path(a.tiles), Path(a.app), Path(a.web)
app.mkdir(parents=True, exist_ok=True)
(web / "orn").mkdir(parents=True, exist_ok=True)
index, total = {}, 0
for f in sorted(src.glob("*.json")):
    name, info = f.stem, json.loads(f.read_text())
    room = Image.open(src / f"{name}-room.png").convert("RGBA")
    # One frame for all passes: what the object covers, plus a pixel.
    alpha = np.asarray(room)[..., 3]
    ys, xs = np.where(alpha > 6)
    d = info["density"]
    x0, x1 = max(0, xs.min() - 2), min(room.width, xs.max() + 3)
    y0, y1 = max(0, ys.min() - 2), min(room.height, ys.max() + 3)
    for which in info["passes"]:
        im = Image.open(src / f"{name}-{which}.png").convert("RGBA").crop((x0, y0, x1, y1))
        for out in (app / f"orn_{name}_{which}.webp", web / "orn" / f"{name}-{which}.webp"):
            im.save(out, "WEBP", quality=84 if which == "room" else 76, method=6, alpha_quality=90)
        total += (app / f"orn_{name}_{which}.webp").stat().st_size
    m = info["margin"]
    entry = dict(box=[info["width"], info["height"]], at=[round(x0 / d - m, 2), round(y0 / d - m, 2)], size=[round((x1 - x0) / d, 2), round((y1 - y0) / d, 2)], passes=info["passes"])
    for key in ("flame", "bulb", "steam", "marks"):
        if key in info:
            entry[key] = info[key]
    index[name] = entry
# Colour maps as they are; normal maps without loss, because every pixel is a direction. Wood and
# wall need them only as fine as the light pictures are, so those are halved.
def keep(name, im, **how):
    global total
    for out in (app / f"shelf_{name.replace('-', '_')}.webp", web / f"{name}.webp"):
        im.save(out, "WEBP", method=6, **how)
    total += (web / f"{name}.webp").stat().st_size


for name in ("spine-cloth", "spine-leather", "spine-paper", "timber-boards", "timber-faces", "timber-panels", "flame"):
    keep(name, Image.open(tiles / f"{name}.png"), quality=86)
for name in ("spine-cloth", "spine-leather", "spine-paper"):
    keep(name + "-normal", Image.open(tiles / f"{name}-normal.png").convert("RGB"), lossless=True)
for name in ("timber-boards", "timber-faces", "timber-panels", "wall"):
    im = Image.open(tiles / f"{name}-normal.png").convert("RGB")
    keep(name + "-normal", im.resize((im.width // 2, im.height // 2), Image.BOX), quality=60, lossless=True)
(web / "orn" / "ornaments.json").write_text(json.dumps(index, indent=2) + "\n")
print(len(index), "ornaments,", total // 1000, "KB")
