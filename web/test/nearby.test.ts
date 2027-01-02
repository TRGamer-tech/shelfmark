// What of a long shelf is drawn around the screen (lib/nearby.ts).

import assert from "node:assert/strict";
import { test } from "node:test";
import type { Range } from "../src/lib/nearby.ts";
import { nextRange } from "../src/lib/nearby.ts";

const HIGH = 900;
const STEP = 240;
const screen = (from: number): Range => ({ from, to: from + HIGH });
/** All ranges until nothing is missing any more, with the screen at rest. */
function until(now: Range | null, at: Range): Range[] {
  const all: Range[] = [];
  for (let next = nextRange(now, at, STEP); next !== now; next = nextRange(now, at, STEP)) all.push((now = next));
  return all;
}

test("what is on the screen is there at once, and the rest around it comes a little in every frame", () => {
  const ranges = until(null, screen(5000));
  assert.deepEqual(ranges[0], { from: 4550, to: 6350 });
  assert.deepEqual(ranges.at(-1), { from: 3200, to: 7700 });
  for (let i = 1; i < ranges.length; i++) {
    assert.ok(ranges[i - 1].from - ranges[i].from <= STEP && ranges[i].to - ranges[i - 1].to <= STEP, `step ${i}`);
    assert.ok(ranges[i].from <= ranges[i - 1].from && ranges[i].to >= ranges[i - 1].to, `nothing goes again at step ${i}`);
  }
});

test("wherever the reader scrolls, and however fast, the screen and half of one around it are never missing", () => {
  let now: Range | null = null;
  let at = 0;
  for (const by of [0, 30, 60, 400, 900, 2400, -100, -3000, 12_000, -12_000, 5, 5, -700]) {
    at = Math.max(0, at + by);
    now = nextRange(now, screen(at), STEP);
    assert.ok(now.from <= at - HIGH / 2 && now.to >= at + HIGH * 1.5, `at ${at}: ${JSON.stringify(now)}`);
    // And never so much that it would be the whole library again.
    assert.ok(now.to - now.from <= 8 * HIGH, `at ${at}: ${JSON.stringify(now)}`);
  }
});

test("going up and down a little draws nothing anew, and a jump begins anew where it ends", () => {
  const rest = until(null, screen(5000)).at(-1)!;
  for (const at of [5000, 4900, 5200, 5000]) {
    const next = nextRange(rest, screen(at), STEP);
    assert.ok(next.from <= rest.from && next.to >= rest.to, `at ${at}`);
  }
  assert.deepEqual(nextRange(rest, screen(60_000), STEP), { from: 59_550, to: 61_350 });
});
