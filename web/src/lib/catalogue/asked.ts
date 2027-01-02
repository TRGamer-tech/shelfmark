// What the browser says of its reader when it asks the site for books, and for whom an answer may be kept.

/** "de-CH,de;q=0.9" names Switzerland, and so does "de-CH". Empty when no country is named. */
export function countryOf(language: string | null | undefined): string {
  const match = /^[a-zA-Z]{2,3}-([a-zA-Z]{2})\b/.exec((language ?? "").trim());
  return match ? match[1].toLowerCase() : "";
}

/** Only two letters are passed on to the catalogues, whatever was sent. */
export function cleanLang(lang: string | null): string {
  const match = /^[a-zA-Z]{2}/.exec((lang ?? "").trim());
  return match ? match[0].toLowerCase() : "en";
}

/**
 * The country of the reader, for the one catalogue that has a shop in each. The pages say it in the address of what
 * they ask ("country=ch", or nothing behind it). Then one address has one answer, whoever asks, and it can be [shared].
 * From a page that does not say it yet it is read from the languages of the browser, and the answer is for that browser.
 */
export function askedCountry(url: URL, acceptLanguage: string | null): { country: string; shared: boolean } {
  const named = url.searchParams.get("country");
  if (named === null) return { country: countryOf(acceptLanguage), shared: false };
  return { country: /^[a-zA-Z]{2}$/.test(named) ? named.toLowerCase() : "", shared: true };
}

/**
 * How long an answer is kept: [own] seconds in the browser that asked, and [everybody] seconds on the way to all of them
 * where it is the same for all. Asking seven catalogues takes seconds, and the next reader who looks up the same book
 * should not have to wait for them again. One that is older is still given out while a fresh one is fetched.
 */
export function keptFor(own: number, everybody: number, shared: boolean): { "Cache-Control": string } {
  return { "Cache-Control": `public, max-age=${own}${shared ? `, s-maxage=${everybody}, stale-while-revalidate=${7 * everybody}` : ""}` };
}
