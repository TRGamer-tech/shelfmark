// Several books at once (src/lib/several.ts): which are chosen, what the four buttons do to them,
// each as one change that can be made again, and what taking it back puts back and leaves alone.

import assert from "node:assert/strict";
import { test } from "node:test";
import type { Loan } from "../src/lib/loans.ts";
import { ownedByHand, readLoan } from "../src/lib/loans.ts";
import type { Book, ReadingStatus, Vault } from "../src/lib/model.ts";
import { READING_STATUSES, readVault, writeVault } from "../src/lib/model.ts";
import type { Change } from "../src/lib/mutations.ts";
import { addOrnament, deleteBook, modifyBook, setFaceOut, setFaceOutOnList, setOnShelf, setStatus } from "../src/lib/mutations.ts";
import { withStatus, withStatusOf } from "../src/lib/rules.ts";
import type { Deed } from "../src/lib/several.ts";
import { allChosen, becomeFavourites, chosenBooks, favourBooks, listBooks, moveBooks, onList, outOnLoan, ownBooks, removeBooks, shared, toggled, toggledAll } from "../src/lib/several.ts";

const [FANTASY, HOLIDAY, NEW] = [21, 22, 23];
const TODAY = 20800;
const LOAN = "3f2a9c1e-7b4d-4e8a-9c0d-112233445566";

/** Five books: one unread, one being read, one read twice, a wish, and one that is out on a loan. */
function library(): Vault {
  return readVault({
    exportedAt: 1,
    books: [
      { id: 1, title: "Momo", pageCount: 300, updatedAt: 5 },
      { id: 2, title: "Dune", pageCount: 900, status: "READING", currentPage: 120, startedOn: 20700, updatedAt: 5, favorite: true },
      { id: 3, title: "Emma", pageCount: 474, status: "READ", currentPage: 474, startedOn: 20000, finishedOn: 20100, readCount: 2, updatedAt: 5 },
      { id: 4, title: "Krabat", status: "WISHLIST", ownership: "NOT_OWNED", updatedAt: 5 },
      { id: 5, title: "Heidi", lentTo: "Ben", lentSince: 20790, loanId: LOAN, updatedAt: 5 },
    ],
    shelves: [
      { id: FANTASY, name: "Fantasy", position: 0 },
      { id: HOLIDAY, name: "Holiday", position: 1 },
    ],
    links: [
      { bookId: 1, shelfId: FANTASY, faceOut: true },
      { bookId: 2, shelfId: FANTASY },
      { bookId: 3, shelfId: HOLIDAY, faceOut: false, addedBy: "phone" },
    ],
    quotes: [{ id: 91, bookId: 3, text: "Badly done." }],
    sessions: [{ id: 92, bookId: 2 }],
    notes: [{ id: 93, bookId: 3, text: "N" }],
    purchases: [{ id: 94, bookId: 1, day: 100 }],
  });
}
const loan = (fields: Record<string, unknown> = {}): Loan => readLoan({ id: LOAN, role: "lender", peer: "b", peerName: "Ben", bookId: 5, book: { title: "Heidi" }, state: "on_loan", askedAt: 1, updatedAt: 2, byMe: false, ...fields })!;

const books = (vault: Vault, ...ids: number[]): Book[] => chosenBooks(vault, new Set(ids));
const bookOf = (vault: Vault, id: number): Book => vault.books.find((book) => book.id === id)!;
/** Which books are on which lists: "1:21 2:21". */
const listed = (vault: Vault) => vault.links.map((link) => `${link.bookId}:${link.shelfId}`).sort().join(" ");

/** Makes a change, and checks that made twice it comes out the same: after a conflict it is made again. */
function done(vault: Vault, change: Change): Vault {
  const once = change(vault);
  assert.deepEqual(writeVault(change(once)), writeVault(once), "made twice");
  return once;
}
/** Does something and takes it back, and says that nothing is left of it but the moment the books were touched. */
function undone(vault: Vault, deed: Pick<Deed, "change" | "undo">): void {
  const still = (document: Vault) => writeVault({ ...document, books: document.books.map((book) => ({ ...book, updatedAt: 0 })), links: [...document.links].sort((a, b) => a.shelfId - b.shelfId || a.bookId - b.bookId) });
  assert.deepEqual(still(done(done(vault, deed.change), deed.undo)), still(vault));
}

