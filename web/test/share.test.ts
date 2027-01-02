import assert from "node:assert/strict";
import { test } from "node:test";
import { makeEnvelope, prefsOf, readVault, writeEnvelope } from "../src/lib/model.ts";
import type { Vault } from "../src/lib/model.ts";
import { emptyVault } from "../src/lib/model.ts";
import { SHELF_LISTS, between } from "../src/lib/patches.ts";
import { buildLibrary, fingerprintOf, handoutOf, libraryEnvelope, publishable, readTold, shelfOf, toldBefore, whatToTell, wholeOf, writeTold } from "../src/lib/share.ts";
import { book, sample } from "./helpers.ts";

const ANNA = "11111111-1111-4111-8111-111111111111";
const BEN = "22222222-2222-4222-8222-222222222222";
const MOMENT = 1795400000000;

const vault = readVault(JSON.parse(sample("vault.json")));

/** The library as a text, which is the same for the same library. */
const libraryText = (envelope: ReturnType<typeof libraryEnvelope>) => handoutOf(envelope).text;

function library(includeStatus: boolean, includeRatings: boolean) {
  return writeEnvelope(makeEnvelope("library", { library: buildLibrary(ANNA, "Anna", vault.books, vault.shelves, vault.links, includeStatus, includeRatings, MOMENT) }));
}

/** The text the app writes: two spaces, a line break at the end. */
const pretty = (document: unknown) => JSON.stringify(document, null, 2) + "\n";

test("the library friends get with everything shared is what the app builds", () => {
  const built = library(true, true);
  assert.deepEqual(built, JSON.parse(sample("library-everything.json")));
  // The same fields in the same order: byte for byte the file the app wrote.
  assert.equal(pretty(built), sample("library-everything.json"));
});

test("the library friends get with nothing but ownership shared is what the app builds", () => {
  const built = library(false, false);
  assert.deepEqual(built, JSON.parse(sample("library-owned-only.json")));
  assert.equal(pretty(built), sample("library-owned-only.json"));
  // The wishlist stays private: Babel is not owned and does not appear. Momo belongs to somebody else.
  const titles = (built.library as { books: { title: string }[] }).books.map((b) => b.title);
  assert.deepEqual(titles, ["Der Vorleser", "Der Prozess", "Dune"]);
});

test("mixed sharing settings each hide their own part", () => {
  const statusOnly = buildLibrary(ANNA, "Anna", vault.books, vault.shelves, vault.links, true, false, MOMENT);
  assert.equal(statusOnly.books[0].status, "READ");
  assert.deepEqual(statusOnly.books[0].shelves, ["Lieblinge"]);
  assert.equal(statusOnly.books[0].rating, 0);
  assert.equal(statusOnly.books[0].review, "");
  assert.equal(statusOnly.books[0].startedOn, null);
  const ratingsOnly = buildLibrary(ANNA, "Anna", vault.books, vault.shelves, vault.links, false, true, MOMENT);
  assert.equal(ratingsOnly.books[0].status, null);
  assert.deepEqual(ratingsOnly.books[0].shelves, []);
  assert.equal(ratingsOnly.books[0].rating, 4.5);
  assert.equal(ratingsOnly.books.length, 3);
  // Dune is lent out and Der Prozess may not be lent: neither is available.
  assert.deepEqual(
    statusOnly.books.map((b) => b.available),
    [true, false, false, false, false],
  );
});

test("the published library follows the settings in the vault", () => {
  const envelope = libraryEnvelope(vault, ANNA, MOMENT);
  // The sample library has status sharing on and rating sharing off.
  assert.equal(prefsOf(vault).shareRatings, false);
  assert.equal(envelope.library!.ownerId, ANNA);
  assert.equal(envelope.library!.ownerName, "Anna");
  assert.equal(envelope.library!.includesStatus, true);
  assert.equal(envelope.library!.includesRatings, false);
  assert.equal(envelope.library!.books[0].rating, 0);
});

test("the fingerprint ignores when the library was built and nothing else", () => {
  const a = libraryText(libraryEnvelope(vault, ANNA, 1));
  const b = libraryText(libraryEnvelope(vault, ANNA, 2));
  assert.equal(a, b);
  const renamed = { ...vault, books: vault.books.map((book) => (book.id === 3 ? { ...book, title: "Dune Messiah" } : book)) };
  assert.notEqual(libraryText(libraryEnvelope(renamed, ANNA, 1)), a);
  // A review is private while ratings are not shared, so writing one changes nothing for friends.
  const reviewed = { ...vault, books: vault.books.map((book) => (book.id === 3 ? { ...book, review: "Sand." } : book)) };
  assert.equal(libraryText(libraryEnvelope(reviewed, ANNA, 1)), a);
});

