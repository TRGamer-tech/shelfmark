// Keeps the library in memory in step with the one on the server.
//
// Saving works by revision (supabase/README.md): a save names the revision it started
// from, and the server refuses it with "conflict" when somebody else, the phone for
// instance, saved in the meantime. Then the fresh document is fetched, the same changes
// are applied to it again, and the save is tried once more.

import type { Vault } from "./model.ts";
import { emptyVault, inspectVault, writeVault } from "./model.ts";
import type { Change } from "./mutations.ts";

export interface PullAnswer {
  revision: number;
  payload: unknown;
}

/** The two server functions the store needs. A refusal is thrown as a ServerError. */
export interface VaultApi {
  pull(known: number): Promise<PullAnswer>;
  push(payload: Record<string, unknown>, expected: number): Promise<{ revision: number }>;
}

/** Why the server (or the way to it) did not do what was asked. */
export class ServerError extends Error {
  reason: string;
  constructor(reason: string, message?: string) {
    super(message ?? reason);
    this.name = "ServerError";
    this.reason = reason;
  }
}

export type SaveStatus = "loading" | "idle" | "saving" | "saved" | "error" | "failed";

export interface VaultState {
  /** The library as the reader sees it: what the server has, plus what is not saved yet. */
  vault: Vault;
  revision: number;
  status: SaveStatus;
  /** Why the last save or load did not work, when status is "error" or "failed". */
  problem: string | null;
  /** How many changes still wait to be saved. */
  pending: number;
  /** How many saves in a row did not go through. */
  failures: number;
  /** When this tab last asked the server and was told what it holds, or made it hold something. Zero before the first answer. */
  asOf: number;
}

interface Options {
  /**
   * Called after every save that went through, with the document the server now holds
   * and the one it held before, which is what the save was built on.
   */
  onSaved?: (vault: Vault, before: Vault) => void;
  /** How often a save is tried again right away when somebody else keeps saving in between. */
  maxConflicts?: number;
  now?: () => number;
}

/** A save that failed is tried again by itself after this long, then after twice as long each time, but at least every five minutes. */
const RETRY_FIRST_MS = 8_000;
const RETRY_MOST_MS = 300_000;

/** What the server refuses for what it is. The same library would be refused again, and it is megabytes each time. */
const REFUSED_FOR_GOOD = ["too_large", "bad_request"];

/**
 * How long to wait before a save that did not go through is tried again by itself. Null for
 * one that would only be refused again: the next change to the library, or the reader who
 * says so, makes it worth another try.
 */
export function retryAfter(problem: string | null, failures: number): number | null {
  if (problem !== null && REFUSED_FOR_GOOD.includes(problem)) return null;
  return Math.min(RETRY_MOST_MS, RETRY_FIRST_MS * 2 ** Math.max(0, failures - 1));
}

export class VaultStore {
  private api: VaultApi;
  private options: Options;
  /** What the server holds, as far as this tab knows. */
  private base: Vault = emptyVault();
  private revision = 0;
  /** Changes the reader made that the server has not confirmed yet, oldest first. */
  private pending: Change[] = [];
  /**
   * The library with those changes: what the reader sees, and what the next save sends. It is
   * counted once for each change and stays the same object while it is saved, so that the
   * pages do not draw everything again for a library in which nothing is different.
   */
  private applied: Vault = this.base;
  private status: SaveStatus = "loading";
  private problem: string | null = null;
  private failures = 0;
  private asOf = 0;
  private closed = false;
  private loading: Promise<void> | null = null;
  private looking: Promise<void> | null = null;
  private flushing: Promise<void> | null = null;
  private listeners = new Set<() => void>();
  private snapshot: VaultState;

  constructor(api: VaultApi, options: Options = {}) {
    this.api = api;
    this.options = options;
    this.snapshot = this.makeSnapshot();
  }

  subscribe = (listener: () => void): (() => void) => {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  };

  getState = (): VaultState => this.snapshot;

  private now(): number {
    return (this.options.now ?? Date.now)();
  }

  private makeSnapshot(): VaultState {
    return {
      vault: this.applied,
      revision: this.revision,
      status: this.status,
      problem: this.problem,
      pending: this.pending.length,
      failures: this.failures,
      asOf: this.asOf,
    };
  }

  private publish(): void {
    this.snapshot = this.makeSnapshot();
    for (const listener of Array.from(this.listeners)) listener();
  }

