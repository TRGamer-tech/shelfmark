// The bookcase: what each spine is made of and what is written on it, the space every compartment
// is (lib/room.ts), its timber, the walls behind it and which one hangs, and the paper labels under
// words on the wall (lib/shelf.ts, lib/wood.ts, lib/walls.ts, lib/theme.ts, globals.css). The app
// draws the same bookcase with the same numbers, both from tools/render/reference. How it is lit
// is in light.test.ts and lightwork.test.ts.

import assert from "node:assert/strict";
import { existsSync, readFileSync } from "node:fs";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import type { SpineStyle } from "../src/lib/shelf.ts";
import {
  BOOK_COLORS,
  GOLD_CONTRAST,
  LEATHER_BANDS,
  LEATHER_DEPTH,
  LEATHER_GOLD,
  SPINE_AUTHOR,
  SPINE_INK,
  SPINE_LABEL,
  SPINE_ROUND,
  bookColor,
  contrastOf,
  darker,
  lighter,
  spineBucket,
  spineGround,
  spineLook,
  spineLookOf,
  spineShading,
  spineStyle,
  spineText,
  surnameOf,
} from "../src/lib/shelf.ts";
import { CASE, PANEL_FRONT, TIMBER, TIMBER_LENGTH, boardSeed, caseCount, caseWidth, casesFor, compartmentHeight, cutsOf, rowHeight, rowRoom } from "../src/lib/wood.ts";
import { BOOK_FACE_DEPTH, PAPER, PULLED, PULL_MS, WALL_SCALE, depthOf, eyeAcross, facingSides, footprint, frozenEye, liftOf, pulledAfter, pulledOut, showsRight, sideColour, sideFaces, topPlanes } from "../src/lib/room.ts";
import type { Room, Standing } from "../src/lib/room.ts";
import { BOOK_DEPTH, CASE_DEPTH, EYE_AWAY, SET_BACK, project } from "../src/lib/light.ts";
import type { ThemePreset } from "../src/lib/theme.ts";
import {
  AWAY_STRIP,
  COMPARTMENT_SHADE,
  PLATE_ALPHA,
  THEME_PRESETS,
  THEME_WALLS,
  TIMBER_MEAN,
  WALL_SHADES,
  WOOD,
  contrast,
  isDark,
  paletteOf,
  plateAlpha,
  plateGrounds,
  presetOfCustom,
  rgbOfCss,
  themeWall,
  timberBase,
  wallFor,
  wallGrounds,
  wallLookFor,
  mix,
} from "../src/lib/theme.ts";
import { LIGHT_WALLS, PAPERS, WALL_EXTREMES, WALL_KEYS, WALL_KINDS, allWalls, wallLook } from "../src/lib/walls.ts";
import type { WallKey, WallKind } from "../src/lib/walls.ts";
import type { CustomTheme } from "../src/lib/model.ts";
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

test("every title can be read on its spine, and none stands on a box", () => {
  let gold = 0;
  for (const color of BOOK_COLORS) {
    for (const style of STYLES) {
      const look = spineLookOf(color, style);
      // Leather is a quarter deeper than its colour, the other materials have it as it is.
      assert.equal(look.color, style === "leather" ? darker(color, LEATHER_DEPTH) : color, `${color} ${style}`);
      // Foil on leather and cloth where gold can be read, otherwise light ink, the same on every spine.
      assert.equal(look.foil, look.ink === LEATHER_GOLD, `${color} ${style}`);
      if (look.foil) {
        gold++;
        assert.ok(style === "leather" || style === "cloth", `${color} ${style}: foil`);
      } else assert.equal(look.ink, SPINE_INK, `${color} ${style}`);
      // In the middle the spine has its own colour. Across the column of the title it is lit and
      // shaded as something round is, and the words stay easy to see all the way.
      assert.equal(spineGround(look.color, 0.5).toLowerCase(), look.color.toLowerCase());
      if (look.foil) assert.ok(contrastOf(look.ink, look.color) >= GOLD_CONTRAST, `${color} ${style}: gold on it`);
      for (let at = 0.3; at <= 0.7; at += 0.02) {
        const across = contrastOf(look.ink, spineGround(look.color, at));
        assert.ok(across >= 3, `${color} ${style} at ${Math.round(at * 100)}%: ${across.toFixed(2)}`);
      }
    }
  }
  assert.ok(gold >= 4, `gold on ${gold} spines`);
  assert.equal(LEATHER_GOLD, "#D9B26A");
  assert.equal(SPINE_INK, "#F8F1E1");
  // A book's look follows from its title.
  for (const title of ["Krabat", "Emma", "Babel", "Momo", "Dune"]) assert.deepEqual(spineLook(title), spineLookOf(bookColor(title), spineStyle(title)));
  // No box behind any title or surname, on any material: nothing that names them gives them a filled ground.
  const css = stylesheet("../src/app/globals.css") + stylesheet("../src/app/front.css");
  for (const [, selector, body] of css.matchAll(/([^{}]+)\{([^{}]*)\}/g)) {
    if (/spine-title|spine-author/.test(selector)) assert.ok(!/background(?!-clip)|border/.test(body.replace(/background-clip: text;|-webkit-background-clip: text;/g, "")) || /background-clip: text/.test(body), `a box behind a title: ${selector.trim()}`);
  }
  // And no light is ever a filled box on a spine: the light on a book is a picture, blended as a gain.
  const light = rule(css, ".light");
  assert.match(light, /mix-blend-mode: color-dodge;/);
  assert.match(light, /background: 0 0 \/ 100% 100% no-repeat;/);
});

