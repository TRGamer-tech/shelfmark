// Asks every catalogue at once and merges the answers, so a book missing from one (or a
// catalogue that is down) does not leave the user empty handed (data/remote/BookLookup.kt).
//
// Once the first catalogue has found something the others get a little more time to add
// their part. That keeps a lookup quick even when one catalogue is having a slow day.

import type { RemoteBook } from "./remoteBook.ts";
import { authorLine, fillFrom, fillFromEdition, normalise, searchWords } from "./remoteBook.ts";
import type { BookSource } from "./source.ts";

/** Thrown only when every catalogue failed. */
export class CataloguesFailed extends Error {
  constructor(cause?: unknown) {
    super("All catalogues failed");
    this.name = "CataloguesFailed";
    this.cause = cause;
  }
}

export interface LookupOptions {
  timeoutMs?: number;
  /** Extra time for the others after the first hit, when one book is looked up by ISBN. */
  graceMs?: number;
}

/** What a search brought. Books for adults are only among them if they are wanted, otherwise [hidden] says how many were left out. */
export interface Found {
  books: RemoteBook[];
  hidden: number;
  /** Whether every catalogue that was asked has answered. One that was down or slow may have known more. */
  complete: boolean;
}

type Outcome<T> = { ok: true; value: T } | { ok: false; error: unknown };

/** Whether a book is for adults when this is what its editions say. One odd edition among many says nothing about the others. */
const enough = (marks: boolean[]) => marks.includes(true) && marks.filter((mark) => mark).length * 4 >= marks.length;

/**
 * Round-robin over the catalogues. Records with the same title and first author are
 * treated as the same book and merged, so the list shows each book once.
 */
export function merge(perSource: RemoteBook[][]): RemoteBook[] {
  const merged = new Map<string, RemoteBook>();
  const marks = new Map<string, boolean[]>();
  const longest = perSource.reduce((max, list) => Math.max(max, list.length), 0);
  for (let i = 0; i < longest; i++) {
    for (const list of perSource) {
      const book = list[i];
      if (!book) continue;
      const key = normalise(book.title) + "|" + normalise(book.authors[0] ?? "");
      const known = merged.get(key);
      merged.set(key, known ? fillFromEdition(known, book) : book);
      marks.set(key, [...(marks.get(key) ?? []), book.adult]);
    }
  }
  return Array.from(merged, ([key, book]) => ({ ...book, adult: enough(marks.get(key) ?? []) }));
}

