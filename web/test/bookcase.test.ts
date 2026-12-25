// The bookcase of 1.9.1: what each spine is made of and what is written on it, the wood of
// the bookcase and its compartments, the ten walls behind it and which one hangs, the light
// on them, and the paper labels under words on the wall (lib/shelf.ts, lib/wood.ts,
// lib/theme.ts, globals.css). The app draws the same bookcase with the same numbers
// (ui/components/Bookcase.kt), from the same contract ("The wall" in supabase/README.md).

import assert from "node:assert/strict";
import { existsSync, readFileSync } from "node:fs";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import type { SpineStyle } from "../src/lib/shelf.ts";
import {
  BOOK_COLORS,
  GOLD_CONTRAST,
  JACKET_BAND,
  JACKET_BANDS,
  LEATHER_GOLD,
  SPINE_AUTHOR,
  SPINE_ROUNDING,
  bookColor,
  contrastOf,
  darker,
  fitsIn,
  inkOn,
  lighter,
  spineBucket,
  spineGradient,
  spineGround,
  spineLook,
  spineLookOf,
  spineStyle,
  spineText,
  surnameOf,
} from "../src/lib/shelf.ts";
import { CASE, DEPTH, GRAIN_TILE, WALL_DRIFT, bookTopOf, caseCount, caseWidth, casesFor, compartmentHeight, depthOf, grainOffset, grainPlace, rowHeight, rowRoom, topFaceOf, undersideOf } from "../src/lib/wood.ts";
import type { Rgb, ThemePreset, WallKey } from "../src/lib/theme.ts";
import {
  AWAY_STRIP,
  COMPARTMENT_SHADE,
  GRAIN_MEAN,
  LIGHT_WALLS,
  PLATE_ALPHA,
  THEME_PRESETS,
  THEME_WALLS,
  WALL_EXTREMES,
  WALL_GLOW,
  WALL_KEYS,
  WALL_LAMP,
  WALL_SHADES,
  WALL_VEIL,
  contrast,
  grainBase,
  isDark,
  isDarkWall,
  luminance,
  mix,
  paletteOf,
  plateAlpha,
  plateGrounds,
  presetOfCustom,
  rgbOfCss,
  themeWall,
  wallFor,
  wallGrounds,
  wallVeil,
} from "../src/lib/theme.ts";
import type { CustomTheme } from "../src/lib/model.ts";
import { BOARD_TOP } from "../src/lib/festive.ts";
import { fixture, sample } from "./helpers.ts";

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

