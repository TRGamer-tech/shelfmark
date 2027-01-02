"use client";

// A link that signs in somebody else than whoever is signed in here, or was the last time. It may be one's own second
// account, or the link of a mail opened on the computer of the family. It may also be the account of whoever sent the link,
// who would read everything that is written from then on. So it is asked first, and both are named.

import type { Stranger } from "@/lib/supabase/here";
import { Naming } from "./Confirmed";
import { FrontDesk, LangButtons } from "./FrontDesk";
import { useI18n } from "./i18n";
import { usePageTitle } from "./pageTitle";
import { Print } from "./paper/light";
import { Slip } from "./paper/papers";
import { LeatherButton, Word } from "./paper/press";

export function LinkQuestion({ stranger, onAnswer }: { stranger: Stranger; onAnswer: (yes: boolean) => void }) {
  const { t } = useI18n();
  const title = t("web_link_other_title");
  usePageTitle(title);
  return (
    <FrontDesk wood testId="link-question" aside={<LangButtons />}>
      <Slip as="article" read className="receipt" inside="26px 24px 22px">
        <h1 className="page-title">{title}</h1>
        <Print size={17}>
          <Naming text={t("web_link_other_text", "\n")} who={stranger.email} />
        </Print>
        <Print size={17}>{stranger.here !== "" ? <Naming text={t("web_confirmed_signed_in", "\n")} who={stranger.here} /> : t("web_link_other_before")}</Print>
        <div className="receipt-action">
          <LeatherButton onClick={() => onAnswer(true)} data-testid="link-yes">
            {t("account_sign_in")}
          </LeatherButton>
          <Word onClick={() => onAnswer(false)} data-testid="link-no">
            {t("action_cancel")}
          </Word>
        </div>
      </Slip>
    </FrontDesk>
  );
}
