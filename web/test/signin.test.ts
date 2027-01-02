// How the calls to the server go about a sign-in: one that ran out is renewed, one that was ended is
// not, and nothing is done for somebody who is not signed in any more.

import assert from "node:assert/strict";
import { test } from "node:test";
import { createClient } from "@supabase/supabase-js";
import type { SupabaseClient } from "@supabase/supabase-js";
import { emptyVault, readVault, writeVault } from "../src/lib/model.ts";
import { addBook } from "../src/lib/mutations.ts";
import { askAfresh, call, heard, makeApi } from "../src/lib/supabase/api.ts";
import { readSyncAnswer } from "../src/lib/social.ts";
import { ServerError, VaultStore, reasonOf } from "../src/lib/sync.ts";
import { book } from "./helpers.ts";

const base64 = (value: unknown) => Buffer.from(JSON.stringify(value)).toString("base64url");

/** A server with a clock of its own, which ends a sign-in after an hour. What the browser keeps is [memory]. */
class ClockServer {
  now = Date.now();
  vaults = new Map<string, { revision: number; payload: unknown }>();
  renewals = 0;
  /** How the next renewals are answered. */
  renewal: "granted" | "refused" | "unreachable" | "busy" = "granted";
  /** Every token is refused, also one that was just given out. */
  deaf = false;
  /** Something on the way answers in the place of the server, with this number and a page of its own. */
  filter = 0;
  /** What was asked, with everything that was said. */
  asked: [string, Record<string, unknown>][] = [];
  fixed: unknown = null;
  memory = new Map<string, string>();
  client: SupabaseClient;

  constructor() {
    const memory = this.memory;
    this.client = createClient("http://server.test", "key", {
      auth: {
        persistSession: true,
        autoRefreshToken: false,
        storageKey: "k",
        storage: { getItem: (key) => memory.get(key) ?? null, setItem: (key, value) => void memory.set(key, value), removeItem: (key) => void memory.delete(key) },
      },
      global: { fetch: heard((input, init) => this.answer(String(input instanceof Request ? input.url : input), init)) },
    });
  }

  session(user: string) {
    const ends = Math.floor(this.now / 1000) + 3600;
    return {
      access_token: `${base64({ alg: "HS256" })}.${base64({ sub: user, exp: ends })}.x`,
      refresh_token: `${user} ${ends} ${this.renewals}`,
      token_type: "bearer",
      expires_in: 3600,
      expires_at: ends,
      user: { id: user, aud: "authenticated", app_metadata: {}, user_metadata: {}, created_at: "" },
    };
  }

  signIn(user: string) {
    this.memory.set("k", JSON.stringify(this.session(user)));
  }

  private async answer(url: string, init?: RequestInit): Promise<Response> {
    if (this.filter > 0) return new Response("<html>This address is blocked here.</html>", { status: this.filter, headers: { "Content-Type": "text/html; charset=utf-8" } });
    const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
    if (url.includes("/auth/v1/token")) {
      this.renewals++;
      if (this.renewal === "unreachable") throw new TypeError("fetch failed");
      if (this.renewal === "busy") return json({ code: 500, msg: "Database error" }, 500);
      if (this.renewal === "refused") return json({ code: 400, error_code: "refresh_token_not_found", msg: "Invalid Refresh Token: Refresh Token Not Found" }, 400);
      return json(this.session(String(JSON.parse(String(init?.body)).refresh_token).split(" ")[0]));
    }
    if (url.includes("/auth/v1/logout")) return new Response(null, { status: 204 });
    const token = (new Headers(init?.headers).get("authorization") ?? "").replace("Bearer ", "");
    const { sub, exp } = JSON.parse(Buffer.from(token.split(".")[1] ?? "e30", "base64url").toString()) as { sub: string; exp: number };
    if (this.deaf || exp * 1000 < this.now) return json({ code: "PGRST303", message: "JWT expired", details: null, hint: null }, 401);
    const vault = this.vaults.get(sub) ?? { revision: 0, payload: null };
    const asked = JSON.parse(String(init?.body)) as { p_known?: number; p_payload?: unknown; p_expected?: number };
    this.asked.push([url.split("/").pop()!, asked]);
    if (this.fixed !== null) return json(this.fixed);
    if (url.endsWith("shelfmark_vault_pull")) return json({ revision: vault.revision, payload: asked.p_known === vault.revision ? null : vault.payload });
    if (url.endsWith("shelfmark_vault_push")) {
      if (asked.p_expected !== vault.revision) return json({ code: "P0001", message: "shelfmark:conflict" }, 400);
      this.vaults.set(sub, { revision: vault.revision + 1, payload: asked.p_payload });
      return json({ revision: vault.revision + 1 });
    }
    return json({ who: sub });
  }

