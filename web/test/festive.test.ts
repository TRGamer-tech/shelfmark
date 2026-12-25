// The festive season (src/lib/festive.ts): which days are in it, in which phase, and which
// have a greeting, against the table of the contract (supabase/samples/festive-season.json),
// the fairy lights of a board, the fireworks on the wall and the confetti on the boards of
// New Year's Eve, and that the stylesheet keeps the decoration quiet where movement is not
// wanted.

import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { fromIsoDate, toIsoDate } from "../src/lib/dates.ts";
import type { FestivePhase } from "../src/lib/festive.ts";
import {
  BOARD_TOP,
  BULB_COLOURS,
  BULB_SPACING,
  BURST_MARGIN,
  BURST_RADIUS,
  BURST_RAYS,
  BURST_SINK,
  BURST_TIMING,
  BURST_WAIT,
  CONFETTI_OVERHANG,
  FIREWORK_COLOURS,
  FIREWORK_NAMES,
  STILL_BURSTS,
  STILL_RADIUS,
  bulbsFor,
  burstWait,
  confettiCount,
  confettiFor,
  festiveGreeting,
  festiveGreetingKey,
  festivePhase,
  fireworkSlots,
  firstAdvent,
  isFestiveDay,
  randomBurst,
  raysOf,
  seeded,
} from "../src/lib/festive.ts";
import { STRINGS } from "../src/i18n/index.ts";
import { THEME_PRESETS, WALL_EXTREMES, WALL_KEYS, contrast, isDark, isDarkWall, mix, paletteOf, rgbOfCss, wallVeil } from "../src/lib/theme.ts";
import { grainOffset } from "../src/lib/wood.ts";
import { sample } from "./helpers.ts";

const table = JSON.parse(sample("festive-season.json")) as {
  firstAdvent: Record<string, string>;
  cases: { day: string; festive: boolean; phase: FestivePhase | null; greeting: "christmas" | "newYearsEve" | "newYear" | null }[];
};
const day = (iso: string) => {
  const epochDay = fromIsoDate(iso);
  assert.ok(epochDay !== null, iso);
  return epochDay;
};

test("the season, its phase and the greeting of every day are what the table of the contract says", () => {
  assert.equal(table.cases.length, 110);
  for (const c of table.cases) {
    assert.equal(isFestiveDay(day(c.day)), c.festive, `${c.day} in the season`);
    assert.equal(festivePhase(day(c.day)), c.phase, `${c.day} phase`);
    assert.equal(festiveGreeting(day(c.day)), c.greeting, `${c.day} greeting`);
  }
  // Every phase is in the table, and the first Sunday of Advent in November as well as in December.
  assert.deepEqual(new Set(table.cases.map((c) => c.phase)), new Set(["christmas", "newYear", "winter", null]));
});

