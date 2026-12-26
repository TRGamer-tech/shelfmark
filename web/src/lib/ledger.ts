// The ledger of a reading year (tools/render/reference/PAGES.md, "Statistics"): this year and the one
// before in two columns, written by hand, and below them how far the goals are.

import type { GoalProgress, LibraryStats } from "./stats.ts";

export type LedgerKey = "books" | "pages" | "time" | "sessions" | "streak" | "record";

/** A line of the ledger. The year before stays blank where there is nothing to compare with. */
export interface LedgerRow {
  key: LedgerKey;
  now: number;
  before: number | null;
}

/**
 * The lines of the ledger. The streak is the one the reader is on, beside the longest one of the year
 * before; the record is the longest one there ever was and belongs to no year.
 */
export function ledgerRows({ thisYear, lastYear, currentStreak, bestStreak }: LibraryStats): LedgerRow[] {
  const line = (key: LedgerKey, now: number, before: number): LedgerRow => ({ key, now, before: before > 0 ? before : null });
  return [
    line("books", thisYear.booksFinished, lastYear.booksFinished),
    line("pages", thisYear.pagesRead, lastYear.pagesRead),
    line("time", thisYear.minutesRead, lastYear.minutesRead),
    line("sessions", thisYear.sessions, lastYear.sessions),
    line("streak", currentStreak, lastYear.bestStreak),
    line("record", bestStreak, 0),
  ];
}

/** A column of the ledger is narrow: from ten hours on nobody counts the minutes. */
const HOURS_ALONE = 10;

/** A time as the ledger writes it: whole hours, with the minutes only where they still matter (null for none). */
export function ledgerTime(minutes: number): { hours: number; minutes: number | null } {
  const hours = Math.floor(minutes / 60);
  return { hours, minutes: hours >= HOURS_ALONE ? null : minutes % 60 };
}

/** So many tally marks can still be counted. What is more is written as a number, and a goal beyond them is a bar of pages. */
export const TALLY_MOST = 30;

/** How a goal is drawn: a stroke for every one that is done, a bar that fills up, or, where a small goal was far exceeded, the number. */
export function goalMark({ goal, done }: GoalProgress): "tally" | "bar" | "number" {
  if (goal.target > TALLY_MOST) return "bar";
  return done <= TALLY_MOST ? "tally" : "number";
}

/** What is written below a goal: that it is reached, that only one, two or three books are left, or nothing. */
export function goalWord({ goal, reached, remaining, daysLeft }: GoalProgress): "reached" | "toGo" | null {
  if (reached) return "reached";
  return goal.kind === "BOOKS" && daysLeft > 0 && remaining >= 1 && remaining <= 3 ? "toGo" : null;
}
