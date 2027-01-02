"use client";

import { useEffect } from "react";

const SITE = "Shelfmark";

/**
 * Says in the title of the document which page this is, for as long as it is shown: on the tab, in the history of the
 * browser, and to whoever hears the page, because the framework reads the title out once another page has come. The title
 * the server wrote is the same for every page, and the framework writes it once more when it takes the page over,
 * which can be after this has run. So the title is watched and put back, and handed back on leaving.
 */
export function usePageTitle(title: string) {
  useEffect(() => {
    const before = document.title;
    const wanted = title === SITE ? SITE : `${title} - ${SITE}`;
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
