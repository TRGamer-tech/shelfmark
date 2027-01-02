// Cover pictures a book could have: from cover services that answer by ISBN, and from
// the catalogues (lib/catalogue/coverFinder.ts).

import { askedCountry, cleanLang, keptFor, makeCoverFinder } from "@/lib/catalogue/index";
import * as Isbn from "@/lib/isbn";

export const maxDuration = 30;

export async function GET(request: Request): Promise<Response> {
  const url = new URL(request.url);
  const title = (url.searchParams.get("title") ?? "").trim().slice(0, 200);
  const authors = (url.searchParams.get("authors") ?? "").trim().slice(0, 200);
  const isbn = Isbn.to13(url.searchParams.get("isbn") ?? "") ?? "";
  if (title === "" && isbn === "") return Response.json({ covers: [] });
  try {
    const { country, shared } = askedCountry(url, request.headers.get("accept-language"));
    const finder = makeCoverFinder(country);
    const covers = await finder.candidates(title, authors, isbn, cleanLang(url.searchParams.get("lang")), url.searchParams.get("adults") === "1");
    // None may also mean that the services were down. That is not handed on to everybody.
    return Response.json({ covers }, { headers: keptFor(3600, 86_400, shared && covers.length > 0) });
  } catch {
    // Nothing found is an answer too. The reader can still upload a picture.
    return Response.json({ covers: [] });
  }
}