test("no title is harder to read than before the books had their materials, and none stands on a box", () => {
  // Before, every title stood in light or dark ink on the middle of its round spine. The hardest of them:
  const before = Math.min(...BOOK_COLORS.map((c) => contrastOf(inkOn(c), lighter(c, 0.1))));
  assert.ok(before > 3, `the hardest title before: ${before.toFixed(2)}`);
  let gold = 0;
  for (const color of BOOK_COLORS) {
    for (const style of STYLES) {
      const look = spineLookOf(color, style);
      // The title stands on the spine itself, in the middle, where the spine has its own colour.
      assert.equal(spineGround(look.color, 0.5), look.color);
      const ratio = contrastOf(look.ink, look.color);
      assert.ok(ratio >= before, `${color} ${style}: ${ratio.toFixed(2)}`);
      // Across the whole column a title of two lines takes on the narrowest wide spine (26 of 44
      // pixels), through the highlight and into the shade, it stays above 3 to 1, and it has a
      // shadow of its own (globals.css).
      for (let at = 0.2; at <= 0.8; at += 0.01) {
        const across = contrastOf(look.ink, spineGround(look.color, at));
        assert.ok(across >= 3, `${color} ${style} at ${Math.round(at * 100)}%: ${across.toFixed(2)}`);
      }
      if (look.ink === LEATHER_GOLD) {
        gold++;
        assert.equal(style, "leather");
        assert.ok(contrastOf(LEATHER_GOLD, lighter(look.color, 0.1)) >= GOLD_CONTRAST, `${color}: gold`);
      }
      if (style === "jacket") {
        // A jacket has no label any more: its title is in the usual ink, and its printed bands are
        // a deeper or a lighter shade of it, whichever stands further from that ink.
        assert.equal(look.ink, inkOn(color), color);
        const deeper = darker(color, JACKET_BAND);
        const paler = lighter(color, JACKET_BAND);
        assert.equal(look.band, contrastOf(look.ink, deeper) >= contrastOf(look.ink, paler) ? deeper : paler, color);
        assert.ok(contrastOf(look.ink, look.band!) >= 4.5, `${color}: the ink on a band`);
        assert.ok(contrastOf(look.band!, color) > 1.15, `${color}: a band that can be seen`);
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
  // No box behind any title or surname, on any material: nothing that names them gives them a background.
  const css = stylesheet("../src/app/globals.css") + stylesheet("../src/app/front.css");
  for (const [, selector, body] of css.matchAll(/([^{}]+)\{([^{}]*)\}/g)) {
    if (/spine-title|spine-author/.test(selector)) assert.ok(!/background|padding|border/.test(body), `a box behind a title: ${selector.trim()}`);
  }
  assert.ok(!/spine-jacket[^{]*spine-title/.test(css), "a rule for the title of a jacket");
  // Nor does the publisher's mark of a paperback: it is printed, a fine outline in the ink of the title, 7 pixels high, and unfilled.
  const mark = rule(stylesheet("../src/app/globals.css"), ".spine-paperback .spine-body::after");
  for (const part of [/bottom: 8px;/, /width: min\(max\(50%, 10px\), calc\(100% - 6px\)\);/, /height: 7px;/, /border: 1px solid currentColor;/, /border-radius: 2px;/, /background: transparent;/, /opacity: 0\.5;/]) assert.match(mark, part);
});

test("a spine is round, has a head, and where two books touch there is a crease", () => {
  // The light from the upper left: a fine light line at the very left, the left edge in shade,
  // a highlight at 30 percent, the colour itself in the middle, the right edge in deeper shade.
  assert.equal(
    SPINE_ROUNDING,
    "linear-gradient(90deg, rgba(255, 255, 255, 0.22) 0 1px, rgba(0, 0, 0, 0.3) 1px, rgba(0, 0, 0, 0) 16%, rgba(255, 255, 255, 0.12) 30%, rgba(255, 255, 255, 0) 46%, rgba(0, 0, 0, 0) 54%, rgba(0, 0, 0, 0.35))",
  );
  assert.equal(spineGradient("Emma"), `${SPINE_ROUNDING}, ${spineLook("Emma").color}`);
  // spineGround follows the gradient: shade at the left edge, the highlight at 30, shade at the right.
  const c = "#1F4D46";
  assert.equal(spineGround(c, 0), darker(c, 0.3));
  assert.equal(spineGround(c, 0.3), lighter(c, 0.12));
  assert.equal(spineGround(c, 1), darker(c, 0.35));
  const css = stylesheet("../src/app/globals.css");
  const shelves = read("../src/components/Shelves.tsx");
  // The head: a darker cap of 4 pixels with a curved lower edge, the head band under it on cloth and leather; a paperback is flat.
  const head = rule(css, ".spine-head");
  for (const part of [/height: 4px;/, /border-radius: 0 0 50% 50% \/ 0 0 2px 2px;/, /background: rgba\(0, 0, 0, 0\.28\);/]) assert.match(head, part);
  assert.match(rule(css, ".spine-cloth .spine-head"), /box-shadow: 0 1px 0 rgba\(255, 255, 255, 0\.3\);/);
  assert.match(rule(css, ".spine-leather .spine-head"), /box-shadow: 0 1px 0 rgba\(255, 255, 255, 0\.3\);/);
  assert.match(shelves, /\{material === "paperback" \? null : <span className="spine-head" \/>\}/);
  // Titles sit in the cloth with a soft shadow; on leather they are stamped, with a dark one.
  assert.match(rule(css, ".spine-title span"), /text-shadow: 0 1px 1px rgba\(0, 0, 0, 0\.25\);/);
  assert.match(rule(css, ".spine-leather .spine-title span"), /text-shadow: 0 1px 0 rgba\(0, 0, 0, 0\.55\);/);
  // A jacket: glossy at a quarter of its width, with its two printed bands.
  assert.match(rule(css, ".spine-jacket .spine-body::before"), /rgba\(255, 255, 255, 0\.16\) 25%/);
  assert.deepEqual(JACKET_BANDS, { top: [0.06, 0.12], bottom: [0.05, 0.1] });
  assert.match(rule(css, ".spine-print-head"), /top: 6%;\s*height: 12%;/);
  assert.match(rule(css, ".spine-print-foot"), /bottom: 5%;\s*height: 10%;/);
  assert.match(rule(css, ".spine-print"), /background: var\(--band\);/);
  // The crease: two pixels of black at 0.30, as high as the lower of the two books, and none for a book that leans.
  const crease = rule(css, ".creased::before");
  for (const part of [/left: -2px;/, /width: 2px;/, /height: var\(--crease\);/, /background: rgba\(0, 0, 0, 0\.3\);/]) assert.match(crease, part);
  assert.match(shelves, /const crease = before && before\.type !== "deco" && !leaning \? Math\.min\(thingHeight\(before\), thingHeight\(thing\)\) : null;/);
});

test("the surname of the author stands at the foot of a spine, where there is room for it", () => {
  assert.equal(surnameOf("Bernhard Schlink"), "Schlink");
  assert.equal(surnameOf("Charlotte Brontë, Emily Brontë"), "Brontë");
  assert.equal(surnameOf("  Johann Wolfgang von Goethe "), "Goethe");
  assert.equal(surnameOf("Homer"), "Homer");
  assert.equal(surnameOf(""), "");
  assert.equal(surnameOf(" , Somebody"), "");
  // A measure that makes every letter 6 pixels at the size of a title, in proportion at other sizes.
  const measure = (text: string, size: number) => (text.length * 6 * size) / 11;
  const spine = (fields: Partial<Parameters<typeof spineText>[0]>) => spineText({ title: "Momo", authors: "Michael Ende", style: "cloth", width: 30, height: 160, marked: false, ...fields }, measure);
  // On cloth above the tail band, on leather above its ribs, on a paperback above its publisher's block, on a jacket above its lower band.
  const ende = Math.ceil(measure("Ende", SPINE_AUTHOR.size));
  assert.deepEqual(spine({}), { title: { top: 20, bottom: 15 + ende + SPINE_AUTHOR.gap }, author: { text: "Ende", bottom: 15 } });
  assert.equal(spine({ style: "leather" }).author?.bottom, 17.5);
  assert.equal(spine({ style: "paperback" }).author?.bottom, 20);
  const jacket = spine({ style: "jacket" });
  assert.equal(jacket.author?.bottom, 160 * 0.15 + 3);
  // A jacket's title keeps the same room as on cloth: it may stand on a band, which reads well with its ink.
  assert.equal(jacket.title.top, 20);
  // 70 percent of the title, and only on a spine at least 18 pixels wide.
  assert.equal(SPINE_AUTHOR.size, 7.7);
  assert.equal(spine({ width: 17 }).author, null);
  assert.equal(spine({ authors: "" }).author, null);
  // Only while the title still fits whole: a long one keeps all the room, and no surname.
  const long = "A Title That Runs On And On And On";
  assert.equal(spine({ title: long }).author, null);
  assert.deepEqual(spine({ title: long }).title, { top: 20, bottom: 20 });
  // On a wide spine the title may take two lines.
  assert.equal(spine({ title: "Der lange Weg nach Hause", width: 44 }).author?.text, "Ende");
  assert.equal(spine({ title: "Der lange Weg nach Hause", width: 43 }).author, null);
  // A label of the front page keeps its place at the foot.
  assert.deepEqual(spine({ marked: true, authors: "" }).title, { top: 20, bottom: 32 });
  assert.equal(spine({ marked: true }).author?.bottom, 30);
  // Breaking between words, with a pixel to spare.
  const px = (piece: string) => piece.length * 10;
  assert.equal(fitsIn("aaa bbb", 71, 1, px), true);
  assert.equal(fitsIn("aaa bbb", 70, 1, px), false);
  assert.equal(fitsIn("aaa bbb ccc", 41, 2, px), false);
  assert.equal(fitsIn("aaa bbb", 41, 2, px), true);
  assert.equal(fitsIn("aaaaa", 41, 2, px), false);
  // The surname is drawn, not read out: the name of a book stays its title.
  const shelves = read("../src/components/Shelves.tsx");
  assert.match(shelves, /<span className="spine-author" style=\{\{ bottom: words\.author\.bottom \}\} aria-hidden="true">/);
  assert.match(rule(stylesheet("../src/app/globals.css"), ".spine-author"), /font-size: 7\.7px;[\s\S]*opacity: 0\.85;/);
});

test("the wood is the grain picture tinted with the theme's wood, cut at a place of its own for every board", () => {
  // The grain map averages about 0.85 of white: the wood is lifted to keep its brightness.
  assert.equal(GRAIN_MEAN, 0.85);
  assert.deepEqual(grainBase([154, 106, 72]), [154 / GRAIN_MEAN, 106 / GRAIN_MEAN, 72 / GRAIN_MEAN]);
  assert.deepEqual(grainBase([250, 200, 100]), [255, 200 / GRAIN_MEAN, 100 / GRAIN_MEAN]);
  for (const preset of THEME_PRESETS) {
    const palette = paletteOf(preset);
    const lifted = (name: string) => grainBase(rgbOfCss(palette[name]));
    assert.deepEqual(rgbOfCss(palette["--grain-wood"]), lifted("--wood").map(Math.round), preset.key);
    assert.deepEqual(rgbOfCss(palette["--grain-wood-light"]), lifted("--wood-light").map(Math.round), preset.key);
  }
  const bytes = readFileSync(fileURLToPath(new URL("../public/shelf/wood-grain.webp", import.meta.url)));
  assert.equal(bytes.subarray(0, 4).toString("latin1"), "RIFF");
  assert.equal(bytes.subarray(8, 12).toString("latin1"), "WEBP");
  // Every piece of wood multiplies the picture with the wood's colour, laid at half its size.
  const css = stylesheet("../src/app/globals.css");
  assert.match(rule(css, ".bookcase"), /--grain: url\("\/shelf\/wood-grain\.webp"\);/);
  assert.deepEqual(GRAIN_TILE, [512, 256]);
  for (const selector of [".board", ".case-crown", ".case-side::before", ".compartment::before", ".compartment > .shelf-row::before", ".case-plinth"]) {
    const body = rule(css, selector);
    assert.match(body, /var\(--grain\)[^,;]* \/ 512px 256px/, selector);
    assert.match(body, /var\(--grain-wood(-light)?\);/, selector);
    assert.match(body, /background-blend-mode: (normal, )*multiply;/, selector);
  }
  // Each board has its own seed, the same every time, and its grain is cut from it.
  const offsets = new Set<number>();
  for (const key of ["shelf", "Krimis", "Ferien 🌴", ""]) {
    for (let row = 0; row < 6; row++) {
      const at = grainOffset(key, row);
      assert.equal(at, grainOffset(key, row));
      assert.ok(Number.isInteger(at) && at >= 0 && at < 900, `${key} ${row}: ${at}`);
      offsets.add(at);
      const place = grainPlace(at);
      assert.ok(place.x <= 0 && place.x > -GRAIN_TILE[0] && place.y <= 0 && place.y > -GRAIN_TILE[1], `${key} ${row}`);
    }
  }
  assert.ok(offsets.size >= 20, `${offsets.size} places for 24 boards`);
  // Up the side panels the grain runs along them: the picture is turned.
  assert.match(rule(css, ".case-side::before"), /transform: rotate\(90deg\) translateY\(-100%\);/);
  // No more iron brackets and no bracket colour: it is a bookcase now.
  assert.ok(!/bracket|--iron/.test(css + read("../src/components/Shelves.tsx")));
  for (const preset of THEME_PRESETS) assert.equal("--iron" in paletteOf(preset), false);
});

test("the bookcase is built to the measures of the contract", () => {
  assert.deepEqual(
    { side: CASE.side, inner: CASE.inner, crown: CASE.crown, crownReach: CASE.crownReach, underside: CASE.underside, boardTop: CASE.boardTop, boardFront: CASE.boardFront, plinth: CASE.plinth, plinthSetBack: CASE.plinthSetBack, gap: CASE.gap, margin: CASE.margin },
    { side: 14, inner: 6, crown: 12, crownReach: 4, underside: 6, boardTop: 6, boardFront: 16, plinth: 22, plinthSetBack: 4, gap: 24, margin: 6 },
  );
  const css = stylesheet("../src/app/globals.css");
  // The confetti of the New Year lies on that top face (lib/festive.ts).
  assert.equal(BOARD_TOP, CASE.boardTop);
  // On a phone as wide as the screen but 6 on each side; two bookcases 24 apart.
  assert.match(rule(css, ".bookcase"), /column-gap: 24px;[\s\S]*margin: 0 6px 14px;/);
  assert.match(rule(css, ".bookcase-two"), /grid-template-columns: repeat\(2, minmax\(0, 1fr\)\);/);
  // The crown: 12 high, 4 beyond the side panels, its top edge lit.
  const crown = rule(css, ".case-crown");
  for (const part of [/height: 12px;/, /margin: 0 -4px;/, /rgba\(255, 255, 255, 0\.3\)\) 0 0 \/ 100% 1px no-repeat/]) assert.match(crown, part);
  // The side panels: a front face of 14, and inside each compartment their inner faces, 6 at the
  // front and 4 at the back where the underside of the board above and the top face of the board
  // below meet them, lit on the left (0.10) and in shade on the right (0.28).
  assert.match(rule(css, ".case-body"), /padding: 0 14px;/);
  assert.match(rule(css, ".case-side"), /width: 14px;/);
  const sides = rule(css, ".compartment::after");
  assert.match(sides, /clip-path: polygon\(0 0, 4px var\(--u\), 6px var\(--u\), 6px calc\(100% - var\(--t\)\), 4px calc\(100% - var\(--t\)\), 0 100%, 0 0, 100% 0, calc\(100% - 4px\) var\(--u\), calc\(100% - 6px\) var\(--u\), calc\(100% - 6px\) calc\(100% - var\(--t\)\), calc\(100% - 4px\) calc\(100% - var\(--t\)\), 100% 100%, 100% 0\);/);
  assert.match(sides, /linear-gradient\(90deg, rgba\(0, 0, 0, 0\.1\) 50%, rgba\(0, 0, 0, 0\.28\) 50%\)/);
  // A compartment: dimmed by 0.12 and shaded 24 from the top, the sides and the bottom, down to its board.
  assert.deepEqual(COMPARTMENT_SHADE, { dim: 0.12, top: 0.38, side: 0.3, bottom: 0.2, reach: 24 });
  const room = rule(css, ".compartment");
  for (const part of [
    /padding-top: 6px;/,
    /rgba\(0, 0, 0, 0\.38\), rgba\(0, 0, 0, 0\)\) 6px 0 \/ calc\(100% - 12px\) 24px no-repeat/,
    /rgba\(0, 0, 0, 0\.2\), rgba\(0, 0, 0, 0\)\) left 6px bottom 16px \/ calc\(100% - 12px\) 24px no-repeat/,
    /90deg, rgba\(0, 0, 0, 0\.3\), rgba\(0, 0, 0, 0\)\) 6px 0 \/ 24px calc\(100% - 16px\) no-repeat/,
    /270deg, rgba\(0, 0, 0, 0\.3\), rgba\(0, 0, 0, 0\)\) right 6px top 0 \/ 24px calc\(100% - 16px\) no-repeat/,
    /rgba\(0, 0, 0, 0\.12\), rgba\(0, 0, 0, 0\.12\)\) 6px 0 \/ calc\(100% - 12px\) calc\(100% - 16px\) no-repeat/,
  ])
    assert.match(room, part);
  // The underside of the board above, darker (0.35), and the top face of the board below, lighter, each narrowing by 4 toward the back.
  const under = rule(css, ".compartment::before");
  assert.match(under, /height: var\(--u\);/);
  assert.match(under, /clip-path: polygon\(0 0, 100% 0, calc\(100% - 4px\) 100%, 4px 100%\);/);
  assert.match(under, /linear-gradient\(rgba\(0, 0, 0, 0\.35\), rgba\(0, 0, 0, 0\.35\)\)/);
  const face = rule(css, ".compartment > .shelf-row::before");
  assert.match(face, /bottom: 0;\s*height: var\(--t\);/);
  assert.match(face, /clip-path: polygon\(0 100%, 100% 100%, calc\(100% - 4px\) 0, 4px 0\);/);
  assert.match(face, /var\(--grain-wood-light\)/);
  // The books stand on the top line of the front face, which is 16 high: a highlight at 0.25 above,
  // a line at 0.35 below, and lit from the left (white 0.10) to the right (black 0.10).
  assert.match(rule(css, ".shelf-row"), /padding: 14px 16px 0;/);
  assert.match(rule(css, ".shelf-row-spines"), /padding-inline: 12px;/);
  const board = rule(css, ".board");
  for (const part of [/height: 16px;/, /rgba\(255, 255, 255, 0\.25\)\) 0 0 \/ 100% 1px no-repeat/, /rgba\(0, 0, 0, 0\.35\)\) 0 100% \/ 100% 1px no-repeat/, /linear-gradient\(90deg, rgba\(255, 255, 255, 0\.1\), rgba\(0, 0, 0, 0\.1\)\)/]) assert.match(board, part);
  // The plinth: 22 high, darker (0.25), set back 4 behind the panels, which run down beside it; a soft shadow under the bookcase.
  const plinth = rule(css, ".case-plinth");
  for (const part of [/height: 22px;/, /linear-gradient\(rgba\(0, 0, 0, 0\.25\), rgba\(0, 0, 0, 0\.25\)\)/, /\/ 4px 100% no-repeat/]) assert.match(plinth, part);
  assert.match(rule(css, ".case-side"), /top: 0;\s*bottom: 0;/);
  assert.match(rule(css, ".case::after"), /top: 100%;/);
  // The heights the bookcases are shared out by are those of the stylesheet.
  assert.equal(rowHeight(80), CASE.rowLeast);
  assert.equal(rowHeight(182), 14 + 182);
  assert.equal(compartmentHeight(200, true), 6 + 58 + 200 + 16);
  assert.equal(CASE.rowBelow, 0);
  assert.equal(compartmentHeight(200, false), 6 + 200 + 16);
  assert.match(rule(css, ".shelf-heading"), /min-height: 58px;/);
  assert.match(rule(css, ".shelf-row-spines"), /min-height: 110px;/);
  assert.match(rule(css, ".shelf-row-filler"), /min-height: 200px;/);
  // The spines keep 6 from the inner faces, 12 from a side panel's front face; the covers 10 more.
  assert.equal(rowRoom(348), 348 - 2 * 14 - 2 * 12);
  assert.equal(rowRoom(348, CASE.coverInset), 348 - 2 * 14 - 2 * 16);
});

