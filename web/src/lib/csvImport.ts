// Lists of books from other apps (data/importer/CsvImporter.kt in the app), and what
// becomes of them in the library (previewImport and importBooks in LibraryRepository.kt).
//
// Goodreads and StoryGraph are recognised by their columns. Anything else is matched
// by column name, so most CSV exports work.

import { extractYear, parseFormat, stripHtml } from "./catalogue/remoteBook.ts";
import { daysInMonth, localNoon, toEpochDay } from "./dates.ts";
import * as Isbn from "./isbn.ts";
import type { Book, BookFormat, ReadingStatus, Shelf, Vault } from "./model.ts";
import { newBook, newLink } from "./model.ts";
import { finishedOnce } from "./rules.ts";
import { BookIndex } from "./sameBook.ts";

// Whether two books are the same is asked of this file by others (the book cart, a friend's shelf).
export { sameBook } from "./sameBook.ts";

// ---- plain CSV reading ----

const blank = (text: string) => text.trim() === "";

function separatorOf(header: string): string {
  let best = ",";
  let most = -1;
  for (const separator of [",", ";", "\t"]) {
    const count = header.split(separator).length - 1;
    if (count > most) {
      best = separator;
      most = count;
    }
  }
  return best;
}

/**
 * Quoted fields, doubled quotes, line breaks inside quotes, any common separator. Empty lines are dropped. A quote
 * sign begins a quoted field only where nothing but blanks stand before it. Anywhere else it is a sign like any
 * other: a title that holds a single one (5" for five inches) would take all rows behind it into itself.
 */
export function parseCsv(text: string): string[][] {
  // The mark some programs put at the very start of a text file. Written as a number: the
  // character itself cannot be seen, and an editor might quietly drop it from this line.
  const content = (text.charCodeAt(0) === 0xfeff ? text.slice(1) : text).replaceAll("\0", "");
  const separator = separatorOf(content.split(/\r\n|\n|\r/, 1)[0] ?? "");
  const rows: string[][] = [];
  let row: string[] = [];
  let field = "";
  let quoted = false;
  const endRow = () => {
    row.push(field);
    field = "";
    if (row.some((value) => !blank(value))) rows.push(row);
    row = [];
  };
  for (let i = 0; i < content.length; i++) {
    const c = content[i];
    if (quoted && c === '"' && content[i + 1] === '"') {
      field += '"';
      i++;
    } else if (c === '"' && (quoted || blank(field))) {
      quoted = !quoted;
    } else if (!quoted && c === separator) {
      row.push(field);
      field = "";
    } else if (!quoted && (c === "\n" || c === "\r")) {
      if (c === "\r" && content[i + 1] === "\n") i++;
      endRow();
    } else {
      field += c;
    }
  }
  endRow();
  return rows;
}

/** A CSV file with a header row. Columns are found by name, whatever their case or order. */
export class CsvTable {
  private readonly titles: string[];
  private readonly header: string[];
  /** The columns somebody asked for and that are there: what the importer made use of. */
  private readonly used = new Set<string>();
  readonly rows: string[][];

  constructor(rows: string[][]) {
    this.titles = (rows[0] ?? []).map((title) => title.trim());
    this.header = this.titles.map((title) => title.toLowerCase());
    this.rows = rows.slice(1);
  }

  has(...names: string[]): boolean {
    let found = false;
    for (const name of names) {
      if (this.header.includes(name)) {
        this.used.add(name);
        found = true;
      }
    }
    return found;
  }

  /** The value of the first of [names] that exists as a column and is not empty in this row. */
  get(row: string[], ...names: string[]): string {
    let found = "";
    for (const name of names) {
      const index = this.header.indexOf(name);
      if (index < 0) continue;
      this.used.add(name);
      const value = (row[index] ?? "").trim();
      if (found === "" && value !== "") found = value;
    }
    return found;
  }

  /** Everything that stands in the columns of these names. Looking at it does not count as making use of them. */
  cells(names: readonly string[]): string[] {
    const indexes = this.header.flatMap((title, index) => (names.includes(title) ? [index] : []));
    return this.rows.flatMap((row) => indexes.map((index) => row[index] ?? ""));
  }

