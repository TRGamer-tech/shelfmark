// Which slice of the library is on screen, and in which order (ui/library/LibraryLogic.kt).

import * as Isbn from "./isbn.ts";
import type { Book, BookShelf, ReadingStatus, SortOrder, Vault } from "./model.ts";
import { folded } from "./text.ts";

export type LibraryFilter =
  | { kind: "all" }
  | { kind: "status"; status: ReadingStatus }
  | { kind: "shelf"; shelfId: number }
  /** My books that are currently with someone else. */
  | { kind: "lent" }
  /** Books I have on loan from someone. */
  | { kind: "borrowed" };

/** The order the built-in lists appear in, from what is on the nightstand to what was given up. */
export const STATUS_ORDER: ReadingStatus[] = ["READING", "NONE", "READ", "WISHLIST", "ABANDONED"];

export function matches(book: Book, filter: LibraryFilter, shelfMembers: Set<number>): boolean {
  switch (filter.kind) {
    case "all":
      return true;
    case "status":
      return book.status === filter.status;
    case "shelf":
      return shelfMembers.has(book.id);
    case "lent":
      return book.lentTo.trim() !== "";
    case "borrowed":
      return book.ownership === "BORROWED";
  }
}

// What a book can be found by is made once for each record. The library is searched anew for every letter that is typed.
const searchable = new WeakMap<Book, string>();

function searchableOf(book: Book): string {
  let text = searchable.get(book);
  if (text === undefined) {
    // One below the other: no word of a search holds the end of a line, so none is found across two of them.
    text = folded([book.title, book.subtitle, book.authors, book.isbn].join("\n"));
    searchable.set(book, text);
  }
  return text;
}

/**
 * Whether a book is meant by what was typed: every word of it is somewhere in its title, its authors or its
 * number. A letter with a mark is found with and without it. A whole ISBN finds the book as it is printed on
 * it, with its hyphens, and in the old form of ten digits.
 */
export function matchesQuery(book: Book, query: string): boolean {
  const q = query.trim();
  if (q === "") return true;
  const isbn = Isbn.to13(q);
  if (isbn !== null) {
    if (book.isbn === isbn) return true;
    if (/^[\dXx\s-]+$/.test(q)) return false;
  }
  const text = searchableOf(book);
  return folded(q)
    .split(/\s+/)
    .every((word) => text.includes(word));
}

/** Leading articles are ignored when sorting, in English and German. */
export function sortKey(title: string): string {
  const lower = title.trim().toLowerCase();
  const article = ["the ", "a ", "an ", "der ", "die ", "das ", "ein ", "eine "].find((a) => lower.startsWith(a));
  return article ? lower.slice(article.length) : lower;
}

/** Sorts by surname: "Frank Herbert" files under H. */
export function authorKey(authors: string): string {
  const first = authors.split(",")[0].trim();
  if (first === "") return "￿";
  const surname = first.slice(first.lastIndexOf(" ") + 1);
  return (surname + " " + first).toLowerCase();
}

const collators = new Map<string, Intl.Collator>();

/** The language the site is shown in, as the document says. */
const siteLanguage = () => (typeof document === "undefined" ? "" : document.documentElement.lang) || "en";

/**
 * Compares names as people do who look for one on a shelf: "Ähren" stands among the books with an A and not
 * behind "Zorn". By the plain numbers of the letters every one with a mark would come after all the others. The app compares the same way.
 */
function comparing(language: string): (a: string, b: string) => number {
  let collator = collators.get(language);
  if (!collator) {
    collator = new Intl.Collator(language);
    collators.set(language, collator);
  }
  return collator.compare;
}

/** Sorts by the first key, and where that is the same by the next. The keys are made once for each book, not for each comparison. */
function sortedBy<T>(books: readonly T[], keys: ((book: T) => string)[], compare: (a: string, b: string) => number): T[] {
  return books
    .map((book) => ({ book, keys: keys.map((key) => key(book)) }))
    .sort((a, b) => {
      for (let i = 0; i < a.keys.length; i++) {
        const order = compare(a.keys[i], b.keys[i]);
        if (order !== 0) return order;
      }
      return 0;
    })
    .map(({ book }) => book);
}

