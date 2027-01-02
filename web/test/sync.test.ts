// Saving by revision: what the website does when somebody else saved in between.

import assert from "node:assert/strict";
import { test as once } from "node:test";
import { emptyVault, readVault, writeVault } from "../src/lib/model.ts";
import { addBook, fillCovers, modifyBook } from "../src/lib/mutations.ts";
import type { Patch } from "../src/lib/patches.ts";
import { VAULT_LISTS, between } from "../src/lib/patches.ts";
import { ServerError, VaultStore as Store, anythingLeft, leaveBehind, retryAfter, takeUp } from "../src/lib/sync.ts";
import type { KeptVault, PullAnswer, VaultApi } from "../src/lib/sync.ts";
import { book, serverHolds, serverPatched } from "./helpers.ts";

// Every story is told twice: with a server that only knows whole libraries, and with one that saves and
// hands out what changed. What comes of it has to be the same.
let schema = 4;
function test(name: string, story: () => Promise<void>) {
  for (const kind of [4, 6]) {
    once(`${name} (${kind === 4 ? "whole libraries" : "what changed"})`, async () => {
      schema = kind;
      await story();
    });
  }
}

/** A store that has heard from the server what it can do, as the page tells it after every look. */
class VaultStore extends Store {
  constructor(...given: ConstructorParameters<typeof Store>) {
    super(...given);
    this.speaks(schema);
  }
}

/** A server in memory that behaves like shelfmark_vault_pull, shelfmark_vault_push and shelfmark_vault_patch. */
class FakeServer implements VaultApi {
  schema = schema;
  revision = 0;
  /** When the revision was saved. */
  at = 1000;
  payload: Record<string, unknown> | null = null;
  patches = new Map<number, Patch>();
  pushes = 0;
  pulls = 0;
  /** How much went over the line, in signs: whole libraries and changes, up and down. */
  sent = 0;
  received = 0;
  /** What was asked for and answered, in a word each. */
  log: string[] = [];
  /** Set to make the next calls fail as if there were no connection. */
  offline = false;
  /** Runs before a push is looked at, to let "somebody else" save first. */
  beforePush: (() => void) | null = null;
  /** The push goes through but its answer gets lost on the way back. */
  loseAnswer = false;

  async pull(known: number, parts = false): Promise<PullAnswer> {
    // A real answer never arrives in the same instant.
    await Promise.resolve();
    this.pulls++;
    if (this.offline) throw new TypeError("fetch failed");
    if (parts && this.schema < 6) throw new ServerError("setup");
    const answer = { revision: this.revision, at: this.at, payload: null as unknown };
    if (this.revision === known || this.revision === 0) {
      this.log.push("pull nothing");
      return answer;
    }
    const since = Array.from({ length: this.revision - known }, (_, i) => this.patches.get(known + 1 + i));
    if (parts && known > 0 && since.every((patch) => patch !== undefined)) {
      this.log.push("pull changes");
      this.received += JSON.stringify(since).length;
      return { ...answer, patches: structuredClone(since) as Patch[], holds: serverHolds(this.payload!) };
    }
    this.log.push("pull all");
    this.received += JSON.stringify(this.payload).length;
    return { ...answer, payload: structuredClone(this.payload) };
  }

  private async save(expected: number, sent: unknown, next: () => Record<string, unknown>) {
    await Promise.resolve();
    this.pushes++;
    if (this.offline) throw new TypeError("fetch failed");
    this.sent += JSON.stringify(sent).length;
    const hook = this.beforePush;
    this.beforePush = null;
    hook?.();
    if (expected !== this.revision) throw new ServerError("conflict");
    this.payload = next();
    this.revision++;
    this.at++;
    if (this.loseAnswer) {
      this.loseAnswer = false;
      throw new TypeError("fetch failed");
    }
    return { revision: this.revision, at: this.at };
  }

  async push(payload: Record<string, unknown>, expected: number) {
    const saved = await this.save(expected, payload, () => structuredClone(payload));
    this.patches.clear();
    this.log.push("save all");
    return saved;
  }

  async patch({ set, gone, rest }: Patch, expected: number) {
    if (this.schema < 6) throw new ServerError("setup");
    // Written out and read again, as it travels.
    const patch = JSON.parse(JSON.stringify({ set, gone, rest })) as Patch;
    const saved = await this.save(expected, patch, () => serverPatched(this.payload ?? {}, patch.set, patch.gone, patch.rest));
    this.patches.set(saved.revision, patch);
    this.log.push("save changes");
    return { ...saved, holds: serverHolds(this.payload!) };
  }