test("a spine is round: shaded as the reference shades it, with the gloss of its material", () => {
  assert.deepEqual(SPINE_ROUND, [[0, 0.42], [0.05, 0.7], [0.16, 0.97], [0.3, 1.08], [0.5, 1], [0.72, 0.8], [0.9, 0.54], [1, 0.32]]);
  const c = "#1f4d46";
  assert.equal(spineGround(c, 0.16), darker(c, 0.03));
  assert.equal(spineGround(c, 0.5), c);
  assert.equal(spineGround(c, 1), darker(c, 0.68));
  assert.equal(spineGround(c, 0.3), lighter(c, 0.08 * 1.2));
  for (const style of STYLES) assert.match(spineShading(style), /^linear-gradient\(90deg, .*29%.*\), linear-gradient\(90deg, rgba\(0, 0, 0, 0\.58\) 0%, .*rgba\(0, 0, 0, 0\.68\) 100%\)$/, style);
  assert.deepEqual([...LEATHER_BANDS], [0.1, 0.3, 0.7, 0.9]);
});

test("the words of a spine: the title as large as it fits, the surname at the foot where there is room", () => {
  assert.equal(surnameOf("Bernhard Schlink"), "Schlink");
  assert.equal(surnameOf("Charlotte Brontë, Emily Brontë"), "Brontë");
  assert.equal(surnameOf("  Johann Wolfgang von Goethe "), "Goethe");
  assert.equal(surnameOf("Homer"), "Homer");
  assert.equal(surnameOf(""), "");
  assert.equal(surnameOf(" , Somebody"), "");
  // A measure that makes every letter half as wide as it is high.
  const measure = (text: string, size: number) => (text.length * size) / 2;
  const spine = (fields: Partial<Parameters<typeof spineText>[0]>) => spineText({ title: "Momo", authors: "Michael Ende", width: 34, height: 160, marked: false, ...fields }, measure);
  // Room for everything: 13.5 or 0.42 of the width, the surname at 8.5 or 0.3 of it, 20 above the foot.
  const momo = spine({});
  assert.equal(momo.title.size, 13.5);
  assert.deepEqual(momo.title.lines, ["Momo"]);
  assert.equal(momo.title.top, 18);
  assert.deepEqual(momo.author, { text: "Ende", size: 8.5, bottom: 20 });
  assert.equal(momo.title.bottom, SPINE_AUTHOR.foot + 16 + measure("Ende", 8.5));
  assert.equal(spine({ width: 24 }).title.size, 24 * 0.42);
  assert.equal(spine({ width: 24 }).author?.size, 24 * 0.3);
  // A longer title gets smaller by half pixels, not below 9.
  const longer = spine({ title: "Der lange Weg nach" });
  assert.ok(longer.title.size < 13.5 && longer.title.size >= 9 && longer.title.lines.length === 1, JSON.stringify(longer));
  assert.equal((13.5 - longer.title.size) % 0.5, 0);
  // One that does not fit at 9: in two lines on a spine of 44 and more, else without the surname, else shortened.
  const long = "Der lange Weg nach Hause, erster Teil";
  assert.deepEqual(spine({ title: long, width: 44 }).title.lines.length, 2);
  assert.equal(spine({ title: "Der lange Weg zurück", width: 43 }).author, null);
  const cut = spine({ title: `${long} und zweiter Teil`, width: 34 });
  assert.match(cut.title.lines[0], /\u2026$/);
  // Whatever is written on it ends inside the spine, and never on the surname.
  for (const title of ["Momo", long, "Ein sehr langer Titel, der auf keinen Rücken der Welt passen will"]) {
    for (const width of [24, 34, 43, 44, 60]) {
      const words = spine({ title, width });
      for (const line of words.title.lines) assert.ok(measure(line, words.title.size) <= 160 - words.title.top - words.title.bottom + 1e-9, `${title} on ${width}`);
      if (words.author) assert.ok(words.title.bottom >= words.author.bottom + measure(words.author.text, words.author.size));
    }
  }
  // A label of the front page keeps its place at the foot, and there is no surname.
  assert.equal(spine({ marked: true }).title.bottom, SPINE_LABEL);
  assert.equal(spine({ marked: true }).author, null);
  // The surname is drawn, not read out: the name of a book stays its title.
  assert.match(read("../src/components/Shelves.tsx"), /className="spine-author"[^>]*aria-hidden="true"/);
});

