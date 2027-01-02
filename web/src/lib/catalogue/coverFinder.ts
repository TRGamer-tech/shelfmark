// Collects cover pictures for a book from every place that might have one: what the
// catalogues returned, cover services that answer by ISBN, and a title search
// (data/remote/CoverFinder.kt).

import { USER_AGENT, throughGateway } from "./http.ts";
import { asObject, int } from "./json.ts";
import type { BookLookup } from "./lookup.ts";
import { normalise } from "./remoteBook.ts";

/** Answers whether an address really serves a picture (and not a "no cover" page). */
export type ImageProbe = (url: string) => Promise<boolean>;

export const networkProbe: ImageProbe = async (url) => {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 8_000);
  try {
    const response = await fetch(throughGateway(url), { headers: { "User-Agent": USER_AGENT }, signal: controller.signal, cache: "no-store" });
    const type = response.headers.get("content-type") ?? "";
    const length = Number(response.headers.get("content-length") ?? NaN);
    await response.body?.cancel().catch(() => undefined);
    // Placeholders for "no cover" are tiny, a real cover is at least a few kilobytes.
    return response.ok && type.startsWith("image") && (Number.isNaN(length) || length > 1_500);
  } catch {
    return false;
  } finally {
    clearTimeout(timer);
  }
};

/** Cover services that answer directly by ISBN, and say "not found" honestly when they have none. */
export function isbnAddresses(isbn: string): string[] {
  return [`https://covers.openlibrary.org/b/isbn/${isbn}-L.jpg?default=false`, `https://portal.dnb.de/opac/mvb/cover?isbn=${isbn}`];
}

/** Open Library answers only a hundred addresses like this one in five minutes, and then no more. A shelf of covers found by ISBN stays without them. Those by the number of the picture have no such limit. */
const BY_ISBN = /^https?:\/\/covers\.openlibrary\.org\/b\/isbn\//;
const BY_ID = /^https?:\/\/covers\.openlibrary\.org\/b\/id\//;

/** Asks which picture it is that Open Library has for an ISBN. Null when it has none, or does not say. */
export type CoverNumber = (isbn: string) => Promise<number | null>;

export const networkCoverNumber: CoverNumber = async (isbn) => {
  try {
    const response = await fetch(throughGateway(`https://covers.openlibrary.org/b/isbn/${isbn}.json`), { headers: { "User-Agent": USER_AGENT }, signal: AbortSignal.timeout(8_000), cache: "no-store" });
    return response.ok ? int(asObject(await response.json()), "id") : null;
  } catch {
    return null;
  }
};

function within<T>(promise: Promise<T>, ms: number): Promise<T | null> {
  return new Promise((resolve) => {
    const timer = setTimeout(() => resolve(null), ms);
    promise.then(
      (value) => {
        clearTimeout(timer);
        resolve(value);
      },
      () => {
        clearTimeout(timer);
        resolve(null);
      },
    );
  });
}

export class CoverFinder {
  private lookup: BookLookup;
  private probe: ImageProbe;
  private numberOf: CoverNumber;

  constructor(lookup: BookLookup, probe: ImageProbe, numberOf: CoverNumber = async () => null) {
    this.lookup = lookup;
    this.probe = probe;
    this.numberOf = numberOf;
  }

  /** All covers found, best guesses first, without duplicates. What is taken without asking is the first one, so that is an address that lasts. For a book that is meant for adults there are none unless [adults] are wanted. */
  async candidates(title: string, authors: string, isbn: string, lang = "en", adults = false): Promise<string[]> {
    const byIsbn =
      isbn.trim() === ""
        ? Promise.resolve<string[]>([])
        : Promise.all(
            isbnAddresses(isbn).map(async (url) =>
              (await this.probe(url).catch(() => false)) ? url : null,
            ),
          ).then((urls) => urls.filter((url): url is string => url !== null));
    const fromLookup = isbn.trim() === "" ? Promise.resolve(null) : within(this.lookup.byIsbn(isbn, lang), 10_000);
    const fromSearch = (async () => {
      if (title.trim() === "") return [];
      const query = (title + " " + authors.split(",")[0]).trim();
      const wanted = normalise(title);
      const found = (await within(this.lookup.find(query, 12, lang, false, adults), 12_000))?.books ?? [];
      return (
        found
          // Only books that are plausibly the same one, a cover of a different book is worse than none.
          .filter((book) => {
            if (book.coverUrl.trim() === "") return false;
            const t = normalise(book.title);
            return t === wanted || t.startsWith(wanted) || wanted.startsWith(t);
          })
          .map((book) => book.coverUrl)
      );
    })();
    const [a, b, c] = await Promise.all([byIsbn, fromLookup, fromSearch]);
    if (b?.adult && !adults) return [];
    const known = b && BY_ID.test(b.coverUrl) ? b.coverUrl : null;
    const limited = a.filter((url) => BY_ISBN.test(url));
    // The catalogue did not answer in time, but the picture is there: it has a number of its own.
    const number = known === null && limited.length > 0 ? await this.numberOf(isbn) : null;
    const lasting = known ?? (number !== null && number > 0 ? `https://covers.openlibrary.org/b/id/${number}-L.jpg` : null);
    const exact = a.filter((url) => !BY_ISBN.test(url));
    const all = [...(lasting ? [lasting] : []), ...exact, ...(b ? [b.coverUrl] : []), ...c];
    // Better one that may be missing now and then than none. It stands last, for whoever picks it by hand.
    return Array.from(new Set([...all, ...limited].filter((url) => url.trim() !== "")));
  }

  async best(title: string, authors: string, isbn: string, lang = "en", adults = false): Promise<string | null> {
    return (await this.candidates(title, authors, isbn, lang, adults))[0] ?? null;
  }
}
