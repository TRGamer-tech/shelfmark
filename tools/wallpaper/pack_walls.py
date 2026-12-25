#!/usr/bin/env python3
"""Packs what make_walls.py painted for the app and the website, with swatches and walls.json.

    python3 tools/wallpaper/pack_walls.py --painted DIR --willow app/src/main/res/drawable-nodpi --app DIR --web DIR
"""

import argparse
import json
from pathlib import Path

from PIL import Image

COLOURS = {"sage": True, "rose": True, "sky": True, "sand": True, "lavender": True, "forest": False, "midnight": False, "plum": False, "cocoa": False, "charcoal": False}
PAPERS = ["willow", "marble", "stripes", "forest_floor"]
OTHERS = {"panelling_oak": True, "panelling_walnut": False, "brick": False, "brick_white": True, "cubes": False, "pages": True, "night_sky": False}

p = argparse.ArgumentParser()
for a in ("painted", "willow", "app", "web"):
    p.add_argument("--" + a, required=True)
a = p.parse_args()
src, app, web = Path(a.painted), Path(a.app), Path(a.web)
total = 0


def keep(im, name, **how):
    global total
    for out in (app / f"shelf_{name.replace('-', '_')}.webp", web / f"{name}.webp"):
        im.save(out, "WEBP", method=6, **how)
    total += (web / f"{name}.webp").stat().st_size


def swatch(im, name):
    n = 520 if im.width <= 1024 else 900
    keep(im.crop((180, 200, 180 + n, 200 + n)).resize((152, 152), Image.LANCZOS), name, quality=78)


walls = []
for kind in PAPERS:
    for c in COLOURS:
        if kind == "willow":
            swatch(Image.open(Path(a.willow) / f"shelf_wall_{c}.webp").convert("RGB"), f"swatch-willow-{c}")
            continue
        im = Image.open(src / f"{kind}-{c}.png").convert("RGB")
        keep(im, f"wall-{kind}-{c}", quality=80)
        swatch(im, f"swatch-{kind}-{c}")
    if kind != "willow":
        keep(Image.open(src / f"{kind}-normal.png").convert("RGB"), f"wall-{kind}-normal", lossless=True, quality=70)
    walls.append(dict(key=kind, paper=True, tile=320, open=False, picture="wall-{colour}.webp" if kind == "willow" else f"wall-{kind}-{{colour}}.webp", normal="wall-normal.webp" if kind == "willow" else f"wall-{kind}-normal.webp", swatch=f"swatch-{kind}-{{colour}}.webp"))
for kind, light in OTHERS.items():
    im = Image.open(src / f"{kind}.png").convert("RGB")
    keep(im, f"wall-{kind}", quality=82 if kind != "night_sky" else 88)
    swatch(im, f"swatch-{kind}")
    if kind != "night_sky":
        keep(Image.open(src / f"{kind}-normal.png").convert("RGB"), f"wall-{kind}-normal", lossless=True, quality=70)
    walls.append(dict(key=kind, paper=False, light=light, tile=640 if im.width > 1500 else 320, open=kind == "night_sky", picture=f"wall-{kind}.webp", normal=None if kind == "night_sky" else f"wall-{kind}-normal.webp", swatch=f"swatch-{kind}.webp"))
(web / "walls.json").write_text(json.dumps(dict(colours=[dict(key=k, light=v) for k, v in COLOURS.items()], walls=walls), indent=1) + "\n")
print(len(walls), "walls,", total // 1000, "KB")
