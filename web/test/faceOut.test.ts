// A cover per shelf ("Face out" in the contract): a book stands on the shelf of its status and on
// every list it is on, and each of these places has a say of its own whether it shows its cover.

import assert from "node:assert/strict";
import { test } from "node:test";
import type { ImportPlan } from "../src/lib/csvImport.ts";
import { applyImport, importIdsFor } from "../src/lib/csvImport.ts";
import type { ReadingStatus, Vault } from "../src/lib/model.ts";
import { inspectVault, newBook, readVault, writeVault } from "../src/lib/model.ts";
import type { Change } from "../src/lib/mutations.ts";
import { addBook, restoreBackup, setFaceOut, setFaceOutOnList, setOnShelf, setPrefs, setStatus } from "../src/lib/mutations.ts";
import { facesOut, facesOutOnList, forcedOut } from "../src/lib/shelf.ts";

const [FANTASY, HOLIDAY] = [11, 12];
const [MOMO, DUNE] = [1, 2];

/** Momo is unread and on two lists, Dune is being read and on one. What the links say is up to the test. */
function library(links: Record<string, unknown>[], prefs: Record<string, unknown> = {}): Vault {
  return readVault({
    exportedAt: 1,
    books: [
      { id: MOMO, title: "Momo" },
      { id: DUNE, title: "Dune", status: "READING" },
    ],
    shelves: [
      { id: FANTASY, name: "Fantasy" },
      { id: HOLIDAY, name: "Holiday" },
    ],
    links,
    quotes: [],
    prefs,
  });
}

const [onFantasy, onHoliday, dune] = [{ bookId: MOMO, shelfId: FANTASY }, { bookId: MOMO, shelfId: HOLIDAY }, { bookId: DUNE, shelfId: FANTASY }];

/** How the books stand everywhere, as the shelves show them: C for a cover, S for a spine. */
function shown(vault: Vault): string {
  const reading = vault.prefs?.faceOutReading ?? false;
  const letter = (out: boolean) => (out ? "C" : "S");
  return vault.books
    .map((book) => {
      const lists = vault.links.filter((link) => link.bookId === book.id).map((link) => letter(facesOutOnList(link, book, reading)));
      return [book.title, letter(facesOut(book, reading)), ...lists].join(" ");
    })
    .join(", ");
}

/** Does a change, and checks that doing it twice is doing it once: after a conflict it is applied to a document that may have it already. */
function done(vault: Vault, change: Change): Vault {
  const once = change(vault);
  assert.deepEqual(writeVault(change(once)), writeVault(once));
  return once;
}

test("a list says for itself how a book stands on it: yes, no, or nothing, and each comes back the way it came", () => {
  const document = writeVault(library([onFantasy, { ...onHoliday, faceOut: false }, { ...dune, faceOut: true }]));
  assert.deepEqual(document.links, [onFantasy, { ...onHoliday, faceOut: false }, { ...dune, faceOut: true }]);
  assert.deepEqual(readVault(document).links.map((link) => link.faceOut), [null, false, true]);
  // A null is nothing said, a value of another kind is not read as something else.
  const base = { exportedAt: 1, books: [], shelves: [], quotes: [] };
  assert.equal(inspectVault({ ...base, links: [{ ...onFantasy, faceOut: null }] }).ok, true);
  assert.deepEqual(inspectVault({ ...base, links: [{ ...onFantasy, faceOut: "yes" }] }), { ok: false, why: "unreadable", where: "links[0].faceOut" });
});

test("a link that says nothing goes by the shelf of the status, one that says something goes by itself", () => {
  const states: ReadingStatus[] = ["NONE", "WISHLIST", "READING", "READ", "ABANDONED"];
  for (const status of states) {
    for (const faceOut of [false, true]) {
      for (const setting of [false, true]) {
        const book = { status, faceOut };
        assert.equal(facesOutOnList({ faceOut: null }, book, setting), facesOut(book, setting), `${status} ${faceOut} ${setting}`);
        // The setting for books being read is about the shelf "Reading": a list that has a say can overrule it.
        assert.equal(facesOutOnList({ faceOut: true }, book, setting), true);
        assert.equal(facesOutOnList({ faceOut: false }, book, setting), false);
        assert.equal(forcedOut(book, setting), setting && status === "READING");
      }
    }
  }
});

test("turning a book on one shelf leaves it as it stands on every other, also where a list had no say yet", () => {
  // A library from before lists had a say: Momo shows its spine everywhere.
  const old = library([onFantasy, onHoliday, dune]);
  assert.equal(shown(old), "Momo S S S, Dune S S");
  // On the shelf of its status: the lists went by it so far, and stay as they were.
  const turned = done(old, setFaceOut(MOMO, true, 9));
  assert.equal(shown(turned), "Momo C S S, Dune S S");
  assert.deepEqual(turned.links.map((link) => link.faceOut), [false, false, null], "only the links of the book that is turned get a say");
  assert.equal(turned.books[0].updatedAt, 9);
  // Turned back, the lists stay where they are.
  assert.equal(shown(done(turned, setFaceOut(MOMO, false, 10))), "Momo S S S, Dune S S");

  // A book that showed its cover everywhere, turned back on the shelf of its status, still shows it on its lists.
  const everywhere = readVault({ ...writeVault(old), books: [{ id: MOMO, title: "Momo", faceOut: true }] });
  assert.equal(shown(everywhere), "Momo C C C");
  assert.equal(shown(done(everywhere, setFaceOut(MOMO, false, 9))), "Momo S C C");

  // On a list: that list and nothing else, and the book itself is not touched.
  const onList = done(old, setFaceOutOnList(MOMO, FANTASY, true));
  assert.equal(shown(onList), "Momo S C S, Dune S S");
  assert.deepEqual(onList.books, old.books);
  assert.deepEqual(onList.links.map((link) => link.faceOut), [true, null, null]);
  // What the owner asked for: the cover among the unread ones, the spine on "Fantasy".
  assert.equal(shown(done(done(onList, setFaceOut(MOMO, true, 9)), setFaceOutOnList(MOMO, FANTASY, false))), "Momo C S S, Dune S S");
});

