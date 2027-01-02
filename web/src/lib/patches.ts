// What differs between two versions of a document, said in parts. Most saves change one book, and a library has
// hundreds: a star is a kilobyte this way, and megabytes as a whole library ("Saving what changed" in
// supabase/README.md, DocumentPatch.kt in the app).

export type Tree = Record<string, unknown>;

export interface Patch {
  /** By the name of the list, the entries that are new or different, each as a whole. */
  set: Record<string, unknown[]>;
  /** By the name of the list, the ids of the entries that are gone. */
  gone: Record<string, number[]>;
  /** Every other field that changed, as a whole. */
  rest: Tree;
}

/** A server that says this number or a higher one takes and gives the changes alone. */
export const SAVES_IN_PARTS = 6;

/** The lists of a library, and the one of a shelf for friends. */
export const VAULT_LISTS: ReadonlySet<string> = new Set(["books", "shelves", "links", "quotes", "sessions", "notes", "goals", "purchases", "ornaments"]);
export const SHELF_LISTS: ReadonlySet<string> = new Set(["books"]);

function isObject(value: unknown): value is Tree {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

/** Whether two values say the same. What is the very same object is not looked into. */
export function saysTheSame(a: unknown, b: unknown): boolean {
  if (a === b) return true;
  if (Array.isArray(a)) return Array.isArray(b) && a.length === b.length && a.every((item, index) => saysTheSame(item, b[index]));
  if (!isObject(a) || !isObject(b)) return false;
  const keys = Object.keys(a);
  return keys.length === Object.keys(b).length && keys.every((key) => key in b && saysTheSame(a[key], b[key]));
}

const idOf = (entry: unknown): number | null => (isObject(entry) && typeof entry.id === "number" ? entry.id : null);

/** The entries of a list by their ids. Null when it is no list of such entries. A list without entries may have been left out. */
function entriesOf(list: unknown): Map<number, unknown> | null {
  if (list === undefined || list === null) return new Map();
  if (!Array.isArray(list)) return null;
  const byId = new Map<number, unknown>();
  for (const entry of list) {
    const id = idOf(entry);
    if (id === null || byId.has(id)) return null;
    byId.set(id, entry);
  }
  return byId;
}

/**
 * What has to be said so that whoever has [before] gets [after]. Null when that cannot be said in parts: something is
 * there no longer that is no list. What only [before] has and is none of the [lists] was put there by another version
 * of Shelfmark, and is left as it is.
 */
export function between(before: Tree, after: Tree, lists: ReadonlySet<string>): Patch | null {
  const patch: Patch = { set: {}, gone: {}, rest: {} };
  for (const name of new Set([...Object.keys(before), ...Object.keys(after)])) {
    const [was, now] = [before[name], after[name]];
    if (now === undefined && !lists.has(name)) continue;
    const [old, fresh] = [entriesOf(was), entriesOf(now)];
    if (old === null || fresh === null) {
      if (saysTheSame(was, now)) continue;
      if (now === undefined) return null;
      patch.rest[name] = now;
      continue;
    }
    const changed = Array.from(fresh).filter(([id, entry]) => !old.has(id) || !saysTheSame(old.get(id), entry));
    const missing = Array.from(old.keys()).filter((id) => !fresh.has(id));
    if (changed.length > 0) patch.set[name] = changed.map(([, entry]) => entry);
    if (missing.length > 0) patch.gone[name] = missing;
  }
  return patch;
}

/** The document the patch was made for, as it is afterwards. An entry stays where it was, new ones come at the end. */
export function applied(document: Tree, patch: Patch): Tree {
  const out: Tree = { ...document };
  for (const name of new Set([...Object.keys(patch.set), ...Object.keys(patch.gone)])) {
    const fresh = new Map((patch.set[name] ?? []).map((entry) => [idOf(entry), entry]));
    const away = new Set<number | null>(patch.gone[name] ?? []);
    const kept: unknown[] = [];
    for (const entry of Array.isArray(document[name]) ? document[name] : []) {
      const id = idOf(entry);
      if (away.has(id)) continue;
      kept.push(fresh.get(id) ?? entry);
      fresh.delete(id);
    }
    out[name] = [...kept, ...fresh.values()];
  }
  return Object.assign(out, patch.rest);
}

/** A patch as the server hands one out. Null for what is none. */
export function readPatch(raw: unknown): Patch | null {
  if (!isObject(raw) || !isObject(raw.set) || !isObject(raw.gone) || !isObject(raw.rest)) return null;
  const lists = [...Object.values(raw.set), ...Object.values(raw.gone)];
  return lists.every(Array.isArray) ? { set: raw.set as Patch["set"], gone: raw.gone as Patch["gone"], rest: raw.rest } : null;
}

/** How many entries each of the [lists] of a document has. Those without any are not named: one side may write them out and the other leave them out. */
export function holds(document: Tree, lists: ReadonlySet<string>): Record<string, number> {
  const counts: Record<string, number> = {};
  for (const name of lists) {
    const list = document[name];
    if (Array.isArray(list) && list.length > 0) counts[name] = list.length;
  }
  return counts;
}

/** Whether a document has as many entries in each list as the server [said] the one it holds has. */
export function holdsAsSaid(document: Tree, said: unknown, lists: ReadonlySet<string>): boolean {
  const theirs = isObject(said) ? said : {};
  const mine = holds(document, lists);
  return Array.from(lists).every((name) => (mine[name] ?? 0) === (theirs[name] ?? 0));
}

// An entry as a text. One that stays the same object is written out once: a star changes one book of a library, and the size
// of the others is no reason to write them out again.
const texts = new WeakMap<object, string>();

/** The same as JSON.stringify. */
export function textOfEntry(value: unknown): string | undefined {
  if (typeof value !== "object" || value === null) return JSON.stringify(value);
  let text = texts.get(value);
  if (text === undefined) {
    text = JSON.stringify(value);
    texts.set(value, text);
  }
  return text;
}

/** How long a document is as a text. Once that is [enough], the rest of it is not looked at. */
function sizeOfTree(tree: Tree, enough = Infinity): number {
  let size = 2;
  for (const [name, value] of Object.entries(tree)) {
    size += name.length + 4;
    if (Array.isArray(value)) {
      size += 2;
      for (const item of value) {
        size += (textOfEntry(item)?.length ?? 0) + 1;
        if (size >= enough) return size;
      }
    } else size += textOfEntry(value)?.length ?? 0;
    if (size >= enough) return size;
  }
  return size;
}

/** Whether a patch is much lighter than the whole document, half of it at most. Otherwise all of it is sent. */
export function isLight(patch: Patch, whole: Tree): boolean {
  const twice = 2 * (sizeOfTree(patch.set) + sizeOfTree(patch.gone) + sizeOfTree(patch.rest));
  return sizeOfTree(whole, twice) >= twice;
}
