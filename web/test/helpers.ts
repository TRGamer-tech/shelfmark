import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import type { Book, Goal, Purchase, ReadingSession } from "../src/lib/model.ts";
import { bookCodec, goalCodec, purchaseCodec, sessionCodec } from "../src/lib/model.ts";
import { toEpochDay } from "../src/lib/dates.ts";

export function fixture(name: string): string {
  return readFileSync(fileURLToPath(new URL(`./fixtures/${name}`, import.meta.url)), "utf8");
}

export function sample(name: string): string {
  return fixture(`samples/${name}`);
}

/** A file from before the loans: a vault that still carries borrow requests, or a request sent as a file. */
export function old(name: string): string {
  return fixture(`old/${name}`);
}

/** A book with every field at its default, except what is given. */
export function book(fields: Partial<Book> & { title: string }): Book {
  return { ...bookCodec.read({ title: fields.title }), ...fields };
}

export function session(fields: Partial<ReadingSession> & { bookId: number }): ReadingSession {
  return { ...sessionCodec.read({ bookId: fields.bookId }), ...fields };
}

export function goal(fields: Partial<Goal> & { target: number }): Goal {
  return { ...goalCodec.read({ target: fields.target, startDay: 0, endDay: 0 }), ...fields };
}

export function purchase(fields: Partial<Purchase> & { bookId: number; day: number }): Purchase {
  return { ...purchaseCodec.read({ bookId: fields.bookId, day: fields.day }), ...fields };
}

/** "2026-03-10" as an epoch day. */
export function day(text: string): number {
  const [y, m, d] = text.split("-").map(Number);
  return toEpochDay(y, m, d);
}

/** A moment on that date at the given hour, in UTC. */
export function at(date: string, hour = 20): number {
  return day(date) * 86_400_000 + hour * 3_600_000;
}

// ---- a server that saves and hands out what changed ----

type Entry = Record<string, unknown>;

/**
 * What shelfmark.patched in supabase/schema.sql does, written down a second time and on purpose not with the code of
 * the website: an entry stays where it was, new ones come at the end, named twice the last one counts.
 */
export function serverPatched(document: Entry, set: Record<string, unknown[]>, gone: Record<string, number[]>, rest: Entry): Entry {
  const out: Entry = structuredClone(document);
  for (const name of [...Object.keys(set), ...Object.keys(gone).filter((each) => !(each in set))]) {
    const old = (Array.isArray(out[name]) ? out[name] : []) as Entry[];
    const fresh = structuredClone(set[name] ?? []) as Entry[];
    const last = (id: unknown) => fresh.filter((entry) => entry.id === id).pop();
    const away = gone[name] ?? [];
    const kept = old.filter((entry) => !away.includes(entry.id as number)).map((entry) => last(entry.id) ?? entry);
    const added = fresh.filter((entry) => last(entry.id) === entry && !kept.some((each) => each.id === entry.id));
    out[name] = [...kept, ...added];
  }
  return { ...out, ...structuredClone(rest) };
}

export function serverHolds(document: Entry): Record<string, number> {
  return Object.fromEntries(Object.entries(document).flatMap(([name, value]) => (Array.isArray(value) ? [[name, value.length]] : [])));
}

// ---- the database of a browser, as far as it is needed ----

type Key = string | readonly Key[];

/** Texts before lists, and lists sign by sign, as the databases of browsers compare their keys. */
function compareKeys(a: Key, b: Key): number {
  if (typeof a === "string" && typeof b === "string") return a < b ? -1 : a > b ? 1 : 0;
  if (typeof a === "string") return -1;
  if (typeof b === "string") return 1;
  for (let i = 0; i < Math.min(a.length, b.length); i++) {
    const order = compareKeys(a[i], b[i]);
    if (order !== 0) return order;
  }
  return a.length - b.length;
}

/** What lives behind indexedDB in a browser. Every answer takes a moment, and a transaction is over when nothing more is asked of it. */
export class FakeDatabase {
  kept = new Map<string, unknown>();
  exists = false;
  /** Nothing is ever answered, as some browsers do it. */
  hangs = false;
  /** Every question is refused. */
  broken = false;

  keys(): unknown[] {
    return Array.from(this.kept.keys(), (key) => JSON.parse(key) as unknown);
  }

  factory(): IDBFactory {
    const database = this;
    const later = <T>(work: () => T, after?: () => void) => {
      const request: { result?: T; error?: unknown; onsuccess?: () => void; onerror?: () => void; onupgradeneeded?: () => void } = {};
      if (!database.hangs) {
        setTimeout(() => {
          if (database.broken) {
            request.error = new Error("no");
            request.onerror?.();
          } else {
            request.result = work();
            request.onsuccess?.();
          }
          after?.();
        }, 1);
      }
      return request;
    };
    const objectStore = (asked: { open: number }, ended: () => void) => {
      const ask = <T>(work: () => T) => {
        asked.open++;
        return later(work, () => setTimeout(() => (--asked.open === 0 ? ended() : undefined), 0));
      };
      const inside = (range?: { lower: Key; upper: Key }) => Array.from(database.kept).filter(([key]) => !range || (compareKeys(range.lower, JSON.parse(key)) <= 0 && compareKeys(JSON.parse(key), range.upper) <= 0));
      return {
        get: (key: Key) => ask(() => structuredClone(database.kept.get(JSON.stringify(key)))),
        getAll: (range?: { lower: Key; upper: Key }) => ask(() => inside(range).map(([, value]) => structuredClone(value))),
        getAllKeys: () => ask(() => inside().map(([key]) => JSON.parse(key) as Key)),
        put: (value: unknown, key: Key) => ask(() => void database.kept.set(JSON.stringify(key), structuredClone(value))),
        delete: (key: Key) => ask(() => void database.kept.delete(JSON.stringify(key))),
        clear: () => ask(() => database.kept.clear()),
      };
    };
    const opened = {
      createObjectStore: () => undefined,
      close: () => undefined,
      transaction: () => {
        const transaction: { oncomplete?: () => void; onabort?: () => void; objectStore?: () => unknown } = {};
        const asked = { open: 0 };
        transaction.objectStore = () => objectStore(asked, () => transaction.oncomplete?.());
        return transaction;
      },
    };
    const factory = {
      open: () => {
        const request = later(() => opened);
        const fresh = !database.exists;
        request.result = opened;
        if (fresh && !database.hangs && !database.broken) {
          database.exists = true;
          setTimeout(() => request.onupgradeneeded?.(), 0);
        }
        return request;
      },
      databases: async () => (database.exists ? [{ name: "shelfmark", version: 1 }] : []),
    };
    return factory as unknown as IDBFactory;
  }
}

(globalThis as { IDBKeyRange?: unknown }).IDBKeyRange ??= { bound: (lower: Key, upper: Key) => ({ lower, upper }) };
