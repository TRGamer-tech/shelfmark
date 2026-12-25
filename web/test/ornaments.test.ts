// The ornaments (lib/ornaments.ts) against the list their pictures came with,
// public/shelf/orn/ornaments.json, and what the picker offers.

import assert from "node:assert/strict";
import { existsSync, readFileSync } from "node:fs";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { STRINGS } from "../src/i18n/index.ts";
import { ORNAMENT_KINDS } from "../src/lib/model.ts";
import type { OrnamentPass } from "../src/lib/ornaments.ts";
import { ORNAMENTS, ornamentPicture, ornamentSpec } from "../src/lib/ornaments.ts";
import { ornamentSize } from "../src/lib/shelf.ts";

const file = (path: string) => fileURLToPath(new URL(`../public${path}`, import.meta.url));

interface Listed {
  box: number[];
  at: number[];
  size: number[];
  passes: string[];
  flame?: number[];
  bulb?: number[];
  steam?: number[];
  marks?: { dial?: number[]; radius?: number; cursor?: number[]; screen?: number[]; sand?: number[] };
}

test("the picker offers twenty things, the six new ones at the end, each with a name in both languages", () => {
  assert.equal(ORNAMENT_KINDS.length, 20);
  assert.deepEqual(ORNAMENT_KINDS.slice(13), ["BOOKSTACK", "HOURGLASS", "GLASSES", "CARDBOX", "COMPUTER", "CRANE", "CRYSTAL"]);
  assert.deepEqual(Object.keys(ORNAMENTS), ORNAMENT_KINDS);
  for (const kind of ORNAMENT_KINDS) for (const lang of ["en", "de"] as const) assert.ok(STRINGS[lang][`ornament_${kind.toLowerCase()}`], `${lang} ${kind}`);
});

test("every ornament has the measures its pictures came with, and all of its pictures", () => {
  const listed = JSON.parse(readFileSync(file("/shelf/orn/ornaments.json"), "utf8")) as Record<string, Listed>;
  assert.deepEqual(Object.keys(listed).sort(), ORNAMENT_KINDS.map((kind) => kind.toLowerCase()).sort());
  for (const kind of ORNAMENT_KINDS) {
    const from = listed[kind.toLowerCase()];
    const spec = ORNAMENTS[kind];
    assert.deepEqual([...spec.box], from.box, kind);
    assert.deepEqual([...spec.at], from.at, kind);
    assert.deepEqual([...spec.size], from.size, kind);
    assert.deepEqual(ornamentSize(kind), spec.box, kind);
    assert.equal(!!spec.self, from.passes.includes("self"), kind);
    assert.deepEqual(spec.light && [...spec.light], from.flame ?? from.bulb ?? from.marks?.screen, `the light of ${kind}`);
    assert.deepEqual(spec.steam && [...spec.steam], from.steam, `the steam of ${kind}`);
    assert.deepEqual(spec.dial && [...spec.dial], from.marks?.dial && [...from.marks.dial, from.marks.radius], `the dial of ${kind}`);
    assert.deepEqual(spec.cursor && [...spec.cursor], from.marks?.cursor, `the cursor of ${kind}`);
    assert.deepEqual(spec.sand && [...spec.sand], from.marks?.sand, `the sand of ${kind}`);
    for (const pass of from.passes) assert.ok(existsSync(file(ornamentPicture(kind, pass as OrnamentPass))), `${kind} ${pass}`);
  }
});

test("a thing from a newer version keeps its place as a small gap", () => {
  assert.equal(ornamentSpec("DRAGON"), null);
  assert.equal(ornamentSpec("toString"), null);
  assert.deepEqual(ornamentSize("DRAGON"), [30, 40]);
});
