// Book search. The catalogues do not allow calls from a browser, so the website asks
// them from here: all of them at once, merged and ranked (lib/catalogue/lookup.ts). Books
// that are meant for adults are left out, and counted, unless they are asked for.

import { askedCountry, cleanLang, keptFor, makeLookup } from "@/lib/catalogue/index";
import { CataloguesFailed } from "@/lib/catalogue/lookup";

export const maxDuration = 30;

export async function GET(request: Request): Promise<Response> {
  const url = new URL(request.url);
  const query = (url.searchParams.get("q") ?? "").trim().slice(0, 200);
  // While the reader is still typing only the quick catalogues are asked.
  const partial = url.searchParams.get("partial") === "1";
  const wanted = Number(url.searchParams.get("limit"));
  const limit = Number.isFinite(wanted) && wanted > 0 ? Math.min(40, Math.floor(wanted)) : partial ? 8 : 30;
  if (query === "") return Response.json({ results: [], hidden: 0 });
  try {
    const { country, shared } = askedCountry(url, request.headers.get("accept-language"));
    const lookup = makeLookup(country);
    const { books, hidden, complete } = await lookup.find(query, limit, cleanLang(url.searchParams.get("lang")), partial, url.searchParams.get("adults") === "1");
    // What a catalogue that was down or slow would have known is missing here. That is not handed on to everybody.
    return Response.json({ results: books, hidden }, { headers: keptFor(300, 3600, shared && complete && books.length > 0) });
  } catch (error) {
    if (error instanceof CataloguesFailed) return Response.json({ results: [], error: "catalogues_unreachable" }, { status: 502 });
    return Response.json({ results: [], error: "failed" }, { status: 500 });
  }
}
