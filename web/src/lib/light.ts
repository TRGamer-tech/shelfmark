// The light of the shelf: pure functions, no drawing. A port of tools/render/reference/light.js
// (the app ports the same file, ui/components/Light.kt) and tested against its answers,
// test/fixtures/light-cases.json. Lengths are in CSS pixels, which are dp on a phone. x runs to
// the right, y down, z towards the viewer: z = 0 is the front of the bookcase, the wall behind it
// is at z = -186.

/** The depth of the case; how far in front of it the eye is; how far the books stand back from the edge, and how deep they are. */
export const CASE_DEPTH = 186;
export const EYE_AWAY = 1192;
export const SET_BACK = 18;
export const BOOK_DEPTH = 97;

/**
 * Light is a gain: a surface that gets L more light than the room gives is 1 + G x L times as
 * bright. The blend mode color-dodge does exactly that with a picture that holds gain(L), and no
 * picture holds more than CEILING.
 */
export const G = 2.2;
export const CEILING = 0.74;
/**
 * The pictures of a burst are worked out at this much of its light and shown at a part of them.
 * A picture of its brightest moment would not do: what is shown at a part of a picture that has
 * turned a pale wall white is grey, not warm.
 */
export const BURST_LEVEL = 0.35;

/** Where the eye is on the shelf area: in the middle of its width, and at this part of its visible height. An adult looks down on most shelves. */
export const EYE_HEIGHT = 0.3;
/** Above that height, in both clients the bar at the top and the row of chips below it. It counts whether the page is scrolled or not. */
export const EYE_TOP = 112;
/** Where nothing may move with the scroll, every row is seen as if it stood at this part of the visible height. */
export const FROZEN_ROW = 0.62;
/** Glints are worked out for an eye that stays where it is, so far above the floor of the compartment: light pictures do not depend on scrolling. */
export const GLINT_EYE = 224;

export interface Point {
  x: number;
  y: number;
}

export type Pair = [number, number];
export type Triple = [number, number, number];

/** A light: where it is, and how far it reaches. */
export interface Glow {
  x: number;
  y: number;
  z: number;
  far: number;
}

/** Seen from the eye, something at depth z shrinks towards the eye point by this factor. */
export const scaleAt = (z: number): number => EYE_AWAY / (EYE_AWAY - z);

/** Where a point of the shelf is seen, from [eye]. */
export function project(eye: Point, x: number, y: number, z: number): Pair {
  const s = scaleAt(z);
  return [eye.x + (x - eye.x) * s, eye.y + (y - eye.y) * s];
}

/** What is left of a light at distance r. */
export const falloff = (r: number, far: number): number => Math.pow(1 + (r / far) * (r / far), -1.5);

/** What a light picture holds for the light l: color-dodge makes 1 + G x l of it. */
export const gain = (l: number, ceiling: number = CEILING): number => Math.min(ceiling, 1 - 1 / (1 + G * Math.max(0, l)));

/**
 * One point of a surface under one light: p its place, n its unit normal, [shine] 0 to 1. Says
 * how much of the light comes back dull (coloured by the surface) and how much as a glint towards
 * the eye.
 */
export function lightAt(px: number, py: number, pz: number, nx: number, ny: number, nz: number, shine: number, light: Glow, eye: Point, out: { dull: number; glint: number }): { dull: number; glint: number } {
  let lx = light.x - px;
  let ly = light.y - py;
  let lz = light.z - pz;
  const r = Math.sqrt(lx * lx + ly * ly + lz * lz) || 1e-3;
  lx /= r;
  ly /= r;
  lz /= r;
  const f = Math.pow(1 + (r / light.far) * (r / light.far), -1.5);
  const d = nx * lx + ny * ly + nz * lz;
  let ex = eye.x - px;
  let ey = eye.y - py;
  let ez = EYE_AWAY - pz;
  const e = Math.sqrt(ex * ex + ey * ey + ez * ez);
  ex /= e;
  ey /= e;
  ez /= e;
  const hx = lx + ex;
  const hy = ly + ey;
  const hz = lz + ez;
  const h = Math.sqrt(hx * hx + hy * hy + hz * hz) || 1e-3;
  const s = Math.max(0, (nx * hx + ny * hy + nz * hz) / h);
  out.dull = Math.max(0, (d + 0.06) / 1.06) * f;
  out.glint = d > 0 ? shine * shine * Math.pow(s, 6 + 70 * shine) * f * 2.2 : 0;
  return out;
}

