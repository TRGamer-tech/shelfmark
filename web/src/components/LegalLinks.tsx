// The way to the imprint, the privacy notice and the house rules, as every page before the
// sign-in carries it at its foot. Plain links: those pages are drawn by the server and stand
// outside the library, so they are opened like any other page of the web.

import type { Lang } from "@/i18n/index";
import { translate } from "@/i18n/index";
import type { LegalKind } from "@/lib/legal";
import { LEGAL_PATHS } from "@/lib/legal";

const WORDS = { imprint: "web_imprint", privacy: "web_privacy", rules: "rules_title" } as const;

/** [but] is the page the links stand on: it does not lead to itself. */
export function LegalLinks({ lang, but }: { lang: Lang; but?: LegalKind }) {
  return (["imprint", "privacy", "rules"] as const).map((kind) =>
    kind === but ? null : (
      <a key={kind} href={LEGAL_PATHS[lang][kind]} data-testid={`link-${kind}`}>
        {translate(lang, WORDS[kind])}
      </a>
    ),
  );
}

/**
 * The house rules, said in a sentence where somebody is about to have to do with other people. They
 * are opened in a window of their own, so that what was typed in so far is still there afterwards.
 */
export function RulesLine({ lang, sentence }: { lang: Lang; sentence: "rules_account" | "rules_friends" }) {
  const words = translate(lang, "rules_read");
  return (
    <p className="small muted" data-testid="rules-line">
      {translate(lang, sentence)}{" "}
      <a href={LEGAL_PATHS[lang].rules} target="_blank" rel="noopener" aria-label={`${words} (${translate(lang, "web_new_window")})`} data-testid="rulesLink">
        {words}
      </a>
    </p>
  );
}