/** The books of a friend, in the order one's own stand in by their titles. */
export const inOrderOfTitles = <T extends { title: string }>(books: readonly T[], language: string = siteLanguage()): T[] => sortedBy(books, [(book) => sortKey(book.title)], comparing(language));

/** Names of lists or of people, in the order of the same catalogue. */
export const inOrder = (names: Iterable<string>, language: string = siteLanguage()): string[] => Array.from(names).sort(comparing(language));

export function sortBooks(books: Book[], order: SortOrder, language: string = siteLanguage()): Book[] {
  const byTitle = (book: Book) => sortKey(book.title);
  const compare = comparing(language);
  switch (order) {
    case "ADDED":
      return books.slice().sort((a, b) => b.addedAt - a.addedAt || b.id - a.id);
    case "TITLE":
      return sortedBy(books, [byTitle], compare);
    case "AUTHOR": {
      const nobody = (book: Book) => book.authors.split(",")[0].trim() === "";
      // Books without an author stand at the end, in the order of their titles.
      return [...sortedBy(books.filter((book) => !nobody(book)), [(book) => authorKey(book.authors), byTitle], compare), ...sortedBy(books.filter(nobody), [byTitle], compare)];
    }
    case "RATING":
      return sortedBy(books, [byTitle], compare).sort((a, b) => b.rating - a.rating);
    default:
      // An order a newer app knows and this website does not: leave the books as they are.
      return books.slice();
  }
}

export function applyFilter(books: Book[], links: BookShelf[], filter: LibraryFilter, query: string, order: SortOrder): Book[] {
  const members = filter.kind === "shelf" ? new Set(links.filter((l) => l.shelfId === filter.shelfId).map((l) => l.bookId)) : new Set<number>();
  return sortBooks(
    books.filter((book) => matches(book, filter, members) && matchesQuery(book, query)),
    order,
  );
}

/** What tapping star number [star] does to the current rating: whole, then half, then clear. */
export function nextRating(rating: number, star: number): number {
  if (rating === star) return star - 0.5;
  if (rating === star - 0.5) return 0;
  return star;
}

/** 4.5 is shown as "4.5", 4 as "4". */
export function formatRating(rating: number, locale = "en"): string {
  if (rating % 1 === 0) return String(rating);
  return new Intl.NumberFormat(locale, { minimumFractionDigits: 1, maximumFractionDigits: 1 }).format(rating);
}

/** "14.90 CHF", or just the number when no currency was entered. */
export function formatPrice(price: number, currency: string, locale = "en"): string {
  const number = new Intl.NumberFormat(locale, { minimumFractionDigits: 2, maximumFractionDigits: 2, useGrouping: false }).format(price);
  return (number + " " + currency.trim()).trim();
}

/** A shelf that can be decorated, as its ornaments know it, and how many books stand on it. */
export interface DecoratedShelf {
  key: string;
  name: string;
  books: number;
}

/** All shelves that can be decorated, from the top of the bookcase to its foot: the built-in ones with books on them, then the lists of one's own. */
export function shelvesToDecorate(vault: Vault, nameOf: (status: ReadingStatus) => string): DecoratedShelf[] {
  const here = new Set(vault.books.map((book) => book.id));
  return [
    ...STATUS_ORDER.map((status) => ({ key: status as string, name: nameOf(status), books: vault.books.filter((book) => book.status === status).length })).filter((shelf) => shelf.books > 0),
    ...vault.shelves.map((shelf) => ({ key: `list_${shelf.id}`, name: shelf.name, books: vault.links.filter((link) => link.shelfId === shelf.id && here.has(link.bookId)).length })),
  ];
}
