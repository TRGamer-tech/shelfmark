// The calls the website makes to the server, see supabase/README.md. Everything goes
// through the functions named shelfmark_*, which act for the signed-in account only.

import { createClient } from "@supabase/supabase-js";
import type { SupabaseClient } from "@supabase/supabase-js";
import type { VaultVersion } from "../history.ts";
import { readVersions } from "../history.ts";
import type { Loan, LoanAction, LoanBook } from "../loans.ts";
import { readLoan } from "../loans.ts";
import type { Report } from "../report.ts";
import type { Patch, Tree } from "../patches.ts";
import { readPatch } from "../patches.ts";
import type { PullAnswer, VaultApi } from "../sync.ts";
import { ServerError } from "../sync.ts";
import { writableAll } from "../text.ts";
import type { ServerConfig } from "./config.ts";
import { renewalRefused, rpcError, signInExpired } from "./errors.ts";

/** A no. From the server it says something about the sign-in, and then it comes as JSON. */
const REFUSALS = new Set([401, 403, 407, 511]);

/**
 * [ask] for what the server says, and nobody else. A filter that looks into everything, in an office or a school, refuses
 * with a page of its own, and so does the guard in front of the server. That says nothing about the sign-in of the reader.
 * It counts as what it is, no connection to the server, and nobody is signed out by it.
 */
export function heard(ask: typeof fetch): typeof fetch {
  return async (input, init) => {
    const answer = await ask(input, init);
    if (REFUSALS.has(answer.status) && !/\bjson\b/i.test(answer.headers.get("Content-Type") ?? "")) throw new TypeError("Failed to fetch: something on the way to the server refused it");
    return answer;
  };
}

const clients = new Map<string, SupabaseClient>();

/** One client per server for the whole page: two of them would fight over the same remembered sign-in. */
export function makeClient(config: ServerConfig): SupabaseClient {
  const id = `${config.url}|${config.key}`;
  let client = clients.get(id);
  if (!client) {
    client = createClient(config.url, config.key, {
      // The sign-in behind the link of a mail is taken by the site itself (components/auth.tsx).
      // Left to the client, the address with the sign-in in it would stay in the history
      // of the browser, and the Back button would play the link again.
      auth: { persistSession: true, autoRefreshToken: true, detectSessionInUrl: false, storageKey: "shelfmark.auth" },
      global: { fetch: heard((input, init) => fetch(input, init)) },
    });
    clients.set(id, client);
  }
  return client;
}

/**
 * For whoever asks on purpose, or because the connection is back. The client keeps a renewal of the sign-in that failed for
 * a minute, and for so long it says "no connection" again without asking anybody. That is forgotten here.
 */
export function askAfresh(client: SupabaseClient): void {
  const auth = client.auth as unknown as { lastRefreshFailure?: unknown };
  if (auth.lastRefreshFailure) auth.lastRefreshFailure = null;
}

function asObject(value: unknown): Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value) ? (value as Record<string, unknown>) : {};
}

/**
 * The token of [userId], and of nobody else. One client serves the whole page, and it speaks for
 * whoever is signed in by now. A page that still has something to do for the last reader must not do
 * it in the library of the next one.
 */
async function tokenOf(client: SupabaseClient, userId: string): Promise<string> {
  const { data, error } = await client.auth.getSession();
  if (data.session) {
    if (data.session.user.id !== userId) throw new ServerError("other_account");
    return data.session.access_token;
  }
  throw new ServerError(error && !renewalRefused(error) ? "network" : "signed_out");
}

/**
 * Calls one of the functions, for [userId] alone where one is given. A refusal, or no connection,
 * is thrown as a ServerError. A sign-in that ran out on the clock of the server is renewed, once:
 * only when that is refused is the reader signed out.
 */
