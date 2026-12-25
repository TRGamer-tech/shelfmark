// The fireworks of the New Year (tools/render/reference/README.md, section 6): real shells,
// computed and not drawn (lib/light.ts, SHELLS). Here is when and where they burst, how strong
// their light is at a moment, and where every star is. Free of the browser; Fireworks.tsx shows
// them, and the app has the same plan (ui/components/Fireworks.kt).

import type { Shell, ShellName, Triple } from "./light.ts";
import { BURST_RISE, SHELLS, burstShare, fallen, flown, glow } from "./light.ts";
import type { Room } from "./room.ts";
import { isBook } from "./room.ts";

/** Numbers from 0 to 1 that are the same for the same seed every time, in the app as well. */
export function dice(seed: number): () => number {
  let a = seed | 0;
  return () => {
    a = (a + 0x6d2b79f5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

/** A star of a burst: how fast it leaves the middle, how long it burns, and when it gutters. */
export interface Star {
  vx: number;
  vy: number;
  burn: number;
  phase: number;
}

/** The stars of a burst, spread evenly over a ball and then shaken. */
export function starsOf(shell: Shell, seed: number): Star[] {
  const roll = dice(seed);
  return Array.from({ length: shell.stars }, (_, i) => {
    const z = 1 - (2 * (i + 0.5)) / shell.stars;
    const angle = i * 2.39996 + (roll() - 0.5) * 0.35;
    const around = Math.sqrt(1 - z * z);
    const speed = shell.speed * (1 - shell.spread * 2 * roll());
    return { vx: Math.cos(angle) * around * speed, vy: z * speed * 0.98, burn: shell.burn * (0.72 + 0.28 * roll()), phase: roll() * 6.28 };
  });
}

/** Whether a star shows t seconds after the burst: near its end it gutters, then it is out. */
export const shows = (star: Star, t: number): boolean => t <= star.burn && !(t > star.burn * 0.62 && Math.sin(t * 38 + star.phase) < -0.2);

/** The youngest pieces of a trail that also have a wide faint glow around them. With them, no three shells of a plan take more than 36 line calls a frame. */
export const GLOWING: Record<ShellName, number> = { willow: 4, peony: 2, crown: 2 };
/** So many line calls a burst takes: one for every age of its trails, and one for each that glows. */
export const callsOf = (shell: ShellName): number => SHELLS[shell].seg + GLOWING[shell];
export const MOST_CALLS = 36;

export const mixed = (a: Triple, b: Triple, t: number): Triple => a.map((v, i) => v * (1 - t) + b[i] * t) as Triple;

/** One line call of a burst: all pieces of its trails of one age, how wide, in which colour and how strong. [from] and [to] say how far a star has flown and fallen at either end. */
export interface TrailPiece {
  from: { flown: number; fallen: number };
  to: { flown: number; fallen: number };
  colour: Triple;
  alpha: number;
  width: number;
}

/** The line calls of a burst t seconds after it began, the oldest pieces first. */
export function trail(name: ShellName, t: number): TrailPiece[] {
  const shell = SHELLS[name];
  const pieces: TrailPiece[] = [];
  const at = (u: number) => ({ flown: flown(shell, u), fallen: fallen(shell, u) });
  const hot = mixed(shell.from, shell.to, Math.min(1, t / (shell.burn * 0.55)));
  const left = Math.pow(Math.max(0, 1 - t / shell.burn), 0.55);
  for (let k = shell.seg - 1; k >= 0; k--) {
    const u1 = t - (shell.tail * k) / shell.seg;
    if (u1 <= 0) continue;
    const u0 = Math.max(0, t - (shell.tail * (k + 1)) / shell.seg);
    const f = 1 - k / shell.seg;
    const piece = { from: at(u0), to: at(u1), colour: mixed(hot, shell.to, 1 - f * f) };
    const fade = f * f * left;
    const width = shell.width * (0.35 + 0.65 * f);
    if (k < GLOWING[name]) pieces.push({ ...piece, alpha: 0.1 * fade, width: width * 4.2 });
    pieces.push({ ...piece, alpha: 0.95 * fade, width });
  }
  return pieces;
}

// ---- their light ----

/** How strongly the light pictures of a burst are shown t seconds after it began (light.ts, BURST_LEVEL). */
export const strengthAt = (name: ShellName, t: number): number => burstShare(SHELLS[name], t);
/** The light it does to an ornament, which is full for longer (tools/render/reference/README.md, "The same on both sides", 11). */
export const strengthOnThings = (name: ShellName, t: number): number => Math.min(1, 5.25 * glow(SHELLS[name], t));

/** The strength of a burst over its life as the browser is told it: often while it rises and flashes, then ever less often. */
export function strengthFrames(name: ShellName, of: (name: ShellName, t: number) => number): { offset: number; opacity: number }[] {
  const { burn } = SHELLS[name];
  const times = [0, BURST_RISE / 3, (2 * BURST_RISE) / 3, BURST_RISE, 0.14, 0.2, 0.28, 0.38, 0.5, 0.65];
  for (let t = 0.85; t < burn; t += 0.2) times.push(t);
  times.push(burn);
  return times.map((t) => ({ offset: Math.min(1, t / burn), opacity: Math.round(of(name, t) * 1000) / 1000 }));
}

// ---- when and where ----

/** At most three bursts at once, and never two that begin within 1.2 seconds: always fewer than three flashes a second. */
export const MOST_BURSTS = 3;
export const LEAST_GAP = 1.2;
const MOST_GAP = 2.3;
/** The first burst comes this long after the fireworks appear, and a place is free this long after its burst went out. */
const FIRST = 0.7;
const AFTERGLOW = 0.25;

/** When a burst comes and what it is. [x] and [y] choose among the places there are. */
export interface PlannedBurst {
  number: number;
  start: number;
  shell: ShellName;
  x: number;
  y: number;
  seed: number;
}

/** The fireworks of a day, in the order they burst, from its seed alone. Of any three in a row at most one is a willow, whose long trails take the most to draw. */
export class FireworkPlan {
  private readonly seed: number;
  private readonly bursts: PlannedBurst[] = [];

  constructor(seed: number) {
    this.seed = seed;
  }

  at(number: number): PlannedBurst {
    while (this.bursts.length <= number) this.bursts.push(this.next(this.bursts.length));
    return this.bursts[number];
  }

  private next(n: number): PlannedBurst {
    const { seed, bursts } = this;
    const roll = dice(seed * 31 + n * 7919);
    let shell: ShellName;
    if (n % MOST_BURSTS === 0) shell = n === 0 || roll() < 0.75 ? "willow" : "crown";
    else if (n % MOST_BURSTS === 1) shell = "peony";
    else shell = roll() < 0.7 ? "crown" : "peony";
    let start = FIRST;
    if (n > 0) start = bursts[n - 1].start + LEAST_GAP + (MOST_GAP - LEAST_GAP) * roll();
    // The burst that had this place before has gone out by then: never more than three at once.
    const before = bursts[n - MOST_BURSTS];
    if (before) start = Math.max(start, before.start + SHELLS[before.shell].burn + AFTERGLOW);
    // Steps of the golden ratio: each is well away from the ones before it.
    const x = ((seed * 0.137 + n * 0.618034) % 1) * 0.86 + 0.14 * roll();
    const y = ((seed * 0.291 + n * 0.754878) % 1) * 0.86 + 0.14 * roll();
    return { number: n, start, shell, x, y, seed: seed * 17 + n };
  }
}

/** The bursts that stand still, each at its best moment: where on what is seen of the shelf, as parts of it. Gold on the right, red on the left below it, silver and blue on the right again. */
export const STILL_BURSTS: readonly { shell: ShellName; t: number; x: number; y: number; seed: number }[] = [
  { shell: "willow", t: 1.5, x: 0.7, y: 0.3, seed: 5 },
  { shell: "peony", t: 0.55, x: 0.2, y: 0.52, seed: 9 },
  { shell: "crown", t: 0.7, x: 0.76, y: 0.82, seed: 21 },
];

/**
 * Where in a compartment a burst is best seen: the places its middle can have, across it, that no
 * book hides, each with how wide the gap is. A compartment without a gap shows it above its books.
 */
export function gapsIn(room: Room): { x: number; wide: number }[] {
  const tall = room.things.filter((thing) => isBook(thing) && !thing.away).sort((a, b) => a.x - b.x);
  const gaps: { x: number; wide: number }[] = [];
  let from = 0;
  for (const thing of [...tall, { x: room.wide, w: 0 }]) {
    const wide = thing.x - from;
    // A wide gap has more than one place.
    const places = Math.max(1, Math.floor(wide / 90));
    if (wide >= 34) for (let i = 0; i < places; i++) gaps.push({ x: from + (wide * (i + 0.5)) / places, wide: wide / places });
    from = Math.max(from, thing.x + thing.w);
  }
  return gaps;
}

/** Where a burst can be: a compartment (its place in a list), and a point on its wall in the pixels of the shelf area. */
export interface BurstPlace {
  room: number;
  x: number;
  y: number;
}

/**
 * The place for a burst nearest to (x, y) of the shelf area, among compartments that begin at
 * [left] and [top] of it: in a gap between the books where there is one, never in one of the
 * compartments of [taken] while there is another. Null where there is no compartment.
 */
export function placeFor(rooms: readonly { room: Room; left: number; top: number }[], x: number, y: number, taken: readonly number[] = []): BurstPlace | null {
  let best: (BurstPlace & { far: number }) | null = null;
  rooms.forEach(({ room, left, top }, i) => {
    const gaps = gapsIn(room);
    // Without a gap it burns above the books, or behind them: its light is seen all the same.
    const spots = gaps.length > 0 ? gaps.map((gap) => ({ x: gap.x, off: 0 })) : [{ x: Math.max(40, Math.min(room.wide - 40, x - left)), off: 260 }];
    // The middle of a burst keeps clear of the board above and of the books' feet.
    const at = top + Math.max(0.28 * room.high, Math.min(0.6 * room.high, y - top));
    for (const spot of spots) {
      const far = Math.hypot(left + spot.x - x, at - y) + spot.off + (taken.includes(i) ? 900 : 0);
      if (!best || far < best.far) best = { room: i, x: left + spot.x, y: at, far };
    }
  });
  return best && { room: (best as BurstPlace).room, x: (best as BurstPlace).x, y: (best as BurstPlace).y };
}

// ---- on a slow device ----

/** How much the fireworks of a visit are: all of it, two bursts with half their stars, bursts that stand still, and those without glints on what they light. */
export type Quality = "full" | "half" | "still" | "plain";
export const slower = (quality: Quality): Quality => (quality === "full" ? "half" : quality === "half" ? "still" : "plain");

/** Watches how long the frames take. When they take longer than 20 milliseconds on average over a second, [slow] says so. */
export class FrameWatch {
  private last = 0;
  private sum = 0;
  private count = 0;

  /** Another tab was in front: the next frame is a first one again. */
  pause(): void {
    this.last = 0;
  }

  slow(now: number): boolean {
    const took = now - this.last;
    const first = this.last === 0;
    this.last = now;
    // The first frame says nothing, and neither does one after a pause.
    if (first || took <= 0 || took > 2000) {
      this.sum = 0;
      this.count = 0;
      return false;
    }
    this.sum += took;
    this.count++;
    if (this.sum < 1000) return false;
    const slow = this.sum / this.count > 20;
    this.sum = 0;
    this.count = 0;
    return slow;
  }
}
