// Whether two records mean the same book, and whether a library has a book already. The import of lists,
// the page to add books and the book cart all ask here, so that they never disagree about it.

import { normalise } from "./catalogue/remoteBook.ts";
import type { Book } from "./model.ts";

/** What a book is known by. A record from a catalogue knows nothing of a series. */
export type Named = Pick<Book, "title" | "authors" | "isbn"> & Partial<Pick<Book, "series" | "seriesPosition">>;

const blank = (text: string) => text.trim() === "";

// Counting out the name of a book is the slow part of it. A record of the library stays the same object until
// something about the book changes, so its name is counted out once.
const names = new WeakMap<object, string>();

/** The title and the first author, in small letters and without anything that is neither letter nor digit. */
function nameOf(book: Named): string {
  let name = names.get(book);
  if (name === undefined) {
    name = `${normalise(book.title)}|${normalise(book.authors.split(",", 1)[0] ?? "")}`;
    names.set(book, name);
  }
  return name;
}

/** Two volumes of a series that go by the same name: they stand at different places in it, or at least one place is not known and they have different numbers. */
function otherVolume(a: Named, b: Named): boolean {
  const [first, second] = [a.seriesPosition ?? 0, b.seriesPosition ?? 0];
  if (first > 0 && second > 0) return first !== second;
  const inSeries = !blank(a.series ?? "") && !blank(b.series ?? "");
  return inSeries && !blank(a.isbn) && !blank(b.isbn) && a.isbn !== b.isbn;
}

/** Two records describe the same book when the ISBN matches, or else when title and first author do and they are not two volumes of a series. */
export function sameBook(a: Named, b: Named): boolean {
  if (!blank(a.isbn) && a.isbn === b.isbn) return true;
  return nameOf(a) === nameOf(b) && !otherVolume(a, b);
}

/** How many different numbers the books of each name have. */
class Numbers {
  private byName = new Map<string, Set<string>>();

  add(book: Named): void {
    if (blank(book.isbn)) return;
    const name = nameOf(book);
    const known = this.byName.get(name);
    if (known) known.add(book.isbn);
    else this.byName.set(name, new Set([book.isbn]));
  }

  /** Several books with numbers of their own go by this name: it is that of a series. */
  series(name: string): boolean {
    return (this.byName.get(name)?.size ?? 0) > 1;
  }
}

/**
 * A list of books in which the one that is the same as a given book is found at once. Held against a library of
 * thousands book by book, thirty results of a search are a hundred thousand comparisons, for every letter that
 * is typed.
 *
 * An equal ISBN counts first, then the first book that is the same by its name. Where several books share a
 * name and have different numbers the name says nothing: a book with yet another number is a new one.
 */
export class BookIndex<T extends Named> {
  private readonly all: T[];
  private readonly byIsbn = new Map<string, number>();
  private readonly byName = new Map<string, number[]>();
  private readonly numbers = new Numbers();
  private readonly others = new Numbers();

  /** [alongside] are books that are about to come in: several of them can name a series as well. */
  constructor(books: readonly T[], alongside: readonly Named[] = []) {
    this.all = books.slice();
    this.all.forEach((book, at) => this.note(book, at));
    for (const book of alongside) this.others.add(book);
  }

  get(at: number): T {
    return this.all[at];
  }

  books(): T[] {
    return this.all;
  }

  /** Where the book stands that is the same as [book], or -1. */
  at(book: Named): number {
    const numbered = !blank(book.isbn);
    const isbnAt = numbered ? this.byIsbn.get(book.isbn) : undefined;
    if (isbnAt !== undefined) return isbnAt;
    const name = nameOf(book);
    if (numbered && (this.numbers.series(name) || this.others.series(name))) {
      // Unless it is the one book of that name nobody has given a number yet.
      return this.byName.get(name)?.find((at) => blank(this.all[at].isbn) && sameBook(this.all[at], book)) ?? -1;
    }
    return this.byName.get(name)?.find((at) => sameBook(this.all[at], book)) ?? -1;
  }

  find(book: Named): T | undefined {
    return this.all[this.at(book)];
  }

  add(book: T): number {
    const at = this.all.push(book) - 1;
    this.note(book, at);
    return at;
  }

  /** Puts [book] in the place of the one at [at]. It may have gained a number, by which a later one finds it. */
  replace(at: number, book: T): void {
    this.all[at] = book;
    this.note(book, at);
  }

  private note(book: T, at: number): void {
    // Each number keeps the first book it was given.
    if (!blank(book.isbn) && !(this.byIsbn.get(book.isbn)! <= at)) this.byIsbn.set(book.isbn, at);
    const name = nameOf(book);
    const places = this.byName.get(name);
    if (!places) this.byName.set(name, [at]);
    else if (!places.includes(at)) places.push(at);
    this.numbers.add(book);
  }
}

const indexes = new WeakMap<object, BookIndex<Named>>();

/** The index of a library. It is made once for each list of books, however many pages ask it. */
export function indexOf<T extends Named>(books: readonly T[]): BookIndex<T> {
  let index = indexes.get(books) as BookIndex<T> | undefined;
  if (!index) {
    index = new BookIndex(books);
    indexes.set(books, index as unknown as BookIndex<Named>);
  }
  return index;
}
