"use client";

import type { Session, SupabaseClient, User } from "@supabase/supabase-js";
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from "react";
import type { ReactNode, RefObject } from "react";
import { adultsKey } from "@/lib/adults";
import { forgetKept } from "@/lib/kept";
import type { Api } from "@/lib/supabase/api";
import { askAfresh, makeApi, makeClient } from "@/lib/supabase/api";
import type { ServerConfig } from "@/lib/supabase/config";
import { renewalRefused } from "@/lib/supabase/errors";
import type { Stranger } from "@/lib/supabase/here";
import { dropSpent, keptSignIn, rememberLast, strangerIn } from "@/lib/supabase/here";
import type { LinkSession, MailLink } from "@/lib/supabase/links";
import { carriesLink, mailLinkOf, noticeFor, outcomeOf, sessionOf, wantsPassword, withoutLink } from "@/lib/supabase/links";

interface Auth {
  config: ServerConfig;
  client: SupabaseClient;
  api: Api;
  /**
   * "loading" until the browser has looked for a sign-in it remembers. "unreachable" when it
   * remembers one that has to be renewed first, and the server could not be reached for that:
   * then nobody is signed out.
   */
  status: "loading" | "out" | "in" | "unreachable";
  /** Looks once more for somebody who is signed in, after "unreachable". */
  askAgain: () => void;
  session: Session | null;
  user: User | null;
  /** The link of a mail signs in somebody else than whoever is or was here, and waits for a word (LinkQuestion.tsx). */
  stranger: Stranger | null;
  /** Yes takes the sign-in of the link. No opens the site as if there had been no link. */
  answerLink: (yes: boolean) => void;
  /** True after the link of a "forgot password" mail was opened: a new password is due. */
  recovering: boolean;
  doneRecovering: () => void;
  /**
   * The link of a mail brought the reader here and they are signed in: which kind it
   * was, so that the shelf can say what happened. Null once that was said.
   */
  welcome: MailLink;
  dismissWelcome: () => void;
  /**
   * The link of a mail brought the reader here and nobody is signed in. They belong on
   * the sign-in page, which says why. False once they are there.
   */
  turnedAway: boolean;
  arrivedAtDesk: () => void;
  /**
   * What the confirmation page has to say about the link that brought the reader here:
   * "confirmed" after the link of a confirmation mail, "stale" after a link that was
   * too old or used before. Null when no such link was opened.
   */
  confirmation: "confirmed" | "stale" | null;
  /** True while the reader is owed the confirmation page and is not on it yet. */
  dueAtConfirmation: boolean;
  arrivedAtConfirmation: () => void;
  /** The reader leaves. What this browser kept for the account goes with the sign-in. */
  signOut: () => Promise<void>;
  /** True from the moment the reader chose to leave, until somebody signs in. */
  leaving: RefObject<boolean>;
  /**
   * The server ended the sign-in, and the reader did not. The sign-in page says so. The cart
   * and the timer stay in this browser, for when they are back.
   */
  sessionEnded: () => Promise<void>;
  /** The library closed with changes that could not be saved any more (leaveBehind in lib/sync.ts). The sign-in page says so, if that is where the reader is going. */
  leftUnsaved: () => void;
}

const Context = createContext<Auth | null>(null);

/** Leaves a word for the sign-in page, which says it once. */
function leaveNotice(word: string): void {
  try {
    window.sessionStorage.setItem("shelfmark.notice", word);
  } catch {
    // Then the sign-in page opens without a word.
  }
}

/** Whether this browser remembers a sign-in, whatever it is worth by now. */
function remembersSignIn(): boolean {
  try {
    return window.localStorage.getItem("shelfmark.auth") !== null;
  } catch {
    return false;
  }
}

/** The client tries for half a minute to renew a sign-in without a connection. Nobody should look at turning pages for so long without a word. */
const WITHOUT_A_WORD_MS = 6_000;

interface Arrival {
  link: MailLink;
  tokens: LinkSession | null;
  stranger: Stranger | null;
}

const memory = () => window.localStorage;

/** What the address says when the page is opened: the kind of link, and the sign-in it carries. */
function readArrival(): Arrival {
  const address = window.location.href;
  const tokens = sessionOf(address);
  return { link: mailLinkOf(address), tokens, stranger: tokens && strangerIn(tokens.access_token, memory) };
}