  /** What another device does: fetch, change, save. Where it can it saves only what changed. */
  saveFromElsewhere(change: (vault: ReturnType<typeof emptyVault>) => ReturnType<typeof emptyVault>, whole = this.schema < 6) {
    const before = this.payload ? readVault(this.payload) : emptyVault();
    const after = writeVault(change(before));
    const patch = this.payload && !whole ? between(writeVault(before), after, VAULT_LISTS) : null;
    this.payload = structuredClone(after);
    this.revision++;
    this.at++;
    if (patch) this.patches.set(this.revision, JSON.parse(JSON.stringify(patch)) as Patch);
    else this.patches.clear();
  }

  titles(): string[] {
    return this.payload ? readVault(this.payload).books.map((b) => b.title) : [];
  }
}

const emma = book({ id: 1, title: "Emma" });
const dune = book({ id: 2, title: "Dune" });
const momo = book({ id: 3, title: "Momo" });

test("an account without a vault starts empty and the first save creates it", async () => {
  const server = new FakeServer();
  const store = new VaultStore(server, { now: () => 42 });
  assert.equal(store.getState().status, "loading");
  await store.load();
  assert.equal(store.getState().status, "idle");
  assert.equal(store.getState().revision, 0);
  assert.equal(store.getState().vault.books.length, 0);

  await store.mutate(addBook(emma, [], 1));
  assert.equal(server.revision, 1);
  assert.deepEqual(server.titles(), ["Emma"]);
  assert.equal(server.payload!.exportedAt, 42);
  assert.equal(store.getState().revision, 1);
  assert.equal(store.getState().status, "saved");
  assert.equal(store.getState().pending, 0);
});

test("a change is shown at once, before the server has answered", async () => {
  const server = new FakeServer();
  const store = new VaultStore(server);
  await store.load();
  const saving = store.mutate(addBook(emma, [], 1));
  assert.deepEqual(
    store.getState().vault.books.map((b) => b.title),
    ["Emma"],
  );
  assert.equal(store.getState().status, "saving");
  assert.equal(server.revision, 0);
  await saving;
  assert.equal(store.getState().status, "saved");
});

test("when somebody else saved first, the change is applied to their document", async () => {
  const server = new FakeServer();
  const store = new VaultStore(server);
  await store.load();
  await store.mutate(addBook(emma, [], 1));

  // The phone adds a book and rates Emma while this tab still holds revision 1.
  server.beforePush = () => server.saveFromElsewhere((v) => modifyBook(1, (b) => ({ ...b, rating: 4 }), 5)(addBook(dune, [], 5)(v)));
  await store.mutate(modifyBook(1, (b) => ({ ...b, review: "Lovely." }), 6));

  assert.equal(server.revision, 3);
  const saved = readVault(server.payload);
  assert.deepEqual(saved.books.map((b) => b.title).sort(), ["Dune", "Emma"]);
  const savedEmma = saved.books.find((b) => b.id === 1)!;
  // Neither change is lost: the phone's stars and this tab's review are both there.
  assert.equal(savedEmma.rating, 4);
  assert.equal(savedEmma.review, "Lovely.");
  assert.equal(store.getState().revision, 3);
  assert.equal(store.getState().vault.books.length, 2);
  assert.equal(store.getState().status, "saved");
});

test("changes made while a save is on its way are saved right after it", async () => {
  const server = new FakeServer();
  const store = new VaultStore(server);
  await store.load();
  const first = store.mutate(addBook(emma, [], 1));
  const second = store.mutate(addBook(dune, [], 2));
  const third = store.mutate(addBook(momo, [], 3));
  await Promise.all([first, second, third]);
  assert.deepEqual(server.titles(), ["Emma", "Dune", "Momo"]);
  // Not one save per change: the two that came later went together.
  assert.equal(server.pushes, 2);
  assert.equal(store.getState().pending, 0);
});

test("without a connection nothing is lost and the save is tried again", async () => {
  const server = new FakeServer();
  const store = new VaultStore(server);
  await store.load();
  server.offline = true;
  await store.mutate(addBook(emma, [], 1));
  assert.equal(store.getState().status, "error");
  assert.equal(store.getState().problem, "network");
  assert.equal(store.getState().pending, 1);
  // The reader still sees what they did.
  assert.equal(store.getState().vault.books.length, 1);
  await store.mutate(addBook(dune, [], 2));
  assert.equal(store.getState().pending, 2);

  server.offline = false;
  await store.flush();
  assert.deepEqual(server.titles(), ["Emma", "Dune"]);
  assert.equal(store.getState().status, "saved");
  assert.equal(store.getState().pending, 0);
});

