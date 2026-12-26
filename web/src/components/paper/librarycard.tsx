"use client";

// The card of a library: a green band across cream card stock, and whatever is filled in below it. The
// reader's own card on the friends page is one, and so is the form for whoever has none yet.

import { useI18n } from "../i18n";
import { Cover, Fitted } from "./light";
import type { SlipProps } from "./papers";
import { Slip } from "./papers";

/** A library card with its band. What it is called stands on the band, as a heading. */
export function LibraryCard({ className, children, ...rest }: Omit<SlipProps, "kind" | "title">) {
  const { t } = useI18n();
  return (
    <Slip kind="card" className={className ? `library-card ${className}` : "library-card"} {...rest}>
      <div className="library-card-band">
        <h2>
          <Fitted>{t("friends_card_title")}</Fitted>
        </h2>
        <Cover italic size={14} label>
          Shelfmark
        </Cover>
      </div>
      {children}
    </Slip>
  );
}