test("in a wide window the shelves stand in two bookcases that end at the same floor", () => {
  assert.equal(caseCount(599, true), 1);
  assert.equal(caseCount(600, true), 2);
  assert.equal(caseCount(1400, false), 1);
  assert.equal(caseWidth(1024, 2), 500);
  assert.equal(caseWidth(348, 1), 348);
  // Each shelf goes into the bookcase that is shorter so far, in order.
  assert.deepEqual(casesFor([300, 200, 200, 100], 2, 100).columns, [[0, 3], [1, 2]]);
  // The shorter is filled up with empty compartments as far as they fit; the rest its last compartment takes.
  assert.deepEqual(casesFor([900, 200], 2, 222), { columns: [[0], [1]], fillers: [0, 3] });
  assert.deepEqual(casesFor([900, 800], 2, 222), { columns: [[0], [1]], fillers: [0, 0] });
  assert.deepEqual(casesFor([300, 200], 1, 222), { columns: [[0, 1]], fillers: [0] });
  assert.deepEqual(casesFor([], 2, 222), { columns: [[], []], fillers: [0, 0] });
  const shelves = read("../src/components/Shelves.tsx");
  assert.match(shelves, /className=\{last \? "compartment compartment-last" : "compartment"\}/);
  assert.match(rule(stylesheet("../src/app/globals.css"), ".compartment-last"), /flex-grow: 1;/);
  // Every row of the spine and the covers view, every empty shelf and every filler is a compartment with a board.
  assert.ok(!/<ShelfBoard wall|bookcase-grouped|shelf-section-wide/.test(shelves));
  assert.equal((shelves.match(/<Compartment /g) ?? []).length, 6);
});