test("what a list without a say shows at that moment counts the setting for books being read", () => {
  const reading = library([onFantasy, onHoliday, dune], { faceOutReading: true });
  assert.equal(shown(reading), "Momo S S S, Dune C C", "being read, Dune shows its cover on a list that says nothing");
  // On a list a book being read can be turned, whatever the setting says. The shelf "Reading" stays.
  const onList = done(reading, setFaceOutOnList(DUNE, FANTASY, false));
  assert.equal(shown(onList), "Momo S S S, Dune C S");
  // Should its own answer change all the same (on another device, from before the setting), its list keeps the cover it shows now.
  const own = done(reading, setFaceOut(DUNE, true, 9));
  assert.deepEqual(own.links.map((link) => link.faceOut), [null, null, true]);
  assert.equal(shown(own), "Momo S S S, Dune C C");
  // Without the setting the same change keeps the spine on the list.
  const without = done(library([dune]), setFaceOut(DUNE, true, 9));
  assert.deepEqual(without.links.map((link) => link.faceOut), [false]);
  // The setting switched off again: a list that got its answer before keeps it, the shelf follows.
  assert.equal(shown(done(reading, setPrefs({ faceOutReading: false }))), "Momo S S S, Dune S S");
  assert.equal(shown(done(own, setPrefs({ faceOutReading: false }))), "Momo S S S, Dune C C");
});

test("turning a book the way it stands already, or one that is gone, changes nothing at all", () => {
  const vault = library([onFantasy, { ...onHoliday, faceOut: true }]);
  assert.equal(setFaceOut(MOMO, false, 9)(vault), vault);
  assert.equal(setFaceOut(99, true, 9)(vault), vault);
  assert.equal(setFaceOutOnList(MOMO, HOLIDAY, true)(vault), vault);
  assert.equal(setFaceOutOnList(DUNE, HOLIDAY, true)(vault), vault, "a book that is not on the list");
});

test("a book that is put on a list starts there with its spine, and one that is on it stays as it stands", () => {
  // Face out on the shelf of its status, all the same.
  const vault = readVault({ ...writeVault(library([])), books: [{ id: MOMO, title: "Momo", faceOut: true }] });
  const put = done(vault, setOnShelf(MOMO, FANTASY, true));
  assert.deepEqual(writeVault(put).links, [{ ...onFantasy, faceOut: false }]);
  assert.equal(shown(put), "Momo C S");
  // Put on it once more (by a change that is applied again, or a chip pressed on two devices): nothing is turned back, nothing is lost.
  const kept = library([{ ...onFantasy, faceOut: true, addedBy: "phone" }]);
  assert.equal(setOnShelf(MOMO, FANTASY, true)(kept), kept);
  assert.deepEqual(done(kept, setOnShelf(MOMO, FANTASY, false)).links, []);

  // A new book, by hand or from the cart, and a list from another app.
  const added = done(library([]), addBook(newBook({ id: 5, title: "Emma" }), [FANTASY, 99], 3));
  assert.deepEqual(writeVault(added).links, [{ bookId: 5, shelfId: FANTASY, faceOut: false }]);
  const plan: ImportPlan = { source: "CSV", books: [{ book: newBook({ title: "Momo" }), lists: ["fantasy"] }, { book: newBook({ title: "Krabat" }), lists: ["Winter"] }], columns: [], ignored: [], unreadDates: 0 };
  let next = 100;
  const imported = applyImport(library([]), plan, importIdsFor(plan, () => next++), 4).vault;
  assert.equal(imported.links.length, 2);
  assert.ok(imported.links.every((link) => link.faceOut === false));
});

test("a book is moved with how it stands, and a backup brings it back", () => {
  const vault = done(library([{ ...onFantasy, faceOut: true }, onHoliday]), setFaceOut(MOMO, true, 9));
  const moved = done(vault, setStatus(MOMO, "READ", 100, 10));
  assert.equal(shown(moved), "Momo C C S, Dune S");
  const restored = done(library([]), restoreBackup(readVault(writeVault(moved))));
  assert.deepEqual(writeVault(restored).links, [{ ...onFantasy, faceOut: true }, { ...onHoliday, faceOut: false }]);
  assert.equal(shown(restored), shown(moved));
});

test("two devices that turn the same book on two shelves both have their say", () => {
  const start = library([onFantasy, onHoliday]);
  // The phone turned it on "Holiday" and saved first. The change made here is made again on that.
  const phone = setFaceOutOnList(MOMO, HOLIDAY, true)(start);
  assert.equal(shown(done(phone, setFaceOut(MOMO, true, 9))), "Momo C S C, Dune S");
  assert.equal(shown(done(phone, setFaceOutOnList(MOMO, FANTASY, true))), "Momo S C C, Dune S");
});