test("a book that a loan has reserved or out cannot be asked for by anybody else", () => {
  // Der Vorleser (book 1) is owned, may be lent and is at home: available.
  const free = buildLibrary(ANNA, "Anna", vault.books, vault.shelves, vault.links, true, true, MOMENT);
  assert.equal(free.books[0].available, true);
  // A loan between friends holds it: reserved, handed over, on loan or on its way back.
  const held = buildLibrary(ANNA, "Anna", vault.books, vault.shelves, vault.links, true, true, MOMENT, new Set([1]));
  assert.equal(held.books[0].available, false);
  // Nothing else about the shelf changes, and no other book is touched.
  assert.deepEqual({ ...held.books[0], available: true }, free.books[0]);
  assert.deepEqual(held.books.slice(1), free.books.slice(1));
  // A book that was not available anyway stays that way.
  assert.equal(buildLibrary(ANNA, "Anna", vault.books, vault.shelves, vault.links, true, true, MOMENT, new Set([2, 3])).books[1].available, false);
  // The fingerprint tells the two apart, so the shelf is published again when a loan changes it.
  assert.notEqual(libraryText(libraryEnvelope(vault, ANNA, 1, new Set([1]))), libraryText(libraryEnvelope(vault, ANNA, 1)));
  assert.equal(libraryText(libraryEnvelope(vault, ANNA, 1, new Set([1]))), libraryText(libraryEnvelope(vault, ANNA, 2, new Set([1]))));
});

test("who owns what is no list of wishes, and no list of what was borrowed", () => {
  const books = [
    book({ id: 1, title: "Mine" }),
    book({ id: 2, title: "A wish", status: "WISHLIST", ownership: "NOT_OWNED" }),
    // Moved to the wishlist by hand, which leaves the ownership as it was.
    book({ id: 3, title: "A wish that says it is owned", status: "WISHLIST" }),
    book({ id: 4, title: "Borrowed", ownership: "BORROWED" }),
  ];
  const shared = (status: boolean) => buildLibrary(ANNA, "Anna", books, [], [], status, true, MOMENT).books.map((b) => [b.title, b.ownership, b.available]);
  assert.deepEqual(shared(false), [["Mine", "OWNED", true]]);
  assert.deepEqual(shared(true), [
    ["Mine", "OWNED", true],
    ["A wish", "NOT_OWNED", false],
    ["A wish that says it is owned", "NOT_OWNED", false],
    ["Borrowed", "BORROWED", false],
  ]);
});

test("a book that is being read again has no last day for friends", () => {
  const again = book({ id: 1, title: "Dune", status: "READING", readCount: 1, startedOn: 200, finishedOn: 90 });
  const [shared] = buildLibrary(ANNA, "Anna", [again], [], [], true, true, MOMENT).books;
  assert.deepEqual([shared.startedOn, shared.finishedOn], [200, null]);
  assert.equal(buildLibrary(ANNA, "Anna", [{ ...again, status: "READ" }], [], [], true, true, MOMENT).books[0].finishedOn, 90);
});

test("what the browser remembers of the shared library is a hash and not the library", async () => {
  const text = libraryText(libraryEnvelope(vault, ANNA, 1));
  const print = await fingerprintOf(text);
  assert.match(print, /^[0-9a-f]{64}$/);
  assert.equal(print, await fingerprintOf(libraryText(libraryEnvelope(vault, ANNA, 2))));
  assert.notEqual(print, await fingerprintOf(text + " "));
  // A site without https has no hash of this kind. What it remembers is as short.
  const { crypto } = globalThis;
  Object.defineProperty(globalThis, "crypto", { value: undefined, configurable: true });
  try {
    const plain = await fingerprintOf(text);
    assert.ok(plain.length < 30);
    assert.notEqual(plain, await fingerprintOf(text.replace("Dune", "Dund")));
  } finally {
    Object.defineProperty(globalThis, "crypto", { value: crypto, configurable: true });
  }
});

