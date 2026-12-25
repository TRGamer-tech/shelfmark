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
 * The fairy lights of one shelf board, as in the app: where each bulb hangs (from 0 to 1 along
 * the board), its colour, and in which of the two groups it twinkles (lib/roomlights.ts). The same
 * board always gets the same lights.
 */
export interface Bulb {
  at: number;
  colour: number;
  group: number;
}

/** So many colours the bulbs come in, one after the other: warm white, a soft red, a soft green and amber. */
export const BULB_COLOURS = 4;
/** The first bulb hangs this far from the left end of the board, the others this far apart, in pixels. */
export const BULB_FIRST = 18;
export const BULB_STEP = 43;

/** The bulbs of the board [number] in its bookcase, [width] pixels long. The groups are mixed, and on every board another way, so that no pattern shows. */
export function bulbsFor(width: number, number = 0): Bulb[] {
  const bulbs: Bulb[] = [];
  for (let i = 0, x = BULB_FIRST; x < width - 4; i++, x += BULB_STEP) {
    bulbs.push({ at: x / width, colour: i % BULB_COLOURS, group: (0b10010110 >> (i + 3 * number) % 8) & 1 });
  }
  return bulbs;
}

/**
 * The colours of the confetti, in this order: gold, rose, teal, and silver on a dark wall or slate
 * on a light one, as the app has them. The pages take them from the theme (theme.ts,
 * --firework-gold and the others), which takes them from here. The fireworks themselves are real
 * shells with colours of their own (lib/fireworks.ts).
 */
export const FIREWORK_COLOURS = {
  dark: ["#F2C14E", "#F08AA0", "#6FD3C8", "#E6E8F2"],
  light: ["#C9962A", "#D0607A", "#2F9C93", "#7D86A0"],
} as const;
/** The names of the four colours, as the stylesheets have them (--firework-gold and so on). */
export const FIREWORK_NAMES = ["gold", "rose", "teal", "silver"] as const;

// ---- confetti on the boards (the newYear phase) ----

/** About so many pieces of confetti lie on every 360 pixels of a board, and never fewer than CONFETTI_LEAST. */
export const CONFETTI_PER_360 = 20;
export const CONFETTI_LEAST = 6;
/** How deep into the case confetti lies: most of it in front of the books, some between and behind them. */
export const CONFETTI_DEEP = 90;

/** A piece of confetti: a paper strip, turned by [angle] degrees, or a dot. */
export interface Confetto {
  kind: "strip" | "dot";
  /** Where along the board it lies, from 0 to 1. */
  at: number;
  /** How far behind the front edge of the board its middle lies, in pixels. */
  deep: number;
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
 * and its row (lib/wood.ts, boardSeed), as the app does: the same board gets the same confetti
 * on every drawing and every visit, and two boards side by side do not look alike. Three pieces
 * in five are paper strips, the others dots. Each lies flat on the board, up to CONFETTI_DEEP
 * behind its front edge, more of them in front than at the back.
 */
export function confettiFor(length: number, seed: number): Confetto[] {
  const random = seeded(0x51ed + seed * 7919);
  const count = confettiCount(length);
  return Array.from({ length: count }, (_, i) => {
    // Spread over the board, each piece somewhere in its own stretch, so that they never all gather at one end.
    const at = (i + 0.1 + random() * 0.8) / count;
    const kind = Math.floor((i + 1) * 0.6) > Math.floor(i * 0.6) ? "strip" : "dot";
    const angle = kind === "strip" ? -40 + random() * 80 : 0;
    // A little way in, so that no piece hangs over the front edge.
    return { kind, at, deep: 5 + random() ** 2 * (CONFETTI_DEEP - 10), angle, colour: Math.min(4, Math.floor(random() * 5)) };
  });
}