/** Something that stands on a board, seen from the front: where it begins, how wide and how high it is. */
export interface Blocker {
  x: number;
  w: number;
  h: number;
}

/**
 * The outline of the part of the wall a light sees over the things beside it, in a compartment
 * from [left] to [right] and from [ceiling] to [foot].
 */
export function sees(light: Point, items: readonly Blocker[], left: number, right: number, ceiling: number, foot: number): Pair[] {
  const side = (dir: 1 | -1): Pair[] => {
    const edge = dir < 0 ? left : right;
    let steep = -Infinity;
    const near = items.filter((i) => (dir < 0 ? i.x + i.w <= light.x + 1 : i.x >= light.x - 1)).sort((a, b) => dir * (a.x - b.x));
    if (near.length === 0) {
      return [
        [edge, foot],
        [edge, ceiling],
      ];
    }
    const points: Pair[] = [[dir < 0 ? near[0].x + near[0].w : near[0].x, foot]];
    for (const it of near) {
      const top = foot - it.h;
      for (const x of dir < 0 ? [it.x + it.w, it.x] : [it.x, it.x + it.w]) {
        const m = (light.y - top) / Math.max(1, Math.abs(x - light.x));
        if (m > steep) {
          steep = m;
          points.push([x, top]);
        }
      }
    }
    const y = light.y - steep * Math.abs(edge - light.x);
    if (y < ceiling) points.push([light.x + (dir * (light.y - ceiling)) / steep, ceiling]);
    else points.push([edge, y], [edge, ceiling]);
    return points;
  };
  return [...side(-1), ...side(1).reverse()];
}

/** Something that stands on a board, seen from above: from x0 to x1, and from d0 to d1 behind the front edge. */
export interface Footprint {
  x0: number;
  x1: number;
  d0: number;
  d1: number;
}

/** The shadows on the floor, seen from above (x and depth, 0 at the front edge): every box throws the quads its four sides cut out of the light, [far] long. */
export function shadows(light: { x: number; d: number }, boxes: readonly Footprint[], far = 700): Pair[][] {
  const out: Pair[][] = [];
  for (const b of boxes) {
    const corners: Pair[] = [
      [b.x0, b.d0],
      [b.x1, b.d0],
      [b.x1, b.d1],
      [b.x0, b.d1],
    ];
    const away = ([x, d]: Pair): Pair => {
      const dx = x - light.x;
      const dd = d - light.d;
      const l = Math.hypot(dx, dd) || 1;
      return [x + (dx / l) * far, d + (dd / l) * far];
    };
    for (let i = 0; i < 4; i++) {
      const p = corners[i];
      const q = corners[(i + 1) % 4];
      out.push([p, q, away(q), away(p)]);
    }
    out.push(corners);
  }
  return out;
}

// ---- the lights ----

/** The lights that stand on a shelf (reference, section 5): how deep they are, how far they reach, their colour and their strength. */
export const LAMPS = {
  CANDLE: { z: 6, far: 150, colour: [1, 0.64, 0.33], k: 1.35 },
  LAMP: { z: 6, far: 160, colour: [1, 0.78, 0.52], k: 1.25 },
  COMPUTER: { z: 34, far: 74, colour: [0.42, 1, 0.52], k: 0.75 },
} as const satisfies Record<string, { z: number; far: number; colour: readonly [number, number, number]; k: number }>;
/** In daylight, on a light wall outside the New Year, a lamp does little. */
export const DAYLIGHT = 0.32;
/** A bulb of the fairy lights: how far it reaches, how deep it hangs, its strength, and the four colours, as the bulbs come in (lib/festive.ts). */
export const BULB = {
  z: 9,
  far: 24,
  k: 1,
  colours: [
    [1, 0.78, 0.42],
    [1, 0.36, 0.26],
    [0.42, 1, 0.48],
    [1, 0.62, 0.22],
  ] as Triple[],
} as const;
/** A burst lights the shelf directly, and the fronts of the books through the room behind the reader. */
export const BURST_DIRECT = { z: -140, far: 170, k: 7 } as const;
export const BURST_BOUNCE = { z: 260, far: 330, k: 1.25 } as const;

