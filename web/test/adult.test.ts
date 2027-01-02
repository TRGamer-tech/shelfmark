// Which books are meant for adults (lib/catalogue/adult.ts). The app is held against the same cases.

import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import type { Clues } from "../src/lib/catalogue/adult.ts";
import * as rule from "../src/lib/catalogue/adult.ts";
import { adultTerms, isAdult } from "../src/lib/catalogue/adult.ts";
import { CoverFinder } from "../src/lib/catalogue/coverFinder.ts";
import { parseVolumes } from "../src/lib/catalogue/googleBooks.ts";
import { parseITunes, parseLobid } from "../src/lib/catalogue/libraryCatalogues.ts";
import { BookLookup, merge, sameForAll } from "../src/lib/catalogue/lookup.ts";
import { parseMarc } from "../src/lib/catalogue/marcXml.ts";
import { parseData, parseEdition, parseSearch } from "../src/lib/catalogue/openLibrary.ts";
import type { RemoteBook } from "../src/lib/catalogue/remoteBook.ts";
import { fillFrom, remoteBook } from "../src/lib/catalogue/remoteBook.ts";

type Case = Clues & { why: string };

interface Cases {
  /** The expressions themselves, so that the app and the website can not drift apart. */
  expressions: Record<"AGE" | "CLASSIC" | "CERTAIN" | "GENRE" | "ABOUT" | "TITLE" | "BLURB" | "EIGHTEEN_PLUS", string>;
  adults: Case[];
  everybody: Case[];
  editions: { why: string; found: (Pick<RemoteBook, "title" | "authors" | "adult"> & { becomes: boolean })[] }[];
}

const cases = JSON.parse(readFileSync(new URL("./fixtures/adult-cases.json", import.meta.url), "utf8")) as Cases;

test("the expressions are those the app has", () => {
  for (const [name, source] of Object.entries(cases.expressions)) assert.equal(rule[name as keyof Cases["expressions"]].source, source, name);
});

test("a book is for adults when a catalogue, its title or its blurb says so, and never because it is about the subject", () => {
  for (const book of cases.adults) assert.equal(isAdult(book), true, `${book.title}: ${book.why}`);
  for (const book of cases.everybody) assert.equal(isAdult(book), false, `${book.title}: ${book.why}`);
  assert.ok(cases.adults.length >= 20 && cases.everybody.length >= 12);
});

test("one word in a crowd says nothing, two do", () => {
  const crowd = Array.from({ length: 11 }, (_, i) => `Word ${i}`);
  assert.equal(adultTerms(["Erotik", ...crowd]), true);
  assert.equal(adultTerms(["Erotik", ...crowd, "One more"]), false);
  assert.equal(adultTerms(["Erotik", "Erotische Geschichten", ...crowd, "One more"]), true);
  assert.equal(adultTerms([]), false);
});

test("every catalogue passes on what it knows", () => {
  const google = (info: object) => parseVolumes(JSON.stringify({ items: [{ volumeInfo: { title: "Nights", ...info } }] }))[0].adult;
  assert.deepEqual([google({}), google({ maturityRating: "NOT_MATURE" }), google({ maturityRating: "MATURE" }), google({ categories: ["Fiction / Erotica / General"] }), google({ description: "<b>Adults only</b>" })], [false, false, true, true, true]);
  const open = (work: object) => parseSearch(JSON.stringify({ docs: [{ title: "Nights", ...work }] }))[0].adult;
  assert.deepEqual([open({}), open({ subject: ["Night"] }), open({ subject: ["Erotic fiction"] })], [false, false, true]);
  assert.equal(parseData(JSON.stringify({ "ISBN:1": { title: "Nights", subjects: [{ name: "Erotic stories" }] } }), "1")?.adult, true);
  assert.equal(parseEdition({ title: "Nights", subjects: ["Fiction, erotica"] }, "1")?.adult, true);
  const apple = (book: object) => parseITunes(JSON.stringify({ results: [{ trackName: "Nights", ...book }] }))[0].adult;
  assert.deepEqual([apple({ genres: ["Romance", "Books"] }), apple({ genres: ["Erotica", "Books"] }), apple({ description: "Contains explicit content." })], [false, true, true]);
  assert.equal(parseLobid(JSON.stringify({ member: [{ title: "Nights", otherTitleInformation: ["Erotische Geschichten"] }] }))[0].adult, true);
  const marc = (fields: string) => parseMarc(`<r><record><datafield tag="245"><subfield code="a">Nights</subfield></datafield>${fields}</record></r>`, "dnb")[0].adult;
  const field = (tag: string, text: string) => `<datafield tag="${tag}"><subfield code="a">${text}</subfield></datafield>`;
  assert.deepEqual([marc(""), marc(field("653", "Erotik")), marc(field("655", "Erotische Literatur")), marc(field("520", "Nur für Erwachsene."))], [false, true, true, true]);
  // A subject heading says what a book is about, and that is no reason.
  assert.equal(marc(field("650", "Erotik") + field("689", "Erotik")), false);
});