test("the phases follow each other without a gap: christmas until 26 December, then winter, New Year on 31 December and 1 January, winter to 6 January", () => {
  for (const year of [2025, 2026, 2027, 2028, 2030, 2032]) {
    const phases: string[] = [];
    for (let d = firstAdvent(year) - 1; d <= day(`${year + 1}-01-07`); d++) {
      const phase = festivePhase(d);
      // The season and its phase never disagree.
      assert.equal(phase !== null, isFestiveDay(d), toIsoDate(d));
      if (phases[phases.length - 1] !== String(phase)) phases.push(String(phase));
    }
    assert.deepEqual(phases, ["null", "christmas", "winter", "newYear", "winter", "null"], String(year));
    assert.equal(festivePhase(firstAdvent(year)), "christmas", `${year}: the first Sunday of Advent`);
    assert.equal(festivePhase(day(`${year}-12-26`)), "christmas", `${year}: 26 December`);
    assert.equal(festivePhase(day(`${year}-12-27`)), "winter", `${year}: 27 December, the lights are gone`);
    assert.equal(festivePhase(day(`${year}-12-30`)), "winter", `${year}: 30 December`);
    assert.equal(festivePhase(day(`${year}-12-31`)), "newYear", `${year}: 31 December`);
    assert.equal(festivePhase(day(`${year + 1}-01-01`)), "newYear", `${year + 1}: 1 January`);
    assert.equal(festivePhase(day(`${year + 1}-01-02`)), "winter", `${year + 1}: 2 January`);
    assert.equal(festivePhase(day(`${year + 1}-01-06`)), "winter", `${year + 1}: 6 January`);
  }
  for (const iso of ["2026-03-01", "2026-07-15", "2026-11-01"]) assert.equal(festivePhase(day(iso)), null, iso);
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

test("the snow can be seen on every wall in every theme, white on a dark wall and a cool grey on a light one, and never as strong as the words", () => {
  for (const preset of THEME_PRESETS) {
    const page = rgbOfCss(paletteOf(preset)["--bg"]);
    for (const wall of WALL_KEYS) {
      const palette = paletteOf(preset, wall);
      // On the wall the wall decides, not the theme ("The wall" in the contract).
      const onDark = isDarkWall(wall);
      assert.equal(palette["--snow"], onDark ? "244, 247, 251" : "143, 163, 184", `${preset.key} on ${wall}`);
      assert.equal(palette["--snow-alpha"], onDark ? "0.65" : "0.5", `${preset.key} on ${wall}`);
      const snow = palette["--snow"].split(",").map(Number) as [number, number, number];
      // What a flake looks like where the wall is most like it: a dark wall at its darkest, a light one at its lightest, under the veil.
      const ground = mix(WALL_EXTREMES[wall][onDark ? 0 : 1], page, wallVeil(isDark(preset), wall));
      const seen = contrast(mix(ground, snow, Number(palette["--snow-alpha"])), ground);
      if (onDark) assert.ok(seen >= 3, `${preset.key} on ${wall}: a flake on the wall is ${seen.toFixed(2)}`);
      // On a light wall white would be lost: a grey that is seen, softly, as the app draws it, also where a dark page veils the wall a little.
      else assert.ok(seen >= 1.3, `${preset.key} on ${wall}: a flake on the wall is ${seen.toFixed(2)}`);
      // In the list the snow falls on the page, and the page decides.
      assert.equal(palette["--snow-page"], isDark(preset) ? "244, 247, 251" : "143, 163, 184", preset.key);
      assert.equal(palette["--snow-page-alpha"], isDark(preset) ? "0.65" : "0.5", preset.key);
    }
    const palette = paletteOf(preset);
    const flake = palette["--snow-page"].split(",").map(Number) as [number, number, number];
    const seen = contrast(mix(page, flake, Number(palette["--snow-page-alpha"])), page);
    if (isDark(preset)) assert.ok(seen >= 3, `${preset.key}: a flake on the page is ${seen.toFixed(2)}`);
    else assert.ok(seen >= 1.4 && seen < 3, `${preset.key}: a flake on the page is ${seen.toFixed(2)}`);
    assert.ok(seen < contrast(rgbOfCss(palette["--text"]), page), `${preset.key}: the snow is quieter than the words`);
  }
  const css = readFileSync(fileURLToPath(new URL("../src/app/globals.css", import.meta.url)), "utf8").replace(/\/\*[\s\S]*?\*\//g, "");
  assert.match(css, /\.snow \{\s*--flake: var\(--snow-page\);\s*--flake-alpha: var\(--snow-page-alpha\);/);
  assert.match(css, /\.snow-wall \{\s*--flake: var\(--snow\);\s*--flake-alpha: var\(--snow-alpha\);/);
  assert.match(css, /\.flake \{[^}]*background: rgba\(var\(--flake\), var\(--flake-alpha\)\);/);
});

test("the decoration keeps still where no movement is wanted, and stays out of the way", () => {
  const css = readFileSync(fileURLToPath(new URL("../src/app/globals.css", import.meta.url)), "utf8").replace(/\/\*[\s\S]*?\*\//g, "");
  const moving = css.slice(css.indexOf("@media (prefers-reduced-motion: no-preference)"), css.indexOf("@media (prefers-reduced-motion: reduce)"));
  const rules = (selectorPart: string) => Array.from(css.matchAll(/([^{}]+)\{([^}]*)\}/g)).filter(([, selector]) => selector.includes(selectorPart));
  // The lights twinkle and the snow falls only inside the block for those who want movement,
  // and only where the lively shelf is not switched off.
  for (const [selector, body] of [...rules(".fairy-bulb"), ...rules(".flake"), ...rules(".snow"), ...rules(".burst")]) {
    if (!/animation\s*:|display:\s*block/.test(body)) continue;
    assert.ok(moving.includes(selector.trim()), `moves outside the block for movement: ${selector.trim()}`);
    assert.match(selector, /html\[data-motion="on"\]/, selector.trim());
  }
  assert.match(moving, /\.fairy-bulb\s*\{\s*animation: twinkle/);
  assert.match(moving, /\.flake\s*\{\s*animation: snowfall/);
  assert.match(moving, /\.burst-moving svg\s*\{\s*animation: burst-bloom/);
  // A moving burst is not seen unless it moves; a still one stands at its quieter strength.
  assert.match(css, /\.burst-moving svg\s*\{\s*opacity: 0;/);
  assert.match(css, /\.burst\s*\{[^}]*opacity: var\(--firework-still\);/);
  // Without movement there is no snow at all.
  assert.match(css, /\.snow\s*\{[^}]*display: none;/);
  // Nothing of it can be clicked or catches the pointer.
  for (const name of [".snow", ".fairy-lights", ".fireworks", ".burst", ".confetti"]) assert.match(css, new RegExp(`\\${name}\\s*\\{[^}]*pointer-events: none;`), name);
  // A screen reader hears none of it.
  const shelves = readFileSync(fileURLToPath(new URL("../src/components/Shelves.tsx", import.meta.url)), "utf8");
  assert.match(shelves, /className="fairy-lights" aria-hidden="true"/);
  const page = readFileSync(fileURLToPath(new URL("../src/components/ShelfPage.tsx", import.meta.url)), "utf8");
  assert.match(page, /className=\{wall \? "snow snow-wall" : "snow"\} aria-hidden="true"/);
  assert.match(shelves, /className="confetti" aria-hidden="true"/);
  const fireworks = readFileSync(fileURLToPath(new URL("../src/components/Fireworks.tsx", import.meta.url)), "utf8");
  assert.match(fireworks, /className="fireworks" aria-hidden="true"/);
  assert.match(fireworks, /className="fireworks-still" aria-hidden="true"/);
  // The fireworks are where the wall is, and only on New Year's Eve and New Year's Day; the lights until 26 December.
  assert.match(page, /\{phase === "newYear" && wall \? <Fireworks moving=\{prefs\.motion && !reducedMotion\} \/> : null\}/);
  assert.match(shelves, /useContext\(Festive\) === "christmas"/);
  assert.match(shelves, /useContext\(Festive\) === "newYear" \? <ConfettiPieces/);
});

test("the fireworks: three bursts at a time on a narrow wall, five on a wider one, each with fourteen rays", () => {
  assert.equal(fireworkSlots(320), 3);
  assert.equal(fireworkSlots(599), 3);
  assert.equal(fireworkSlots(600), 5);
  assert.equal(fireworkSlots(1400), 5);
  // Never more than five at once.
  for (let width = 0; width <= 4000; width += 50) assert.ok(fireworkSlots(width) <= 5);
  for (const [r, turn] of [[28, 0], [46, 0.2], [36, 0.4]]) {
    const rays = raysOf(r, turn);
    assert.equal(rays.length, BURST_RAYS);
    assert.equal(BURST_RAYS, 14);
    rays.forEach((ray, i) => {
      // From three tenths of the radius out to the radius, evenly spaced from the turn on.
      assert.ok(Math.abs(Math.hypot(ray.x1, ray.y1) - 0.3 * r) < 1e-9);
      assert.ok(Math.abs(Math.hypot(ray.x2, ray.y2) - r) < 1e-9);
      const angle = Math.atan2(ray.y2, ray.x2);
      const wanted = turn + (i * 2 * Math.PI) / 14;
      assert.ok(Math.abs(Math.atan2(Math.sin(angle - wanted), Math.cos(angle - wanted))) < 1e-9, `ray ${i}`);
    });
  }
});

test("a moving burst comes at a random place of the wall, away from its edges, in a random colour and size", () => {
  const random = seeded(7);
  const colours = new Set<number>();
  for (let i = 0; i < 500; i++) {
    const [width, height] = [300 + random() * 1500, 300 + random() * 900];
    const burst = randomBurst(width, height, random);
    assert.ok(burst.x >= BURST_MARGIN && burst.x <= width - BURST_MARGIN, `x ${burst.x} of ${width}`);
    assert.ok(burst.y >= BURST_MARGIN && burst.y <= height - BURST_MARGIN, `y ${burst.y} of ${height}`);
    assert.ok(burst.r >= 28 && burst.r <= 46, `r ${burst.r}`);
    assert.ok(Number.isInteger(burst.colour) && burst.colour >= 0 && burst.colour <= 3);
    assert.ok(burst.turn >= 0 && burst.turn < (2 * Math.PI) / 14);
    colours.add(burst.colour);
    const wait = burstWait(random);
    assert.ok(wait >= 0.8 && wait <= 4, `wait ${wait}`);
  }
  assert.equal(colours.size, 4);
  assert.deepEqual(BURST_RADIUS, { min: 28, max: 46 });
  assert.deepEqual(BURST_WAIT, { min: 0.8, max: 4 });
  // On a wall too small to keep away from its edges, in its middle.
  assert.deepEqual([randomBurst(60, 70, () => 0.5).x, randomBurst(60, 70, () => 0.5).y], [30, 35]);
});

test("a burst blooms over 0.9 s, holds 0.4 s and fades over 1.6 s, and nothing of it changes its brightness faster than over half a second", () => {
  assert.deepEqual(BURST_TIMING, { bloom: 0.9, hold: 0.4, fade: 1.6 });
  assert.deepEqual(BURST_SINK, { rays: 4, dots: 6 });
  const css = readFileSync(fileURLToPath(new URL("../src/app/globals.css", import.meta.url)), "utf8").replace(/\/\*[\s\S]*?\*\//g, "");
  const life = Math.round((BURST_TIMING.bloom + BURST_TIMING.hold + BURST_TIMING.fade) * 1000) / 1000;
  assert.match(css, new RegExp(`\\.burst-moving svg \\{\\s*animation: burst-bloom ${life}s linear both;`));
  assert.match(css, new RegExp(`\\.burst-moving \\.burst-rays \\{\\s*animation: burst-sink-rays ${life}s linear both;`));
  assert.match(css, new RegExp(`\\.burst-moving \\.burst-dots \\{\\s*animation: burst-sink-dots ${life}s linear both;`));
  // The keyframes of the bloom: where the brightness changes, and how long each change takes.
  const keyframes = (name: string) => {
    const start = css.indexOf(`@keyframes ${name} {`);
    assert.ok(start >= 0, name);
    const body = css.slice(css.indexOf("{", start) + 1, css.indexOf("\n}", start));
    return Array.from(body.matchAll(/([\d.%,\s]+)\{([^}]*)\}/g)).flatMap(([, offsets, rule]) => offsets.split(",").map((offset) => ({ at: parseFloat(offset) / 100, rule })));
  };
  const bloom = keyframes("burst-bloom").map(({ at, rule }) => ({ at, opacity: Number(rule.match(/opacity: ([\d.]+);/)?.[1]), scale: Number(rule.match(/scale: ([\d.]+);/)?.[1]) }));
  assert.deepEqual(bloom.map((k) => k.opacity), [0, 1, 1, 0]);
  assert.deepEqual(bloom.map((k) => k.scale), [0.25, 1, 1, 1]);
  assert.ok(Math.abs(bloom[1].at * life - BURST_TIMING.bloom) < 0.001, "the bloom");
  assert.ok(Math.abs((bloom[2].at - bloom[1].at) * life - BURST_TIMING.hold) < 0.001, "the hold");
  assert.ok(Math.abs((1 - bloom[2].at) * life - BURST_TIMING.fade) < 0.001, "the fade");
  for (let i = 1; i < bloom.length; i++) {
    if (bloom[i].opacity !== bloom[i - 1].opacity) assert.ok((bloom[i].at - bloom[i - 1].at) * life >= 0.5, `a change of brightness over ${((bloom[i].at - bloom[i - 1].at) * life).toFixed(2)} s`);
  }
  // The rays and the dots sink only while the burst fades.
  for (const [name, sink] of [["burst-sink-rays", BURST_SINK.rays], ["burst-sink-dots", BURST_SINK.dots]] as const) {
    const frames = keyframes(name);
    assert.deepEqual(frames.map((k) => k.at.toFixed(4)), ["0.0000", bloom[2].at.toFixed(4), "1.0000"], name);
    assert.match(frames[2].rule, new RegExp(`translate: 0 ${sink}px;`), name);
  }
});

test("the still bursts stand where the contract has them, in the colours of the theme, and quieter than the moving ones", () => {
  assert.deepEqual(STILL_BURSTS, [
    { x: 0.18, y: 0.12, colour: 0 },
    { x: 0.72, y: 0.22, colour: 2 },
    { x: 0.42, y: 0.55, colour: 1 },
    { x: 0.86, y: 0.7, colour: 3 },
  ]);
  assert.equal(STILL_RADIUS, 36);
  assert.deepEqual(FIREWORK_NAMES, ["gold", "rose", "teal", "silver"]);
  assert.deepEqual(FIREWORK_COLOURS, { dark: ["#F2C14E", "#F08AA0", "#6FD3C8", "#E6E8F2"], light: ["#C9962A", "#D0607A", "#2F9C93", "#7D86A0"] });
  // The wall decides, not the theme: a light theme on a dark wall has the fireworks of a dark wall.
  for (const preset of THEME_PRESETS) {
    for (const wall of WALL_KEYS) {
      const palette = paletteOf(preset, wall);
      const dark = isDarkWall(wall);
      const where = `${preset.key} on ${wall}`;
      FIREWORK_NAMES.forEach((name, i) => assert.equal(palette[`--firework-${name}`], FIREWORK_COLOURS[dark ? "dark" : "light"][i].toLowerCase(), `${where} ${name}`));
      assert.equal(palette["--firework-peak"], dark ? "0.85" : "0.75", where);
      assert.equal(palette["--firework-still"], dark ? "0.55" : "0.45", where);
      assert.equal(palette["--confetti-white"], dark ? "rgba(255, 255, 255, 0.9)" : "#ffffff", where);
      assert.equal(palette["--confetti-edge"], dark ? "transparent" : "#00000022", where);
    }
  }
});

test("the confetti of a board: about fourteen pieces on 360 pixels, the same every time, three strips in five, all of it on the top of the board", () => {
  // The seed is the board's own, the one of its grain: two boards side by side, of two shelves, do not look alike.
  assert.notDeepEqual(confettiFor(600, grainOffset("READING", 0)), confettiFor(600, grainOffset("WANT", 0)));
  assert.equal(confettiCount(360), 14);
  assert.equal(confettiCount(720), 28);
  assert.equal(confettiCount(100), 6);
  assert.equal(confettiCount(0), 6);
  assert.equal(confettiCount(1000), 39);
  for (const length of [120, 343, 800, 1500]) {
    for (const seed of [0, 1, 2, 7, grainOffset("READ", 3)]) {
      const pieces = confettiFor(length, seed);
      assert.equal(pieces.length, confettiCount(length));
      // The same board gets the same confetti, another board other confetti.
      assert.deepEqual(confettiFor(length, seed), pieces);
      assert.notDeepEqual(confettiFor(length, seed + 1), pieces);
      const strips = pieces.filter((p) => p.kind === "strip").length;
      assert.ok(Math.abs(strips - pieces.length * 0.6) <= 1, `${length} ${seed}: ${strips} strips of ${pieces.length}`);
      pieces.forEach((piece, i) => {
        assert.ok(piece.at > 0 && piece.at < 1);
        if (i > 0) assert.ok(piece.at > pieces[i - 1].at, "spread along the board");
        assert.ok(Number.isInteger(piece.colour) && piece.colour >= 0 && piece.colour <= 4);
        if (piece.kind === "dot") assert.equal(piece.angle, 0);
        else assert.ok(piece.angle >= -40 && piece.angle <= 40, `angle ${piece.angle}`);
        // As it lies, turned: on the top face, at most a pixel behind it and at most 2 over its front edge.
        const radians = (Math.abs(piece.angle) * Math.PI) / 180;
        const half = piece.kind === "strip" ? 2 * Math.sin(radians) + 1.25 * Math.cos(radians) : 1.5;
        assert.ok(piece.y - half >= -1 - 1e-9, `${piece.kind} at ${piece.y} reaches behind the board`);
        assert.ok(piece.y + half <= BOARD_TOP + CONFETTI_OVERHANG + 1e-9, `${piece.kind} at ${piece.y} hangs too far over the edge`);
      });
    }
  }
  // All five colours, and some pieces reaching over the front edge.
  const many = confettiFor(3600, 3);
  assert.equal(new Set(many.map((p) => p.colour)).size, 5);
  assert.ok(many.some((p) => p.y + (p.kind === "dot" ? 1.5 : 1.25) > BOARD_TOP));
});