  titles(user: string): string[] {
    return readVault(this.vaults.get(user)?.payload).books.map((b) => b.title);
  }
}

const refused = (reason: string) => (error: unknown) => reasonOf(error) === reason && error instanceof ServerError;

test("on a computer whose clock is slow a sign-in that ran out on the server is renewed, and the edit is saved", async () => {
  const server = new ClockServer();
  server.signIn("anna");
  const store = new VaultStore(makeApi(server.client, "anna").vault);
  await store.load();
  await store.mutate(addBook(book({ id: 1, title: "Emma" }), [], 1));
  assert.equal(server.renewals, 0);
  // By the clock of the server the hour is over. The one of the computer, by which the client goes, says otherwise.
  server.now += 61 * 60_000;
  await store.mutate(addBook(book({ id: 2, title: "Dune" }), [], 2));
  assert.deepEqual([store.getState().status, store.getState().pending, server.renewals], ["saved", 0, 1]);
  assert.deepEqual(server.titles("anna"), ["Emma", "Dune"]);
});

test("only a renewal that is refused signs the reader out", async () => {
  const server = new ClockServer();
  const ask = () => call(server.client, "shelfmark_ping", {}, "anna");
  const late = () => {
    server.signIn("anna");
    server.now += 61 * 60_000;
  };
  late();
  server.renewal = "busy";
  await assert.rejects(ask, refused("network"));
  assert.notEqual(server.memory.get("k"), undefined, "the sign-in stays");

  late();
  server.renewal = "refused";
  await assert.rejects(ask, refused("signed_out"));

  // A token that is refused again although it was just given out is not asked for a third time.
  late();
  server.renewal = "granted";
  server.deaf = true;
  const before = server.renewals;
  await assert.rejects(ask, refused("signed_out"));
  assert.equal(server.renewals, before + 1);
});

test("nothing is asked for one account with the sign-in of another", async () => {
  const server = new ClockServer();
  server.vaults.set("anna", { revision: 7, payload: writeVault({ ...emptyVault(), books: [book({ id: 1, title: "Book of Anna" })] }) });
  server.vaults.set("ben", { revision: 7, payload: writeVault({ ...emptyVault(), books: [book({ id: 2, title: "Book of Ben" })] }) });
  server.signIn("anna");
  const ofAnna = makeApi(server.client, "anna");
  const store = new VaultStore(ofAnna.vault);
  await store.load();
  assert.deepEqual(await ofAnna.sync({}), { who: "anna" });
  // Ben signs in, in another tab for instance. The page of Anna has not noticed yet, and both libraries have the same revision.
  server.signIn("ben");
  await store.mutate(addBook(book({ id: 3, title: "Another of Anna" }), [], 1));
  assert.equal(store.getState().problem, "other_account");
  assert.deepEqual(server.titles("ben"), ["Book of Ben"]);
  await assert.rejects(ofAnna.sync({}), refused("other_account"));
  // What is asked for nobody in particular goes on as before.
  assert.deepEqual(await call(server.client, "shelfmark_ping"), { who: "ben" });
  // Nobody is signed in at all.
  server.memory.clear();
  await assert.rejects(ofAnna.sync({}), refused("signed_out"));
});