test("the timber: every compartment cut from another place, tinted with the wood of the reference", () => {
  assert.deepEqual(WOOD, { light: [222, 170, 116], dark: [168, 108, 72] });
  assert.equal(TIMBER_MEAN, 0.86);
  for (const preset of THEME_PRESETS) {
    const palette = paletteOf(preset);
    const wood = WOOD[isDark(preset) ? "dark" : "light"];
    assert.deepEqual(rgbOfCss(palette["--wood"]), wood, preset.key);
    assert.deepEqual(rgbOfCss(palette["--timber"]), timberBase(wood).map(Math.round), preset.key);
  }
  // As scene.js picks them (compartments are counted from the top, 0 under the crown).
  for (let n = 0; n < 12; n++) {
    const cuts = cutsOf(n);
    assert.deepEqual([cuts.ceiling.strip, cuts.floor.strip, cuts.left.strip, cuts.right.strip, cuts.board.strip], [(n + 1) % 3, n % 3, 0, 1, (n * 2 + 2) % 6]);
    // The ceiling of a compartment and its floor, and its floor and the one below, are never of one strip.
    assert.notEqual(cuts.ceiling.strip, cuts.floor.strip);
    assert.notEqual(cuts.floor.strip, cutsOf(n + 1).floor.strip);
    assert.notEqual(cuts.board.strip, cutsOf(n + 1).board.strip);
  }
  assert.deepEqual(TIMBER, { boards: { strips: 6, high: 16 }, faces: { strips: 3, high: 64 }, panels: { strips: 2, wide: 32 } });
  assert.equal(TIMBER_LENGTH, 2048 / 3);
  // Three pictures and their relief, no other wood. The grain of the front of the side panels is not stretched.
  for (const name of ["boards", "faces", "panels"]) for (const pass of ["", "-normal"]) assert.ok(existsSync(fileURLToPath(new URL(`../public/shelf/timber-${name}${pass}.webp`, import.meta.url))), `${name}${pass}`);
  const css = stylesheet("../src/app/globals.css");
  assert.match(rule(css, ".case-side"), /url\("\/shelf\/timber-panels\.webp"\) var\(--from\) -20px \/ 64px 682\.67px/);
  assert.deepEqual([rule(css, ".case-side-left"), rule(css, ".case-side-right")].map((body) => Number(body.match(/--from: (-[\d.]+)px/)![1])), [-PANEL_FRONT.left, -PANEL_FRONT.right].map((v) => Math.round(v * 100) / 100));
  assert.ok(!/wood-grain/.test(css + stylesheet("../src/app/front.css")));
  // A board has a number of its own, the same every time.
  const seeds = new Set<number>();
  for (const key of ["shelf", "Krimis", "Ferien 🌴", ""]) {
    for (let row = 0; row < 6; row++) {
      const seed = boardSeed(key, row);
      assert.equal(seed, boardSeed(key, row));
      assert.ok(Number.isInteger(seed) && seed >= 0 && seed < 900, `${key} ${row}: ${seed}`);
      seeds.add(seed);
    }
  }
  assert.ok(seeds.size >= 20, `${seeds.size} numbers for 24 boards`);
});

test("the bookcase is built to the measures of the reference, in the stylesheet as in the code", () => {
  assert.deepEqual(
    { side: CASE.side, crown: CASE.crown, crownReach: CASE.crownReach, underside: CASE.underside, boardFront: CASE.boardFront, plinth: CASE.plinth, plinthSetBack: CASE.plinthSetBack, gap: CASE.gap, margin: CASE.margin, inset: CASE.spineInset },
    { side: 14, crown: 12, crownReach: 4, underside: 6, boardFront: 16, plinth: 22, plinthSetBack: 4, gap: 24, margin: 6, inset: 12 },
  );
  const css = stylesheet("../src/app/globals.css");
  assert.match(rule(css, ".bookcase"), /column-gap: 24px;[\s\S]*margin: 0 6px 14px;/);
  assert.match(rule(css, ".bookcase-two"), /grid-template-columns: repeat\(2, minmax\(0, 1fr\)\);/);
  assert.match(rule(css, ".case-crown"), /height: 12px;\s*margin: 0 -4px;/);
  assert.match(rule(css, ".case-body"), /padding: 0 14px;/);
  assert.match(rule(css, ".case-side"), /width: 14px;/);
  assert.match(rule(css, ".room"), /padding-top: 6px;/);
  assert.match(rule(css, ".board"), /height: 16px;/);
  assert.match(rule(css, ".case-plinth"), /height: 22px;/);
  // The heading: 40 between the lower edge of its label and the front of the tallest book.
  assert.equal(compartmentHeight(rowHeight(170), CASE.heading) - compartmentHeight(rowHeight(170), 0), CASE.heading);
  assert.deepEqual([CASE.heading, CASE.headingPlain], [80, 70]);
  assert.match(rule(css, ".shelf-heading"), /height: 80px;\s*padding: 22px 12px 0 22px;/);
  assert.match(rule(css, ".shelf-heading-plain"), /height: 70px;\s*padding-top: 12px;/);
  assert.equal(rowHeight(10), CASE.rowLeast);
  assert.equal(rowHeight(170), 184);
  assert.equal(rowRoom(399), 399 - 28 - 24);
});

