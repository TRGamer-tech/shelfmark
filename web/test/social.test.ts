// What arrives from friends (ServerSync.take in the app), and the changes a reader makes.
// What loans do to the library is in loans.test.ts.

import assert from "node:assert/strict";
import { test } from "node:test";
import { dayAndMonth, formatDay, formatMoment } from "../src/lib/dates.ts";
import { emptyVault, makeEnvelope, prefsOf, readVault, sharedBookCodec, writeEnvelope, writeVault } from "../src/lib/model.ts";
import type { Vault, SharedLibrary } from "../src/lib/model.ts";
import {
  addBook,
  addOrnament,
  createShelf,
  deleteBook,
  deleteCustomTheme,
  deleteShelf,
  moveOrnament,
  restoreBackup,
  saveCustomTheme,
  saveQuote,
  setOnShelf,
  setPrefs,
  setStatus,
} from "../src/lib/mutations.ts";
import { buildLibrary } from "../src/lib/share.ts";
import type { ServerLibrary } from "../src/lib/social.ts";
import { acceptLibraries, displayCode, keptForm, keptLibraries, readSyncAnswer, withChanges } from "../src/lib/social.ts";
import { book, sample } from "./helpers.ts";

const ANNA = "11111111-1111-4111-8111-111111111111";
const BEN = "22222222-2222-4222-8222-222222222222";
const CLARA = "33333333-3333-4333-8333-333333333333";

const annasVault = (): Vault => readVault(JSON.parse(sample("vault.json")));

test("a library counts only for the friend it came from", () => {
  const vault = annasVault();
  const real = writeEnvelope(makeEnvelope("library", { library: buildLibrary(ANNA, "Anna", vault.books, vault.shelves, vault.links, true, true, 5) }));
  const accepted = acceptLibraries(
    [
      { owner: ANNA, at: 10, payload: real },
      // Clara publishes a library that says it is Anna's.
      { owner: CLARA, at: 11, payload: real },
      { owner: BEN, at: 12, payload: { app: "shelfmark", v: 1, type: "lend_request" } },
      { owner: BEN, at: 13, payload: "nonsense" },
    ],
    BEN,
  );
  assert.equal(accepted.length, 1);
  assert.equal(accepted[0].owner, ANNA);
  assert.equal(accepted[0].at, 10);
  assert.equal(accepted[0].library.books.length, 5);
  assert.equal(accepted[0].library.books[2].status, "NONE");
  assert.equal(accepted[0].library.books[0].rating, 4.5);
  // My own library is never shown to me as a friend's.
  assert.equal(acceptLibraries([{ owner: ANNA, at: 10, payload: real }], ANNA).length, 0);
});

test("the answer of the server is read whatever is missing", () => {
  const loan = { id: "3f2a9c1e-7b4d-4e8a-9c0d-112233445566", role: "lender", peer: BEN, peerName: "Ben", bookId: 3, book: { title: "Dune" }, state: "asked", askedAt: 4, updatedAt: 4, byMe: false };
  const answer = readSyncAnswer({ id: ANNA, code: "ABCDEFGHJK", name: "Anna", time: 5, friends: [{ id: BEN, name: "Ben" }], libraries: null, loans: [loan, "nonsense"], messages: [] });
  assert.equal(answer.friends[0].name, "Ben");
  assert.deepEqual(answer.libraries, []);
  assert.equal(answer.loans.length, 1);
  assert.equal(answer.loans[0].book.title, "Dune");
  // The mailbox borrow requests used to travel through is gone: whatever a server still says there is not read.
  assert.equal("messages" in answer, false);
  // A server from before the loans has none, which is not an error.
  assert.deepEqual(readSyncAnswer({ id: ANNA, friends: [], libraries: [], messages: [] }).loans, []);
  assert.deepEqual(readSyncAnswer(null).friends, []);
  // Whom the reader blocked, with the name from then. A server from before that says nothing, and nobody is blocked.
  assert.deepEqual(readSyncAnswer({ blocked: [{ id: BEN, name: "Ben", at: 7 }, "nonsense"] }).blocked, [{ id: BEN, name: "Ben", at: 7 }]);
  assert.deepEqual(readSyncAnswer({ friends: [] }).blocked, []);
  // How many reports wait is said to whoever runs the server. None waiting is not the same as not being told.
  assert.equal(readSyncAnswer({ reports: 3 }).reports, 3);
  assert.equal(readSyncAnswer({ reports: 0 }).reports, 0);
  assert.equal(readSyncAnswer({ friends: [] }).reports, null);
  assert.equal(readSyncAnswer({ reports: "3" }).reports, null);
  assert.deepEqual(readSyncAnswer(null).loans, []);
  assert.equal(displayCode("ABCDEFGHJK"), "ABCDE-FGHJK");
  assert.equal(displayCode(""), "");
});

