// A book as an online catalogue describes it, before it becomes part of the library
// (data/remote/RemoteBook.kt).

import type { Book, BookFormat } from "../model.ts";
import { newBook } from "../model.ts";

export interface RemoteBook {
  title: string;
  subtitle: string;
  authors: string[];
  isbn: string;
  publisher: string;
  year: string;
  pageCount: number;
  description: string;
  coverUrl: string;
  language: string;
  format: BookFormat;
  source: string;
  /** Meant for adults, says at least one catalogue, or the book itself (adult.ts). */
  adult: boolean;
}

/** Some catalogues write an umlaut as one sign and some as two, the letter and its dots. On the shelf it is one, or the same book would be another one. */
const composed = (text: string) => text.normalize("NFC");

export function remoteBook(fields: Partial<RemoteBook> & { title: string }): RemoteBook {
  const book: RemoteBook = {
    subtitle: "",
    authors: [],
    isbn: "",
    publisher: "",
    year: "",
    pageCount: 0,
    description: "",
    coverUrl: "",
    language: "",
    format: "UNKNOWN",
    source: "",
    adult: false,
    ...fields,
  };
  return {
    ...book,
    title: composed(book.title),
    subtitle: composed(book.subtitle),
    authors: book.authors.map(composed),
    publisher: composed(book.publisher),
    description: composed(book.description),
  };
}

export function authorLine(book: RemoteBook): string {
  return book.authors.join(", ");
}

/** No book has more pages. A catalogue that says so has the ISBN in that place, or a price. */
const MOST_PAGES = 99_999;

export function toBook(book: RemoteBook): Book {
  return newBook({
    title: book.title,
    subtitle: book.subtitle,
    authors: authorLine(book),
    isbn: book.isbn,
    publisher: book.publisher,
    publishedYear: book.year,
    language: book.language,
    pageCount: book.pageCount > 0 && book.pageCount <= MOST_PAGES ? Math.trunc(book.pageCount) : 0,
    format: book.format,
    description: book.description,
    coverUrl: book.coverUrl,
  });
}

const blank = (text: string) => text.trim() === "";

/** Fills every blank field of [book] with the value from [other]. */
export function fillFrom(book: RemoteBook, other: RemoteBook): RemoteBook {
  return {
    ...book,
    title: blank(book.title) ? other.title : book.title,
    subtitle: blank(book.subtitle) ? other.subtitle : book.subtitle,
    authors: book.authors.length === 0 ? other.authors : book.authors,
    isbn: blank(book.isbn) ? other.isbn : book.isbn,
    publisher: blank(book.publisher) ? other.publisher : book.publisher,
    year: blank(book.year) ? other.year : book.year,
    pageCount: book.pageCount > 0 ? book.pageCount : other.pageCount,
    description: blank(book.description) ? other.description : book.description,
    coverUrl: blank(book.coverUrl) ? other.coverUrl : book.coverUrl,
    language: blank(book.language) ? other.language : book.language,
    format: book.format !== "UNKNOWN" ? book.format : other.format,
    adult: book.adult || other.adult,
  };
}

/**
 * The same with what another edition of this book says: its binding and its pages are its own. Whoever has the audiobook
 * of a printed book has no 206 pages, and the printed one does not last 206 minutes.
 */
export function fillFromEdition(book: RemoteBook, other: RemoteBook): RemoteBook {
  if (book.isbn !== "" && book.isbn === other.isbn) return fillFrom(book, other);
  if (other.format === "AUDIOBOOK" || book.format === "AUDIOBOOK") return fillFrom(book, { ...other, format: "UNKNOWN", pageCount: 0 });
  return fillFrom(book, other.format === "EBOOK" ? { ...other, format: "UNKNOWN" } : other);
}

export const isLetterOrDigit = (c: string) => /[\p{L}\p{Nd}]/u.test(c);

/** Lower case letters and digits only, for telling whether two records mean the same book. A letter with its mark is one letter, in however many signs it was written. */
export function normalise(text: string): string {
  return composed(text).toLowerCase().replace(/[^\p{L}\p{Nd}]+/gu, "");
}

