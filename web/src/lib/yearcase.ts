// The books of a year, lying in their months (tools/render/reference/PAGES.md, "Statistics"): which
// book lies on which board, how thick it is, how far it sticks out of its stack, and how its title is
// set. All sizes are pixels of a screen 360 wide; the piece of furniture is scaled as a whole. The app
// counts the same, and both are held against tools/render/reference/furniture-cases.json.

import { chance } from "./byhand.ts";
import { fromEpochDay } from "./dates.ts";
import type { Book } from "./model.ts";
import type { SpineLook, SpineMeasure } from "./shelf.ts";
import { shortened, spineLook, spineStyle } from "./shelf.ts";
import { finishedOnce } from "./stats.ts";

/** Where the next thicker book begins, in pages. */
const THICKER = [150, 250, 400, 550, 750];
/** How thick a book is whose pages nobody has counted. */
const UNKNOWN = 2;
/** A board has room for this much. Higher stacks are pressed together. */
export const STACK_HIGH = 92;
/** How many books of a month are drawn. The rest is a number on a paper tag. */
export const STACK_MOST = 14;
/** How far a book sticks out of its stack at most, to either side. */
export const STACK_SHIFT = 2.2;

/** How thick a book of [pageCount] pages is: 0 thin to 5 thick. */
export function thicknessOf(pageCount: number): number {
  if (pageCount <= 0) return UNKNOWN;
  const step = THICKER.findIndex((pages) => pageCount < pages);
  return step < 0 ? THICKER.length : step;
}

/** Which of the twelve lying books it is: 0 to 5 in cloth, 6 to 11 in leather, as its spine is on the shelf. A paperback and a jacket lie there in cloth. */
export function lyingPiece(book: { title: string; pageCount: number }): number {
  return thicknessOf(book.pageCount) + (spineStyle(book.title) === "leather" ? THICKER.length + 1 : 0);
}

/**
 * The books finished in [year], one list for every month: the ones the statistics count, in the order
 * they were finished. Two of the same day lie the same way round on every device, by their id.
 */
export function booksOfYear(books: Book[], year: number): Book[][] {
  const months: Book[][] = Array.from({ length: 12 }, () => []);
  for (const book of books) {
    if (book.finishedOn === null || !finishedOnce(book)) continue;
    const day = fromEpochDay(book.finishedOn);
    if (day.year === year) months[day.month - 1].push(book);
  }
  for (const month of months) month.sort((a, b) => (a.finishedOn ?? 0) - (b.finishedOn ?? 0) || a.id - b.id);
  return months;
}

/** A book in its stack. */
export interface LyingBook {
  book: Book;
  piece: number;
  /** How far it sticks out: to the right, below zero to the left. */
  shift: number;
  /** How far its lower edge is above the board. */
  up: number;
  /** How thick it is, pressed together with the others. */
  thick: number;
  look: SpineLook;
}

/** What lies in one month. */
export interface Stack {
  /** Every book of the month, the one finished first at the head. */
  books: Book[];
  /** The ones that are drawn, from the board up. */
  drawn: LyingBook[];
  /** How many more there are: the number on the paper tag, 0 for none. */
  more: number;
  /** How much of their thickness the books keep: 1 where there is room for them. */
  press: number;
  /** How high the stack is. */
  high: number;
}

/** How far a book sticks out of its stack. The first number of a short id is always close to 0, so it is the second one that counts: else every book of a small library would stick out to the left. */
function shiftOf(book: Book): number {
  const next = chance(String(book.id));
  next();
  return (next() * 2 - 1) * STACK_SHIFT;
}

/** Lays the [books] of a month one on the other. [thick] is how high the spine of each of the twelve pieces is (lib/parts.ts). */
export function stackOf(books: Book[], thick: readonly number[]): Stack {
  const lying = books.slice(0, STACK_MOST).map((book) => ({ book, piece: lyingPiece(book) }));
  const whole = lying.reduce((sum, { piece }) => sum + thick[piece], 0);
  const press = whole > STACK_HIGH ? STACK_HIGH / whole : 1;
  let up = 0;
  const drawn = lying.map(({ book, piece }): LyingBook => {
    const here = { book, piece, shift: shiftOf(book), up, thick: thick[piece] * press, look: spineLook(book.title) };
    up += here.thick;
    return here;
  });
  return { books, drawn, more: books.length - drawn.length, press, high: up };
}

/**
 * How the title of a lying book is set, bold Playfair in one line in the middle of its spine. It may
 * be [room] of the length of the spine and [high] of its thickness; the letters are never larger than
 * [most], and on a book thicker than that they are drawn taller instead, as on the backs of old
 * folios. One that is too long even at [least] ends in an ellipsis.
 */
export const LYING_TITLE = { room: 0.61, high: 0.554, most: 7.3, least: 3.4, tall: 0.497 };

/** The words of a lying book, their size, and how much taller than wide they are drawn. */
export interface LyingTitle {
  text: string;
  size: number;
  stretch: number;
}

/** The title of a book [thick] thick whose spine is [long] long. */
export function lyingTitle(title: string, thick: number, long: number, measure: SpineMeasure): LyingTitle {
  const room = long * LYING_TITLE.room;
  const wanted = Math.min(LYING_TITLE.most, thick * LYING_TITLE.high);
  const stretch = (thick * LYING_TITLE.tall) / wanted;
  const least = Math.min(wanted, LYING_TITLE.least);
  const size = Math.max(least, Math.min(wanted, room / measure(title, 1, "title")));
  const text = measure(title, size, "title") <= room + 0.01 ? title : shortened(title, room, size, measure);
  return { text, size, stretch };
}