test("changes can be applied again to a fresh document without doing harm", () => {
  // After a conflict the same change runs a second time, on what the other device saved.
  const start = emptyVault();
  const novel = book({ id: 77, title: "Emma", authors: "Jane Austen", pageCount: 400 });
  const changes = [
    createShelf(5, " Holiday ", 10),
    addBook(novel, [5, 999], 20),
    setStatus(77, "READING", 100, 30),
    saveQuote({ id: 8, bookId: 77, text: "Q", page: 3, note: "", fromOcr: false, createdAt: 40 }),
    addOrnament(9, "list_5", "CAT", 1),
    moveOrnament(9, -4),
    setPrefs({ profileName: "Ben", viewMode: "SPINES" }),
  ];
  const once = changes.reduce((doc, change) => change(doc), start);
  const twice = changes.reduce((doc, change) => change(doc), once);
  assert.deepEqual(writeVault(twice), writeVault(once));
  assert.equal(once.shelves[0].name, "Holiday");
  assert.deepEqual(once.links, [{ bookId: 77, shelfId: 5, faceOut: false }]);
  assert.equal(once.books[0].addedAt, 20);
  assert.equal(once.books[0].status, "READING");
  assert.equal(once.books[0].startedOn, 100);
  assert.equal(once.ornaments[0].position, 0);
  assert.equal(prefsOf(once).profileName, "Ben");
  assert.equal(prefsOf(once).viewMode, "SPINES");
  assert.equal(prefsOf(once).shareStatus, true);

  // A change to a book that the other device deleted in the meantime does nothing.
  const gone = deleteBook(77)(once);
  assert.equal(gone.quotes.length, 0);
  assert.equal(gone.links.length, 0);
  assert.equal(setStatus(77, "READ", 1, 1)(gone), gone);
  assert.equal(saveQuote({ id: 8, bookId: 77, text: "Q", page: 0, note: "", fromOcr: false, createdAt: 1 })(gone), gone);
  assert.equal(setOnShelf(77, 5, true)(gone).links.length, 0);

  const noList = deleteShelf(5)(once);
  assert.equal(noList.shelves.length, 0);
  assert.equal(noList.links.length, 0);
  assert.equal(noList.ornaments.length, 0);
  assert.equal(noList.books.length, 1);
});

test("themes of one's own are saved, replaced and removed", () => {
  const moor = { id: "moor", name: "Moor", background: -15723248, card: -14932964, accent: -8665985, text: -1511192, wallpaper: "" };
  let vault = saveCustomTheme(moor)(emptyVault());
  vault = setPrefs({ theme: "custom:moor" })(vault);
  vault = saveCustomTheme({ ...moor, name: "Moor 2", wallpaper: "midnight" })(vault);
  assert.equal(prefsOf(vault).customThemes.length, 1);
  assert.equal(prefsOf(vault).customThemes[0].name, "Moor 2");
  // Its own wallpaper goes with it.
  assert.equal(prefsOf(vault).customThemes[0].wallpaper, "midnight");
  vault = deleteCustomTheme("moor")(vault);
  assert.equal(prefsOf(vault).customThemes.length, 0);
  // A theme that is gone cannot stay selected.
  assert.equal(prefsOf(vault).theme, "system");
});

