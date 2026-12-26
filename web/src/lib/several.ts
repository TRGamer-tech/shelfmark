// Several books at once: which are chosen, what is done to all of them, and the way back.
//
// Whatever is done to the books is ONE change to the library (lib/mutations.ts), whatever their
// number, and so one save. Like every change it can be made again on a fresh document: it says
// what is done to which books, never how the books look afterwards. A book that is gone by then is
// left out, and one that stands as wanted already is not touched.
//
// What is done can be taken back, all but deleting. The way back is a change of its own. It puts
// back what was changed and nothing else, and only where that still stands: what the reader or
// another device did to a book in the meantime stays.

import type { Loan } from "./loans.ts";
import { isOut, loanOf, ownedByHand, tyingLoan } from "./loans.ts";
import type { Book, BookShelf, Ownership, ReadingStatus, Vault } from "./model.ts";
import { newLink } from "./model.ts";
import type { Change } from "./mutations.ts";
import { createShelf, deleteBooks, deleteShelf } from "./mutations.ts";
import { withStatus, withStatusOf } from "./rules.ts";

// ---- choosing ----

/** The books that are chosen, by their ids. A book that stands on several shelves is one book. */
export type Chosen = ReadonlySet<number>;

/** Chooses a book, or lets it go. */
export function toggled(chosen: Chosen, bookId: number): Chosen {
  const next = new Set(chosen);
  if (!next.delete(bookId)) next.add(bookId);
  return next;
}

/** Whether everything that can be seen is chosen. Where nothing can be seen there is nothing chosen either. */
export function allChosen(chosen: Chosen, visible: readonly number[]): boolean {
  return visible.length > 0 && visible.every((id) => chosen.has(id));
}

/** "All" chooses everything that can be seen, and once that is chosen "None" lets it go. What is out of sight stays as it is. */
export function toggledAll(chosen: Chosen, visible: readonly number[]): Chosen {
  const next = new Set(chosen);
  if (allChosen(chosen, visible)) for (const id of visible) next.delete(id);
  else for (const id of visible) next.add(id);
  return next;
}

/** The chosen books that are still in the library, in its order. */
export function chosenBooks(vault: Pick<Vault, "books">, chosen: Chosen): Book[] {
  return vault.books.filter((book) => chosen.has(book.id));
}

/** What all of the books have in common, or null where they differ. */
export function shared<T>(books: readonly Book[], of: (book: Book) => T): T | null {
  return books.length > 0 && books.every((book) => of(book) === of(books[0])) ? of(books[0]) : null;
}

/** Whether all of the books are on a list, some of them, or none. */
export type OnList = "all" | "some" | "none";

export function onList(links: readonly BookShelf[], shelfId: number, books: readonly Book[]): OnList {
  const members = new Set(links.filter((link) => link.shelfId === shelfId).map((link) => link.bookId));
  const on = books.filter((book) => members.has(book.id)).length;
  return on === 0 ? "none" : on === books.length ? "all" : "some";
}

// ---- what is done to them ----

/** Something done to several books. */
export interface Deed {
  change: Change;
  /** The way back. */
  undo: Change;
  /** How many books it is about. Those it leaves alone are not among them. */
  count: number;
}

/** Changes every one of the books by itself. One that [edit] gives back as it came keeps the moment it was last changed. */
function changeEach(bookIds: ReadonlySet<number>, edit: (book: Book) => Book, now: number): Change {
  return (vault) => {
    let changed = false;
    const books = vault.books.map((book) => {
      const next = bookIds.has(book.id) ? edit(book) : book;
      if (next === book) return book;
      changed = true;
      return { ...next, updatedAt: now };
    });
    return changed ? { ...vault, books } : vault;
  };
}

const idsOf = (books: readonly Book[]): Set<number> => new Set(books.map((book) => book.id));

/** Puts back what [edit] did to the books as they were [before]. [stands] says whether a book is still as it was left. */
function putBack(before: readonly Book[], edit: (book: Book) => Book, stands: (book: Book) => boolean, back: (book: Book, before: Book) => Book, now: number): Change {
  const touched = new Map(before.filter((book) => edit(book) !== book).map((book) => [book.id, book]));
  return changeEach(new Set(touched.keys()), (book) => (stands(book) ? back(book, touched.get(book.id)!) : book), now);
}

/** Moves the books to another list. Each is moved as its own page would move it: with its dates, its page and the number of times it was read. */
export function moveBooks(books: readonly Book[], status: ReadingStatus, today: number, now: number): Deed {
  const edit = (book: Book) => withStatus(book, status, today);
  return { change: changeEach(idsOf(books), edit, now), undo: putBack(books, edit, (book) => book.status === status, withStatusOf, now), count: books.length };
}