/** The walls of the contract: its table where the contract is there, the copy in test/fixtures otherwise. */
const WALLS = JSON.parse(fixture("theme-walls.json")) as { light: string[]; dark: string[]; themes: Record<string, string>; custom: { light: string; dark: string } };

test("the walls and the wall of every theme are those of the contract", () => {
  const contract = fileURLToPath(new URL("../../supabase/README.md", import.meta.url));
  if (existsSync(contract)) {
    const text = readFileSync(contract, "utf8");
    const section = text.slice(text.indexOf("## The wall"), text.indexOf("\n## ", text.indexOf("## The wall") + 5));
    const keys = (line: string) => Array.from(line.matchAll(/`([a-z]+)`/g), (m) => m[1]);
    assert.deepEqual(keys(section.split("\n").find((l) => l.endsWith("| light |"))!), WALLS.light, "the light walls of the contract");
    assert.deepEqual(keys(section.split("\n").find((l) => l.endsWith("| dark |"))!), WALLS.dark, "the dark walls of the contract");
    const pairs: Record<string, string> = {};
    for (const line of section.split("\n").filter((l) => /^\| `[a-z]+` \| `[a-z]+` \| `[a-z]+` \| `[a-z]+` \|$/.test(l))) {
      const [a, b, c, d] = keys(line);
      pairs[a] = b;
      pairs[c] = d;
    }
    assert.deepEqual(pairs, WALLS.themes, "the walls of the themes in the contract");
    assert.match(section, /`sage` for a light custom theme and `forest` for a dark one/);
  }
  assert.deepEqual([...WALL_KEYS], [...WALLS.light, ...WALLS.dark]);
  assert.deepEqual([...LIGHT_WALLS], WALLS.light);
  for (const key of WALL_KEYS) assert.equal(isDarkWall(key), WALLS.dark.includes(key), key);
  assert.deepEqual(THEME_WALLS, WALLS.themes);
  // Every one of the 18 themes has its wall, and a theme of one's own its light or dark one.
  assert.deepEqual(Object.keys(THEME_WALLS).sort(), THEME_PRESETS.map((p) => p.key).sort());
  for (const preset of THEME_PRESETS) assert.equal(themeWall(preset), WALLS.themes[preset.key], preset.key);
  assert.equal(themeWall(presetOfCustom(LIGHT_OWN)), WALLS.custom.light);
  assert.equal(themeWall(presetOfCustom(DARK_OWN)), WALLS.custom.dark);
  // Every wall is there as a picture, and as a small square of it for the settings.
  for (const key of WALL_KEYS) {
    const bytes = readFileSync(fileURLToPath(new URL(`../public/shelf/wall-${key}.webp`, import.meta.url)));
    assert.equal(bytes.subarray(0, 4).toString("latin1") + bytes.subarray(8, 12).toString("latin1"), "RIFFWEBP", key);
    const swatch = readFileSync(fileURLToPath(new URL(`../public/shelf/swatch-${key}.webp`, import.meta.url)));
    assert.equal(swatch.subarray(0, 4).toString("latin1") + swatch.subarray(8, 12).toString("latin1"), "RIFFWEBP", key);
    assert.ok(swatch.length < 4000, `the swatch of ${key} is small: ${swatch.length} bytes`);
  }
  // The pictures of before are gone, and so is every word of them.
  for (const old of ["light", "dark"]) assert.equal(existsSync(fileURLToPath(new URL(`../public/shelf/wall-${old}.webp`, import.meta.url))), false);
  const everything = stylesheet("../src/app/globals.css") + stylesheet("../src/app/front.css") + read("../src/lib/theme.ts") + read("../src/components/WallpaperPicker.tsx");
  assert.ok(!/wall-(light|dark)\.webp/.test(everything));
});