test("a tap chooses a book or lets it go, and a book on two shelves is one book", () => {
  let chosen = toggled(new Set(), 1);
  assert.deepEqual([...chosen], [1]);
  chosen = toggled(chosen, 3);
  chosen = toggled(chosen, 1);
  assert.deepEqual([...chosen], [3]);
  // What is chosen is looked up in the library as it is: a book that is gone is not chosen any more.
  assert.deepEqual(chosenBooks(library(), new Set([5, 3, 99])).map((book) => book.id), [3, 5]);
});

test("\"All\" takes what can be seen, \"None\" lets it go, and what is out of sight stays as it is", () => {
  const some = new Set([1, 9]);
  assert.equal(allChosen(some, [1, 2]), false);
  const all = toggledAll(some, [1, 2, 3]);
  assert.deepEqual([...all].sort(), [1, 2, 3, 9]);
  assert.equal(allChosen(all, [1, 2, 3]), true);
  assert.equal(allChosen(all, [9]), true, "another shelf in sight");
  assert.deepEqual([...toggledAll(all, [1, 2])].sort(), [3, 9]);
  // A search that finds nothing: there is nothing to be all of.
  assert.equal(allChosen(all, []), false);
  assert.deepEqual([...toggledAll(all, [])].sort(), [1, 2, 3, 9]);
});

test("a chip is lit when all books share it, and a box is half when only some are on the list", () => {
  const vault = library();
  assert.equal(shared(books(vault, 1, 5), (book) => book.status), "NONE");
  assert.equal(shared(books(vault, 1, 2), (book) => book.status), null);
  assert.equal(shared([], (book: Book) => book.status), null);
  assert.equal(onList(vault.links, FANTASY, books(vault, 1, 2)), "all");
  assert.equal(onList(vault.links, FANTASY, books(vault, 1, 2, 3)), "some");
  assert.equal(onList(vault.links, FANTASY, books(vault, 3, 4)), "none");
});

test("a move does to each book what its own page does to it", () => {
  const vault = library();
  for (const status of READING_STATUSES) {
    const deed = moveBooks(vault.books, status, TODAY, 9);
    const moved = done(vault, deed.change);
    assert.equal(deed.count, 5);
    for (const book of vault.books) {
      const alone = bookOf(setStatus(book.id, status, TODAY, 9)(vault), book.id);
      // A book that stands there already is not touched, so it keeps the moment it was last changed.
      assert.deepEqual(bookOf(moved, book.id), book.status === status ? book : alone, `${book.title} to ${status}`);
    }
    undone(vault, deed);
  }
  // Read: finished today, to the last page, once more.
  const read = done(vault, moveBooks(books(vault, 1, 2, 3), "READ", TODAY, 9).change);
  assert.deepEqual([bookOf(read, 1), bookOf(read, 2), bookOf(read, 3)].map((book) => [book.finishedOn, book.currentPage, book.readCount]), [[TODAY, 300, 1], [TODAY, 900, 1], [20100, 474, 2]]);
  // A book that shows its cover goes on showing it, on the shelf it is moved to and on its lists.
  const out = setFaceOut(1, true, 6)(vault);
  assert.equal(bookOf(done(out, moveBooks(books(out, 1), "READ", TODAY, 9).change), 1).faceOut, true);
  // Nothing to do is nothing done.
  assert.equal(moveBooks(books(vault, 3), "READ", TODAY, 9).change(vault), vault);
});

test("a move is taken back like the move of one book: what happened to a book meanwhile stays", () => {
  const read = { ...library().books[2] };
  for (const status of READING_STATUSES) assert.deepEqual(withStatusOf(withStatus(read, status as ReadingStatus, TODAY), read), read);

  const vault = library();
  const deed = moveBooks(books(vault, 1, 2, 3), "READ", TODAY, 9);
  let later = done(vault, deed.change);
  // Stars for Momo, and Dune is picked up again before the reader takes the move back.
  later = modifyBook(1, (book) => ({ ...book, rating: 4 }), 10)(later);
  later = setStatus(2, "READING", TODAY + 1, 11)(later);
  const back = done(later, deed.undo);
  assert.deepEqual([bookOf(back, 1).status, bookOf(back, 1).finishedOn, bookOf(back, 1).currentPage, bookOf(back, 1).readCount, bookOf(back, 1).rating], ["NONE", null, 0, 0, 4]);
  assert.deepEqual(bookOf(back, 2), bookOf(later, 2), "a book that has moved on is left where it is");
  assert.deepEqual(bookOf(back, 3), bookOf(vault, 3), "one that was read before is what it was");
  // A book deleted meanwhile does not come back.
  assert.equal(done(deleteBook(1)(later), deed.undo).books.length, 4);
});

