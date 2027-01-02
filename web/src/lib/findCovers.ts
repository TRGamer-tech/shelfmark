// Asking the site's own server for cover pictures of a book (/api/books/covers).

import { countryOf } from "./catalogue/asked.ts";

/**
 * The covers the catalogues have for a book, best first. An empty list when there are none or the search failed,
 * and for a book that is meant for adults unless [adults] are wanted (lib/adults.ts).
 */
export async function findCovers(title: string, authors: string, isbn: string, lang: string, adults: boolean): Promise<string[]> {
  try {
    const query = new URLSearchParams({ title, authors, isbn, lang, country: countryOf(navigator.language), ...(adults ? { adults: "1" } : {}) });
    const response = await fetch(`/api/books/covers?${query}`);
    if (!response.ok) return [];
    const answer = (await response.json()) as { covers?: unknown };
    return Array.isArray(answer.covers) ? answer.covers.filter((c): c is string => typeof c === "string" && /^https?:\/\//.test(c)) : [];
  } catch {
    return [];
  }
}
