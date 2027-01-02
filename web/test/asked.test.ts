// What the routes of the site say about how long an answer may be kept, and the headers of everything else.

import assert from "node:assert/strict";
import { test } from "node:test";
import { askedCountry, cleanLang, countryOf, keptFor } from "../src/lib/catalogue/index.ts";
import config from "../next.config.ts";

test("an answer is kept for everybody only where the address says for which country it is", () => {
  const asked = (address: string, languages: string | null = "de-CH,de;q=0.9") => askedCountry(new URL(address, "https://shelf.test"), languages);
  assert.deepEqual(asked("/api/books/search?q=dune&country=at"), { country: "at", shared: true });
  // The browser names no country, or something that is none.
  assert.deepEqual(asked("/api/books/search?q=dune&country="), { country: "", shared: true });
  assert.deepEqual(asked("/api/books/search?q=dune&country=../x"), { country: "", shared: true });
  // A page from before the country was part of the address: two readers would get one answer.
  assert.deepEqual(asked("/api/books/search?q=dune"), { country: "ch", shared: false });
  assert.deepEqual(asked("/api/books/search?q=dune", null), { country: "", shared: false });
  assert.equal(keptFor(300, 3600, false)["Cache-Control"], "public, max-age=300");
  assert.equal(keptFor(300, 3600, true)["Cache-Control"], "public, max-age=300, s-maxage=3600, stale-while-revalidate=25200");
  assert.deepEqual([countryOf("de-CH"), countryOf("en"), countryOf(undefined), cleanLang("de-CH"), cleanLang(null)], ["ch", "", "", "de", "en"]);
});

test("pictures and letters are not asked for again on every visit, and every answer is kept safe", async () => {
  const rules = await config.headers!();
  const sentWith = (path: string) => {
    const sent = new Map<string, string>();
    for (const { source, headers } of rules) if (path.startsWith(source.replace(":path*", ""))) for (const { key, value } of headers) sent.set(key, value);
    return sent;
  };
  assert.match(sentWith("/shelf/wall.webp").get("Cache-Control")!, /max-age=86400, stale-while-revalidate=/);
  assert.match(sentWith("/library/candle.webp").get("Cache-Control")!, /max-age=86400, stale-while-revalidate=/);
  assert.match(sentWith("/fonts/lato_bold.ttf").get("Cache-Control")!, /max-age=31536000/);
  for (const path of ["/", "/login", "/book", "/shelf/wall.webp", "/api/books/search"]) {
    const sent = sentWith(path);
    assert.equal(sent.get("X-Content-Type-Options"), "nosniff");
    assert.equal(sent.get("X-Frame-Options"), "SAMEORIGIN");
    assert.equal(sent.get("Content-Security-Policy"), "object-src 'none'; base-uri 'none'; form-action 'self'; frame-ancestors 'self'");
    assert.equal(sent.get("Referrer-Policy"), "strict-origin-when-cross-origin");
    assert.match(sent.get("Permissions-Policy")!, /camera=\(\)/);
  }
  // The pages say themselves how long they may be kept, and so do the answers of the routes.
  for (const path of ["/", "/friends/library", "/api/books/search"]) assert.equal(sentWith(path).has("Cache-Control"), false);
});
