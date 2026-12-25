// Which lights reach a compartment, sorted by how they change: what is steady is one picture, a
// candle has its own because it flickers, the bulbs of a board twinkle in two groups, and every
// burst comes and goes (tools/render/reference/README.md, sections 5 and 8).

import { bulbsFor } from "./festive.ts";
import type { ShellName, Triple } from "./light.ts";
import { BULB, BURST_BOUNCE, BURST_DIRECT, BURST_LEVEL, CEILING, LAMPS, SHELLS, tint } from "./light.ts";
import type { RoomLight } from "./lightwork.ts";
import { ornamentSpec } from "./ornaments.ts";
import type { Room } from "./room.ts";
import { CASE } from "./wood.ts";

/** A light is counted a little higher than its picture shows it, as its foot stands back on the board. */
export const LIGHT_HIGHER = 6;

/** Lights that change together, and so share their pictures. */
export interface LightGroup {
  /** Its name within the compartment. */
  key: string;
  lights: RoomLight[];
  ceiling: number;
  /** How its strength changes: not at all, as a flame, as the bulbs of a board, or as a burst. */
  change: "steady" | "flame" | "twinkle" | "burst";
  /** For a flame: which one, so that no two flicker alike. For bulbs: which of the two groups. */
  seed: number;
}

/** The strongest a flame burns, of what it does on average. Its pictures are worked out this strong, and shown at a part of it. */
export const FLICKER_MAX = 1.1;
/** How long the flicker of a flame is before it comes round again, in seconds, and in how many steps it is told to the browser. */
export const FLICKER_LOOP = 11.5;

/**
 * How strongly a flame burns t seconds on, 1 on average: two uneven waves (2.3 and 0.48 seconds),
 * and twice in a loop a dip to 0.82 over a quarter of a second.
 */
export function flicker(t: number, seed: number): number {
  const turn = (seed % 256) * 0.7;
  const waves = 1 + 0.06 * Math.sin((2 * Math.PI * t) / 2.3 + turn) + 0.04 * Math.sin((2 * Math.PI * t * 24) / FLICKER_LOOP + 1.7 * turn);
  const at = (((t + turn) % FLICKER_LOOP) + FLICKER_LOOP) % FLICKER_LOOP;
  const dip = [2.9, 8.1].map((begins) => (at - begins) / 0.25).find((into) => into >= 0 && into <= 1);
  return waves * (dip === undefined ? 1 : 1 - 0.18 * Math.sin(Math.PI * dip) ** 2);
}

/** The light of the ornament at [index] of a room, or null for one that gives none. [share]: how much a lamp does in this room (light.ts, lampShare). */
export function lampAt(room: Room, index: number, share: number): RoomLight | null {
  const thing = room.things[index];
  const kind = thing.ornament ?? "";
  if (kind !== "CANDLE" && kind !== "LAMP" && kind !== "COMPUTER") return null;
  const lamp = LAMPS[kind];
  const [x, y] = ornamentSpec(kind)!.light!;
  return { x: thing.x + x, y: room.high - thing.h + y - LIGHT_HIGHER, z: lamp.z, far: lamp.far, colour: [...lamp.colour], k: lamp.k * share, kind: kind === "LAMP" ? "shaded" : "bare", own: index };
}

/** The bulbs of a board twinkle in two groups, each in its own time (lib/festive.ts, bulbsFor). */
export const TWINKLES = 2;

/** The bulbs of the fairy lights that shine into a room: those on its own board, and those on the board above it. They do as much as a lamp does there: [share]. */
export function bulbLights(room: Room, share = 1): RoomLight[] {
  const bulbs = bulbsFor(room.wide);
  const string = (y: number): RoomLight[] => bulbs.map((bulb) => ({ x: bulb.at * room.wide, y, z: BULB.z, far: BULB.far, colour: BULB.colours[bulb.colour], k: BULB.k * share, kind: "bulb", own: -1 }));
  return [...(room.number > 0 ? string(-5) : []), ...string(room.high + CASE.boardFront - 5)];
}

/** So many flames of a compartment have pictures of their own. */
export const MOST_FLAMES = 2;

