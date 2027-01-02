// Whether two records mean the same book, and the index that finds it in a library at once.

import assert from "node:assert/strict";
import { test } from "node:test";
import { alreadyHere, emptyCart, putOnCart, toShelve } from "../src/lib/cart.ts";
import type { Book } from "../src/lib/model.ts";
import { BookIndex, indexOf, sameBook } from "../src/lib/sameBook.ts";
import { book } from "./helpers.ts";

const emma = book({ id: 1, title: "Emma", authors: "Jane Austen" });

test("the same ISBN is the same book, else title and first author say it", () => {
  assert.equal(sameBook({ ...emma, isbn: "9780141439587" }, book({ title: "Emma (Penguin)", isbn: "9780141439587" })), true);
  assert.equal(sameBook(emma, book({ title: "EMMA!", authors: "Jane Austen, Somebody Else" })), true);
  assert.equal(sameBook(emma, book({ title: "Emma", authors: "Alexander McCall Smith" })), false);
  // One sign or two for the same letter.
  assert.equal(sameBook(book({ title: "Der \u00dcbergang", authors: "Justin Cronin" }), book({ title: "Der U\u0308bergang", authors: "Justin Cronin" })), true);
  // A record from a catalogue knows nothing of a series.
  assert.equal(sameBook({ title: "Emma", authors: "Jane Austen", isbn: "" }, emma), true);
});

test("two volumes of a series are two books, also where they share a name", () => {
  const volume = (seriesPosition: number, isbn = "") => book({ title: "One Piece", authors: "Eiichiro Oda", series: "One Piece", seriesPosition, isbn });
  assert.equal(sameBook(volume(1), volume(2)), false);
  assert.equal(sameBook(volume(1), volume(1)), true);
  // Where a place is not known the name decides, and another number may be another edition.
  assert.equal(sameBook(volume(0, "9783551756114"), volume(2, "9783551756121")), true);
  assert.equal(sameBook(volume(0, "9783551756114"), volume(2)), true);
});

test("the index finds what a look at every single book would find", () => {
  // A library in which titles, authors and numbers come again and again.
  let seed = 7;
  const next = (below: number) => (seed = (seed * 16_807) % 2_147_483_647) % below;
  const random = (id: number): Book => book({ id, title: `Title ${next(40)}`, authors: `Author ${next(3)}, Second`, isbn: next(3) === 0 ? "" : `978${1_000_000_000 + next(200)}` });
  const library = Array.from({ length: 120 }, (_, i) => random(i + 1));
  const index = new BookIndex(library);
  for (let i = 0; i < 400; i++) {
    const wanted = random(0);
    const found = index.find(wanted);
    const byNumber = wanted.isbn === "" ? undefined : library.find((b) => b.isbn === wanted.isbn);
    const named = library.filter((b) => sameBook({ ...b, isbn: "" }, { ...wanted, isbn: "" }));
    const several = new Set(named.map((b) => b.isbn).filter((isbn) => isbn !== "")).size > 1;
    // Several books of one name with numbers of their own: the name says nothing about one with yet another number.
    const byName = wanted.isbn !== "" && several ? named.find((b) => b.isbn === "") : named[0];
    assert.equal(found, byNumber ?? byName, JSON.stringify([wanted.title, wanted.authors, wanted.isbn]));
  }
});

test("a library is gone through once for all who ask, and a changed book is counted out alone", () => {
  let read = 0;
  const counted = (fields: Book): Book => Object.defineProperty({ ...fields }, "title", { enumerable: true, get: () => (read++, fields.title) });
  const library = Array.from({ length: 500 }, (_, i) => counted(book({ id: i + 1, title: `Title ${i}`, authors: "Somebody" })));
  const cart = Array.from({ length: 30 }, (_, i) => book({ title: `Title ${i * 20}`, authors: "Somebody" })).reduce((filled, each) => putOnCart(filled, each), emptyCart());
  assert.equal(toShelve(cart, library).length, 5);
  assert.equal(read, 500);
  // Every row of the cart asks as well, and so does every drawing of the page.
  for (let drawing = 0; drawing < 20; drawing++) for (const item of cart.items) alreadyHere(item, library);
  assert.equal(indexOf(library).find(emma), undefined);
  assert.equal(read, 500);
  assert.equal(indexOf(library), indexOf(library));
  // One book changes: the library is another list, in which 499 books are the same as before.
  const changed = library.map((each, i) => (i === 3 ? counted(emma) : each));
  read = 0;
  assert.equal(indexOf(changed).find(emma)?.id, 1);
  assert.equal(read, 1);
});
