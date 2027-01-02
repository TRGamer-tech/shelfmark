// Whose sign-in a browser keeps, and whom a link has to ask before it signs in somebody else (lib/supabase/here.ts).

import assert from "node:assert/strict";
import { test } from "node:test";
import { createClient } from "@supabase/supabase-js";
import { dropSpent, forgetLast, holderOf, keptSignIn, rememberLast, strangerIn } from "../src/lib/supabase/here.ts";

const ANNA = { id: "1f0c2a34-0000-4000-8000-000000000001", email: "anna@example.org" };
const BEN = { id: "9b7d5e61-0000-4000-8000-000000000002", email: "j\u00FCrg.ben@example.org" };

const part = (value: unknown) => Buffer.from(JSON.stringify(value)).toString("base64url");
const tokenOf = ({ id, email }: { id: string; email: string }) => `${part({ alg: "HS256" })}.${part({ sub: id, email, exp: 1_900_000_000 })}.x`;

/** The storage of a browser. */
function browser() {
  const kept = new Map<string, string>();
  const memory = { getItem: (key: string) => kept.get(key) ?? null, setItem: (key: string, value: string) => void kept.set(key, value), removeItem: (key: string) => void kept.delete(key) };
  return {
    kept,
    memory: () => memory,
    signIn: (who: typeof ANNA) => {
      kept.set("shelfmark.auth", JSON.stringify({ access_token: tokenOf(who), refresh_token: "r", expires_at: 1_900_000_000, user: who }));
      rememberLast(() => memory, who.id);
    },
    signOut: () => kept.delete("shelfmark.auth"),
  };
}

const locked = (): never => {
  throw new Error("the storage is switched off");
};

test("a token says whose it is, and what is none says nothing", () => {
  assert.deepEqual(holderOf(tokenOf(BEN)), BEN);
  for (const broken of ["", "made.up.token", "a.b", `${part({})}.${part({ email: "x" })}.x`, `${part({})}.${part(null)}.x`]) assert.equal(holderOf(broken), null, broken);
});

test("a link of the same account, or in a browser nobody was ever signed in with, asks nobody", () => {
  const fresh = browser();
  assert.equal(strangerIn(tokenOf(ANNA), fresh.memory), null);
  fresh.signIn(ANNA);
  assert.equal(strangerIn(tokenOf(ANNA), fresh.memory), null);
  fresh.signOut();
  assert.equal(strangerIn(tokenOf(ANNA), fresh.memory), null, "a new password, asked for after signing out");
  // What the server has to judge is left to the server.
  assert.equal(strangerIn("made.up.token", fresh.memory), null);
  assert.equal(strangerIn(tokenOf(ANNA), locked), null);
});

test("a link of somebody else asks first, whoever is signed in here or was the last time", () => {
  const annas = browser();
  annas.signIn(ANNA);
  assert.deepEqual(strangerIn(tokenOf(BEN), annas.memory), { email: BEN.email, here: ANNA.email });
  annas.signOut();
  assert.deepEqual(strangerIn(tokenOf(BEN), annas.memory), { email: BEN.email, here: "" });
  // What is kept for that names nobody.
  assert.deepEqual(Array.from(annas.kept), [["shelfmark.last", "1f0c2a34"]]);
  forgetLast(annas.memory);
  assert.equal(strangerIn(tokenOf(BEN), annas.memory), null, "the account is deleted");
});

test("the sign-in that is kept is read without asking anybody, and what is broken is none", () => {
  const annas = browser();
  assert.equal(keptSignIn(annas.memory), null);
  annas.signIn(ANNA);
  assert.deepEqual(keptSignIn(annas.memory), { ...ANNA, endsAt: 1_900_000_000_000 });
  for (const broken of ["", "{", "null", "7", '{"user":{}}']) {
    annas.kept.set("shelfmark.auth", broken);
    assert.equal(keptSignIn(annas.memory), null, broken);
  }
  assert.equal(keptSignIn(locked), null);
});

test("whoever signs out in the morning without a connection is signed out at once", async () => {
  const annas = browser();
  annas.signIn(ANNA);
  const night = 1_900_000_000_000 + 8 * 3_600_000;
  // One that is good for a while yet is left to the client, which tells the server as well.
  dropSpent(annas.memory, 1_900_000_000_000 - 600_000);
  assert.notEqual(keptSignIn(annas.memory), null);
  const kept = JSON.parse(annas.kept.get("shelfmark.auth")!) as Record<string, unknown>;
  annas.kept.set("shelfmark.auth", JSON.stringify({ ...kept, expires_at: Math.floor(Date.now() / 1000) - 8 * 3600 }));
  let asked = 0;
  const client = createClient("http://server.test", "key", {
    auth: { persistSession: true, autoRefreshToken: false, detectSessionInUrl: false, storageKey: "shelfmark.auth", storage: annas.memory() },
    global: {
      fetch: async () => {
        asked++;
        throw new TypeError("Failed to fetch");
      },
    },
  });
  const told: string[] = [];
  client.auth.onAuthStateChange((event) => void told.push(event));
  dropSpent(annas.memory, night);
  const began = Date.now();
  const { error } = await client.auth.signOut({ scope: "local" });
  assert.deepEqual([error, asked, annas.kept.has("shelfmark.auth"), told.includes("SIGNED_OUT")], [null, 0, false, true]);
  assert.ok(Date.now() - began < 2_000, "nobody waits for a server that is not there");
});
