#!/usr/bin/env python3
"""The typefaces of paper, typewriter and hand, cut down to what the app and the website need.

    python3 tools/fonts/make_fonts.py --from /folder/with/the/originals

The originals come from github.com/google/fonts (ofl/ebgaramond, ofl/caveat, ofl/courierprime,
ofl/reeniebeanie), all under the SIL Open Font License, whose text goes with them. What is left is the
alphabet of European book titles in the weights the pages use. Needs fonttools (pip install fonttools).
"""

import argparse
import shutil
from pathlib import Path

from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

ROOT = Path(__file__).resolve().parent.parent.parent
APP, WEB = ROOT / "app/src/main/res/font", ROOT / "web/public/fonts"
# Latin with the accents of Europe, the punctuation of German and English, a few signs.
LETTERS = [*range(0x20, 0x7F), *range(0xA0, 0x180), 0x192, *range(0x218, 0x21C), 0x2C6, 0x2C7, *range(0x2D8, 0x2DE), *range(0x2010, 0x2028), 0x2030, 0x2032, 0x2033, 0x2039, 0x203A, 0x2044, 0x20AC, 0x2122, 0x2190, 0x2191, 0x2192, 0x2193, 0x2212]
FACES = {
    "garamond_regular": ("EBGaramond.ttf", 400),
    "garamond_medium": ("EBGaramond.ttf", 500),
    "garamond_semibold": ("EBGaramond.ttf", 600),
    "garamond_medium_italic": ("EBGaramond-Italic.ttf", 500),
    "hand_medium": ("Caveat.ttf", 500),
    "hand_semibold": ("Caveat.ttf", 600),
    "hand_bold": ("Caveat.ttf", 700),
    "typed_regular": ("CourierPrime-Regular.ttf", None),
    "typed_bold": ("CourierPrime-Bold.ttf", None),
    "pencil_regular": ("ReenieBeanie.ttf", None),
}


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--from", dest="source", required=True)
    source = Path(p.parse_args().source)
    for name, (file, weight) in FACES.items():
        font = TTFont(source / file)
        if weight:
            font = instancer.instantiateVariableFont(font, {"wght": weight}, updateFontNames=False)
        o = subset.Options()
        o.layout_features = ["kern", "liga", "locl", "mark", "mkmk", "ccmp", "calt"]
        o.hinting = False
        o.name_IDs = ["*"]
        s = subset.Subsetter(o)
        s.populate(unicodes=LETTERS)
        s.subset(font)
        font.save(APP / f"{name}.ttf")
        font.flavor = "woff2"
        font.save(WEB / f"{name}.woff2")
        missing = [chr(c) for c in map(ord, "ÄÖÜäöüéèàçñ«»„“”’–…·×") if c not in font.getBestCmap()]
        print(name, (APP / f"{name}.ttf").stat().st_size, (WEB / f"{name}.woff2").stat().st_size, "missing: " + "".join(missing) if missing else "")
    for licence in source.glob("OFL-*.txt"):
        shutil.copy(licence, WEB / licence.name)


if __name__ == "__main__":
    main()
