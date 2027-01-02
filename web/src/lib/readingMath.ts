// Pace and time estimates for a book, from its logged sessions (data/model/ReadingMath.kt).

import type { Book, ReadingSession } from "./model.ts";
import { isAudio } from "./rules.ts";

export function sessionPages(session: ReadingSession): number {
  return Math.max(0, session.endPage - session.startPage);
}

/**
 * How much of its [book] somebody read while this was logged, in the pages the book is counted in: of an audiobook those
 * are minutes, and where nobody noted a place in it the time will do.
 */
export function covers(session: ReadingSession, book: Book): number {
  const pages = sessionPages(session);
  return isAudio(book) && pages === 0 ? Math.round(session.minutes) : pages;
}

/**
 * How much [done] of [whole] is in percent, counted in whole numbers: 29 of 100 as a fraction, times 100, are a little less than 29.
 * It is never 0 once something is done, and never 100 before all of it is.
 */
export function percentOf(done: number, whole: number): number {
  if (done <= 0 || whole <= 0) return 0;
  return done >= whole ? 100 : Math.max(1, Math.floor((done * 100) / whole));
}

/** Minutes per page: measured from the timed sessions when there are any, else the reader's general speed. */
export function pace(sessions: ReadingSession[], fallback: number): number {
  const timed = sessions.filter((s) => s.minutes > 0 && sessionPages(s) > 0);
  const pages = timed.reduce((sum, s) => sum + sessionPages(s), 0);
  if (pages < 5) return fallback;
  const minutes = timed.reduce((sum, s) => sum + s.minutes, 0);
  return Math.min(15, Math.max(0.2, minutes / pages));
}

/** Estimated minutes left in the book, or null when the length is unknown or it is finished. */
export function minutesLeft(book: Book, sessions: ReadingSession[], fallbackPace: number): number | null {
  if (book.pageCount <= 0 || book.currentPage >= book.pageCount) return null;
  const left = book.pageCount - book.currentPage;
  // An audiobook's "pages" are minutes already.
  return isAudio(book) ? left : Math.round(left * pace(sessions, fallbackPace));
}

export function totalMinutes(sessions: ReadingSession[]): number {
  return Math.round(sessions.reduce((sum, s) => sum + s.minutes, 0));
}

export function totalPages(sessions: ReadingSession[]): number {
  return sessions.reduce((sum, s) => sum + sessionPages(s), 0);
}
