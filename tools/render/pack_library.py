#!/usr/bin/env python3
"""Puts the pieces of the pages into the app and the website, and beside them where one can write on them.

    python3 tools/render/library.py --out pieces
    python3 tools/render/papers.py --out pieces
    python3 tools/render/pack_library.py --from pieces

The app gets app/src/main/res/drawable-nodpi/lib_<name>_<day|night>.webp and ui/paper/Parts.kt, the website
web/public/library/<name>-<day|night>.webp and web/src/lib/parts.ts. The pictures are the same files. Needs Pillow
and numpy.
"""

import argparse
import json
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent.parent
APP = ROOT / "app/src/main/res/drawable-nodpi"
WEB = ROOT / "web/public/library"
KOTLIN = ROOT / "app/src/main/java/ch/schmidtbit/shelfmark/ui/paper/Parts.kt"
TS = ROOT / "web/src/lib/parts.ts"
# Only for wide windows, which the app does not have.
WIDE = ("cat2_top", "open2_")
# Pictures that repeat downwards and are larger than they need to be: 2 pixels per dp are enough.
SOFT = ("year_panel",)
# Shadows run out before the edge of the picture at these sides (top, bottom, left, right), or one would see where it ends.
FADING = {
    **dict.fromkeys(("holder", "knob", "leather", "marker", "press", "tack", "ribbon", "seal", "blind", "lying_shadow"), "tblr"),
    **dict.fromkeys(("open_top", "open2_top"), "tlr"), **dict.fromkeys(("open_body", "open2_body"), "lr"),
}
# The crown of the catalogue throws its shadow on the drawers below, not on the air beside them: half the width of the furniture, in dp.
CROWNS = {"cat_top": 174, "cat2_top": 334}
# Tiles have to be as bright at one end as at the other, or one sees where they begin anew: up and down, and across.
LEVEL = {"desk": "yx", "year_panel": "y", "side_left": "y", "side_right": "y"}
# White pieces that the clients multiply with a colour: they need to know how bright the piece is itself.
TINTED = ("lying_", "leather", "ribbon")


def relief(im):
    """Paper pressed without foil, as shadow and shine alone: black and white that lie on any paper."""
    a = np.asarray(im.convert("RGBA"), float) / 255
    grey = a[..., :3].mean(-1)
    solid = a[..., 3] > 0.98
    # The paper around the pressed figure is what counts as untouched.
    g = np.clip(grey / np.median(grey[solid]) * 0.5, 0, 1)
    out = np.zeros_like(a)
    dark = np.clip(1 - 2 * g, 0, 1)
    light = np.clip(2 * g - 1, 0, 1)
    out[..., :3] = (light > dark)[..., None]
    out[..., 3] = np.where(solid, np.maximum(dark, light) * 1.1, a[..., 3] * (1 - grey))
    return Image.fromarray((np.clip(out, 0, 1) * 255).astype(np.uint8), "RGBA")


def tidy(im, name, dp):
    """Shadows end softly, and furniture that goes on in the next piece is solid up to its edge. [dp] is how many pixels one is."""
    if im.mode != "RGBA":
        return im
    p = np.asarray(im).astype(float)
    a = p[..., 3] / 255
    h, w = a.shape
    sides = FADING.get(name, "")
    if sides:
        x, y = np.arange(w)[None], np.arange(h)[:, None]
        near = np.ones_like(a)
        for side, away in (("l", x), ("r", w - 1 - x), ("t", y), ("b", h - 1 - y)):
            if side in sides:
                t = np.clip(away / (4 * dp), 0, 1)
                near = near * t * t * (3 - 2 * t)
        # Black pixels are shadow, everything else belongs to the thing itself.
        dark = p[..., :3].max(-1) < 8
        a = np.where(dark & (a < 0.98), np.clip(a - 0.02, 0, 1) / 0.98 * near, a)
    crown = next((v for k, v in CROWNS.items() if name.startswith(k)), None)
    if crown:
        beside = np.abs(np.arange(w) - (w - 1) / 2)[None] > crown * dp
        dark = p[..., :3].max(-1) < 8
        a = np.where(dark & beside, 0, np.where(dark & (a < 0.98), np.clip(a - 0.02, 0, 1) / 0.98, a))
    p[..., 3] = np.round(a * 255)
    if not sides:
        # The last line of pixels is often only half covered.
        for edge, inner in ((np.s_[0, :], np.s_[1, :]), (np.s_[-1, :], np.s_[-2, :]), (np.s_[:, 0], np.s_[:, 1]), (np.s_[:, -1], np.s_[:, -2])):
            line, next_to = p[edge], p[inner]
            half = (line[..., 3] > 170) & (next_to[..., 3] > 250)
            line[half] = next_to[half]
    return Image.fromarray(p.astype(np.uint8), "RGBA")


