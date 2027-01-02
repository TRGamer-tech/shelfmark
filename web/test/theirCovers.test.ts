// Which pictures of other people's books are fetched, and which are drawn (lib/theirCovers.ts). The app is held against the same addresses.

import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { readLoan } from "../src/lib/loans.ts";
import type { SharedBook } from "../src/lib/model.ts";
import { TYPE_LIBRARY, makeEnvelope, writeEnvelope } from "../src/lib/model.ts";
import { acceptLibraries } from "../src/lib/social.ts";
import { theirCover } from "../src/lib/theirCovers.ts";

const cases = JSON.parse(readFileSync(new URL("./fixtures/their-covers.json", import.meta.url), "utf8")) as { server: string; shown: string[]; drawn: string[] };

test("covers of other people come from the catalogues, from the lists of other apps and from our own storage", () => {
  for (const address of cases.shown) assert.equal(theirCover(address, cases.server), address.trim(), address);
});

test("any other address of a friend is not fetched: it would tell them who looks, when and from where", () => {
  for (const address of cases.drawn) assert.equal(theirCover(address, cases.server), "", address);
  // A site without a server of its own has no storage either.
  assert.equal(theirCover(cases.shown.find((address) => address.startsWith(cases.server))!, undefined), "");
});

test("the shelf of a friend and the loans with them are read that way", () => {
  const [honest, pixel] = ["https://covers.openlibrary.org/b/id/1-L.jpg", "https://example.org/pixel.png"];
  const shared = (id: number, coverUrl: string): SharedBook => ({ id, title: "Dune", authors: "", isbn: "", coverUrl, pages: 0, format: "UNKNOWN", description: "", ownership: "OWNED", available: true, status: null, shelves: [], rating: 0, spice: 0, review: "", startedOn: null, finishedOn: null });
  const library = { ownerId: "ben", ownerName: "Ben", createdAt: 1, includesStatus: false, includesRatings: false, books: [shared(1, honest), shared(2, pixel)] };
  const [friend] = acceptLibraries([{ owner: "ben", at: 1, payload: writeEnvelope(makeEnvelope(TYPE_LIBRARY, { library })) }], "anna");
  assert.deepEqual(friend.library.books.map((book) => book.coverUrl), [honest, ""]);
  const loan = (coverUrl: string) => readLoan({ id: "l", role: "lender", state: "asked", peer: "ben", peerName: "Ben", bookId: 1, book: { title: "Dune", coverUrl }, askedAt: 1, updatedAt: 1 });
  assert.deepEqual([loan(honest)?.book.coverUrl, loan(pixel)?.book.coverUrl], [honest, ""]);
});