export interface Lighting {
  /** How much a lamp does in this room. */
  share: number;
  /** Whether anything moves: a flame that stands still is one of the steady lights. */
  moving: boolean;
  /** Fairy lights hang on the boards. */
  bulbs: boolean;
  /** Other lights that stand still: bursts at New Year, where nothing is to move. */
  more?: RoomLight[];
}

/**
 * The lights that stand in a room or hang on its boards, in groups. Where bulbs twinkle, the edge
 * of the board they hang on twinkles with them, in two groups; everything else is too far from
 * them for it to be seen, and takes their light as it is on average.
 */
export function lightGroups(room: Room, { share, moving, bulbs, more = [] }: Lighting): LightGroup[] {
  const lamps = room.things.map((_, i) => lampAt(room, i, share)).filter((light) => light !== null);
  const flames = moving ? lamps.filter((light) => room.things[light.own].ornament === "CANDLE") : [];
  const strings = bulbs ? bulbLights(room, share) : [];
  const steady: RoomLight[] = [...lamps.filter((light) => !flames.includes(light)), ...more, ...(moving ? strings.map((light): RoomLight => ({ ...light, k: light.k * TWINKLE_MEAN, on: "rest" })) : strings)];
  const groups: LightGroup[] = [];
  // Two flames at most burn on their own: a third one flickers with the second.
  const burning = flames.length > MOST_FLAMES ? [...flames.slice(0, MOST_FLAMES - 1).map((flame) => [flame]), flames.slice(MOST_FLAMES - 1)] : flames.map((flame) => [flame]);
  if (steady.length > 0) groups.push({ key: "steady", lights: steady, ceiling: CEILING, change: "steady", seed: 0 });
  for (const lights of burning) {
    groups.push({ key: `flame${lights[0].own}`, lights: lights.map((light) => ({ ...light, k: light.k * FLICKER_MAX })), ceiling: CEILING, change: "flame", seed: Math.round(room.below + lights[0].x) });
  }
  if (moving && bulbs) {
    const own = strings.filter((light) => light.y > 0);
    const groupOf = bulbsFor(room.wide, room.number).map((bulb) => bulb.group);
    for (let n = 0; n < TWINKLES; n++) groups.push({ key: `twinkle${n}`, lights: own.filter((_, i) => groupOf[i] === n).map((light) => ({ ...light, on: "board" })), ceiling: CEILING, change: "twinkle", seed: n });
  }
  return groups;
}

/** The bulbs of a board breathe between full light and TWINKLE_LEAST of it, slowly, each group in its own time: these many seconds there and back. */
export const TWINKLE_LEAST = 0.45;
export const TWINKLE_MEAN = 0.73;
export const TWINKLE_PERIODS = [3.6, 4.9] as const;

// ---- the light of a burst ----

/** A burst, where it is seen from a room: its middle in the room's own pixels. */
export interface BurstAt {
  shell: ShellName;
  x: number;
  y: number;
}

/** How far away, up or down, a burst still lights a compartment. */
export const BURST_REACH = 420;

/** What a burst does to a room, at [strength] of its light (BURST_LEVEL for one that moves). Null where it is too far away to be seen. */
export function burstLights(room: Room, burst: BurstAt, strength: number): RoomLight[] | null {
  if (Math.max(0, -burst.y, burst.y - room.high) > BURST_REACH) return null;
  const colour: Triple = tint(SHELLS[burst.shell]);
  const { x, y } = burst;
  return [
    { x, y, z: BURST_DIRECT.z, far: BURST_DIRECT.far, colour, k: BURST_DIRECT.k * strength, kind: "fire", own: -1 },
    { x, y, z: BURST_BOUNCE.z, far: BURST_BOUNCE.far, colour, k: BURST_BOUNCE.k * strength, kind: "bounce", own: -1 },
  ];
}

export function burstGroup(room: Room, burst: BurstAt, key: string): LightGroup | null {
  const lights = burstLights(room, burst, BURST_LEVEL);
  return lights && { key, lights, ceiling: CEILING, change: "burst", seed: 0 };
}