const LIGHT_OWN: CustomTheme = { id: "linen", name: "Linen", background: 0xfffaf6ee | 0, card: 0xffffffff | 0, accent: 0xff7a4fd0 | 0, text: 0xff26221e | 0, wallpaper: "" };
const DARK_OWN: CustomTheme = { id: "moor", name: "Moor", background: -15723248, card: -14932964, accent: -8665985, text: -1511192, wallpaper: "" };

test("which wall hangs: the reader's own, then that of a theme of one's own, then the theme's", () => {
  const prefs = (theme: string, wallpaper = "", customThemes: CustomTheme[] = []) => ({ theme, wallpaper, customThemes });
  // The theme's own wall, and "system" following the theme it stands for.
  assert.equal(wallFor(prefs("paper"), false), "sage");
  assert.equal(wallFor(prefs("graphite"), false), "charcoal");
  assert.equal(wallFor(prefs("system"), false), "sage");
  assert.equal(wallFor(prefs("system"), true), "cocoa");
  // The reader's own choice, whatever the theme.
  assert.equal(wallFor(prefs("paper", "midnight"), false), "midnight");
  assert.equal(wallFor(prefs("system", "rose"), true), "rose");
  assert.equal(wallFor(prefs("custom:moor", "sky", [{ ...DARK_OWN, wallpaper: "plum" }]), false), "sky");
  // A theme of one's own: its own wallpaper, or sage for a light one and forest for a dark one.
  assert.equal(wallFor(prefs("custom:moor", "", [{ ...DARK_OWN, wallpaper: "plum" }]), false), "plum");
  assert.equal(wallFor(prefs("custom:moor", "", [DARK_OWN]), false), "forest");
  assert.equal(wallFor(prefs("custom:linen", "", [LIGHT_OWN]), true), "sage");
  // Light means a background lighter than the text, whatever else the colours do.
  const dim = { ...LIGHT_OWN, id: "dim", background: 0xff8a8a8a | 0, text: 0xff101010 | 0 };
  assert.equal(wallFor(prefs("custom:dim", "", [dim]), false), "sage");
  // A word from a newer version counts as no choice, on the prefs and on a theme of one's own.
  assert.equal(wallFor(prefs("ember", "ocean-spray"), false), "cocoa");
  assert.equal(wallFor(prefs("custom:moor", "aurora", [{ ...DARK_OWN, wallpaper: "aurora" }]), false), "forest");
  // A theme of one's own that is gone: the theme the page falls back to.
  assert.equal(wallFor(prefs("custom:gone", "", [DARK_OWN]), true), "cocoa");
  // The sample of the contract: rose, chosen by the reader over the moor's midnight.
  const sampled = JSON.parse(sample("vault.json")).prefs;
  assert.equal(wallFor(sampled, false), "rose");
  assert.equal(wallFor({ ...sampled, wallpaper: "", customThemes: sampled.customThemes }, false), "midnight");
});