  /**
   * Opens the store, which it is from the start. [waiting] are changes that an earlier store of
   * the same account could not save any more (leaveBehind): they are shown and saved by this one.
   */
  open(waiting: readonly Change[] = []): void {
    this.closed = false;
    if (waiting.length === 0) return;
    this.pending = [...waiting, ...this.pending];
    this.applied = this.pending.reduce((doc, change) => change(doc), this.base);
    this.publish();
    void this.flush();
  }

  /**
   * The page of the account goes, because somebody signed out for instance. From here on the
   * server is asked nothing and told nothing, whoever still holds on to this store: a search
   * that goes on in the background must not save into the library of whoever signs in next.
   * Gives back the changes the server has not confirmed.
   */
  close(): Change[] {
    this.closed = true;
    const waiting = this.pending;
    this.pending = [];
    this.applied = this.base;
    return waiting;
  }

  /** Puts a document of the server below the changes that wait, which are made to it again. */
  private stand(base: Vault, revision: number): void {
    this.base = base;
    this.revision = revision;
    this.applied = this.pending.reduce((doc, change) => change(doc), base);
  }

  /**
   * Takes what the server answered as the new ground. False when the document cannot be
   * read: then nothing is taken, and from here on nothing is written either. A library
   * this website cannot read is never replaced, not by an empty one and not by what a
   * forgiving reader would make of it. Only reading it again, and understanding it,
   * opens it.
   */
  private take(answer: PullAnswer): boolean {
    if (answer.payload !== null && answer.payload !== undefined) {
      const read = inspectVault(answer.payload);
      if (!read.ok) {
        this.status = "failed";
        this.problem = read.why;
        return false;
      }
      this.stand(read.vault, answer.revision);
    } else if (answer.revision === 0) {
      // An account that never saved anything starts with an empty library. This is the
      // one case in which the website writes without having read.
      this.stand(emptyVault(), 0);
    } else if (answer.revision !== this.revision) {
      // The server holds a library and did not hand it over. What was not read is not
      // written over either.
      this.status = "failed";
      this.problem = "unreadable";
      return false;
    }
    // The revision this tab knows already, without its document, is no news.
    return true;
  }

  /**
   * The first fetch after signing in, and every later try to read a library that was
   * not opened. [quietly] leaves the page as it is while the answer is on its way: the
   * look that is taken every minute must not make the message blink. Somebody who asks
   * while it is being fetched waits for the same answer.
   */
  load(quietly = false): Promise<void> {
    if (!quietly || this.status !== "failed") {
      this.status = "loading";
      this.problem = null;
      this.publish();
    }
    this.loading ??= this.fetchLibrary().finally(() => {
      this.loading = null;
    });
    return this.loading;
  }

  private async fetchLibrary(): Promise<void> {
    const asked = this.now();
    try {
      const answer = await this.api.pull(0);
      if (this.take(answer)) {
        this.status = "idle";
        this.problem = null;
        this.asOf = asked;
      }
    } catch (error) {
      this.status = "failed";
      this.problem = reasonOf(error);
    }
    this.publish();
    if (this.status === "idle" && this.pending.length > 0) void this.flush();
  }

  /**
   * Asks the server whether anything changed, which is cheap when nothing did. One question at
   * a time: a tab that comes back to the front is told so twice, and would load a library that
   * changed twice.
   */
  refresh(): Promise<void> {
    if (this.closed || this.status === "loading" || this.status === "failed") return Promise.resolve();
    // While a save is on its way it brings the news back by itself.
    if (this.flushing) return Promise.resolve();
    this.looking ??= this.look().finally(() => {
      this.looking = null;
    });
    return this.looking;
  }

  private async look(): Promise<void> {
    const known = this.revision;
    const asked = this.now();
    try {
      const answer = await this.api.pull(known);
      // A save that started or finished meanwhile knows more than this answer does.
      if (this.closed || this.flushing || this.revision !== known) return;
      if (answer.revision !== known) {
        const understood = this.take(answer);
        if (understood) this.asOf = asked;
        this.publish();
        // Another device left something this website cannot read. Nothing goes over it.
        if (!understood) return;
      } else {
        // Nobody is told that there is nothing new. Whoever asks when this tab last looked finds it here.
        this.asOf = asked;
        this.snapshot = this.makeSnapshot();
      }
      // The way to the server is open again. What only waited for that goes now. What the server
      // itself refused waits for its time (retryAfter).
      if (this.pending.length > 0 && (this.problem === null || this.problem === "network")) void this.flush();
    } catch {
      // No connection right now. The next look, or the next change, tries again.
    }
  }

