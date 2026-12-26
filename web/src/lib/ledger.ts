// The ledger of a reading year (tools/render/reference/PAGES.md, "Statistics"): this year and the one
// before in two columns, written by hand, and below them how far the goals are. The app counts the
// same, and both are held against tools/render/reference/furniture-cases.json.

import type { GoalProgress, LibraryStats } from "./stats.ts";

export type LedgerKey = "BOOKS" | "PAGES" | "TIME" | "STREAK" | "RECORD" | "SESSIONS";

/** A line of the ledger. The year before stays blank where there is nothing to compare with. */
export interface LedgerRow {
  key: LedgerKey;
  now: number;
  before: number | null;
}

/**
 * The lines of the ledger, the first four always. The streak is the one the reader is on, beside the longest
 * one of the year before. The longest there ever was has a line of its own while it is longer than the
 * one that is running, and so do the sessions of somebody who logs any.
 */
export function ledgerRows({ thisYear, lastYear, currentStreak, bestStreak }: LibraryStats): LedgerRow[] {
  const line = (key: LedgerKey, now: number, before = 0): LedgerRow => ({ key, now, before: before > 0 ? before : null });
  const rows = [
    line("BOOKS", thisYear.booksFinished, lastYear.booksFinished),
    line("PAGES", thisYear.pagesRead, lastYear.pagesRead),
    line("TIME", thisYear.minutesRead, lastYear.minutesRead),
    line("STREAK", currentStreak, lastYear.bestStreak),
  ];
  if (bestStreak > currentStreak) rows.push(line("RECORD", bestStreak));
  if (thisYear.sessions > 0 || lastYear.sessions > 0) rows.push(line("SESSIONS", thisYear.sessions, lastYear.sessions));
  return rows;
}

/** A column of the ledger is narrow: from so many hours on nobody counts the minutes. */
const WHOLE_HOURS_FROM = 10;

/** A time as the ledger writes it: hours, and the minutes left over while they still matter (else null). */
export function ledgerTime(minutes: number): { hours: number; minutes: number | null } {
  const hours = Math.floor(minutes / 60);
  return { hours, minutes: hours >= WHOLE_HOURS_FROM ? null : minutes % 60 };
}

/** A number as it stands in the ledger and on the seals: from five digits on with a gap between the thousands, "8730" and "10 000". */
export function spaced(number: number): string {
  const digits = String(number);
  return digits.length < 5 ? digits : digits.replace(/\B(?=(\d{3})+$)/g, "\u00a0");
}

/** So many tally marks can still be counted. What is more is a number, and a goal beyond them a bar of pages. */
export const TALLY_MOST = 30;

/** How far a goal is, as somebody would write it down: a stroke for each that is done, the number alone, or the pages of a book as a bar. */
export function goalMark({ goal, done }: GoalProgress): "STROKES" | "NUMBER" | "BAR" {
  if (goal.target > TALLY_MOST) return "BAR";
  // None yet, or far beyond the goal, is a number.
  return done >= 1 && done <= TALLY_MOST ? "STROKES" : "NUMBER";
}

/** So few books are left that the ledger says it ("One to go!"), or null. A goal whose time is over is not cheered on. */
export function toGo({ goal, remaining, daysLeft }: GoalProgress): number | null {
  return goal.kind === "BOOKS" && daysLeft > 0 && remaining >= 1 && remaining <= 3 ? remaining : null;
}
