// The shelf for friends, and what goes to the server after a save, are put together from what was made before (lib/handout.ts,
// changesBetween in lib/sync.ts). Here everything is made anew beside it, the way it was done for
// every save: what comes out has to be the same. Another text would be told to all friends once more.

import assert from "node:assert/strict";
import { test } from "node:test";
import { Handouts } from "../src/lib/handout.ts";
import type { Book, Vault, VaultPrefs } from "../src/lib/model.ts";
import { emptyVault, inspectVault, newBook, newLink, prefsOf, writeVault } from "../src/lib/model.ts";
import type { Change } from "../src/lib/mutations.ts";
import { addBook, createShelf, deleteBook, deleteBooks, deleteShelf, logSession, modifyBook, renameShelf, restoreBackup, saveGoal, saveQuote, setOnShelf, setPrefs, setStatus } from "../src/lib/mutations.ts";
import { VAULT_LISTS, between, isLight } from "../src/lib/patches.ts";
import { SHARE_MOST, fingerprintOf, libraryEnvelope, publishable, shelfOf } from "../src/lib/share.ts";
import { changesBetween, isLightBeside } from "../src/lib/sync.ts";

const ME = "00000000-0000-4000-8000-000000000001";

let seed = 1;
const random = (below: number): number => {
  seed = (seed * 1103515245 + 12345) & 0x7fffffff;
  return Math.floor((seed / 0x80000000) * below);
};
const pick = <T,>(all: readonly T[]): T => all[random(all.length)];
// Two signs for one letter, signs of three and four bytes, half of one, and what JSON has to write otherwise.
const ODD = ["der", "Fluss", "Stra\u00DFe", "fu\u0308r", "\u6797\u4E2D", "\uD83D\uDE00", "\uD83D", "\"books\":[]", "a\\b", "\n", "\u2028", "$&", "\u0000", "caf\u00E9", "  "];
const text = (long: number): string => {
  let out = "";
  while (out.length < long) out += `${random(4) === 0 ? pick(ODD) : pick(["winter", "house", "garden", "night"])} `;
  return out.slice(0, long);
};

/** Books of every kind, whose blurbs are about [long], some just at the lengths where they are cut. */
function library(books: number, long: number): Vault {
  const vault = emptyVault();
  vault.shelves = ["Regal", "Regal", "", "L\u00FCcke\nmit Zeile", "\uD83D\uDE00 \"books\":[]"].map((name, i) => ({ id: i + 1, name, position: i, createdAt: 0 }));
  vault.books = Array.from({ length: books }, (_, i) =>
    newBook({
      id: i + 1,
      title: text(5 + random(30)),
      authors: text(random(20)),
      isbn: i % 5 ? String(9780000000000 + i) : "",
      description: i % 7 === 0 ? "" : text(pick([299, 300, 301, 302, 999, 1000, 1001, 1002, long, long, long, long])),
      review: i % 9 === 0 ? text(60) : "",
      status: pick(["NONE", "WISHLIST", "READING", "READ", "ABANDONED"]),
      ownership: pick(["OWNED", "OWNED", "BORROWED", "NOT_OWNED"]),
      lendable: i % 4 !== 0,
      lentTo: i % 50 === 3 ? "Bo" : "",
      rating: random(11) / 2,
      spice: random(6),
      startedOn: i % 3 ? 20000 + i : null,
      finishedOn: i % 4 ? 20010 + i : null,
      addedAt: i,
      updatedAt: i,
    }),
  );
  // Also lists that are not there, and a book twice on the same one.
  vault.links = vault.books.flatMap((book) => Array.from({ length: random(4) }, () => newLink(book.id, 1 + random(7))));
  vault.quotes = Array.from({ length: 40 }, (_, i) => ({ id: i + 1, bookId: 1 + random(books), text: text(80), page: i, note: "", fromOcr: false, createdAt: i }));
  vault.sessions = Array.from({ length: 200 }, (_, i) => ({ id: i + 1, bookId: 1 + random(books), startedAt: 1.7e12 + i, startPage: 0, endPage: 10, minutes: 12.5, note: "" }));
  vault.prefs = { ...prefsOf(vault), profileName: "Anna \"books\":[] \uD83D\uDE00" };
  return vault;
}

