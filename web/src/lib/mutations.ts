// Every change to the library, as a function from one document to the next.
//
// A change may be applied more than once: when somebody else saved in the meantime, the
// website fetches the fresh document and applies the same change again. So a change
// never carries a whole copy of the library, only what the reader did ("set the review
// of book 5 to this text"), and adding something that is already there replaces it.
// Ids and times are made before the change is built, never inside it.

import type { Book, BookShelf, CustomTheme, Goal, Note, Ornament, OrnamentKind, Purchase, Quote, ReadingSession, ReadingStatus, Shelf, Vault, VaultPrefs } from "./model.ts";
import { CUSTOM_THEME_PREFIX, THEME_SYSTEM, emptyVault, newLink, prefsOf } from "./model.ts";
import type { ImportIds, ImportPlan } from "./csvImport.ts";
import { applyImport } from "./csvImport.ts";
import type { Zone } from "./dates.ts";
import { dayOf } from "./dates.ts";
import { finishedElsewhere, withStatus } from "./rules.ts";
import { facesOut } from "./shelf.ts";

export type Change = (vault: Vault) => Vault;

function upsert<T extends { id: number | string }>(items: T[], item: T): T[] {
  return items.some((existing) => existing.id === item.id) ? items.map((existing) => (existing.id === item.id ? item : existing)) : [...items, item];
}

// ---- books ----

export function addBook(book: Book, shelfIds: number[], now: number): Change {
  return (vault) => {
    const added: Book = { ...book, addedAt: now, updatedAt: now };
    const known = new Set(vault.shelves.map((s) => s.id));
    const links = vault.links.filter((l) => l.bookId !== book.id);
    for (const shelfId of shelfIds) if (known.has(shelfId)) links.push(newLink(book.id, shelfId));
    return { ...vault, books: upsert(vault.books, added), links };
  };
}

/** Applies [change] to the stored book, so edits made in quick succession each start from the latest state. */
export function modifyBook(bookId: number, change: (book: Book) => Book, now: number): Change {
  return (vault) => {
    if (!vault.books.some((b) => b.id === bookId)) return vault;
    return { ...vault, books: vault.books.map((b) => (b.id === bookId ? { ...change(b), id: b.id, updatedAt: now } : b)) };
  };
}

/**
 * A book with another cover, or with none when [url] is empty. The name of the photo on
 * the phone that took the old cover goes with it: that phone still has the file, would
 * go on showing it, and would upload it again over the new address.
 */
export function withCover(book: Book, url: string): Book {
  return { ...book, coverUrl: url.trim(), coverPath: "" };
}

/** What the edit form shows and writes. The cover is not among it, see [editBook]. */
export type BookFields = Pick<
  Book,
  "title" | "subtitle" | "authors" | "isbn" | "publisher" | "publishedYear" | "language" | "pageCount" | "format" | "description" | "genres" | "tags" | "series" | "seriesPosition"
>;

/** Of what the form shows, only what is not as it was in [opened]. */
function changedFields(fields: BookFields, opened: BookFields): Partial<BookFields> {
  return Object.fromEntries(Object.entries(fields).filter(([key, value]) => value !== opened[key as keyof BookFields]));
}

/**
 * Saves the edit form. [opened] is the book as the form found it. Only what the reader
 * changed in the form is written, as in the app (withFormOf in BookRules.kt): stars or a
 * status given meanwhile elsewhere are kept, and so are the genres somebody set on the
 * phone while the title was corrected here. The cover is only touched when the reader
 * chose another one ([cover] is its address, "" for none, null for "left as it was"): a
 * photo a phone took in the meantime must survive as well.
 */
export function editBook(bookId: number, fields: BookFields, cover: string | null, now: number, opened?: BookFields): Change {
  const written = opened ? changedFields(fields, opened) : fields;
  return modifyBook(bookId, (stored) => (cover === null ? { ...stored, ...written } : withCover({ ...stored, ...written }, cover)), now);
}

/**
 * What the form of a [book] writes. One that another device deleted while the form was open stands on the shelf again,
 * as it was when the form was opened and with what was written: a change is worth more than a deletion, as in lib/merge.ts.
 */
