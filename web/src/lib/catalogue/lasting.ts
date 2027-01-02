// Covers that were kept under an address by ISBN. Open Library answers only a hundred of those in five minutes, so on a
// shelf with more of them the rest stays without a cover on every visit. The same picture has an address by its own
// number, which is always answered. New covers are kept under that one (coverFinder.ts), and older ones are moved to it.

import * as Isbn from "../isbn.ts";
import type { HttpFetcher } from "./http.ts";
import { asObject, parseObject, str } from "./json.ts";

const BY_ISBN = /^https?:\/\/covers\.openlibrary\.org\/b\/isbn\/([0-9Xx]{10,13})-[SML]\.jpg/;
const BY_NUMBER = /^https?:\/\/covers\.openlibrary\.org\/b\/id\/\d+-[SML]\.jpg$/;

/** So many books are asked about with one question. */
export const LASTING_AT_ONCE = 50;

/** The ISBN in such an address, or null for any other one. */
export function isbnOfCover(url: string): string | null {
  const match = BY_ISBN.exec(url);
  return match ? Isbn.to13(match[1]) : null;
}

/** The addresses that last, by ISBN, for the books Open Library knows a picture of. */
export async function lastingCovers(http: HttpFetcher, isbns: readonly string[], signal?: AbortSignal): Promise<Record<string, string>> {
  const body = await http(`https://openlibrary.org/api/books?bibkeys=${isbns.map((isbn) => `ISBN:${isbn}`).join(",")}&format=json&jscmd=data`, signal);
  const books = body === null ? null : parseObject(body);
  const found: Record<string, string> = {};
  for (const isbn of isbns) {
    const cover = str(asObject(asObject(books?.[`ISBN:${isbn}`])?.cover), "large") ?? "";
    if (BY_NUMBER.test(cover)) found[isbn] = cover;
  }
  return found;
}

/** Asks the site for them, from the browser. What is not known, or could not be asked, is missing in the answer. */
export async function askForLasting(isbns: readonly string[]): Promise<Record<string, string>> {
  const found: Record<string, string> = {};
  for (let at = 0; at < isbns.length; at += LASTING_AT_ONCE) {
    try {
      const response = await fetch(`/api/books/covers/lasting?isbns=${isbns.slice(at, at + LASTING_AT_ONCE).join(",")}`);
      if (!response.ok) break;
      const { covers } = (await response.json()) as { covers?: unknown };
      for (const [isbn, cover] of Object.entries(asObject(covers) ?? {})) if (typeof cover === "string" && BY_NUMBER.test(cover)) found[isbn] = cover;
    } catch {
      break;
    }
  }
  return found;
}