// The sign-in behind a link is taken once per page, however often the effect below runs.
const taking = new WeakMap<SupabaseClient, Promise<void>>();

function takeSignIn(client: SupabaseClient, tokens: LinkSession | null): Promise<void> {
  let done = taking.get(client);
  if (!done) {
    // A sign-in that does not take leaves whoever was signed in before as they were.
    done = tokens ? client.auth.setSession(tokens).then(() => undefined, () => undefined) : Promise.resolve();
    taking.set(client, done);
  }
  return done;
}

export function AuthProvider({ config, children }: { config: ServerConfig; children: ReactNode }) {
  const [arrival] = useState(readArrival);
  const client = useMemo(() => makeClient(config), [config]);
  const api = useMemo(() => makeApi(client), [client]);
  const [status, setStatus] = useState<Auth["status"]>("loading");
  const [session, setSession] = useState<Session | null>(null);
  const [stranger, setStranger] = useState(arrival.stranger);
  /** The word a link waits for. */
  const [word] = useState(() => {
    let give: () => void = () => undefined;
    const given = new Promise<void>((resolve) => (give = resolve));
    return { given, give };
  });
  const [recovering, setRecovering] = useState(wantsPassword(arrival.link));
  const [welcome, setWelcome] = useState<MailLink>(null);
  const [turnedAway, setTurnedAway] = useState(false);
  const [confirmation, setConfirmation] = useState<Auth["confirmation"]>(null);
  const [dueAtConfirmation, setDueAtConfirmation] = useState(false);
  const leaving = useRef(false);
  /** The account that is signed in, or null, for what has to know it before the next drawing. */
  const here = useRef<string | null>(null);
  const again = useRef<() => void>(() => undefined);

  useEffect(() => {
    // Whatever stood behind the "#" has been read. It is wiped from the address before
    // the first request leaves, by replacing the entry in the history of the browser:
    // neither a reload nor the Back button finds the link again. The client is told not
    // to look at the address itself (lib/supabase/api.ts), because it would add an entry
    // instead, and Back would then play the link once more.
    if (carriesLink(window.location.href)) {
      try {
        window.history.replaceState(window.history.state, "", withoutLink(window.location.href));
      } catch {
        // The address keeps its tail then, which is untidy and nothing worse.
      }
    }
    let alive = true;
    let judged = false;
    // While the sign-in of a link is being taken, news of who is here says nothing yet.
    let settled = arrival.tokens === null;
    /** [ended]: there was a sign-in until this moment. */
    const take = (next: Session | null, ended = false) => {
      if (!alive || !settled) return;
      // The first news of who is here also says what became of the link of a mail.
      if (!judged) {
        judged = true;
        const onReset = window.location.pathname.replace(/\/$/, "") === "/reset";
        // The sign-in behind the link did not take: no password can be set with it.
        if (arrival.link && !next) setRecovering(false);
        switch (outcomeOf(arrival.link, next !== null, onReset)) {
          case "confirmed":
            setConfirmation("confirmed");
            setDueAtConfirmation(true);
            break;
          case "stale":
            setConfirmation("stale");
            setDueAtConfirmation(true);
            break;
          case "welcome":
            // Signed in. The shelf says what the link did: no link ends in silence.
            setWelcome(arrival.link);
            break;
          case "turned_away":
            // The link was opened and nobody is signed in. The sign-in page says why, once.
            leaveNotice(noticeFor(arrival.link) ?? "link_failed");
            setTurnedAway(true);
            break;
          default:
            break;
        }
      }
      // What was kept of the library for the next visit belongs to somebody who is signed in.
      if (!next && (ended || here.current || !remembersSignIn())) void forgetKept({ onlyWhereKnown: !ended && !here.current });
      here.current = next?.user.id ?? null;
      if (next) leaving.current = false;
      if (next) rememberLast(memory, next.user.id);
      setSession(next);
      setStatus(next ? "in" : "out");
    };
    const unreachable = () => {
      if (alive) setStatus((current) => (current === "loading" ? "unreachable" : current));
    };
    let patience: number | undefined;
    const ask = async () => {
      window.clearTimeout(patience);
      if (remembersSignIn()) patience = window.setTimeout(unreachable, WITHOUT_A_WORD_MS);
      try {
        const { data, error } = await client.auth.getSession();
        // The sign-in is still there. It only could not be renewed without a connection.
        if (!data.session && error && !renewalRefused(error) && remembersSignIn()) unreachable();
        else take(data.session);
      } catch {
        take(null);
      } finally {
        window.clearTimeout(patience);
      }
    };
    again.current = () => {
      if (!alive) return;
      askAfresh(client);
      setStatus((current) => (current === "unreachable" ? "loading" : current));
      void ask();
    };
    const online = () => {
      askAfresh(client);
      if (!here.current) again.current();
    };
    window.addEventListener("online", online);
    if (settled) void ask();
    else {
      void (arrival.stranger ? word.given : Promise.resolve())
        .then(() => takeSignIn(client, arrival.tokens))
        .then(() => {
          settled = true;
          return ask();
        });
    }
    // Only state is set in here: calling the server from inside this callback can lock the client up.
    // That nobody is signed in at the very beginning may only mean that the server was not reached: that is for the question above to tell.
    const { data } = client.auth.onAuthStateChange((event, next) => {
      if (next || event !== "INITIAL_SESSION") take(next, event === "SIGNED_OUT");
    });
    return () => {
      alive = false;
      window.clearTimeout(patience);
      window.removeEventListener("online", online);
      data.subscription.unsubscribe();
    };
  }, [client, arrival, word]);

  const answerLink = useCallback(
    (yes: boolean) => {
      // The address is wiped already, and nothing was taken.
      if (!yes) return window.location.replace("/");
      setStranger(null);
      word.give();
    },
    [word],
  );

  const signOut = useCallback(async () => {
    leaving.current = true;
    // What the site kept in this browser for the account goes with the sign-in: the copy
    // of what was last shared with friends, a timer that is running, how the loans stood,
    // the books on the cart, that somebody said to be 18, and the library itself with the
    // shelves of friends (lib/kept.ts). The next reader at this computer should find nothing of it.
    // Whose it is the page knows. The client would only say so after it has renewed a sign-in that ran out.
    const id = here.current ?? keptSignIn(memory)?.id;
    if (id) {
      try {
        window.localStorage.removeItem(`shelfmark.published.${id}`);
        window.localStorage.removeItem(`shelfmark.timer.${id}`);
        window.localStorage.removeItem(`shelfmark.loans.${id}`);
        window.localStorage.removeItem(`shelfmark.cart.${id}`);
        window.localStorage.removeItem(adultsKey(id));
      } catch {
        // A browser that keeps nothing has nothing to remove.
      }
    }
    await forgetKept();
    // Signing out of this browser has to work without a connection too, and at once.
    dropSpent(memory, Date.now());
    await client.auth.signOut({ scope: "local" }).catch(() => undefined);
  }, [client]);

  const askAgain = useCallback(() => again.current(), []);

  const sessionEnded = useCallback(async () => {
    leaveNotice("signed_out");
    setTurnedAway(true);
    await client.auth.signOut({ scope: "local" }).catch(() => undefined);
  }, [client]);

  const leftUnsaved = useCallback(() => {
    // Another account took over in another tab. Then there is no sign-in page to say it on.
    if (here.current) return;
    leaveNotice("signed_out_unsaved");
    setTurnedAway(true);
  }, []);

  const doneRecovering = useCallback(() => setRecovering(false), []);
  const dismissWelcome = useCallback(() => setWelcome(null), []);
  const arrivedAtDesk = useCallback(() => setTurnedAway(false), []);
  const arrivedAtConfirmation = useCallback(() => setDueAtConfirmation(false), []);

  const value = useMemo<Auth>(
    () => ({
      config,
      client,
      api,
      status,
      askAgain,
      session,
      user: session?.user ?? null,
      stranger,
      answerLink,
      recovering,
      doneRecovering,
      welcome,
      dismissWelcome,
      turnedAway,
      arrivedAtDesk,
      confirmation,
      dueAtConfirmation,
      arrivedAtConfirmation,
      signOut,
      leaving,
      sessionEnded,
      leftUnsaved,
    }),
    [config, client, api, status, askAgain, session, stranger, answerLink, recovering, doneRecovering, welcome, dismissWelcome, turnedAway, arrivedAtDesk, confirmation, dueAtConfirmation, arrivedAtConfirmation, signOut, sessionEnded, leftUnsaved],
  );
  return <Context.Provider value={value}>{children}</Context.Provider>;
}

export function useAuth(): Auth {
  const value = useContext(Context);
  if (!value) throw new Error("useAuth needs an AuthProvider above it");
  return value;
}