export function saveForm(book: Book, fields: BookFields, cover: string | null, now: number, opened?: BookFields): Change {
  return (vault) => {
    if (vault.books.some((stored) => stored.id === book.id)) return editBook(book.id, fields, cover, now, opened)(vault);
    const whole = { ...book, ...fields };
    return addBook(cover === null ? whole : withCover(whole, cover), [], now)(vault);
  };
}

/** Gives a book the cover that was looked up for it, unless it got one in the meantime. */
export function fillCover(bookId: number, url: string): Change {
  return fillCovers([{ bookId, url }]);
}

/**
 * The same for several books at once, as one change. Books that have a cover or a photo by now are left alone. The reader
 * did nothing to them, so the moment of their last change stays: an older app takes a book that was changed on two sides as a whole from
 * the later one, and what somebody wrote on it without a connection would be gone for a picture.
 */
export function fillCovers(found: { bookId: number; url: string }[]): Change {
  return (vault) => {
    const urls = new Map(found.map((cover) => [cover.bookId, cover.url]));
    let changed = false;
    const books = vault.books.map((book) => {
      const url = urls.get(book.id);
      if (!url || book.coverUrl.trim() !== "" || book.coverPath.trim() !== "") return book;
      changed = true;
      return withCover(book, url);
    });
    return changed ? { ...vault, books } : vault;
  };
}

/** Puts another address in the place of one, for the same picture. A book that shows another cover by now is left alone. The moment of the last change stays, as in [fillCovers]. */
export function moveCovers(moved: ReadonlyMap<string, string>): Change {
  return (vault) => {
    if (!vault.books.some((book) => moved.has(book.coverUrl))) return vault;
    return { ...vault, books: vault.books.map((book) => (moved.has(book.coverUrl) ? { ...book, coverUrl: moved.get(book.coverUrl)! } : book)) };
  };
}

/** Gives books the last day of a reading that an older app on a phone finished (see [finishedElsewhere]). */
export function mendLastDays(zone: Zone): Change {
  return (vault) => {
    let mended = false;
    const books = vault.books.map((book) => {
      const whole = finishedElsewhere(book, (moment) => dayOf(moment, zone));
      if (whole !== book) mended = true;
      return whole;
    });
    return mended ? { ...vault, books } : vault;
  };
}

/** Books that have neither a cover with an address nor a photo on a phone. */
export function booksWithoutCover(vault: Vault): Book[] {
  return vault.books.filter((book) => book.coverUrl.trim() === "" && book.coverPath.trim() === "");
}

/**
 * Brings in a list of books from another app, as one change and so as one save. The ids
 * are made beforehand: applied again to a fresh document, it adds nothing twice.
 */
export function importBooks(plan: ImportPlan, ids: ImportIds, now: number): Change {
  return (vault) => applyImport(vault, plan, ids, now).vault;
}

export function setStatus(bookId: number, status: ReadingStatus, today: number, now: number): Change {
  return modifyBook(bookId, (book) => withStatus(book, status, today), now);
}

/**
 * Turns a book on the shelf of its status to show its cover, or its spine again ("Face out" in
 * the contract). Turning changes one shelf and no other: a list that has no say of its own yet
 * went by this one so far, so it first gets what is shown on it at this moment.
 */
export function setFaceOut(bookId: number, faceOut: boolean, now: number): Change {
  return (vault) => {
    const book = vault.books.find((b) => b.id === bookId);
    if (!book || book.faceOut === faceOut) return vault;
    const shown = facesOut(book, prefsOf(vault).faceOutReading);
    const links = vault.links.map((l) => (l.bookId === bookId && l.faceOut === null ? { ...l, faceOut: shown } : l));
    return modifyBook(bookId, (stored) => ({ ...stored, faceOut }), now)({ ...vault, links });
  };
}

/** The same on a list of the reader's own, and only there. */
export function setFaceOutOnList(bookId: number, shelfId: number, faceOut: boolean): Change {
  return (vault) => {
    const turns = (l: BookShelf) => l.bookId === bookId && l.shelfId === shelfId && l.faceOut !== faceOut;
    return vault.links.some(turns) ? { ...vault, links: vault.links.map((l) => (turns(l) ? { ...l, faceOut } : l)) } : vault;
  };
}