test("whose the books are is said as on their pages, and a book that is out on a loan is left alone", () => {
  const vault = library();
  const loans = [loan()];
  assert.deepEqual(vault.books.map((book) => outOnLoan(book, loans)), [false, false, false, false, true]);
  const deed = ownBooks(vault.books, "BORROWED", loans, 9);
  assert.deepEqual([deed.count, deed.leftAlone], [4, 1]);
  const owned = done(vault, deed.change);
  assert.deepEqual(owned.books.map((book) => book.ownership), ["BORROWED", "BORROWED", "BORROWED", "BORROWED", "OWNED"]);
  assert.deepEqual(bookOf(owned, 5), bookOf(vault, 5));
  undone(vault, deed);

  // Reserved, asked for or over: then nothing is in anybody's hands, and the book is mine to say.
  for (const state of ["asked", "agreed", "handed", "returned", "declined"]) assert.equal(outOnLoan(bookOf(vault, 5), [loan({ state })]), false, state);
  assert.equal(outOnLoan(bookOf(vault, 5), [loan({ state: "given_back" })]), true);
  // The borrower's copy carries the loan. The number of the book in the lender's library means nothing here.
  const borrowed = [loan({ role: "borrower", bookId: 1 })];
  assert.deepEqual(vault.books.map((book) => outOnLoan(book, borrowed)), [false, false, false, false, true]);

  // A loan the server no longer tells of ends by hand, and the book forgets it: exactly as on its page.
  const forgotten = ownBooks(books(vault, 5), "NOT_OWNED", [], 9);
  assert.deepEqual([forgotten.count, forgotten.leftAlone], [1, 0]);
  assert.deepEqual(bookOf(done(vault, forgotten.change), 5), { ...ownedByHand(bookOf(vault, 5), "NOT_OWNED", false), updatedAt: 9 });
  assert.equal(bookOf(done(vault, forgotten.change), 5).loanId, "");
  undone(vault, forgotten);
  // Meanwhile it went out on another loan, or its page said something else: that stays.
  const lent = modifyBook(5, (book) => ({ ...book, loanId: "another" }), 10)(forgotten.change(vault));
  assert.deepEqual([bookOf(done(lent, forgotten.undo), 5).ownership, bookOf(done(lent, forgotten.undo), 5).loanId], ["OWNED", "another"]);
  const said = modifyBook(5, (book) => ({ ...book, ownership: "BORROWED" as const }), 10)(forgotten.change(vault));
  assert.equal(done(said, forgotten.undo), said);
});

test("the heart makes all of them favourites, or none when all of them are already", () => {
  const vault = library();
  assert.equal(becomeFavourites(books(vault, 1, 2)), true);
  const on = favourBooks(books(vault, 1, 2), 9);
  const liked = done(vault, on.change);
  assert.deepEqual(liked.books.map((book) => book.favorite), [true, true, false, false, false]);
  assert.equal(bookOf(liked, 2).updatedAt, 5, "one that was a favourite is not touched");
  undone(vault, on);
  assert.equal(becomeFavourites(books(liked, 1, 2)), false);
  const off = favourBooks(books(liked, 1, 2), 10);
  assert.deepEqual(done(liked, off.change).books.map((book) => book.favorite), [false, false, false, false, false]);
  undone(liked, off);
});

test("lists: a box that is on gets all of the books, one that is off none, and one that was not touched stays half", () => {
  const vault = library();
  assert.equal(listed(vault), "1:21 2:21 3:22");
  const chosen = books(vault, 1, 2, 3);
  // Onto the holiday list, and nothing said about "Fantasy", which only two of them are on.
  const deed = listBooks(vault, chosen, { on: [HOLIDAY], off: [], made: [] }, 9);
  const next = done(vault, deed.change);
  assert.equal(listed(next), "1:21 1:22 2:21 2:22 3:22");
  // A book that is put on a list starts there with its spine, one that is on it stays as it stands, with whatever a newer version noted.
  assert.deepEqual(next.links.filter((link) => link.shelfId === HOLIDAY), [
    { bookId: 3, shelfId: HOLIDAY, faceOut: false, _extra: { addedBy: "phone" } },
    { bookId: 1, shelfId: HOLIDAY, faceOut: false },
    { bookId: 2, shelfId: HOLIDAY, faceOut: false },
  ]);
  assert.deepEqual(next.books, vault.books);
  undone(vault, deed);

  // Off one, onto a new one, in the same go.
  const moved = listBooks(vault, chosen, { on: [NEW], off: [FANTASY], made: [{ id: NEW, name: " Winter " }] }, 9);
  const made = done(vault, moved.change);
  assert.equal(listed(made), "1:23 2:23 3:22 3:23");
  assert.deepEqual(made.shelves.map((shelf) => [shelf.name, shelf.position]), [["Fantasy", 0], ["Holiday", 1], ["Winter", 2]]);
  undone(vault, moved);
  // A link that is taken back stands as it stood: Momo with its cover, Dune without a say.
  assert.deepEqual(moved.undo(made).links.filter((link) => link.shelfId === FANTASY).map((link) => link.faceOut), [true, null]);

  // Nothing touched is nothing done.
  assert.equal(listBooks(vault, chosen, { on: [], off: [], made: [] }, 9).change(vault), vault);
  // A list that another device deleted in the meantime is not there to be put on.
  const gone = { ...vault, shelves: vault.shelves.slice(0, 1), links: vault.links.slice(0, 2) };
  assert.equal(done(gone, deed.change), gone);
});