test("a save whose answer got lost is not made twice", async () => {
  const server = new FakeServer();
  const store = new VaultStore(server);
  await store.load();
  server.loseAnswer = true;
  await store.mutate(addBook(emma, [], 1));
  // The server has the book, this tab does not know it yet.
  assert.equal(server.revision, 1);
  assert.equal(store.getState().status, "error");
  await store.flush();
  // The retry met a conflict, fetched, applied the change again, and the book is there once.
  assert.deepEqual(server.titles(), ["Emma"]);
  assert.equal(store.getState().vault.books.length, 1);
  assert.equal(store.getState().pending, 0);
});

test("looking for news is cheap and brings the phone's changes", async () => {
  const server = new FakeServer();
  const store = new VaultStore(server);
  await store.load();
  await store.mutate(addBook(emma, [], 1));
  let notified = 0;
  store.subscribe(() => notified++);

  await store.refresh();
  assert.equal(notified, 0);

  server.saveFromElsewhere((v) => addBook(dune, [], 5)(v));
  await store.refresh();
  assert.equal(notified, 1);
  assert.equal(store.getState().revision, 2);
  assert.deepEqual(
    store.getState().vault.books.map((b) => b.title),
    ["Emma", "Dune"],
  );

  // No connection while looking is not worth a word.
  server.offline = true;
  await store.refresh();
  assert.equal(store.getState().status, "saved");
});

test("a save that keeps meeting conflicts gives up for now and keeps the change", async () => {
  const server = new FakeServer();
  const store = new VaultStore(server, { maxConflicts: 2 });
  await store.load();
  // Somebody saves before each of our attempts.
  const meddle = () => {
    server.saveFromElsewhere((v) => v);
    server.beforePush = meddle;
  };
  server.beforePush = meddle;
  await store.mutate(addBook(emma, [], 1));
  assert.equal(store.getState().status, "error");
  assert.equal(store.getState().problem, "conflict");
  assert.equal(store.getState().pending, 1);
  server.beforePush = null;
  await store.flush();
  assert.deepEqual(server.titles(), ["Emma"]);
});

test("a first fetch that fails is told apart from an empty library", async () => {
  const server = new FakeServer();
  server.offline = true;
  const store = new VaultStore(server);
  await store.load();
  assert.equal(store.getState().status, "failed");
  // What the reader does meanwhile waits, and is not saved over a library nobody has seen.
  await store.mutate(addBook(emma, [], 1));
  assert.equal(server.pushes, 0);
  server.offline = false;
  server.saveFromElsewhere((v) => addBook(dune, [], 5)(v));
  await store.load();
  await store.settled();
  assert.deepEqual(server.titles().sort(), ["Dune", "Emma"]);
});

test("saved tells the page what the server now holds", async () => {
  const server = new FakeServer();
  const seen: number[] = [];
  const store = new VaultStore(server, { onSaved: (vault) => seen.push(vault.books.length) });
  await store.load();
  await store.mutate(addBook(emma, [], 1));
  await store.mutate(addBook(dune, [], 2));
  assert.deepEqual(seen, [1, 2]);
});

test("an answer that was overtaken by a save is not taken for news", async () => {
  const server = new FakeServer();
  const store = new VaultStore(server);
  await store.load();
  await store.mutate(addBook(emma, [], 1));
  // The look goes out, and before its answer is back a change is made and saved.
  const looking = store.refresh();
  const saving = store.mutate(addBook(dune, [], 2));
  await Promise.all([looking, saving]);
  assert.equal(store.getState().revision, 2);
  assert.deepEqual(
    store.getState().vault.books.map((b) => b.title),
    ["Emma", "Dune"],
  );
  // The next change is saved without having to start over.
  const pullsBefore = server.pulls;
  await store.mutate(addBook(momo, [], 3));
  assert.equal(server.revision, 3);
  assert.equal(server.pulls, pullsBefore);
});

test("a tab that comes back is told so twice, and asks once", async () => {
  const server = new FakeServer();
  const store = new VaultStore(server);
  await store.load();
  await store.mutate(addBook(emma, [], 1));
  server.saveFromElsewhere((v) => addBook(dune, [], 5)(v));
  server.pulls = 0;
  // "visibilitychange" and "focus" come one right after the other.
  await Promise.all([store.refresh(), store.refresh()]);
  assert.equal(server.pulls, 1);
  assert.equal(store.getState().vault.books.length, 2);
  // The next look asks again.
  await store.refresh();
  assert.equal(server.pulls, 2);
  // So does a library that could not be opened: both wait for the same answer.
  const closed = new VaultStore(server);
  server.pulls = 0;
  await Promise.all([closed.load(), closed.load(true)]);
  assert.equal(server.pulls, 1);
  assert.equal(closed.getState().status, "idle");
});

