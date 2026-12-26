// The calendar as a printer's type case (tools/render/reference/PAGES.md, "Calendar"): which day lies
// in which compartment, how bright the light in it is, and the year as one hole for every day. The app
// counts the same, and both are held against tools/render/reference/furniture-cases.json.

import { daysInMonth, toEpochDay, weekdayOf } from "./dates.ts";
import type { DaySummary } from "./insights.ts";
import { dayAmount } from "./insights.ts";
import type { Book } from "./model.ts";
import { daysInYear } from "./stats.ts";

/** The weeks of a month, Monday first: the day in each of the seven compartments, or null for one that belongs to no day of this month. */
export function weeksOf(year: number, month: number): (number | null)[][] {
  const first = toEpochDay(year, month, 1);
  const lead = weekdayOf(first) - 1;
  const length = daysInMonth(year, month);
  return Array.from({ length: Math.ceil((lead + length) / 7) }, (_, week) =>
    Array.from({ length: 7 }, (_, weekday) => {
      const day = week * 7 + weekday - lead;
      return day >= 0 && day < length ? first + day : null;
    }),
  );
}

/** What a month came to: the words on the label below its days, and the most that was read on one of them. */
export interface MonthSum {
  pages: number;
  minutes: number;
  finished: number;
  most: number;
}

export function monthSum(days: Map<number, DaySummary>, year: number, month: number): MonthSum {
  const first = toEpochDay(year, month, 1);
  const inMonth = Array.from({ length: daysInMonth(year, month) }, (_, i) => days.get(first + i)).filter((day): day is DaySummary => day !== undefined);
  return {
    pages: inMonth.reduce((sum, day) => sum + day.pages, 0),
    minutes: inMonth.reduce((sum, day) => sum + day.minutes, 0),
    finished: new Set(inMonth.flatMap((day) => day.finishedIds)).size,
    most: Math.max(0, ...inMonth.map(dayAmount)),
  };
}

/** The light on a day with the least of reading, and how much more there is on the day with the most. */
const GLOW = { least: 0.45, more: 0.4 };

/**
 * How strong the light in a compartment is, 0 for a dark one. Even a day with a single page is lit well enough
 * to see its book, and so is one on which a book was only marked as finished.
 */
export function glowOf(summary: DaySummary | undefined, most: number): number {
  if (!summary) return 0;
  return GLOW.least + (most > 0 ? (GLOW.more * dayAmount(summary)) / most : 0);
}

/** The books of a day that are still in the library. The first one stands in front, a second one looks out behind it. */
export function booksOfDay(summary: DaySummary | undefined, books: Map<number, Book>): Book[] {
  return (summary?.bookIds ?? []).map((id) => books.get(id)).filter((book): book is Book => book !== undefined);
}

/** How bright a hole is: 0 dark, 1 to 4 lit from behind, one for every quarter of the most that was read on one day. */
export type Strength = 0 | 1 | 2 | 3 | 4;

export function strengthOf(amount: number, most: number): Strength {
  if (amount <= 0 || most <= 0) return 0;
  // Whole numbers on both sides, so that a day with exactly a quarter falls on the same side everywhere.
  if (amount * 4 <= most) return 1;
  if (amount * 4 <= most * 2) return 2;
  return amount * 4 <= most * 3 ? 3 : 4;
}

/** The hole of a day: the column of its week, and its row, 0 for Monday. */
export interface Hole {
  week: number;
  weekday: number;
  strength: Strength;
}

/** The furniture has holes for this many weeks. A leap year that begins on a Sunday has one day in a 54th. */
export const HOLE_WEEKS = 53;

/** One hole for every day of [year], from the first of January on, and on how many days something was read. */
export function yearHoles(year: number, days: Map<number, DaySummary>): { holes: Hole[]; reading: number } {
  const start = toEpochDay(year, 1, 1);
  const lead = weekdayOf(start) - 1;
  const amounts = Array.from({ length: daysInYear(year) }, (_, i) => {
    const summary = days.get(start + i);
    return summary ? dayAmount(summary) : 0;
  });
  const most = Math.max(0, ...amounts);
  return {
    holes: amounts.map((amount, i) => ({ week: Math.floor((lead + i) / 7), weekday: (lead + i) % 7, strength: strengthOf(amount, most) })),
    reading: amounts.filter((amount) => amount > 0).length,
  };
}
