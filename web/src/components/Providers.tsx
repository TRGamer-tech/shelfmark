"use client";

import { usePathname, useRouter } from "next/navigation";
import { Suspense, useEffect, useState } from "react";
import type { ReactNode } from "react";
import { today } from "@/lib/dates";
import { serverConfig } from "@/lib/supabase/config";
import { setVisitor, setWorld } from "@/lib/visitor";
import { AppShell } from "./AppShell";
import { AuthProvider, useAuth } from "./auth";
import { CartProvider } from "./cart";
import { Caught } from "./Caught";
import { CoverJobProvider } from "./coverJob";
import { FrontDesk } from "./FrontDesk";
import { useI18n } from "./i18n";
import { useLeaving } from "./leaving";
import { LinkQuestion } from "./LinkQuestion";
import { LibraryProvider } from "./library";
import { Broken } from "./Lost";
import { Slip } from "./paper/papers";
import { Word } from "./paper/press";
import { ShelfPage } from "./ShelfPage";
import { Splash } from "./Splash";
import { I18nProvider } from "./texts";
import { TimerProvider } from "./timer";

function NotConfigured() {
  const { t } = useI18n();
  useEffect(() => setWorld("front"), []);
  return (
    <FrontDesk testId="not-configured">
      <h1>{t("web_not_configured_title")}</h1>
      <p>{t("web_not_configured_text")}</p>
    </FrontDesk>
  );
}

// What draws the shelf (Space.tsx) is sent for now, so that it is there once the library is.
if (typeof window !== "undefined") void import("./scene").catch(() => undefined);

const PING_KEY = "shelfmark.ping";

/**
 * Once a day the browser of a signed-in reader says hello to the server. A free Supabase
 * project is put to sleep when its database sees nothing for a week, and this is that
 * something. It tells nothing about anyone.
 *
 * A visitor who only looks at the site sends nothing: their browser has no business
 * with the database, and the scheduled job of the site (/api/keepalive) says hello anyway.
 */
function useDailyPing() {
  const { api, status } = useAuth();
  useEffect(() => {
    if (status !== "in") return;
    const day = String(today());
    try {
      if (window.localStorage.getItem(PING_KEY) === day) return;
    } catch {
      return;
    }
    api.ping().then(
      () => {
        try {
          window.localStorage.setItem(PING_KEY, day);
        } catch {
          // Asked again on the next visit, which does no harm.
        }
      },
      () => undefined,
    );
  }, [api, status]);
}

// The pages of the library. Every other address is either one of the open pages below
// or does not exist, and "does not exist" is said to anybody, signed in or not.
const LIBRARY_PATHS = new Set([
  "/add",
  "/add/cart",
  "/add/manual",
  "/book",
  "/book/edit",
  "/book/timer",
  "/friends",
  "/friends/library",
  "/friends/loans",
  // Where borrow requests used to be. It leads to the loans.
  "/friends/requests",
  "/lists",
  "/quotes",
  "/settings",
  "/stats",
  "/stats/calendar",
  "/stats/goals",
  "/stats/milestones",
  "/stats/recap",
]);

/** This browser remembers a sign-in, and the server that has to renew it cannot be reached. That is said, and nobody is sent to the sign-in page, where they could not sign in either. */
function Unreachable() {
  const { t } = useI18n();
  const { askAgain } = useAuth();
  return (
    <div className="splash" data-working="">
      <p className="splash-name">Shelfmark</p>
      <Slip className="lost" read tack role="alert" testId="unreachable">
        <p>{t("server_error_network")}</p>
        <Word onClick={askAgain} data-testid="ask-again">
          {t("action_retry")}
        </Word>
      </Slip>
    </div>
  );
}

