// Saving by revision: what the website does when somebody else saved in between.

import assert from "node:assert/strict";
import { test } from "node:test";
import { emptyVault, readVault, writeVault } from "../src/lib/model.ts";
import { addBook, fillCovers, modifyBook } from "../src/lib/mutations.ts";
import { ServerError, VaultStore, anythingLeft, leaveBehind, retryAfter, takeUp } from "../src/lib/sync.ts";
import type { VaultApi } from "../src/lib/sync.ts";
import { book } from "./helpers.ts";

/** A server in memory that behaves like shelfmark_vault_pull and shelfmark_vault_push. */
class FakeServer implements VaultApi {
  revision = 0;
  payload: Record<string, unknown> | null = null;
  pushes = 0;
  pulls = 0;
  /** Set to make the next calls fail as if there were no connection. */
  offline = false;
  /** Runs before a push is looked at, to let "somebody else" save first. */
  beforePush: (() => void) | null = null;
  /** The push goes through but its answer gets lost on the way back. */
  loseAnswer = false;

  async pull(known: number) {
    // A real answer never arrives in the same instant.
    await Promise.resolve();
    this.pulls++;
    if (this.offline) throw new TypeError("fetch failed");
    return { revision: this.revision, payload: this.revision === known || this.revision === 0 ? null : structuredClone(this.payload) };
  }

  async push(payload: Record<string, unknown>, expected: number) {
    await Promise.resolve();
    this.pushes++;
    if (this.offline) throw new TypeError("fetch failed");
    const hook = this.beforePush;
    this.beforePush = null;
    hook?.();
    if (expected !== this.revision) throw new ServerError("conflict");
    this.payload = structuredClone(payload);
    this.revision++;
    if (this.loseAnswer) {
      this.loseAnswer = false;
      throw new TypeError("fetch failed");
    }
    return { revision: this.revision };
  }

  /** What another device does: fetch, change, save. */
  saveFromElsewhere(change: (vault: ReturnType<typeof emptyVault>) => ReturnType<typeof emptyVault>) {
    const current = this.payload ? readVault(this.payload) : emptyVault();
    this.payload = writeVault(change(current));
    this.revision++;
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
  await store.mutate(fillCovers([{ bookId: 1, url: "https://covers.example.org/2.jpg" }], 2));
  assert.equal(server.pushes, pushes);
  assert.equal(told, 0);
  assert.equal(store.getState().status, "saved");

  // The same when it turns out on the way: the phone gave the book its cover first.
  await store.mutate(addBook(dune, [], 3));
  server.beforePush = () => server.saveFromElsewhere((v) => fillCovers([{ bookId: 2, url: "https://covers.example.org/phone.jpg" }], 4)(v));
  const revision = server.revision;
  await store.mutate(fillCovers([{ bookId: 2, url: "https://covers.example.org/3.jpg" }], 5));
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
  await store.mutate(fillCovers([{ bookId: 1, url: "https://covers.example.org/1.jpg" }], 2));
  await loading;
  await store.settled();
  assert.equal(readVault(server.payload).books[0].coverUrl, "https://covers.example.org/1.jpg");
});

test("a save that fails is tried again less and less often, and not at all when it would be refused again", async () => {
  assert.deepEqual([1, 2, 3, 4, 5, 6, 7, 50].map((failures) => retryAfter("network", failures)), [8_000, 16_000, 32_000, 64_000, 128_000, 256_000, 300_000, 300_000]);
  assert.equal(retryAfter("http_500", 2), 16_000);
  assert.equal(retryAfter("too_large", 1), null);
  assert.equal(retryAfter("bad_request", 1), null);

  const server = new FakeServer();
  const refusals: string[] = ["too_large", "too_large"];
  const push = server.push.bind(server);
  server.push = async (payload, expected) => {
    const refusal = refusals.shift();
    if (refusal) throw new ServerError(refusal);
    return push(payload, expected);
  };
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
  await ofAnna.mutate(fillCovers([{ bookId: 1, url: "https://covers.example.org/1.jpg" }], 2));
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
  const push = server.push.bind(server);
  server.push = async () => {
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
