// The catalogues the website asks, wired to the network. Used by the route handlers.

import { CoverFinder, networkCoverNumber, networkProbe } from "./coverFinder.ts";
import { googleBooks } from "./googleBooks.ts";
import { networkFetcher } from "./http.ts";
import { dnb, iTunes, k10plus, lobid, swisscovery } from "./libraryCatalogues.ts";
import { BookLookup } from "./lookup.ts";
import { openLibrary } from "./openLibrary.ts";
import type { BookSource } from "./source.ts";

export { askedCountry, cleanLang, countryOf, keptFor } from "./asked.ts";

function sources(country: string): BookSource[] {
  const http = networkFetcher();
  // Ordered by how much a hit is worth: full records with covers first,
  // then the library catalogues that fill in what those do not know.
  return [
    openLibrary(http),
    googleBooks(http, () => process.env.GOOGLE_BOOKS_API_KEY ?? ""),
    iTunes(http, () => country),
    lobid(http),
    dnb(http),
    k10plus(http),
    swisscovery(http),
  ];
}

/**
 * [country] is the two letter code of the reader's country, for the Apple Books store
 * to look in. Empty leaves the choice to Apple.
 */
export function makeLookup(country = ""): BookLookup {
  return new BookLookup(sources(country));
}

/** How many catalogues one search asks. The front page says this number, so it is counted here and not written there. */
export function catalogueCount(): number {
  return sources("").length;
}

export function makeCoverFinder(country = ""): CoverFinder {
  return new CoverFinder(makeLookup(country), networkProbe, networkCoverNumber);
}