const DRY: Omit<Standing, "x" | "w" | "h"> = { kind: "spine", lean: 0, away: false };
const roomOf = (things: Standing[], more: Partial<Room> = {}): Room => ({ number: 0, wide: 371, high: 270, below: 0, eye: 185.5, things, ...more });

test("a compartment is an open box 186 deep, seen from an eye 1192 in front of it", () => {
  assert.deepEqual([EYE_AWAY, CASE_DEPTH, SET_BACK, BOOK_DEPTH], [1192, 186, 18, 97]);
  assert.ok(Math.abs(WALL_SCALE - 1192 / (1192 + 186)) < 1e-12);
  // The stylesheet's compartment, for browsers without WebGL and where nothing is to move, has the same space.
  const css = stylesheet("../src/app/globals.css");
  assert.match(rule(css, ".room"), /perspective: 1192px;\s*perspective-origin: var\(--eye\) calc\(100% - var\(--below\)\);/);
  assert.match(rule(css, ".face-wall"), /transform: translateZ\(-186px\);/);
  for (const face of [".face-ceiling", ".face-floor"]) assert.match(rule(css, face), /height: 186px;/);
  for (const face of [".face-left", ".face-right"]) assert.match(rule(css, face), /width: 186px;/);
  assert.match(rule(css, ".plane-top"), new RegExp(`height: ${BOOK_FACE_DEPTH.toFixed(1)}px;`));
  assert.match(rule(css, ".plane-side"), new RegExp(`width: ${BOOK_FACE_DEPTH.toFixed(1)}px;`));
  assert.match(rule(css, ".shelf-wall-picture"), new RegExp(`transform: scale\\(${WALL_SCALE.toFixed(3)}\\);`));
  // The phases of the default eye: 0.62 less 0.30 of a phone's height above the floor.
  assert.equal(frozenEye(860), (0.62 - 0.3) * 860);
  assert.match(rule(css, ".space"), new RegExp(`--below: ${frozenEye(860).toFixed(1)}px;`));
  // One eye for the whole shelf area: in one bookcase at its middle, with two between them.
  assert.equal(eyeAcross(0, 1, 371, 52), 185.5);
  assert.equal(eyeAcross(0, 2, 550, 52), 550 + 26);
  assert.equal(eyeAcross(1, 2, 550, 52), -26);
});

test("the depth of a book begins where its front stands: its corners meet at every height of the eye", () => {
  // The fronts are not made smaller, only lifted; what is behind them is drawn from there.
  const eye = 185.5;
  for (let below = -700; below <= 700; below += 7) {
    const [, y] = project({ x: eye, y: 0 }, eye, below, -SET_BACK);
    assert.ok(Math.abs(below - liftOf(below) - y) < 1e-9, `the floor ${below} below the eye`);
  }
  // As deep as a book 97 deep looks behind something 18 back, seen from a front that was not made smaller.
  const front = EYE_AWAY / (EYE_AWAY + SET_BACK);
  const back = EYE_AWAY / (EYE_AWAY + SET_BACK + BOOK_DEPTH);
  assert.ok(Math.abs(EYE_AWAY / (EYE_AWAY + BOOK_FACE_DEPTH) - back / front) < 1e-9);
});

test("a book that shows its cover is as deep as it is thick, and its right side is its pages", () => {
  const spine: Standing = { ...DRY, x: 12, w: 30, h: 160, colour: "#7a2020" };
  const cover: Standing = { ...spine, kind: "cover", w: 110, deep: 26 };
  assert.equal(depthOf(spine), BOOK_FACE_DEPTH);
  assert.ok(Math.abs(depthOf(cover) - (26 * EYE_AWAY) / (EYE_AWAY + SET_BACK)) < 1e-9);
  assert.deepEqual(footprint(cover), { x0: 12, x1: 122, d0: 18, d1: 44 });
  assert.deepEqual([true, false].map((right) => sideColour(cover, right)), [PAPER, "#7a2020"]);
  assert.deepEqual([true, false].map((right) => sideColour(spine, right)), ["#7a2020", "#7a2020"]);
  // It is as thick as its spine is wide, in the spine view and in the covers view.
  assert.match(read("../src/components/Shelves.tsx"), /kind: "cover", x, \.\.\.cover, lean: 0, away, deep: spineWidth\(item\.pageCount\)/);
});

