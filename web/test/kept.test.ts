// What the browser keeps between two visits: for one account, until it signs out, and never in the way.

import assert from "node:assert/strict";
import { test } from "node:test";
import { Keeper, forgetKept } from "../src/lib/kept.ts";
import type { KeptVault } from "../src/lib/sync.ts";
import { FakeDatabase } from "./helpers.ts";

const library = (text: string, revision = 3): KeptVault => ({ revision, at: 1000, schema: 6, text });
const shelf = (owner: string, text: string) => ({ owner, at: 5, text });

test("the library and the shelves of friends are there at the next visit", async () => {
  const database = new FakeDatabase();
  const keeper = new Keeper("anna", database.factory());
  assert.equal(await keeper.read(), null);
  assert.deepEqual(await keeper.readShelves(), []);
  let made = 0;
  for (const revision of [1, 2, 3]) keeper.write(() => (made++, library("books", revision)));
  keeper.writeShelf("ben", () => shelf("ben", "of Ben"));
  keeper.writeShelf("cora", () => shelf("cora", "of Cora"));
  await keeper.now();
  // Written once for three changes: it is megabytes each time.
  assert.equal(made, 1);
  const next = new Keeper("anna", database.factory());
  assert.deepEqual(await next.read(), library("books", 3));
  assert.deepEqual(await next.readShelves(), [shelf("ben", "of Ben"), shelf("cora", "of Cora")]);
  // A friend who is none any more, and an account that has no library any more.
  next.writeShelf("ben", () => null);
  next.write(() => null);
  await next.now();
  assert.deepEqual([await next.read(), await next.readShelves()], [null, [shelf("cora", "of Cora")]]);
});

test("somebody else who signs in finds nothing, and leaves nothing of the one before", async () => {
  const database = new FakeDatabase();
  const ofAnna = new Keeper("anna", database.factory());
  ofAnna.write(() => library("of Anna"));
  ofAnna.writeShelf("ben", () => shelf("ben", "of Ben"));
  await ofAnna.now();
  const ofCora = new Keeper("cora", database.factory());
  assert.deepEqual([await ofCora.read(), await ofCora.readShelves()], [null, []]);
  assert.deepEqual(database.keys(), []);
});

test("signing out takes everything away, also what was still on its way", async () => {
  const database = new FakeDatabase();
  const keeper = new Keeper("anna", database.factory());
  keeper.write(() => library("old"));
  await keeper.now();
  keeper.write(() => library("new"));
  const writing = keeper.now();
  await Promise.all([forgetKept({ factory: database.factory() }), writing]);
  keeper.write(() => library("newer still"));
  await keeper.now();
  await forgetKept({ factory: database.factory() });
  assert.deepEqual(database.keys(), []);
  // Who signs in after that begins anew.
  const next = new Keeper("anna", database.factory());
  next.write(() => library("of the next visit"));
  await next.now();
  assert.equal((await next.read())?.text, "of the next visit");
});

test("a library that was closed writes nothing more", async () => {
  const database = new FakeDatabase();
  const keeper = new Keeper("anna", database.factory());
  keeper.write(() => library("books"));
  keeper.close();
  await keeper.now();
  assert.deepEqual(database.keys(), []);
  keeper.open();
  keeper.write(() => library("books"));
  await keeper.now();
  assert.equal(database.keys().length, 1);
});

test("a browser that keeps nothing, says no or never answers is no obstacle", async () => {
  const none = new Keeper("anna", undefined);
  none.write(() => library("books"));
  await none.now();
  assert.deepEqual([await none.read(), await none.readShelves()], [null, []]);
  await forgetKept({ factory: undefined });

  const broken = new FakeDatabase();
  broken.broken = true;
  const refused = new Keeper("anna", broken.factory());
  refused.write(() => library("books"));
  await refused.now();
  assert.deepEqual([await refused.read(), await refused.readShelves()], [null, []]);

  const silent = new FakeDatabase();
  silent.hangs = true;
  const waiting = new Keeper("anna", silent.factory());
  const started = Date.now();
  // Signing out takes all of it away first, and must not wait for ever either.
  assert.deepEqual(await Promise.all([waiting.read(), waiting.readShelves(), forgetKept({ factory: silent.factory() })]), [null, [], undefined]);
  assert.ok(Date.now() - started < 3_000);
});

test("a visitor's browser is not given a database only to have it emptied", async () => {
  const database = new FakeDatabase();
  await forgetKept({ onlyWhereKnown: true, factory: database.factory() });
  assert.equal(database.exists, false);
  // One that cannot say whether there is one is left alone for a visitor, and emptied for whoever signs out.
  const quiet = { ...database.factory(), databases: undefined } as unknown as IDBFactory;
  await forgetKept({ onlyWhereKnown: true, factory: quiet });
  assert.equal(database.exists, false);
  await forgetKept({ factory: quiet });
  assert.equal(database.exists, true);
});

test("what stands there and is none of ours counts as nothing", async () => {
  const database = new FakeDatabase();
  const keeper = new Keeper("anna", database.factory());
  await keeper.read();
  for (const value of ["text", 7, {}, { revision: "3", at: 1, schema: 6, text: "x" }, { revision: 3, at: 1, schema: 6 }]) {
    database.kept.set(JSON.stringify(["anna", "library"]), value);
    database.kept.set(JSON.stringify(["anna", "shelf", "ben"]), value);
    assert.deepEqual([await keeper.read(), await keeper.readShelves()], [null, []]);
  }
});
