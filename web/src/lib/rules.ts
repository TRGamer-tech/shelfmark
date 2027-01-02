// What changing the reading status does to a book, as data/model/BookRules.kt.

import type { Book, ReadingStatus } from "./model.ts";

/**
 * Moves a book to another built-in list and keeps the reading dates in step: starting
 * a book stamps the start date, finishing it stamps the end date. Dates the reader
 * already entered are never overwritten. A book that is read again keeps the day it was
 * finished on until it is finished again: what was read in a year was read in it, whatever
 * one does with the book afterwards.
 */
export function withStatus(book: Book, newStatus: ReadingStatus, today: number): Book {
  if (newStatus === book.status) return book;
  const moved: Book = { ...book, status: newStatus };
  switch (newStatus) {
    case "READING":
      // Picking up a finished book again is a re-read: it starts from the first page.
      return book.status === "READ"
        ? { ...moved, startedOn: today, currentPage: 0 }
        : { ...moved, startedOn: book.startedOn ?? today, finishedOn: null };
    case "READ": {
      // An end that does not lie after the beginning is that of the reading before.
      const before = book.status === "READING" && book.readCount > 0 && book.finishedOn !== null && book.startedOn !== null && book.finishedOn <= book.startedOn;
      return {
        ...moved,
        finishedOn: before ? today : (book.finishedOn ?? today),
        currentPage: book.pageCount > 0 ? book.pageCount : book.currentPage,
        readCount: book.readCount + 1,
      };
    }
    case "NONE":
    case "WISHLIST":
      // "Read" that is taken back on the same day was a slip of the finger: the book was never
      // finished. What was finished on another day stays in the year it was finished in.
      return book.status === "READ" && book.finishedOn === today && book.readCount === 1 ? { ...moved, finishedOn: null, readCount: 0 } : moved;
    default:
      return moved;
  }
}

/**
 * Takes back a move to another list. [before] is the book as it was when it was moved: the
 * list, the reading dates, the bookmark and the number of reads are what a move changes, and
 * they are put back. Whatever else happened to the book since stays.
 */
export function withStatusOf(book: Book, before: Pick<Book, "status" | "startedOn" | "finishedOn" | "currentPage" | "readCount">): Book {
  const { status, startedOn, finishedOn, currentPage, readCount } = before;
  return { ...book, status, startedOn, finishedOn, currentPage, readCount };
}

/** Sensible defaults for a book that is being added to the given list. */
export function withDefaultsFor(book: Book, newStatus: ReadingStatus, today: number): Book {
  const ownership = newStatus === "WISHLIST" ? "NOT_OWNED" : book.ownership;
  const physical = book.format !== "EBOOK" && book.format !== "AUDIOBOOK";
  return withStatus({ ...book, ownership, lendable: physical }, newStatus, today);
}

/** A friend can ask for this book right now. A wish that says it is owned is not on the shelf, so nobody can borrow it. */
export function availableToLend(book: Book): boolean {
  return book.ownership === "OWNED" && book.lendable && book.lentTo.trim() === "" && book.status !== "WISHLIST";
}

export function isAudio(book: { format: string }): boolean {
  return book.format === "AUDIOBOOK";
}

function commaList(text: string): string[] {
  return text
    .split(",")
    .map((part) => part.trim())
    .filter((part) => part.length > 0);
}

export function genreList(book: Book): string[] {
  return commaList(book.genres);
}

export function tagList(book: Book): string[] {
  return commaList(book.tags);
}

export function authorList(authors: string): string[] {
  return commaList(authors);
}

/** Reading progress from 0 to 1, or null when it cannot be computed. */
export function progressOf(book: Book): number | null {
  if (book.pageCount > 0 && book.currentPage > 0) return Math.min(1, Math.max(0, book.currentPage / book.pageCount));
  return null;
}