test("the tops and the sides of the books that are seen: upright ones, and only what no neighbour hides", () => {
  const book = (x: number, h: number, more: Partial<Standing> = {}): Standing => ({ ...DRY, x, w: 30, h, ...more });
  const room = roomOf([book(12, 160), book(44, 170), book(76, 160), { ...DRY, kind: "deco", ornament: "GLOBE", x: 110, w: 40, h: 60 }, book(152, 150), book(300, 160, { lean: 0.08 }), book(260, 180, { away: true })]);
  // One plane for every height, the lower ones first, without the one that leans, the one that is away and the ornament.
  assert.deepEqual(topPlanes(room), [{ high: 150, books: [4] }, { high: 160, books: [0, 2] }, { high: 170, books: [1] }]);
  // Left of the eye the right sides are seen.
  assert.ok(room.things.slice(0, 5).every((thing) => showsRight(room, thing)));
  // Beside a lower book, an ornament and nothing. From the outside towards the eye: nearer ones cover farther ones.
  assert.deepEqual(sideFaces(room), [1, 2, 4].map((book) => ({ book, right: true })));
  // A book stands 18 back and is 97 deep, an ornament stands on a smaller foot.
  assert.deepEqual(footprint(room.things[0]), { x0: 12, x1: 42, d0: 18, d1: 115 });
  assert.equal(footprint(room.things[3]).d0, 24);
});

test("a chosen book is pulled up out of its row: its head and its side go along, and the room its light is worked out from stays as it is", () => {
  const book = (x: number, h: number, more: Partial<Standing> = {}): Standing => ({ ...DRY, x, w: 30, h, ...more });
  // Four stand left of the eye, where right sides are seen: that of the second is hidden by the third, which is as high. Behind a globe one stands right of the eye.
  const room = roomOf([book(12, 180), book(44, 160), book(76, 160), book(108, 150), { ...DRY, kind: "deco", ornament: "GLOBE", x: 150, w: 40, h: 60 }, book(300, 170)]);
  const sides = (of: Room) => sideFaces(of).map((face) => `${face.book}${face.right ? "r" : "l"}`).join(" ");
  const before = JSON.stringify(room);
  assert.equal(pulledOut(room, new Set()), room, "nobody is chosen: the very same room");
  assert.equal(sides(room), "0r 5l 2r 3r");
  // Pulled out by a finger's width its head is as high as that of a higher book, and its side shows over its neighbour.
  const out = pulledOut(room, new Set([1]));
  assert.equal(PULLED, 10);
  assert.deepEqual(topPlanes(out), [{ high: 150, books: [3] }, { high: 160, books: [2] }, { high: 170, books: [1, 5] }, { high: 180, books: [0] }]);
  assert.equal(sides(out), "0r 5l 1r 2r 3r");
  // Both of them: they are as high as each other again.
  assert.equal(sides(pulledOut(room, new Set([1, 2]))), "0r 5l 2r 3r");
  // The scene has every side from the start, and is told which of them show.
  assert.deepEqual(facingSides(room).map(({ book: n, shows }) => `${n} ${shows}`), ["0 true", "5 true", "1 false", "2 true", "3 true"]);
  // The light is kept by what the room is (Space.tsx): choosing never gets into that.
  assert.equal(JSON.stringify(room), before);
  assert.ok(!/pulledOut/.test(read("../src/components/Space.tsx")));
});

test("the depth of a chosen book follows its front, as far, in the same time and along the same curve", () => {
  const css = stylesheet("../src/app/globals.css");
  assert.match(rule(css, '.spine[aria-checked="true"]'), new RegExp(`translate: 0 -${PULLED}px;`));
  for (const book of [".spine", ".face-out", ".cover-link", ".cover-slot > .ribbon"]) assert.match(rule(css, book), new RegExp(`translate 0\\.${PULL_MS / 10}s ease-out`), book);
  assert.equal(pulledAfter(0, PULLED, 0), 0);
  assert.equal(pulledAfter(0, PULLED, PULL_MS), PULLED);
  assert.equal(pulledAfter(0, PULLED, 10_000), PULLED);
  // Points of cubic-bezier(0, 0, 0.58, 1), by its own formula: at the moment x(s) the height is y(s).
  for (const s of [0.1, 0.25, 0.5, 0.75, 0.9]) {
    const x = 3 * (1 - s) * s * s * 0.58 + s ** 3;
    const y = 3 * (1 - s) * s * s + s ** 3;
    assert.ok(Math.abs(pulledAfter(0, PULLED, x * PULL_MS) - y * PULLED) < 1e-3, `${s} of the curve`);
  }
  // Let go on its way, it goes back from where it is, and takes as much less time, as the browser has it.
  assert.equal(pulledAfter(5, 0, 0), 5);
  assert.equal(pulledAfter(5, 0, PULL_MS / 2), 0);
  assert.ok(pulledAfter(5, 0, PULL_MS / 4) > 0);
  // One that is where it is to be stays there.
  assert.equal(pulledAfter(PULLED, PULLED, 0), PULLED);
});

