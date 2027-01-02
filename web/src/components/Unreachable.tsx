"use client";

import { useAuth } from "./auth";
import { useI18n } from "./i18n";
import { Slip } from "./paper/papers";
import { Word } from "./paper/press";

/** This browser remembers a sign-in, and the server that has to renew it cannot be reached. That is said, and nobody is sent to the sign-in page, where they could not sign in either. */
export function Unreachable() {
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
