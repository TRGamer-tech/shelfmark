"use client";

// What stands at an address that leads nowhere. It keeps to the subject: the books on its
// shelf spell out what happened to the page.

import { FrontDesk } from "@/components/FrontDesk";
import { useI18n } from "@/components/i18n";
import { Scaled } from "@/components/landing/Scaled";
import { usePageTitle } from "@/components/pageTitle";
import { LeatherButton } from "@/components/paper/press";
import { SpineShelf } from "@/components/Shelves";
import { ShelfSpace } from "@/components/Space";
import { wallLook } from "@/lib/walls";

export default function Missing() {
  const { t } = useI18n();
  usePageTitle(t("web_missing_title").replace(/\.$/, ""));
  // One word to a spine. Read along the shelf they make the sentence.
  const words = t("web_missing_spines").split(" ");
  const items = words.map((word, index) => ({ key: index, title: word, authors: "", cover: null, pageCount: 380 + ((index * 170) % 420), format: index % 3 === 0 ? "HARDCOVER" : "PAPERBACK" }));
  return (
    <FrontDesk testId="not-found">
      <h1>{t("web_missing_title")}</h1>
      <div className="missing-shelf" role="img" aria-label={t("web_missing_spines")}>
        <Scaled>
          <ShelfSpace look={wallLook("willow", "cocoa")} lively={false} still>
            <SpineShelf sections={[{ key: "missing", items }]} lively={false} />
          </ShelfSpace>
        </Scaled>
      </div>
      <p>{t("web_page_missing")}</p>
      <div className="desk-links">
        {/* A plain link: whoever is signed in finds their shelf at this address, everybody else the front page. */}
        <LeatherButton out href="/">
          {t("web_missing_home")}
        </LeatherButton>
      </div>
    </FrontDesk>
  );
}