  /** The names of the columns as the file spells them: those that were read, and the rest. */
  columns(): { recognised: string[]; ignored: string[] } {
    const recognised: string[] = [];
    const ignored: string[] = [];
    this.titles.forEach((title, index) => {
      if (title === "") return;
      (this.used.has(this.header[index]) ? recognised : ignored).push(title);
    });
    return { recognised, ignored };
  }
}

// ---- from rows to books ----

/** A book read from a foreign file, with the names of the lists of one's own it should go on. */
export interface PlannedBook {
  book: Book;
  lists: string[];
}

export interface ImportPlan {
  source: string;
  books: PlannedBook[];
  /** The columns of the file that were understood, and those that were not, for the preview. */
  columns: string[];
  ignored: string[];
  /** How many dates stand in the file that nobody could make a day of. The reader is told before the import. */
  unreadDates: number;
}

export const GOODREADS = "Goodreads";
export const STORYGRAPH = "StoryGraph";
export const GENERIC = "CSV";

/** What the importer needs to know about time: the present, and noon of a day as a moment. */
export interface ImportClock {
  now: number;
  noon: (epochDay: number) => number;
}

/** As String.toIntOrNull: whole numbers only, nothing around them. */
function int(text: string): number | null {
  if (!/^[+-]?\d+$/.test(text)) return null;
  const value = Number(text);
  return value >= -2147483648 && value <= 2147483647 ? value : null;
}

/** As String.toFloatOrNull for the numbers a list of books holds. */
function float(text: string): number | null {
  if (!/^[+-]?(\d+\.?\d*|\.\d+)([eE][+-]?\d+)?$/.test(text)) return null;
  const value = Number(text);
  return Number.isFinite(value) ? value : null;
}

const clamp = (value: number, min: number, max: number) => Math.min(max, Math.max(min, value));

/** Maps the many words apps use for a reading state. A book to read that is not owned is a wish. */
export function statusOf(word: string, owned: boolean): ReadingStatus {
  switch (word.trim().toLowerCase()) {
    case "read":
    case "finished":
    case "completed":
    case "done":
    case "gelesen":
    case "beendet":
      return "READ";
    case "currently-reading":
    case "currently reading":
    case "reading":
    case "in progress":
    case "in-progress":
    case "paused":
    case "on hold":
    case "on-hold":
    case "am lesen":
    case "lese ich":
      return "READING";
    case "did-not-finish":
    case "did not finish":
    case "dnf":
    case "gave up":
    case "abandoned":
    case "stopped":
    case "abgebrochen":
      return "ABANDONED";
    case "to-read":
    case "to read":
    case "want to read":
    case "want-to-read":
    case "tbr":
    case "planned":
    case "wishlist":
    case "wunschliste":
      return owned ? "NONE" : "WISHLIST";
    default:
      return "NONE";
  }
}

