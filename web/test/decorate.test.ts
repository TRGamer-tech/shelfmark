// Decorating the shelf (tools/render/reference/DECORATE.md): which shelves there are to
// decorate, what a wall loads, how high the view is, and that nothing of it exists twice.

import assert from "node:assert/strict";
import { existsSync, readFileSync } from "node:fs";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { STRINGS } from "../src/i18n/index.ts";
import { shelvesToDecorate } from "../src/lib/libraryLogic.ts";
import { keepWalls } from "../src/lib/lightwork.ts";
import type { Vault } from "../src/lib/model.ts";
import { vaultCodec } from "../src/lib/model.ts";
import { PAPERS, WALL_KEYS, WALL_KINDS, allWalls, wallLook } from "../src/lib/walls.ts";
import { book } from "./helpers.ts";

const read = (path: string) => readFileSync(fileURLToPath(new URL(path, import.meta.url)), "utf8");

test("the shelves to decorate are those of the bookcase from its top to its foot: the built-in ones with books on them, then every list of one's own", () => {
  const vault: Vault = {
    ...vaultCodec.read({}),
    books: [book({ id: 1, title: "A", status: "READ" }), book({ id: 2, title: "B", status: "READING" }), book({ id: 3, title: "C", status: "READ" })],
    shelves: [
      { id: 7, name: "Summer", createdAt: 0, position: 0 },
      { id: 8, name: "Empty", createdAt: 0, position: 1 },
    ],
    // One link leads to a book that is gone.
    links: [
      { shelfId: 7, bookId: 1, faceOut: null },
      { shelfId: 7, bookId: 99, faceOut: true },
    ],
  };
  assert.deepEqual(
    shelvesToDecorate(vault, (status) => `the ${status}`),
    [
      { key: "READING", name: "the READING", books: 1 },
      { key: "READ", name: "the READ", books: 2 },
      { key: "list_7", name: "Summer", books: 1 },
      { key: "list_8", name: "Empty", books: 0 },
    ],
  );
  assert.deepEqual(shelvesToDecorate(vaultCodec.read({}), String), []);
});

test("every wall has its picture, its relief and its swatch, and a name in both languages; a swatch is small", () => {
  for (const look of allWalls()) {
    for (const file of [look.picture, look.swatch, ...(look.normal ? [look.normal] : [])]) assert.ok(existsSync(fileURLToPath(new URL(`../public${file}`, import.meta.url))), file);
    assert.ok(readFileSync(fileURLToPath(new URL(`../public${look.swatch}`, import.meta.url))).length < 10_000, look.swatch);
  }
  for (const lang of ["en", "de"] as const) {
    for (const kind of WALL_KINDS) assert.ok(STRINGS[lang][`wall_kind_${kind}`], `${lang} ${kind}`);
    for (const colour of WALL_KEYS) assert.ok(STRINGS[lang][`wall_${colour}`], `${lang} ${colour}`);
  }
  assert.equal(PAPERS.length, 4);
  // A wallpaper is shown in the colour that hangs, any other wall as it is.
  assert.equal(wallLook("willow", "rose").swatch, "/shelf/swatch-willow-rose.webp");
  assert.equal(wallLook("brick", "rose").swatch, "/shelf/swatch-brick.webp");
});

test("only the relief of the wall that hangs and of the one before it is kept, that of the wood always", () => {
  const maps = new Map<string, number>([["/shelf/timber-boards-normal.webp", 1]]);
  const kept = () => [...maps.keys()].map((address) => address.replace(/^\/shelf\/|-normal\.webp$/g, "")).join(" ");
  for (const [i, kind] of (["willow", "brick", "cubes"] as const).entries()) {
    const wall = wallLook(kind, "sage").normal!;
    maps.set(wall, i);
    keepWalls(maps, wall);
  }
  assert.equal(kept(), "timber-boards wall-brick wall-cubes");
  // Back to the brick: it is the newest again, and nothing is lost.
  keepWalls(maps, wallLook("brick", "sage").normal!);
  assert.equal(kept(), "timber-boards wall-cubes wall-brick");
  // One that is not there yet changes nothing.
  keepWalls(maps, wallLook("pages", "sage").normal!);
  assert.equal(kept(), "timber-boards wall-cubes wall-brick");
});

test("the view has the measures of the app: a sheet over 46 percent, pulled up 88, and from 900 pixels on a panel of 380", () => {
  const css = read("../src/app/globals.css");
  const view = read("../src/components/DecorateView.tsx");
  assert.match(css, /\.decorate \{[^}]*height: 46svh;/);
  assert.match(css, /\.decorate\[data-high\] \{[^}]*height: 88svh;/);
  assert.match(css, /@media \(min-width: 900px\) \{\s*\.decorate,\s*\.decorate\[data-high\] \{[^}]*width: 380px;/);
  assert.match(css, /:root\[data-decorating\] \.shelf-page \{\s*padding-right: 380px;/);
  assert.match(view, /SHEET_SHARE = 0\.46;/);
  assert.match(view, /SHEET_PULLED_UP = 0\.88;/);
  assert.match(view, /PANEL_FROM = "\(min-width: 900px\)"/);
  // Nothing is darkened beside it, and nothing behind it is locked.
  assert.ok(!/showModal|backdrop/.test(view));
});

test("what the view changes is nowhere else: not in the settings, not in the menu of the shelf, and the old dialog is gone", () => {
  const settings = read("../src/app/settings/page.tsx");
  for (const gone of ["WallpaperPicker", "prefs.motion", "prefs.festive", "prefs.faceOutReading", "prefs.wallpaper"]) assert.ok(!settings.includes(gone), `${gone} in the settings`);
  assert.match(settings, /href="\/\?decorate"/);
  const shelf = read("../src/components/ShelfPage.tsx");
  assert.ok(!shelf.includes("setPrefs({ faceOutReading"), "the menu of the shelf");
  assert.ok(!existsSync(fileURLToPath(new URL("../src/components/OrnamentDialog.tsx", import.meta.url))));
});
