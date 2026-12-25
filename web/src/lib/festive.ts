// The festive season, see "The festive season" in supabase/README.md: from the first
// Sunday of Advent until 6 January the shelf is festive, in three phases. Until 26 December
// it has fairy lights and a little snow, on 31 December and 1 January fireworks on the wall,
// confetti on the boards and snow, and on the other days snow only. A few days have a
// greeting of their own. It is decided from the reader's own calendar day each time a page
// is drawn and nothing about it is kept, so on 7 January it is gone by itself. The Android
// app decides it the same way (util/FestiveSeason.kt), and both are tested against
// supabase/samples/festive-season.json.

import { fromEpochDay, toEpochDay, weekdayOf } from "./dates.ts";

/** The day that has a greeting of its own, if any. */
export type FestiveGreeting = "christmas" | "newYearsEve" | "newYear";

/** The first Sunday of Advent of a year, as a day since 1970: the fourth Sunday before 25 December. */
export function firstAdvent(year: number): number {
  const christmasEve = toEpochDay(year, 12, 24);
  // The fourth Sunday of Advent is the last Sunday before Christmas Day, 24 December itself at the latest.
  const fourth = christmasEve - (weekdayOf(christmasEve) % 7);
  return fourth - 21;
}

/** Whether a day (days since 1970, in the reader's calendar) lies in the festive season. */
export function isFestiveDay(epochDay: number): boolean {
  const { year, month, day } = fromEpochDay(epochDay);
  if (month === 1) return day <= 6;
  return epochDay >= firstAdvent(year);
}

/**
 * The phase of the season: "christmas" from the first Sunday of Advent to 26 December
 * (fairy lights and snow), "newYear" on 31 December and 1 January (fireworks, confetti and
 * snow), "winter" on the other days of the season (snow only).
 */
export type FestivePhase = "christmas" | "newYear" | "winter";

/** The phase of a day (days since 1970, in the reader's calendar), or null outside the season. */
export function festivePhase(epochDay: number): FestivePhase | null {
  if (!isFestiveDay(epochDay)) return null;
  const { month, day } = fromEpochDay(epochDay);
  if ((month === 12 && day === 31) || (month === 1 && day === 1)) return "newYear";
  // The first Sunday of Advent can fall at the end of November.
  if (month === 11 || (month === 12 && day <= 26)) return "christmas";
  return "winter";
}

/** The greeting of the day: 24 to 26 December, 31 December and 1 January. Null on every other day. */
export function festiveGreeting(epochDay: number): FestiveGreeting | null {
  const { month, day } = fromEpochDay(epochDay);
  if (month === 12 && day >= 24 && day <= 26) return "christmas";
  if (month === 12 && day === 31) return "newYearsEve";
  if (month === 1 && day === 1) return "newYear";
  return null;
}

/** The name of the text of a greeting of the day, with or without the reader's name. */
export function festiveGreetingKey(greeting: FestiveGreeting, withName: boolean): string {
  const base = greeting === "christmas" ? "greeting_christmas" : greeting === "newYearsEve" ? "greeting_new_years_eve" : "greeting_new_year";
  return withName ? `${base}_name` : base;
}

/**
 * The fairy lights of one shelf board: where each bulb hangs (from 0 to 1 along the
 * board), its colour, and how slowly it twinkles. The same width always gives the same
 * lights, so a board does not change its bulbs from one drawing to the next, and no two
 * neighbours share a colour or a rhythm: the lights never twinkle in step.
 */
export interface Bulb {
  at: number;
  colour: number;
  /** Seconds one twinkle takes, there and back. Half of it is the quickest a bulb changes. */
  period: number;
  /** Seconds the twinkle is shifted by, so that the bulbs start at different points. */
  shift: number;
}

/** So many colours the bulbs come in, as in the app: warm white, amber, a soft red and a soft green. */
export const BULB_COLOURS = 4;
/** About this far apart the bulbs hang, in pixels. */
export const BULB_SPACING = 34;

