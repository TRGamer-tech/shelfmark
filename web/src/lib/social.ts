// Friends: what comes back from the server (ServerSync.take in the app).

import type { Loan } from "./loans.ts";
import { readLoans } from "./loans.ts";
import type { Envelope, SharedBook, SharedLibrary } from "./model.ts";
import { ENVELOPE_VERSION, TYPE_LIBRARY, makeEnvelope, readEnvelope, sharedLibraryCodec, writeEnvelope } from "./model.ts";
import type { Patch } from "./patches.ts";
import { SHELF_LISTS, applied, holdsAsSaid, readPatch } from "./patches.ts";
import { theirCover } from "./theirCovers.ts";

export interface ServerFriend {
  id: string;
  name: string;
  /** This friend came by my code: they typed it in, and I was not asked. False for a friend whose code I typed in. */
  joined: boolean;
  /** Since when we are friends, in milliseconds. Zero from a server that does not say. */
  since: number;
}

export interface ServerLibrary {
  owner: string;
  at: number;
  payload: unknown;
  /** In place of the payload: what changed in the shelf since the time it was named with, the oldest first, and how many books there are after that. */
  patches?: Patch[];
  holds?: unknown;
}

/** Somebody the reader has blocked, with the name they had then, and since when. */
export interface BlockedPerson {
  id: string;
  name: string;
  at: number;
}

export interface SyncAnswer {
  id: string;
  code: string;
  name: string;
  time: number;
  friends: ServerFriend[];
  libraries: ServerLibrary[];
  /** Every loan the reader is part of and has not put away, the newest question first. */
  loans: Loan[];
  blocked: BlockedPerson[];
  /** How many reports are waiting, for whoever runs the server. Null for everybody else: they are not told that there is such a thing. */
  reports: number | null;
  /** Nothing is new since the answer whose [tag] was named. There is nothing else in this one. */
  same: boolean;
  /** A mark of this very answer, to be named the next time. Empty from a server that has none. */
  tag: string;
  /** The revision the reader's own library has there. Null from a server that does not say. */
  vault: number | null;
  /** When the part of it that friends see was published last, by whichever device. Zero when never, or when nobody says. */
  shared: number;
  /** What the server can do (SAVES_IN_PARTS in lib/patches.ts). Zero from one that does not say. */
  schema: number;
}

/** So many shelves of friends come at once. Whoever gets as many asks again for the rest. */
export const SHELVES_AT_ONCE = 20;

export interface FriendLibrary {
  owner: string;
  at: number;
  library: SharedLibrary;
}