/** Deleting a book takes its quotes, sessions, notes, purchases and list memberships with it. */
export function deleteBook(bookId: number): Change {
  return deleteBooks(new Set([bookId]));
}

/** The same for several books at once, as one change. */
export function deleteBooks(bookIds: ReadonlySet<number>): Change {
  const stays = (part: { bookId: number }) => !bookIds.has(part.bookId);
  return (vault) => ({
    ...vault,
    books: vault.books.filter((b) => !bookIds.has(b.id)),
    links: vault.links.filter(stays),
    quotes: vault.quotes.filter(stays),
    sessions: vault.sessions.filter(stays),
    notes: vault.notes.filter(stays),
    purchases: vault.purchases.filter(stays),
  });
}

// ---- lists ----

export function createShelf(id: number, name: string, now: number): Change {
  return (vault) => {
    if (vault.shelves.some((s) => s.id === id)) return vault;
    const position = vault.shelves.reduce((max, s) => Math.max(max, s.position), -1) + 1;
    const shelf: Shelf = { id, name: name.trim(), position, createdAt: now };
    return { ...vault, shelves: [...vault.shelves, shelf] };
  };
}

export function renameShelf(id: number, name: string): Change {
  return (vault) => ({ ...vault, shelves: vault.shelves.map((s) => (s.id === id ? { ...s, name: name.trim() } : s)) });
}

/** The books stay in the library, only the list, its memberships and what stood on its shelf go. */
export function deleteShelf(id: number): Change {
  return (vault) => ({
    ...vault,
    shelves: vault.shelves.filter((s) => s.id !== id),
    links: vault.links.filter((l) => l.shelfId !== id),
    ornaments: vault.ornaments.filter((o) => o.shelfKey !== `list_${id}`),
  });
}

/** Puts a book on a list, or takes it off. One that is on it already stays as it stands there. */
export function setOnShelf(bookId: number, shelfId: number, member: boolean): Change {
  return (vault) => {
    const there = (l: BookShelf) => l.bookId === bookId && l.shelfId === shelfId;
    if (!member) return { ...vault, links: vault.links.filter((l) => !there(l)) };
    if (vault.links.some(there) || !vault.books.some((b) => b.id === bookId) || !vault.shelves.some((s) => s.id === shelfId)) return vault;
    return { ...vault, links: [...vault.links, newLink(bookId, shelfId)] };
  };
}

// ---- quotes, notes, purchases, goals ----

export function saveQuote(quote: Quote): Change {
  return (vault) => (vault.books.some((b) => b.id === quote.bookId) ? { ...vault, quotes: upsert(vault.quotes, quote) } : vault);
}

export function deleteQuote(id: number): Change {
  return (vault) => ({ ...vault, quotes: vault.quotes.filter((q) => q.id !== id) });
}

export function saveNote(note: Note): Change {
  return (vault) => (vault.books.some((b) => b.id === note.bookId) ? { ...vault, notes: upsert(vault.notes, note) } : vault);
}

export function deleteNote(id: number): Change {
  return (vault) => ({ ...vault, notes: vault.notes.filter((n) => n.id !== id) });
}

export function savePurchase(purchase: Purchase): Change {
  return (vault) => (vault.books.some((b) => b.id === purchase.bookId) ? { ...vault, purchases: upsert(vault.purchases, purchase) } : vault);
}

export function deletePurchase(id: number): Change {
  return (vault) => ({ ...vault, purchases: vault.purchases.filter((p) => p.id !== id) });
}

export function saveGoal(goal: Goal): Change {
  return (vault) => ({ ...vault, goals: upsert(vault.goals, goal) });
}

export function deleteGoal(id: number): Change {
  return (vault) => ({ ...vault, goals: vault.goals.filter((g) => g.id !== id) });
}

// ---- reading sessions ----

/**
 * Logs a reading session and moves the book along with it: the bookmark advances, an
 * unstarted book counts as being read, and reaching the last page finishes it. A book
 * whose status this website does not know keeps that status: a newer version of the
 * app meant something by it, and only the reader's own choice replaces it.
 */
