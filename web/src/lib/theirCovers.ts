// The pictures on the shelves of other people, and on the loans with them. Their address is whatever a friend wrote into the
// form of a book. A browser that fetches a picture tells the server it lies on that somebody is looking, when, and from where.
// So one of somebody else's is fetched only from places where no friend can watch for that: the catalogues covers are found in,
// the shops and sites whose addresses stand in the lists of other apps, and the storage of this site. For any other address
// the drawn cover stands there. One's own books show whatever the reader chose (coverAddressOf in lib/shelf.ts).
//
// The places are the same as in the app, line by line (data/share/TheirCovers.kt), and both sides are held against the same
// addresses (test/fixtures/their-covers.json).

import { COVER_BUCKET } from "./supabase/covers.ts";
import { serverConfig } from "./supabase/config.ts";

const PLACES: readonly RegExp[] = [
  // Open Library sends whoever asks for a picture it does not have on to any address behind "default=". Only "false" is none.
  /^https?:\/\/covers\.openlibrary\.org\/b\/[a-z]+\/[\w-]+\.jpg(\?default=false)?$/i,
  // Google Books, in every country, and the servers its older addresses name.
  /^https?:\/\/(bks\d+\.)?books\.google\.(com|[a-z]{2}|com?\.[a-z]{2})\/books(\/[a-z/]*)?\?[^#\s]*$/i,
  /^https?:\/\/books\.googleusercontent\.com\/books\/[a-z/]+\?[^#\s]*$/i,
  // Apple Books.
  /^https?:\/\/[\w-]+\.mzstatic\.com\/\S*$/i,
  // The German National Library.
  /^https?:\/\/portal\.dnb\.de\/opac\/mvb\/cover(\.htm)?\?isbn=[\dX-]+(&size=[a-z])?$/i,
  // What the lists of other apps and sites have in them: Goodreads, Amazon, LibraryThing, Hardcover, StoryGraph.
  /^https?:\/\/[\w-]+\.gr-assets\.com\/\S*$/i,
  /^https?:\/\/[\w-]+\.(media|ssl-images)-amazon\.com\/\S*$/i,
  /^https?:\/\/(pics\.cdn|covers)\.librarything\.com\/\S*$/i,
  /^https?:\/\/assets\.hardcover\.app\/\S*$/i,
  /^https?:\/\/cdn\.thestorygraph\.com\/\S*$/i,
];

/** The address of a cover on a book of somebody else, or nothing where it is to be drawn. [server] is where the covers lie that readers upload. */
export function theirCover(address: string, server: string | undefined = serverConfig()?.url): string {
  const url = address.trim();
  const folder = `${server}/storage/v1/object/public/${COVER_BUCKET}/`;
  const ours = server !== undefined && url.startsWith(folder) && /^[\w-]+\/[\w-]+\.\w+$/.test(url.slice(folder.length));
  return ours || PLACES.some((place) => place.test(url)) ? url : "";
}