function isObject(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

/** What changed in a shelf, if that is how it came. What cannot be read fits nothing, and then all of it is asked for. */
function changesIn({ patches, holds }: Record<string, unknown>): Pick<ServerLibrary, "patches" | "holds"> {
  if (!Array.isArray(patches)) return {};
  const read = patches.map(readPatch);
  return { patches: read.filter((patch) => patch !== null), holds: read.includes(null) ? null : holds };
}

/** Reads the answer of shelfmark_sync, whatever shape it arrives in. */
export function readSyncAnswer(raw: unknown): SyncAnswer {
  const source = isObject(raw) ? raw : {};
  const text = (value: unknown) => (typeof value === "string" ? value : "");
  const number = (value: unknown) => (typeof value === "number" ? value : 0);
  const items = (value: unknown) => (Array.isArray(value) ? value.filter(isObject) : []);
  return {
    id: text(source.id),
    code: text(source.code),
    name: text(source.name),
    time: number(source.time),
    friends: items(source.friends).map((f) => ({ id: text(f.id), name: text(f.name), joined: f.joined === true, since: number(f.since) })),
    libraries: items(source.libraries).map((l) => ({ owner: text(l.owner), at: number(l.at), payload: l.payload, ...changesIn(l) })),
    // "messages" is a leftover of the mailbox borrow requests used to travel through. It is always empty.
    loans: readLoans(source.loans),
    blocked: items(source.blocked).map((p) => ({ id: text(p.id), name: text(p.name), at: number(p.at) })),
    reports: typeof source.reports === "number" && source.reports >= 0 ? source.reports : null,
    same: source.same === true,
    tag: text(source.tag),
    vault: typeof source.vault === "number" ? source.vault : null,
    shared: number(source.shared),
    schema: number(source.schema),
  };
}

function envelopeOf(payload: unknown): Envelope | null {
  const envelope = readEnvelope(payload);
  // A file from a newer version may mean something this website does not understand.
  if (!envelope || envelope.v > ENVELOPE_VERSION) return null;
  return envelope;
}

/**
 * The days of somebody else's reading, 1696 to 2243. What a friend publishes is checked by nobody before it comes
 * here, and a day no calendar knows would close the page that shows it. The app draws the same line.
 */
const dayFrom = (day: number | null) => (day !== null && Math.abs(day) <= 100_000 ? day : null);

function withKnownDays(book: SharedBook): SharedBook {
  const [startedOn, finishedOn] = [dayFrom(book.startedOn), dayFrom(book.finishedOn)];
  return startedOn === book.startedOn && finishedOn === book.finishedOn ? book : { ...book, startedOn, finishedOn };
}

/** A picture from anywhere would tell a friend who looks at their shelf (lib/theirCovers.ts). */
function withSafeCover(book: SharedBook): SharedBook {
  const coverUrl = theirCover(book.coverUrl);
  return coverUrl === book.coverUrl ? book : { ...book, coverUrl };
}

/** The libraries that really are what the server says: a library counts only for the friend it came from. */
export function acceptLibraries(libraries: ServerLibrary[], me: string): FriendLibrary[] {
  const out: FriendLibrary[] = [];
  for (const entry of libraries) {
    const library = envelopeOf(entry.payload)?.library;
    if (!library) continue;
    if (library.ownerId !== entry.owner || library.ownerId === me) continue;
    out.push({ owner: entry.owner, at: entry.at, library: { ...library, books: library.books.map((book) => withSafeCover(withKnownDays(book))) } });
  }
  return out;
}

/**
 * The shelf of a friend with what changed in it put onto the one that is [here]. Null when it does not come out with
 * as many books as the server says it has: then all of it has to be asked for.
 */
export function withChanges(here: FriendLibrary | undefined, { owner, at, patches, holds }: ServerLibrary): FriendLibrary | null {
  if (!here || !patches) return null;
  const tree = patches.reduce(applied, sharedLibraryCodec.write(here.library));
  if (!holdsAsSaid(tree, holds, SHELF_LISTS)) return null;
  return acceptLibraries([{ owner, at, payload: { ...keptForm(here.library), library: tree } }], "")[0] ?? null;
}

/** The document a friend's shelf is kept as, the same as it came in. */
export function keptForm(library: SharedLibrary): Record<string, unknown> {
  return writeEnvelope(makeEnvelope(TYPE_LIBRARY, { library }));
}

type KeptText = { owner: string; at: number; text: string };

function readKept({ owner, at, text }: KeptText, me: string): FriendLibrary | null {
  try {
    return acceptLibraries([{ owner, at, payload: JSON.parse(text) as unknown }], me)[0] ?? null;
  } catch {
    return null;
  }
}

/** How a text begins that this website wrote of the shelf of [owner] ([keptForm]). One that does is a shelf of theirs, in a format that is known here. */
function beginningOf(owner: string): string | null {
  const text = JSON.stringify(keptForm({ ownerId: owner, ownerName: "", createdAt: 0, includesStatus: false, includesRatings: false, books: [] }));
  const id = `"ownerId":${JSON.stringify(owner)},`;
  return text.includes(id) ? text.slice(0, text.indexOf(id) + id.length) : null;
}

/** A shelf that is a text until somebody looks into it. */
class KeptLibrary implements FriendLibrary {
  readonly owner: string;
  at: number;
  private text: string;
  private readonly me: string;
  private opened: SharedLibrary | null = null;

  constructor({ owner, at, text }: KeptText, me: string) {
    this.owner = owner;
    this.at = at;
    this.text = text;
    this.me = me;
  }

  get library(): SharedLibrary {
    if (!this.opened) {
      const read = readKept({ owner: this.owner, at: this.at, text: this.text }, this.me);
      // A text that was spoiled after all: no time of its own means that the next look at the server asks for all of it.
      if (!read) this.at = 0;
      this.opened = read?.library ?? { ownerId: this.owner, ownerName: "", createdAt: 0, includesStatus: false, includesRatings: false, books: [] };
      this.text = "";
    }
    return this.opened;
  }
}

/**
 * The shelves of friends as this browser kept them from an earlier visit. To ask the server what is new, only their time is
 * needed, and most visits look at none of them. So a shelf is read when somebody looks into it: on its page, for the number of
 * its books, or for a book on loan. What was not written by this website as it is now is read at once, as far as it can be.
 */
export function keptLibraries(shelves: readonly KeptText[], me: string): FriendLibrary[] {
  return shelves.flatMap((shelf) => {
    const beginning = beginningOf(shelf.owner);
    if (beginning && shelf.owner !== me && shelf.text.startsWith(beginning)) return [new KeptLibrary(shelf, me)];
    return readKept(shelf, me) ?? [];
  });
}

/** "ABCDEFGHJK" reads better as "ABCDE-FGHJK". */
export function displayCode(code: string): string {
  return code.match(/.{1,5}/g)?.join("-") ?? "";
}
