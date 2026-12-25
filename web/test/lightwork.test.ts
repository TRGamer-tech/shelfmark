// The light of a compartment (src/lib/lightwork.ts): what a lamp does to the wall, the wood and
// the books around it, without the relief of the materials, which the worker loads.

import assert from "node:assert/strict";
import { test } from "node:test";
import { CEILING } from "../src/lib/light.ts";
import type { LightOrder, LightPicture } from "../src/lib/lightwork.ts";
import { lightRoom, passesOn } from "../src/lib/lightwork.ts";
import type { Room, Standing } from "../src/lib/room.ts";
import { lampAt, lightGroups } from "../src/lib/roomlights.ts";

const book = (x: number, more: Partial<Standing> = {}): Standing => ({ kind: "spine", x, w: 36, h: 160, lean: 0, away: false, colour: "#5b2333", style: "cloth", ...more });
const candle = (x: number): Standing => ({ kind: "deco", x, w: 22, h: 58, lean: 0, away: false, ornament: "CANDLE" });
const roomOf = (things: Standing[]): Room => ({ number: 0, wide: 371, high: 270, below: 0, eye: 185.5, things });

const orderOf = (room: Room): LightOrder => {
  const [group] = lightGroups(room, { share: 1, moving: false, bulbs: false });
  return { room, wall: { x: 0, y: 0, tile: 320 }, lights: group.lights, ceiling: group.ceiling, faces: { ceiling: true, left: true, right: true }, letters: room.things.map(() => null), glints: true, sharp: 0.5, joined: false };
};
/** How bright a picture is at a place of it, from 0 to 255. */
const at = (picture: LightPicture, x: number, y: number) => {
  const i = (Math.min(picture.height - 1, Math.floor(y * picture.height)) * picture.width + Math.min(picture.width - 1, Math.floor(x * picture.width))) * 4;
  return (picture.data[i] + picture.data[i + 1] + picture.data[i + 2]) / 3;
};
/** All the light a face gets: a picture covers only the part of it that is lit. */
const all = (picture: LightPicture) => {
  let sum = 0;
  for (let i = 0; i < picture.data.length; i += 4) sum += picture.data[i] + picture.data[i + 1] + picture.data[i + 2];
  return (sum / (picture.data.length / 4) / 3) * picture.w * picture.h;
};

test("a candle lights the books beside it, the nearer side more, and nothing it cannot reach", () => {
  const room = roomOf([book(60), candle(110), book(140), book(178), book(216), book(320, { away: true })]);
  const { pictures, books } = lightRoom(orderOf(room), {});
  assert.ok(pictures.wall && pictures.floor && pictures.board);
  const [left, , right, next, third, away] = books;
  assert.ok(left && right);
  // The side towards the flame is the brighter one.
  assert.ok(at(left.picture, 0.95, 0.75) > at(left.picture, 0.1, 0.75), "the left book");
  assert.ok(at(right.picture, 0.05, 0.75) > at(right.picture, 0.9, 0.75), "the right book");
  // Weaker from book to book.
  const most = (book: (typeof books)[number]) => book?.most ?? 0;
  assert.ok(most(right) > most(next) && most(next) >= most(third), `${most(right)} ${most(next)} ${most(third)}`);
  // A book that is away is only an outline: no light on it.
  assert.equal(away, null);
});

test("no light is a filled box: on every spine it fades, and it is nowhere stronger than its ceiling", () => {
  const room = roomOf([book(60), candle(110), book(140)]);
  const { pictures, books } = lightRoom(orderOf(room), {});
  const every = [...Object.values(pictures), ...books.flatMap((b) => (b ? [b.picture] : []))];
  assert.ok(every.length >= 6);
  for (const picture of every) {
    assert.equal(picture.data.length, picture.width * picture.height * 4);
    for (let i = 0; i < picture.data.length; i++) if (i % 4 !== 3) assert.ok(picture.data[i] <= Math.ceil(255 * CEILING) + 1);
  }
  for (const lit of books) {
    if (!lit) continue;
    // Bright near the flame, dark at the far upper corner.
    const levels = [0.02, 0.25, 0.5, 0.75, 0.98].flatMap((y) => [0.02, 0.5, 0.98].map((x) => at(lit.picture, x, y)));
    assert.ok(Math.max(...levels) > 4 * Math.min(...levels) + 4, levels.map(Math.round).join(" "));
  }
});

test("a book throws a shadow on the wall behind it", () => {
  const lit = (things: Standing[]) => lightRoom(orderOf(roomOf(things)), {}).pictures.wall!;
  const free = lit([candle(110)]);
  const shaded = lit([candle(110), book(140), book(178)]);
  assert.ok(all(shaded) < 0.9 * all(free), `${all(shaded).toFixed(1)} of ${all(free).toFixed(1)}`);
});

test("the ornaments take the light from the side it comes from, and a lamp shines by itself", () => {
  const room = roomOf([candle(60), { kind: "deco", x: 130, w: 42, h: 60, lean: 0, away: false, ornament: "GLOBE" }, { kind: "deco", x: 250, w: 48, h: 80, lean: 0, away: false, ornament: "LAMP" }]);
  const lights = [0, 2].map((i) => lampAt(room, i, 1)!);
  assert.equal(lampAt(room, 1, 1), null);
  const strength = (passes: ReturnType<typeof passesOn>, pass: string) => Math.max(0, ...passes.filter((p) => p.pass === pass).flatMap((p) => p.colour));
  const byCandle = passesOn(room, 1, [lights[0]], false);
  const byLamp = passesOn(room, 1, [lights[1]], false);
  assert.ok(strength(byCandle, "left") > strength(byCandle, "right"), JSON.stringify(byCandle));
  assert.ok(strength(byLamp, "right") > strength(byLamp, "left"), JSON.stringify(byLamp));
  assert.ok(strength(passesOn(room, 2, [lights[1]], false), "self") > 0);
});
