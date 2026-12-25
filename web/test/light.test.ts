// The light of the shelf (lib/light.ts) against the answers of the reference both clients port,
// tools/render/reference/light-cases.json.

import assert from "node:assert/strict";
import { existsSync, readFileSync } from "node:fs";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import type { Blocker, Footprint, Glow, Pair, Point, ShellName, Triple } from "../src/lib/light.ts";
import * as light from "../src/lib/light.ts";
import { fixture } from "./helpers.ts";

interface Cases {
  numbers: Record<string, number>;
  project: { p: Triple; at: Pair }[];
  gain: { light: number; dodge: number }[];
  points: { name: string; p: Triple; n: Triple; shine: number; light: Glow; dull: number; glint: number }[];
  sees: { name: string; light: Point; items: Blocker[]; wedge: Pair[] }[];
  floor: { light: { x: number; d: number }; boxes: Footprint[]; points: { p: Pair; lit: boolean }[] };
  shells: Record<ShellName, light.Shell>;
  glow: { shell: ShellName; t: number; value: number }[];
  star: { shell: ShellName; v: Pair; t: number; at: Pair }[];
}

const cases = JSON.parse(fixture("light-cases.json")) as Cases;
const eye = { x: 205.5, y: 258 };
const near = (actual: number, expected: number, within: number, what: string) => assert.ok(Math.abs(actual - expected) <= within, `${what}: ${actual} instead of ${expected}`);

const inside = (p: Pair, q: Pair[]) => {
  let within = false;
  for (let i = 0, j = q.length - 1; i < q.length; j = i++) {
    if (q[i][1] > p[1] !== q[j][1] > p[1] && p[0] < ((q[j][0] - q[i][0]) * (p[1] - q[i][1])) / (q[j][1] - q[i][1]) + q[i][0]) within = !within;
  }
  return within;
};

test("the cases are those of the reference", () => {
  const reference = fileURLToPath(new URL("../../tools/render/reference/light-cases.json", import.meta.url));
  if (existsSync(reference)) assert.equal(fixture("light-cases.json"), readFileSync(reference, "utf8"));
});

test("the measures of the space, and where its points are seen", () => {
  assert.deepEqual({ CASE: light.CASE_DEPTH, EYE_AWAY: light.EYE_AWAY, SET: light.SET_BACK, BOOK: light.BOOK_DEPTH, G: light.G, CEILING: light.CEILING }, cases.numbers);
  for (const { p, at } of cases.project) light.project(eye, ...p).forEach((v, i) => near(v, at[i], 0.006, `the point ${p}`));
  // The wall is 0.865 as large, and the eye point stays where it is.
  near(light.scaleAt(-light.CASE_DEPTH), 0.865, 0.0001, "the wall");
});

test("light is a gain, and color-dodge makes it", () => {
  for (const { light: l, dodge } of cases.gain) near(light.gain(l), dodge, 0.0001, `light ${l}`);
  // The blend mode divides by what is left to one: 1 + G x L times as bright.
  for (const l of [0.05, 0.2, 0.6, 1.1]) near(1 / (1 - light.gain(l)), 1 + light.G * l, 1e-9, `the gain of ${l}`);
});

test("the light of a burst: one picture, worked out at 0.35 of it and shown at a part of that", () => {
  assert.equal(light.BURST_LEVEL, 0.35);
  for (const name of ["willow", "peony", "crown"] as const) {
    const shell = light.SHELLS[name];
    // Full through the flash and for a while after it, then as much less as the burst fades.
    assert.equal(light.burstShare(shell, light.BURST_RISE), 1);
    for (let t = 0; t <= shell.burn; t += 0.05) assert.equal(light.burstShare(shell, t), Math.min(1, light.glow(shell, t) / 0.35), `${name} at ${t}`);
    near(light.burstShare(shell, shell.burn), 0, 1e-4, `${name}, burnt out`);
    // Where a surface gets little of it the picture does what the light of that moment does, on a wall of any colour.
    for (const t of [0.75, 1, 1.5].filter((at) => light.glow(shell, at) < 0.35)) {
      for (const x of [0.05, 0.1]) {
        for (const wall of [0.2, 0.5]) {
          const now = Math.min(1, wall / (1 - light.gain(light.BURST_DIRECT.k * light.glow(shell, t) * x)));
          const picture = Math.min(1, wall / (1 - light.gain(light.BURST_DIRECT.k * 0.35 * x)));
          near(wall + (picture - wall) * light.burstShare(shell, t), now, 0.09, `${name} at ${t} on ${wall} with ${x}`);
        }
      }
    }
  }
});

test("how much light a point gives back, dull and as a glint", () => {
  for (const { name, p, n, shine, light: at, dull, glint } of cases.points) {
    const out = light.lightAt(...p, ...n, shine, at, eye, { dull: 0, glint: 0 });
    near(out.dull, dull, 0.0001, `${name}, dull`);
    near(out.glint, glint, 0.0001, `${name}, glint`);
  }
});

test("the part of the wall a light sees over the things beside it", () => {
  for (const { name, light: at, items, wedge } of cases.sees) {
    const outline = light.sees(at, items, 20, 391, 0, 238);
    assert.equal(outline.length, wedge.length, name);
    outline.forEach((point, i) => point.forEach((v, k) => near(v, wedge[i][k], 0.001, `${name}, point ${i}`)));
  }
});

test("the shadows on the floor, seen from above", () => {
  const quads = light.shadows(cases.floor.light, cases.floor.boxes);
  for (const { p, lit } of cases.floor.points) assert.equal(!quads.some((quad) => inside(p, quad)), lit, `the point ${p}`);
});

test("the shells of the fireworks, their light and their stars", () => {
  assert.deepEqual(light.SHELLS, cases.shells);
  for (const { shell, t, value } of cases.glow) near(light.glow(light.SHELLS[shell], t), value, 0.0001, `${shell} at ${t}`);
  for (const { shell, v, t, at } of cases.star) light.star(light.SHELLS[shell], ...v, t).forEach((c, i) => near(c, at[i], 0.006, `a star of ${shell} at ${t}`));
});

test("the room is darker behind a dark wall and darkest at New Year, and a lamp does little in daylight", () => {
  assert.deepEqual([light.roomLight(false, false), light.roomLight(true, false), light.roomLight(false, true), light.roomLight(true, true)], [1, 0.78, 0.48, 0.48]);
  assert.deepEqual([light.lampShare(false, false), light.lampShare(true, false), light.lampShare(false, true), light.lampShare(true, true)], [0.32, 1, 1, 1]);
});