test("one change gives the pages one new list of books, and saving it none", async () => {
  const server = new FakeServer();
  const store = new VaultStore(server, { now: () => 7 });
  await store.load();
  await store.mutate(addBook(emma, [], 1));
  const lists = new Set<unknown>();
  store.subscribe(() => lists.add(store.getState().vault.books));
  await store.mutate(modifyBook(1, (b) => ({ ...b, rating: 5 }), 2));
  assert.equal(store.getState().status, "saved");
  assert.equal(lists.size, 1);
  const shown = store.getState().vault;
  // The next change starts from what is shown, and what else was there is still the same.
  await store.mutate(addBook(dune, [], 3));
  assert.equal(store.getState().vault.books[0], shown.books[0]);
  assert.deepEqual(readVault(server.payload).books, store.getState().vault.books);
  // Changes that were made while a save was on its way are not counted anew either.
  const first = store.mutate(modifyBook(1, (b) => ({ ...b, rating: 4 }), 4));
  const second = store.mutate(modifyBook(2, (b) => ({ ...b, rating: 3 }), 5));
  const both = store.getState().vault;
  await Promise.all([first, second]);
  assert.equal(store.getState().vault, both);
  assert.deepEqual(readVault(server.payload).books.map((b) => b.rating), [4, 3]);
});

test("a change that changes nothing is not saved", async () => {
  const server = new FakeServer();
  const store = new VaultStore(server);
  await store.load();
  await store.mutate(addBook({ ...emma, coverUrl: "https://covers.example.org/1.jpg" }, [], 1));
  const pushes = server.pushes;
  let told = 0;
  store.subscribe(() => told++);
  // A cover that was looked up for a book that has one by now.
  await store.mutate(fillCovers([{ bookId: 1, url: "https://covers.example.org/2.jpg" }]));
  assert.equal(server.pushes, pushes);
  assert.equal(told, 0);
  assert.equal(store.getState().status, "saved");

  // The same when it turns out on the way: the phone gave the book its cover first.
  await store.mutate(addBook(dune, [], 3));
  server.beforePush = () => server.saveFromElsewhere((v) => fillCovers([{ bookId: 2, url: "https://covers.example.org/phone.jpg" }])(v));
  const revision = server.revision;
  await store.mutate(fillCovers([{ bookId: 2, url: "https://covers.example.org/3.jpg" }]));
  // One more revision, the one of the phone. None of ours on top of it.
  assert.equal(server.revision, revision + 1);
  assert.equal(store.getState().status, "saved");
  assert.equal(store.getState().pending, 0);
  assert.equal(store.getState().vault.books[1].coverUrl, "https://covers.example.org/phone.jpg");
});

test("before the library is open a change is kept, whatever it does to an empty one", async () => {
  const server = new FakeServer();
  server.saveFromElsewhere((v) => addBook(emma, [], 1)(v));
  const store = new VaultStore(server);
  const loading = store.load();
  await store.mutate(fillCovers([{ bookId: 1, url: "https://covers.example.org/1.jpg" }]));
  await loading;
  await store.settled();
  assert.equal(readVault(server.payload).books[0].coverUrl, "https://covers.example.org/1.jpg");
});

once("how long to wait depends on how often it failed, and on why", () => {
  assert.deepEqual([1, 2, 3, 4, 5, 6, 7, 50].map((failures) => retryAfter("network", failures)), [8_000, 16_000, 32_000, 64_000, 128_000, 256_000, 300_000, 300_000]);
  assert.equal(retryAfter("http_500", 2), 16_000);
  assert.equal(retryAfter("too_large", 1), null);
  assert.equal(retryAfter("bad_request", 1), null);
});

test("a save that fails is tried again less and less often, and not at all when it would be refused again", async () => {
  const server = new FakeServer();
  const refusals: string[] = ["too_large", "too_large"];
  const [push, patch] = [server.push.bind(server), server.patch.bind(server)];
  const refuse = () => {
    const refusal = refusals.shift();
    if (refusal) throw new ServerError(refusal);
  };
  server.push = async (payload, expected) => (refuse(), push(payload, expected));
  server.patch = async (changes, expected) => (refuse(), patch(changes, expected));
  const store = new VaultStore(server);
  await store.load();
  await store.mutate(addBook(emma, [], 1));
  assert.deepEqual([store.getState().status, store.getState().problem, store.getState().failures], ["error", "too_large", 1]);
  // The look of every minute does not send the library again.
  await store.refresh();
  await store.settled();
  assert.equal(refusals.length, 1);
  // The next change does, and so does the reader. Once it works nothing has failed any more.
  await store.mutate(addBook(dune, [], 2));
  assert.equal(store.getState().failures, 2);
  await store.flush();
  assert.deepEqual([store.getState().status, store.getState().failures], ["saved", 0]);
  assert.deepEqual(server.titles(), ["Emma", "Dune"]);
});