/** How a title goes on that says which volume it is: " 2. Gefährliche Liebe", ", Bd. 2". */
const VOLUME = /^[\s.,:;([-]*(?:(?:bd|band|vol|volume|teil|buch|book|part|no|nr)\b\.?\s*)?#?\d/i;

/** "Die Tribute von Panem 2. Gefährliche Liebe" says more than "Die Tribute von Panem": all three volumes are called that. */
const saysWhichVolume = (title: string, other: string) => other.length > title.length && other.toLowerCase().startsWith(title.toLowerCase()) && VOLUME.test(other.slice(title.length));

/**
 * The catalogues do not know every edition equally well. A book is for adults as well when others of its author whose
 * title begins the same are, "Fifty Shades of Grey - Die Trilogie" for instance, and when most of what was found of the
 * author is. Where an author is missing, the title has to be long enough to stand for itself.
 */
export function sameForAll(books: RemoteBook[]): RemoteBook[] {
  const works = books.map((book) => ({ adult: book.adult, title: normalise(book.title), author: signature(book.authors[0] ?? "") }));
  if (!works.some((work) => work.adult)) return books;
  type Work = (typeof works)[number];
  const begins = (one: string, other: string, letters: number) => other.length >= letters && one.startsWith(other);
  const same = (one: Work, other: Work) =>
    one.author === "" || other.author === ""
      ? begins(one.title, other.title, 12) || begins(other.title, one.title, 12)
      : one.author === other.author && (begins(one.title, other.title, 5) || begins(other.title, one.title, 5));
  return books.map((book, index) => {
    const work = works[index];
    if (work.adult) return book;
    const theirs = work.author === "" ? [] : works.filter((other) => other.author === work.author);
    const adults = theirs.filter((other) => other.adult).length;
    const most = adults >= 2 && adults * 2 >= theirs.length;
    return most || enough(works.filter((other) => same(work, other)).map((other) => other.adult)) ? { ...book, adult: true } : book;
  });
}

/** An author as every catalogue writes them: "Anaïs Nin", "Anais Nin" and "Nin, Anaïs" are the same. */
function signature(author: string): string {
  const words = author.normalize("NFD").replace(/\p{M}/gu, "").toLowerCase().match(/[\p{L}\d]+/gu) ?? [];
  // Initials are written together or apart: "E.L. James", "E. L. James", "EL James".
  const initials = words.filter((word) => word.length <= 2).join("");
  const names = words.filter((word) => word.length > 2).sort();
  return [initials, ...names].join(" ").trim();
}

/**
 * Puts the books that best fit what was typed first. Library catalogues like to answer
 * "der vorleser" with study guides about it, the novel itself should win.
 */
export function rank(query: string, books: RemoteBook[]): RemoteBook[] {
  const words = searchWords(query)
    .map(normalise)
    .filter((word) => word !== "");
  if (words.length === 0) return books;
  const score = (book: RemoteBook): number => {
    const title = normalise(book.title);
    const people = normalise(authorLine(book));
    const inTitle = words.filter((w) => title.includes(w)).length;
    const inPeople = words.filter((w) => !title.includes(w) && people.includes(w)).length;
    let points = ((inTitle + inPeople) / words.length) * 10;
    // Every query word accounted for by the title alone, and little else in the title.
    const titleWords = words.filter((w) => title.includes(w)).reduce((sum, w) => sum + w.length, 0);
    if (title !== "") points += (4.0 * titleWords) / Math.max(title.length, titleWords);
    if (book.coverUrl.trim() !== "") points += 1.0;
    if (book.isbn.trim() !== "") points += 0.5;
    if (book.authors.length > 0) points += 0.5;
    return points;
  };
  return books
    .map((book, index) => ({ book, index, points: score(book) }))
    .sort((a, b) => b.points - a.points || a.index - b.index)
    .map((entry) => entry.book);
}

export class BookLookup {
  private sources: BookSource[];
  private timeoutMs: number;
  private graceMs: number;

  constructor(sources: BookSource[], options: LookupOptions = {}) {
    this.sources = sources;
    this.timeoutMs = options.timeoutMs ?? 12_000;
    this.graceMs = options.graceMs ?? 3_500;
  }

  /** The books for everybody that fit [query]. */
  async search(query: string, limit = 20, lang = "en", partial = false): Promise<RemoteBook[]> {
    return (await this.find(query, limit, lang, partial, false)).books;
  }

  /** With [adults] the books that are meant for them are among the others (adult.ts). */
  async find(query: string, limit: number, lang: string, partial: boolean, adults: boolean): Promise<Found> {
    const trimmed = query.trim();
    if (trimmed === "") return { books: [], hidden: 0, complete: true };
    const asked = partial ? this.sources.filter((s) => s.suggests) : this.sources;
    // Suggestions have to feel instant. A search the user asked for may take its time to be complete.
    const grace = partial ? this.graceMs / 2 : this.graceMs * 2;
    const { values: perSource, complete } = await this.askAll<RemoteBook[]>(
      asked,
      grace,
      (value) => value === null || value.length === 0,
      (source, signal) => source.search(trimmed, limit, lang, partial, signal),
    );
    const found = rank(trimmed, sameForAll(merge(perSource.map((list) => list ?? []))));
    const books = adults ? found : found.filter((book) => !book.adult);
    return { books: books.slice(0, limit), hidden: found.length - books.length, complete };
  }

  /** One book, whoever it is meant for: [RemoteBook.adult] says so, and whoever asks has to look at it. */
  async byIsbn(isbn: string, lang = "en"): Promise<RemoteBook | null> {
    return (await this.one(isbn, lang)).book;
  }

  /** The same, and whether every catalogue has answered. */
  async one(isbn: string, lang = "en"): Promise<{ book: RemoteBook | null; complete: boolean }> {
    const { values: answers, complete } = await this.askAll<RemoteBook | null>(
      this.sources,
      this.graceMs,
      (value) => value === null,
      (source, signal) => source.byIsbn(isbn, lang, signal),
    );
    const found = answers.filter((book): book is RemoteBook => book !== null);
    if (found.length === 0) return { book: null, complete };
    // The first catalogue that knows the book sets the base, the others fill the gaps. What only knows another edition of it
    // comes last, and says nothing about binding, pages and year.
    const others = found.filter((book) => book.isbn !== isbn).map((book): RemoteBook => ({ ...book, publisher: "", year: "", pageCount: 0, format: "UNKNOWN" }));
    const known = [...found.filter((book) => book.isbn === isbn), ...others];
    const merged = known.slice(1).reduce((acc, other) => fillFrom(acc, other), known[0]);
    // The number is the one on the book in the hand, whatever else the catalogues know it by.
    return { book: { ...merged, title: known.find((book) => saysWhichVolume(merged.title, book.title))?.title ?? merged.title, isbn }, complete };
  }

  private askAll<T>(
    asked: BookSource[],
    grace: number,
    isEmpty: (value: T | null) => boolean,
    block: (source: BookSource, signal: AbortSignal) => Promise<T>,
  ): Promise<{ values: (T | null)[]; complete: boolean }> {
    return new Promise((resolve, reject) => {
      const outcomes: (Outcome<T> | null)[] = asked.map(() => null);
      const controllers = asked.map(() => new AbortController());
      const timers: ReturnType<typeof setTimeout>[] = [];
      let open = asked.length;
      let deadline: ReturnType<typeof setTimeout> | null = null;
      let finished = false;

      const finish = () => {
        if (finished) return;
        finished = true;
        timers.forEach(clearTimeout);
        if (deadline) clearTimeout(deadline);
        // Whoever is still on the way is not waited for any longer.
        controllers.forEach((controller) => controller.abort());
        const answered = outcomes.filter((o): o is Outcome<T> => o !== null);
        if (answered.length > 0 && answered.every((o) => !o.ok)) {
          const first = answered.find((o) => !o.ok);
          reject(new CataloguesFailed(first && !first.ok ? first.error : undefined));
          return;
        }
        resolve({ values: outcomes.map((o) => (o && o.ok ? o.value : null)), complete: outcomes.every((o) => o !== null && o.ok) });
      };

      if (open === 0) {
        finish();
        return;
      }

      asked.forEach((source, index) => {
        const settle = (outcome: Outcome<T>) => {
          if (finished || outcomes[index] !== null) return;
          outcomes[index] = outcome;
          open--;
          if (deadline === null && outcome.ok && !isEmpty(outcome.value)) {
            deadline = setTimeout(finish, grace);
          }
          if (open === 0) finish();
        };
        // A timeout of one catalogue must not hold up the others.
        timers.push(
          setTimeout(() => {
            controllers[index].abort();
            settle({ ok: false, error: new Error("timeout") });
          }, this.timeoutMs),
        );
        let call: Promise<T>;
        try {
          call = block(source, controllers[index].signal);
        } catch (error) {
          call = Promise.reject(error);
        }
        call.then(
          (value) => settle({ ok: true, value }),
          (error) => settle({ ok: false, error }),
        );
      });
    });
  }
}