/** What happens to a library, one after the other. */
function changes(vault: Vault): [string, Change, number[]?][] {
  const ids = vault.books.map((book) => book.id);
  const star = (id: number, rating: number): Change => modifyBook(id, (book) => ({ ...book, rating }), 5e12 + id);
  return [
    ["nothing", (same) => same],
    ["a star", star(ids[11], 4.5)],
    ["another star for the same book", star(ids[11], 1)],
    ["the longest blurb there is", modifyBook(ids[20], (book) => ({ ...book, description: text(5000) }), 1)],
    ["a blurb cut in the middle of a sign", modifyBook(ids[21], (book) => ({ ...book, description: `${"x".repeat(299)}\uD83D\uDE00${"y".repeat(699)}\uD83D\uDE00 end` }), 1)],
    ["a book reserved for a friend", (same) => same, [ids[1], ids[2], 999999]],
    ["and another one", (same) => same, [ids[2]]],
    ["a new book on two lists", addBook(newBook({ id: 900001, title: "New", description: text(1200) }), [1, 3], 7)],
    ["a list with another name", renameShelf(1, "Anders \u00E4")],
    ["a book on a list", setOnShelf(ids[30], 2, true)],
    ["and off it", setOnShelf(ids[30], 2, false)],
    ["a wish", setStatus(ids[31], "WISHLIST", 20500, 8)],
    ["the status not shared", setPrefs({ shareStatus: false })],
    ["the stars not shared either", setPrefs({ shareRatings: false })],
    ["a star nobody sees", star(ids[32], 5)],
    ["both shared again", setPrefs({ shareStatus: true, shareRatings: true })],
    ["another name", setPrefs({ profileName: "" })],
    ["a list gone", deleteShelf(2)],
    ["a new list", createShelf(77, "Neu", 9)],
    ["a book gone", deleteBook(ids[40])],
    ["a quote", saveQuote({ id: 5000, bookId: ids[3], text: "said", page: 1, note: "", fromOcr: false, createdAt: 1 })],
    ["an evening with a book", logSession({ id: 7000, bookId: ids[4], startedAt: 1.8e12, startPage: 0, endPage: 9999, minutes: 30, note: "" }, 20600, 10)],
    ["a goal, the first one", saveGoal({ id: 1, name: "", kind: "BOOKS", target: 3, startDay: 1, endDay: 9, repeat: "ONCE", archived: false, createdAt: 1 })],
    ["the books the other way round", (same) => ({ ...same, books: same.books.slice().reverse() })],
    ["two books with one id", (same) => ({ ...same, books: [...same.books, { ...same.books[5], title: "Twice" }] })],
    ["a star in between", star(ids[12], 2)],
    ["a book without an id", (same) => ({ ...same, books: [...same.books.slice(0, -1), newBook({ title: "None" })] })],
    ["half of the books gone", (same) => deleteBooks(new Set(ids.filter((id) => id % 2 === 0)))(same)],
    ["all books gone", (same) => ({ ...same, books: [], sessions: [] })],
    ["a backup", restoreBackup({ ...vault, goals: [] })],
  ];
}

