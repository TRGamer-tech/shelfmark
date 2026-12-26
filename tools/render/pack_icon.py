#!/usr/bin/env python3
"""Makes the icon files of the app and the website from the pictures of tools/render/icon.py.

    python3 tools/render/pack_icon.py --from /some/folder [--store /another/folder]

An adaptive icon is 108 by 108 dp in two layers, of which a phone shows the middle 72 in a shape of
its own. The website and Google Play get those 72 as one picture: the website with round corners,
Google Play without (it rounds them itself). With wide.png beside them the store gets its banner too.
"""

import argparse
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parent.parent.parent
RES = ROOT / "app/src/main/res"
WEB = ROOT / "web/public"
DENSITIES = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}


def smaller(im, size):
    """Shrinks a picture. One that is see-through is shrunk with its colours already covered, so that no dark edge appears."""
    if im.mode != "RGBA":
        return im.resize((size, size), Image.LANCZOS)
    return im.convert("RGBa").resize((size, size), Image.LANCZOS).convert("RGBA")


def rounded(im, share=0.22):
    k = 4
    mask = Image.new("L", (im.width * k, im.height * k), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, mask.width - 1, mask.height - 1), mask.width * share, 255)
    out = im.convert("RGBA")
    out.putalpha(mask.resize(im.size, Image.LANCZOS))
    return out


def banner(picture, words):
    """The name and a line below it, on the wall to the left of the books. 1024 by 500, nothing see-through."""
    k = 2
    w, h = picture.size
    # Without the lower edge of the board: only a sliver of the dark below it would show.
    im = picture.convert("RGB").crop((round(w * 0.02), 0, round(w * 0.98), round(h * 0.96))).resize((1024 * k, 500 * k), Image.LANCZOS)
    big = ImageFont.truetype(str(RES / "font/playfair_bold.ttf"), 98 * k)
    small = ImageFont.truetype(str(RES / "font/lato_regular.ttf"), 27 * k)
    shade = Image.new("L", im.size, 0)
    for d, ink in ((ImageDraw.Draw(shade), 150),):
        d.text((66 * k, 206 * k), "Shelfmark", ink, big, anchor="ls")
        d.text((70 * k, 258 * k), words, ink, small, anchor="ls")
    im.paste((8, 20, 17), mask=shade.filter(ImageFilter.GaussianBlur(7 * k)))
    d = ImageDraw.Draw(im)
    d.text((66 * k, 206 * k), "Shelfmark", (250, 241, 222), big, anchor="ls")
    d.text((70 * k, 258 * k), words, (226, 214, 190), small, anchor="ls")
    return im.resize((1024, 500), Image.LANCZOS)


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--from", dest="source", required=True)
    p.add_argument("--store")
    a = p.parse_args()
    source = Path(a.source)
    back = Image.open(source / "icon-back.png").convert("RGB")
    books = Image.open(source / "icon-books.png").convert("RGBA")
    whole = Image.open(source / "icon.png").convert("RGB")
    for density, size in DENSITIES.items():
        folder = RES / f"mipmap-{density}"
        folder.mkdir(exist_ok=True)
        smaller(back, size).save(folder / "ic_launcher_background.webp", quality=92, method=6)
        smaller(books, size).save(folder / "ic_launcher_foreground.webp", quality=94, method=6)
    edge = whole.width * 18 // 108
    seen = whole.crop((edge, edge, whole.width - edge, whole.height - edge))
    rounded(smaller(seen, 192)).save(WEB / "icon.png", optimize=True)
    rounded(smaller(seen, 64)).save(WEB / "icon-small.png", optimize=True)
    # A home screen of Apple's cuts the corners by itself, and shows what is see-through in black.
    smaller(seen, 180).save(WEB / "apple-icon.png", optimize=True)
    if a.store:
        Path(a.store).mkdir(parents=True, exist_ok=True)
        smaller(seen, 512).save(Path(a.store) / "icon-512.png", optimize=True)
        if (source / "wide.png").exists():
            for lang, words in (("en-US", "Your books, your shelves, your quotes."), ("de-DE", "Deine Bücher, deine Regale, deine Zitate.")):
                banner(Image.open(source / "wide.png"), words).save(Path(a.store) / f"feature-graphic-{lang}.png", optimize=True)


if __name__ == "__main__":
    main()