test("once the connection is back, the look that finds it out saves what waited", async () => {
  const server = new FakeServer();
  const store = new VaultStore(server);
  await store.load();
  server.offline = true;
  await store.mutate(addBook(emma, [], 1));
  assert.equal(store.getState().problem, "network");
  server.offline = false;
  await store.refresh();
  await store.settled();
  assert.deepEqual(server.titles(), ["Emma"]);
});

test("a library that was closed saves nothing more, whoever is signed in by now", async () => {
  const server = new FakeServer();
  const ofAnna = new VaultStore(server);
  await ofAnna.load();
  await ofAnna.mutate(addBook(emma, [], 1));
  // Anna signs out while covers are still looked for. Ben signs in in the same tab, and by chance his library has the same revision.
  ofAnna.close();
  const ofBen = { ...emptyVault(), books: [dune] };
  server.payload = writeVault(ofBen);
  const pushes = server.pushes;
  const pulls = server.pulls;
  await ofAnna.mutate(fillCovers([{ bookId: 1, url: "https://covers.example.org/1.jpg" }]));
  await ofAnna.flush();
  await ofAnna.refresh();
  assert.equal(server.pushes, pushes);
  assert.equal(server.pulls, pulls);
  assert.deepEqual(server.titles(), ["Dune"]);
});

test("what comes back after the library was closed is not taken, and nobody is told of it", async () => {
  const server = new FakeServer();
  let saved = 0;
  const store = new VaultStore(server, { onSaved: () => saved++ });
  await store.load();
  const saving = store.mutate(addBook(emma, [], 1));
  assert.equal(store.close().length, 1);
  await saving;
  assert.equal(saved, 0);
});

test("changes that a sign-in which ended could not save are saved by the next one", async () => {
  const server = new FakeServer();
  const store = new VaultStore(server);
  await store.load();
  await store.mutate(addBook(emma, [], 1));
  const [push, patch] = [server.push.bind(server), server.patch.bind(server)];
  server.push = server.patch = async () => {
    throw new ServerError("signed_out");
  };
  await store.mutate(modifyBook(1, (b) => ({ ...b, review: "A long review, just typed." }), 2));
  assert.equal(store.getState().problem, "signed_out");
  leaveBehind("anna", store.close());
  assert.equal(anythingLeft(), true);

  // Somebody else finds nothing of it.
  assert.deepEqual(takeUp("ben"), []);
  // Meanwhile the phone saved something, and then Anna signs in again.
  server.push = push;
  server.patch = patch;
  server.saveFromElsewhere((v) => addBook(dune, [], 3)(v));
  const next = new VaultStore(server);
  next.open(takeUp("anna"));
  assert.equal(anythingLeft(), false);
  assert.equal(next.getState().pending, 1);
  await next.load();
  await next.settled();
  const kept = readVault(server.payload).books;
  assert.deepEqual(kept.map((b) => [b.title, b.review]), [["Emma", "A long review, just typed."], ["Dune", ""]]);
  // Handed over once.
  assert.deepEqual(takeUp("anna"), []);
});

test("the store says when it last learned what the server holds", async () => {
  let clock = 100;
  const server = new FakeServer();
  const store = new VaultStore(server, { now: () => clock });
  assert.equal(store.getState().asOf, 0);
  await store.load();
  assert.equal(store.getState().asOf, 100);
  clock = 200;
  await store.refresh();
  assert.equal(store.getState().asOf, 200);
  clock = 300;
  server.offline = true;
  await store.refresh();
  assert.equal(store.getState().asOf, 200);
});

// ---- what changed, and nothing else ----

const LONG = "word ".repeat(170);
const shelf = (count: number) => Array.from({ length: count }, (_, i) => book({ id: i + 1, title: `Book ${i}`, authors: `Author ${i % 40}`, isbn: `978${1_000_000_000 + i}`, description: LONG, pageCount: 300, addedAt: 1_700_000_000_000 + i, updatedAt: 1_700_000_000_000 }));

