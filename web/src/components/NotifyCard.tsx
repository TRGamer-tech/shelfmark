"use client";

// What the friends page and the loans page say about notifications of the browser: a
// slip that asks, once and only by a click, one for somebody who said no in the
// browser, or nothing (lib/browserNotices.ts, offerOf).

import { useState } from "react";
import { useI18n } from "./i18n";
import { useLibrary } from "./library";
import { Print } from "./paper/light";
import { Slip } from "./paper/papers";
import { Word } from "./paper/press";

export function NotifyCard() {
  const { t } = useI18n();
  const { notifyOffer, allowNotifications, putNotifyOfferAway, notify } = useLibrary();
  const [busy, setBusy] = useState(false);

  if (notifyOffer === "none") return null;

  if (notifyOffer === "blocked") {
    return (
      <Slip title={t("notify_off_title")} className="notify-slip" testId="notify-blocked">
        <Print size={15} ink="soft">
          {t("web_notify_blocked")}
        </Print>
        <div className="words">
          <Word quiet onClick={putNotifyOfferAway} data-testid="notify-put-away">
            {t("action_ok")}
          </Word>
        </div>
      </Slip>
    );
  }

  const ask = async () => {
    if (busy) return;
    setBusy(true);
    try {
      // The browser asks the reader now. A no leads to the line above, and closing the question leaves the card.
      if ((await allowNotifications()) === "granted") notify(t("web_notify_on"));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Slip title={t("web_notify_title")} className="notify-slip" testId="notify-card">
      <Print size={15} ink="soft">
        {t("web_notify_text")}
      </Print>
      <div className="words">
        <Word quiet onClick={putNotifyOfferAway} data-testid="notify-later">
          {t("web_notify_later")}
        </Word>
        <Word onClick={() => void ask()} disabled={busy} data-testid="notify-allow">
          {t("notify_allow")}
        </Word>
      </div>
    </Slip>
  );
}