export function bulbsFor(width: number): Bulb[] {
  const count = Math.max(2, Math.round(width / BULB_SPACING));
  const bulbs: Bulb[] = [];
  for (let i = 0; i < count; i++) {
    // A fixed scatter rather than chance: the golden ratio spreads the values evenly. The
    // rhythm is the app's: every bulb breathes once in 2.5 to 5 seconds.
    const scatter = (i * 0.381966 + 0.17) % 1;
    bulbs.push({
      at: (i + 0.5) / count,
      // Every colour in turn, starting further along on every fourth bulb, so that neighbours differ.
      colour: (i * 2 + (i >> 2)) % BULB_COLOURS,
      period: 2.5 + scatter * 2.5,
      shift: -((i * 0.618034) % 1) * 5,
    });
  }
  return bulbs;
}

// ---- fireworks on the wall (the newYear phase) ----

/**
 * The colours of the fireworks, in this order: gold, rose, teal, and silver on a dark wall
 * or slate on a light one, as the app has them. The pages take them from the theme
 * (theme.ts, --firework-gold and the others), which takes them from here.
 */
export const FIREWORK_COLOURS = {
  dark: ["#F2C14E", "#F08AA0", "#6FD3C8", "#E6E8F2"],
  light: ["#C9962A", "#D0607A", "#2F9C93", "#7D86A0"],
} as const;
/** The names of the four colours, as the stylesheets have them (--firework-gold and so on). */
export const FIREWORK_NAMES = ["gold", "rose", "teal", "silver"] as const;
/** How strong a burst is at its brightest while it moves, and a burst that stands still. */
export const FIREWORK_PEAK = { dark: 0.85, light: 0.75 } as const;
export const FIREWORK_STILL = { dark: 0.55, light: 0.45 } as const;

/** So many rays a burst has, evenly spaced. */
export const BURST_RAYS = 14;
/** The radius of a burst, chosen anew for every one, in pixels. */
export const BURST_RADIUS = { min: 28, max: 46 } as const;
/** A burst keeps at least so far from the edges of the wall, in pixels. */
export const BURST_MARGIN = 40;
/** The radius of a burst that stands still. */
export const STILL_RADIUS = 36;

/**
 * The life of a moving burst, in seconds: it blooms (from a quarter of its size and from
 * nothing to its brightest, easing out), holds, and fades while its rays and dots sink a
 * little. No part of it changes its brightness faster than over half a second. Before each
 * burst its slot waits 0.8 to 4 seconds.
 */
export const BURST_TIMING = { bloom: 0.9, hold: 0.4, fade: 1.6 } as const;
export const BURST_WAIT = { min: 0.8, max: 4 } as const;
/** How far the ends of the rays and the dots sink while a burst fades, in pixels. */
export const BURST_SINK = { rays: 4, dots: 6 } as const;

/** How many bursts can be in the air at once: three on a wall narrower than 600 pixels, else five. */
export function fireworkSlots(wallWidth: number): number {
  return wallWidth < 600 ? 3 : 5;
}

/** A burst: its middle on the wall, its radius, its colour (0 to 3, see FIREWORK_COLOURS) and how far its rays are turned, in radians. */
export interface Burst {
  x: number;
  y: number;
  r: number;
  colour: number;
  turn: number;
}

/** One ray of a burst: a line from three tenths of the radius out to the radius, with a dot of radius 2 at its outer end. */
export interface Ray {
  x1: number;
  y1: number;
  x2: number;
  y2: number;
}

/** The rays of a burst around its middle. */
export function raysOf(r: number, turn: number): Ray[] {
  return Array.from({ length: BURST_RAYS }, (_, i) => {
    const angle = turn + (i * 2 * Math.PI) / BURST_RAYS;
    const [dx, dy] = [Math.cos(angle), Math.sin(angle)];
    return { x1: 0.3 * r * dx, y1: 0.3 * r * dy, x2: r * dx, y2: r * dy };
  });
}

/**
 * A burst at a random place of a wall of the given size, at least BURST_MARGIN from its
 * edges (in the middle of a wall too small for that), with a random colour, radius and turn.
 * [random] gives numbers from 0 to 1, as Math.random does.
 */