test("restoring a backup replaces the library and keeps what a backup does not hold", () => {
  const current = setPrefs({ profileName: "Me", theme: "forest" })(addBook(book({ id: 1, title: "Old" }), [], 1)(emptyVault()));
  // A backup as the app writes it: no settings.
  const backup = readVault({
    exportedAt: 9,
    books: [{ id: 2, title: "New" }],
    shelves: [{ id: 3, name: "L" }],
    links: [
      { bookId: 2, shelfId: 3 },
      { bookId: 99, shelfId: 3 },
    ],
    quotes: [
      { id: 4, bookId: 2, text: "kept" },
      { id: 5, bookId: 99, text: "orphan" },
    ],
    ornaments: [
      { id: 6, shelfKey: "list_3", kind: "CAT" },
      { id: 7, shelfKey: "list_42", kind: "MUG" },
      { id: 8, shelfKey: "READ", kind: "LAMP" },
    ],
  });
  const restored = restoreBackup(backup)(current);
  assert.deepEqual(
    restored.books.map((b) => b.title),
    ["New"],
  );
  assert.equal(restored.links.length, 1);
  assert.deepEqual(
    restored.quotes.map((q) => q.text),
    ["kept"],
  );
  assert.deepEqual(
    restored.ornaments.map((o) => o.id),
    [6, 8],
  );
  assert.equal(prefsOf(restored).profileName, "Me");
  assert.equal(prefsOf(restored).theme, "forest");
  // A backup made on the website brings its settings along.
  const full = restoreBackup(annasVault())(current);
  assert.equal(prefsOf(full).profileName, "Anna");
  // A backup from before the loans carried borrow requests. They do not come back.
  assert.equal("requests" in full, false);
  assert.equal("requests" in writeVault(full), false);
});

test("a day no calendar knows does not close the page of a friend", () => {
  const friend = "22222222-2222-4222-8222-222222222222";
  const library = buildLibrary(friend, "Ben", [book({ id: 1, title: "Dune", status: "READ", startedOn: 1e15, finishedOn: 20_000 }), book({ id: 2, title: "Emma", status: "READ", startedOn: 19_990, finishedOn: -1e12 })], [], [], true, true, 1);
  const [accepted] = acceptLibraries([{ owner: friend, at: 1, payload: writeEnvelope(makeEnvelope("library", { library })) }], "me");
  assert.deepEqual(accepted.library.books.map((b) => [b.startedOn, b.finishedOn]), [[null, 20_000], [19_990, null]]);
  // Should one come to be shown all the same, nothing is written there.
  for (const locale of ["en", "de-CH"]) {
    for (const nonsense of [1e15, -1e15, Number.NaN, Infinity]) {
      assert.equal(formatDay(nonsense, locale), "");
      assert.equal(dayAndMonth(nonsense, locale), "");
      assert.equal(formatMoment(nonsense, locale), "");
    }
    assert.notEqual(formatDay(20_000, locale), "");
    assert.notEqual(formatMoment(1.7e12, locale, true), "");
  }
});

test("a friend's star is one book as well", () => {
  const friend = "22222222-2222-4222-8222-222222222222";
  const books = Array.from({ length: 200 }, (_, i) => book({ id: i + 1, title: `Book ${i}`, status: "READ", description: "word ".repeat(100) }));
  const shared = (list: typeof books) => buildLibrary(friend, "Ben", list, [], [], true, true, 1);
  const payload = JSON.parse(JSON.stringify(keptForm(shared(books))));
  const [here] = acceptLibraries([{ owner: friend, at: 1, payload }], "me");
  // As the server hands it on: what Ben's phone said it changed, and how many books there are then.
  const star = { set: { books: [{ id: 7, title: "Book 6", status: "READ", rating: 5 }] }, gone: {}, rest: { createdAt: 9 } };
  const away = { set: {}, gone: { books: [200] }, rest: { createdAt: 10 } };
  const read = (raw: Record<string, unknown>): ServerLibrary => readSyncAnswer({ libraries: [{ owner: friend, at: 12, ...raw }] }).libraries[0];
  const next = withChanges(here, read({ patches: [star, away], holds: { books: 199 } }))!;
  assert.deepEqual([next.owner, next.at, next.library.books.length, next.library.books[6].rating, next.library.ownerName], [friend, 12, 199, 5, "Ben"]);
  // Every other book is the very same as before.
  assert.equal(next.library.books.filter((each, i) => each !== here.library.books[i]).length, 1);
  // The next change is put onto that, also after it was kept in the browser as a text.
  const [kept] = acceptLibraries([{ owner: friend, at: 12, payload: JSON.parse(JSON.stringify(keptForm(next.library))) }], "me");
  assert.deepEqual(kept.library, next.library);
  assert.equal(withChanges(kept, read({ patches: [star], holds: { books: 199 } }))!.library.books.length, 199);
  // It does not come out as the server has it, something in it is not known, or the shelf is not here at all.
  assert.equal(withChanges(here, read({ patches: [star], holds: { books: 199 } })), null);
  assert.equal(withChanges(here, read({ patches: [star, "later"], holds: { books: 200 } })), null);
  assert.equal(withChanges(undefined, read({ patches: [star], holds: { books: 200 } })), null);
  // Changes that make it the shelf of somebody else are not taken.
  assert.equal(withChanges(here, read({ patches: [{ set: {}, gone: {}, rest: { ownerId: "me" } }], holds: { books: 200 } })), null);
});