test("a shelf that is too large for the server is published with shorter blurbs", () => {
  const large = (blurb: string, count: number): Vault => ({ ...emptyVault(), books: Array.from({ length: count }, (_, i) => book({ id: i + 1, title: `Book ${i}`, description: blurb })) });
  const bytes = (vault: Vault) => {
    const handout = publishable(libraryEnvelope(vault, ANNA, MOMENT));
    // The server counts with a blank after every colon and comma.
    const spaced = Buffer.byteLength(JSON.stringify(wholeOf(handout, MOMENT)).replaceAll('":', '": ').replaceAll(',"', ', "'));
    return { spaced, text: handout.text, books: shelfOf(handout).books as { description: string }[] };
  };
  // What fits is sent as it is.
  const small = libraryEnvelope(large("A blurb. ".repeat(100), 500), ANNA, MOMENT);
  assert.deepEqual(wholeOf(publishable(small), MOMENT), writeEnvelope(small));
  // 2,000 books with blurbs of 2,000 characters made 4.7 million bytes, and friends were shown nothing new any more.
  const cut = bytes(large("word ".repeat(440), 2_000));
  assert.ok(cut.spaced < 4_000_000, String(cut.spaced));
  assert.ok(cut.books[0].description.length <= 1_001 && cut.books[0].description.endsWith("\u2026"));
  // Letters with more than one byte count with all of them.
  const umlauts = bytes(large("\u00e4".repeat(990), 2_500));
  assert.ok(umlauts.spaced < 4_000_000, String(umlauts.spaced));
  assert.equal(umlauts.books.length, 2_500);
  // And with very many books none is left. The same library always comes to the same.
  const many = bytes(large("word ".repeat(200), 20_000));
  assert.ok(many.spaced < 4_000_000, String(many.spaced));
  assert.equal(many.books[0].description, undefined);
  assert.equal(many.text, bytes(large("word ".repeat(200), 20_000)).text);
});

test("friends are told what was changed here, and not once more what the phone told them", () => {
  const told = { print: "a", at: 100, refused: false };
  const now = (print: string, adoptedAt: number, shared: number) => ({ print, adoptedAt, shared });
  // A browser that never told anything tells once, unless another device did after the library was saved.
  assert.equal(whatToTell(null, now("a", 90, 0)), "tell");
  assert.equal(whatToTell(null, now("a", 90, 95)), "noted");
  assert.equal(whatToTell(told, now("a", 90, 100)), "nothing");
  // The phone saved at 200 and told friends at 210.
  assert.equal(whatToTell(told, now("b", 200, 210)), "noted");
  // A loan moved since, or just before: the phone may not have known, and then it is told once more.
  const later = { print: "b", adoptedAt: 1_000_000, shared: 1_001_000 };
  assert.equal(whatToTell(told, { ...later, lentAt: 800_000 }), "noted");
  for (const lentAt of [990_000, 1_000_999, 1_300_000]) assert.equal(whatToTell(told, { ...later, lentAt }), "tell");
  // It saved, and has not told anybody yet.
  assert.equal(whatToTell(told, now("b", 200, 100)), "tell");
  // Something was saved from here.
  assert.equal(whatToTell(told, now("b", 0, 210)), "tell");
  // The library is the same, and friends were told last by this browser: a loan has reserved a book, or the rules are others.
  assert.equal(whatToTell(told, now("b", 90, 100)), "tell");
  // An older server does not say when. Then it is as it always was.
  assert.equal(whatToTell(told, now("b", 200, 0)), "tell");
  // What was refused is not sent again, what differs from it is.
  assert.equal(whatToTell({ ...told, refused: true }, now("a", 0, 100)), "nothing");
  assert.equal(whatToTell({ ...told, refused: true }, now("b", 0, 100)), "tell");

  for (const refused of [false, true]) assert.deepEqual(readTold(writeTold({ print: "0af", at: 12, refused })), { print: "0af", at: 12, refused });
  const text = libraryText(libraryEnvelope(vault, ANNA, 1));
  for (const other of [null, "", text, "0af", "0af x", "0af 1 refused it"]) assert.equal(readTold(other), null);
  // Until now the whole library stood there as a text. The same one is not told once more, another one is, whatever the times say.
  assert.equal(whatToTell(toldBefore(text, text, "a"), now("a", 90, 95)), "nothing");
  assert.equal(whatToTell(toldBefore("{}", text, "a"), now("a", 90, 95)), "tell");
  assert.equal(toldBefore(null, text, "a"), null);
});

test("a star is not a whole shelf for friends either", () => {
  const books = Array.from({ length: 300 }, (_, i) => book({ id: i + 1, title: `Book ${i}`, description: "word ".repeat(150) }));
  const handout = (books: Vault["books"]) => publishable(libraryEnvelope({ ...emptyVault(), books }, ANNA, MOMENT));
  const [before, after] = [handout(books), handout(books.map((each) => (each.id === 7 ? { ...each, rating: 4 } : each)))];
  const patch = between(shelfOf(before), shelfOf(after), SHELF_LISTS)!;
  assert.deepEqual([Object.keys(patch.set), patch.set.books.length, patch.gone, patch.rest], [["books"], 1, {}, {}]);
  assert.ok(JSON.stringify(patch).length < 1_500);
  assert.ok(after.text.length > 200_000);
});
