# Cuts the small pictures of the wallpaper setting (public/shelf/swatch-<key>.webp) out of the
# ten walls (public/shelf/wall-<key>.webp, painted by tools/wallpaper/make_wall.py): the same
# square of each, as large as a 48 pixel swatch shows of the wall at the size it hangs (a wall
# picture of 1024 pixels covers 320 on the page), at twice that for sharp screens. The settings
# load these instead of ten whole walls. Run it again whenever the walls are painted again:
#
#   python3 scripts/wall-swatches.py
#
# Needs Pillow. The end to end tests compare every swatch with its wall.

from pathlib import Path

from PIL import Image

KEYS = ["sage", "rose", "sky", "sand", "lavender", "forest", "midnight", "plum", "cocoa", "charcoal"]
# Where the square lies on the wall, and how large it is: a bough with a flower on it.
LEFT, TOP, SIDE = 760, 520, 154
SIZE = 96

shelf = Path(__file__).resolve().parent.parent / "public" / "shelf"
for key in KEYS:
    wall = Image.open(shelf / f"wall-{key}.webp").convert("RGB")
    swatch = wall.crop((LEFT, TOP, LEFT + SIDE, TOP + SIDE)).resize((SIZE, SIZE), Image.LANCZOS)
    swatch.save(shelf / f"swatch-{key}.webp", "WEBP", quality=82, method=6)
    print(key, (shelf / f"swatch-{key}.webp").stat().st_size, "bytes")