async function opened(count: number, kind: number, heard = kind) {
  schema = kind;
  const server = new FakeServer();
  server.saveFromElsewhere((v) => ({ ...v, books: shelf(count) }), true);
  const store = new VaultStore(server);
  store.speaks(heard);
  await store.load();
  Object.assign(server, { sent: 0, received: 0, log: [] });
  return { server, store };
}

once("a star is a kilobyte, however large the library is", async () => {
  for (const count of [300, 2_000]) {
    const star = modifyBook(7, (b) => ({ ...b, rating: 5 }), 1_700_000_000_001);
    const old = await opened(count, 4);
    await old.store.mutate(star);
    const now = await opened(count, 6);
    await now.store.mutate(star);
    assert.deepEqual([old.server.log, now.server.log], [["save all"], ["save changes"]]);
    assert.ok(now.server.sent < 1_500, String(now.server.sent));
    assert.ok(old.server.sent > count * 1_000);
    // Both servers hold the same library afterwards, and so does the page.
    assert.deepEqual({ ...readVault(now.server.payload), exportedAt: 0 }, { ...readVault(old.server.payload), exportedAt: 0 });
    assert.deepEqual(readVault(now.server.payload).books, now.store.getState().vault.books);
    // The phone gives a star: the page fetches that, and draws the one book anew.
    const before = now.store.getState().vault.books;
    now.server.saveFromElsewhere((v) => modifyBook(9, (b) => ({ ...b, rating: 4 }), 2)(v));
    now.server.saveFromElsewhere((v) => modifyBook(10, (b) => ({ ...b, rating: 3 }), 3)(v));
    await now.store.refresh();
    assert.equal(now.server.log.pop(), "pull changes");
    assert.ok(now.server.received < 3_000, String(now.server.received));
    const after = now.store.getState().vault.books;
    assert.deepEqual([after[8].rating, after[9].rating], [4, 3]);
    assert.equal(after.filter((b, i) => b !== before[i]).length, 2);
  }
});

once("a large change is sent as a whole library, and the one after it in parts again", async () => {
  const { server, store } = await opened(50, 6);
  await store.mutate((v) => ({ ...v, books: v.books.map((b) => ({ ...b, updatedAt: 5 })) }));
  await store.mutate(modifyBook(7, (b) => ({ ...b, rating: 5 }), 6));
  await store.mutate((v) => ({ ...v, books: v.books.filter((b) => b.id > 40) }));
  assert.deepEqual(server.log, ["save all", "save changes", "save changes"]);
  assert.deepEqual(readVault(server.payload).books, store.getState().vault.books);
});

once("two devices that change the library at the same time only exchange what each did", async () => {
  const { server, store } = await opened(300, 6);
  server.beforePush = () => server.saveFromElsewhere((v) => modifyBook(3, (b) => ({ ...b, review: "From the phone." }), 2)(v));
  await store.mutate(modifyBook(4, (b) => ({ ...b, rating: 5 }), 3));
  assert.deepEqual(server.log, ["pull changes", "save changes"]);
  const saved = readVault(server.payload).books;
  assert.deepEqual([saved[2].review, saved[3].rating], ["From the phone.", 5]);
  assert.deepEqual(saved, store.getState().vault.books);
});

once("an older server is never told of things it does not know", async () => {
  const { server, store } = await opened(50, 4);
  await store.mutate(modifyBook(7, (b) => ({ ...b, rating: 5 }), 1));
  server.saveFromElsewhere((v) => modifyBook(9, (b) => ({ ...b, rating: 4 }), 2)(v));
  await store.refresh();
  assert.deepEqual(server.log, ["save all", "pull all"]);
  assert.equal(store.getState().vault.books[8].rating, 4);
});

once("a server that went back to an older version is spoken to as one, and nothing is lost", async () => {
  // The page heard that changes are taken. Meanwhile an older server is there again.
  const saving = await opened(50, 4, 6);
  await saving.store.mutate(modifyBook(7, (b) => ({ ...b, rating: 5 }), 1));
  assert.deepEqual(saving.server.log, ["save all"]);
  assert.equal(saving.store.getState().status, "saved");
  const looking = await opened(50, 4, 6);
  looking.server.saveFromElsewhere((v) => modifyBook(9, (b) => ({ ...b, rating: 4 }), 2)(v));
  await looking.store.refresh();
  assert.deepEqual(looking.server.log, ["pull all"]);
  assert.equal(looking.store.getState().vault.books[8].rating, 4);
});

