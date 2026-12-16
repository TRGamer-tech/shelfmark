// The cozy shelf of 1.8.0: what each spine is made of, the wood, the painted wall behind the
// shelves and the light on it, and the paper labels under words on the wall (lib/shelf.ts,
// lib/wood.ts, lib/theme.ts, globals.css). The app draws the same shelves with the same
// numbers (ui/components/Bookcase.kt).

import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { BOOK_COLORS, GOLD_CONTRAST, LEATHER_GOLD, bookColor, contrastOf, inkOn, lighter, spineBucket, spineLook, spineLookOf, spineMiddle, spineStyle } from "../src/lib/shelf.ts";
import type { SpineStyle } from "../src/lib/shelf.ts";
import { BOARD_FRONT, BOARD_GRAIN_LENGTH, boardGrainSvg, grainOffset } from "../src/lib/wood.ts";
import { PLATE_ALPHA, THEME_PRESETS, WALL_EXTREMES, WALL_GLOW, WALL_LAMP, WALL_VEIL, contrast, mix, paletteOf, plateGrounds, rgbOfCss } from "../src/lib/theme.ts";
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

test("the wood has its grain from a fixed seed: the same every time, with a knot in the board", () => {
  const board = boardGrainSvg();
  assert.equal(board, boardGrainSvg(), "the same board grain twice");
  assert.notEqual(board, boardGrainSvg(42), "another seed, another grain");
  // One picture is as high as the front of a board and repeats along it.
  assert.match(board, new RegExp(`width="${BOARD_GRAIN_LENGTH}" height="${BOARD_FRONT}"`));
  // Streaks of varying darkness and width.
  const opacities = new Set(Array.from(board.matchAll(/stroke-opacity="([\d.]+)"/g), (m) => m[1]));
  const widths = new Set(Array.from(board.matchAll(/stroke-width="([\d.]+)"/g), (m) => m[1]));
  assert.ok(opacities.size >= 6 && widths.size >= 6, `${opacities.size} darknesses, ${widths.size} widths`);
  // A small knot.
  assert.equal((board.match(/<ellipse/g) ?? []).length, 2);
  // Nothing in the picture is text or a link: only lines.
  assert.ok(!/<(text|a|image|script)\b/.test(board));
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
    // The veil of the page's colour over it, and the lamp at its brightest.
    assert.equal(palette["--wall-veil"], dark ? "35%" : "45%", preset.key);
    assert.equal(palette["--wall-glow"], dark ? "0.08" : "0.1", preset.key);
    assert.equal(palette["--pages"], dark ? "#cfc4ac" : "#efe6d2", preset.key);
  }
  assert.deepEqual(WALL_VEIL, { light: 0.45, dark: 0.35 });
  assert.deepEqual(WALL_GLOW, { light: 0.1, dark: 0.08 });
  assert.deepEqual(WALL_LAMP, [255, 217, 160]);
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
  // Both pictures are there, as WebP (tools/wallpaper/make_wall.py paints them).
  for (const name of ["light", "dark"]) {
    const bytes = readFileSync(fileURLToPath(new URL(`../public/shelf/wall-${name}.webp`, import.meta.url)));
    assert.equal(bytes.subarray(0, 4).toString("latin1"), "RIFF", name);
    assert.equal(bytes.subarray(8, 12).toString("latin1"), "WEBP", name);
  }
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
  // A layer of its own that stays where it is, not a fixed background (iPhones ignore that).
  assert.match(rule(css, ".shelf-wall"), /position: fixed;/);
  assert.ok(!/background-attachment/.test(css + front));
  // Behind the main area: right of the side navigation on a wide screen, above the bottom one on a phone.
  assert.match(rule(css, ".shelf-wall"), /bottom: calc\(var\(--nav-height\) \+ env\(safe-area-inset-bottom\)\);/);
  const wide = css.slice(css.indexOf("@media (min-width: 900px) {\n  .shelf-wall"));
  assert.match(wide, /^@media \(min-width: 900px\) \{\s*\.shelf-wall,\s*\.snow-wall \{\s*--area: calc\(100vw - var\(--sidebar-width\)\);\s*left: var\(--sidebar-width\);\s*bottom: 0;/);
  // The lamp from the top centre reaches nine tenths of the width of the wall.
  assertWall(rule(css, ".shelf-wall"), /radial-gradient\(circle calc\(var\(--area\) \* 0\.9\) at 50% 0, rgba\(255, 217, 160, var\(--wall-glow\)\)/, "the shelf page");
  // The front page: one wall as wide as the window behind its shelf, and one in each paper frame.
  assertWall(rule(front, ".hero-shelf::before"), /radial-gradient\(circle 90vw at 50% 0,/, "the front page's shelf");
  assertWall(rule(front, ".twin-screen.on-wall::before"), /radial-gradient\(circle 90cqw at 50% 0,/, "a paper frame");
  // No bays and no uprights any more, and no shadows of them.
  assert.ok(!/\.bay\b|--post|bay-glow/.test(css + front));
  // The shelf page has the wall in the spine and the covers view; the list keeps the plain page and its lamp.
  const page = read("../src/components/ShelfPage.tsx");
  assert.match(page, /const wall = viewMode !== "LIST";/);
  assert.match(page, /\{wall \? <div className="shelf-wall" aria-hidden="true" data-testid="shelf-wall" \/> : <div className="lamp" aria-hidden="true" \/>\}/);
  assert.match(read("../src/components/landing/TwinShelves.tsx"), /shown\[name\]\.view === "LIST" \? "twin-screen" : "twin-screen on-wall"/);
});

test("every row is a wall shelf: a board with its top and grain on two small iron brackets", () => {
  const css = stylesheet("../src/app/globals.css");
  // The top of the board, 4px, at the foot of the row in front of the wall.
  assert.match(rule(css, ".shelf-row"), /background: linear-gradient\(var\(--wood\), var\(--wood-light\)\) 0 100% \/ 100% 4px no-repeat;/);
  // Its front: grain, a highlight along the rounded edge and a darker bottom edge.
  const board = rule(css, ".board-wall");
  assert.match(board, /var\(--board-grain, none\) var\(--grain-at, 0px\) 0 \/ 900px 15px repeat-x/);
  assert.match(board, /rgba\(255, 255, 255, 0\.3\)\) 0 0 \/ 100% 1px/);
  assert.match(board, /--bracket-in: 16px;/);
  // Two brackets under it, 16px in from either end: an L of 10 by 14, arm and leg 3px thick.
  const brackets = rule(css, ".board-wall::before");
  for (const part of [/top: 100%;/, /left: var\(--bracket-in\);/, /right: var\(--bracket-in\);/, /height: 14px;/, /drop-shadow\(3px 0 4px rgba\(0, 0, 0, 0\.18\)\)/]) assert.match(brackets, part);
  assert.equal((brackets.match(/ 0 0 \/ 3px 14px no-repeat| 100% 0 \/ 3px 14px no-repeat/g) ?? []).length, 2, "two legs");
  assert.equal((brackets.match(/ 0 0 \/ 10px 3px no-repeat| 100% 0 \/ 10px 3px no-repeat/g) ?? []).length, 2, "two arms");
  // Dark iron, a little lighter on a dark wall where it would be lost, with an edge that catches the light.
  assert.match(brackets, /var\(--iron-edge\) 0 1px, var\(--iron\) 1px/);
  for (const preset of THEME_PRESETS) {
    const palette = paletteOf(preset);
    const dark = palette["color-scheme"] === "dark";
    assert.equal(palette["--iron"], dark ? "#4a423c" : "#2c2724", preset.key);
    assert.equal(palette["--iron-edge"], dark ? "#8c8178" : "#6e655d", preset.key);
  }
  // Wall, brackets, board, then the lights: the brackets are the board's first layer, the lights come after them.
  const shelves = read("../src/components/Shelves.tsx");
  assert.match(shelves, /className=\{wall \? "board board-wall" : "board"\}[^>]*>\s*\{lights \? <FairyLights \/> : null\}\s*<\/div>\s*<div className="board-shadow"/);
  // Every row of the spine and the covers view and every empty shelf is one.
  assert.equal((shelves.match(/<ShelfBoard wall grainAt=/g) ?? []).length, 3);
  assert.ok(!/<ShelfBoard \/>|<ShelfBoard bay/.test(shelves));
});

test("words on the wall stand on paper labels and are easy to read over every point of it", () => {
  const css = stylesheet("../src/app/globals.css");
  const plate = rule(css, ".on-wall .plate");
  // The page's colour at 88 percent, rounded 10px, 4 by 10 around the words, taking no room.
  assert.equal(PLATE_ALPHA, 0.88);
  for (const part of [/background: color-mix\(in srgb, var\(--bg\) 88%, transparent\);/, /border-radius: 10px;/, /padding: 4px 10px;/, /margin: -4px -10px;/, /--muted: var\(--plate-muted\);/]) assert.match(plate, part);
  // Round labels under the buttons on the wall, the chips and the search field filled.
  assert.match(rule(css, ".on-wall .topbar .icon-btn"), /background: color-mix\(in srgb, var\(--bg\) 88%, transparent\);/);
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
  assert.match(shelves, /<p className="plate muted" data-testid=\{`empty-shelf-\$\{sectionKey\}`\}>/);
  for (const preset of THEME_PRESETS) {
    const palette = paletteOf(preset);
    const c = (name: string) => rgbOfCss(palette[name]);
    const dark = palette["color-scheme"] === "dark";
    const grounds = plateGrounds(c("--bg"), dark);
    assert.equal(grounds.length, 4);
    for (const ground of grounds) {
      // Print at 4.5 to 1, the names of the shelves as large headings too, and the buttons at 3 to 1.
      for (const ink of ["--text", "--plate-muted"]) {
        const ratio = contrast(c(ink), ground);
        assert.ok(ratio >= 4.5, `${preset.key}: ${ink} on a label is ${ratio.toFixed(2)}`);
      }
    }
    // The labels are worked out from the pictures' darkest and lightest points.
    const veiled = mix(WALL_EXTREMES[dark ? "dark" : "light"][0], c("--bg"), WALL_VEIL[dark ? "dark" : "light"]);
    assert.deepEqual(grounds[0], mix(veiled, c("--bg"), PLATE_ALPHA));
    // The chips are filled, so the words on them are as easy to read as anywhere.
    assert.ok(contrast(c("--muted"), c("--card")) >= 4.5, `${preset.key}: a chip`);
    assert.ok(contrast(c("--text"), c("--secondary-container")) >= 4.5, `${preset.key}: the chosen chip`);
    // The quieter ink on a label is the muted one, only ever a shade darker or lighter.
    assert.ok(contrast(c("--plate-muted"), c("--muted")) < 1.1, `${preset.key}: ${palette["--plate-muted"]} for ${palette["--muted"]}`);
  }
});

test("books and ornaments stand on the board and throw their shadow onto the wall to their right", () => {
  const css = stylesheet("../src/app/globals.css");
  // The light comes from the upper left: 3px to the right, none down, 18 percent black, blurred about 4px.
  for (const selector of [".spine", ".face-out"]) assert.match(rule(css, selector), /box-shadow: 3px 0 4px rgba\(0, 0, 0, 0\.18\);/, selector);
  assert.match(rule(css, ".shelf-row .ornament"), /filter: drop-shadow\(3px 0 4px rgba\(0, 0, 0, 0\.18\)\);/);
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
  // The darkest and the lightest point of each wall picture, and two that are a little less far
  // out, under the veil and the lamp. The dashes lie on a strip of the page's colour, 72 percent
  // of it over the wall (globals.css, .spine.away).
  const walls: Record<string, Rgb[]> = {
    light: [...WALL_EXTREMES.light, [114, 119, 90], [232, 227, 204]],
    dark: [...WALL_EXTREMES.dark, [13, 26, 15], [78, 97, 80]],
  };
  const css = stylesheet("../src/app/globals.css");
  assert.match(rule(css, ".spine.away"), /inset 0 0 0 2px color-mix\(in srgb, var\(--bg\) 72%, transparent\)/);
  for (const preset of THEME_PRESETS) {
    const palette = paletteOf(preset);
    const tone = palette["color-scheme"] === "dark" ? "dark" : "light";
    const bg = rgbOfCss(palette["--bg"]);
    const line = rgbOfCss(palette["--away"]);
    for (const point of walls[tone]) {
      const veiled = mix(point, bg, WALL_VEIL[tone]);
      for (const wall of [veiled, mix(veiled, WALL_LAMP, WALL_GLOW[tone])]) {
        const ratio = contrast(line, mix(wall, bg, 0.72));
        assert.ok(ratio >= 3, `${preset.key}: the outline on the wall at ${point.join(",")} is ${ratio.toFixed(2)}`);
      }
    }
  }
});

test("nothing of the wall or the shelves moves, and the snow on the wall falls only where movement is wanted", () => {
  const css = stylesheet("../src/app/globals.css");
  const moving = css.slice(css.indexOf("@media (prefers-reduced-motion: no-preference)"), css.indexOf("@media (prefers-reduced-motion: reduce)"));
  for (const [, selector, body] of css.matchAll(/([^{}]+)\{([^{}]*)\}/g)) {
    if (!/\.(shelf-wall|snow-wall|board-wall|plate)\b/.test(selector) && !/::after|::before/.test(selector)) continue;
    if (/animation(-name)?\s*:/.test(body)) {
      assert.ok(moving.includes(selector.trim()), `moves outside the block for movement: ${selector.trim()}`);
      assert.match(selector, /html\[data-motion="on"\]/, selector.trim());
    }
  }
  assert.match(moving, /\.snow-wall \.flake\s*\{\s*animation-name: snowfall-wall;/);
  // The snow stands still with the wall, over all of it, as far as the wall is high.
  assert.match(css, /\.shelf-wall,\s*\.snow-wall \{[^}]*position: fixed;/);
  assert.match(rule(css, ".snow-wall"), /container-type: size;/);
  // In front of the wall and behind the shelves: it comes after the wall and before the page's
  // content, and neither is lifted above anything.
  const page = read("../src/components/ShelfPage.tsx");
  const order = ["className=\"shelf-wall\"", "<Snow wall={wall} />", "<FestiveShelves lights={festive}>"].map((part) => page.indexOf(part));
  assert.ok(order.every((at, i) => at > 0 && (i === 0 || at > order[i - 1])), `wall, snow, shelves: ${order.join(", ")}`);
  for (const selector of [".shelf-wall", ".snow-wall"]) assert.ok(!/z-index/.test(rule(css, selector)), selector);
});