def level(im, axes):
    p = np.asarray(im).astype(float)
    for axis in axes:
        c = np.moveaxis(p, 0 if axis == "y" else 1, 0)
        n = len(c)
        band = n // 16
        solid = c[..., 3] > 250 if c.shape[-1] == 4 else np.ones(c.shape[:2], bool)
        first, last = (c[part][..., :3][solid[part]].mean() for part in (np.s_[:band], np.s_[-band:]))
        ramp = np.linspace((first + last) / 2 / first, (first + last) / 2 / last, n)
        c[..., :3] *= ramp[:, None, None]
    return Image.fromarray(np.clip(p, 0, 255).round().astype(np.uint8), im.mode)


def from_above(im):
    """The light in a compartment comes from above and gets less on its way down, also because a book stands in it."""
    p = np.asarray(im.convert("RGB")).astype(float)
    t = np.clip((np.linspace(0, 1, len(p)) - 0.12) / 0.80, 0, 1)
    return Image.fromarray((p * (1 - 0.58 * t * t * (3 - 2 * t))[:, None, None]).round().astype(np.uint8), "RGB")


def halved(im, scale):
    """Smaller, and still closed at its upper and lower edge."""
    pad = im.height // 8
    tall = Image.new(im.mode, (im.width, im.height + 2 * pad))
    for dy in (-im.height, 0, im.height):
        tall.paste(im, (0, pad + dy))
    small = tall.resize((round(im.width * scale), round(tall.height * scale)), Image.LANCZOS)
    top = round(pad * scale)
    return small.crop((0, top, small.width, top + round(im.height * scale)))


