// The festive season (src/lib/festive.ts): which days are in it, in which phase, and which
// have a greeting, against the table of the contract (supabase/samples/festive-season.json),
// the fairy lights of a board and how they twinkle, the confetti on the boards and the fireworks
// of New Year's Eve (src/lib/fireworks.ts), and that the stylesheet keeps the decoration quiet
// where movement is not wanted.

import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { fromIsoDate, toIsoDate } from "../src/lib/dates.ts";
import type { FestivePhase } from "../src/lib/festive.ts";
import {
  BULB_COLOURS,
  BULB_FIRST,
  BULB_STEP,
  CONFETTI_DEEP,
  FIREWORK_COLOURS,
  FIREWORK_NAMES,
  bulbsFor,
  confettiCount,
  confettiFor,
  festiveGreeting,
  festiveGreetingKey,
  festivePhase,
  firstAdvent,
  isFestiveDay,
} from "../src/lib/festive.ts";
import { FireworkPlan, FrameWatch, LEAST_GAP, MOST_BURSTS, MOST_CALLS, STILL_BURSTS, callsOf, gapsIn, placeFor, shows, slower, starsOf, strengthAt, strengthFrames, strengthOnThings, trail } from "../src/lib/fireworks.ts";
import type { ShellName } from "../src/lib/light.ts";
import { BULB, BURST_LEVEL, BURST_RISE, SHELLS, glow, lampShare, star } from "../src/lib/light.ts";
import type { Room, Standing } from "../src/lib/room.ts";
import { TWINKLE_LEAST, TWINKLE_PERIODS, bulbLights, burstGroup, flicker, lightGroups } from "../src/lib/roomlights.ts";
import { STRINGS } from "../src/i18n/index.ts";
import { THEME_PRESETS, contrast, isDark, mix, paletteOf, rgbOfCss, wallGrounds } from "../src/lib/theme.ts";
import { WALL_EXTREMES, allWalls } from "../src/lib/walls.ts";
import { boardSeed } from "../src/lib/wood.ts";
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
const read = (path: string) => readFileSync(fileURLToPath(new URL(path, import.meta.url)), "utf8");
const stylesheet = () => read("../src/app/globals.css").replace(/\/\*[\s\S]*?\*\//g, "");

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

test("the bulbs of a board hang where the app has them, one colour after the other, in two mixed groups", () => {
  assert.deepEqual([BULB_FIRST, BULB_STEP], [18, 43]);
  for (const width of [120, 343, 371, 800, 1500, 3200]) {
    const bulbs = bulbsFor(width);
    bulbs.forEach((bulb, i) => {
      assert.ok(Math.abs(bulb.at * width - (18 + 43 * i)) < 1e-9);
      assert.equal(bulb.colour, i % BULB_COLOURS);
    });
    // None beyond the end of the board, and no room left for another one.
    assert.ok(18 + 43 * (bulbs.length - 1) < width - 4 && 18 + 43 * bulbs.length >= width - 4, `${width}: ${bulbs.length} bulbs`);
    // The same board always gets the same lights.
    assert.deepEqual(bulbsFor(width), bulbs);
  }
  // Nine on a phone. Every board has some of both groups, and each another way (FestiveSeasonTest.kt has the same).
  assert.equal(bulbsFor(371).length, 9);
  for (let number = 0; number <= 8; number++) {
    const first = bulbsFor(371, number).filter((bulb) => bulb.group === 0).length;
    assert.ok(first >= 3 && first <= 6, `board ${number}: ${first} of 9`);
  }
  const groups = (number: number) => bulbsFor(371, number).map((bulb) => bulb.group).join("");
  assert.equal(groups(0), "011010010");
  assert.notEqual(groups(0), groups(1));
});

test("the bulbs breathe slowly in two groups that are never in step, and light the board they hang on with them", () => {
  assert.deepEqual([...TWINKLE_PERIODS], [3.6, 4.9]);
  assert.equal(TWINKLE_LEAST, 0.45);
  // There and back in 3.6 and 4.9 seconds: a bulb changes far less than twice a second.
  for (const period of TWINKLE_PERIODS) assert.ok(period / 2 > 1);
  assert.equal(BULB.colours.length, BULB_COLOURS);
  const room = roomOf([]);
  const strings = bulbLights({ ...room, number: 0 });
  assert.equal(strings.length, bulbsFor(room.wide).length);
  // From the second compartment on the lights of the board above shine in as well.
  assert.equal(bulbLights({ ...room, number: 1 }).length, 2 * strings.length);
  const groups = lightGroups(room, { share: 1, moving: true, bulbs: true });
  assert.deepEqual(groups.map((g) => g.change), ["steady", "twinkle", "twinkle"]);
  assert.equal(groups[1].lights.length + groups[2].lights.length, strings.length);
  assert.ok(strings.every((light) => light.k === 1));
  // In daylight they do as little as any lamp.
  assert.ok(lightGroups(room, { share: lampShare(false, false), moving: true, bulbs: true })[1].lights.every((light) => light.k === 0.32));
  // Where nothing moves they are lights that stand still.
  assert.deepEqual(lightGroups(room, { share: 1, moving: false, bulbs: true }).map((g) => g.change), ["steady"]);
});

test("the snow can be seen on every wall in every theme, white on a dark wall and a cool grey on a light one", () => {
  for (const preset of THEME_PRESETS) {
    const page = rgbOfCss(paletteOf(preset)["--bg"]);
    for (const look of allWalls()) {
      const palette = paletteOf(preset, look);
      // On the wall the wall decides, not the theme ("The wall" in the contract).
      assert.equal(palette["--snow"], look.dark ? "244, 247, 251" : "143, 163, 184", `${preset.key} on ${look.id}`);
      assert.equal(palette["--snow-alpha"], look.dark ? "0.65" : "0.5", `${preset.key} on ${look.id}`);
      if (!look.dark || look.open) continue;
      const snow = palette["--snow"].split(",").map(Number) as [number, number, number];
      // What a flake looks like on the darkest a dark wall has, which is most of it.
      const ground = WALL_EXTREMES[look.id][0];
      const seen = contrast(mix(ground, snow, Number(palette["--snow-alpha"])), ground);
      assert.ok(seen >= 3, `${preset.key} on ${look.id}: a flake on the wall is ${seen.toFixed(2)}`);
      assert.ok(wallGrounds(look, 0).length >= 2);
    }
    const palette = paletteOf(preset);
    // In the list the snow falls on the page, and the page decides.
    assert.equal(palette["--snow-page"], isDark(preset) ? "244, 247, 251" : "143, 163, 184", preset.key);
    assert.equal(palette["--snow-page-alpha"], isDark(preset) ? "0.65" : "0.5", preset.key);
    const flake = palette["--snow-page"].split(",").map(Number) as [number, number, number];
    const seen = contrast(mix(page, flake, Number(palette["--snow-page-alpha"])), page);
    if (isDark(preset)) assert.ok(seen >= 3, `${preset.key}: a flake on the page is ${seen.toFixed(2)}`);
    else assert.ok(seen >= 1.4 && seen < 3, `${preset.key}: a flake on the page is ${seen.toFixed(2)}`);
    assert.ok(seen < contrast(rgbOfCss(palette["--text"]), page), `${preset.key}: the snow is quieter than the words`);
  }
  const css = stylesheet();
  assert.match(css, /\.snow \{\s*--flake: var\(--snow-page\);\s*--flake-alpha: var\(--snow-page-alpha\);/);
  assert.match(css, /\.snow-wall \{\s*--flake: var\(--snow\);\s*--flake-alpha: var\(--snow-alpha\);/);
  assert.match(css, /\.flake \{[^}]*background: rgba\(var\(--flake\), var\(--flake-alpha\)\);/);
});

test("the decoration keeps still where no movement is wanted, and stays out of the way", () => {
  const css = stylesheet();
  const moving = css.slice(css.indexOf("@media (prefers-reduced-motion: no-preference)"), css.indexOf("@media (prefers-reduced-motion: reduce)"));
  const rules = (selectorPart: string) => Array.from(css.matchAll(/([^{}]+)\{([^}]*)\}/g)).filter(([, selector]) => selector.includes(selectorPart));
  // The snow falls only inside the block for those who want movement, and only where the lively shelf is not switched off.
  for (const [selector, body] of [...rules(".flake"), ...rules(".snow"), ...rules(".fairy")]) {
    if (!/animation\s*:|display:\s*block/.test(body) || /::before|\.fairy-(wire|group|lights)/.test(selector)) continue;
    assert.ok(moving.includes(selector.trim()), `moves outside the block for movement: ${selector.trim()}`);
    assert.match(selector, /html\[data-motion="on"\]/, selector.trim());
  }
  assert.match(moving, /\.flake\s*\{\s*animation: snowfall/);
  // Without movement there is no snow at all.
  assert.match(css, /\.snow\s*\{[^}]*display: none;/);
  // Nothing of it can be clicked or catches the pointer.
  for (const name of [".snow", ".fairy-lights", ".sparks", ".confetti"]) assert.match(css, new RegExp(`\\${name}\\b[^{]*\\{[^}]*pointer-events: none;`), name);
  // A screen reader hears none of it.
  const shelves = read("../src/components/Shelves.tsx");
  assert.match(shelves, /className="fairy-lights" aria-hidden="true"/);
  assert.match(shelves, /className="confetti"[^>]*aria-hidden="true"/);
  const page = read("../src/components/ShelfPage.tsx");
  assert.match(page, /className=\{wall \? "snow snow-wall" : "snow"\} aria-hidden="true"/);
  assert.match(page, /<ShelfWall \/>/);
  assert.match(read("../src/components/Space.tsx"), /className="shelf-wall" aria-hidden="true"/);
  // The fireworks are where the wall is, and only on New Year's Eve and New Year's Day; the lights until 26 December.
  assert.match(page, /phase === "newYear"[^}]*<Fireworks seed=/);
  assert.match(shelves, /useContext\(Festive\) === "christmas"/);
  assert.match(shelves, /useContext\(Festive\) === "newYear"/);
});

// ---- the fireworks ----

const SHELL_NAMES = ["willow", "peony", "crown"] as ShellName[];

test("a burst is a real shell: its stars fly out, slow down and fall, spread evenly over a ball", () => {
  for (const name of SHELL_NAMES) {
    const shell = SHELLS[name];
    const stars = starsOf(shell, 5);
    assert.equal(stars.length, shell.stars);
    assert.deepEqual(starsOf(shell, 5), stars, "the same seed, the same burst");
    assert.notDeepEqual(starsOf(shell, 6), stars);
    // To all sides alike.
    const middle = [stars.reduce((sum, s) => sum + s.vx, 0), stars.reduce((sum, s) => sum + s.vy, 0)].map((v) => Math.abs(v) / stars.length / shell.speed);
    assert.ok(middle.every((v) => v < 0.08), `${name} ${middle}`);
    for (const { vx, vy, burn } of stars) {
      assert.ok(burn <= shell.burn && burn >= shell.burn * 0.72 - 1e-9);
      // Slower and slower outwards, faster and faster down.
      const at = (t: number) => star(shell, vx, vy, t);
      const step = (t: number) => at(t + 0.1)[0] - at(t)[0];
      if (Math.abs(vx) > 1) assert.ok(Math.abs(step(0)) > Math.abs(step(0.5)));
      assert.ok(at(shell.burn)[1] > (vy * at(shell.burn)[0]) / (vx || 1) - 1e-6 || Math.abs(vx) < 1);
    }
    // They gutter before they go out.
    const lit = (t: number) => stars.filter((s) => shows(s, t)).length;
    assert.equal(lit(0.2), stars.length);
    assert.ok(lit(shell.burn * 0.8) < stars.length);
    assert.equal(lit(shell.burn + 0.01), 0);
  }
});

test("the plan of a day: never more than three bursts at once, never two within 1.2 seconds, never more than 36 line calls a frame", () => {
  assert.equal(MOST_BURSTS, 3);
  assert.equal(LEAST_GAP, 1.2);
  assert.equal(MOST_CALLS, 36);
  for (const seed of [0, 1, 7, 20818, 20819, 21184]) {
    const plan = new FireworkPlan(seed);
    const bursts = Array.from({ length: 300 }, (_, n) => plan.at(n));
    assert.deepEqual(new FireworkPlan(seed).at(40), bursts[40], "the same day, the same fireworks");
    assert.equal(new Set(bursts.map((b) => b.shell)).size, 3);
    bursts.forEach((burst, n) => {
      if (n > 0) assert.ok(burst.start - bursts[n - 1].start >= LEAST_GAP - 1e-9, `${seed}: ${n} comes too soon`);
      assert.ok(burst.x >= 0 && burst.x <= 1 && burst.y >= 0 && burst.y <= 1);
      const burning = bursts.slice(Math.max(0, n - 6), n + 1).filter((b) => b.start + SHELLS[b.shell].burn > burst.start);
      assert.ok(burning.length <= MOST_BURSTS, `${seed}: ${burning.length} at once`);
      assert.ok(burning.reduce((sum, b) => sum + callsOf(b.shell), 0) <= MOST_CALLS, `${seed}: ${n}`);
    });
  }
  for (const name of SHELL_NAMES) for (let t = 0.02; t < SHELLS[name].burn; t += 0.1) assert.ok(trail(name, t).length <= callsOf(name));
});

test("the light of a burst follows its glow: up within 0.09 seconds, then only ever weaker, and it is out when the burst is", () => {
  for (const name of SHELL_NAMES) {
    const { burn } = SHELLS[name];
    assert.equal(strengthAt(name, 0), 0);
    assert.equal(strengthAt(name, BURST_RISE), 1);
    let before = 1;
    for (let t = BURST_RISE; t <= burn; t += 0.02) {
      const now = strengthAt(name, t);
      assert.ok(now <= before + 1e-9, `${name} at ${t}`);
      assert.equal(now, Math.min(1, glow(SHELLS[name], t) / BURST_LEVEL));
      assert.equal(strengthOnThings(name, t), Math.min(1, 5.25 * glow(SHELLS[name], t)));
      before = now;
    }
    // What the browser is told keeps to it, between the points as well.
    for (const share of [strengthAt, strengthOnThings]) {
      const frames = strengthFrames(name, share);
      assert.equal(frames[0].offset, 0);
      assert.equal(frames[frames.length - 1].offset, 1);
      assert.equal(frames[frames.length - 1].opacity, 0);
      for (let t = 0; t < burn; t += 0.03) {
        const i = frames.findIndex((frame) => frame.offset * burn > t);
        const [a, b] = [frames[i - 1], frames[i]];
        const told = a.opacity + ((b.opacity - a.opacity) * (t / burn - a.offset)) / (b.offset - a.offset);
        assert.ok(Math.abs(told - share(name, t)) < 0.12, `${name} at ${t.toFixed(2)}: ${told.toFixed(3)} for ${share(name, t).toFixed(3)}`);
      }
    }
  }
});

const roomOf = (things: Standing[]): Room => ({ number: 0, wide: 371, high: 270, below: 0, eye: 185.5, things });
const book = (x: number, w: number): Standing => ({ kind: "spine", x, w, h: 160, lean: 0, away: false });

test("a burst is where it can be seen: in a gap between the books, and not twice in one compartment", () => {
  const room = roomOf([book(12, 60), book(200, 40), book(330, 30)]);
  const gaps = gapsIn(room);
  assert.ok(gaps.length >= 2);
  for (const gap of gaps) assert.ok(room.things.every((thing) => gap.x < thing.x || gap.x > thing.x + thing.w), `${gap.x}`);
  const rooms = [{ room, left: 20, top: 0 }, { room, left: 20, top: 286 }];
  const place = placeFor(rooms, 280, 120)!;
  assert.equal(place.room, 0);
  assert.ok(gaps.some((gap) => gap.x + 20 === place.x));
  assert.equal(placeFor(rooms, 280, 120, [0])!.room, 1);
  // A full compartment shows it above and between its books all the same.
  assert.ok(placeFor([{ room: roomOf([book(0, 371)]), left: 0, top: 0 }], 100, 100));
  assert.equal(placeFor([], 1, 1), null);
});

test("a burst lights the compartments around it, and none that is far from it", () => {
  const room = roomOf([book(12, 60)]);
  const at = (y: number) => burstGroup(room, { shell: "willow", x: 180, y }, "burst1");
  const group = at(120)!;
  assert.equal(group.change, "burst");
  // The burst itself, and the light that comes back from the room.
  assert.deepEqual(group.lights.map((light) => light.kind), ["fire", "bounce"]);
  assert.ok(Math.abs(group.lights[0].k - 7 * BURST_LEVEL) < 1e-9);
  assert.ok(Math.abs(group.lights[1].k - 1.25 * BURST_LEVEL) < 1e-9);
  assert.ok(at(-300) && at(600));
  assert.equal(at(-500), null);
  assert.equal(at(800), null);
});

test("where nothing moves three bursts stand still, each at its best moment", () => {
  assert.deepEqual(STILL_BURSTS.map((b) => [b.shell, b.t]), [["willow", 1.5], ["peony", 0.55], ["crown", 0.7]]);
  for (const burst of STILL_BURSTS) assert.ok(burst.t < SHELLS[burst.shell].burn * 0.6 && burst.x > 0.1 && burst.x < 0.9);
});

test("a device that cannot keep up gets less, a step at a time: when frames take longer than 20 milliseconds on average over a second", () => {
  const run = (took: (i: number) => number, seconds: number) => {
    const watch = new FrameWatch();
    let now = 1000;
    const slow: number[] = [];
    for (let i = 0; now < 1000 + seconds * 1000; i++) if (watch.slow((now += took(i)))) slow.push(now);
    return slow;
  };
  assert.deepEqual(run(() => 16.7, 5), []);
  // One long frame now and then is no slow device.
  assert.deepEqual(run((i) => (i % 30 === 0 ? 90 : 16.7), 5), []);
  const slow = run(() => 25, 3.5);
  assert.equal(slow.length, 3);
  assert.ok(slow[0] >= 2000 && slow[0] < 2100);
  // However slow it is.
  assert.ok(run(() => 700, 8).length >= 4);
  // A pause, while another tab was in front, says nothing.
  const watch = new FrameWatch();
  assert.equal(watch.slow(1000), false);
  watch.pause();
  assert.equal(watch.slow(2900), false);
  assert.equal(watch.slow(2917), false);
  assert.deepEqual(run((i) => (i % 40 === 0 ? 2100 : 16.7), 12), []);
  assert.deepEqual([slower("full"), slower("half"), slower("still"), slower("plain")], ["half", "still", "plain", "plain"]);
});

test("a flame flickers softly, a third of a second at the quickest, and never two alike", () => {
  let [least, most, sum] = [9, 0, 0];
  for (let i = 0; i < 1150; i++) {
    const v = flicker(i / 100, 7);
    least = Math.min(least, v);
    most = Math.max(most, v);
    sum += v / 1150;
    assert.ok(Math.abs(flicker(i / 100 + 0.02, 7) - v) < 0.08);
  }
  assert.ok(least >= 0.7 && least < 0.88, `${least}`);
  assert.ok(most <= 1.1 && most > 1.05, `${most}`);
  assert.ok(Math.abs(sum - 1) < 0.02, `${sum}`);
  assert.notEqual(flicker(1, 1).toFixed(3), flicker(1, 2).toFixed(3));
});

test("the confetti takes its colours from the wall, not from the theme", () => {
  assert.deepEqual(FIREWORK_NAMES, ["gold", "rose", "teal", "silver"]);
  assert.deepEqual(FIREWORK_COLOURS, { dark: ["#F2C14E", "#F08AA0", "#6FD3C8", "#E6E8F2"], light: ["#C9962A", "#D0607A", "#2F9C93", "#7D86A0"] });
  for (const preset of THEME_PRESETS) {
    for (const look of allWalls()) {
      const palette = paletteOf(preset, look);
      const where = `${preset.key} on ${look.id}`;
      FIREWORK_NAMES.forEach((name, i) => assert.equal(palette[`--firework-${name}`], FIREWORK_COLOURS[look.dark ? "dark" : "light"][i].toLowerCase(), `${where} ${name}`));
      assert.equal(palette["--confetti-white"], look.dark ? "rgba(255, 255, 255, 0.9)" : "#ffffff", where);
      assert.equal(palette["--confetti-edge"], look.dark ? "transparent" : "#00000022", where);
    }
  }
});

test("the confetti of a board: about twenty pieces on 360 pixels, the same every time, three strips in five, lying on the floor of the case", () => {
  assert.notDeepEqual(confettiFor(600, boardSeed("READING", 0)), confettiFor(600, boardSeed("WANT", 0)));
  assert.equal(confettiCount(360), 20);
  assert.equal(confettiCount(720), 40);
  assert.equal(confettiCount(100), 6);
  assert.equal(confettiCount(0), 6);
  let [near, all] = [0, 0];
  for (const length of [120, 343, 800, 1500]) {
    for (const seed of [0, 1, 2, 7, boardSeed("READ", 3)]) {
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
        // Nothing hangs over the front edge, and nothing lies against the wall.
        assert.ok(piece.deep >= 4 && piece.deep <= CONFETTI_DEEP - 4, `${piece.deep}`);
        all++;
        if (piece.deep < CONFETTI_DEEP / 2) near++;
      });
    }
  }
  assert.ok(near / all > 0.6, "most of it in front");
  assert.equal(new Set(confettiFor(3600, 3).map((p) => p.colour)).size, 5);
});