test("what one catalogue knows holds for the book the others found", () => {
  const known = remoteBook({ title: "Nights", adult: true });
  const unknown = remoteBook({ title: "Nights", isbn: "9783257229530" });
  assert.equal(fillFrom(unknown, known).adult, true);
  assert.equal(fillFrom(known, unknown).adult, true);
  assert.equal(fillFrom(unknown, unknown).adult, false);
});

test("what one edition of a book is, the others are", () => {
  for (const { why, found } of cases.editions) {
    const books = found.map(({ title, authors, adult }) => remoteBook({ title, authors, adult }));
    assert.deepEqual(sameForAll(books).map((book) => book.adult), found.map((book) => book.becomes), why);
  }
});

test("one odd edition does not decide for a book that several catalogues know", () => {
  const editions = (marks: boolean[]) => merge(marks.map((adult) => [remoteBook({ title: "Traumnovelle", authors: ["Arthur Schnitzler"], adult })]));
  assert.deepEqual(editions([false, false, true, false, false]).map((book) => book.adult), [false]);
  assert.deepEqual(editions([false, true, false, false]).map((book) => book.adult), [true]);
  assert.deepEqual(editions([true]).map((book) => book.adult), [true]);
});

/** A catalogue with one book for everybody and two editions of one for adults, the second of which it does not mark. */
const shelf = {
  name: "test",
  suggests: true,
  search: async () => [
    remoteBook({ title: "Nights in Ghent", authors: ["Ada Moor"], coverUrl: "https://example.org/ghent.jpg" }),
    remoteBook({ title: "Nights", authors: ["Nora Vale"], coverUrl: "https://example.org/nights.jpg", adult: true }),
    remoteBook({ title: "Nights - the whole story", authors: ["Nora Vale"], coverUrl: "https://example.org/whole.jpg" }),
  ],
  byIsbn: async (isbn: string) => (isbn === "9783257229530" ? remoteBook({ title: "Nights", isbn, coverUrl: "https://example.org/nights.jpg", adult: true }) : null),
};

test("a search leaves them out and says how many, unless they are wanted", async () => {
  const lookup = new BookLookup([shelf]);
  const everybody = await lookup.find("nights", 20, "en", false, false);
  assert.deepEqual([everybody.books.map((book) => book.title), everybody.hidden], [["Nights in Ghent"], 2]);
  assert.deepEqual((await lookup.search("nights")).map((book) => book.title), ["Nights in Ghent"]);
  const all = await lookup.find("nights", 20, "en", false, true);
  assert.deepEqual([all.books.length, all.hidden], [3, 0]);
  // They are counted before the list is cut, and they do not take the place of others.
  assert.deepEqual(await lookup.find("nights", 1, "en", false, false), { books: everybody.books, hidden: 2, complete: true });
  assert.deepEqual(await lookup.find("  ", 20, "en", false, false), { books: [], hidden: 0, complete: true });
  // One book is always said to be there: whoever asks looks at what it is.
  assert.equal((await lookup.byIsbn("9783257229530"))?.adult, true);
});

test("a book for adults gets no cover, unless they are wanted", async () => {
  const finder = new CoverFinder(new BookLookup([shelf]), async () => true);
  assert.deepEqual(await finder.candidates("Nights", "Nora Vale", "9783257229530"), []);
  assert.equal(await finder.best("Nights", "Nora Vale", ""), "https://example.org/ghent.jpg");
  const all = await finder.candidates("Nights", "Nora Vale", "9783257229530", "en", true);
  assert.ok(all.includes("https://example.org/nights.jpg") && all.includes("https://example.org/whole.jpg") && all.some((url) => url.includes("9783257229530")), all.join(" "));
});