const SERIES_IN_TITLE = /^(.+?)\s*\((.+?),?\s*#(\d+(?:[.,]\d+)?)\)$/;

/** Splits "Dune (Dune, #1)" into the title, the series and the position in it. */
export function splitSeries(raw: string): { title: string; series: string; position: number } {
  const match = SERIES_IN_TITLE.exec(raw.trim());
  if (!match) return { title: raw.trim(), series: "", position: 0 };
  return { title: match[1].trim(), series: match[2].trim(), position: float(match[3].replace(",", ".")) ?? 0 };
}

function people(text: string): string[] {
  return text
    .split(/[,;&]/)
    .map((name) => name.trim())
    .filter((name) => name !== "");
}

/** Goodreads wraps ISBNs as ="0441172717" so that spreadsheets keep the leading zero. */
function isbn(...candidates: string[]): string {
  for (const candidate of candidates) {
    const bare = (candidate.startsWith("=") ? candidate.slice(1) : candidate).replace(/^"+|"+$/g, "");
    const found = Isbn.to13(bare);
    if (found) return found;
  }
  return "";
}

function rating(text: string): number {
  return clamp(float(text.replace(",", ".")) ?? 0, 0, 5);
}

// The ways of writing a date: yyyy/M/d, yyyy-M-d and d.M.yyyy. Each names where year, month and day
// stand. With slashes and the year at the end it depends on the country, see below.
const DATE_FORMATS: [RegExp, number, number, number][] = [
  [/^(\d{4})\/(\d{1,2})\/(\d{1,2})$/, 1, 2, 3],
  [/^(\d{4})-(\d{1,2})-(\d{1,2})$/, 1, 2, 3],
  [/^(\d{1,2})\.(\d{1,2})\.(\d{4})$/, 3, 2, 1],
];
const SLASHES = /^(\d{1,2})\/(\d{1,2})\/(\d{4})$/;

function dayFrom(year: number, month: number, day: number): number | null {
  if (year < 1 || month < 1 || month > 12 || day < 1 || day > 31) return null;
  // As java.time does when it is lenient about the 31st of a short month: the last day that exists.
  return toEpochDay(year, month, Math.min(day, daysInMonth(year, month)));
}

/**
 * A date as other apps write it, with or without a time behind it, as a day since 1970. Null for anything else.
 * "1/5/2024" is the fifth of January, as a spreadsheet in America makes it of a list, unless the file puts the day
 * first ([dayFirst]). One that only makes sense the other way round is read the other way round.
 */
export function importDay(text: string, dayFirst = false): number | null {
  const value = text.trim().split(/[\sT]/, 1)[0];
  for (const [pattern, y, m, d] of DATE_FORMATS) {
    const match = pattern.exec(value);
    if (match) return dayFrom(Number(match[y]), Number(match[m]), Number(match[d]));
  }
  const match = SLASHES.exec(value);
  if (!match) return null;
  const [first, second, year] = [Number(match[1]), Number(match[2]), Number(match[3])];
  return dayFirst ? (dayFrom(year, second, first) ?? dayFrom(year, first, second)) : (dayFrom(year, first, second) ?? dayFrom(year, second, first));
}

/** The dates of one file: how it writes them, and how many of them could not be read. */
class ImportDates {
  unread = 0;
  private readonly clock: ImportClock;
  private readonly dayFirst: boolean;

  /** [cells] are all the dates in the file. One like 25/12/2023 says that it puts the day first, in all of them. */
  constructor(clock: ImportClock, cells: string[]) {
    this.clock = clock;
    this.dayFirst = cells.some((cell) => Array.from(cell.matchAll(/(?:^|\D)(\d{1,2})\/\d{1,2}\/\d{4}(?!\d)/g)).some((match) => Number(match[1]) > 12));
  }

  private count(cell: string, understood: boolean): void {
    if (!understood && !blank(cell)) this.unread++;
  }

  day(cell: string): number | null {
    const day = importDay(cell, this.dayFirst);
    this.count(cell, day !== null);
    return day;
  }

  /** The moment a book was added: noon of that day, or now where the file does not say. */
  moment(cell: string): number {
    const day = this.day(cell);
    return day === null ? this.clock.now : this.clock.noon(day);
  }

  /** "2024/01/03-2024/01/20", several of them for a book that was read again. The last one counts. A single day is the end. */
  range(cell: string): { from: number | null; to: number | null } {
    const last = (cell.split(",").pop() ?? "").trim();
    const dash = last.lastIndexOf("-");
    const from = last.includes("-") ? importDay(last.slice(0, last.indexOf("-")), this.dayFirst) : null;
    const to = importDay(dash < 0 ? last : last.slice(dash + 1), this.dayFirst);
    this.count(cell, from !== null || to !== null);
    return { from, to };
  }
}

/** Settles the fields that depend on the list the book ends up on. */
function finish(book: Book, status: ReadingStatus, owned: boolean): Book {
  const wish = status === "WISHLIST" && !owned;
  return {
    ...book,
    status,
    ownership: wish ? "NOT_OWNED" : "OWNED",
    lendable: book.format !== "EBOOK" && book.format !== "AUDIOBOOK" && !wish,
    readCount: status === "READ" ? Math.max(1, book.readCount) : book.readCount,
    currentPage: status === "READ" ? book.pageCount : 0,
  };
}

const GOODREADS_STATES = new Set(["read", "currently-reading", "to-read"]);

function goodreads(t: CsvTable, row: string[], dates: ImportDates): PlannedBook | null {
  const { title, series, position } = splitSeries(t.get(row, "title"));
  if (blank(title)) return null;
  const shelf = t.get(row, "exclusive shelf");
  const owned = (int(t.get(row, "owned copies")) ?? 0) > 0;
  const status = statusOf(shelf, owned);
  const finished = dates.day(t.get(row, "date read"));
  const book = newBook({
    title,
    authors: [t.get(row, "author"), ...people(t.get(row, "additional authors"))].filter((name) => !blank(name)).join(", "),
    isbn: isbn(t.get(row, "isbn13"), t.get(row, "isbn")),
    publisher: t.get(row, "publisher"),
    publishedYear: extractYear(t.get(row, "original publication year", "year published")),
    pageCount: int(t.get(row, "number of pages")) ?? 0,
    format: parseFormat(t.get(row, "binding")),
    rating: rating(t.get(row, "my rating")),
    review: stripHtml(t.get(row, "my review")),
    finishedOn: status === "READ" ? finished : null,
    readCount: status === "READ" ? Math.max(1, int(t.get(row, "read count")) ?? 1) : 0,
    series,
    seriesPosition: position,
    addedAt: dates.moment(t.get(row, "date added")),
  });
  return {
    book: finish(book, status, owned),
    // The three built-in shelves are states here, everything else becomes a list.
    lists: t
      .get(row, "bookshelves")
      .split(",")
      .map((name) => name.trim())
      .filter((name) => name !== "" && !GOODREADS_STATES.has(name)),
  };
}

function storygraph(t: CsvTable, row: string[], dates: ImportDates): PlannedBook | null {
  const title = t.get(row, "title");
  if (blank(title)) return null;
  const owned = ["yes", "true", "1"].includes(t.get(row, "owned?", "owned").toLowerCase());
  const status = statusOf(t.get(row, "read status"), owned);
  const range = dates.range(t.get(row, "dates read"));
  const finished = dates.day(t.get(row, "last date read")) ?? range.to;
  const kind = t.get(row, "format");
  const format: BookFormat = kind.toLowerCase() === "audio" ? "AUDIOBOOK" : kind.toLowerCase() === "digital" ? "EBOOK" : parseFormat(kind);
  const book = newBook({
    title,
    authors: people(t.get(row, "authors")).join(", "),
    isbn: isbn(t.get(row, "isbn/uid")),
    format,
    rating: rating(t.get(row, "star rating")),
    review: stripHtml(t.get(row, "review")),
    startedOn: range.from,
    finishedOn: status === "READ" ? finished : null,
    readCount: status === "READ" ? Math.max(1, int(t.get(row, "read count")) ?? 1) : 0,
    tags: t.get(row, "tags"),
    addedAt: dates.moment(t.get(row, "date added")),
  });
  return { book: finish(book, status, owned), lists: [] };
}

const TITLE_COLUMNS = ["title", "book_title", "name", "titel", "buchtitel"];
const STARTED_COLUMNS = ["start_date", "started", "date started"];
const FINISHED_COLUMNS = ["end_date", "finished", "date read", "date finished"];
const ADDED_COLUMNS = ["date_added", "added", "created_at", "dateadded", "date added"];
/** Every column a date can stand in, whichever app the file is from. */
const DATE_COLUMNS = [...STARTED_COLUMNS, ...FINISHED_COLUMNS, ...ADDED_COLUMNS, "dates read", "last date read"];

function generic(t: CsvTable, row: string[], dates: ImportDates): PlannedBook | null {
  const title = t.get(row, ...TITLE_COLUMNS);
  if (blank(title)) return null;
  // A list one keeps oneself is a list of books one has, so a wish stays on the shelf of unread books.
  const status = statusOf(t.get(row, "status", "read status", "exclusive shelf", "shelf", "state", "lesestatus", "regal"), true);
  const cover = t.get(row, "cover_url", "cover", "cover_link", "image", "thumbnail");
  const book = newBook({
    title,
    subtitle: t.get(row, "subtitle", "untertitel"),
    authors: people(t.get(row, "authors", "author(s)", "author", "author_names", "autor", "autoren", "autorin", "verfasser")).join(", "),
    isbn: isbn(t.get(row, "isbn13", "isbn_13", "isbn", "isbn10", "isbn_10")),
    publisher: t.get(row, "publisher", "verlag"),
    publishedYear: extractYear(t.get(row, "published_date", "published", "publication_date", "published_at", "year", "jahr", "erscheinungsjahr")),
    language: t.get(row, "language", "sprache"),
    description: stripHtml(t.get(row, "description", "beschreibung", "klappentext")),
    format: parseFormat(t.get(row, "type", "format", "book_type", "reading_format", "binding", "einband")),
    pageCount: int(t.get(row, "pages", "page_count", "pages_count", "number of pages", "total_pages", "seiten", "seitenzahl")) ?? 0,
    rating: rating(t.get(row, "rating", "my rating", "star_rating", "star rating", "bewertung", "sterne")),
    spice: clamp(int(t.get(row, "spice", "spice_level")) ?? 0, 0, 5),
    review: stripHtml(t.get(row, "latest_review", "review", "my review", "rezension")),
    series: t.get(row, "series", "series_name", "reihe", "serie"),
    seriesPosition: float(t.get(row, "series_position", "series_index", "series_number", "volume", "series_order", "band").replace(",", ".")) ?? 0,
    genres: t.get(row, "genres", "genre"),
    tags: t.get(row, "tags"),
    favorite: ["true", "yes", "1", "y"].includes(t.get(row, "favorite", "favourite", "is_favorite").toLowerCase()),
    coverUrl: cover.startsWith("http") ? cover : "",
    startedOn: dates.day(t.get(row, ...STARTED_COLUMNS)),
    finishedOn: dates.day(t.get(row, ...FINISHED_COLUMNS)),
    readCount: int(t.get(row, "read_count", "read count")) ?? 0,
    addedAt: dates.moment(t.get(row, ...ADDED_COLUMNS)),
  });
  return { book: finish(book, status, true), lists: [] };
}

/** Returns null when the text is not a table of books: no title column, or no book in it. */
export function parseImport(text: string, clock: ImportClock = { now: Date.now(), noon: localNoon }): ImportPlan | null {
  const table = new CsvTable(parseCsv(text));
  let source: string;
  let read: (t: CsvTable, row: string[], dates: ImportDates) => PlannedBook | null;
  if (table.has("exclusive shelf") && table.has("title")) [source, read] = [GOODREADS, goodreads];
  else if (table.has("read status") && table.has("title")) [source, read] = [STORYGRAPH, storygraph];
  else if (table.has(...TITLE_COLUMNS)) [source, read] = [GENERIC, generic];
  else return null;
  const books: PlannedBook[] = [];
  const dates = new ImportDates(clock, table.cells(DATE_COLUMNS));
  for (const row of table.rows) {
    const planned = read(table, row, dates);
    if (planned) books.push(planned);
  }
  if (books.length === 0) return null;
  const { recognised, ignored } = table.columns();
  return { source, books, columns: recognised, ignored, unreadDates: dates.unread };
}

// ---- into the library ----

/**
 * How far a book was read, once [incoming] has said what [existing] does not know. The day it was finished on comes only
 * together with the finishing: on its own it would stand in a book that nobody has read, and would still be its last day
 * when it is finished some time. A book nobody has said anything about here becomes a read one. Any other stays on its
 * list with its first day and its bookmark, and was read before.
 */
function readingOf(existing: Book, incoming: Book): Pick<Book, "status" | "startedOn" | "finishedOn" | "currentPage" | "readCount"> {
  const { status, startedOn, finishedOn, currentPage, readCount } = existing;
  if (!finishedOnce(incoming)) return { status, startedOn: startedOn ?? incoming.startedOn, finishedOn, currentPage, readCount };
  const ended = finishedOn ?? incoming.finishedOn;
  if (status === "NONE" && startedOn === null && currentPage === 0 && readCount === 0) {
    const end = existing.pageCount > 0 ? existing.pageCount : incoming.pageCount;
    return { status: "READ", startedOn: incoming.startedOn, finishedOn: ended, currentPage: end, readCount: Math.max(1, incoming.readCount) };
  }
  // An end after the beginning here is the end of this very reading, which was only not ticked off yet.
  const over = startedOn !== null && ended !== null && ended > startedOn;
  // The first day of a book that is being read is not that of the reading before.
  const begun = status === "READING" ? startedOn : (startedOn ?? incoming.startedOn);
  return { status, startedOn: begun, finishedOn: ended, currentPage, readCount: readCount > 0 || over ? readCount : Math.max(1, incoming.readCount) };
}

/** Adds what [incoming] knows and [existing] lacks. Nothing the reader already entered is overwritten. */
export function fillGaps(existing: Book, incoming: Book): Book {
  const text = (mine: string, theirs: string) => (blank(mine) ? theirs : mine);
  return {
    ...existing,
    isbn: text(existing.isbn, incoming.isbn),
    publisher: text(existing.publisher, incoming.publisher),
    publishedYear: text(existing.publishedYear, incoming.publishedYear),
    pageCount: existing.pageCount > 0 ? existing.pageCount : incoming.pageCount,
    format: existing.format !== "UNKNOWN" ? existing.format : incoming.format,
    description: text(existing.description, incoming.description),
    coverUrl: text(existing.coverUrl, incoming.coverUrl),
    rating: existing.rating > 0 ? existing.rating : incoming.rating,
    review: text(existing.review, incoming.review),
    ...readingOf(existing, incoming),
    genres: text(existing.genres, incoming.genres),
    tags: text(existing.tags, incoming.tags),
    series: text(existing.series, incoming.series),
    seriesPosition: existing.seriesPosition > 0 ? existing.seriesPosition : incoming.seriesPosition,
  };
}

const FILLED: (keyof Book)[] = ["isbn", "publisher", "publishedYear", "pageCount", "format", "description", "coverUrl", "rating", "review", "status", "startedOn", "finishedOn", "currentPage", "readCount", "genres", "tags", "series", "seriesPosition"];

/**
 * The ids an import may need, made before anything is changed: one per book of the
 * plan, in its order, and one per list name (in small letters) that may have to be
 * created. A change must come out the same however often it is applied.
 */
export interface ImportIds {
  books: number[];
  lists: Record<string, number>;
}

export function importIdsFor(plan: ImportPlan, nextId: () => number): ImportIds {
  const lists: Record<string, number> = {};
  for (const planned of plan.books) for (const name of planned.lists) lists[name.toLowerCase()] ??= nextId();
  return { books: plan.books.map(() => nextId()), lists };
}

export interface ImportOutcome {
  vault: Vault;
  /** Books of the plan that were not in the library, as they were added. */
  added: Book[];
  /** Books that were there already, as the plan has them. They only get their gaps filled. */
  known: Book[];
  /** How many of the known books gained something. */
  completed: number;
  /** The lists that had to be created. */
  newLists: string[];
}

/**
 * Adds the books of [plan]. A book that is already in the library is not duplicated,
 * it only gains what the file knows and the library does not. A book that stands in the
 * file twice is added once. The lists named in the file exist afterwards, an existing
 * one is reused whatever its case.
 */
export function applyImport(vault: Vault, plan: ImportPlan, ids: ImportIds, now: number): ImportOutcome {
  const shelves: Shelf[] = vault.shelves.slice();
  const links = vault.links.slice();
  const lists = new Map(shelves.map((shelf) => [shelf.name.toLowerCase(), shelf.id]));
  const linked = new Set(links.map((link) => `${link.bookId}|${link.shelfId}`));

  // Where each book stands, by id, by ISBN and by title with first author, so that a long
  // list does not have to be held against the whole library row by row.
  const index = new BookIndex(vault.books, plan.books.map((planned) => planned.book));
  const byId = new Map(vault.books.map((book, at) => [book.id, at]));

  const added: Book[] = [];
  const known: Book[] = [];
  const newLists: string[] = [];
  // Books, not rows: a file can name the same book twice.
  const completedIds = new Set<number>();
  let changed = false;
  plan.books.forEach((planned, row) => {
    const id = ids.books[row];
    // A book with this id is this very row, saved by an earlier attempt of the same import.
    const matchAt = byId.get(id) ?? index.at(planned.book);
    let bookId: number;
    if (matchAt < 0) {
      const book: Book = { ...planned.book, id, updatedAt: now };
      byId.set(id, index.add(book));
      added.push(book);
      bookId = id;
      changed = true;
    } else {
      const match = index.get(matchAt);
      const filled = fillGaps(match, planned.book);
      if (FILLED.some((key) => filled[key] !== match[key])) {
        // "Completed" are books that were here before, not ones this file just brought.
        if (!added.some((book) => book.id === match.id)) completedIds.add(match.id);
        index.replace(matchAt, { ...filled, updatedAt: now });
        changed = true;
      }
      known.push(planned.book);
      bookId = match.id;
    }
    for (const name of planned.lists) {
      const key = name.toLowerCase();
      let listId = lists.get(key);
      if (listId === undefined) {
        listId = ids.lists[key];
        if (!shelves.some((shelf) => shelf.id === listId)) {
          const position = shelves.reduce((max, shelf) => Math.max(max, shelf.position), -1) + 1;
          shelves.push({ id: listId, name: name.trim(), position, createdAt: now });
          newLists.push(name.trim());
        }
        lists.set(key, listId);
        changed = true;
      }
      if (!linked.has(`${bookId}|${listId}`)) {
        links.push(newLink(bookId, listId));
        linked.add(`${bookId}|${listId}`);
        changed = true;
      }
    }
  });
  // Nothing to do leaves the library as it is, so that nothing is saved for it.
  return { vault: changed ? { ...vault, books: index.books(), shelves, links } : vault, added, known, completed: completedIds.size, newLists };
}

/** What an import would do, without doing it. */
export function previewImport(vault: Vault, plan: ImportPlan): Omit<ImportOutcome, "vault"> {
  let next = -1;
  const { added, known, completed, newLists } = applyImport(vault, plan, importIdsFor(plan, () => next--), 0);
  return { added, known, completed, newLists };
}

// ---- reading the file ----

/**
 * The text of a file. Lists that come out of a spreadsheet on Windows are often not
 * UTF-8, and read as such every umlaut would be lost, so those are read as Windows-1252.
 * Some begin with a mark that says what they are ("Unicode text" of Excel is UTF-16).
 */
export function decodeText(bytes: Uint8Array): string {
  if (bytes[0] === 0xff && bytes[1] === 0xfe) return new TextDecoder("utf-16le").decode(bytes);
  if (bytes[0] === 0xfe && bytes[1] === 0xff) return new TextDecoder("utf-16be").decode(bytes);
  if (bytes[0] === 0xef && bytes[1] === 0xbb && bytes[2] === 0xbf) return new TextDecoder("utf-8").decode(bytes);
  try {
    return new TextDecoder("utf-8", { fatal: true }).decode(bytes);
  } catch {
    return new TextDecoder("windows-1252").decode(bytes);
  }
}

/** The name of the one thing every workbook of today's Excel holds. Names stand in a zip as they are. */
const WORKBOOK = new TextEncoder().encode("xl/workbook.");
/** How a file of an Excel of before 2007 begins. */
const OLD_WORKBOOK = [0xd0, 0xcf, 0x11, 0xe0];

/** True for a workbook of Excel. It has to be saved as CSV first, and looks like any other zip, or like nothing at all. */
export function isWorkbook(bytes: Uint8Array): boolean {
  if (OLD_WORKBOOK.every((byte, i) => bytes[i] === byte)) return true;
  if (!isZip(bytes)) return false;
  for (let at = bytes.indexOf(WORKBOOK[0]); at >= 0; at = bytes.indexOf(WORKBOOK[0], at + 1)) {
    if (WORKBOOK.every((byte, i) => bytes[at + i] === byte)) return true;
  }
  return false;
}

/** True for a zip archive, which the website does not open. */
export function isZip(bytes: Uint8Array): boolean {
  return bytes.length >= 4 && bytes[0] === 0x50 && bytes[1] === 0x4b && (bytes[2] === 0x03 || bytes[2] === 0x05) && (bytes[3] === 0x04 || bytes[3] === 0x06);
}