/** How bright the room itself is, and the veil of the night (rgb of VEIL_COLOUR) the wall gets at New Year. */
export const ROOM_LIGHT = { light: 1, dark: 0.78, newYear: 0.48 } as const;
export const VEIL_COLOUR = "6, 7, 16";
export const WALL_NIGHT = { light: 0.6, dark: 0.3 } as const;

/** How bright the room is behind a light or a dark wall, at New Year or on any other day. */
export function roomLight(darkWall: boolean, newYear: boolean): number {
  return newYear ? ROOM_LIGHT.newYear : darkWall ? ROOM_LIGHT.dark : ROOM_LIGHT.light;
}

/** How much a lamp does: all of it in the dark, a third of it in daylight. */
export function lampShare(darkWall: boolean, newYear: boolean): number {
  return darkWall || newYear ? 1 : DAYLIGHT;
}

// ---- fireworks ----

export interface Shell {
  stars: number;
  speed: number;
  drag: number;
  fall: number;
  /** How long it burns, in seconds. */
  burn: number;
  /** Every star draws a trail of [seg] pieces, this many seconds long. */
  tail: number;
  seg: number;
  from: Triple;
  to: Triple;
  width: number;
  spread: number;
}

export type ShellName = "willow" | "peony" | "crown";

export const SHELLS: Record<ShellName, Shell> = {
  willow: { stars: 84, speed: 205, drag: 1.75, fall: 62, burn: 3.4, tail: 1.05, seg: 12, from: [255, 226, 160], to: [232, 128, 40], width: 1.15, spread: 0.1 },
  peony: { stars: 110, speed: 330, drag: 2.7, fall: 46, burn: 1.7, tail: 0.2, seg: 4, from: [255, 246, 238], to: [255, 52, 62], width: 1.7, spread: 0.05 },
  crown: { stars: 90, speed: 300, drag: 2.35, fall: 50, burn: 2.3, tail: 0.5, seg: 8, from: [240, 248, 255], to: [96, 170, 255], width: 1.3, spread: 0.06 },
};

/** How long the light of a burst takes to rise. */
export const BURST_RISE = 0.09;

/** The light of a burst t seconds after it began. */
export const glow = (shell: Shell, t: number): number => (t < 0 ? 0 : Math.min(1, t / BURST_RISE) * (0.45 * Math.exp(-t * 7) + 0.55 * Math.pow(Math.max(0, 1 - t / shell.burn), 1.35)));

/** How strongly the pictures of a burst are shown t seconds after it began. */
export const burstShare = (shell: Shell, t: number): number => Math.min(1, glow(shell, t) / BURST_LEVEL);

/** The colour of its light, 0 to 1. */
export const tint = (shell: Shell): Triple => shell.from.map((v, i) => (v * 0.45 + shell.to[i] * 0.55) / 255) as Triple;

/** How far a star has flown t seconds after the burst, for every pixel a second it left with. */
export const flown = (shell: Shell, t: number): number => (1 - Math.exp(-shell.drag * t)) / shell.drag;

/** How far it has fallen by then. */
export const fallen = (shell: Shell, t: number): number => (1.9 * shell.fall * (t - flown(shell, t))) / shell.drag;

/** The place of a star t seconds after the burst, from its centre. */
export function star(shell: Shell, vx: number, vy: number, t: number): Pair {
  const e = flown(shell, t);
  return [vx * e, vy * e + fallen(shell, t)];
}
