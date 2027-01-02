import assert from "node:assert/strict";
import { readFileSync, readdirSync } from "node:fs";
import { test } from "node:test";
import type { IndexColour } from "../src/lib/paper.ts";
import { FITS, HIGHLIGHTERS, INK_TILE, KEEP, TALLY_MOST, barCode, bindingOf, chance, code39, cutOutline, dyeOf, finishOf, fitStep, highlighterOf, markerStrokes, sealSize, stampTilt, stampWorn, tallyMarks, tierText, tiltOf } from "../src/lib/paper.ts";
import type { Rgb, ThemePreset } from "../src/lib/theme.ts";
import { THEME_PRESETS, contrast, cssOf, hsvOfRgb, luminance, mix, paletteOf, rgbOfCss } from "../src/lib/theme.ts";

const css = readFileSync(new URL("../src/app/paper.css", import.meta.url), "utf8");

/** The colours a rule of the stylesheet sets, by the names of its variables. */
function colours(selector: string): Record<string, string> {
  const start = css.indexOf(`${selector} {\n`);
  assert.ok(start >= 0, `no rule for ${selector}`);
  return Object.fromEntries(Array.from(css.slice(start, css.indexOf("\n}", start)).matchAll(/(--[a-z-]+): (#[0-9a-f]{6});/g), (match) => [match[1], match[2]]));
}
const day = colours('[data-light="day"]');
const LIGHTS = { day, night: { ...day, ...colours('[data-light="night"]') } };
const INDEX = Object.keys(KEEP) as IndexColour[];

// ---- the binding ----

test("every theme has a binding, and one of the reader's own gets it from its accent", () => {
  for (const preset of THEME_PRESETS) assert.equal(paletteOf(preset)["--binding"], cssOf(bindingOf(preset)), preset.key);
  assert.deepEqual(
    ["paper", "forest", "mint", "ocean", "midnight", "sky", "plum", "rose", "graphite"].map((key) => cssOf(bindingOf(THEME_PRESETS.find((p) => p.key === key) as ThemePreset))),
    ["#7e1d19", "#1e4e34", "#0e544e", "#104e58", "#1c2c5c", "#18487c", "#4c2668", "#862042", "#36343a"],
  );
  const own = (accent: Rgb): Rgb => bindingOf({ ...THEME_PRESETS[0], key: "custom:1", accent });
  // As deep as the others, in the hue of the accent.
  for (const accent of [[229, 135, 63], [38, 160, 140], [207, 86, 121], [52, 140, 210], [120, 200, 60]] as Rgb[]) {
    const binding = own(accent);
    assert.ok(Math.abs(hsvOfRgb(binding)[0] - hsvOfRgb(accent)[0]) < 2, `the hue of ${accent}`);
    assert.ok(Math.max(...binding) + Math.min(...binding) <= 139 && Math.max(...binding) + Math.min(...binding) >= 136, `the lightness of ${binding}`);
  }
  assert.deepEqual(own([140, 135, 130]), [54, 52, 58], "a grey accent");
  // What is written on leather and silk is gold.
  for (const preset of THEME_PRESETS) for (const light of ["day", "night"] as const) assert.ok(contrast(rgbOfCss("#f0cd7c"), finishOf("leather", light, bindingOf(preset))) >= 4.5, `gold on ${preset.key} by ${light}`);
});

// ---- papers and inks ----

test("the dyes in the stylesheet show the papers in their colours", () => {
  for (const [light, colour] of Object.entries(LIGHTS)) {
    for (const paper of ["white", "book", "card", "manila", ...INDEX]) assert.equal(colour[`--dye-${paper}`], cssOf(dyeOf(rgbOfCss(colour[`--paper-${paper}`]))), `${paper} by ${light}`);
  }
  // White cannot be lighter than white. It keeps its hue then.
  assert.deepEqual(dyeOf([255, 250, 240]), [255, 250, 240]);
});

test("every ink can be read on every paper it is used on", () => {
  for (const [light, colour] of Object.entries(LIGHTS)) {
    const ratio = (ink: string, paper: string) => contrast(rgbOfCss(colour[ink]), rgbOfCss(colour[`--paper-${paper}`]));
    for (const ink of ["--ink", "--ink-soft", "--ink-faint", "--ink-card-head", "--ink-hand", "--ink-hand-old", "--ink-red", "--ink-green", "--ink-stamp", "--ink-stamp-red", "--ink-stamp-blue", "--ink-lead"]) {
      for (const paper of ["white", "book", "card"]) assert.ok(ratio(ink, paper) >= 4.5, `${ink} on ${paper} by ${light}: ${ratio(ink, paper).toFixed(2)}`);
    }
    // The cards of the index are darker, and their quieter inks with them.
    for (const card of INDEX) {
      assert.ok(ratio("--ink", card) >= 6, `ink on ${card} by ${light}`);
      for (const ink of ["--ink-soft", "--ink-faint", "--ink-card-head", "--ink-red"]) {
        const seen = contrast(mix(rgbOfCss(colour["--ink"]), rgbOfCss(colour[ink]), KEEP[card] / 100), rgbOfCss(colour[`--paper-${card}`]));
        assert.ok(seen >= 4.5, `${ink} on ${card} by ${light}: ${seen.toFixed(2)}`);
      }
    }
  }
  assert.ok(luminance(rgbOfCss(LIGHTS.night["--paper-white"])) < luminance(rgbOfCss(day["--paper-white"])), "a paper under a lamp is darker");
});

// ---- chance ----

test("chance is the same for the same thing, here and in the app", () => {
  // "Anna".hashCode() is 2045632: the counter begins with one more.
  const next = chance("Anna");
  assert.equal(next(), ((2045633 * 16807) % 2147483647) / 2147483647);
  assert.equal(chance("")(), 16807 / 2147483647);
  const [once, again] = [chance("Dune"), chance("Dune")];
  for (let i = 0; i < 50; i++) {
    const number = once();
    assert.equal(number, again());
    assert.ok(number > 0 && number < 1);
  }
});

test("a slip is turned by at most .9 degrees, each always by the same", () => {
  const tilts = Array.from({ length: 400 }, (_, i) => tiltOf(`slip ${i}`));
  assert.ok(tilts.every((tilt) => Math.abs(tilt) <= 0.9));
  assert.equal(new Set(tilts.map((tilt) => tilt.toFixed(2))).size, 21, "all 21 of them come");
  assert.equal(tiltOf(17), tiltOf("17"), "a number counts as it is written");
});

test("a stamp is 1 to 4 degrees crooked, and never thin in the same places as the next", () => {
  const dates = Array.from({ length: 200 }, (_, i) => `${i}. DEZ. 2026`);
  for (const date of dates) {
    const tilt = Math.abs(stampTilt(date));
    assert.ok(tilt >= 1 && tilt <= 4, `${date}: ${tilt}`);
    assert.ok(stampWorn(date).every((offset) => offset <= 0 && offset > -INK_TILE));
  }
  assert.ok(dates.some((date) => stampTilt(date) < 0) && dates.some((date) => stampTilt(date) > 0));
});

// ---- drawn by hand ----

test("tally marks: four strokes and a fifth across them, near where they belong", () => {
  for (const count of [1, 4, 5, 23, TALLY_MOST]) {
    const { path, width } = tallyMarks(count, "goal");
    const strokes = Array.from(path.matchAll(/M(-?[\d.]+) (-?[\d.]+)L(-?[\d.]+) (-?[\d.]+)/g), (stroke) => stroke.slice(1).map(Number));
    assert.equal(strokes.length, count);
    assert.equal(width, Math.floor(count / 5) * 29 + (count % 5) * 5 + 4);
    strokes.forEach(([x0, y0, x1, y1], i) => {
      const group = Math.floor(i / 5) * 29;
      const across = i % 5 === 4;
      const from = across ? [group - 1, 13, group + 21, 4] : [group + (i % 5) * 5, 2, group + (i % 5) * 5, 16];
      [x0, y0, x1, y1].forEach((at, k) => assert.ok(Math.abs(at - from[k]) <= 1.01, `stroke ${i} of ${count}`));
    });
  }
  assert.equal(tallyMarks(7, "a").path, tallyMarks(7, "a").path);
  assert.notEqual(tallyMarks(7, "a").path, tallyMarks(7, "b").path);
});

test("the highlighter goes over the ends of every line, and its colour comes from the quote", () => {
  const lines = [0, 25, 50].map((top) => ({ left: 0, right: 270 - top, top, bottom: top + 23.5 }));
  const { strokes, ends } = markerStrokes(lines, "quote");
  const begins = Array.from(strokes.matchAll(/M(-?[\d.]+) (-?[\d.]+)q1-2 4-2L(-?[\d.]+)/g), (stroke) => stroke.slice(1).map(Number));
  assert.equal(begins.length, 3);
  begins.forEach(([left, top, right], i) => {
    assert.ok(left <= -3 && left >= -7, `begins ${left} before the line`);
    assert.ok(right + 2 >= lines[i].right + 3 && right + 2 <= lines[i].right + 8, `ends ${right + 2 - lines[i].right} after it`);
    assert.ok(top - 1.5 >= lines[i].top + 4 && top - 1.5 <= lines[i].top + 5.5);
  });
  assert.equal(ends.split("z").length - 1, 3);
  assert.deepEqual(new Set(Array.from({ length: 40 }, (_, i) => highlighterOf(i))), new Set(HIGHLIGHTERS));
});

test("the scissors never go further than 3.5 off", () => {
  for (let i = 0; i < 300; i++) {
    const outline = cutOutline(322, 180, `quote ${i}`);
    assert.equal(outline.length, 26);
    for (const [x, y] of outline) assert.ok(Math.min(x, 322 - x, y, 180 - y) >= 0 && Math.min(x, 322 - x, y, 180 - y) <= 3.5, `${x} ${y}`);
  }
});

// ---- the bar code ----

/** Code 39 as the readers know it: nine elements a sign, a bit for each, 1 for a wide one. */
const SIGNS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ-. $/+%*";
const BITS = [
  0x034, 0x121, 0x061, 0x160, 0x031, 0x130, 0x070, 0x025, 0x124, 0x064, 0x109, 0x049, 0x148, 0x019, 0x118, 0x058, 0x00d, 0x10c, 0x04c, 0x01c, 0x103, 0x043,
  0x142, 0x013, 0x112, 0x052, 0x007, 0x106, 0x046, 0x016, 0x181, 0x0c1, 0x1c0, 0x091, 0x190, 0x0d0, 0x085, 0x184, 0x0c4, 0x0a8, 0x0a2, 0x08a, 0x02a, 0x094,
];

/** Reads a bar code as it is drawn: looks along it for dark and light, and goes by nothing else. */
function read({ path, width }: { path: string; width: number }): string {
  const dark = new Array<boolean>(width * 4).fill(false);
  for (const [, x, wide] of path.matchAll(/M(\d+) 0h(\d+)v1h-\d+z/g)) dark.fill(true, Number(x) * 4, (Number(x) + Number(wide)) * 4);
  const runs: { dark: boolean; long: number }[] = [];
  for (const each of dark) {
    const last = runs.at(-1);
    if (last && last.dark === each) last.long++;
    else runs.push({ dark: each, long: 1 });
  }
  assert.ok(runs[0].dark && runs.at(-1)?.dark, "it begins and ends with a bar");
  const middle = (Math.min(...runs.map((run) => run.long)) + Math.max(...runs.map((run) => run.long))) / 2;
  let text = "";
  for (let i = 0; i < runs.length; i += 10) {
    const bits = runs.slice(i, i + 9).reduce((all, run) => all * 2 + (run.long > middle ? 1 : 0), 0);
    assert.ok(BITS.includes(bits), `nine elements that are no sign: ${bits.toString(2)}`);
    text += SIGNS[BITS.indexOf(bits)];
  }
  return text;
}

test("the bar code of a library card is read as what it says", () => {
  assert.equal(new Set(BITS).size, SIGNS.length);
  for (const text of ["K7PQM-3XTRA", "0123456789", "ABCDEFGHIJKLM", "NOPQRSTUVWXYZ", "-. $/+%"]) assert.equal(read(barCode(text)), `*${text}*`);
  assert.equal(read(barCode("k7pqm")), "*K7PQM*", "in capitals");
  assert.equal(read(barCode("A*Ü1")), "*A1*", "without what it does not know");
  // Three of nine elements are wide, twice as wide as the others, and between two signs is one narrow gap.
  assert.equal(code39("A").length, 3 * 9 + 2);
  assert.equal(barCode("K7PQM-3XTRA").width, 13 * 12 + 12);
});

// ---- on things of a fixed size ----

test("words that are too long get smaller by steps, down to three quarters", () => {
  assert.equal(fitStep(100, 100), 1);
  assert.equal(fitStep(100, 99), 0.95);
  assert.equal(fitStep(100, 80), 0.8);
  assert.equal(fitStep(100, 20), 0.75);
  assert.equal(FITS.at(-1), 0.75);
});

test("the numbers on the seals", () => {
  assert.deepEqual([1, 50, 100, 1000, 10_000, 50_000].map(tierText), ["1", "50", "100", "1000", "10\u202F000", "50\u202F000"]);
  assert.deepEqual([1, 50, 100, 1000, 10_000].map((tier) => sealSize(tierText(tier))), [20, 20, 17, 13.5, 12]);
});

test("what comes and goes before a word leaves the word in an element of its own, so that a translated page stays whole", () => {
  // A browser that translates wraps every bare text. An element that is put before such a text then has no place to go to (components/paper/marks.tsx, Circled).
  const folder = new URL("../src/", import.meta.url);
  const pages = readdirSync(folder, { recursive: true, encoding: "utf8" }).filter((name) => name.endsWith(".tsx"));
  let circles = 0;
  for (const name of pages) {
    const source = readFileSync(new URL(name, folder), "utf8").replace(/\{\/\*[\s\S]*?\*\/\}/g, "");
    for (const match of source.matchAll(/<PencilCircle \/> : null\}\s*([\s\S]{0,40})/g)) {
      circles++;
      assert.match(match[1], /^(<|\{\w+ \? <)/, `${name}: a bare text behind the circle: ${match[1]}`);
    }
  }
  assert.ok(circles >= 6, `${circles} circles looked at`);
});