/** The book is out on a loan between friends that is still running. Then the loan says whose it is: whatever is chosen here, the next look at the server would put it back. */
export function outOnLoan(book: Book, loans: readonly Loan[]): boolean {
  return loans.some((loan) => isOut(loan) && (loan.id === book.loanId || (loan.role === "lender" && loan.bookId === book.id)));
}

/** Says whose the books are, as each of their pages would. Those that are out on a loan are left alone. */
export function ownBooks(books: readonly Book[], ownership: Ownership, loans: Loan[], now: number): Deed & { leftAlone: number } {
  const free = books.filter((book) => !outOnLoan(book, loans));
  const edit = (book: Book) => ownedByHand(book, ownership, loanOf(book, loans) !== undefined);
  // Another ownership can end a loan nobody knows any more, and the book forgets it (ownedByHand). It remembers it again, unless it has another one by now.
  const back = (book: Book, before: Book) => ({ ...book, ownership: before.ownership, loanId: book.loanId === "" ? before.loanId : book.loanId });
  return { change: changeEach(idsOf(free), edit, now), undo: putBack(free, edit, (book) => book.ownership === ownership, back, now), count: free.length, leftAlone: books.length - free.length };
}

/** Whether a tap on the heart makes the books favourites: unless all of them are already, then none of them is any more. */
export function becomeFavourites(books: readonly Book[]): boolean {
  return !books.every((book) => book.favorite);
}

export function favourBooks(books: readonly Book[], now: number): Deed {
  const favorite = becomeFavourites(books);
  const edit = (book: Book) => (book.favorite === favorite ? book : { ...book, favorite });
  return { change: changeEach(idsOf(books), edit, now), undo: putBack(books, edit, (book) => book.favorite === favorite, (book) => ({ ...book, favorite: !favorite }), now), count: books.length };
}

/** What is to become of the lists of the reader's own: those named get all of the books or none of them. A list that is not named stays as it is, also one that some of the books are on. */
export interface ListWishes {
  on: number[];
  off: number[];
  /** Lists that are made for it. */
  made: { id: number; name: string }[];
}

/** Puts the books on lists and takes them off. A book that is put on one starts there with its spine, one that is on it already stays as it stands. */
export function listBooks(vault: Pick<Vault, "links">, books: readonly Book[], { on, off, made }: ListWishes, now: number): Deed {
  const ids = idsOf(books);
  const [wanted, unwanted] = [new Set(on), new Set(off)];
  const pair = (link: BookShelf) => `${link.bookId}|${link.shelfId}`;
  const change: Change = (current) => {
    const next = made.reduce((document, { id, name }) => createShelf(id, name, now)(document), current);
    const kept = next.links.filter((link) => !(ids.has(link.bookId) && unwanted.has(link.shelfId)));
    const there = new Set(kept.map(pair));
    const added = next.shelves
      .filter((shelf) => wanted.has(shelf.id))
      .flatMap((shelf) => next.books.filter((book) => ids.has(book.id)).map((book) => newLink(book.id, shelf.id)))
      .filter((link) => !there.has(pair(link)));
    return added.length === 0 && kept.length === next.links.length ? next : { ...next, links: [...kept, ...added] };
  };
  const before = new Set(vault.links.map(pair));
  const taken = vault.links.filter((link) => ids.has(link.bookId) && unwanted.has(link.shelfId));
  const undo: Change = (current) => {
    const kept = current.links.filter((link) => !(ids.has(link.bookId) && wanted.has(link.shelfId) && !before.has(pair(link))));
    const there = new Set(kept.map(pair));
    // A link comes back as it was, so that the book stands on the list as it stood there.
    const returned = taken.filter((link) => !there.has(pair(link)) && current.books.some((book) => book.id === link.bookId) && current.shelves.some((shelf) => shelf.id === link.shelfId));
    const next = kept.length === current.links.length && returned.length === 0 ? current : { ...current, links: [...kept, ...returned] };
    // A list that was made for it goes again, unless something stands on it by now.
    const empty = (id: number) => !next.links.some((link) => link.shelfId === id) && !next.ornaments.some((ornament) => ornament.shelfKey === `list_${id}`);
    return made.filter(({ id }) => next.shelves.some((shelf) => shelf.id === id) && empty(id)).reduce((document, { id }) => deleteShelf(id)(document), next);
  };
  return { change, undo, count: books.length };
}

/** Deletes the books, as each of their pages would. A book that is part of a loan which is not over stays there, and so it does here (lib/loans.ts, tyingLoan). There is no way back. */
export function removeBooks(books: readonly Book[], loans: Loan[]): Omit<Deed, "undo"> & { leftAlone: number } {
  const free = books.filter((book) => !tyingLoan(book, loans));
  return { change: deleteBooks(idsOf(free)), count: free.length, leftAlone: books.length - free.length };
}
