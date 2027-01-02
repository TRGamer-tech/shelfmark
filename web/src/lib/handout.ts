// The shelf for friends, made anew after every save. What friends get is said in lib/share.ts. This only sees to it that
// not all of it is made again: one star changes one book of thousands, so every book keeps what it was made into, as a
// document and as a text, and the shelf is put together from that.
//
// What comes out is what `publishable` makes of the whole library, sign by sign. That matters: the browser remembers the
// fingerprint of the text, and for another text everything would be sent to friends once more.

import type { Book, BookShelf, Envelope, Shelf, SharedBook, Vault } from "./model.ts";
import { prefsOf, writeEnvelope } from "./model.ts";
import type { Tree } from "./patches.ts";
import { textOfEntry } from "./patches.ts";
import type { Handout } from "./share.ts";
import { SHARE_MOST, SHORTER_BLURBS, handoutOf, libraryEnvelope, publishable, shelfOf, withShorterBlurbs } from "./share.ts";

/** A book as friends get it. */
interface Piece {
  book: SharedBook;
  /** The same as it is written. */
  entry: Tree;
  /** As a text it is at least so long. */
  least: number;
  /** How many bytes the text has, once they were counted. */
  bytes?: number;
}

/** What a book was made into, and what besides the book itself that depended on. */
interface Made {
  around: string;
  /** When that was looked at last. */
  turn: number;
  /** With its blurb as it is, and then with each of the shorter ones. Null for a book that friends do not see. */
  pieces: (Piece | null)[];
}

const NO_BOOKS = '"books":[]';
const ASCII = /^[\x00-\x7f]*$/;
const encoder = new TextEncoder();
const bytesIn = (text: string) => (ASCII.test(text) ? text.length : encoder.encode(text).length);

function piecesOf(envelope: Envelope): Piece[] {
  const entries = (writeEnvelope(envelope).library as Tree).books as Tree[];
  return envelope.library!.books.map((book, index) => ({ book, entry: entries[index], least: leastOf(entries[index]) }));
}

/** The names and words of an entry with what JSON writes around them. Its text is never shorter than that, and a shelf that is far too large is told without writing it. */
function leastOf(entry: Tree): number {
  let long = 0;
  for (const [name, value] of Object.entries(entry)) long += name.length + 4 + (typeof value === "string" ? value.length + 1 : 0);
  return long;
}

const textOfPiece = ({ entry }: Piece): string => textOfEntry(entry)!;

/** Whether the server takes that many bytes: what [around] the books is written, the books, and a comma between them. */
function fits(around: string, pieces: Piece[]): boolean {
  if (pieces.reduce((sum, { least }) => sum + least, 0) > SHARE_MOST) return false;
  const commas = Math.max(0, pieces.length - 1);
  // No sign takes more than three bytes for each place it has in a text. Most libraries need not be counted.
  if (pieces.reduce((sum, piece) => sum + textOfPiece(piece).length, around.length + commas) * 3 <= SHARE_MOST) return true;
  return pieces.reduce((sum, piece) => sum + (piece.bytes ??= bytesIn(textOfPiece(piece))), bytesIn(around) + commas) <= SHARE_MOST;
}

/** Of one library, which changes from one time to the next. */
export class Handouts {
  private readonly made = new WeakMap<Book, Made>();
  private links: BookShelf[] | null = null;
  private shelves: Shelf[] | null = null;
  private asked = "";
  private turn = 0;
  private opened = false;
  private places = new Map<number, BookShelf[]>();
  private names = new Map<number, string>();