test("the mark of a chosen book stands out in every theme, and its row in the list can be read as well as the others", () => {
  const css = stylesheet("../src/app/globals.css");
  const mark = rule(css, ".chosen-mark");
  for (const part of [/width: 22px;/, /height: 22px;/, /background: var\(--primary\);/, /color: var\(--on-primary\);/, /box-shadow: 0 0 0 2px var\(--bg\);/, /pointer-events: none;/]) assert.match(mark, part);
  assert.match(rule(css, ".book-row.chosen"), /--muted: var\(--count\);\s*background: color-mix\(in srgb, var\(--accent\) 12%, var\(--bg\)\);/);
  assert.match(rule(css, ".book-row.chosen .status-word"), /color-mix\(in srgb, var\(--accent-text\) 80%, var\(--text\)\)/);
  assert.match(rule(css, ".book-row.chosen .star-on"), /color-mix\(in srgb, var\(--star-text\) 80%, var\(--text\)\)/);
  for (const preset of ALL_THEMES) {
    const palette = paletteOf(preset);
    const c = (name: string) => rgbOfCss(palette[name]);
    const row = mix(c("--bg"), c("--accent"), 0.12);
    const seen: [string, Parameters<typeof contrast>[0], Parameters<typeof contrast>[1], number][] = [
      ["the check on the mark", c("--on-primary"), c("--primary"), 3],
      ["the title", c("--text"), row, 4.5],
      ["the author", c("--count"), row, 4.5],
      ["the status", mix(c("--accent-text"), c("--text"), 0.2), row, 4.5],
      ["the stars", mix(c("--star-text"), c("--text"), 0.2), row, 3],
      ["the outline of a book that is away", c("--away"), row, 3],
    ];
    for (const [what, ink, ground, least] of seen) {
      const ratio = contrast(ink, ground);
      assert.ok(ratio >= least, `${preset.key}: ${what} has ${ratio.toFixed(2)}`);
    }
  }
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
  assert.match(shelves, /className="compartment"/);
  // Every row of the spine and the covers view, every empty shelf and every filler is a compartment with a board.
  assert.ok(!/<ShelfBoard wall|bookcase-grouped|shelf-section-wide/.test(shelves));
  assert.equal((shelves.match(/<Compartment /g) ?? []).length, 5);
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
  for (const key of WALL_KEYS) assert.equal(wallLook("willow", key).dark, WALLS.dark.includes(key), key);
  assert.deepEqual(THEME_WALLS, WALLS.themes);
  // Every one of the 18 themes has its wall, and a theme of one's own its light or dark one.
  assert.deepEqual(Object.keys(THEME_WALLS).sort(), THEME_PRESETS.map((p) => p.key).sort());
  for (const preset of THEME_PRESETS) assert.equal(themeWall(preset), WALLS.themes[preset.key], preset.key);
  assert.equal(themeWall(presetOfCustom(LIGHT_OWN)), WALLS.custom.light);
  assert.equal(themeWall(presetOfCustom(DARK_OWN)), WALLS.custom.dark);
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

test("the eleven kinds of wall are those of public/shelf/walls.json, each described once", () => {
  const painted = JSON.parse(read("../public/shelf/walls.json")) as { colours: { key: string; light: boolean }[]; walls: { key: string; paper: boolean; tile: number; open: boolean; light?: boolean; picture: string; normal: string | null; swatch: string }[] };
  assert.deepEqual(painted.colours.map((c) => c.key), [...WALL_KEYS]);
  assert.deepEqual(painted.colours.filter((c) => c.light).map((c) => c.key), [...LIGHT_WALLS]);
  assert.deepEqual(painted.walls.map((w) => w.key), [...WALL_KINDS]);
  assert.deepEqual(painted.walls.filter((w) => w.paper).map((w) => w.key), [...PAPERS]);
  for (const wall of painted.walls) {
    for (const colour of WALL_KEYS) {
      const look = wallLook(wall.key as WallKind, colour);
      const named = (name: string) => `/shelf/${name.replace("{colour}", colour)}`;
      assert.equal(look.picture, named(wall.picture), wall.key);
      assert.equal(look.normal, wall.normal === null ? null : named(wall.normal), wall.key);
      assert.equal(look.swatch, named(wall.swatch), wall.key);
      assert.equal(look.tile, wall.tile, wall.key);
      assert.equal(look.open, wall.open, wall.key);
      if (!wall.paper) assert.equal(look.dark, !wall.light, wall.key);
      else assert.equal(look.dark, !LIGHT_WALLS.includes(colour), `${wall.key} ${colour}`);
    }
  }
  // 4 wallpapers in 10 colours and 7 others, each with its picture, its relief, its swatch and its measured extremes.
  const all = allWalls();
  assert.equal(all.length, 47);
  assert.deepEqual(all.map((look) => look.id).sort(), Object.keys(WALL_EXTREMES).sort());
  for (const look of all) for (const file of [look.picture, look.swatch, ...(look.normal ? [look.normal] : [])]) assert.ok(existsSync(fileURLToPath(new URL(`../public${file}`, import.meta.url))), file);
});

test("the reader's kind of wall hangs in the colour of the theme or in their own; a word from a newer version is no choice", () => {
  const prefs = (theme: string, wall = "", wallpaper = "") => ({ theme, wall, wallpaper, customThemes: [] as CustomTheme[] });
  assert.equal(wallLookFor(prefs("paper"), false).id, "sage");
  assert.equal(wallLookFor(prefs("ember", "marble"), false).id, "marble-cocoa");
  assert.equal(wallLookFor(prefs("ember", "marble", "rose"), false).id, "marble-rose");
  assert.equal(wallLookFor(prefs("paper", "brick", "rose"), false).id, "brick");
  assert.equal(wallLookFor(prefs("paper", "hologram"), false).id, "sage");
  assert.equal(wallLookFor(prefs("paper", "night_sky"), false).open, true);
});

test("only the wall that hangs is ever asked for", () => {
  for (const preset of THEME_PRESETS) {
    for (const look of allWalls()) {
      const palette = paletteOf(preset, look);
      assert.equal(palette["--wall"], `url("${look.picture}")`, `${preset.key} ${look.id}`);
      assert.equal(palette["--wall-tile"], `${look.tile}px`);
      // The night sky is no wall: no shade falls on it, and no night.
      assert.equal(palette["--wall-shade"], look.open ? "0" : "1");
      if (look.open) assert.equal(palette["--wall-night"], "0");
    }
    assert.equal(paletteOf(preset)["--wall"], `url("/shelf/wall-${THEME_WALLS[preset.key]}.webp")`);
    // No veil and no glow over the wall any more: it is seen as it is.
    for (const gone of ["--wall-veil", "--wall-glow"]) assert.equal(gone in paletteOf(preset), false);
  }
  // A picture named in CSS is only fetched where it is used. The pictures are named once for the
  // light default and once for the dark one; everything else uses the token, so one wall is fetched.
  const css = stylesheet("../src/app/globals.css");
  assert.deepEqual(Array.from(css.matchAll(/wall-([a-z_]+)\.webp/g), (m) => m[1]), ["sage", "cocoa"]);
  const front = stylesheet("../src/app/front.css");
  assert.match(rule(front, ".front"), /--wall: url\("\/shelf\/wall-cocoa\.webp"\);/);
  assert.match(rule(front, ".front .paper"), /--wall: url\("\/shelf\/wall-sage\.webp"\);/);
  // Not a fixed background: phones ignore that.
  assert.ok(!/background-attachment/.test(css + front));
});

/** The themes the labels are tried in: the 18, and a light and a dark one of one's own. */
const ALL_THEMES: ThemePreset[] = [...THEME_PRESETS, presetOfCustom(LIGHT_OWN), presetOfCustom(DARK_OWN)];

test("words on the wall stand on paper labels and are easy to read over every point of every wall, in the dark of New Year and in the light of a burst", () => {
  const css = stylesheet("../src/app/globals.css");
  const plate = rule(css, ".on-wall .plate");
  // The page's colour, at least 88 percent of it, rounded 10px, 4 by 10 around the words, taking no room.
  assert.equal(PLATE_ALPHA, 0.88);
  for (const part of [/background: color-mix\(in srgb, var\(--bg\) var\(--plate-alpha\), transparent\);/, /border-radius: 10px;/, /padding: 4px 10px;/, /margin: -4px -10px;/, /--muted: var\(--plate-muted\);/]) assert.match(plate, part);
  assert.match(rule(css, ".on-wall .shelf-heading .icon-btn"), /background: color-mix\(in srgb, var\(--bg\) var\(--plate-alpha\), transparent\);/);
  assert.match(rule(css, ".on-wall .chip:not(.chip-on)"), /background: var\(--bg\);\s*color: var\(--plate-muted\);/);
  // The bar at the top is no wall at all.
  assert.match(rule(css, ".topbar"), /background: var\(--bg\);/);
  // What stands on the wall has a label: the greeting, the count, the names of the shelves, the words of an empty shelf.
  const page = read("../src/components/ShelfPage.tsx");
  const shelves = read("../src/components/Shelves.tsx");
  assert.match(page, /<div className="greeting" data-testid="greeting">\s*<div className="plate">/);
  assert.match(page, /data-testid="book-count">\s*<span className="plate muted">/);
  assert.match(page, /data-testid="nothing-matches">\s*<span className="plate muted">/);
  assert.match(shelves, /<h2 className="plate">/);
  assert.match(shelves, /<p className="plate muted" data-testid=\{`empty-shelf-\$\{section\.key\}`\}>/);
  assert.ok(Math.abs(WALL_SHADES.top - (1 - (1 - COMPARTMENT_SHADE.dim) * (1 - COMPARTMENT_SHADE.top) * (1 - COMPARTMENT_SHADE.right))) < 1e-9);
  for (const preset of ALL_THEMES) {
    for (const look of allWalls()) {
      const palette = paletteOf(preset, look);
      const c = (name: string) => rgbOfCss(palette[name]);
      const alpha = plateAlpha(preset, look);
      assert.equal(palette["--plate-alpha"], `${Math.round(alpha * 100)}%`);
      assert.ok(alpha >= PLATE_ALPHA && alpha <= 1);
      for (const ground of plateGrounds(c("--bg"), look, alpha)) {
        for (const ink of ["--text", "--plate-muted"]) {
          const ratio = contrast(c(ink), ground);
          assert.ok(ratio >= 4.5, `${preset.key} on ${look.id}: ${ink} on a label is ${ratio.toFixed(2)}`);
        }
      }
      // The number beside a name has a ground of its own.
      assert.ok(contrast(c("--count"), c("--tile")) >= 4.5, `${preset.key} on ${look.id}: the number beside a name`);
      // The quieter ink on a label is still quieter than the text.
      assert.ok(contrast(c("--plate-muted"), c("--bg")) <= contrast(c("--text"), c("--bg")), `${preset.key} on ${look.id}: quieter than the text`);
    }
    // The chips are filled, so the words on them are as easy to read as anywhere.
    const palette = paletteOf(preset);
    const c = (name: string) => rgbOfCss(palette[name]);
    assert.ok(contrast(c("--plate-muted"), c("--bg")) >= 4.5, `${preset.key}: a chip`);
    if (!preset.key.startsWith("custom:")) assert.ok(contrast(c("--text"), c("--secondary-container")) >= 4.5, `${preset.key}: the chosen chip`);
  }
});

test("the dashed outline of an away book can be seen in a compartment on every wall in every theme", () => {
  // The dashes lie on a strip of the page's colour, 72 percent of it over the wall (globals.css,
  // .spine.away, and the same ring around a book face out or a cover).
  const css = stylesheet("../src/app/globals.css");
  assert.equal(AWAY_STRIP, 0.72);
  assert.match(rule(css, ".spine.away"), /inset 0 0 0 2px color-mix\(in srgb, var\(--bg\) 72%, transparent\)/);
  for (const selector of [".face-out.away", ".cover-link.away"]) assert.match(rule(css, selector), /0 0 0 5px color-mix\(in srgb, var\(--bg\) 72%, transparent\)/, selector);
  for (const preset of ALL_THEMES) {
    for (const look of allWalls()) {
      const palette = paletteOf(preset, look);
      const bg = rgbOfCss(palette["--bg"]);
      const line = rgbOfCss(palette["--away"]);
      // From the dimmed middle of a compartment to its darkest bottom corner, at the darkest and the lightest point of the wall.
      for (const shade of [WALL_SHADES.dim, WALL_SHADES.bottom]) {
        for (const ground of wallGrounds(look, shade)) {
          const ratio = contrast(line, mix(ground, bg, AWAY_STRIP));
          assert.ok(ratio >= 3, `${preset.key} on ${look.id}: the outline at ${ground.map(Math.round).join(",")} is ${ratio.toFixed(2)}`);
        }
      }
    }
  }
});

test("the shade of a compartment is the same on both paths, and so are the creases between books", () => {
  // What the scene draws with (scene.ts) and what the stylesheet draws where the scene is not there.
  const { dim, top, left, right, bottom, reach } = COMPARTMENT_SHADE;
  const shade = rule(stylesheet("../src/app/globals.css"), ".wall-shade");
  assert.match(shade, new RegExp(`rgba\\(0, 0, 0, ${dim}\\);`));
  for (const [strength, far] of [[top, reach.top], [left, reach.left], [right, reach.right], [bottom, reach.bottom]] as const) {
    // On the wall as it is painted, which is seen 0.865 as large, begun 6 beyond the opening.
    const end = Math.round((6 + far / WALL_SCALE) * 10) / 10;
    assert.match(shade, new RegExp(`rgba\\(0, 0, 0, ${strength}\\) 6px, rgba\\(0, 0, 0, 0\\) ${end}px`), `${strength}`);
  }
  const crease = rule(stylesheet("../src/app/globals.css"), ".creased::before");
  for (const part of [/left: -2px;/, /width: 2px;/, /height: var\(--crease\);/, /linear-gradient\(rgba\(0, 0, 0, 0\.42\), rgba\(0, 0, 0, 0\.42\)\)/]) assert.match(crease, part);
});

test("nothing of the wall or the bookcase moves where movement is not wanted", () => {
  const css = stylesheet("../src/app/globals.css");
  const moving = css.slice(css.indexOf("@media (prefers-reduced-motion: no-preference)"), css.indexOf("@media (prefers-reduced-motion: reduce)"));
  for (const [, selector, body] of css.matchAll(/([^{}]+)\{([^{}]*)\}/g)) {
    if (!/\.(shelf-wall|snow-wall|board|case|case-[a-z]+|compartment|room|face|plane|plate|light|glow|flame|ornament|mote|drift|cursor|breath|sand|wisp|creased)\b/.test(selector)) continue;
    if (/animation(-name)?\s*:/.test(body)) assert.ok(moving.includes(selector.trim()), `moves outside the block for movement: ${selector.trim()}`);
  }
  // Everything that moves by itself is started by the space of the shelf only on a lively shelf.
  const page = read("../src/components/ShelfPage.tsx");
  assert.match(page, /prefs\.motion/);
  assert.match(read("../src/components/motion.ts"), /prefers-reduced-motion: reduce/);
});
