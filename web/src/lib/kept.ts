// What the browser keeps between two visits: the library of whoever is signed in, and the shelves of their
// friends. They are megabytes, and nearly always the same as the last time. So the server is asked whether there
// is anything newer, and only that goes over the line.
//
// - It is a copy and nothing else. Nothing that is kept here is shown before the server said that it is still the
//   newest, and whatever cannot be read, or is not there, is fetched as ever.
// - It belongs to one account. Signing out takes it away, and so does somebody else signing in.
//
// It lies in the database of the browser (IndexedDB): the storage for texts has no room for so much.

import type { KeptVault, VaultKeeper } from "./sync.ts";

const NAME = "shelfmark";
const STORE = "kept";

/** A shelf of a friend as the server handed it out, as a text, and when it was published. */
export interface KeptShelf {
  owner: string;
  at: number;
  text: string;
}

/** No browser takes that long. One that hangs must not keep the reader from the library. */
const PATIENCE_MS = 1_500;
/** Changes come in rows. What they make of the library is written down once, a moment after the last one. */
const WRITE_AFTER_MS = 1_500;

function answered<T>(request: IDBRequest<T>): Promise<T> {
  return new Promise((resolve, reject) => {
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error ?? new Error("the database of the browser said no"));
  });
}

async function openDatabase(factory: IDBFactory): Promise<IDBDatabase> {
  const opening = factory.open(NAME, 1);
  opening.onupgradeneeded = () => opening.result.createObjectStore(STORE);
  const database = await answered(opening);
  // Another tab may want it gone or newer. It gets its way.
  database.onversionchange = () => database.close();
  return database;
}

/** Does something with what is kept, and closes the database again. */
async function within<T>(factory: IDBFactory, mode: IDBTransactionMode, work: (kept: IDBObjectStore) => Promise<T>): Promise<T> {
  const database = await openDatabase(factory);
  try {
    const transaction = database.transaction(STORE, mode);
    const done = new Promise<void>((resolve, reject) => {
      transaction.oncomplete = () => resolve();
      transaction.onabort = () => reject(transaction.error ?? new Error("nothing was kept"));
    });
    const result = await work(transaction.objectStore(STORE));
    await done;
    return result;
  } finally {
    database.close();
  }
}

/** What [work] brings, or [otherwise] when it fails or takes too long. */
function patiently<T>(work: Promise<T>, otherwise: T): Promise<T> {
  return new Promise((resolve) => {
    const timer = setTimeout(() => resolve(otherwise), PATIENCE_MS);
    work.then(resolve, () => resolve(otherwise)).finally(() => clearTimeout(timer));
  });
}

/** Counts how often everything was taken away. A keeper from before that writes nothing more. */
let emptied = 0;

const browserDatabase = (): IDBFactory | undefined => {
  try {
    return globalThis.indexedDB;
  } catch {
    // Some browsers say no to the very question.
    return undefined;
  }
};

/** Keeps the library of one account, and the shelves of its friends. */
export class Keeper implements VaultKeeper {
  private readonly userId: string;
  private readonly factory: IDBFactory | undefined;
  private readonly born = emptied;
  private closed = false;
  private timer: ReturnType<typeof setTimeout> | null = null;
  private vault: (() => KeptVault | null) | null = null;
  private shelves = new Map<string, () => KeptShelf | null>();
  /** One thing after the other: what was written later must not be overtaken. */
  private busy: Promise<unknown> = Promise.resolve();

  constructor(userId: string, factory: IDBFactory | undefined = browserDatabase()) {
    this.userId = userId;
    this.factory = factory;
  }

  private usable(): boolean {
    return this.factory !== undefined && !this.closed && this.born === emptied;
  }

  private libraryKey(): IDBValidKey {
    return [this.userId, "library"];
  }

  private shelfKey(owner: string): IDBValidKey {
    return [this.userId, "shelf", owner];
  }

