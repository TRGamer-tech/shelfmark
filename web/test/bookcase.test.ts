// The cozy shelf of 1.8.0: what each spine is made of, the wood, the painted wall and the
// light on it (lib/shelf.ts, lib/wood.ts, globals.css). The app draws the same bookcase
// with the same numbers (ui/components/Bookcase.kt).

import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { BOOK_COLORS, GOLD_CONTRAST, LEATHER_GOLD, bookColor, contrastOf, inkOn, lighter, spineBucket, spineLook, spineLookOf, spineMiddle, spineStyle } from "../src/lib/shelf.ts";
import type { SpineStyle } from "../src/lib/shelf.ts";
import { BOARD_FRONT, BOARD_GRAIN_LENGTH, POST_GRAIN_LENGTH, POST_WIDTH, boardGrainSvg, grainOffset, postGrainSvg } from "../src/lib/wood.ts";
import { THEME_PRESETS, contrast, mix, paletteOf, rgbOfCss } from "../src/lib/theme.ts";
import type { Rgb } from "../src/lib/theme.ts";
import { sample } from "./helpers.ts";

const read = (path: string) => readFileSync(fileURLToPath(new URL(path, import.meta.url)), "utf8");
/** A stylesheet without its comments: they speak of these things in whole sentences. */
const stylesheet = (path: string) => read(path).replace(/\/\*[\s\S]*?\*\//g, "");

/** The bodies of all rules that name exactly [selector], one after the other. */
function rule(css: string, selector: string): string {
  const bodies = Array.from(css.matchAll(/([^{}]+)\{([^{}]*)\}/g))
    .filter(([, found]) => found.split(",").some((part) => part.trim() === selector))
    .map(([, , body]) => body);
  assert.ok(bodies.length > 0, `no rule for ${selector}`);
  return bodies.join("\n");
}

const STYLES: SpineStyle[] = ["cloth", "leather", "paperback", "jacket"];

test("a spine is made of what the samples say, the same as in the app", () => {
  const { cases } = JSON.parse(sample("spine-styles.json")) as { cases: { title: string; style: SpineStyle }[] };
  assert.ok(cases.length >= 20);
  for (const { title, style } of cases) assert.equal(spineStyle(title), style, `«${title}»`);
  // The samples have every material, and the titles the counting most easily gets wrong:
  // none at all, one letter, umlauts and a sign outside the first plane of Unicode.
  for (const style of STYLES) assert.ok(cases.some((c) => c.style === style), style);
  for (const title of ["", "A", "Ünd", "Night 🌙 Train"]) assert.ok(cases.some((c) => c.title === title), `«${title}»`);
});

test("the bucket of a title is counted as the JVM counts it, wrap-around and all", () => {
  // The same sum in whole numbers without limit, cut to 32 bits as a Kotlin Int is.
  const javaHashBig = (text: string) => {
    let hash = 0n;
    for (let i = 0; i < text.length; i++) hash = BigInt.asIntN(32, hash * 31n + BigInt(text.charCodeAt(i)));
    return hash;
  };
  // x = h xor (h ushr 16); x = x * 0x45d9f3b; x = x xor (x ushr 16); floorMod(x, 20).
  const bucketBig = (text: string) => {
    const unsigned = (v: bigint) => BigInt.asUintN(32, v);
    const h = javaHashBig(text);
    let x = BigInt.asIntN(32, h ^ (unsigned(h) >> 16n));
    x = BigInt.asIntN(32, x * 0x45d9f3bn);
    x = BigInt.asIntN(32, x ^ (unsigned(x) >> 16n));
    return Number(((x % 20n) + 20n) % 20n);
  };
  const seen = new Map<number, SpineStyle>();
  for (let i = 0; i < 4000; i++) {
    const title = i % 3 === 0 ? `Band ${i}` : i % 3 === 1 ? `Der lange Weg nach Hause, Teil ${i} 🌙` : "x".repeat(i % 97) + i;
    const bucket = spineBucket(title);
    assert.equal(bucket, bucketBig(title), `«${title}»`);
    seen.set(bucket, spineStyle(title));
  }
  // Every bucket comes up, and they share out as the design has it: eight cloth, four leather, five paperback, three jacket.
  assert.deepEqual([...seen.keys()].sort((a, b) => a - b), Array.from({ length: 20 }, (_, i) => i));
  const count = (style: SpineStyle) => [...seen.values()].filter((s) => s === style).length;
  assert.deepEqual(STYLES.map(count), [8, 4, 5, 3]);
  for (const [bucket, style] of seen) {
    const expected: SpineStyle = bucket < 8 ? "cloth" : bucket < 12 ? "leather" : bucket < 17 ? "paperback" : "jacket";
    assert.equal(style, expected, `bucket ${bucket}`);
  }
});

test("every colour comes in every material", () => {
  const pairs = new Set<string>();
  for (let i = 0; i < 20000; i++) pairs.add(`${bookColor(`Buch ${i}`)} ${spineStyle(`Buch ${i}`)}`);
  assert.equal(pairs.size, BOOK_COLORS.length * STYLES.length);
});

test("no title is harder to read than before the books had their materials", () => {
  // Before, every title stood in light or dark ink on the middle of its round spine. The hardest of them:
  const before = Math.min(...BOOK_COLORS.map((c) => contrastOf(inkOn(c), lighter(c, 0.1))));
  assert.ok(before > 3, `the hardest title before: ${before.toFixed(2)}`);
  let gold = 0;
  for (const color of BOOK_COLORS) {
    for (const style of STYLES) {
      const look = spineLookOf(color, style);
      // On a jacket the title stands on its label, on the others on the middle of the spine.
      const ground = look.band ?? spineMiddle(look.color);
      const ratio = contrastOf(look.ink, ground);
      assert.ok(ratio >= before, `${color} ${style}: ${ratio.toFixed(2)}`);
      if (look.ink === LEATHER_GOLD) {
        gold++;
        assert.equal(style, "leather");
        assert.ok(ratio >= GOLD_CONTRAST, `${color}: gold at ${ratio.toFixed(2)}`);
      }
      // A label is light, and the title on it dark and easy to read.
      if (style === "jacket") {
        assert.equal(look.ink, "#211D17", color);
        assert.ok(ratio >= 7, `${color} jacket: ${ratio.toFixed(2)}`);
      } else {
        assert.equal(look.band, undefined);
      }
      // Leather is a shade deeper than cloth of the same colour, the others are the colour of the book.
      if (style === "leather") assert.ok(contrastOf(look.color, "#000000") < contrastOf(color, "#000000"), color);
      else assert.equal(look.color, color);
    }
  }
  // Gold is no exception: about half the leathers are deep enough for it.
  assert.ok(gold >= 5 && gold <= 8, `gold on ${gold} of 12 leathers`);
  // A book's look follows from its title.
  for (const title of ["Krabat", "Emma", "Babel", "Momo", "Dune"]) assert.deepEqual(spineLook(title), spineLookOf(bookColor(title), spineStyle(title)));
});

test("the wood has its grain from fixed seeds: the same every time, with a knot in the board", () => {
  const board = boardGrainSvg();
  assert.equal(board, boardGrainSvg(), "the same board grain twice");
  assert.notEqual(board, boardGrainSvg(42), "another seed, another grain");
  assert.equal(postGrainSvg(), postGrainSvg());
  // One picture of a board is as high as the front of a board and repeats along it; an upright's
  // picture is as wide as the upright and repeats up it.
  assert.match(board, new RegExp(`width="${BOARD_GRAIN_LENGTH}" height="${BOARD_FRONT}"`));
  assert.match(postGrainSvg(), new RegExp(`width="${POST_WIDTH}" height="${POST_GRAIN_LENGTH}"`));
  // Streaks of varying darkness and width.
  const opacities = new Set(Array.from(board.matchAll(/stroke-opacity="([\d.]+)"/g), (m) => m[1]));
  const widths = new Set(Array.from(board.matchAll(/stroke-width="([\d.]+)"/g), (m) => m[1]));
  assert.ok(opacities.size >= 6 && widths.size >= 6, `${opacities.size} darknesses, ${widths.size} widths`);
  // A small knot on the board, none on an upright, which is too narrow for one.
  assert.equal((board.match(/<ellipse/g) ?? []).length, 2);
  assert.ok(!postGrainSvg().includes("<ellipse"));
  // Nothing in the picture is text or a link: only lines.
  assert.ok(!/<(text|a|image|script)\b/.test(board + postGrainSvg()));
});

test("each board of a shelf is cut from its own place along the grain, the same every time", () => {
  const offsets = new Set<number>();
  for (const key of ["shelf", "Krimis", "Ferien 🌴", ""]) {
    for (let row = 0; row < 6; row++) {
      const at = grainOffset(key, row);
      assert.equal(at, grainOffset(key, row));
      assert.ok(Number.isInteger(at) && at >= 0 && at < BOARD_GRAIN_LENGTH, `${key} ${row}: ${at}`);
      offsets.add(at);
    }
  }
  assert.ok(offsets.size >= 20, `${offsets.size} places for 24 boards`);
});

test("the wall is the picture of the theme in use, and only that one is ever asked for", () => {
  for (const preset of THEME_PRESETS) {
    const palette = paletteOf(preset);
    const dark = palette["color-scheme"] === "dark";
    assert.equal(palette["--wall"], `url("/shelf/wall-${dark ? "dark" : "light"}.webp")`, preset.key);
    assert.equal(palette["--bay-glow"], dark ? "0.08" : "0.1", preset.key);
    assert.equal(palette["--pages"], dark ? "#cfc4ac" : "#efe6d2", preset.key);
  }
  // A picture named in CSS is only fetched where it is used. The pictures are named once for
  // light and once for dark; everything else uses the token, so one wall is fetched, not both.
  const css = stylesheet("../src/app/globals.css");
  const named = Array.from(css.matchAll(/wall-(light|dark)\.webp/g), (m) => m[1]);
  assert.deepEqual(named, ["light", "dark"]);
  const light = css.indexOf("wall-light.webp");
  const dark = css.indexOf("wall-dark.webp");
  assert.ok(css.slice(0, light).lastIndexOf(":root") > css.slice(0, light).lastIndexOf("}"), "the light wall belongs to :root");
  assert.ok(css.slice(0, dark).lastIndexOf("@media (prefers-color-scheme: dark)") > css.slice(0, dark).lastIndexOf("@media (prefers-reduced"), "the dark wall to the dark scheme");
  // The front page: its night sky has the dark wall, the paper frames the light one.
  const front = stylesheet("../src/app/front.css");
  assert.match(rule(front, ".front"), /--wall: url\("\/shelf\/wall-dark\.webp"\);/);
  assert.match(rule(front, ".front .paper"), /--wall: url\("\/shelf\/wall-light\.webp"\);/);
  // Both pictures are there, as WebP, and nobody painted over them by hand (tools/wallpaper/make_wall.py paints them).
  for (const name of ["light", "dark"]) {
    const bytes = readFileSync(fileURLToPath(new URL(`../public/shelf/wall-${name}.webp`, import.meta.url)));
    assert.equal(bytes.subarray(0, 4).toString("latin1"), "RIFF", name);
    assert.equal(bytes.subarray(8, 12).toString("latin1"), "WEBP", name);
  }
});

test("the wall of a bay is lit as the design has it: shadows from the wood, a lamp from above", () => {
  const css = stylesheet("../src/app/globals.css");
  const bay = rule(css, ".bay");
  // In this order over the wall, the last layer the lowest: the top face of the board, the lamp,
  // the shadows of the uprights, the shadow of the board above, the wall, the colour behind it.
  const layers = ["var(--wood-light)) 0 100% / 100% 4px", "rgba(255, 217, 160, var(--bay-glow))", "rgba(0, 0, 0, 0.18), rgba(0, 0, 0, 0)) calc(var(--post) + 8px) 0 / 10px 100%", "rgba(0, 0, 0, 0.18), rgba(0, 0, 0, 0)) right calc(var(--post) + 8px) top 0 / 10px 100%", "rgba(0, 0, 0, 0.22), rgba(0, 0, 0, 0)) 0 0 / 100% 18px", "var(--wall) 0 0 / 320px auto repeat", "var(--shelf-back)"];
  let at = -1;
  for (const layer of layers) {
    const found = bay.indexOf(layer);
    assert.ok(found > at, `in its place: ${layer}`);
    at = found;
  }
  // The lamp reaches 0.9 of the width of the bay, from the top centre.
  assert.match(bay, /radial-gradient\(circle calc\(\(var\(--bay, 600px\) \+ 2 \* var\(--bay-more, 0px\)\) \* 0\.9\) at 50% 0,/);
  // The uprights are 8px of wood with grain that runs up them.
  assert.match(rule(css, ".bay::before"), /width: 8px;/);
  assert.match(css, /var\(--post-grain\) 0 var\(--post-at, 0px\) \/ 8px 360px repeat-y/);
  // The front of a board has its grain, a highlight along its rounded edge and a darker bottom edge.
  const board = rule(css, ".board-bay");
  assert.match(board, /var\(--board-grain\) var\(--grain-at, 0px\) 0 \/ 900px 15px repeat-x/);
  assert.match(board, /rgba\(255, 255, 255, 0\.3\)\) 0 0 \/ 100% 1px/);
});

test("books and ornaments stand on the board and throw their shadow onto the wall to their right", () => {
  const css = stylesheet("../src/app/globals.css");
  // The light comes from the upper left: 3px to the right, none down, 18 percent black, blurred about 4px.
  for (const selector of [".spine", ".face-out"]) assert.match(rule(css, selector), /box-shadow: 3px 0 4px rgba\(0, 0, 0, 0\.18\);/, selector);
  assert.match(rule(css, ".bay .ornament"), /filter: drop-shadow\(3px 0 4px rgba\(0, 0, 0, 0\.18\)\);/);
  // The dark line where a book stands: 3px high, a quarter black.
  const contact = rule(css, ".spine::after");
  assert.match(contact, /height: 3px;/);
  assert.match(contact, /rgba\(0, 0, 0, 0\.25\)/);
  assert.match(contact, /pointer-events: none;/);
  // A leaning book's shadow is its own box-shadow, so it leans with it: no shadow drawn apart from the book.
  assert.ok(!/\.leaning[^{]*\{[^}]*shadow/.test(css));
  // An ornament has a foot of its own (Ornaments.tsx), a quarter black too.
  const ornaments = read("../src/components/Ornaments.tsx");
  assert.match(ornaments, /className="ornament-foot"/);
  assert.match(ornaments, /stopOpacity=\{?"?0\.25/);
});

test("a book face out shows its pages, its board and a faint gloss", () => {
  const css = stylesheet("../src/app/globals.css");
  // The block of pages along the right and the bottom: 3px of cream, with fine darker lines.
  const pages = rule(css, ".face-out::before");
  assert.match(pages, /var\(--pages\)/);
  assert.equal((pages.match(/rgba\(70, 50, 25, 0\.(3|22)\)/g) ?? []).length, 4);
  assert.match(rule(css, ".face-out .cover"), /width: calc\(100% - 3px\);/);
  // The board of the cover a little thicker and darker at the left, and a gloss from the upper left.
  const cover = rule(css, ".face-out .cover::after");
  assert.match(cover, /rgba\(255, 255, 255, 0\.06\)/);
  assert.match(cover, /linear-gradient\(135deg/);
});

test("the dashed outline of an away book can be seen on the painted wall in every theme", () => {
  // The darkest and the lightest point of each wall picture (tools/wallpaper/make_wall.py), and
  // two that are a little less far out. The dashes lie on a strip of the page's colour, 72 percent
  // of it over the wall (globals.css, .spine.away).
  const walls: Record<string, Rgb[]> = {
    light: [[108, 96, 70], [255, 255, 230], [114, 119, 90], [232, 227, 204]],
    dark: [[1, 5, 0], [245, 230, 165], [13, 26, 15], [78, 97, 80]],
  };
  const css = stylesheet("../src/app/globals.css");
  assert.match(rule(css, ".spine.away"), /inset 0 0 0 2px color-mix\(in srgb, var\(--bg\) 72%, transparent\)/);
  for (const preset of THEME_PRESETS) {
    const palette = paletteOf(preset);
    const wall = walls[palette["color-scheme"] === "dark" ? "dark" : "light"];
    const line = rgbOfCss(palette["--away"]);
    for (const point of wall) {
      const ratio = contrast(line, mix(point, rgbOfCss(palette["--bg"]), 0.72));
      assert.ok(ratio >= 3, `${preset.key}: the outline on the wall at ${point.join(",")} is ${ratio.toFixed(2)}`);
    }
  }
});

test("nothing of the bookcase moves, and the snow in a bay falls only where movement is wanted", () => {
  const css = stylesheet("../src/app/globals.css");
  const moving = css.slice(css.indexOf("@media (prefers-reduced-motion: no-preference)"), css.indexOf("@media (prefers-reduced-motion: reduce)"));
  for (const [, selector, body] of css.matchAll(/([^{}]+)\{([^{}]*)\}/g)) {
    if (!/\.(bay|board-bay)\b/.test(selector) && !/::after|::before/.test(selector)) continue;
    if (/animation(-name)?\s*:/.test(body)) {
      assert.ok(moving.includes(selector.trim()), `moves outside the block for movement: ${selector.trim()}`);
      assert.match(selector, /html\[data-motion="on"\]/, selector.trim());
    }
  }
  assert.match(moving, /\.bay-snow \.flake\s*\{\s*animation-name: snowfall-bay;/);
  // The snow of a bay is in front of its wall and behind its books: it comes before the row and is not lifted above it.
  const shelves = read("../src/components/Shelves.tsx");
  assert.match(shelves, /\{snow \? <BaySnow [^>]*\/> : null\}\s*<div className=\{className\}>/);
  assert.ok(!/z-index/.test(rule(css, ".bay-snow")));
});