for (const [name, size, long, most] of [
  ["a small library", 60, 400, Infinity],
  ["a large one that fits", 2200, 700, Infinity],
  ["one that only fits with blurbs of a thousand signs", 2600, 3500, 1000],
  ["one that only fits with blurbs of three hundred", 4800, 950, 300],
  ["one that only fits without any", 9000, 320, 0],
] as const) {
  test(`${name}: after every change friends get, sign by sign, what they would get if all of it was made anew`, async () => {
    seed = size;
    const handouts = new Handouts();
    let vault = library(size, long);
    const blurbs: number[] = [];
    // The largest ones are made anew for some of the changes, which is what takes the time here.
    for (const [index, [what, change, held = []]] of changes(vault).entries()) {
      vault = change(vault);
      const reserved = new Set(held);
      const now = handouts.of(vault, ME, reserved);
      if (size > 3000 && index % 4 !== 1 && index < 26) continue;
      const before = publishable(libraryEnvelope(vault, ME, 0, reserved));
      assert.equal(now.text === before.text, true, `the text after ${what}`);
      assert.equal(JSON.stringify(now.tree) === before.text, true, `the document after ${what}`);
      assert.equal(await fingerprintOf(now.text), await fingerprintOf(before.text), `the fingerprint after ${what}`);
      if (what !== "a star") continue;
      for (const { description = "" } of (shelfOf(now) as { books: { description?: string }[] }).books) blurbs.push(description.length);
      assert.equal(new TextEncoder().encode(now.text).length <= SHARE_MOST, true, "it fits");
    }
    // A blurb that was cut has a sign more, which says so.
    const longest = Math.max(...blurbs);
    assert.equal(most === Infinity ? longest >= long : longest > most - 30 && longest <= most + 1, true, `the longest blurb has ${longest} signs`);
  });
}

test("after a star only that book is made for friends, all others are the ones from before", () => {
  const handouts = new Handouts();
  const vault = library(500, 700);
  const entriesOf = (of: Vault, held: number[] = []) => (shelfOf(handouts.of(of, ME, new Set(held))) as { books: object[] }).books;
  const fresh = (now: object[], before: object[]) => now.filter((entry) => !before.includes(entry)).length;
  entriesOf(vault);
  const first = entriesOf(vault);
  const starred = modifyBook(77, (book: Book) => ({ ...book, rating: 3 }), 1)(vault);
  const second = entriesOf(starred);
  assert.equal(fresh(second, first), 1);
  // A book that is reserved, and a book on another list: that one and no other. Another setting concerns all of them.
  const free = starred.books.filter((book) => book.ownership === "OWNED" && book.lendable && book.lentTo === "")[3].id;
  assert.equal(fresh(entriesOf(starred, [free]), second), 1);
  const third = entriesOf(starred);
  assert.equal(fresh(entriesOf(setOnShelf(78, 5, !starred.links.some((link) => link.bookId === 78 && link.shelfId === 5))(starred)), third), 1);
  assert.equal(fresh(entriesOf(setPrefs({ shareRatings: false } as Partial<VaultPrefs>)(starred)), third), 500);
});

test("what changed in the library is found without writing it, and is the same as in the two documents", () => {
  seed = 42;
  let vault = library(300, 200);
  // What a newer app wrote into it is carried along.
  vault = { ...vault, ...(inspectVault({ ...writeVault(vault), later: { a: 1 }, books: [...(writeVault(vault).books as object[]), { id: 800000, title: "Later", mood: "calm" }] }) as { vault: Vault }).vault };
  const all = changes(vault);
  for (const [what, change] of all) {
    const next = { ...change(vault), exportedAt: vault.exportedAt + 1 };
    const [before, after] = [writeVault(vault), writeVault(next)];
    const [old, now] = [between(before, after, VAULT_LISTS), changesBetween(vault, next)];
    assert.deepEqual(now, old, `what changed with ${what}`);
    if (now && old) assert.equal(isLightBeside(now, next), isLight(old, after), `whether that is light: ${what}`);
    vault = next;
  }
  // From anything to anything, not only from one change to the next.
  const [one, other] = [library(120, 50), library(90, 50)];
  for (const [a, b] of [[one, other], [other, one], [one, emptyVault()], [emptyVault(), one], [vault, one]]) assert.deepEqual(changesBetween(a, b), between(writeVault(a), writeVault(b), VAULT_LISTS));
});
