"use client";

// The frame around the pages of the library (tools/render/reference/PAGES.md, sections 1 to 3 and 8): the card
// index is the way around, and there are no bars. What the bars held stands on the card of each page, which the
// page lays there itself (IndexCard in components/paper/frame.tsx).

import { usePathname, useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import type { ReactNode } from "react";
import { waitingCount } from "@/lib/loans";
import { serverProblemKey } from "@/lib/supabase/errors";
import { useAuth } from "./auth";
import { useCart } from "./cart";
import { useI18n } from "./i18n";
import { useLeaving } from "./leaving";
import { useLibrary } from "./library";
import { useReducedMotion } from "./motion";
import type { IndexTab } from "./paper/frame";
import { CardIndex, DeskPage } from "./paper/frame";
import { TitleSlip } from "./paper/papers";
import { LeatherButton, Word } from "./paper/press";
import { Splash } from "./Splash";
import { TimerLine, useTimedBook } from "./timer";

/** Paths that belong to a tab besides its own. The settings belong to none: every card leads to them. */
const BEHIND: Record<string, string[]> = { "/": ["/book", "/add"] };

function isAt(tab: IndexTab, pathname: string): boolean {
  const roots = [tab.href, ...(BEHIND[tab.href] ?? [])];
  return roots.some((root) => (root === "/" ? pathname === "/" : pathname === root || pathname.startsWith(root + "/")));
}

/** The small word that says whether what the reader did is safe on the server, on a tag that hangs from the upper edge of the window. */
export function SaveState() {
  const { t } = useI18n();
  const { status, problem, retry, pending } = useLibrary();
  const [fresh, setFresh] = useState(false);

  // "Saved" is worth showing for a moment after a save, not all day long.
  useEffect(() => {
    if (status !== "saved") return;
    setFresh(true);
    const timer = window.setTimeout(() => setFresh(false), 2500);
    return () => window.clearTimeout(timer);
  }, [status, pending]);

  const state = status === "error" ? "error" : status === "saving" || pending > 0 ? "saving" : status === "saved" ? "saved" : "idle";
  const quiet = state === "idle" || (state === "saved" && !fresh);
  return (
    <div className={`save-state save-${state} ${quiet ? "save-quiet" : ""} on-paper`} data-testid="save-state" data-state={state} role="status" aria-live="polite">
      {state === "saving" ? (
        <span>{t("web_saving")}</span>
      ) : state === "error" ? (
        <>
          <span>
            {t("web_save_failed")}
            {problem ? <span className="save-why">{t(serverProblemKey(problem), problem)}</span> : null}
          </span>
          <Word onClick={retry}>{t("action_retry")}</Word>
        </>
      ) : (
        <span>{t("web_saved")}</span>
      )}
    </div>
  );
}

/**
 * Says what the link of a mail did, once, in a line that passes, to somebody who
 * arrived through one and is signed in. The confirmation of a new account is not said
 * here: it has a page of its own (/confirmed).
 */
function Welcome() {
  const { t } = useI18n();
  const { welcome, dismissWelcome, user } = useAuth();
  const { notify } = useLibrary();

  useEffect(() => {
    if (!welcome) return;
    notify(t(welcome === "email_change" ? "web_welcome_email_changed" : welcome === "pending" ? "web_notice_link_pending" : welcome === "failed" ? "web_welcome_link_used" : "web_welcome_signed_in"), { detail: user?.email });
    dismissWelcome();
  }, [welcome, notify, t, dismissWelcome, user]);

  return null;
}

const PEEPED_KEY = "shelfmark.card";
/** This visit has been counted: whoever comes back to the shelf has not opened the site again. */
let counted = false;

/**
 * The first two times the site is opened the card of the shelf looks out of the index for a moment: what used to
 * stand in bars is on it. This browser keeps the count. Not where nothing is to move.
 */
function usePeep(wanted: boolean): boolean {
  const [peeps, setPeeps] = useState(false);
  useEffect(() => {
    if (!wanted || counted) return;
    counted = true;
    try {
      const before = Number(window.localStorage.getItem(PEEPED_KEY) ?? 0);
      if (before >= 2) return;
      window.localStorage.setItem(PEEPED_KEY, String(before + 1));
      setPeeps(true);
    } catch {
      // A browser that keeps nothing would show it every time. Then rather never.
    }
  }, [wanted]);
  return peeps && wanted;
}

/** Fetched but not understood is another matter than not fetched: the library is not opened, and nothing is written over it until it can be read. */
function LoadFailed() {
  const { t } = useI18n();
  const { leave, busy, question } = useLeaving();
  const { problem, retry } = useLibrary();
  const title = t(problem === "newer" || problem === "unreadable" ? "web_library_closed" : "web_load_failed");
  return (
    <main id="content" className="content" data-testid="load-failed" data-problem={problem ?? ""}>
      <DeskPage title={title} titled>
        <TitleSlip title={title}>
          <p data-testid="load-problem">{t(serverProblemKey(problem ?? ""), problem ?? "")}</p>
          <div className="deeds">
            <Word disabled={busy} onClick={leave}>
              {t("account_sign_out")}
            </Word>
            <LeatherButton onClick={retry}>{t("action_retry")}</LeatherButton>
          </div>
        </TitleSlip>
      </DeskPage>
      {question}
    </main>
  );
}

/**
 * The pages a reader goes to most, besides the tabs, which are fetched ahead because they can be seen. The shelf is one of them: whoever began there
 * has never fetched it. And the sign-in page, for whoever signs out without a connection: it would be waited for, and nobody would say so.
 */
const AHEAD = ["/", "/book", "/add", "/settings", "/login"];

export function AppShell({ children }: { children: ReactNode }) {
  const { t, plural } = useI18n();
  const router = useRouter();
  const { status, loans, prefs } = useLibrary();
  const { count: carted } = useCart();
  const pathname = usePathname().replace(/(.)\/+$/, "$1");
  const timed = useTimedBook() !== null;
  const still = useReducedMotion() || !prefs.motion;
  const opened = status !== "loading" && status !== "failed";
  // So they open at once, and without a connection as well (next.config.ts). Not before the library is there: it comes first on a slow connection.
  useEffect(() => {
    if (!opened) return;
    const timer = window.setTimeout(() => AHEAD.forEach((path) => router.prefetch(path)), 2000);
    return () => window.clearTimeout(timer);
  }, [opened, router]);
  const peeps = usePeep(opened && !still && pathname === "/");

  if (status === "loading") return <Splash text={t("web_loading")} />;
  if (status === "failed") return <LoadFailed />;

  // Loans that wait for the reader's own word: a question to answer, a hand-over or a return to confirm. They are
  // counted on the way to the friends, and books on the cart on the way to the shelf, where the page to add books is.
  // That page counts them itself, on the way from there to the cart.
  const waiting = waitingCount(loans);
  const adding = pathname === "/add" || pathname.startsWith("/add/");
  const tabs: IndexTab[] = [
    { key: "shelf", href: "/", icon: "book", label: t("tab_library"), colour: "cream", testId: "nav-shelf", flag: carted > 0 && !adding ? { count: carted, icon: "cart", label: plural("cart_count", carted), testId: "nav-cart-count" } : null },
    { key: "lists", href: "/lists", icon: "bookmarks", label: t("tab_lists"), colour: "sage", testId: "nav-lists" },
    { key: "stats", href: "/stats", icon: "chart", label: t("tab_stats"), colour: "blue", testId: "nav-stats" },
    { key: "quotes", href: "/quotes", icon: "quote", label: t("tab_quotes"), colour: "ochre", testId: "nav-quotes" },
    { key: "friends", href: "/friends", icon: "people", label: t("tab_friends"), colour: "rose", testId: "nav-friends", flag: waiting > 0 ? { count: waiting, label: t("loans_waiting"), testId: "nav-waiting" } : null },
  ];

  return (
    <>
      <a className="skip-link" href="#content">
        {t("web_skip")}
      </a>
      <CardIndex tabs={tabs} current={tabs.find((tab) => isAt(tab, pathname))?.key ?? null} behind={!tabs.some((tab) => tab.href === pathname)} label={t("web_menu")} strip={timed ? <TimerLine /> : null} peeps={peeps}>
        <main id="content" className="content" tabIndex={-1}>
          <Welcome />
          {children}
        </main>
        <SaveState />
      </CardIndex>
    </>
  );
}
