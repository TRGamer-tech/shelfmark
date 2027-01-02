// Looks one book up by its ISBN in every catalogue and merges what they know. Of a book that is
// meant for adults it says only that there is one, unless such books are asked for.

import { askedCountry, cleanLang, keptFor, makeLookup } from "@/lib/catalogue/index";
import { CataloguesFailed } from "@/lib/catalogue/lookup";
import * as Isbn from "@/lib/isbn";

export const maxDuration = 30;

export async function GET(request: Request, context: { params: Promise<{ isbn: string }> }): Promise<Response> {
  const { isbn: raw } = await context.params;
  const isbn = Isbn.to13(raw);
  if (!isbn) return Response.json({ book: null, error: "not_an_isbn" }, { status: 400 });
  const url = new URL(request.url);
  try {
    const { country, shared } = askedCountry(url, request.headers.get("accept-language"));
    const lookup = makeLookup(country);
    const { book, complete } = await lookup.one(isbn, cleanLang(url.searchParams.get("lang")));
    if (!book) return Response.json({ book: null, error: "not_found" }, { status: 404 });
    // What is missing because a catalogue was down or slow is not missing for everybody who asks within the day.
    const headers = keptFor(3600, 86_400, shared && complete);
    if (book.adult && url.searchParams.get("adults") !== "1") return Response.json({ book: null, hidden: 1 }, { headers });
    return Response.json({ book }, { headers });
  } catch (error) {
    if (error instanceof CataloguesFailed) return Response.json({ book: null, error: "catalogues_unreachable" }, { status: 502 });
    return Response.json({ book: null, error: "failed" }, { status: 500 });
  }
}
