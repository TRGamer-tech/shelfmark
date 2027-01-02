// What differs between two documents, said in parts, and put together again on both sides.

import assert from "node:assert/strict";
import { test } from "node:test";
import type { Vault } from "../src/lib/model.ts";
import { emptyVault, newLink, prefsOf, readVault, writeVault } from "../src/lib/model.ts";
import { deleteBook, modifyBook, setPrefs } from "../src/lib/mutations.ts";
import type { Tree } from "../src/lib/patches.ts";
import { SHELF_LISTS, VAULT_LISTS, applied, between, holds, holdsAsSaid, isLight, readPatch, saysTheSame } from "../src/lib/patches.ts";
import { vaultCodec } from "../src/lib/model.ts";
import { book, sample, serverHolds, serverPatched, session } from "./helpers.ts";

const vault = readVault(JSON.parse(sample("vault.json")));
const between_ = (before: Vault, after: Vault) => between(writeVault(before), writeVault(after), VAULT_LISTS)!;

test("the lists are those of the library", () => {
  const lists = vaultCodec.fields.filter(({ type }) => typeof type === "object" && "list" in type).map(({ key }) => key);
  assert.deepEqual(Array.from(VAULT_LISTS).sort(), lists.sort());
});

test("a star is one book and nothing else", () => {
  const patch = between_(vault, modifyBook(3, (b) => ({ ...b, rating: 5 }), 9)(vault));
  assert.deepEqual([Object.keys(patch.set), patch.set.books.length, patch.gone, patch.rest], [["books"], 1, {}, {}]);
  assert.deepEqual(between_(vault, vault), { set: {}, gone: {}, rest: {} });
  // The same library read a second time says the same, though nothing in it is the same object.
  assert.deepEqual(between_(vault, readVault(JSON.parse(sample("vault.json")))), { set: {}, gone: {}, rest: {} });
});

test("what has no id goes as a whole, and what is no list as well", () => {
  const linked = { ...vault, links: [...vault.links, newLink(3, vault.shelves[0].id)] };
  assert.deepEqual(between_(vault, linked), { set: {}, gone: {}, rest: { links: writeVault(linked).links } });
  assert.deepEqual(Object.keys(between_(vault, setPrefs({ profileName: "Anna B." })(vault)).rest), ["prefs"]);
  // A list that is empty now is left out of the document by one side and written out by the other.
  const emptied = between_(vault, { ...vault, goals: [], sessions: [] });
  for (const name of ["goals", "sessions"] as const) if (vault[name].length > 0) assert.deepEqual(emptied.gone[name], vault[name].map((each) => each.id));
});

test("what another version of Shelfmark put into the library stays there", () => {
  const before: Tree = { books: [{ id: 1, title: "Emma" }], later: [{ id: 4 }], mark: 7 };
  const after: Tree = { books: [{ id: 1, title: "Emma" }, { id: 2, title: "Dune" }] };
  const patch = between(before, after, VAULT_LISTS)!;
  assert.deepEqual(patch, { set: { books: [{ id: 2, title: "Dune" }] }, gone: {}, rest: {} });
  assert.deepEqual(applied(before, patch), { ...before, ...after });
  // A list this version knows that has no ids, and is there no longer, cannot be said in parts.
  assert.equal(between({ links: [{ bookId: 1 }] }, {}, VAULT_LISTS), null);
});