  of(vault: Vault, ownerId: string, held: ReadonlySet<number>): Handout {
    // Most visits only look. To keep what every book is made into takes a little longer than to make all of them, so it begins with the first change.
    if (!this.opened) {
      this.opened = true;
      return publishable(libraryEnvelope(vault, ownerId, 0, held));
    }
    const frame = libraryEnvelope({ ...vault, books: [], links: [] }, ownerId, 0, held);
    const empty = handoutOf(frame);
    const at = empty.text.indexOf(NO_BOOKS);
    if (at < 0 || empty.text.includes(NO_BOOKS, at + 1)) return publishable(libraryEnvelope(vault, ownerId, 0, held));
    this.lookAround(vault, held);
    for (let level = 0; ; level++) {
      const all = vault.books.map((book) => this.madeOf(book, vault, held).pieces);
      const missing = vault.books.filter((_, index) => all[index][level] === undefined);
      if (level === 0) this.make(missing, vault, ownerId, held);
      else this.shorten(missing, level, frame);
      const pieces = all.map((each) => each[level]).filter((piece) => piece !== null);
      if (level < SHORTER_BLURBS.length && !fits(empty.text, pieces)) continue;
      return {
        tree: { ...empty.tree, library: { ...shelfOf(empty), books: pieces.map(({ entry }) => entry) } },
        text: `${empty.text.slice(0, at)}"books":[${pieces.map(textOfPiece).join(",")}]${empty.text.slice(at + NO_BOOKS.length)}`,
      };
    }
  }

  /** What is the same for all books, and the lists they stand on. As long as nothing of it changes, no book has to be asked about it. */
  private lookAround(vault: Vault, held: ReadonlySet<number>): void {
    const { shareStatus, shareRatings } = prefsOf(vault);
    const asked = `${shareStatus} ${shareRatings} ${Array.from(held).sort((a, b) => a - b).join(",")}`;
    if (this.links === vault.links && this.shelves === vault.shelves && this.asked === asked) return;
    [this.links, this.shelves, this.asked] = [vault.links, vault.shelves, asked];
    this.turn++;
    this.names = new Map(vault.shelves.map((shelf) => [shelf.id, shelf.name]));
    this.places = new Map();
    for (const link of vault.links) {
      const places = this.places.get(link.bookId);
      if (places) places.push(link);
      else this.places.set(link.bookId, [link]);
    }
  }

  private madeOf(book: Book, vault: Vault, held: ReadonlySet<number>): Made {
    let made = this.made.get(book);
    if (made?.turn === this.turn) return made;
    const { shareStatus, shareRatings } = prefsOf(vault);
    const places = this.places.get(book.id);
    const around = `${shareStatus} ${shareRatings} ${held.has(book.id)} ${places ? JSON.stringify(places.map((link) => this.names.get(link.shelfId) ?? null)) : ""}`;
    if (made?.around !== around) this.made.set(book, (made = { around, turn: this.turn, pieces: [] }));
    made!.turn = this.turn;
    return made!;
  }

  /** Makes [books] for friends. After the first change that is all of them, later the few that changed. */
  private make(books: Book[], vault: Vault, ownerId: string, held: ReadonlySet<number>): void {
    if (books.length === 0) return;
    // What comes out is told apart by the ids. Should two books have the same one, each is made by itself.
    if (books.length > 1 && new Set(books.map(({ id }) => id)).size < books.length) {
      for (const book of books) this.make([book], vault, ownerId, held);
      return;
    }
    const links = books.length < 100 ? books.flatMap(({ id }) => this.places.get(id) ?? []) : vault.links;
    const envelope = libraryEnvelope({ ...vault, books, links }, ownerId, 0, held);
    const pieces = new Map(piecesOf(envelope).map((piece) => [piece.book.id, piece]));
    for (const book of books) this.made.get(book)!.pieces[0] = pieces.get(book.id) ?? null;
  }

  /** The same with shorter blurbs, by what was made with the longer ones. One that is short enough stays as it is, and with it the book. */
  private shorten(books: Book[], level: number, frame: Envelope): void {
    const all = books.map((book) => this.made.get(book)!.pieces);
    const seen = all.filter((pieces) => pieces[0] !== null);
    const withBooks = (shared: SharedBook[]): Envelope => ({ ...frame, library: { ...frame.library!, books: shared } });
    const plain = seen.map((pieces) => pieces[0]!.book);
    const shorter = withShorterBlurbs(withBooks(plain), SHORTER_BLURBS[level - 1]).library!.books;
    const fresh = piecesOf(withBooks(shorter.filter((book, index) => book !== plain[index])));
    for (const pieces of all) pieces[level] = pieces[level - 1];
    let next = 0;
    seen.forEach((pieces, index) => {
      if (shorter[index] !== plain[index]) pieces[level] = fresh[next++];
    });
  }
}
