// What friends get of a library (ShareCodec in data/share/SharePayloads.kt).

import type { Book, BookShelf, Envelope, Shelf, SharedBook, SharedLibrary, Vault } from "./model.ts";
import { TYPE_LIBRARY, makeEnvelope, prefsOf, sharedBookCodec, writeEnvelope } from "./model.ts";
import { availableToLend } from "./rules.ts";
import { javaHash } from "./shelf.ts";
import { cut } from "./text.ts";

const NONE: ReadonlySet<number> = new Set();

/**
 * Builds the snapshot friends receive. Private details are only included when the owner
 * opted in. [held] are the books a loan has reserved for a friend or in a friend's hands
 * (lib/loans.ts): nobody else can ask for those now.
 */
export function buildLibrary(
  ownerId: string,
  ownerName: string,
  books: Book[],
  shelves: Shelf[],
  links: BookShelf[],
  includeStatus: boolean,
  includeRatings: boolean,
  now: number,
  held: ReadonlySet<number> = NONE,
): SharedLibrary {
  const shelfNames = new Map(shelves.map((shelf) => [shelf.id, shelf.name]));
  const shelvesByBook = new Map<number, string[]>();
  for (const link of links) {
    const name = shelfNames.get(link.shelfId);
    const names = shelvesByBook.get(link.bookId) ?? [];
    if (name !== undefined) names.push(name);
    shelvesByBook.set(link.bookId, names);
  }
  const shared = books
    // Without status sharing the snapshot is "who owns what": no wish, and nothing that belongs to somebody else.
    .filter((book) => includeStatus || (book.ownership === "OWNED" && book.status !== "WISHLIST"))
    .map(
      (book): SharedBook => ({
        ...sharedBookCodec.read({}),
        id: book.id,
        title: book.title,
        authors: book.authors,
        isbn: book.isbn,
        coverUrl: book.coverUrl,
        pages: book.pageCount,
        format: book.format,
        description: book.description,
        // A book that was moved to the wishlist may still say that it is owned. Nobody has it, so nobody owns it.
        ownership: book.ownership === "OWNED" && book.status === "WISHLIST" ? "NOT_OWNED" : book.ownership,
        available: availableToLend(book) && !held.has(book.id),
        status: includeStatus ? book.status : null,
        shelves: includeStatus ? (shelvesByBook.get(book.id) ?? []) : [],
        rating: includeRatings ? book.rating : 0,
        spice: includeRatings ? book.spice : 0,
        review: includeRatings ? book.review : "",
        startedOn: includeRatings ? book.startedOn : null,
        // The last day of a book that is being read again belongs to an earlier reading.
        finishedOn: includeRatings && book.status !== "READING" ? book.finishedOn : null,
      }),
    );
  return { ownerId, ownerName, createdAt: now, includesStatus: includeStatus, includesRatings: includeRatings, books: shared };
}

/** The envelope that is published for friends, built from the library and its sharing settings. */
export function libraryEnvelope(vault: Vault, ownerId: string, now: number, held: ReadonlySet<number> = NONE): Envelope {
  const prefs = prefsOf(vault);
  return makeEnvelope(TYPE_LIBRARY, {
    library: buildLibrary(ownerId, prefs.profileName, vault.books, vault.shelves, vault.links, prefs.shareStatus, prefs.shareRatings, now, held),
  });
}

/** The library as a text that is the same for the same library: the time it was built is left out. */
export function libraryText(envelope: Envelope): string {
  const stable: Envelope = { ...envelope, library: envelope.library ? { ...envelope.library, createdAt: 0 } : null };
  return JSON.stringify(writeEnvelope(stable));
}

/**
 * Two libraries with the same fingerprint are the same library. It is a hash and not the text itself: the
 * browser remembers it, and every title, every review and every date a reader shares has no business lying there.
 */
export async function fingerprintOf(text: string): Promise<string> {
  // A site that is served without https has no hash of this kind. Then a plain one has to do.
  if (!globalThis.crypto?.subtle) return `${text.length}.${javaHash(text)}`;
  const hash = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return Array.from(new Uint8Array(hash), (byte) => byte.toString(16).padStart(2, "0")).join("");
}

/**
 * The server takes four million bytes of a library and refuses more (shelfmark_publish in supabase/schema.sql).
 * It counts them with a blank after every colon and comma, which are left out here, so this stays below it.
 */
const SHARE_MOST = 3_700_000;

/** So much of every blurb is left where all of them would make the shelf too large. A thousand signs are plenty to know what a book is about. */
const SHORTER_BLURBS = [1_000, 300, 0];

function bytesOf(text: string): number {
  // No sign takes more than three bytes for each place it has in the text. Most libraries need not be counted.
  return text.length * 3 <= SHARE_MOST ? text.length : new TextEncoder().encode(text).length;
}

function withShorterBlurbs(envelope: Envelope, most: number): Envelope {
  const { library } = envelope;
  if (!library) return envelope;
  const books = library.books.map((book) => (book.description.length <= most ? book : { ...book, description: most === 0 ? "" : `${cut(book.description, most).trimEnd()}\u2026` }));
  return { ...envelope, library: { ...library, books } };
}

/** The library as it is published, with its text: as it is where the server takes it, else with shorter blurbs. */
export function publishable(envelope: Envelope): { envelope: Envelope; text: string } {
  let sent = { envelope, text: libraryText(envelope) };
  for (const most of SHORTER_BLURBS) {
    if (bytesOf(sent.text) <= SHARE_MOST) break;
    const shorter = withShorterBlurbs(envelope, most);
    sent = { envelope: shorter, text: libraryText(shorter) };
  }
  return sent;
}

// ---- what friends were told ----

/** What this browser knows of the library friends have. */
export interface Told {
  /** The fingerprint of what was published last. */
  print: string;
  /** The revision of the own library it was made of. */
  revision: number;
  /** Something was saved from here since, and friends were not told yet. */
  owes: boolean;
  /** The server did not take it. The same one is not sent a second time. */
  refused: boolean;
}

export function writeTold({ print, revision, owes, refused }: Told): string {
  return [print, revision, ...(owes ? ["owes"] : []), ...(refused ? ["refused"] : [])].join(" ");
}

/** Reads what [writeTold] wrote. Until version 2.0.2 the whole library stood there as a text, which is read as nothing. */
export function readTold(text: string | null): Told | null {
  const match = /^(\S{1,80}) (\d+)( owes)?( refused)?$/.exec(text ?? "");
  return match ? { print: match[1], revision: Number(match[2]), owes: match[3] !== undefined, refused: match[4] !== undefined } : null;
}

/**
 * What to do about a library whose fingerprint is [print], made of [revision] of the own library.
 *
 * - "nothing": friends have it already, or the server refused this very one.
 * - "noted": the own library moved on since friends were told something, and not from here. Then whoever saved it,
 *   the phone for instance, has told them. Publishing the same once more would only make every friend load the
 *   whole shelf a second time.
 * - "tell": everything else. Something was changed here, or a loan has reserved a book.
 */
export function whatToTell(told: Told | null, print: string, revision: number): "nothing" | "noted" | "tell" {
  if (!told) return "tell";
  if (told.print === print) return "nothing";
  return !told.owes && revision > told.revision ? "noted" : "tell";
}
