// Whose sign-in this browser keeps, and whose it was the last time. It is read where the client that looks after the
// sign-in would have to ask the server first, which takes half a minute without a connection, and before a link puts
// somebody else in the place of whoever is here (components/auth.tsx).

import { AUTH_KEY } from "../visitor.ts";

type Memory = Pick<Storage, "getItem" | "setItem" | "removeItem">;

/** An account, as far as a browser knows it by itself. */
export interface Holder {
  id: string;
  email: string;
}

const LAST_KEY = "shelfmark.last";
/** So much of the number of an account tells it from another one, and says nothing to whoever finds it after the account has signed out. */
const MARK = 8;

const holder = (id: unknown, email: unknown): Holder | null => (typeof id === "string" && id !== "" ? { id, email: typeof email === "string" ? email : "" } : null);

/** Whose sign-in a token is, as it says itself. Null for something that is none. Whether it is true the server says when the sign-in is taken. */
export function holderOf(token: string): Holder | null {
  try {
    const signs = atob((token.split(".")[1] ?? "").replace(/-/g, "+").replace(/_/g, "/"));
    const said = JSON.parse(new TextDecoder().decode(Uint8Array.from(signs, (sign) => sign.charCodeAt(0)))) as { sub?: unknown; email?: unknown } | null;
    return holder(said?.sub, said?.email);
  } catch {
    return null;
  }
}

/** The sign-in this browser keeps, whatever it is worth by now, and the moment it runs out. */
export function keptSignIn(memory: () => Memory): (Holder & { endsAt: number }) | null {
  try {
    const kept = JSON.parse(memory().getItem(AUTH_KEY) ?? "null") as { user?: { id?: unknown; email?: unknown }; expires_at?: unknown } | null;
    const who = holder(kept?.user?.id, kept?.user?.email);
    return who && { ...who, endsAt: typeof kept?.expires_at === "number" ? kept.expires_at * 1000 : 0 };
  } catch {
    return null;
  }
}

/** So long before its end the client takes a sign-in for one that has to be renewed first (90 seconds), and a little more. */
const SPENT = 120_000;

/**
 * Takes a sign-in that has run out away from this browser, for whoever signs out. The client would have it renewed before
 * it gives it up, and without a connection it tries that for half a minute. Without one it has nothing to ask about.
 */
export function dropSpent(memory: () => Memory, now: number): void {
  const kept = keptSignIn(memory);
  if (!kept || kept.endsAt - SPENT > now) return;
  try {
    memory().removeItem(AUTH_KEY);
  } catch {
    // Then the client does it, in its own time.
  }
}

/** Writes down who is here, for the day somebody opens a link while nobody is signed in. Only the first signs of a number: no name, and no address. */
export function rememberLast(memory: () => Memory, id: string): void {
  try {
    memory().setItem(LAST_KEY, id.slice(0, MARK));
  } catch {
    // Then such a link asks nobody.
  }
}

/** The account is gone, so nobody is to be told from it any more. */
export function forgetLast(memory: () => Memory): void {
  try {
    memory().removeItem(LAST_KEY);
  } catch {
    // Nothing was kept.
  }
}

/** Somebody else than whoever is here: whom the link signs in, and who is signed in now. [here] is empty when nobody is, and somebody else was the last time. */
export interface Stranger {
  email: string;
  here: string;
}

/**
 * Whether the sign-in a link carries is somebody else's than that of this browser. Anybody can send such a link, for an
 * account of their own. Whoever followed it without a word would write on in the library of the sender and take it for theirs.
 * Null where nobody has to be asked: it is the same account, or nobody was ever signed in here.
 */
export function strangerIn(token: string, memory: () => Memory): Stranger | null {
  const next = holderOf(token);
  if (!next) return null;
  const kept = keptSignIn(memory);
  if (kept) return kept.id === next.id ? null : { email: next.email, here: kept.email };
  try {
    const last = memory().getItem(LAST_KEY) ?? "";
    return last === "" || next.id.startsWith(last) ? null : { email: next.email, here: "" };
  } catch {
    return null;
  }
}
