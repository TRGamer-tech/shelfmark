"use client";

// The page somebody lands on after the link of a confirmation mail: a slip of paper on
// the desk that says what the link did and what to do next. It has to serve two kinds
// of reader with the same words: those who made their account here, and those who made
// it in the Android app and opened the mail on whatever device was at hand.

import { useEffect } from "react";
import { useAuth } from "./auth";
import { FrontDesk, LangButtons } from "./FrontDesk";
import { useI18n } from "./i18n";
import { Print } from "./paper/light";
import { Stamp } from "./paper/marks";
import { Slip } from "./paper/papers";
import { LeatherButton } from "./paper/press";

/**
 * Puts what happened into the title of the page, in the reader's language, for as long
 * as this page is shown. The title the server wrote is the same for everybody, and the
 * framework writes it once more when it takes the page over, which can be after this has
 * run. So the title is watched and put back, and handed back on leaving.
 */
function usePageTitle(title: string) {
  useEffect(() => {
    const before = document.title;
    const wanted = `${title} - Shelfmark`;
    const apply = () => {
      if (document.title !== wanted) document.title = wanted;
    };
    apply();
    const watcher = new MutationObserver(apply);
    watcher.observe(document.head, { subtree: true, childList: true, characterData: true });
    return () => {
      watcher.disconnect();
      // Only if nobody has written a title for the next page in the meantime.
      if (document.title === wanted) document.title = before;
    };
  }, [title]);
}

/**
 * A sentence that names the account by its address. An address has no place to break
 * by itself, so it is given one after the "@": on a narrow screen it then breaks there
 * and not in the middle of a word.
 */
function Naming({ text, who }: { text: string; who: string }) {
  const [before, after] = text.split("\n");
  const at = who.indexOf("@");
  return (
    <>
      {before}
      <span className="receipt-who">
        {who.slice(0, at + 1)}
        <wbr />
        {who.slice(at + 1)}
      </span>
      {after}
    </>
  );
}

export function Confirmed() {
  const { t, locale } = useI18n();
  const { status, user, confirmation } = useAuth();
  const signedIn = status === "in" && user !== null;
  const who = user?.email ?? "";
  // What the link said, and whether this device is signed in: six slips in all.
  const state = `${confirmation ?? "plain"}-${signedIn ? "in" : "out"}`;

  const title = t(confirmation === "confirmed" ? "web_confirmed_title" : confirmation === "stale" ? "web_confirmed_stale_title" : signedIn ? "web_confirmed_in_title" : "web_confirmed_plain_title");
  usePageTitle(title);

  // The day the address was confirmed is the day the link was opened: today.
  const day = new Intl.DateTimeFormat(locale, { day: "2-digit", month: "short", year: "numeric" }).format(new Date());

  return (
    <FrontDesk wood testId="confirmed-page" aside={<LangButtons />}>
      <Slip as="article" read className="receipt" inside="26px 24px 22px" testId="confirmed-card" data-state={state}>
        {confirmation === "confirmed" ? (
          <Stamp boxed ink="violet" tilt={4} className="receipt-stamp" aria-hidden="true">
            {t("web_confirmed_stamp")} {day}
          </Stamp>
        ) : null}
        <h1 className="page-title">{title}</h1>

        {confirmation === "confirmed" ? (
          <Print size={17}>{signedIn ? <Naming text={t("web_confirmed_signed_in", "\n")} who={who} /> : t("web_confirmed_sign_in")}</Print>
        ) : confirmation === "stale" ? (
          signedIn ? (
            <Print size={17}>
              <Naming text={t("web_confirmed_stale_signed_in", "\n")} who={who} />
            </Print>
          ) : (
            <Print size={17}>{t("web_confirmed_stale_used")}</Print>
          )
        ) : (
          <Print size={17}>{signedIn ? <Naming text={t("web_confirmed_in_text", "\n")} who={who} /> : t("web_confirmed_plain_text")}</Print>
        )}

        <div className="receipt-action">
          {signedIn ? (
            <LeatherButton href="/" data-testid="confirmed-open">
              {t("web_confirmed_open")}
            </LeatherButton>
          ) : (
            <LeatherButton href="/login" data-testid="confirmed-sign-in">
              {t("account_sign_in")}
            </LeatherButton>
          )}
        </div>

        {confirmation === "stale" && !signedIn ? (
          <div data-testid="confirmed-more">
            <Print>{t("web_confirmed_stale_resend")}</Print>
            <Print>{t("web_confirmed_stale_password", t("account_forgot"))}</Print>
          </div>
        ) : null}

        {confirmation ? (
          <aside className="receipt-app" data-testid="confirmed-app">
            <Print as="h2" size={16} weight={600}>
              {t("web_confirmed_app_title")}
            </Print>
            <Print size={15.5} ink="soft">
              {t("web_confirmed_app")}
            </Print>
          </aside>
        ) : null}
      </Slip>
    </FrontDesk>
  );
}
