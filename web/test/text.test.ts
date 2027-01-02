// Texts as the server can keep them, as they are cut, and as they are searched.

import assert from "node:assert/strict";
import { test } from "node:test";
import { emptyVault, prefsOf, purchaseCodec, readVault, vaultCodec, writeVault } from "../src/lib/model.ts";
import { shortened } from "../src/lib/shelf.ts";
import { cut, folded, writable, writableAll } from "../src/lib/text.ts";
import { reportOf } from "../src/lib/report.ts";
import { book, goal, session } from "./helpers.ts";

const NOTE = "\u{1F4B6}";
const HALF = NOTE.slice(0, 1);
/** What the server refuses: a sign without its other half, or none at all. */
const refused = (text: string) => /\\ud[89a-f][0-9a-f]{2}|\\u0000/i.test(JSON.stringify(text));

test("half an emoji and a NUL are not written, and everything else is", () => {
  assert.equal(writable(`EUR${HALF}`), "EUR");
  assert.equal(writable(`${NOTE.slice(1)}a\0b`), "ab");
  const fine = `A ${NOTE} and \u00dcmlauts, 5" wide\n`;
  assert.equal(writable(fine), fine);
  const document = { a: fine, b: [1, { c: null }] };
  assert.equal(writableAll(document), document);
  assert.deepEqual(writableAll({ a: `x${HALF}`, b: [`y\0`, 1], c: true }), { a: "x", b: ["y", 1], c: true });
});

test("a library with half an emoji in it can be saved", () => {
  const typed = `EUR${NOTE}`.slice(0, 4);
  assert.ok(refused(typed));
  const vault = {
    ...emptyVault(),
    books: [book({ id: 1, title: `Emma ${HALF}`, review: "fine \u{1F600}" })],
    purchases: [{ ...purchaseCodec.read({ bookId: 1, day: 1 }), currency: typed }],
    prefs: { ...prefsOf(emptyVault()), profileName: `Anna${HALF}` },
    _extra: { later: [`one\0`] },
  };
  const text = JSON.stringify(writeVault(vault));
  assert.equal(/\\ud[89a-f][0-9a-f]{2}|\\u0000/i.test(text), false, text);
  const back = readVault(JSON.parse(text));
  assert.deepEqual([back.books[0].title, back.books[0].review, back.purchases[0].currency, back.prefs!.profileName, back._extra], ["Emma ", "fine \u{1F600}", "EUR", "Anna", { later: ["one"] }]);
});

test("no number is written that the app has no room for", () => {
  const vault = {
    ...emptyVault(),
    books: [book({ id: 1, title: "Emma", pageCount: 9_780_140_449_136, currentPage: 12.7, readCount: Number.NaN, rating: 4.5, startedOn: 20_000.5, finishedOn: Infinity, seriesPosition: 2.5 })],
    sessions: [session({ id: 1, bookId: 1, startPage: -5_000_000_000, endPage: 30, minutes: 12.5 })],
    goals: [goal({ id: 1, target: 3_000_000_000 })],
  };
  const written = JSON.parse(JSON.stringify(writeVault(vault)));
  assert.deepEqual(written.books[0], { id: 1, title: "Emma", currentPage: 12, rating: 4.5, startedOn: 20_000, seriesPosition: 2.5 });
  assert.deepEqual(written.sessions[0], { id: 1, bookId: 1, endPage: 30, minutes: 12.5 });
  // What the app cannot do without is there all the same.
  assert.equal(written.goals[0].target, 0);
  // A library that is fine is written as ever.
  const fine = { ...emptyVault(), books: [book({ id: 1, title: "Emma", pageCount: 474 })] };
  assert.deepEqual(vaultCodec.read(writeVault(fine)), fine);
});

test("a text is never cut in the middle of an emoji", () => {
  assert.equal(cut(`ab${NOTE}c`, 3), "ab");
  assert.equal(cut(`ab${NOTE}c`, 4), `ab${NOTE}`);
  assert.equal(cut("abc", 10), "abc");
  assert.equal(cut("abc", 0), "");
  // On a spine, where every step takes one sign away.
  const title = "\u{1F600}".repeat(6);
  for (let room = 5; room < 80; room += 3) assert.equal(/\p{Cs}/u.test(shortened(title, room, 10, (text) => text.length * 5.6)), false, String(room));
  const report = reportOf({ kind: "person", person: "p", name: "Bo" }, "other", "x".repeat(999) + NOTE);
  assert.equal(report.words, "x".repeat(999));
});

test("a search looks past the marks of a letter, however they were written", () => {
  assert.equal(folded("Garc\u00eda M\u00e1rquez"), "garcia marquez");
  assert.equal(folded("U\u0308ber"), folded("\u00dcber"));
  assert.equal(folded("Dune 2"), "dune 2");
});