function Gate({ home, children }: { home: boolean; children: ReactNode }) {
  const { status, user, stranger, answerLink, recovering, turnedAway, arrivedAtDesk, dueAtConfirmation, arrivedAtConfirmation } = useAuth();
  const pathname = usePathname().replace(/(.)\/+$/, "$1");
  const router = useRouter();
  useDailyPing();

  const onLogin = pathname === "/login";
  const onReset = pathname === "/reset";
  const onConfirmed = pathname === "/confirmed";
  const library = home || LIBRARY_PATHS.has(pathname);
  // Pages anybody may read: signing in, a new password, the confirmation of an address,
  // and "there is no such page".
  const open = !library;
  const signedIn = status === "in" && user !== null;

  // Where this reader belongs instead of here. Null when they are in the right place,
  // or when it is not known yet who they are.
  let heading: string | null = null;
  if (status !== "loading") {
    // The link of a mail comes first: it says where its reader is to end up.
    if (dueAtConfirmation && !onConfirmed) heading = "/confirmed";
    else if (recovering && !onReset) heading = "/reset";
    else if (turnedAway && status === "out" && !onLogin && !onReset) heading = "/login";
    // The front page is for visitors. Everything else of the library asks for a sign-in.
    else if (status === "out" && library && !home) heading = "/login";
    else if (status === "in" && onLogin) heading = "/";
    // The shelf lives at the address of the site itself, in whatever language it was asked for.
    else if (status === "in" && home && pathname !== "/") heading = "/";
  }

  // Replaced, not added: the Back button is not to lead to a page that sends on again.
  useEffect(() => {
    if (heading) router.replace(heading);
  }, [heading, router]);

  // Somebody sent here by the link of a mail has arrived where it is explained.
  useEffect(() => {
    if (turnedAway && onLogin) arrivedAtDesk();
  }, [turnedAway, onLogin, arrivedAtDesk]);
  useEffect(() => {
    if (dueAtConfirmation && onConfirmed) arrivedAtConfirmation();
  }, [dueAtConfirmation, onConfirmed, arrivedAtConfirmation]);

  // The front page is shown or hidden by what the root element says, see lib/visitor.
  // It is said on every page, not only on the front page: whoever signs in on another
  // page and is taken to their shelf must not see the front page on arriving. Somebody
  // on their way to another page is not shown it either.
  useEffect(() => {
    if (status !== "loading") setVisitor(status === "in" || status === "unreachable" || heading ? "in" : "out");
  }, [status, heading]);

  const front = heading ? heading !== "/" : open || (home && status === "out");
  useEffect(() => {
    if (status !== "loading") setWorld(front ? "front" : "app");
  }, [front, status]);

  // The front page is in the language of its address, whatever language the library
  // behind it would speak to this reader. The document has to say so too.
  const landingLang = home && status === "out" && !heading ? (pathname === "/de" ? "de" : "en") : null;
  useEffect(() => {
    if (landingLang) document.documentElement.lang = landingLang;
  }, [landingLang]);

  if (stranger) return <LinkQuestion stranger={stranger} onAnswer={answerLink} />;
  // Not known yet who is here, or on the way to another page: nothing to show for the
  // blink it takes. Neither the library nor the sign-in page is opened on the way.
  if (status === "loading" || heading) return <Splash home={home} />;
  if (open) return <>{children}</>;
  if (status === "unreachable") return <Unreachable />;
  // A visitor at the address of the site: the front page is theirs, the server drew it.
  if (home && status === "out") return null;
  if (!signedIn) return <Splash home={home} />;
  return (
    <LibraryProvider key={user.id}>
      <TimerProvider userId={user.id}>
        <CoverJobProvider>
          <CartProvider userId={user.id}>
            <AppShell>{children}</AppShell>
          </CartProvider>
        </CoverJobProvider>
      </TimerProvider>
    </LibraryProvider>
  );
}

/** The last net of the library: whatever throws below it leaves a slip behind, and the ways that are left. A page of its own has one already (app/error.tsx), the shelf has one below. */
function Net({ children }: { children: ReactNode }) {
  const { signOut } = useAuth();
  const leave = () => void signOut().then(() => window.location.assign("/login"));
  return <Caught instead={(error) => <Broken error={error} onSignOut={leave} />}>{children}</Caught>;
}

/** Everything behind the door (Entrance.tsx): the texts, who is signed in, and the library. At [home] that is the shelf, everywhere else the page itself. */
export function Providers({ home, children }: { home: boolean; children: ReactNode }) {
  const config = serverConfig();
  // The server draws the first screen, and only the browser knows more. On the front page this is not drawn before the browser asks for it.
  const [mounted, setMounted] = useState(home);
  useEffect(() => setMounted(true), []);
  if (!mounted) return <Splash />;
  return (
    <I18nProvider>
      {config ? (
        <AuthProvider config={config}>
          <Net>
            <Gate home={home}>
              <Suspense fallback={<Splash />}>{home ? <Shelf /> : children}</Suspense>
            </Gate>
          </Net>
        </AuthProvider>
      ) : home ? (
        <Unconfigured />
      ) : (
        <NotConfigured />
      )}
    </I18nProvider>
  );
}

/** The shelf belongs to no page of its own, so its net is here. The card index around it stays, and leads on. Whoever signs out there is asked about what is not saved, as in the settings. */
function Shelf() {
  const { leave, question } = useLeaving();
  return (
    <>
      <Caught instead={(error) => <Broken as="div" error={error} onSignOut={leave} />}>
        <ShelfPage />
      </Caught>
      {question}
    </>
  );
}

/** A site without a server still has its front page. Whoever this browser took for signed in gets to see it after all. */
function Unconfigured() {
  const german = usePathname().replace(/\/+$/, "") === "/de";
  useEffect(() => {
    setVisitor("out");
    setWorld("front");
    document.documentElement.lang = german ? "de" : "en";
  }, [german]);
  return null;
}
