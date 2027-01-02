"use client";

// What the reader sees when the page did not arrive in full (lib/arrival.ts), or could not be drawn: a slip of paper with
// a word to load it again. And what stands there for a browser that runs no scripts at all.
//
// Every page of the site brings this file along, the imprint too. So the slip and its words are written out here, as
// paper/papers.tsx and paper/press.tsx draw them, instead of fetching all paper of the library for a few lines.

import { useEffect, useState } from "react";
import type { AnchorHTMLAttributes, ButtonHTMLAttributes, ElementType, HTMLAttributes } from "react";
import type { Lang } from "@/i18n/lang";
import { LANGS } from "@/i18n/lang";
import { LOST } from "@/i18n/lost";
import { isLostScript, mayLoadAgain } from "@/lib/arrival";

function Slip({ className, children, ...rest }: HTMLAttributes<HTMLElement>) {
  return (
    <section className={`paper-slip on-paper slip-read lost ${className ?? ""}`} {...rest}>
      {children}
      <span aria-hidden="true" className="tack" />
    </section>
  );
}

function Word({ children, ...rest }: ButtonHTMLAttributes<HTMLButtonElement> | AnchorHTMLAttributes<HTMLAnchorElement>) {
  const inside = <span className="underlined">{children}</span>;
  if ("href" in rest) {
    return (
      <a className="word" {...rest}>
        {inside}
      </a>
    );
  }
  return (
    <button type="button" className="word" {...(rest as ButtonHTMLAttributes<HTMLButtonElement>)}>
      {inside}
    </button>
  );
}

/** The slip. Its button is watched by the script in the head, so that it works where no other script does. Which of the two sentences is shown says the root element: in a browser that is too old loading again does not help. */
export function LostSlip({ lang, className }: { lang: Lang; className?: string }) {
  return (
    <Slip className={className} role="alert" lang={lang} data-testid="lost">
      <p className="lost-old">{LOST[lang].web_too_old}</p>
      <p className="lost-way">{LOST[lang].web_lost}</p>
      <Word data-again="" data-testid="lost-again">
        {LOST[lang].web_lost_again}
      </Word>
    </Slip>
  );
}

/**
 * The slip in every language, for the first screen: it is in the document from the start, because
 * later nobody could put it there. The stylesheet shows the one in the language of the reader, and
 * only once the root element says that the page is stuck.
 */
export function LostOnTheWay() {
  return LANGS.map((lang) => <LostSlip key={lang} lang={lang} className="lost-waiting" />);
}

/** For a browser whose scripts are switched off. It says so in every language: without them nobody knows which one is read here. */
export function WithoutScripts() {
  return (
    <noscript>
      <Slip>
        {LANGS.map((lang) => (
          <p key={lang} lang={lang}>
            {LOST[lang].web_without_scripts}
          </p>
        ))}
      </Slip>
    </noscript>
  );
}

/** The language the page is in, for words that are needed when nothing else can be asked. */
export const langHere = (): Lang => (typeof document !== "undefined" && document.documentElement.lang === "de" ? "de" : "en");

/**
 * A page that could not be drawn is mostly missing one of its scripts (lib/arrival.ts). Then it is loaded anew once by
 * itself. True as soon as the reader has to be told instead.
 */
export function useTold(error: Error): boolean {
  const [told, setTold] = useState(false);
  useEffect(() => {
    if (isLostScript(error) && navigator.onLine !== false && mayLoadAgain(() => window.sessionStorage, Date.now())) window.location.reload();
    else setTold(true);
  }, [error]);
  return told;
}

/**
 * In place of a part of the library that could not be drawn: what happened, and the ways that are left. All of them load the
 * page anew. In the settings an earlier version of the library can be brought back, should it be the library itself.
 */
export function Broken({ error, onSignOut, as: As = "main" }: { error: Error; onSignOut?: () => void; as?: ElementType }) {
  const told = useTold(error);
  const lang = langHere();
  const lost = isLostScript(error);
  return (
    <As className="splash" data-testid="broken">
      {!told ? null : lost ? (
        <LostSlip lang={lang} />
      ) : (
        <Slip role="alert" lang={lang}>
          <p>{LOST[lang].web_broken}</p>
          <p>{LOST[lang].web_broken_text}</p>
          <div className="lost-ways">
            <Word data-again="" data-testid="lost-again">
              {LOST[lang].web_lost_again}
            </Word>
            <Word href="/settings">{LOST[lang].web_broken_settings}</Word>
            {onSignOut ? (
              <Word onClick={onSignOut} data-testid="broken-sign-out">
                {LOST[lang].web_broken_sign_out}
              </Word>
            ) : null}
          </div>
        </Slip>
      )}
    </As>
  );
}