test("put onto the old document a patch makes the new one, here and on the server, whatever changed", () => {
  let seed = 11;
  const next = (below: number) => (seed = (seed * 16_807) % 2_147_483_647) % below;
  let current = vault;
  for (let step = 0; step < 300; step++) {
    const before = current;
    // A few things at once: a book more, one less, one changed, a session, a link, a setting.
    for (let i = next(4); i >= 0; i--) {
      const some = current.books[next(Math.max(1, current.books.length))];
      if (next(3) === 0 || !some) current = { ...current, books: [...current.books, book({ id: 1000 + step * 10 + i, title: `Book ${step}` })] };
      else if (next(4) === 0) current = deleteBook(some.id)(current);
      else if (next(3) === 0) current = { ...current, sessions: [...current.sessions, session({ id: 5000 + step * 10 + i, bookId: some.id, endPage: next(300) })] };
      else if (next(3) === 0) current = { ...current, links: next(2) === 0 ? [] : [...current.links, newLink(some.id, next(9))] };
      else if (next(4) === 0) current = setPrefs({ ...prefsOf(current), minutesPerPage: 1 + next(9) / 10 })(current);
      else current = modifyBook(some.id, (b) => ({ ...b, currentPage: next(500) }), step)(current);
    }
    const [old, fresh] = [writeVault(before), writeVault(current)];
    const patch = between(old, fresh, VAULT_LISTS)!;
    const sent = JSON.parse(JSON.stringify(patch)) as typeof patch;
    const there = serverPatched(JSON.parse(JSON.stringify(old)), sent.set, sent.gone, sent.rest);
    const here = applied(old, sent);
    assert.ok(saysTheSame(JSON.parse(JSON.stringify(here)), there));
    assert.ok(holdsAsSaid(here, serverHolds(there), VAULT_LISTS));
    assert.ok(holdsAsSaid(fresh, serverHolds(there), VAULT_LISTS));
    // The library comes out as it is here, but for lists without entries.
    assert.deepEqual(readVault(there), { ...readVault(JSON.parse(JSON.stringify(fresh))) });
    // What did not change is still the very same book.
    const read = readVault(here);
    for (const each of read.books) if (!patch.set.books?.some((entry) => (entry as { id: number }).id === each.id)) assert.ok(before.books.includes(each));
  }
});

test("the order of a list is that of the older document, with what is new at its end", () => {
  const entry = (id: number, title = "") => ({ id, title });
  const document: Tree = { books: [entry(1), entry(2), entry(3)] };
  const patch = { set: { books: [entry(4, "d"), entry(2, "b"), entry(1, "a")] }, gone: { books: [1, 3] }, rest: {} };
  const out = [entry(2, "b"), entry(4, "d"), entry(1, "a")];
  assert.deepEqual(applied(document, patch).books, out);
  assert.deepEqual(serverPatched(document, patch.set, patch.gone, patch.rest).books, out);
});

test("how many entries there are is the check that nothing is missing", () => {
  assert.deepEqual(holds({ books: [1, 2], goals: [], other: [1], links: [1] }, VAULT_LISTS), { books: 2, links: 1 });
  assert.equal(holdsAsSaid({ books: [1, 2] }, { books: 2, goals: 0, other: 5 }, VAULT_LISTS), true);
  assert.equal(holdsAsSaid({ books: [1, 2] }, { books: 3 }, VAULT_LISTS), false);
  assert.equal(holdsAsSaid({ books: [1, 2] }, { books: 2, quotes: 1 }, VAULT_LISTS), false);
  assert.equal(holdsAsSaid({ books: [1, 2] }, null, SHELF_LISTS), false);
  for (const nonsense of [null, "x", {}, { set: {}, gone: {} }, { set: { books: 1 }, gone: {}, rest: {} }, { set: {}, gone: [], rest: {} }]) assert.equal(readPatch(nonsense), null);
  assert.deepEqual(readPatch({ set: { books: [] }, gone: {}, rest: {}, more: 1 }), { set: { books: [] }, gone: {}, rest: {} });
});

test("a patch is sent where it is half of the library at most", () => {
  const books = (title: string) => Array.from({ length: 10 }, (_, i) => ({ id: i, title }));
  const whole = { books: books("a long enough title") };
  const of = (count: number) => ({ set: { books: whole.books.slice(0, count) }, gone: {}, rest: {} });
  assert.deepEqual([isLight(of(1), whole), isLight(of(4), whole), isLight(of(6), whole)], [true, true, false]);
  assert.equal(isLight({ set: {}, gone: {}, rest: {} }, { ...emptyVault() } as unknown as Tree), true);
});
