// The festive season, see "The festive season" in supabase/README.md: from the first
// Sunday of Advent until 6 January the shelf has fairy lights and a little snow, and a few
// days have a greeting of their own. It is decided from the reader's own calendar day
// each time a page is drawn and nothing about it is kept, so on 7 January it is gone by
// itself. The Android app decides it the same way, and both are tested against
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