export function logSession(session: ReadingSession, today: number, now: number): Change {
  return (vault) => {
    const book = vault.books.find((b) => b.id === session.bookId);
    if (!book) return vault;
    // Applied a second time (after somebody else saved in between) the session is already there.
    const repeated = vault.sessions.some((s) => s.id === session.id);
    let updated = book;
    const unstarted = book.status === "NONE" || book.status === "WISHLIST" || book.status === "ABANDONED";
    if (unstarted) updated = withStatus(updated, "READING", today);
    updated = { ...updated, currentPage: Math.max(updated.currentPage, session.endPage) };
    if (updated.pageCount > 0 && session.endPage >= updated.pageCount && updated.status === "READING") {
      updated = withStatus(updated, "READ", today);
    }
    return {
      ...vault,
      sessions: repeated ? vault.sessions : [...vault.sessions, session],
      books: vault.books.map((b) => (b.id === book.id ? { ...updated, updatedAt: now } : b)),
    };
  };
}

export function deleteSession(id: number): Change {
  return (vault) => ({ ...vault, sessions: vault.sessions.filter((s) => s.id !== id) });
}

// ---- ornaments ----

export function addOrnament(id: number, shelfKey: string, kind: OrnamentKind, position: number): Change {
  return (vault) => {
    const ornament: Ornament = { id, shelfKey, kind, position: Math.max(0, position) };
    return { ...vault, ornaments: upsert(vault.ornaments, ornament) };
  };
}

export function moveOrnament(id: number, position: number): Change {
  return (vault) => ({ ...vault, ornaments: vault.ornaments.map((o) => (o.id === id ? { ...o, position: Math.max(0, position) } : o)) });
}

export function deleteOrnament(id: number): Change {
  return (vault) => ({ ...vault, ornaments: vault.ornaments.filter((o) => o.id !== id) });
}

// ---- settings ----

export function setPrefs(patch: Partial<VaultPrefs>): Change {
  return (vault) => ({ ...vault, prefs: { ...prefsOf(vault), ...patch } });
}

/** Adds the theme, or replaces the one with the same id. */
export function saveCustomTheme(theme: CustomTheme): Change {
  return (vault) => {
    const prefs = prefsOf(vault);
    return { ...vault, prefs: { ...prefs, customThemes: [...prefs.customThemes.filter((t) => t.id !== theme.id), theme] } };
  };
}

export function deleteCustomTheme(id: string): Change {
  return (vault) => {
    const prefs = prefsOf(vault);
    return {
      ...vault,
      prefs: {
        ...prefs,
        customThemes: prefs.customThemes.filter((t) => t.id !== id),
        // A theme that is gone cannot stay selected.
        theme: prefs.theme === CUSTOM_THEME_PREFIX + id ? THEME_SYSTEM : prefs.theme,
      },
    };
  };
}

// ---- backup ----

/**
 * Replaces the library with a backup. Whatever points at a book or list that did not
 * come along is dropped, as the app does. A backup made by the app holds no settings,
 * in that case the current ones stay.
 */
export function restoreBackup(backup: Vault): Change {
  return (vault) => {
    const bookIds = new Set(backup.books.map((b) => b.id));
    const shelfIds = new Set(backup.shelves.map((s) => s.id));
    const listOf = (key: string) => (key.startsWith("list_") ? Number(key.slice(5)) : null);
    return {
      ...emptyVault(),
      _extra: backup._extra,
      exportedAt: backup.exportedAt,
      books: backup.books,
      shelves: backup.shelves,
      links: backup.links.filter((l) => bookIds.has(l.bookId) && shelfIds.has(l.shelfId)),
      quotes: backup.quotes.filter((q) => bookIds.has(q.bookId)),
      sessions: backup.sessions.filter((s) => bookIds.has(s.bookId)),
      notes: backup.notes.filter((n) => bookIds.has(n.bookId)),
      goals: backup.goals,
      purchases: backup.purchases.filter((p) => bookIds.has(p.bookId)),
      ornaments: backup.ornaments.filter((o) => {
        const id = listOf(o.shelfKey);
        return id === null || shelfIds.has(id);
      }),
      prefs: backup.prefs ?? vault.prefs,
    };
  };
}
