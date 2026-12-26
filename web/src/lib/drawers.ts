// The card catalogue of the lists (tools/render/reference/PAGES.md, "Lists"): which drawers there
// are, how they fill the rows of the cabinet, and which picture a row is made of. The app counts the
// same, and both are held against tools/render/reference/furniture-cases.json.

import type { Book } from "./model.ts";

/**
 * The rows of drawers are six pictures. 0 and 2 are for the first row of a block, below the crown and
 * below the strip: nothing hangs over them. On the others the cups of the row above throw their
 * shadow, and they take turns so that nobody sees the same wood twice in a row.
 */
export const ROW_UNDER_CROWN = 0;
export const ROW_UNDER_STRIP = 2;
const ROWS_IN_TURN = [1, 3, 4, 5];

/** A row of the cabinet: the pictures it is made of from left to right, two drawers each, and which drawer goes where. Null is a blank one. */
export interface DrawerRow<T> {
  pieces: number[];
  drawers: (T | null)[];
}

/**
 * The rows of the cabinet, [units] pictures wide (1 on a phone, 2 in a wide window): those of the
 * library's own lists above the strip, those of the reader's lists below it. Blank drawers fill the
 * rows, and more of them follow until there are [least] rows below the strip.
 */
export function drawerRows<T>(library: T[], own: T[], units: number, least: number): { above: DrawerRow<T>[]; below: DrawerRow<T>[] } {
  let turn = 0;
  const inTurn = () => ROWS_IN_TURN[turn++ % ROWS_IN_TURN.length];
  const block = (items: T[], first: number, rows: number): DrawerRow<T>[] => {
    const wide = units * 2;
    return Array.from({ length: Math.max(rows, Math.ceil(items.length / wide)) }, (_, row) => ({
      // Side by side, too, two pieces of the first row are not the same one.
      pieces: Array.from({ length: units }, (_, unit) => (row > 0 ? inTurn() : unit % 2 === 0 ? first : ROW_UNDER_CROWN + ROW_UNDER_STRIP - first)),
      drawers: Array.from({ length: wide }, (_, i) => items[row * wide + i] ?? null),
    }));
  };
  const above = block(library, ROW_UNDER_CROWN, 1);
  return { above, below: block(own, ROW_UNDER_STRIP, Math.max(1, least)) };
}

/** So many cards with a tab stand in the box of the books being read. */
export const CARDS = 3;

/**
 * The books in the box on top of the cabinet: the one last read in is at the front, as on the shelf,
 * where it is the one to go on with. The box shows three, however many there are.
 */
export function cardsOf(books: Book[]): Book[] {
  return books
    .filter((book) => book.status === "READING")
    .sort((a, b) => b.updatedAt - a.updatedAt || a.id - b.id)
    .slice(0, CARDS);
}