  /**
   * Reads the library again after something else than a save from here replaced it on
   * the server: an earlier version that was brought back. Unlike refresh this says when
   * it did not work, by throwing, so that the page does not go on showing the library
   * that was replaced as if nothing had happened.
   */
  async reread(): Promise<void> {
    while (this.flushing) await this.flushing;
    const asked = this.now();
    const understood = this.take(await this.api.pull(0));
    if (understood) this.asOf = asked;
    if (understood && this.pending.length === 0 && this.status !== "loading") this.status = "idle";
    this.publish();
    if (understood && this.pending.length > 0) void this.flush();
  }

  /** The one way to change the library: shown at once, then saved. */
  mutate(change: Change): Promise<void> {
    if (this.closed) return Promise.resolve();
    const opened = this.status !== "loading" && this.status !== "failed";
    const next = change(this.applied);
    // It is so already. There is nothing to show, and nothing to send.
    if (opened && next === this.applied) return this.flushing ?? Promise.resolve();
    this.pending.push(change);
    this.applied = next;
    if (opened) this.status = "saving";
    this.publish();
    return opened ? this.flush() : Promise.resolve();
  }

  /** Saves whatever waits. Runs once at a time, further changes join the running save. */
  flush(): Promise<void> {
    // Not before the library was read, and not while what the server holds cannot be read.
    if (this.closed || this.status === "loading" || this.status === "failed") return Promise.resolve();
    if (!this.flushing) {
      this.flushing = this.run().finally(() => {
        this.flushing = null;
      });
    }
    return this.flushing;
  }

  /** Resolves once nothing waits to be saved any more, or the saving has given up for now. */
  async settled(): Promise<boolean> {
    while (this.flushing) await this.flushing;
    return this.pending.length === 0;
  }

  /** The changes stay where they are and are tried again later. Nothing typed is lost. */
  private giveUp(reason: string): void {
    this.failures++;
    this.status = "error";
    this.problem = reason;
    this.publish();
  }

  private async run(): Promise<void> {
    const maxConflicts = this.options.maxConflicts ?? 5;
    let conflicts = 0;
    while (this.pending.length > 0 && !this.closed) {
      if (this.applied === this.base) {
        // Another device did the very same in the meantime. Its library is the one that is wanted.
        this.pending = [];
        this.failures = 0;
        this.status = "saved";
        this.problem = null;
        this.publish();
        return;
      }
      this.status = "saving";
      this.problem = null;
      this.publish();
      const count = this.pending.length;
      const asked = this.now();
      const document: Vault = { ...this.applied, exportedAt: asked };
      try {
        const before = this.base;
        const answer = await this.api.push(writeVault(document), this.revision);
        if (this.closed) return;
        this.base = document;
        this.revision = answer.revision;
        // What was changed while this was on its way is in the library that is shown already.
        this.pending = this.pending.slice(count);
        this.asOf = asked;
        conflicts = 0;
        this.failures = 0;
        this.status = this.pending.length > 0 ? "saving" : "saved";
        this.publish();
        this.options.onSaved?.(document, before);
      } catch (error) {
        if (this.closed) return;
        const reason = reasonOf(error);
        if (reason === "conflict" && conflicts < maxConflicts) {
          conflicts++;
          try {
            // Somebody else saved first. Their document is the new ground the changes are applied to.
            const understood = this.take(await this.api.pull(0));
            this.publish();
            // Unless it cannot be read: then the changes stay here and nothing is written over it.
            if (!understood) return;
            continue;
          } catch (pullError) {
            this.giveUp(reasonOf(pullError));
            return;
          }
        }
        this.giveUp(reason);
        return;
      }
    }
  }
}

export function reasonOf(error: unknown): string {
  if (error instanceof ServerError) return error.reason;
  return "network";
}

// ---- changes that outlive a sign-in ----

const left = new Map<string, Change[]>();

/**
 * Keeps the changes that could not be saved because the sign-in of an account ended by itself,
 * until the same account is signed in again. They live in the memory of the page: a change is
 * something to do, not something to write down.
 */
export function leaveBehind(userId: string, waiting: readonly Change[]): void {
  if (waiting.length > 0) left.set(userId, [...(left.get(userId) ?? []), ...waiting]);
}

/** Hands over what was left behind for an account, once. */
export function takeUp(userId: string): Change[] {
  const waiting = left.get(userId) ?? [];
  left.delete(userId);
  return waiting;
}

/** Whether anything of anybody would be lost with this page. */
export function anythingLeft(): boolean {
  return left.size > 0;
}