test("a kept shelf of a friend is read when somebody looks into it, and is what it was when all of them were read at once", () => {
  const shelf = (ownerId: string, books: number): SharedLibrary => ({
    ownerId, ownerName: `Name ${ownerId}`, createdAt: 5, includesStatus: true, includesRatings: true,
    books: Array.from({ length: books }, (_, i) => ({ ...sharedBookCodec.read({}), id: i + 1, title: `Book ${i}`, shelves: ["A"], startedOn: i === 1 ? 1e9 : 20000 })),
  });
  const textOf = (library: SharedLibrary) => JSON.stringify(keptForm(library));
  const kept = [
    { owner: "ben", at: 11, text: textOf(shelf("ben", 3)) },
    { owner: 'o"dd', at: 12, text: textOf(shelf('o"dd', 2)) },
    // As the server handed it out, in another order, with something newer in it.
    { owner: "cleo", at: 13, text: JSON.stringify({ type: "library", v: 1, app: "shelfmark", library: { books: [{ title: "T", id: 4, mood: 1 }], ownerId: "cleo", ownerName: "C", createdAt: 1, includesStatus: true, includesRatings: false } }) },
    // None of these is a shelf of who it says: of somebody else, of the reader, of a version to come, no text at all.
    { owner: "dora", at: 14, text: textOf(shelf("ben", 1)) },
    { owner: ANNA, at: 15, text: textOf(shelf(ANNA, 1)) },
    { owner: "emil", at: 16, text: textOf(shelf("emil", 1)).replace('"v":1', '"v":2') },
    { owner: "finn", at: 17, text: "{" },
  ];
  const atOnce = acceptLibraries(
    kept.flatMap(({ owner, at, text }) => {
      try {
        return [{ owner, at, payload: JSON.parse(text) as unknown }];
      } catch {
        return [];
      }
    }),
    ANNA,
  );
  const parse = JSON.parse;
  let read = 0;
  JSON.parse = (...all: Parameters<typeof parse>) => (read++, parse(...all));
  try {
    const own = kept.filter(({ owner }) => owner === "ben" || owner === 'o"dd');
    const two = keptLibraries(own, ANNA);
    assert.deepEqual(two.map(({ owner, at }) => [owner, at]), [["ben", 11], ['o"dd', 12]]);
    assert.equal(read, 0, "to ask the server nothing is read");
    assert.equal(two[0].library.books.length, 3);
    assert.equal(two[0].library.books[0].title, "Book 0");
    assert.equal(read, 1, "one is looked into, and it is read once");
  } finally {
    JSON.parse = parse;
  }
  const now = keptLibraries(kept, ANNA);
  assert.deepEqual(now.map(({ owner, at, library }) => ({ owner, at, library })), atOnce);
  assert.deepEqual(now.map(({ owner }) => owner), ["ben", 'o"dd', "cleo"]);
  // Changes from the server are put onto one that nobody has looked into yet.
  const patched = withChanges(keptLibraries([kept[0]], ANNA)[0], { owner: "ben", at: 20, payload: null, patches: [{ set: { books: [{ id: 2, title: "Changed" }] }, gone: { books: [3] }, rest: {} }], holds: { books: 2 } });
  assert.deepEqual(patched?.library.books.map(({ title }) => title), ["Book 0", "Changed"]);
  // A text that was cut off in the storage: nothing is shown of it, and all of it is asked for again.
  const spoiled = keptLibraries([{ ...kept[0], text: kept[0].text.slice(0, -9) }], ANNA)[0];
  assert.equal(spoiled.at, 11);
  assert.deepEqual(spoiled.library.books, []);
  assert.equal(spoiled.at, 0);
});
