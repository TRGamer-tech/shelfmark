// The festive season (src/lib/festive.ts): which days are in it and which have a greeting,
// against the table of the contract (supabase/samples/festive-season.json), the fairy
// lights of a board, and that the stylesheet keeps the decoration quiet where movement is
// not wanted.

import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { fromIsoDate, toIsoDate } from "../src/lib/dates.ts";
import { BULB_COLOURS, BULB_SPACING, bulbsFor, festiveGreeting, festiveGreetingKey, firstAdvent, isFestiveDay } from "../src/lib/festive.ts";
import { STRINGS } from "../src/i18n/index.ts";
import { THEME_PRESETS, contrast, mix, paletteOf, rgbOfCss } from "../src/lib/theme.ts";
import { sample } from "./helpers.ts";

const table = JSON.parse(sample("festive-season.json")) as {
  firstAdvent: Record<string, string>;
  cases: { day: string; festive: boolean; greeting: "christmas" | "newYearsEve" | "newYear" | null }[];
};
const day = (iso: string) => {
  const epochDay = fromIsoDate(iso);
  assert.ok(epochDay !== null, iso);
  return epochDay;
};

test("the season and the greeting of every day are what the table of the contract says", () => {
  assert.equal(table.cases.length, 104);
  for (const c of table.cases) {
    assert.equal(isFestiveDay(day(c.day)), c.festive, `${c.day} in the season`);
    assert.equal(festiveGreeting(day(c.day)), c.greeting, `${c.day} greeting`);
  }
});

test("the first Sunday of Advent is the fourth Sunday before Christmas Day", () => {
  for (const [year, first] of Object.entries(table.firstAdvent)) assert.equal(toIsoDate(firstAdvent(Number(year))), first, year);
  // Christmas Eve on a Sunday is the fourth Sunday of Advent itself, so the first one falls late.
  assert.equal(toIsoDate(firstAdvent(2028)), "2028-12-03");
  // Christmas Day on a Sunday puts the first one as early as it gets.
  assert.equal(toIsoDate(firstAdvent(2022)), "2022-11-27");
  // From then on, without a gap, to 6 January; the next day it is over.
  for (const year of [2026, 2028, 2030]) {
    for (let d = firstAdvent(year); d <= day(`${year + 1}-01-06`); d++) assert.ok(isFestiveDay(d), toIsoDate(d));
    assert.equal(isFestiveDay(firstAdvent(year) - 1), false);
    assert.equal(isFestiveDay(day(`${year + 1}-01-07`)), false);
  }
  // Nothing of it in the middle of the year.
  for (const iso of ["2026-03-01", "2026-07-15", "2026-11-01"]) assert.equal(isFestiveDay(day(iso)), false, iso);
});

test("every greeting of the day has its words, with and without a name, in both languages", () => {
  for (const greeting of ["christmas", "newYearsEve", "newYear"] as const) {
    for (const withName of [false, true]) {
      const key = festiveGreetingKey(greeting, withName);
      for (const lang of ["en", "de"] as const) {
        assert.ok(key in STRINGS[lang], `${lang} ${key}`);
        assert.equal(STRINGS[lang][key].includes("%1$s"), withName, `${lang} ${key}`);
      }
    }
  }
  assert.equal(STRINGS.en.greeting_christmas_name, "Merry Christmas, %1$s");
});