  /** The library of this account. What another account left behind goes with the same question. */
  read(): Promise<KeptVault | null> {
    const factory = this.factory;
    if (!factory || !this.usable()) return Promise.resolve(null);
    const asked = within(factory, "readwrite", async (kept) => {
      for (const key of await answered(kept.getAllKeys())) if (!Array.isArray(key) || key[0] !== this.userId) kept.delete(key);
      return answered(kept.get(this.libraryKey()) as IDBRequest<unknown>);
    });
    return patiently(asked, null).then((found) => {
      const { revision, at, schema, text } = (found ?? {}) as Partial<KeptVault>;
      return typeof revision === "number" && typeof at === "number" && typeof schema === "number" && typeof text === "string" ? { revision, at, schema, text } : null;
    });
  }

  readShelves(): Promise<KeptShelf[]> {
    const factory = this.factory;
    if (!factory || !this.usable()) return Promise.resolve([]);
    const mine = IDBKeyRange.bound([this.userId, "shelf"], [this.userId, "shelf", []]);
    const asked = within(factory, "readonly", (kept) => answered(kept.getAll(mine) as IDBRequest<Partial<KeptShelf>[]>));
    return patiently(asked, []).then((found) => found.filter((shelf): shelf is KeptShelf => typeof shelf?.owner === "string" && typeof shelf.at === "number" && typeof shelf.text === "string"));
  }

  write(kept: () => KeptVault | null): void {
    this.vault = kept;
    this.later();
  }

  /** Keeps the shelf of a friend, or takes it away with null. */
  writeShelf(owner: string, kept: () => KeptShelf | null): void {
    this.shelves.set(owner, kept);
    this.later();
  }

  private later(): void {
    if (!this.usable()) return;
    if (this.timer !== null) clearTimeout(this.timer);
    this.timer = setTimeout(() => void this.now(), WRITE_AFTER_MS);
  }

  /** Writes down what waits. Also called when the page goes out of sight: it may not come back. */
  now(): Promise<void> {
    if (this.timer !== null) clearTimeout(this.timer);
    this.timer = null;
    const [vault, shelves] = [this.vault, Array.from(this.shelves)];
    this.vault = null;
    this.shelves = new Map();
    const factory = this.factory;
    if (!factory || !this.usable() || (!vault && shelves.length === 0)) return this.busy.then(() => undefined);
    this.busy = this.busy
      .then(async () => {
        if (!this.usable()) return;
        // Made before the database is opened, whose patience ends with every pause.
        const entries: [IDBValidKey, unknown][] = [];
        if (vault) entries.push([this.libraryKey(), vault()]);
        for (const [owner, shelf] of shelves) entries.push([this.shelfKey(owner), shelf()]);
        await within(factory, "readwrite", async (kept) => {
          for (const [key, value] of entries) {
            if (!this.usable()) return;
            if (value === null) kept.delete(key);
            else kept.put(value, key);
          }
        });
      })
      // No room, or not allowed. Then the next visit fetches everything, as before there was this.
      .catch(() => undefined);
    return this.busy.then(() => undefined);
  }

  /** Nothing more is written. What waited is not either: whoever closes this is going. */
  close(): void {
    this.closed = true;
    if (this.timer !== null) clearTimeout(this.timer);
  }

  /** The other way round, for the same page. */
  open(): void {
    this.closed = false;
  }
}

/**
 * Takes away everything that is kept, of whatever account. Nothing that is still on its way comes in after it.
 * [onlyWhereKnown] is for a visitor, in whose browser there is probably nothing at all: it is not begun with
 * only to be emptied, where the browser can tell.
 */
export async function forgetKept({ onlyWhereKnown = false, factory = browserDatabase() }: { onlyWhereKnown?: boolean; factory?: IDBFactory } = {}): Promise<void> {
  emptied++;
  if (!factory) return;
  try {
    if (factory.databases ? !(await patiently(factory.databases(), [])).some(({ name }) => name === NAME) : onlyWhereKnown) return;
    await patiently(within(factory, "readwrite", async (kept) => void kept.clear()), undefined);
  } catch {
    // Then there is nothing either, or nobody can get at it.
  }
}