test("only the wall that hangs is ever asked for", () => {
  for (const preset of THEME_PRESETS) {
    for (const wall of WALL_KEYS) {
      const palette = paletteOf(preset, wall);
      assert.equal(palette["--wall"], `url("/shelf/wall-${wall}.webp")`, `${preset.key} ${wall}`);
      // The veil of the page's colour over it: thick where wall and page are alike, thin where they differ.
      const dark = isDark(preset);
      const veil = dark !== isDarkWall(wall) ? 0.15 : dark ? 0.35 : 0.45;
      assert.equal(palette["--wall-veil"], `${Math.round(veil * 100)}%`, `${preset.key} ${wall}`);
      assert.equal(palette["--wall-glow"], isDarkWall(wall) ? "0.08" : "0.1");
      assert.equal(palette["--pages"], dark ? "#cfc4ac" : "#efe6d2", preset.key);
    }
    // Without a wall named, the theme's own.
    assert.equal(paletteOf(preset)["--wall"], `url("/shelf/wall-${THEME_WALLS[preset.key]}.webp")`);
  }
  assert.deepEqual(WALL_VEIL, { light: 0.45, dark: 0.35, across: 0.15 });
  assert.deepEqual(WALL_GLOW, { light: 0.1, dark: 0.08 });
  assert.deepEqual(WALL_LAMP, [255, 217, 160]);
  // A picture named in CSS is only fetched where it is used. The pictures are named once for the
  // light default and once for the dark one; everything else uses the token, so one wall is fetched.
  const css = stylesheet("../src/app/globals.css");
  assert.deepEqual(Array.from(css.matchAll(/wall-([a-z]+)\.webp/g), (m) => m[1]), ["sage", "cocoa"]);
  const light = css.indexOf("wall-sage.webp");
  const dark = css.indexOf("wall-cocoa.webp");
  assert.ok(css.slice(0, light).lastIndexOf(":root") > css.slice(0, light).lastIndexOf("}"), "the light wall belongs to :root");
  assert.ok(css.slice(0, dark).lastIndexOf("@media (prefers-color-scheme: dark)") > css.slice(0, dark).lastIndexOf("@media (prefers-reduced"), "the dark wall to the dark scheme");
  // The front page: the room is Cocoa with its wall, the paper frames are Paper with sage.
  const front = stylesheet("../src/app/front.css");
  assert.match(rule(front, ".front"), /--wall: url\("\/shelf\/wall-cocoa\.webp"\);/);
  assert.match(rule(front, ".front .paper"), /--wall: url\("\/shelf\/wall-sage\.webp"\);/);
  // The settings show small squares cut from the walls, never the walls themselves.
  assert.match(read("../src/components/WallpaperPicker.tsx"), /url\("\/shelf\/swatch-\$\{wall\}\.webp"\)/);
  assert.ok(!/wall-\$\{/.test(read("../src/components/WallpaperPicker.tsx")));
});

/** The layers of a painted wall, the top one first: the lamp, the veil, the wall, the page's colour behind it. */
function assertWall(body: string, lamp: RegExp, where: string) {
  assert.match(body, lamp, `${where}: the lamp`);
  const layers = ["rgba(255, 217, 160, var(--wall-glow)), rgba(255, 217, 160, 0))", "linear-gradient(var(--veil), var(--veil))", "var(--wall) ", " / 320px auto repeat", "var(--bg);"];
  let at = -1;
  for (const layer of layers) {
    const found = body.indexOf(layer, at + 1);
    assert.ok(found > at, `${where}: in its place: ${layer}`);
    at = found;
  }
  assert.match(body, /--veil: color-mix\(in srgb, var\(--bg\) var\(--wall-veil\), transparent\);/, `${where}: the veil`);
}

test("one wall stands still behind the whole shelf page, softened by a veil and lit by one lamp", () => {
  const css = stylesheet("../src/app/globals.css");
  const front = stylesheet("../src/app/front.css");
  // Where nothing may move with the scroll it is the background of the main area and scrolls with
  // it; on a lively shelf a layer of its own that stays where it is (not a fixed background,
  // iPhones ignore that), behind the main area: right of the side navigation on a wide screen,
  // above the bottom one on a phone, its picture moved by --wall-shift.
  assert.match(rule(css, ".shelf-wall"), /position: absolute;\s*inset: 0;/);
  assert.match(rule(css, ".content:has(.on-wall)"), /position: relative;/);
  assert.match(rule(css, ".shelf-page.on-wall"), /position: static;/);
  assert.ok(!/background-attachment/.test(css + front));
  const moving = css.slice(css.indexOf('@media (prefers-reduced-motion: no-preference) {\n  html[data-motion="on"] .shelf-wall'));
  assert.match(moving, /^@media \(prefers-reduced-motion: no-preference\) \{\s*html\[data-motion="on"\] \.shelf-wall,\s*html\[data-motion="on"\] \.snow-wall,\s*html\[data-motion="on"\] \.fireworks \{\s*position: fixed;\s*top: 0;\s*left: 0;\s*right: 0;\s*bottom: calc\(var\(--nav-height\) \+ env\(safe-area-inset-bottom\)\);/);
  assert.match(css, /@media \(prefers-reduced-motion: no-preference\) and \(min-width: 900px\) \{\s*html\[data-motion="on"\] \.shelf-wall,\s*html\[data-motion="on"\] \.snow-wall,\s*html\[data-motion="on"\] \.fireworks \{\s*left: var\(--sidebar-width\);\s*bottom: 0;/);
  assert.match(rule(css, ".shelf-wall"), /background-position:\s*0 0,\s*0 0,\s*0 calc\(-1 \* var\(--wall-shift, 0px\)\);/);
  // Snow and fireworks move with it, each with its echo a wall further down; without movement the echo of a burst is not drawn.
  assert.match(rule(css, ".snow-wall .flake"), /translate: 0 calc\(-1 \* var\(--wall-wrap, 0px\)\);/);
  assert.match(rule(css, ".snow-wall .flake::after"), /top: var\(--wall-height, 100vh\);/);
  assert.match(rule(css, ".burst .burst-echo"), /top: var\(--wall-height, 100vh\);\s*display: none;/);
  assert.equal(WALL_DRIFT, 0.9);
  // The lamp from the top centre reaches nine tenths of the width of the wall.
  assertWall(rule(css, ".shelf-wall"), /radial-gradient\(circle calc\(var\(--area\) \* 0\.9\) at 50% 0, rgba\(255, 217, 160, var\(--wall-glow\)\)/, "the shelf page");
  // The front page: one wall as wide as the window behind its bookcase, and one in each paper frame.
  assertWall(rule(front, ".hero-shelf::before"), /radial-gradient\(circle 90vw at 50% 0,/, "the front page's bookcase");
  assertWall(rule(front, ".twin-screen.on-wall::before"), /radial-gradient\(circle 90cqw at 50% 0,/, "a paper frame");
  // The shelf page has the wall in the spine and the covers view, and so has a friend's library; the list keeps the plain page and its lamp.
  const page = read("../src/components/ShelfPage.tsx");
  assert.match(page, /const wall = viewMode !== "LIST";/);
  assert.match(read("../src/app/friends/library/page.tsx"), /<div className="page page-wide on-wall" data-testid="friend-library">\s*<div className="shelf-wall" aria-hidden="true" data-testid="shelf-wall" \/>/);
  assert.match(page, /\{wall \? <div className="shelf-wall" aria-hidden="true" data-testid="shelf-wall" \/> : <div className="lamp" aria-hidden="true" \/>\}/);
  assert.match(read("../src/components/landing/TwinShelves.tsx"), /shown\[name\]\.view === "LIST" \? "twin-screen" : "twin-screen on-wall"/);
});

/** The themes the labels are tried in: the 18, and a light and a dark one of one's own. */
const ALL_THEMES: ThemePreset[] = [...THEME_PRESETS, presetOfCustom(LIGHT_OWN), presetOfCustom(DARK_OWN)];

test("words on the wall stand on paper labels and are easy to read over every point of every wall", () => {
  const css = stylesheet("../src/app/globals.css");
  const plate = rule(css, ".on-wall .plate");
  // The page's colour, at least 88 percent of it, rounded 10px, 4 by 10 around the words, taking no room.
  assert.equal(PLATE_ALPHA, 0.88);
  for (const part of [/background: color-mix\(in srgb, var\(--bg\) var\(--plate-alpha\), transparent\);/, /border-radius: 10px;/, /padding: 4px 10px;/, /margin: -4px -10px;/, /--muted: var\(--plate-muted\);/]) assert.match(plate, part);
  // Round labels under the buttons on the wall, the chips and the search field filled.
  assert.match(rule(css, ".on-wall .topbar .icon-btn"), /background: color-mix\(in srgb, var\(--bg\) var\(--plate-alpha\), transparent\);/);
  assert.match(rule(css, ".on-wall .chip:not(.chip-on)"), /background: var\(--card\);/);
  // What stands on the wall has a label: the greeting, the count, the names of the shelves, the words of an empty shelf.
  const page = read("../src/components/ShelfPage.tsx");
  const shelves = read("../src/components/Shelves.tsx");
  assert.match(page, /<div className="greeting" data-testid="greeting">\s*<div className="plate">/);
  assert.match(page, /data-testid="book-count">\s*<span className="plate muted">/);
  assert.match(page, /data-testid="nothing-matches">\s*<span className="plate muted">/);
  assert.match(page, /<div className="plate empty-shelf-words">/);
  assert.match(page, /<h1 className="topbar-name plate">/);
  assert.match(shelves, /<h2 className="plate">/);
  assert.match(shelves, /<p className="plate muted" data-testid=\{`empty-shelf-\$\{section\.key\}`\}>/);
  // The worst a label can lie on: the darkest and the lightest point of the wall, under the veil,
  // with and without the lamp, out in the open and in the shaded top corner of a compartment.
  assert.ok(Math.abs(WALL_SHADES.top - (1 - 0.88 * 0.62 * 0.7)) < 1e-9);
  let raised = 0;
  for (const preset of ALL_THEMES) {
    const dark = isDark(preset);
    for (const wall of WALL_KEYS) {
      const palette = paletteOf(preset, wall);
      const c = (name: string) => rgbOfCss(palette[name]);
      const alpha = plateAlpha(preset, wall);
      assert.equal(palette["--plate-alpha"], `${Math.round(alpha * 100)}%`);
      assert.ok(alpha >= PLATE_ALPHA && alpha <= 1);
      if (alpha > PLATE_ALPHA) raised++;
      const grounds = plateGrounds(c("--bg"), dark, wall, alpha);
      assert.equal(grounds.length, 8);
      for (const ground of grounds) {
        // Print at 4.5 to 1: the text, the quieter words and so the names of the shelves; the buttons, drawn in the quieter ink, at 3 at the least.
        for (const ink of ["--text", "--plate-muted"]) {
          const ratio = contrast(c(ink), ground);
          assert.ok(ratio >= 4.5, `${preset.key} on ${wall}: ${ink} on a label is ${ratio.toFixed(2)}`);
        }
      }
      // The labels are worked out from the pictures' darkest and lightest points.
      const veiled = mix(WALL_EXTREMES[wall][0], c("--bg"), wallVeil(dark, wall));
      assert.deepEqual(grounds[0], mix(veiled, c("--bg"), alpha));
      // The quieter ink on a label is the muted one, only ever a shade darker or lighter, and still quieter than the text.
      assert.ok(contrast(c("--plate-muted"), c("--muted")) < 1.3, `${preset.key} on ${wall}: ${palette["--plate-muted"]} for ${palette["--muted"]}`);
      assert.ok(contrast(c("--plate-muted"), c("--bg")) < contrast(c("--text"), c("--bg")), `${preset.key} on ${wall}: quieter than the text`);
    }
    // The chips are filled, so the words on them are as easy to read as anywhere.
    const palette = paletteOf(preset);
    const c = (name: string) => rgbOfCss(palette[name]);
    assert.ok(contrast(c("--muted"), c("--card")) >= 4.5, `${preset.key}: a chip`);
    if (preset.key.startsWith("custom:") === false) assert.ok(contrast(c("--text"), c("--secondary-container")) >= 4.5, `${preset.key}: the chosen chip`);
  }
  // As the walls are painted, no theme needs more paper than PLATE_ALPHA.
  assert.equal(raised, 0);
});

test("books and ornaments stand on the board and throw their shadow onto the wall to their right", () => {
  const css = stylesheet("../src/app/globals.css");
  // The light comes from the upper left: 3px to the right, none down, 18 percent black, blurred about 4px.
  for (const selector of [".spine", ".face-out"]) assert.match(rule(css, selector), /box-shadow: 3px 0 4px rgba\(0, 0, 0, 0\.18\);/, selector);
  assert.match(rule(css, ".shelf-row .ornament"), /filter: drop-shadow\(3px 0 4px rgba\(0, 0, 0, 0\.18\)\);/);
  // Where the top face of its board shows, a soft shadow on it behind the book: black 0.20, 3px deep, seen to its right.
  const contact = rule(css, ".spine::after");
  assert.match(contact, /height: calc\(clamp\(0, var\(--d, 0\.5\) \* 1000, 1\) \* 3px\);/);
  assert.match(contact, /z-index: -1;/);
  assert.match(contact, /right: -3px;/);
  assert.match(contact, /background: rgba\(0, 0, 0, 0\.2\);/);
  assert.match(contact, /pointer-events: none;/);
  // A leaning book's shadow is its own box-shadow, so it leans with it: no shadow drawn apart from the book.
  assert.ok(!/\.leaning[^{]*\{[^}]*shadow/.test(css));
  // An ornament has a foot of its own (Ornaments.tsx), a quarter black too.
  const ornaments = read("../src/components/Ornaments.tsx");
  assert.match(ornaments, /className="ornament-foot"/);
  assert.match(ornaments, /stopOpacity=\{?"?0\.25/);
  // A book rises a little under the pointer, and under the finger before it opens.
  assert.match(css, /\.spine:hover,\s*\.spine:focus-visible,\s*\.spine:active \{\s*translate: 0 -7px;/);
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

test("the dashed outline of an away book can be seen in a compartment on every wall in every theme", () => {
  // The dashes lie on a strip of the page's colour, 72 percent of it over the wall (globals.css,
  // .spine.away, and the same ring around a book face out or a cover).
  const css = stylesheet("../src/app/globals.css");
  assert.equal(AWAY_STRIP, 0.72);
  assert.match(rule(css, ".spine.away"), /inset 0 0 0 2px color-mix\(in srgb, var\(--bg\) 72%, transparent\)/);
  assert.match(rule(css, ".face-out.away"), /0 0 0 5px color-mix\(in srgb, var\(--bg\) 72%, transparent\)/);
  assert.match(rule(css, ".cover-link.away"), /0 0 0 5px color-mix\(in srgb, var\(--bg\) 72%, transparent\)/);
  assert.ok(Math.abs(WALL_SHADES.bottom - (1 - 0.88 * 0.8 * 0.7)) < 1e-9);
  for (const preset of ALL_THEMES) {
    for (const wall of WALL_KEYS) {
      const palette = paletteOf(preset, wall);
      const bg = rgbOfCss(palette["--bg"]);
      const line = rgbOfCss(palette["--away"]);
      // From the dimmed middle of a compartment to its darkest bottom corner, at the darkest and the lightest point of the wall.
      const grounds = [WALL_SHADES.dim, WALL_SHADES.bottom].flatMap((shade) => wallGrounds(bg, isDark(preset), wall, shade)).map((ground) => mix(ground, bg, AWAY_STRIP));
      for (const ground of grounds) {
        const ratio = contrast(line, ground);
        assert.ok(ratio >= 3, `${preset.key} on ${wall}: the outline at ${ground.map(Math.round).join(",")} is ${ratio.toFixed(2)}`);
      }
      // Every point between those lies on the same side of the line: lighter or darker than it all along.
      assert.equal(new Set(grounds.map((ground) => luminance(ground) > luminance(line))).size, 1, `${preset.key} on ${wall}`);
    }
  }
});

test("nothing of the wall or the bookcase moves, and the snow and the fireworks on the wall move only where movement is wanted", () => {
  const css = stylesheet("../src/app/globals.css");
  const moving = css.slice(css.indexOf("@media (prefers-reduced-motion: no-preference)"), css.indexOf("@media (prefers-reduced-motion: reduce)"));
  for (const [, selector, body] of css.matchAll(/([^{}]+)\{([^{}]*)\}/g)) {
    if (!/\.(shelf-wall|snow-wall|fireworks|burst|board|case|case-[a-z]+|compartment|plate|wall-swatch|spine-head|spine-print|spine-author|creased)\b/.test(selector) && !/::after|::before/.test(selector)) continue;
    if (/animation(-name)?\s*:/.test(body)) {
      assert.ok(moving.includes(selector.trim()), `moves outside the block for movement: ${selector.trim()}`);
      assert.match(selector, /html\[data-motion="on"\]/, selector.trim());
    }
  }
  assert.match(moving, /\.snow-wall \.flake\s*\{\s*animation-name: snowfall-wall;/);
  // The snow and the fireworks are layers as large as the wall, over all of it, as far as the wall is high.
  assert.match(css, /\.shelf-wall,\s*\.snow-wall,\s*\.fireworks \{[^}]*position: absolute;/);
  assert.match(rule(css, ".snow-wall"), /container-type: size;/);
  // In front of the wall and behind the bookcase: they come after the wall and before the page's
  // content, and none of them is lifted above anything.
  const page = read("../src/components/ShelfPage.tsx");
  const order = ["className=\"shelf-wall\"", "<Fireworks moving=", "<Snow wall={wall} />", "<FestiveShelves phase={phase}>"].map((part) => page.indexOf(part));
  assert.ok(order.every((at, i) => at > 0 && (i === 0 || at > order[i - 1])), `wall, fireworks, snow, shelves: ${order.join(", ")}`);
  for (const selector of [".shelf-wall", ".snow-wall", ".fireworks"]) assert.ok(!/z-index/.test(rule(css, selector)), selector);
});

test("the bookcase is seen from an eye at the middle of the visible shelf area", () => {
  // d: from -1 at the top of the area to 1 at its foot, the middle of a board's front face against the middle of the area.
  assert.equal(depthOf(450, 0, 900), 0);
  assert.equal(depthOf(675, 0, 900), 0.5);
  assert.equal(depthOf(225, 0, 900), -0.5);
  assert.equal(depthOf(1400, 0, 900), 1);
  assert.equal(depthOf(-300, 0, 900), -1);
  // On a phone the area ends above the bottom bar.
  assert.equal(depthOf(354, 0, 708), 0);
  assert.equal(depthOf(100, 0, 0), DEPTH.still);
  // Below the eye the top face, 2 + 10 d, and the tops of the books, 5 d; above it the underside, 2 + 8 |d|.
  assert.equal(topFaceOf(1), 12);
  assert.equal(topFaceOf(0.5), 7);
  assert.equal(topFaceOf(0), 0);
  assert.equal(topFaceOf(-0.4), 0);
  assert.equal(undersideOf(-1), 10);
  assert.equal(undersideOf(-0.5), 6);
  assert.equal(undersideOf(0.3), 0);
  assert.equal(bookTopOf(1), 5);
  assert.equal(bookTopOf(0.5), 2.5);
  assert.equal(bookTopOf(-1), 0);
  // Where nothing may move with the scroll every board is seen a little from above.
  assert.equal(DEPTH.still, 0.5);
  const css = stylesheet("../src/app/globals.css");
  // The stylesheet works out the same heights from --d and --d-up, at 0.5 unless the page writes them.
  const depth = rule(css, ".compartment");
  for (const part of [
    /--d: 0\.5;/,
    /--d-up: 0\.5;/,
    /--tn: calc\(clamp\(0, var\(--d\) \* 1000, 1\) \* \(2 \+ 10 \* var\(--d\)\)\);/,
    /--t: calc\(var\(--tn\) \* 1px\);/,
    /--u: calc\(clamp\(0, var\(--d-up\) \* -1000, 1\) \* \(2px - 8px \* var\(--d-up\)\)\);/,
    /--top: calc\(max\(0, var\(--d\)\) \* 5px\);/,
  ])
    assert.match(depth, part);
  const css2 = (d: number, dUp: number) => ({
    t: Math.min(1, Math.max(0, d * 1000)) * (2 + 10 * d),
    u: Math.min(1, Math.max(0, dUp * -1000)) * (2 - 8 * dUp),
    top: Math.max(0, d) * 5,
  });
  for (const d of [-1, -0.6, -0.2, -0.001, 0.001, 0.25, 0.5, 0.9, 1]) {
    const drawn = css2(d, d);
    assert.ok(Math.abs(drawn.t - topFaceOf(d)) < 0.02 && Math.abs(drawn.u - undersideOf(d)) < 0.02 && Math.abs(drawn.top - bookTopOf(d)) < 1e-9, `d ${d}`);
  }
  // The tops of the books: their pages between the boards of their covers, a darker cream on a dark wall.
  const top = rule(css, ".spine-top");
  for (const part of [/bottom: 100%;/, /height: var\(--top, 2\.5px\);/, /var\(--book-top\)/, /inset 1px 0 0 var\(--spine\)/, /inset -1px 0 0 var\(--spine\)/]) assert.match(top, part);
  for (const preset of THEME_PRESETS) {
    for (const wall of ["sage", "forest"] as WallKey[]) assert.equal(paletteOf(preset, wall)["--book-top"], wall === "forest" ? "#cfc4ac" : "#efe6d2");
  }
  const shelves = read("../src/components/Shelves.tsx");
  assert.match(shelves, /<span className="spine-top" aria-hidden="true" \/>/);
  assert.equal((shelves.match(/<span className="face-top" aria-hidden="true" \/>/g) ?? []).length, 2);
  // The page writes one --d per board while it scrolls, and the board above for each compartment, nothing else that is laid out.
  const depthJs = read("../src/components/Depth.tsx");
  assert.match(depthJs, /window\.addEventListener\("scroll", schedule, \{ passive: true \}\);/);
  assert.match(depthJs, /requestAnimationFrame\(paint\)/);
  assert.match(depthJs, /write\(board\.element, "--d", d\);/);
  assert.match(depthJs, /const shift = scrolled \* WALL_DRIFT;/);
  // Only on a lively shelf where the system asks for no less movement.
  assert.match(read("../src/components/ShelfPage.tsx"), /useBookcaseDepth\(wall && prefs\.motion && !reducedMotion\);/);
  assert.match(read("../src/app/friends/library/page.tsx"), /useBookcaseDepth\(prefs\.motion && !reducedMotion\);/);
});