once("a server that can make nothing of a change alone gets the whole library", async () => {
  const { server, store } = await opened(50, 6);
  const patch = server.patch.bind(server);
  server.patch = async () => {
    throw new ServerError("bad_request");
  };
  await store.mutate(modifyBook(7, (b) => ({ ...b, rating: 5 }), 1));
  assert.deepEqual([server.log, store.getState().status, store.getState().pending], [["save all"], "saved", 0]);
  // That was these parts, and not every one: the next change goes alone again.
  server.patch = patch;
  await store.mutate(modifyBook(8, (b) => ({ ...b, rating: 4 }), 2));
  assert.deepEqual(server.log, ["save all", "save changes"]);
  assert.deepEqual(readVault(server.payload).books.slice(6, 8).map((b) => b.rating), [5, 4]);
});

once("when the numbers do not fit, all of it is saved once, or fetched once", async () => {
  const { server, store } = await opened(50, 6);
  // The server has a book this page knows nothing of, and neither side noticed.
  server.payload = { ...server.payload!, books: [...(server.payload!.books as unknown[]), { id: 999, title: "Nobody knows" }] };
  await store.mutate(modifyBook(7, (b) => ({ ...b, rating: 5 }), 1));
  assert.deepEqual(server.log, ["save changes", "save all"]);
  assert.equal(store.getState().revision, server.revision);
  assert.deepEqual(readVault(server.payload).books, store.getState().vault.books);

  // The other way round: what changed does not make the library that the server has.
  server.log = [];
  server.saveFromElsewhere((v) => modifyBook(9, (b) => ({ ...b, rating: 4 }), 2)(v));
  server.payload = { ...server.payload!, books: [...(server.payload!.books as unknown[]), { id: 999, title: "Nobody knows" }] };
  await store.refresh();
  assert.deepEqual(server.log, ["pull changes", "pull all"]);
  assert.equal(store.getState().vault.books.length, 51);
});

once("a library no phone can open is saved as a whole once, and can be opened again", async () => {
  const { server, store } = await opened(50, 6);
  server.payload = { ...server.payload!, books: (server.payload!.books as Record<string, unknown>[]).map((b) => (b.id === 3 ? { ...b, pageCount: 9_780_140_449_136 } : b)) };
  server.revision++;
  server.patches.clear();
  await store.refresh();
  // A change of another book would leave the number where it is.
  server.log = [];
  await store.mutate(modifyBook(7, (b) => ({ ...b, rating: 5 }), 1));
  await store.mutate(modifyBook(8, (b) => ({ ...b, rating: 5 }), 2));
  assert.deepEqual(server.log, ["save all", "save changes"]);
  assert.equal(readVault(server.payload).books[2].pageCount, 0);
});

once("a library no phone can open is mended at whichever visit something is changed", async () => {
  const keeper = pocket();
  const server = new FakeServer();
  server.saveFromElsewhere((v) => ({ ...v, books: shelf(50) }), true);
  server.payload = { ...server.payload!, books: (server.payload!.books as Record<string, unknown>[]).map((b) => (b.id === 3 ? { ...b, pageCount: 9_780_140_449_136 } : b)) };
  // Only looked at. What the browser kept of it would be without the number, and the next visit would see nothing wrong.
  const first = new Store(server, { keeper });
  first.speaks(6);
  await first.load();
  assert.equal(keeper.content, null);
  const second = new Store(server, { keeper });
  second.speaks(6);
  await second.load();
  server.log = [];
  await second.mutate(modifyBook(7, (b) => ({ ...b, rating: 5 }), 4));
  assert.deepEqual(server.log, ["save all"]);
  assert.equal(readVault(server.payload).books[2].pageCount, 0);
  assert.equal(keeper.content!.revision, server.revision);
});

once("a look at everything says whether the library is another one, and only then is it fetched", async () => {
  const { server, store } = await opened(20, 6);
  await store.hear(server.revision, 500);
  assert.equal(store.getState().asOf, 500);
  assert.deepEqual(server.log, []);
  server.saveFromElsewhere((v) => modifyBook(9, (b) => ({ ...b, rating: 4 }), 2)(v));
  await store.hear(server.revision, 600);
  assert.deepEqual(server.log, ["pull changes"]);
  // When it was saved, and that it was not saved from here, is what friends are told by.
  assert.equal(store.getState().adoptedAt, server.at);
  await store.mutate(modifyBook(9, (b) => ({ ...b, rating: 5 }), 3));
  assert.equal(store.getState().adoptedAt, 0);
  // A server that does not say is asked.
  server.log = [];
  await store.hear(null, 700);
  assert.deepEqual(server.log, ["pull nothing"]);
  // What only waited for the connection goes as soon as anything is heard.
  server.offline = true;
  await store.mutate(modifyBook(9, (b) => ({ ...b, rating: 1 }), 4));
  server.offline = false;
  await store.hear(store.getState().revision, 800);
  await store.settled();
  assert.equal(readVault(server.payload).books[8].rating, 1);
});