export function randomBurst(width: number, height: number, random: () => number = Math.random): Burst {
  const along = (size: number) => (size > 2 * BURST_MARGIN ? BURST_MARGIN + random() * (size - 2 * BURST_MARGIN) : size / 2);
  return {
    x: along(width),
    y: along(height),
    r: BURST_RADIUS.min + random() * (BURST_RADIUS.max - BURST_RADIUS.min),
    colour: Math.min(3, Math.floor(random() * 4)),
    turn: (random() * 2 * Math.PI) / BURST_RAYS,
  };
}

/** How long a slot waits before its next burst, in seconds. */
export function burstWait(random: () => number = Math.random): number {
  return BURST_WAIT.min + random() * (BURST_WAIT.max - BURST_WAIT.min);
}

/**
 * The four bursts that stand still, with the lively shelf off, with less movement asked for,
 * and on the front page: where they are as fractions of the wall (x along, y down), and their
 * colours. Their radius is STILL_RADIUS and their rays are not turned.
 */
export const STILL_BURSTS: readonly { x: number; y: number; colour: number }[] = [
  { x: 0.18, y: 0.12, colour: 0 },
  { x: 0.72, y: 0.22, colour: 2 },
  { x: 0.42, y: 0.55, colour: 1 },
  { x: 0.86, y: 0.7, colour: 3 },
];

// ---- confetti on the boards (the newYear phase) ----

/** About so many pieces of confetti lie on every 360 pixels of a board, and never fewer than CONFETTI_LEAST. */
export const CONFETTI_PER_360 = 14;
export const CONFETTI_LEAST = 6;
/** The top face of a board the confetti lies on (lib/wood.ts, CASE.boardTop), and how far a piece may reach over its front edge, in pixels. */
export const BOARD_TOP = 6;
export const CONFETTI_OVERHANG = 2;

/** A piece of confetti: a paper strip of 4 by 2.5 pixels turned by [angle] degrees, or a dot of radius 1.5. */
export interface Confetto {
  kind: "strip" | "dot";
  /** Where along the board it lies, from 0 to 1. */
  at: number;
  /** Where its middle lies, in pixels down from the back of the board's top face. */
  y: number;
  /** Degrees, from -40 to 40. Zero for a dot. */
  angle: number;
  /** 0 to 3: the colours of the fireworks; 4: white. */
  colour: number;
}

/** Numbers from 0 to 1 that are the same for the same seed every time (mulberry32). */
export function seeded(seed: number): () => number {
  let state = seed >>> 0;
  return () => {
    state = (state + 0x6d2b79f5) >>> 0;
    let t = state;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

/** How many pieces of confetti lie on a board of the given length. */
export function confettiCount(length: number): number {
  return Math.max(CONFETTI_LEAST, Math.round((CONFETTI_PER_360 * length) / 360));
}

/**
 * The confetti on a board of the given length. [seed] is the board's own, made of its shelf
 * and its row as its grain is (lib/wood.ts, grainOffset), as the app does: the same board
 * gets the same confetti on every drawing and every visit, and two boards side by side do
 * not look alike. Three pieces in five are paper strips, the others dots. Each lies on the
 * top face of the board, at most a pixel behind its back edge (where the books stand on it
 * and hide it) and at most CONFETTI_OVERHANG over its front edge.
 */
export function confettiFor(length: number, seed: number): Confetto[] {
  const random = seeded(0x51ed + seed * 7919);
  const count = confettiCount(length);
  return Array.from({ length: count }, (_, i) => {
    // Spread over the board, each piece somewhere in its own stretch, so that they never all gather at one end.
    const at = (i + 0.1 + random() * 0.8) / count;
    const kind = Math.floor((i + 1) * 0.6) > Math.floor(i * 0.6) ? "strip" : "dot";
    const angle = kind === "strip" ? -40 + random() * 80 : 0;
    const radians = (Math.abs(angle) * Math.PI) / 180;
    // Half of the height of the piece as it lies, turned.
    const half = kind === "strip" ? 2 * Math.sin(radians) + 1.25 * Math.cos(radians) : 1.5;
    const top = half - 1;
    const bottom = BOARD_TOP + CONFETTI_OVERHANG - half;
    return { kind, at, y: top + random() * (bottom - top), angle, colour: Math.min(4, Math.floor(random() * 5)) };
  });
}