test("the bulbs of a board hang evenly, never two alike side by side, and twinkle slowly", () => {
  for (const width of [120, 343, 800, 1500, 3200]) {
    const bulbs = bulbsFor(width);
    // About one bulb every so many pixels, and at least two on the shortest board.
    assert.ok(Math.abs(bulbs.length - width / BULB_SPACING) <= 1 || bulbs.length === 2, `${width}: ${bulbs.length} bulbs`);
    bulbs.forEach((bulb, i) => {
      assert.ok(bulb.at > 0 && bulb.at < 1);
      assert.ok(Number.isInteger(bulb.colour) && bulb.colour >= 0 && bulb.colour < BULB_COLOURS);
      // A twinkle there and back takes 2.5 to 5 seconds, as in the app: no bulb changes more than twice a second, by far.
      assert.ok(bulb.period >= 2.5 && bulb.period < 5, `period ${bulb.period}`);
      assert.ok(bulb.shift <= 0 && bulb.shift > -5);
      const next = bulbs[i + 1];
      if (!next) return;
      assert.ok(next.at > bulb.at);
      // Neighbours differ in colour and in rhythm, so that the string never blinks in step.
      assert.notEqual(next.colour, bulb.colour, `${width}: bulbs ${i} and ${i + 1}`);
      assert.notEqual(next.period.toFixed(2), bulb.period.toFixed(2), `${width}: rhythm of bulbs ${i} and ${i + 1}`);
    });
    // All colours are used once there are enough bulbs.
    if (bulbs.length >= 10) assert.equal(new Set(bulbs.map((b) => b.colour)).size, BULB_COLOURS);
    // The same board always gets the same lights.
    assert.deepEqual(bulbsFor(width), bulbs);
  }
});

test("the snow can be seen in every theme, white on a dark wall and a cool grey on a light one, and never as strong as the words", () => {
  for (const preset of THEME_PRESETS) {
    const palette = paletteOf(preset);
    const snow = palette["--snow"].split(",").map(Number) as [number, number, number];
    const page = rgbOfCss(palette["--bg"]);
    // What a flake looks like on the wall, see-through as it is drawn.
    const seen = contrast(mix(page, snow, Number(palette["--snow-alpha"])), page);
    if (palette["color-scheme"] === "dark") assert.ok(seen >= 3, `${preset.key}: a flake on the wall is ${seen.toFixed(2)}`);
    // On a light wall white would be lost: a grey that is seen, softly, as the app draws it.
    else assert.ok(seen >= 1.4 && seen < 3, `${preset.key}: a flake on the wall is ${seen.toFixed(2)}`);
    assert.ok(seen < contrast(rgbOfCss(palette["--text"]), page), `${preset.key}: the snow is quieter than the words`);
  }
});

test("the decoration keeps still where no movement is wanted, and stays out of the way", () => {
  const css = readFileSync(fileURLToPath(new URL("../src/app/globals.css", import.meta.url)), "utf8").replace(/\/\*[\s\S]*?\*\//g, "");
  const moving = css.slice(css.indexOf("@media (prefers-reduced-motion: no-preference)"), css.indexOf("@media (prefers-reduced-motion: reduce)"));
  const rules = (selectorPart: string) => Array.from(css.matchAll(/([^{}]+)\{([^}]*)\}/g)).filter(([, selector]) => selector.includes(selectorPart));
  // The lights twinkle and the snow falls only inside the block for those who want movement,
  // and only where the lively shelf is not switched off.
  for (const [selector, body] of [...rules(".fairy-bulb"), ...rules(".flake"), ...rules(".snow")]) {
    if (!/animation\s*:|display:\s*block/.test(body)) continue;
    assert.ok(moving.includes(selector.trim()), `moves outside the block for movement: ${selector.trim()}`);
    assert.match(selector, /html\[data-motion="on"\]/, selector.trim());
  }
  assert.match(moving, /\.fairy-bulb\s*\{\s*animation: twinkle/);
  assert.match(moving, /\.flake\s*\{\s*animation: snowfall/);
  // Without movement there is no snow at all.
  assert.match(css, /\.snow\s*\{[^}]*display: none;/);
  // Nothing of it can be clicked or catches the pointer.
  for (const name of [".snow", ".fairy-lights"]) assert.match(css, new RegExp(`\\${name}\\s*\\{[^}]*pointer-events: none;`), name);
  // A screen reader hears none of it.
  const shelves = readFileSync(fileURLToPath(new URL("../src/components/Shelves.tsx", import.meta.url)), "utf8");
  assert.match(shelves, /className="fairy-lights" aria-hidden="true"/);
  const page = readFileSync(fileURLToPath(new URL("../src/components/ShelfPage.tsx", import.meta.url)), "utf8");
  assert.match(page, /className=\{wall \? "snow snow-wall" : "snow"\} aria-hidden="true"/);
});