// ---- from one visit to the next ----

/** What a browser keeps, without the browser. */
function pocket(content: KeptVault | null = null) {
  return {
    content,
    read: async function (this: { content: KeptVault | null }) {
      return this.content;
    },
    write(kept: () => KeptVault | null) {
      this.content = kept();
    },
  };
}

test("a second visit only asks whether there is anything newer", async () => {
  const keeper = pocket();
  const server = new FakeServer();
  server.saveFromElsewhere((v) => ({ ...v, books: shelf(300) }), true);
  const first = new VaultStore(server, { keeper });
  await first.load();
  await first.mutate(modifyBook(7, (b) => ({ ...b, rating: 5 }), 1));
  assert.equal(keeper.content!.revision, 2);

  Object.assign(server, { received: 0, log: [] });
  const second = new Store(server, { keeper });
  const loading = second.load();
  // Nothing of it is shown before the server has spoken.
  await Promise.resolve();
  assert.equal(second.getState().status, "loading");
  assert.equal(second.getState().vault.books.length, 0);
  await loading;
  assert.deepEqual([second.getState().status, second.getState().revision, server.received], ["idle", 2, 0]);
  assert.deepEqual(second.getState().vault.books, first.getState().vault.books);
  // The next change is saved as if the library had been fetched.
  await second.mutate(modifyBook(8, (b) => ({ ...b, rating: 4 }), 2));
  assert.deepEqual(readVault(server.payload).books.slice(6, 8).map((b) => b.rating), [5, 4]);
  assert.equal(keeper.content!.revision, 3);

  // The phone changed something in the meantime.
  Object.assign(server, { received: 0, log: [] });
  server.saveFromElsewhere((v) => modifyBook(9, (b) => ({ ...b, rating: 3 }), 3)(v));
  const third = new Store(server, { keeper });
  await third.load();
  assert.deepEqual(server.log, [schema >= 6 ? "pull changes" : "pull all"]);
  assert.equal(third.getState().vault.books[8].rating, 3);
  assert.equal(keeper.content!.revision, 4);
});

test("what was kept is never shown instead of what is there, and never saved over it", async () => {
  const keeper = pocket();
  const server = new FakeServer();
  server.saveFromElsewhere((v) => addBook(emma, [], 1)(v), true);
  await new VaultStore(server, { keeper }).load();
  const kept = keeper.content!;

  // Without a connection there is nothing to show, and what the reader does waits.
  server.offline = true;
  const offline = new VaultStore(server, { keeper: pocket(kept) });
  await offline.load();
  assert.equal(offline.getState().status, "failed");
  await offline.mutate(addBook(momo, [], 2));
  server.offline = false;
  await offline.load(true);
  await offline.settled();
  assert.deepEqual(server.titles(), ["Emma", "Momo"]);

  // The account was emptied and began anew, and by chance it is at the same number again.
  const anew = new FakeServer();
  anew.saveFromElsewhere((v) => addBook(dune, [], 5)(v), true);
  anew.at = 99_999;
  const other = new VaultStore(anew, { keeper: pocket(kept) });
  await other.load();
  assert.deepEqual(other.getState().vault.books.map((b) => b.title), ["Dune"]);

  // It was emptied and nothing was saved since.
  const emptied = pocket(kept);
  const nothing = new VaultStore(new FakeServer(), { keeper: emptied });
  await nothing.load();
  assert.deepEqual([nothing.getState().status, nothing.getState().vault.books.length, emptied.content], ["idle", 0, null]);
});

test("what was kept and cannot be read is not there", async () => {
  const server = new FakeServer();
  server.saveFromElsewhere((v) => addBook(emma, [], 1)(v), true);
  const kept: KeptVault = { revision: 1, at: server.at, schema, text: JSON.stringify(server.payload) };
  const broken: (KeptVault | null)[] = [null, { ...kept, text: "{" }, { ...kept, text: "{}" }, { ...kept, text: '{"format":9}' }, { ...kept, revision: 0 }, { ...kept, text: kept.text.replace('"Emma"', "7") }];
  for (const content of broken) {
    const store = new VaultStore(server, { keeper: pocket(content) });
    await store.load();
    assert.deepEqual([store.getState().status, store.getState().vault.books.map((b) => b.title)], ["idle", ["Emma"]]);
  }
  const angry = {
    read: () => Promise.reject(new Error("no")),
    write: () => undefined,
  };
  const store = new VaultStore(server, { keeper: angry });
  await store.load();
  assert.equal(store.getState().status, "idle");
});