test("lists are taken back as far as they were changed: what was put there meanwhile stays", () => {
  const vault = library();
  const deed = listBooks(vault, books(vault, 1, 2), { on: [HOLIDAY, NEW], off: [FANTASY], made: [{ id: NEW, name: "Winter" }] }, 9);
  let later = done(vault, deed.change);
  // Emma, which was not among them, is put on the new list, and Momo is turned on the holiday one.
  later = setOnShelf(3, NEW, true)(later);
  later = setFaceOutOnList(1, HOLIDAY, true)(later);
  const back = done(later, deed.undo);
  assert.equal(listed(back), "1:21 2:21 3:22 3:23");
  assert.ok(back.shelves.some((shelf) => shelf.id === NEW), "a list something stands on stays");
  // With a thing on it, it stays as well.
  assert.ok(done(addOrnament(70, `list_${NEW}`, "CAT", 0)(deed.change(vault)), deed.undo).shelves.some((shelf) => shelf.id === NEW));
  assert.ok(!done(deed.change(vault), deed.undo).shelves.some((shelf) => shelf.id === NEW));
  // A book that is gone, or a list, is not brought back.
  assert.equal(listed(done(deleteBook(1)(later), deed.undo)), "2:21 3:22 3:23");
});

test("deleting takes with each book what its own page takes, and leaves a book of a loan that is not over", () => {
  const vault = library();
  const deed = removeBooks(vault.books, [loan()]);
  assert.deepEqual([deed.count, deed.leftAlone], [4, 1]);
  const left = done(vault, deed.change);
  assert.deepEqual(left.books.map((book) => book.id), [5]);
  assert.deepEqual([left.links, left.quotes, left.sessions, left.notes, left.purchases].map((part) => part.length), [0, 0, 0, 0, 0]);
  assert.equal(left.shelves.length, 2);
  // Exactly what deleting them one after the other does.
  assert.deepEqual(writeVault(left), writeVault([1, 2, 3, 4].reduce((document, id) => deleteBook(id)(document), vault)));
  // A question that is still open ties the book as well, a loan that is over does not.
  assert.deepEqual([removeBooks(books(vault, 5), [loan({ state: "asked" })]).count, removeBooks(books(vault, 5), [loan({ state: "returned" })]).count], [0, 1]);
});

test("each of them is made again on what another device saved in between, and that is kept", () => {
  const vault = library();
  const chosen = books(vault, 1, 2, 3);
  // The phone rated Momo, deleted Emma and added a book of its own.
  const phone = readVault({ ...writeVault(deleteBook(3)(modifyBook(1, (book) => ({ ...book, rating: 5 }), 8)(vault))) });
  const theirs = { ...phone, books: [...phone.books, { ...phone.books[0], id: 6, title: "Babel" }] };
  const moved = done(theirs, moveBooks(chosen, "ABANDONED", TODAY, 9).change);
  assert.deepEqual(moved.books.map((book) => [book.title, book.status, book.rating]), [["Momo", "ABANDONED", 5], ["Dune", "ABANDONED", 0], ["Krabat", "WISHLIST", 0], ["Heidi", "NONE", 0], ["Babel", "NONE", 5]]);
  assert.equal(listed(done(theirs, listBooks(vault, chosen, { on: [HOLIDAY], off: [], made: [] }, 9).change)), "1:21 1:22 2:21 2:22");
  assert.deepEqual(done(theirs, removeBooks(chosen, []).change).books.map((book) => book.title), ["Krabat", "Heidi", "Babel"]);
});
