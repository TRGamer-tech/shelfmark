// The grain of the wood the bookcase is made of: thin streaks of varying darkness and width,
// and now and then a small knot. It is drawn once, from fixed seeds, as two small pictures
// that repeat: one along the front of a board, one up an upright. The same every time the
// shelf is drawn, so nothing about the wood changes from one look to the next.

import { javaHash } from "./shelf.ts";

/** How long one picture of a board's grain is before it repeats, in pixels. */
export const BOARD_GRAIN_LENGTH = 900;
/** How high the front of a board is, and so its grain. */
export const BOARD_FRONT = 15;
/** How wide an upright is, and how long one picture of its grain is. */
export const POST_WIDTH = 8;
export const POST_GRAIN_LENGTH = 360;

const DARK = "#3a2210";
const LIGHT = "#ffecd0";

/** A small random number generator (mulberry32) that gives the same numbers for the same seed. */
function randomFrom(seed: number): () => number {
  let state = seed >>> 0;
  return () => {
    state = (state + 0x6d2b79f5) >>> 0;
    let t = state;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

const n = (value: number) => (Math.round(value * 10) / 10).toString();

interface Streak {
  /** Where it starts along the grain, how far it runs, and where it lies across it. */
  at: number;
  length: number;
  across: number;
  bend: number;
  width: number;
  alpha: number;
  light: boolean;
}

function streaks(random: () => number, count: number, lights: number, length: [number, number], across: [number, number], width: [number, number], period: number): Streak[] {
  return Array.from({ length: count + lights }, (_, i) => {
    const light = i >= count;
    return {
      at: random() * period,
      length: length[0] + random() * (length[1] - length[0]),
      across: across[0] + random() * (across[1] - across[0]),
      bend: (random() - 0.5) * 1.4,
      width: width[0] + random() * (width[1] - width[0]) * (light ? 0.7 : 1),
      alpha: light ? 0.05 + random() * 0.07 : 0.06 + random() * 0.14,
      light,
    };
  });
}

function path(d: string, s: Streak): string {
  return `<path d="${d}" stroke="${s.light ? LIGHT : DARK}" stroke-opacity="${Math.round(s.alpha * 100) / 100}" stroke-width="${n(s.width)}"/>`;
}

/** A streak drawn where it lies and, where it runs off the end, once more from the start, so the picture repeats without a seam. */
function wrapped(s: Streak, period: number, draw: (from: number) => string): string {
  return draw(s.at) + (s.at + s.length > period ? draw(s.at - period) : "");
}

function svg(width: number, height: number, body: string): string {
  return `<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="${height}" viewBox="0 0 ${width} ${height}" fill="none" stroke-linecap="round">${body}</svg>`;
}

/** The grain along the front of a board: long streaks across it, and one small knot. */
export function boardGrainSvg(seed = 1807): string {
  const random = randomFrom(seed);
  const period = BOARD_GRAIN_LENGTH;
  const lines = streaks(random, 24, 8, [70, 330], [1.5, BOARD_FRONT - 1.5], [0.4, 1.3], period)
    .map((s) =>
      wrapped(s, period, (x) => path(`M${n(x)} ${n(s.across)}Q${n(x + s.length / 2)} ${n(s.across + s.bend)} ${n(x + s.length)} ${n(s.across)}`, s)),
    )
    .join("");
  // The knot, with the grain parting around it.
  const kx = 120 + random() * (period - 240);
  const ky = 5 + random() * 5;
  const knot =
    `<ellipse cx="${n(kx)}" cy="${n(ky)}" rx="2.4" ry="1.3" fill="${DARK}" fill-opacity=".4" stroke="none"/>` +
    `<ellipse cx="${n(kx)}" cy="${n(ky)}" rx="4.4" ry="2.3" stroke="${DARK}" stroke-opacity=".22" stroke-width=".6"/>` +
    `<path d="M${n(kx - 16)} ${n(ky - 2.6)}Q${n(kx)} ${n(ky - 5.2)} ${n(kx + 16)} ${n(ky - 2.6)}M${n(kx - 16)} ${n(ky + 2.6)}Q${n(kx)} ${n(ky + 5.2)} ${n(kx + 16)} ${n(ky + 2.6)}" stroke="${DARK}" stroke-opacity=".14" stroke-width=".6"/>`;
  return svg(period, BOARD_FRONT, lines + knot);
}

/** The grain up an upright: the same streaks, standing. An upright is too narrow for a knot. */
export function postGrainSvg(seed = 2611): string {
  const random = randomFrom(seed);
  const period = POST_GRAIN_LENGTH;
  const lines = streaks(random, 9, 3, [50, 200], [1, POST_WIDTH - 1], [0.35, 0.8], period)
    .map((s) =>
      wrapped(s, period, (y) => path(`M${n(s.across)} ${n(y)}Q${n(s.across + s.bend * 0.5)} ${n(y + s.length / 2)} ${n(s.across)} ${n(y + s.length)}`, s)),
    )
    .join("");
  return svg(POST_WIDTH, period, lines);
}

/** A picture as a CSS url(). */
export function cssUrlOf(svgText: string): string {
  return `url("data:image/svg+xml,${encodeURIComponent(svgText)}")`;
}

export const BOARD_GRAIN = cssUrlOf(boardGrainSvg());
export const POST_GRAIN = cssUrlOf(postGrainSvg());

/**
 * Where along its grain a board starts, so that the boards of a bookcase are not all cut
 * from the same place: fixed for a shelf and its row, like everything else about it.
 */
export function grainOffset(shelfKey: string, row: number): number {
  return ((Math.imul(javaHash(shelfKey), 31) + Math.imul(row, 337)) >>> 0) % BOARD_GRAIN_LENGTH;
}