export async function call(client: SupabaseClient, name: string, args: Record<string, unknown> = {}, userId?: string): Promise<Record<string, unknown>> {
  const ask = async () => {
    const question = client.rpc(name, args);
    return userId === undefined ? await question : await question.setHeader("Authorization", `Bearer ${await tokenOf(client, userId)}`);
  };
  try {
    let answer = await ask();
    if (answer.error && signInExpired(answer.error, answer.status)) {
      const renewed = await client.auth.refreshSession();
      if (renewed.error && !renewalRefused(renewed.error)) throw new ServerError("network", renewed.error.message);
      if (renewed.data.session) answer = await ask();
    }
    if (answer.error) throw rpcError(answer.error, answer.status);
    return asObject(answer.data);
  } catch (error) {
    if (error instanceof ServerError) throw error;
    throw new ServerError("network", error instanceof Error ? error.message : undefined);
  }
}

const text = (value: unknown) => (typeof value === "string" ? value : "");
const number = (value: unknown) => (typeof value === "number" ? value : 0);

export interface Profile {
  id: string;
  code: string;
  name: string;
}

/** The loan a call answered with. An answer that is none means the server speaks another language than this page. */
function loanFrom(answer: Record<string, unknown>): Loan {
  const loan = readLoan(answer);
  if (!loan) throw new ServerError("setup");
  return loan;
}