test("an older server is asked as ever, and only one that can is asked for changes", async () => {
  const server = new ClockServer();
  server.signIn("anna");
  const api = makeApi(server.client, "anna");
  server.fixed = { revision: 3, at: 7, payload: null };
  assert.deepEqual(await api.vault.pull(3), { revision: 3, at: 7, payload: null });
  await api.vault.pull(3, true);
  await api.sync({ ben: 5 });
  await api.sync({}, "mark");
  assert.deepEqual(server.asked, [
    ["shelfmark_vault_pull", { p_known: 3 }],
    ["shelfmark_vault_pull", { p_known: 3, p_patches: true }],
    ["shelfmark_sync", { p_known: { ben: 5 } }],
    ["shelfmark_sync", { p_known: {}, p_tag: "mark" }],
  ]);
  // What changed comes in place of the library. Something else there is as good as nothing, and then all of it is fetched.
  const patch = { set: { books: [{ id: 1 }] }, gone: {}, rest: {} };
  server.fixed = { revision: 4, at: 8, payload: null, patches: [patch], holds: { books: 1 } };
  assert.deepEqual(await api.vault.pull(3, true), { revision: 4, at: 8, payload: null, patches: [patch], holds: { books: 1 } });
  server.fixed = { revision: 4, at: 8, payload: null, patches: [patch, "later"], holds: { books: 1 } };
  assert.deepEqual(await api.vault.pull(2, true), { revision: 4, at: 8, payload: null, patches: [], holds: null });
  server.asked = [];
  server.fixed = { revision: 5, at: 9, holds: { books: 1 } };
  assert.deepEqual(await api.vault.patch!(patch, 4), { revision: 5, at: 9, holds: { books: 1 } });
  assert.deepEqual(await api.publishPatch({ ...patch, rest: { createdAt: 3 } }, 77), { at: 9, holds: { books: 1 } });
  assert.deepEqual(server.asked, [
    ["shelfmark_vault_patch", { p_expected: 4, p_set: patch.set, p_gone: {}, p_rest: {} }],
    ["shelfmark_publish_patch", { p_at: 77, p_set: patch.set, p_gone: {}, p_rest: { createdAt: 3 } }],
  ]);
  server.fixed = { names: ["a.jpg", 7] };
  assert.deepEqual(await api.coversShown(), ["a.jpg"]);
  // Half an emoji does not stop a question to a friend either.
  server.asked = [];
  server.fixed = {};
  await api.report({ person: "p", reason: "other", words: "no \ud83d way" });
  assert.equal(server.asked[0][1].p_words, "no  way");
});

test("the answer of a look says what the server can do, whichever server it is", () => {
  const old = readSyncAnswer({ id: "a", code: "C", name: "Anna", time: 5, friends: [], libraries: [], loans: [] });
  assert.deepEqual([old.same, old.tag, old.vault, old.shared, old.schema], [false, "", null, 0, 0]);
  const now = readSyncAnswer({ id: "a", time: 5, vault: 12, shared: 99, schema: 6, tag: "mark" });
  assert.deepEqual([now.same, now.tag, now.vault, now.shared, now.schema], [false, "mark", 12, 99, 6]);
  const same = readSyncAnswer({ same: true, tag: "mark", time: 6 });
  assert.deepEqual([same.same, same.tag, same.time, same.vault], [true, "mark", 6, null]);
});

test("the page of a filter on the way signs nobody out, whatever was asked", async () => {
  for (const status of [401, 403, 407, 511]) {
    const server = new ClockServer();
    server.signIn("anna");
    const ask = () => call(server.client, "shelfmark_ping", {}, "anna");
    server.filter = status;
    await assert.rejects(ask, refused("network"), `a question, ${status}`);
    // And where the sign-in has to be renewed first. The client tries that for a while (see below), so its clock is not waited for here.
    const { error } = await server.client.auth.updateUser({ password: "another one" });
    assert.equal(error?.status, 0, `the client itself takes it for no answer, ${status}`);
    assert.notEqual(server.memory.get("k"), undefined, "the sign-in stays");
    server.filter = 0;
    assert.deepEqual(await ask(), { who: "anna" }, "and the next question is answered");
  }
});

test("once the connection is back the sign-in is renewed when it is asked for, and not a minute later", async () => {
  const server = new ClockServer();
  const ask = () => call(server.client, "shelfmark_ping", {}, "anna");
  server.signIn("anna");
  server.now += 61 * 60_000;
  server.renewal = "busy";
  await assert.rejects(ask, refused("network"));
  // The server answers again. The client does not ask it: it keeps the failure (should it stop doing so one day, askAfresh can go).
  server.renewal = "granted";
  const before = server.renewals;
  await assert.rejects(ask, refused("network"));
  assert.equal(server.renewals, before);
  askAfresh(server.client);
  assert.deepEqual(await ask(), { who: "anna" });
  assert.equal(server.renewals, before + 1);
});
