"use client";

// What the reader sees when the page did not arrive in full (lib/arrival.ts): a slip of paper with
// a word to load it again. And what stands there for a browser that runs no scripts at all.

import { LANGS, translate } from "@/i18n/index";
import type { Lang } from "@/i18n/index";
import { Slip } from "./paper/papers";
import { Word } from "./paper/press";

/** The slip. Its button is watched by the script in the head, so that it works where no other script does. */
export function LostSlip({ lang, className }: { lang: Lang; className?: string }) {
  return (
    <Slip className={className ? `lost ${className}` : "lost"} read tack role="alert" lang={lang} testId="lost">
      <p>{translate(lang, "web_lost")}</p>
      <Word data-again="" data-testid="lost-again">
        {translate(lang, "web_lost_again")}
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
      <Slip className="lost" read tack>
        {LANGS.map((lang) => (
          <p key={lang} lang={lang}>
            {translate(lang, "web_without_scripts")}
          </p>
        ))}
      </Slip>
    </noscript>
  );
}
