"use client";

import { useEffect } from "react";
import { notStuck } from "@/lib/arrival";
import { LostOnTheWay, WithoutScripts } from "./Lost";
import { Waiting } from "./paper/Waiting";

/**
 * What is shown while the browser finds out who is here. No words, so no language is
 * needed yet. On the front page it is in the document from the start and the
 * stylesheet shows it only to somebody this browser remembers as signed in. If the page
 * gets stuck here (lib/arrival.ts), a slip of paper takes the place of the turning pages.
 */
export function Splash({ text, home = false }: { text?: string; home?: boolean }) {
  // It goes when there is something to show.
  useEffect(() => notStuck, []);
  return (
    <div className={home ? "splash splash-home" : "splash"} aria-busy="true" data-working={text ? "" : undefined}>
      <p className="splash-name">Shelfmark</p>
      <Waiting text={text} />
      <LostOnTheWay />
      <WithoutScripts />
    </div>
  );
}