const YEAR_REGEX = /\b(1[0-9]{3}|20[0-9]{2})\b/;

export function extractYear(text: string): string {
  return YEAR_REGEX.exec(text)?.[0] ?? "";
}

/** Maps the free text binding descriptions catalogues use (English and German) to a format. */
export function parseFormat(text: string): BookFormat {
  const t = text.toLowerCase();
  const any = (words: string[]) => words.some((word) => t.includes(word));
  if (t.trim() === "") return "UNKNOWN";
  if (any(["audio", "hörbuch", "hoerbuch", " cd", "mp3"])) return "AUDIOBOOK";
  if (any(["ebook", "e-book", "kindle", "epub", "electronic", "digital"])) return "EBOOK";
  if (any(["hardcover", "hardback", "hbk", "gebunden", "leinen", "hard cover", "library binding", "pappband", "fester einband", "festeinband", "geb.", "gb.", "pp.", "ln."])) return "HARDCOVER";
  if (any(["paperback", "taschenbuch", "softcover", "broschiert", "kartoniert", "mass market", "pocket", "trade paper", "broschur", "kart.", "brosch", "pbk"])) return "PAPERBACK";
  return "UNKNOWN";
}

/** What begins like a tag: a letter stands right behind the sign. "I <3 this book" has none. */
const TAG = /<!--[\s\S]*?-->|<\/?[a-zA-Z][^<>]*>/g;

/** A sign that is written by its number or by its name. */
const ENTITY = /&(?:#(\d{1,7})|#[xX]([0-9a-fA-F]{1,6})|([a-zA-Z]{2,8}));/g;

const NAMED_SIGNS: Record<string, string> = {
  amp: "&", lt: "<", gt: ">", quot: '"', apos: "'", nbsp: " ", shy: "", hellip: "\u2026", ndash: "\u2013", mdash: "\u2014",
  lsquo: "\u2018", rsquo: "\u2019", sbquo: "\u201A", ldquo: "\u201C", rdquo: "\u201D", bdquo: "\u201E", laquo: "\u00AB", raquo: "\u00BB",
  szlig: "\u00DF", aelig: "\u00E6", AElig: "\u00C6", oslash: "\u00F8", Oslash: "\u00D8", euro: "\u20AC", copy: "\u00A9", reg: "\u00AE", trade: "\u2122", middot: "\u00B7", bull: "\u2022",
};

/** What stands over or under a letter whose name ends like this: "uuml", "eacute". */
const OVER_A_LETTER: Record<string, string> = { uml: "\u0308", acute: "\u0301", grave: "\u0300", circ: "\u0302", tilde: "\u0303", ring: "\u030A", cedil: "\u0327", caron: "\u030C" };

function signOf(entity: string, number: string | undefined, hex: string | undefined, name: string | undefined): string {
  if (name === undefined) {
    const code = number !== undefined ? Number(number) : parseInt(hex ?? "", 16);
    return code >= 32 && code <= 0x10ffff && !(code >= 0xd800 && code <= 0xdfff) ? String.fromCodePoint(code) : " ";
  }
  if (Object.hasOwn(NAMED_SIGNS, name)) return NAMED_SIGNS[name];
  const mark = name.slice(1);
  return Object.hasOwn(OVER_A_LETTER, mark) ? composed(name[0] + OVER_A_LETTER[mark]) : entity;
}

/** Blurbs and reviews sometimes arrive as HTML. Keeps the paragraphs, drops the markup, and leaves what only looks like it. */
export function stripHtml(text: string): string {
  if (!text.includes("<") && !text.includes("&")) return text.trim();
  return text
    .replace(/<br\s*\/?>/gi, "\n")
    .replace(/<\/p>/gi, "\n\n")
    .replace(TAG, "")
    .replace(ENTITY, signOf)
    .replace(/\n{3,}/g, "\n\n")
    .trim();
}

/** Splits what the user typed into plain words, dropping everything a query language could trip over. */
export function searchWords(query: string): string[] {
  return Array.from(query)
    .map((c) => (isLetterOrDigit(c) ? c : " "))
    .join("")
    .split(" ")
    .filter((word) => word.trim() !== "");
}