def mean(im):
    a = np.asarray(im.convert("RGBA"), float) / 255
    solid = a[..., 3] > 0.99
    return [round(float(v), 3) for v in a[solid][:, :3].mean(0)]


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--from", dest="source", required=True)
    source = Path(p.parse_args().source)
    WEB.mkdir(parents=True, exist_ok=True)
    KOTLIN.parent.mkdir(parents=True, exist_ok=True)
    for old in [*APP.glob("lib_*.webp"), *WEB.glob("*.webp")]:
        old.unlink()
    marks = json.loads((source / "parts.json").read_text())
    parts, total = {}, 0

    def keep(im, name, theme=None, **how):
        nonlocal total
        target = WEB / (f"{name}-{theme}.webp" if theme else f"{name}.webp")
        im.save(target, method=6, **how)
        total += target.stat().st_size
        if not name.startswith(WIDE):
            (APP / (f"lib_{name}_{theme}.webp" if theme else f"lib_{name}.webp")).write_bytes(target.read_bytes())

    for file in sorted(source.glob("*-day.png")):
        raw = file.name.removesuffix("-day.png")
        name = raw.replace("-", "_")
        entry = dict(marks[raw])
        for theme in ("day", "night"):
            im = Image.open(source / f"{raw}-{theme}.png")
            im = tidy(im, name, im.width / marks[raw]["w"])
            if name in LEVEL:
                im = level(im, LEVEL[name])
            if name == "case_glow":
                im = from_above(im)
            if name == "blind":
                im = relief(im)
            if name in SOFT:
                im = halved(im, 2 / 3)
            if name.startswith(TINTED) and "gold" not in name and "shadow" not in name:
                entry[f"mean_{theme}"] = mean(im)
            if im.mode == "RGBA" and np.asarray(im)[..., 3].min() == 255:
                im = im.convert("RGB")
            # Gold lines and small brass get a finer hand than timber.
            keep(im, name, theme, quality=90 if "gold" in name or max(im.size) < 400 else 82, alpha_quality=90)
        parts[name] = entry
    for name in ("paper-fine", "paper-book", "paper-rough"):
        keep(Image.open(source / f"{name}.png").convert("L").convert("RGB"), name.replace("-", "_"), quality=84)
    worn = Image.open(source / "ink.png").convert("L")
    keep(Image.merge("RGBA", (*[Image.new("L", worn.size, 255)] * 3, worn)), "ink", lossless=True)

    kotlin = [
        "package ch.schmidtbit.shelfmark.ui.paper",
        "",
        "// Written by tools/render/pack_library.py, not by hand.",
        "",
        "/** A place on a piece, in dp from its upper left corner. */",
        "data class Place(val left: Float, val top: Float, val right: Float, val bottom: Float)",
        "",
        "/** How large a piece is in dp, where one can write on it, single lines and numbers, and how bright a white piece is by day and by night. */",
        "class Part(val width: Float, val height: Float, val places: Map<String, Place> = emptyMap(), val lines: Map<String, List<Float>> = emptyMap(), val day: List<Float>? = null, val night: List<Float>? = null)",
        "",
        "val Parts: Map<String, Part> = mapOf(",
    ]
    ts = [
        "// Written by tools/render/pack_library.py, not by hand.",
        "",
        "/** A place on a piece, in pixels from its upper left corner: left, top, right, bottom. */",
        "export type Place = [number, number, number, number];",
        "",
        "/** How large a piece is, where one can write on it, single lines and numbers, and how bright a white piece is by day and by night. */",
        "export interface Part {",
        "  width: number;",
        "  height: number;",
        "  places: Record<string, Place>;",
        "  lines: Record<string, number[]>;",
        "  day?: number[];",
        "  night?: number[];",
        "}",
        "",
        "export const PARTS: Record<string, Part> = {",
    ]
    f = lambda v: f"{v:g}f"
    for name, entry in sorted(parts.items()):
        w, h = entry.pop("w"), entry.pop("h")
        day, night = entry.pop("mean_day", None), entry.pop("mean_night", None)
        # Four numbers are a place, except the holes of the year: where the first is, how far apart, how large.
        places = {k: v for k, v in entry.items() if isinstance(v, list) and len(v) == 4 and k != "holes"}
        lines = {k: v if isinstance(v, list) else [v] for k, v in entry.items() if k not in places}
        ts.append(
            f"  {name}: {{ width: {w:g}, height: {h:g}, places: {{ " + ", ".join(f"{k}: [{', '.join(f'{x:g}' for x in v)}]" for k, v in places.items()) + " }, lines: { "
            + ", ".join(f"{k}: [{', '.join(f'{x:g}' for x in v)}]" for k, v in lines.items()) + " }"
            + (f", day: {day}, night: {night}" if day else "") + " },"
        )
        if name.startswith(WIDE):
            continue
        args = [f(w), f(h)]
        if places:
            args.append("mapOf(" + ", ".join(f'"{k}" to Place({", ".join(map(f, v))})' for k, v in places.items()) + ")")
        if lines:
            args.append("lines = mapOf(" + ", ".join(f'"{k}" to listOf({", ".join(map(f, v))})' for k, v in lines.items()) + ")")
        if day:
            args.append(f"day = listOf({', '.join(map(f, day))}), night = listOf({', '.join(map(f, night))})")
        kotlin.append(f'    "{name}" to Part({", ".join(args)}),')
    KOTLIN.write_text("\n".join(kotlin) + "\n)\n")
    TS.write_text("\n".join(ts).replace("places: {  }", "places: {}").replace("lines: {  }", "lines: {}") + "\n};\n")
    print(len(parts), "pieces,", round(total / 1e6, 2), "MB")


if __name__ == "__main__":
    main()