/** What the website asks of the server. With [userId] it is asked for that account alone, and refused with "other_account" once somebody else is signed in. */
export function makeApi(client: SupabaseClient, userId?: string) {
  const send = (name: string, args: Record<string, unknown>) => call(client, name, args, userId);
  // What a reader typed for somebody else. A library is written so that it can be kept already (codec in lib/model.ts).
  const ask = (name: string, args: Record<string, unknown> = {}) => send(name, writableAll(args));
  const vault: VaultApi = {
    async pull(known: number, parts = false): Promise<PullAnswer> {
      // An older server refuses what it does not know, so it is only asked for parts once it said that it can.
      const answer = await ask("shelfmark_vault_pull", { p_known: known, ...(parts ? { p_patches: true } : {}) });
      const said = { revision: number(answer.revision), at: number(answer.at), payload: answer.payload ?? null };
      if (!Array.isArray(answer.patches)) return said;
      const patches = answer.patches.map(readPatch);
      // One that cannot be read counts as none that fits: then the whole library is fetched.
      return { ...said, patches: patches.every((patch) => patch !== null) ? patches : [], holds: patches.includes(null) ? null : answer.holds };
    },
    async push(payload, expected) {
      const answer = await send("shelfmark_vault_push", { p_payload: payload, p_expected: expected });
      return { revision: number(answer.revision), at: number(answer.at) };
    },
    async patch({ set, gone, rest }, expected) {
      const answer = await send("shelfmark_vault_patch", { p_expected: expected, p_set: set, p_gone: gone, p_rest: rest });
      return { revision: number(answer.revision), at: number(answer.at), holds: answer.holds };
    },
  };
  return {
    vault,
    async ping(): Promise<void> {
      await ask("shelfmark_ping");
    },
    /** Says hello after signing in. Creates the profile on first use, and sets the name when one is given. */
    async hello(name?: string): Promise<Profile> {
      const answer = await ask("shelfmark_hello", name === undefined ? {} : { p_name: name });
      return { id: text(answer.id), code: text(answer.code), name: text(answer.name) };
    },
    async newCode(): Promise<string> {
      return text((await ask("shelfmark_new_code")).code);
    },
    async addFriend(code: string): Promise<{ id: string; name: string }> {
      const answer = await ask("shelfmark_add_friend", { p_code: code });
      return { id: text(answer.id), name: text(answer.name) };
    },
    async removeFriend(friendId: string): Promise<void> {
      await ask("shelfmark_remove_friend", { p_friend: friendId });
    },
    /**
     * Blocks somebody the reader has to do with: the friendship ends for both and stays ended.
     * Gives back the reader's friend code, which is a new one, so that the old one lets nobody in.
     */
    async block(personId: string): Promise<string> {
      return text((await ask("shelfmark_block", { p_person: personId })).code);
    },
    /** Takes a block back. That alone makes nobody friends again. */
    async unblock(personId: string): Promise<void> {
      await ask("shelfmark_unblock", { p_person: personId });
    },
    /** Reports somebody, or a book or a loan of theirs. The same thing reported again replaces the report that is open. */
    async report({ person, reason, words, bookId, loanId }: Report): Promise<void> {
      await ask("shelfmark_report", { p_person: person, p_reason: reason, p_words: words, ...(bookId === undefined ? {} : { p_book: bookId }), ...(loanId === undefined ? {} : { p_loan: loanId }) });
    },
    /** Hands the library friends see to the server, and says when it was published. */
    async publish(library: Tree): Promise<number> {
      return number((await send("shelfmark_publish", { p_library: library })).at);
    },
    /** Only what changed in it since it was published at [at]. Refused with "conflict" when something else was published since. */
    async publishPatch({ set, gone, rest }: Patch, at: number): Promise<{ at: number; holds: unknown }> {
      const answer = await send("shelfmark_publish_patch", { p_at: at, p_set: set, p_gone: gone, p_rest: rest });
      return { at: number(answer.at), holds: answer.holds };
    },
    /**
     * Asks for everything that is new. [tag] is the one of the last answer: as long as nothing is, that is all there
     * is to say. With [parts] a shelf that is known already may come as what changed in it, from a server that can do that.
     */
    async sync(known: Record<string, number>, tag = "", parts = false): Promise<Record<string, unknown>> {
      return ask("shelfmark_sync", { p_known: known, ...(tag === "" ? {} : { p_tag: tag }), ...(parts ? { p_parts: true } : {}) });
    },
    /** The names of the pictures in the reader's own folder that the library shows, or one of the earlier versions that are kept. Refused with "setup" by a server that cannot say. */
    async coversShown(): Promise<string[]> {
      const { names } = await ask("shelfmark_covers_shown");
      if (!Array.isArray(names)) throw new ServerError("setup");
      return names.filter((name): name is string => typeof name === "string");
    },
    /**
     * Asks a friend for a book. [bookId] is the id of the book in the friend's library,
     * [info] what the asker sees of it. Asking again for the same book gives back the
     * question that is still open. Refused with "taken" when the book is reserved or out.
     */
    async loanAsk(friend: string, bookId: number, info: LoanBook, note: string): Promise<Loan> {
      return loanFrom(await ask("shelfmark_loan_ask", { p_friend: friend, p_book: bookId, p_info: info, p_note: note }));
    },
    /**
     * One step in the life of a loan. [due] counts for "agree" and "set_due" only: a day,
     * or null for no fixed date. Refused with "not_allowed" when the loan has moved on.
     */
    async loanAct(loanId: string, action: LoanAction, due?: number | null, reason?: string): Promise<Loan> {
      const args: Record<string, unknown> = { p_loan: loanId, p_action: action };
      if (action === "agree" || action === "set_due") args.p_due = due ?? null;
      if (reason !== undefined && reason.trim() !== "") args.p_reason = reason.trim();
      return loanFrom(await ask("shelfmark_loan_act", args));
    },
    /** The earlier versions of the library that the server keeps, the newest first. Refused with "setup" by a server that keeps none yet. */
    async history(): Promise<VaultVersion[]> {
      return readVersions(await ask("shelfmark_vault_history"));
    },
    /**
     * Makes an earlier version the library again, as a new revision. The server keeps the
     * library it replaces in turn. Refused with "unknown_version" when that version is
     * no longer kept.
     */
    async restore(revision: number): Promise<number> {
      return number((await ask("shelfmark_vault_restore", { p_revision: revision })).revision);
    },
    async deleteAccount(): Promise<{ loginKept: boolean }> {
      const answer = await ask("shelfmark_delete_account");
      return { loginKept: answer.login_kept === true };
    },
  };
}

export type Api = ReturnType<typeof makeApi>;
